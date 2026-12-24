package id.tragulus.notula.core.sync

import id.tragulus.notula.core.Json
import id.tragulus.notula.core.NotulaDocument
import id.tragulus.notula.core.NotulaFile
import id.tragulus.notula.core.asList
import id.tragulus.notula.core.asLong
import id.tragulus.notula.core.asObject
import id.tragulus.notula.core.asString
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Notula 0.3.0: sinkron HP–komputer lewat Wi-Fi lokal, tanpa internet, awan, atau API.
 *
 * Komputer (Mac/PC/Linux) menjadi server TCP; HP memulai sinkron. HP dipasangkan sekali lewat kode QR yang memuat
 * alamat komputer dan kunci rahasia 32 byte. Setiap sambungan menurunkan kunci sesi dari kunci itu dan dua angka acak
 * (HMAC-SHA256), lalu semua pesan dienkripsi AES-256-GCM dengan penghitung urut (tidak bisa diulang atau ditukar).
 *
 * Protokol bernomor versi: kedua pihak memakai versi terendah yang sama-sama dikenal, kolom yang tidak dikenal
 * diabaikan, dan permintaan yang tidak dikenal dijawab "err" lalu dilewati. Jadi HP dan komputer dengan versi app
 * berbeda tetap bisa sinkron.
 */
object SyncProtocol {
    const val VERSION = 1
    const val MIN_VERSION = 1
    const val PORT = 47321
    const val DISCOVERY_PORT = 47322
    const val MAX_FRAME = 64 * 1024 * 1024
    const val CHUNK = 1 shl 20
    const val SCHEME = "notula-pair://"

    private val random = SecureRandom()
    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }
    fun b64(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trim())

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        parts.forEach { mac.update(it) }
        return mac.doFinal()
    }

    /** Kunci satu arah: "cs" HP ke komputer, "sc" komputer ke HP. */
    fun sessionKey(secret: ByteArray, dir: String, clientNonce: ByteArray, serverNonce: ByteArray): ByteArray =
        hmac(secret, "notula-sync-$dir".toByteArray(), clientNonce, serverNonce)

    /** Alamat IPv4 jaringan lokal perangkat ini (Wi-Fi/LAN), untuk kode QR. */
    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .map { it.hostAddress }
            .distinct()
            .sortedBy { if (it.startsWith("192.168.")) 0 else if (it.startsWith("10.")) 1 else 2 }
            .take(4)
    }.getOrDefault(emptyList())
}

/** Isi kode QR pasangan. */
class PairingInfo(val deskId: String, val name: String, val hosts: List<String>, val port: Int, val key: ByteArray) {
    fun toText(): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        return SyncProtocol.SCHEME + "?v=${SyncProtocol.VERSION}&id=${enc(deskId)}&name=${enc(name)}" +
            "&ips=${enc(hosts.joinToString(","))}&port=$port&key=${SyncProtocol.b64(key)}"
    }

    fun withHosts(first: String): PairingInfo = PairingInfo(deskId, name, (listOf(first) + hosts).distinct().take(6), port, key)
    fun withPort(p: Int): PairingInfo = PairingInfo(deskId, name, hosts, p, key)

    companion object {
        /** Baca teks QR (atau teks yang ditempel); null bila bukan kode pasangan Notula. */
        fun parse(text: String): PairingInfo? = runCatching {
            val t = text.trim()
            if (!t.startsWith(SyncProtocol.SCHEME)) return null
            val q = t.substringAfter('?', "").split('&').filter { '=' in it }.associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }
            val key = SyncProtocol.unb64(q["key"] ?: return null)
            if (key.size != 32) return null
            PairingInfo(
                deskId = q["id"]?.takeIf { it.isNotBlank() } ?: return null,
                name = q["name"].orEmpty().ifBlank { "Komputer" },
                hosts = q["ips"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
                port = q["port"]?.toIntOrNull() ?: SyncProtocol.PORT,
                key = key,
            )
        }.getOrNull()
    }
}

/** Satu istilah kamus. */
data class GlossaryTerm(val term: String, val variants: List<String>)

