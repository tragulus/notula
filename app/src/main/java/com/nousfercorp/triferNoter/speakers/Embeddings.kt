package com.nousfercorp.triferNoter.speakers

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Operasi sederhana untuk sidik suara (vektor float) yang disimpan sebagai BLOB. */
object Embeddings {
    fun toBytes(v: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        v.forEach { buf.putFloat(it) }
        return buf.array()
    }

    fun fromBytes(b: ByteArray): FloatArray {
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(b.size / 4) { buf.getFloat() }
    }

    fun normalize(v: FloatArray): FloatArray {
        var n = 0.0
        for (x in v) n += x * x
        val len = sqrt(n).toFloat()
        return if (len <= 0f) v else FloatArray(v.size) { v[it] / len }
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return -1f
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val d = sqrt(na) * sqrt(nb)
        return if (d <= 0.0) -1f else (dot / d).toFloat()
    }

    /** Rata-rata berbobot: [a] sudah mewakili [weightA] sampel. Hasil dinormalisasi. */
    fun merge(a: FloatArray, weightA: Int, b: FloatArray): FloatArray {
        if (a.size != b.size) return normalize(b)
        val na = normalize(a)
        val nb = normalize(b)
        val w = weightA.coerceAtLeast(1).toFloat()
        return normalize(FloatArray(a.size) { (na[it] * w + nb[it]) / (w + 1f) })
    }
}
