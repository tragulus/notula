package id.tragulus.notula.core.sync

import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.core.asObject
import id.tragulus.notula.core.asString
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import javax.crypto.AEADBadTagException

/**
 * Notula 0.3.0: sisi HP. Satu putaran sinkron dua arah dengan komputer yang dipasangkan.
 *
 * Perubahan dikenali dari sidik isi: tiap sisi menyimpan sidik saat sinkron terakhir (dasar). Hanya satu sisi
 * berubah → salin ke sisi lain. Kedua sisi berubah → yang terbaru menang dan versi lain disimpan sebagai salinan
 * "(salinan …)". Rekaman yang dihapus di satu sisi dihapus juga di sisi lain bila sisi itu tidak mengubahnya sejak
 * sinkron terakhir. Kamus istilah digabung.
 */
class SyncClient(
    private val store: SyncStore,
    private val myName: String,
    private val log: (String) -> Unit,
) {
    class Result(val peerName: String, val pushed: Int, val pulled: Int, val deleted: Int, val conflicts: Int, val jobs: List<String>) {
        val summary: String get() {
            val parts = ArrayList<String>()
            if (pulled > 0) parts += "$pulled diterima"
            if (pushed > 0) parts += "$pushed dikirim"
            if (deleted > 0) parts += "$deleted dihapus"
            if (conflicts > 0) parts += "$conflicts bentrok disimpan sebagai salinan"
            return if (parts.isEmpty()) "Sudah sama dengan $peerName" else "Sinkron dengan $peerName: " + parts.joinToString(", ")
        }
    }

    /** Pasangkan dengan kode QR [info], lalu langsung sinkron. */
    fun pair(info: PairingInfo, progress: (String) -> Unit = {}): Result {
        store.book.pairing = info
        return run(pairing = true, progress = progress)
    }

    fun sync(progress: (String) -> Unit = {}): Result = run(pairing = false, progress = progress)

    private fun run(pairing: Boolean, progress: (String) -> Unit): Result {
        val info = store.book.pairing ?: error("Belum dipasangkan dengan komputer")
        progress("Mencari ${info.name}…")
        val sock = connect(info) ?: error(
            "${info.name} tidak ditemukan. Pastikan Kerani terbuka di komputer dan HP serta komputer memakai Wi-Fi yang sama.",
        )
        SyncChannel(sock).use { ch -> return session(ch, info, pairing, progress) }
    }

    private fun session(ch: SyncChannel, info: PairingInfo, pairing: Boolean, progress: (String) -> Unit): Result {
        val book = store.book
        val cn = SyncProtocol.randomBytes(16)
        ch.send(linkedMapOf("t" to "hello", "v" to SyncProtocol.VERSION, "phone" to book.selfId, "name" to myName, "nonce" to SyncProtocol.b64(cn), "pair" to pairing))
        val h = ch.expect("hello")
        if (h.str("desk") != info.deskId) throw SyncRefused("Yang menjawab bukan ${info.name}. Pasangkan ulang lewat kode QR.")
        val sn = SyncProtocol.unb64(h.str("nonce"))
        ch.enableCrypto(send = SyncProtocol.sessionKey(info.key, "cs", cn, sn), recv = SyncProtocol.sessionKey(info.key, "sc", cn, sn))
        ch.send(linkedMapOf("t" to "auth"))
        val ok = try { ch.expect("ok") } catch (e: AEADBadTagException) {
            throw SyncRefused("Kunci tidak cocok. Pasangkan ulang lewat kode QR di komputer.")
        } catch (e: java.io.EOFException) {
            throw SyncRefused("Kunci tidak cocok atau kode QR kedaluwarsa. Pasangkan ulang lewat kode QR di komputer.")
        }
        val peerName = ok.str("name").ifBlank { info.name }
        if (peerName != info.name) book.pairing = PairingInfo(info.deskId, peerName, info.hosts, info.port, info.key)
        val peer = info.deskId

        progress("Membandingkan rekaman…")
        val listed = SyncLogic.manifest(store)
        val local = listed.items
        ch.send(linkedMapOf("t" to "manifest"))
        val mm = ch.expect("manifest")
        val remote = LinkedHashMap<String, SyncLogic.Item>()
        (mm.json["items"] as? List<*>).orEmpty().forEach { o -> SyncLogic.parseItem(o.asObject()).takeIf { it.id.isNotBlank() }?.let { remote[it.id] = it } }
        val remoteTombs = mm.json["tombs"].asObject().keys
        book.setRemoteJobs(mm.json["jobs"].asObject().mapValues { it.value.asString() })
        // 0.3.4: rekaman yang sedang gagal dibaca di salah satu sisi tidak dikirim, ditimpa, atau dihapus.
        val skipped = listed.skipped + (mm.json["skip"] as? List<*>).orEmpty().map { it.asString() }
        if (skipped.isNotEmpty()) log("${skipped.size} rekaman gagal dibaca, dilewati")
        val localTombs = book.tombstones().keys
        val bases = book.bases(peer)

        var pushed = 0; var pulled = 0; var deleted = 0; var conflicts = 0

        fun pull(id: String, needAudio: Boolean) {
            progress("Menerima ${remote[id]?.title ?: "rekaman"}…")
            ch.send(linkedMapOf("t" to "get", "id" to id, "audio" to needAudio))
            val d = ch.expect("doc")
            val doc = NotulaFile.fromBytes(d.data)
            val audio = ch.recvFile(store.tempDir)
            try { store.write(id, doc, audio) } finally { audio?.delete() }
            val l = SyncLogic.item(store, id)?.hash ?: ""
            book.setBase(peer, id, l, remote[id]?.hash ?: "")
            pulled++
        }

        fun push(id: String, l: SyncLogic.Item, remoteAudio: Long) {
            progress("Mengirim ${l.title}…")
            val doc = store.read(id) ?: return
            val audio = store.audio(id)?.takeIf { it.isFile && remoteAudio <= 0L }
            ch.send(linkedMapOf("t" to "put", "id" to id, "audio" to (audio?.length() ?: 0L)), NotulaFile.toBytes(doc))
            ch.sendFile(audio)
            val r = ch.expect("ok")
            book.setBase(peer, id, l.hash, r.str("h"))
            pushed++
        }

        fun deleteRemote(id: String) {
            ch.send(linkedMapOf("t" to "del", "id" to id)); ch.expect("ok")
            book.removeBase(peer, id); deleted++
        }

        fun deleteLocal(id: String) {
            store.delete(id); book.forget(id); book.removeBase(peer, id); deleted++
        }

        for (id in (local.keys + remote.keys).toList()) {
            val l = local[id]; val r = remote[id]; val b = bases[id]
            if (l?.busy == true || r?.busy == true || id in skipped) continue
            try {
                when {
                    l != null && r != null -> {
                        val lc = b == null || l.hash != b.local
                        val rc = b == null || r.hash != b.remote
                        when {
                            !lc && !rc -> {}
                            lc && !rc -> push(id, l, r.audio)
                            !lc && rc -> pull(id, l.audio <= 0L)
                            else -> {
                                conflicts++
                                if (r.at >= l.at) {
                                    SyncLogic.fork(store, id, UUID.randomUUID().toString(), " (salinan $myName)")
                                    pull(id, l.audio <= 0L)
                                } else {
                                    val newId = UUID.randomUUID().toString()
                                    ch.send(linkedMapOf("t" to "fork", "id" to id, "new" to newId, "suffix" to " (salinan $peerName)"))
                                    val f = ch.expect("ok")
                                    push(id, l, r.audio)
                                    if (f.json["done"] == true) {
                                        remote[newId] = SyncLogic.Item(newId, f.str("h"), 0, r.title, r.audio, false)
                                        pull(newId, true)
                                    }
                                }
                            }
                        }
                    }
                    l != null -> when {
                        id in remoteTombs && b != null && l.hash == b.local -> deleteLocal(id)
                        else -> push(id, l, 0L)
                    }
                    r != null -> when {
                        id in localTombs && b != null && r.hash == b.remote -> deleteRemote(id)
                        else -> pull(id, true)
                    }
                }
            } catch (e: SyncRefused) {
                log("sinkron $id dilewati: ${e.message}")
            }
            book.flush()
        }

        progress("Menyamakan kamus istilah…")
        runCatching {
            ch.send(linkedMapOf("t" to "glossary", "terms" to SyncLogic.glossaryJson(store.glossary())))
            store.mergeGlossary(SyncLogic.parseGlossary(ch.expect("glossary").json["terms"]))
        }.onFailure { if (it !is SyncRefused) throw it }

        val jobMsgs = ArrayList<String>()
        for (j in book.pendingJobs()) {
            if (store.read(j.id) == null) { book.removeJob(j); continue }
            ch.send(linkedMapOf("t" to "job", "id" to j.id, "kind" to j.kind))
            val r = try { ch.expect("ok") } catch (e: SyncRefused) { null }
            r?.str("msg")?.takeIf { it.isNotBlank() }?.let { jobMsgs += it }
            book.removeJob(j)
        }
        runCatching { ch.send(linkedMapOf("t" to "bye")); ch.recv() }
        val res = Result(peerName, pushed, pulled, deleted, conflicts, jobMsgs)
        book.finish(res.summary, ok = true)
        log(res.summary)
        return res
    }

    /** Coba alamat yang dikenal, lalu cari komputer lewat siaran UDP di jaringan lokal. */
    private fun connect(info: PairingInfo): Socket? {
        for (host in info.hosts) tryConnect(host, info.port)?.let { return it }
        val found = discover(info.deskId) ?: return null
        val sock = tryConnect(found.first, found.second) ?: return null
        store.book.pairing = info.withHosts(found.first).withPort(found.second)
        return sock
    }

    private fun tryConnect(host: String, port: Int): Socket? = runCatching {
        Socket().apply {
            connect(InetSocketAddress(host, port), 2500)
            soTimeout = 120_000
            tcpNoDelay = true
        }
    }.getOrNull()

    private fun discover(deskId: String): Pair<String, Int>? = runCatching {
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 700
            val msg = "NOTULA? $deskId".toByteArray(Charsets.UTF_8)
            val targets = LinkedHashSet<InetAddress>()
            runCatching {
                NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                    .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }.forEach { targets += it }
            }
            targets += InetAddress.getByName("255.255.255.255")
            repeat(3) {
                for (t in targets) runCatching { s.send(DatagramPacket(msg, msg.size, t, SyncProtocol.DISCOVERY_PORT)) }
                val buf = ByteArray(512)
                val deadline = System.currentTimeMillis() + 700
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try { s.receive(pkt) } catch (_: SocketTimeoutException) { break }
                    val parts = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim().split(' ')
                    if (parts.size >= 3 && parts[0] == "NOTULA!" && parts[1] == deskId) {
                        val port = parts[2].toIntOrNull() ?: SyncProtocol.PORT
                        return@runCatching pkt.address.hostAddress to port
                    }
                }
            }
            null
        }
    }.getOrNull()
}