/** Penyimpanan rekaman di satu perangkat, dilihat dari sinkron. Id = id sinkron (teks), sama di kedua perangkat. */
interface SyncStore {
    val book: SyncBook
    /** Folder sementara untuk audio yang sedang diterima. */
    val tempDir: File
    /** Semua id rekaman, termasuk yang sedang direkam/diproses. */
    fun ids(): List<String>
    /**
     * Notula 0.3.4: rekaman yang ada di perangkat ini tetapi tidak termuat (mis. berkasnya rusak), jadi tidak ada di
     * [ids]. Tidak boleh dianggap dihapus.
     */
    fun unreadable(): Set<String> = emptySet()
    fun read(id: String): NotulaDocument?
    fun audio(id: String): File?
    /** Rekaman sedang direkam atau diproses; dilewati dulu, ikut di sinkron berikutnya. */
    fun busy(id: String): Boolean
    /** Buat atau ganti rekaman [id]. [audio] (bila ada) boleh dipindah; null = audio lama dipertahankan. */
    fun write(id: String, doc: NotulaDocument, audio: File?)
    fun delete(id: String)
    fun glossary(): List<GlossaryTerm>
    fun mergeGlossary(terms: List<GlossaryTerm>)
    /** Hanya komputer: masukkan proses Rapikan ("rapikan") atau Catatan rapat ("catatan") ke antrean. */
    fun requestJob(id: String, kind: String): String = "Tidak didukung"
    /** Hanya komputer: keadaan proses untuk rekaman [id], atau null. */
    fun jobState(id: String): String? = null
}

/**
 * Catatan sinkron satu perangkat, disimpan sebagai satu berkas JSON: id perangkat, cap waktu perubahan per rekaman
 * (dari sidik isi), batu nisan rekaman yang dihapus, dasar sinkron terakhir per pasangan, pasangan, dan antrean
 * permintaan proses.
 */
class SyncBook(private val file: File) {
    class Base(val local: String, val remote: String)
    class Peer(val id: String, val name: String, val key: ByteArray, val lastSync: Long)
    class PendingJob(val id: String, val kind: String)

    private val stamps = HashMap<String, Pair<String, Long>>()
    private val tombs = HashMap<String, Long>()
    private val bases = HashMap<String, HashMap<String, Base>>()
    private val peers = LinkedHashMap<String, Peer>()
    private val ids = HashMap<String, String>()
    private val jobs = ArrayList<PendingJob>()
    private val remoteJobs = HashMap<String, String>()
    var selfId: String = ""
        private set
    private var pairingInfo: PairingInfo? = null
    private var dirty = false
    var pairing: PairingInfo?
        get() = synchronized(this) { pairingInfo }
        set(v) = synchronized(this) { pairingInfo = v; save() }
    @Volatile var lastSync: Long = 0L
        private set
    @Volatile var lastMessage: String = ""
        private set

    init {
        load()
        if (selfId.isBlank()) { selfId = UUID.randomUUID().toString(); save() }
    }

    // ------------------------------------------------------------ cap perubahan & batu nisan
    /** Cap waktu perubahan isi [id]; diperbarui ke sekarang setiap kali sidiknya berubah. */
    @Synchronized fun stamp(id: String, hash: String): Long {
        val s = stamps[id]
        if (s != null && s.first == hash) return s.second
        val at = System.currentTimeMillis()
        stamps[id] = hash to at
        tombs.remove(id)
        dirty = true
        return at
    }

    /**
     * Rekaman yang dulu ada tetapi kini hilang dicatat sebagai terhapus. [present] harus memuat semua rekaman yang masih
     * ada, juga yang gagal dibaca; batu nisan keliru untuk rekaman yang masih ada dicabut (0.3.4).
     */
    @Synchronized fun reconcile(present: Set<String>) {
        val now = System.currentTimeMillis()
        if (tombs.keys.removeAll(present)) dirty = true
        for (id in stamps.keys.toList()) if (id !in present) { stamps.remove(id); tombs[id] = now; dirty = true }
        val old = now - 180L * 24 * 3600 * 1000
        if (tombs.values.removeAll { it < old }) dirty = true
        flush()
    }

    @Synchronized fun tombstones(): Map<String, Long> = HashMap(tombs)
    @Synchronized fun forget(id: String) { stamps.remove(id); tombs[id] = System.currentTimeMillis(); save() }

    // ------------------------------------------------------------ dasar sinkron per pasangan
    @Synchronized fun bases(peer: String): Map<String, Base> = HashMap(bases[peer].orEmpty())
    @Synchronized fun setBase(peer: String, id: String, local: String, remote: String) {
        bases.getOrPut(peer) { HashMap() }[id] = Base(local, remote); dirty = true
    }
    @Synchronized fun removeBase(peer: String, id: String) { bases[peer]?.remove(id); dirty = true }

