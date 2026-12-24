package id.tragulus.notula.core.sync

import id.tragulus.notula.core.NotulaFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.UUID
import javax.crypto.AEADBadTagException
import kotlin.concurrent.thread

/**
 * Notula 0.3.0: sisi komputer. Menunggu HP di port TCP [SyncProtocol.PORT] (atau port berikutnya bila terpakai) dan
 * menjawab pencarian UDP di [SyncProtocol.DISCOVERY_PORT], agar HP tetap menemukan komputer bila alamatnya berubah.
 */
class SyncServer(
    private val store: SyncStore,
    private val deviceName: () -> String,
    private val log: (String) -> Unit,
) {
    /** Kunci untuk pasangan baru; ada selama kode QR ditampilkan. */
    @Volatile var pendingKey: ByteArray? = null
    @Volatile var onPaired: (String) -> Unit = {}
    @Volatile var onSynced: (String) -> Unit = {}
    @Volatile var port: Int = 0
        private set
    private var server: ServerSocket? = null
    private var udp: DatagramSocket? = null

    val running: Boolean get() = server?.isClosed == false

    @Synchronized fun start(): Boolean {
        if (running) return true
        for (p in SyncProtocol.PORT until SyncProtocol.PORT + 10) {
            val s = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(p), 20) } }.getOrNull() ?: continue
            server = s
            port = p
            thread(name = "notula-sinkron", isDaemon = true) { acceptLoop(s) }
            startDiscovery()
            log("server sinkron di port $p")
            return true
        }
        log("server sinkron gagal: port ${SyncProtocol.PORT}-${SyncProtocol.PORT + 9} terpakai")
        return false
    }

    @Synchronized fun stop() {
        runCatching { server?.close() }; server = null
        runCatching { udp?.close() }; udp = null
    }

    /** Buat kode QR baru: kunci acak 32 byte berlaku untuk HP berikutnya yang memindainya. */
    fun newPairing(): PairingInfo {
        start()
        val key = SyncProtocol.randomBytes(32)
        pendingKey = key
        return PairingInfo(store.book.selfId, deviceName(), SyncProtocol.localAddresses(), port, key)
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val sock = try { s.accept() } catch (_: SocketException) { break } catch (e: Exception) { log("terima: ${e.message}"); continue }
            thread(name = "notula-sinkron-hp", isDaemon = true) {
                try { handle(sock) } catch (e: AEADBadTagException) {
                    log("sambungan ditolak: kunci tidak cocok")
                } catch (e: Throwable) {
                    log("sinkron terputus: ${e.javaClass.simpleName} ${e.message ?: ""}")
                } finally { runCatching { sock.close() } }
            }
        }
    }

    private fun startDiscovery() {
        val sock = runCatching { DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(SyncProtocol.DISCOVERY_PORT)) } }
            .onFailure { log("pencarian UDP tidak aktif: ${it.message}") }.getOrNull() ?: return
        udp = sock
        thread(name = "notula-sinkron-cari", isDaemon = true) {
            val buf = ByteArray(512)
            while (!sock.isClosed) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (!text.startsWith("NOTULA? ")) continue
                    val want = text.removePrefix("NOTULA? ").trim()
                    if (want != store.book.selfId && want != "*") continue
                    val reply = "NOTULA! ${store.book.selfId} $port".toByteArray(Charsets.UTF_8)
                    sock.send(DatagramPacket(reply, reply.size, pkt.socketAddress))
                } catch (_: SocketException) { break } catch (_: Exception) { }
            }
        }
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 120_000
        sock.tcpNoDelay = true
        val ch = SyncChannel(sock)
        val hello = ch.recv()
        if (hello.type != "hello") return
        val clientVersion = hello.long("v").toInt()
        val use = minOf(clientVersion, SyncProtocol.VERSION)
        if (use < SyncProtocol.MIN_VERSION) {
            ch.send(linkedMapOf("t" to "err", "msg" to "Versi Notula di HP terlalu lama. Perbarui Notula di HP."))
            return
        }
        val phone = hello.str("phone")
        val phoneName = hello.str("name").ifBlank { "HP" }
        val pairing = hello.json["pair"] == true
        val key = if (pairing) pendingKey else store.book.peer(phone)?.key
        if (key == null) {
            ch.send(linkedMapOf("t" to "err", "msg" to if (pairing) "Kode QR sudah tidak berlaku. Buka lagi Pasangkan HP di komputer." else "HP ini belum dipasangkan. Pindai kode QR di Pengaturan Notula komputer."))
            return
        }
        val sn = SyncProtocol.randomBytes(16)
        val cn = SyncProtocol.unb64(hello.str("nonce"))
        ch.send(linkedMapOf("t" to "hello", "v" to SyncProtocol.VERSION, "use" to use, "desk" to store.book.selfId, "name" to deviceName(), "nonce" to SyncProtocol.b64(sn)))
        ch.enableCrypto(send = SyncProtocol.sessionKey(key, "sc", cn, sn), recv = SyncProtocol.sessionKey(key, "cs", cn, sn))
        if (ch.recv().type != "auth") return
        if (pairing) {
            store.book.putPeer(SyncBook.Peer(phone, phoneName, key, 0))
            pendingKey = null
            log("HP dipasangkan: $phoneName")
            onPaired(phoneName)
        }
        ch.send(linkedMapOf("t" to "ok", "name" to deviceName()))
        var changed = 0
        while (true) {
            val m = try { ch.recv() } catch (_: java.io.EOFException) { break }
            when (m.type) {
                "manifest" -> {
                    val listed = SyncLogic.manifest(store)
                    val items = listed.items
                    ch.send(linkedMapOf(
                        "t" to "manifest",
                        "items" to items.values.map { SyncLogic.itemJson(it) },
                        "tombs" to store.book.tombstones(),
                        "skip" to listed.skipped.toList(),
                        "jobs" to items.keys.mapNotNull { id -> store.jobState(id)?.let { id to it } }.toMap(),
                    ))
                }
                "get" -> {
                    val id = safeId(m.str("id")) ?: ""
                    val doc = if (id.isEmpty()) null else store.read(id)
                    if (doc == null) { ch.send(linkedMapOf("t" to "err", "msg" to "Rekaman tidak ada")); continue }
                    val audio = store.audio(id)?.takeIf { it.isFile }
                    ch.send(linkedMapOf("t" to "doc", "id" to id, "audio" to (audio?.length() ?: 0L)), NotulaFile.toBytes(doc))
                    ch.sendFile(if (m.json["audio"] == true) audio else null)
                }
                "put" -> {
                    val id = safeId(m.str("id")) ?: run { ch.send(linkedMapOf("t" to "err", "msg" to "Id tidak valid")); null } ?: continue
                    val doc = NotulaFile.fromBytes(m.data)
                    val audio = ch.recvFile(store.tempDir)
                    try { store.write(id, doc, audio) } finally { audio?.delete() }
                    changed++
                    val fresh = SyncLogic.item(store, id)
                    ch.send(linkedMapOf("t" to "ok", "h" to (fresh?.hash ?: "")))
                }
                "del" -> {
                    val id = safeId(m.str("id")) ?: ""
                    val r = runCatching {
                        if (id.isNotEmpty() && store.read(id) != null) { store.delete(id); store.book.forget(id); changed++ }
                    }
                    // 0.3.4: gagal menghapus tidak memutus sinkron; dicoba lagi di sinkron berikutnya.
                    r.onFailure { log("hapus $id gagal: ${it.message}") }
                    ch.send(if (r.isSuccess) linkedMapOf("t" to "ok") else linkedMapOf("t" to "err", "msg" to "Tidak bisa menghapus di ${deviceName()}"))
                }
                "fork" -> {
                    val newId = safeId(m.str("new")) ?: UUID.randomUUID().toString()
                    val ok = safeId(m.str("id"))?.let { SyncLogic.fork(store, it, newId, m.str("suffix")) } ?: false
                    if (ok) changed++
                    ch.send(linkedMapOf("t" to "ok", "id" to newId, "done" to ok, "h" to (if (ok) SyncLogic.item(store, newId)?.hash else null)))
                }
                "glossary" -> {
                    store.mergeGlossary(SyncLogic.parseGlossary(m.json["terms"]))
                    ch.send(linkedMapOf("t" to "glossary", "terms" to SyncLogic.glossaryJson(store.glossary())))
                }
                "job" -> {
                    val msg = store.requestJob(m.str("id"), m.str("kind"))
                    ch.send(linkedMapOf("t" to "ok", "msg" to msg))
                }
                "bye" -> { ch.send(linkedMapOf("t" to "ok")); break }
                else -> ch.send(linkedMapOf("t" to "err", "msg" to "Permintaan tidak dikenal: ${m.type}"))
            }
        }
        store.book.putPeer(SyncBook.Peer(phone, store.book.peer(phone)?.name ?: phoneName, key, System.currentTimeMillis()))
        log("sinkron dengan $phoneName selesai; $changed perubahan dari HP")
        onSynced(phoneName)
    }

    /** Id dipakai sebagai nama folder: hanya huruf, angka, '-' dan '_'. */
    private fun safeId(id: String): String? = id.takeIf { it.isNotBlank() && it.length <= 80 && it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }
}
