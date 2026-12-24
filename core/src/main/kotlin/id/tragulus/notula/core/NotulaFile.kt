package id.tragulus.notula.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Format berkas .notula: satu zip berisi audio + meta.json + transcript.json +
 * speakers.json + notes.json (+ photos/ untuk mode lapangan).
 * Kunci pertukaran HP <-> Mac (Tahap M1/M3 rencana Mac).
 */
object NotulaFile {
    const val FORMAT_VERSION = 1
    const val EXTENSION = "notula"

    fun write(document: NotulaDocument, audio: File?, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zip ->
            for ((name, bytes) in entries(document)) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            if (audio != null && audio.isFile) {
                zip.putNextEntry(ZipEntry(document.meta.audioEntry))
                audio.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Notula 0.3.0: dokumen tanpa audio sebagai byte .notula, untuk sinkron HP–komputer. */
    fun toBytes(document: NotulaDocument): ByteArray =
        java.io.ByteArrayOutputStream().also { write(document, null, it) }.toByteArray()

    fun fromBytes(bytes: ByteArray): NotulaDocument = read(java.io.ByteArrayInputStream(bytes))

    /** Isi JSON dokumen per berkas, urutan tetap; dipakai [write] dan sidik isi sinkron. */
    internal fun entries(document: NotulaDocument): List<Pair<String, ByteArray>> {
        val list = ArrayList<Pair<String, ByteArray>>()
        fun entry(name: String, bytes: ByteArray) { list.add(name to bytes) }
        run {
            val m = document.meta
            entry("meta.json", Json.stringify(
                linkedMapOf(
                    "formatVersion" to m.formatVersion,
                    "title" to m.title,
                    "createdAtEpochMs" to m.createdAtEpochMs,
                    "durationMs" to m.durationMs,
                    "sourceDevice" to m.sourceDevice,
                    "audioEntry" to m.audioEntry,
                ),
            ).toByteArray(Charsets.UTF_8))
            entry("transcript.json", Json.stringify(
                document.segments.map {
                    linkedMapOf<String, Any?>(
                        "startMs" to it.startMs, "endMs" to it.endMs, "text" to it.text,
                        "speakerId" to it.speakerId, "source" to it.source,
                        // 0.3.4: ditulis hanya bila benar, supaya sidik sinkron rekaman lama tidak berubah.
                    ).apply { if (it.edited) put("edited", true) }
                },
            ).toByteArray(Charsets.UTF_8))
            entry("speakers.json", Json.stringify(
                document.speakers.map {
                    linkedMapOf(
                        "id" to it.id, "name" to it.name,
                        "embedding" to it.embedding?.toList(),
                    )
                },
            ).toByteArray(Charsets.UTF_8))
            val n = document.notes
            entry("notes.json", Json.stringify(
                linkedMapOf(
                    "summary" to n.summary,
                    "language" to n.language,
                    "decisions" to n.decisions,
                    "actionItems" to n.actionItems.map {
                        linkedMapOf(
                            "text" to it.text, "owner" to it.owner,
                            "dueEpochMs" to it.dueEpochMs, "done" to it.done, "dueText" to it.dueText,
                        )
                    },
                    "fieldNotes" to n.fieldNotes.map {
                        linkedMapOf(
                            "atMs" to it.atMs, "text" to it.text,
                            "photoEntry" to it.photoEntry,
                            "latitude" to it.latitude, "longitude" to it.longitude,
                        )
                    },
                ),
            ).toByteArray(Charsets.UTF_8))
        }
        return list
    }

    /** Baca dokumen; audio tidak dimuat ke memori, ekstrak terpisah lewat [extractAudio]. */
    fun read(input: InputStream): NotulaDocument {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(input.buffered()).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (!e.isDirectory && e.name.endsWith(".json")) entries[e.name] = zip.readBytes()
                e = zip.nextEntry
            }
        }
        val metaJson = entries["meta.json"]?.toString(Charsets.UTF_8)
            ?: error("Berkas .notula tidak valid: meta.json hilang")
        val m = Json.parse(metaJson).asObject()
        val meta = RecordingMeta(
            formatVersion = m["formatVersion"].asLong().toInt(),
            title = m["title"].asString(),
            createdAtEpochMs = m["createdAtEpochMs"].asLong(),
            durationMs = m["durationMs"].asLong(),
            sourceDevice = m["sourceDevice"].asString(),
            audioEntry = m["audioEntry"].asString().ifBlank { "audio.wav" },
        )
        require(meta.formatVersion <= FORMAT_VERSION) {
            "Format .notula versi ${meta.formatVersion} lebih baru dari yang didukung ($FORMAT_VERSION). Perbarui Kerani."
        }
        val segments = entries["transcript.json"]?.let {
            Json.parse(it.toString(Charsets.UTF_8)).asList().map { raw ->
                val o = raw.asObject()
                TranscriptSegment(
                    startMs = o["startMs"].asLong(),
                    endMs = o["endMs"].asLong(),
                    text = o["text"].asString(),
                    speakerId = o["speakerId"].asLongOrNull()?.toInt(),
                    source = o["source"].asString().ifBlank { "live" },
                    edited = o["edited"].asBoolean(),
                )
            }
        } ?: emptyList()
        val speakers = entries["speakers.json"]?.let {
            Json.parse(it.toString(Charsets.UTF_8)).asList().map { raw ->
                val o = raw.asObject()
                Speaker(
                    id = o["id"].asLong().toInt(),
                    name = o["name"].asString(),
                    embedding = o["embedding"]?.asList()
                        ?.mapNotNull { v -> (v as? Number)?.toFloat() }
                        ?.takeIf { l -> l.isNotEmpty() }?.toFloatArray(),
                )
            }
        } ?: emptyList()
        val notes = entries["notes.json"]?.let {
            val o = Json.parse(it.toString(Charsets.UTF_8)).asObject()
            MeetingNotes(
                summary = o["summary"].asString(),
                language = o["language"].asString().ifBlank { "id" },
                decisions = o["decisions"].asList().map { d -> d.asString() },
                actionItems = o["actionItems"].asList().map { raw ->
                    val a = raw.asObject()
                    ActionItem(
                        text = a["text"].asString(),
                        owner = a["owner"].asString(),
                        dueEpochMs = a["dueEpochMs"].asLongOrNull(),
                        done = a["done"].asBoolean(),
                        dueText = a["dueText"].asString(),
                    )
                },
                fieldNotes = o["fieldNotes"].asList().map { raw ->
                    val f = raw.asObject()
                    FieldNote(
                        atMs = f["atMs"].asLong(),
                        text = f["text"].asString(),
                        photoEntry = f["photoEntry"] as? String,
                        latitude = f["latitude"].asDoubleOrNull(),
                        longitude = f["longitude"].asDoubleOrNull(),
                    )
                },
            )
        } ?: MeetingNotes()
        return NotulaDocument(meta, segments, speakers, notes)
    }

    /** Ekstrak entri audio ke [dest]; kembalikan false bila tidak ada audio di dalam zip. */
    fun extractAudio(input: InputStream, audioEntry: String, dest: File): Boolean {
        ZipInputStream(input.buffered()).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (e.name == audioEntry && !e.isDirectory) {
                    dest.parentFile?.mkdirs()
                    dest.outputStream().use { zip.copyTo(it) }
                    return true
                }
                e = zip.nextEntry
            }
        }
        return false
    }
}