    // ------------------------------------------------------------ pasangan (dipakai komputer)
    @Synchronized fun peers(): List<Peer> = peers.values.toList()
    @Synchronized fun peer(id: String): Peer? = peers[id]
    @Synchronized fun putPeer(p: Peer) { peers[p.id] = p; save() }
    @Synchronized fun removePeer(id: String) { peers.remove(id); bases.remove(id); save() }

    // ------------------------------------------------------------ peta id sinkron ↔ id lokal (dipakai HP)
    @Synchronized fun localOf(syncId: String): String? = ids[syncId]
    @Synchronized fun syncOf(local: String): String? = ids.entries.firstOrNull { it.value == local }?.key
    @Synchronized fun mapId(syncId: String, local: String) { ids[syncId] = local; dirty = true }
    @Synchronized fun unmapId(syncId: String) { ids.remove(syncId); dirty = true }
    @Synchronized fun idMap(): Map<String, String> = HashMap(ids)

    // ------------------------------------------------------------ permintaan proses (dipakai HP)
    @Synchronized fun addJob(id: String, kind: String) {
        if (jobs.none { it.id == id && it.kind == kind }) jobs.add(PendingJob(id, kind)); save()
    }
    @Synchronized fun pendingJobs(): List<PendingJob> = jobs.toList()
    @Synchronized fun removeJob(j: PendingJob) { jobs.removeAll { it.id == j.id && it.kind == j.kind }; save() }
    @Synchronized fun setRemoteJobs(m: Map<String, String>) { remoteJobs.clear(); remoteJobs.putAll(m); dirty = true }
    @Synchronized fun remoteJob(id: String): String? = remoteJobs[id]

    @Synchronized fun finish(message: String, ok: Boolean) {
        lastMessage = message
        if (ok) lastSync = System.currentTimeMillis()
        save()
    }

    /** Lepas semua pasangan dan dasar sinkron. Peta id dan cap tetap. */
    @Synchronized fun unpairAll() {
        pairingInfo = null; peers.clear(); bases.clear(); jobs.clear(); remoteJobs.clear(); lastSync = 0; lastMessage = ""; save()
    }

    // ------------------------------------------------------------ berkas

    @Synchronized fun flush() { if (dirty) save() }

    @Synchronized fun save() {
        dirty = false
        val p = pairingInfo
        val map = linkedMapOf<String, Any?>(
            "self" to selfId,
            "lastSync" to lastSync,
            "lastMessage" to lastMessage,
            "stamps" to stamps.mapValues { linkedMapOf("h" to it.value.first, "at" to it.value.second) },
            "tombs" to tombs,
            "bases" to bases.mapValues { e -> e.value.mapValues { linkedMapOf("l" to it.value.local, "r" to it.value.remote) } },
            "peers" to peers.values.map { linkedMapOf("id" to it.id, "name" to it.name, "key" to SyncProtocol.b64(it.key), "last" to it.lastSync) },
            "ids" to ids,
            "jobs" to jobs.map { linkedMapOf("id" to it.id, "kind" to it.kind) },
            "remoteJobs" to remoteJobs,
            "pairing" to p?.let { linkedMapOf("text" to it.toText()) },
        )
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(Json.stringify(map))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun load() {
        if (!file.isFile) return
        val m = runCatching { Json.parse(file.readText()).asObject() }.getOrNull() ?: return
        selfId = m["self"].asString()
        lastSync = m["lastSync"].asLong()
        lastMessage = m["lastMessage"].asString()
        m["stamps"].asObject().forEach { (k, v) -> val o = v.asObject(); stamps[k] = o["h"].asString() to o["at"].asLong() }
        m["tombs"].asObject().forEach { (k, v) -> tombs[k] = v.asLong() }
        m["bases"].asObject().forEach { (peer, v) ->
            val inner = HashMap<String, Base>()
            v.asObject().forEach { (id, b) -> val o = b.asObject(); inner[id] = Base(o["l"].asString(), o["r"].asString()) }
            bases[peer] = inner
        }
        m["peers"].asList().forEach {
            val o = it.asObject()
            runCatching { peers[o["id"].asString()] = Peer(o["id"].asString(), o["name"].asString(), SyncProtocol.unb64(o["key"].asString()), o["last"].asLong()) }
        }
        m["ids"].asObject().forEach { (k, v) -> ids[k] = v.asString() }
        m["jobs"].asList().forEach { val o = it.asObject(); jobs.add(PendingJob(o["id"].asString(), o["kind"].asString())) }
        m["remoteJobs"].asObject().forEach { (k, v) -> remoteJobs[k] = v.asString() }
        pairingInfo = m["pairing"].asObject()["text"]?.asString()?.let { PairingInfo.parse(it) }
    }
}

/** Sidik isi dan ringkasan rekaman untuk daftar sinkron. */
object SyncLogic {
    class Item(val id: String, val hash: String, val at: Long, val title: String, val audio: Long, val busy: Boolean)

