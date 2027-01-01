package com.nousfercorp.triferNoter.audio

/**
 * Resampler streaming dengan rata-rata area (box filter). Cukup baik untuk ucapan: menurunkan 44,1/48 kHz
 * ke 16 kHz tanpa aliasing berarti, dan menaikkan 8 kHz ke 16 kHz (zero-order hold).
 *
 * Rasio bulat (48→16, 32→16, 16→16) dan setengah (8→16) memakai jalur cepat tanpa loop Double per sampel:
 * hasil sama dengan jalur umum, hanya akumulasi per kelompok. Impor berkas panjang 48 kHz menyentuh
 * ratusan juta sampel, jadi jalur umum per sampel terasa.
 */
class Resampler(srcRate: Int, dstRate: Int) {
    private val ratio = srcRate.toDouble() / dstRate // sampel sumber per sampel keluaran

    /** Kelompok rata-rata untuk rasio bulat; 0 = pakai jalur umum. */
    private val group = if (dstRate > 0 && srcRate % dstRate == 0) srcRate / dstRate else 0

    /** Ulangi tiap sampel (8→16 kHz). */
    private val repeat = if (dstRate == srcRate * 2) 2 else 0

    private var acc = 0.0
    private var remaining = ratio
    private var groupSum = 0.0
    private var groupCount = 0

    /** Ukuran buffer keluaran yang aman untuk [n] sampel masukan. */
    fun maxOutputFor(n: Int): Int = (n / ratio).toInt() + 2

    /** Proses [n] sampel dari [input]; tulis hasil ke [out]. Mengembalikan jumlah sampel keluaran. */
    fun process(input: FloatArray, n: Int, out: FloatArray): Int {
        if (repeat == 2) {
            var o = 0
            for (i in 0 until n) {
                out[o++] = input[i]
                out[o++] = input[i]
            }
            return o
        }
        if (group > 0) {
            var o = 0
            var i = 0
            // Selesaikan kelompok yang menggantung dari blok sebelumnya.
            while (groupCount > 0 && i < n) {
                groupSum += input[i++].toDouble()
                if (++groupCount == group) {
                    out[o++] = (groupSum / group).toFloat()
                    groupSum = 0.0
                    groupCount = 0
                }
            }
            while (i + group <= n) {
                var sum = 0.0
                for (k in 0 until group) sum += input[i + k].toDouble()
                out[o++] = (sum / group).toFloat()
                i += group
            }
            while (i < n) {
                groupSum += input[i++].toDouble()
                groupCount++
            }
            return o
        }
        var o = 0
        for (i in 0 until n) {
            var mass = 1.0
            val x = input[i].toDouble()
            while (mass > 1e-12) {
                val take = if (mass < remaining) mass else remaining
                acc += x * take
                mass -= take
                remaining -= take
                if (remaining <= 1e-9) {
                    out[o++] = (acc / ratio).toFloat()
                    acc = 0.0
                    remaining = ratio
                }
            }
        }
        return o
    }
}