    fun hash(doc: NotulaDocument, audioSize: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        for ((name, bytes) in NotulaFile.entries(doc.copy(meta = doc.meta.copy(sourceDevice = "", audioEntry = "audio.wav")))) {
            md.update(name.toByteArray()); md.update(0); md.update(bytes); md.update(0)
        }
        md.update(audioSize.toString().toByteArray())
        return md.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    fun item(store: SyncStore, id: String): Item? {
        val doc = store.read(id) ?: return null
        val a = store.audio(id)?.takeIf { it.isFile }?.length() ?: 0L
        val h = hash(doc, a)
        return Item(id, h, store.book.stamp(id, h), doc.meta.title, a, store.busy(id))
    }

    /** Daftar rekaman; [skipped] = terdaftar tetapi gagal dibaca saat ini, jadi dilewati di sinkron kali ini. */
    class Manifest(val items: Map<String, Item>, val skipped: Set<String>)

    /**
     * Notula 0.3.4: hanya rekaman yang benar-benar tidak ada lagi yang dicatat sebagai terhapus. Dulu rekaman yang gagal
     * dibaca ikut dicatat terhapus, lalu sinkron menghapusnya di perangkat lain.
     */
    fun manifest(store: SyncStore): Manifest {
        val ids = store.ids()
        val out = LinkedHashMap<String, Item>()
        for (id in ids) runCatching { item(store, id) }.getOrNull()?.let { out[id] = it }
        store.book.reconcile(ids.toSet() + store.unreadable())
        return Manifest(out, ids.toSet() - out.keys)
    }

    /** Salin rekaman [id] ke [newId] dengan akhiran judul; dipakai saat bentrok (kedua sisi berubah). */
    fun fork(store: SyncStore, id: String, newId: String, suffix: String): Boolean {
        val doc = store.read(id) ?: return false
        val copy = store.audio(id)?.takeIf { it.isFile }?.let { src ->
            File(store.tempDir.apply { mkdirs() }, "salinan-${System.nanoTime()}.wav").also { src.copyTo(it, overwrite = true) }
        }
        store.write(newId, doc.copy(meta = doc.meta.copy(title = doc.meta.title + suffix)), copy)
        copy?.delete()
        return true
    }

    fun itemJson(i: Item) = linkedMapOf<String, Any?>("id" to i.id, "h" to i.hash, "at" to i.at, "title" to i.title, "audio" to i.audio, "busy" to i.busy)

    fun parseItem(o: Map<String, Any?>) = Item(
        o["id"].asString(), o["h"].asString(), o["at"].asLong(), o["title"].asString(), o["audio"].asLong(), o["busy"] == true,
    )

    fun glossaryJson(terms: List<GlossaryTerm>) = terms.map { linkedMapOf("term" to it.term, "variants" to it.variants) }
    fun parseGlossary(v: Any?): List<GlossaryTerm> = v.asList().map {
        val o = it.asObject(); GlossaryTerm(o["term"].asString(), o["variants"].asList().map { x -> x.asString() }.filter { x -> x.isNotBlank() })
    }.filter { it.term.isNotBlank() }

    /** Gabungkan dua daftar kamus: istilah dicocokkan tanpa beda huruf besar, varian digabung. */
    fun union(a: List<GlossaryTerm>, b: List<GlossaryTerm>): List<GlossaryTerm> {
        val out = LinkedHashMap<String, GlossaryTerm>()
        for (t in a + b) {
            val k = t.term.trim().lowercase()
            val prev = out[k]
            out[k] = if (prev == null) t.copy(term = t.term.trim()) else prev.copy(variants = (prev.variants + t.variants).distinctBy { it.lowercase() })
        }
        return out.values.toList()
    }
}

/** Satu sambungan sinkron: bingkai panjang + isi; setelah jabat tangan semua bingkai terenkripsi AES-GCM. */
class SyncChannel(private val socket: Socket) : Closeable {
    class Msg(val json: Map<String, Any?>, val data: ByteArray) {
        val type: String get() = json["t"].asString()
        fun str(k: String) = json[k].asString()
        fun long(k: String) = json[k].asLong()
    }

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 1 shl 16))
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 1 shl 16))
    private var sendKey: SecretKeySpec? = null
    private var recvKey: SecretKeySpec? = null
    private var sendCtr = 0L
    private var recvCtr = 0L

    fun enableCrypto(send: ByteArray, recv: ByteArray) {
        sendKey = SecretKeySpec(send, "AES"); recvKey = SecretKeySpec(recv, "AES"); sendCtr = 0; recvCtr = 0
    }

    fun send(json: Map<String, Any?>, data: ByteArray = EMPTY, len: Int = data.size) {
        val j = Json.stringify(json).toByteArray(Charsets.UTF_8)
        val plain = ByteBuffer.allocate(4 + j.size + len).putInt(j.size).put(j).put(data, 0, len).array()
        val key = sendKey
        val payload = if (key == null) plain else crypt(Cipher.ENCRYPT_MODE, key, sendCtr++, plain)
        output.writeInt(payload.size)
        output.write(payload)
        output.flush()
    }

    fun recv(): Msg {
        val n = input.readInt()
        require(n in 4..SyncProtocol.MAX_FRAME) { "Bingkai tidak valid" }
        val buf = ByteArray(n)
        input.readFully(buf)
        val key = recvKey
        val plain = if (key == null) buf else crypt(Cipher.DECRYPT_MODE, key, recvCtr++, buf)
        val jl = ByteBuffer.wrap(plain).int
        require(jl in 0..plain.size - 4) { "Pesan tidak valid" }
        val json = Json.parse(String(plain, 4, jl, Charsets.UTF_8)).asObject()
        return Msg(json, plain.copyOfRange(4 + jl, plain.size))
    }

    /** Terima pesan bertipe [type]; pesan "err" dari lawan diubah menjadi galat dengan isinya. */
    fun expect(type: String): Msg {
        val m = recv()
        if (m.type == type) return m
        if (m.type == "err") throw SyncRefused(m.str("msg").ifBlank { "Ditolak" })
        error("Pesan tak terduga: ${m.type}")
    }

    /** Kirim berkas sebagai potongan terenkripsi, diakhiri "end". */
    fun sendFile(f: File?) {
        if (f != null && f.isFile) f.inputStream().use { inp ->
            val buf = ByteArray(SyncProtocol.CHUNK)
            var off = 0L
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                send(linkedMapOf("t" to "chunk", "off" to off), buf, n)
                off += n
            }
        }
        send(linkedMapOf("t" to "end"))
    }

    /** Terima potongan sampai "end"; null bila tidak ada isi. */
    fun recvFile(dir: File): File? {
        dir.mkdirs()
        var out: File? = null
        var stream: java.io.OutputStream? = null
        try {
            while (true) {
                val m = recv()
                when (m.type) {
                    "chunk" -> {
                        if (stream == null) {
                            out = File(dir, "terima-${System.nanoTime()}.wav")
                            stream = out.outputStream().buffered()
                        }
                        stream!!.write(m.data)
                    }
                    "end" -> return out
                    "err" -> throw SyncRefused(m.str("msg"))
                    else -> error("Pesan tak terduga: ${m.type}")
                }
            }
        } catch (e: Throwable) {
            stream?.close(); stream = null; out?.delete()
            throw e
        } finally {
            stream?.close()
        }
    }

    override fun close() { runCatching { socket.close() } }

    private fun crypt(mode: Int, key: SecretKeySpec, ctr: Long, data: ByteArray): ByteArray {
        val iv = ByteBuffer.allocate(12).putInt(0).putLong(ctr).array()
        return Cipher.getInstance("AES/GCM/NoPadding").run { init(mode, key, GCMParameterSpec(128, iv)); doFinal(data) }
    }

    companion object { private val EMPTY = ByteArray(0) }
}

class SyncRefused(message: String) : Exception(message)
