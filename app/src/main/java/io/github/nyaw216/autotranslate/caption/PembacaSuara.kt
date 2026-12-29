package io.github.nyaw216.autotranslate.caption

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import io.github.nyaw216.autotranslate.onnx
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cohere Transcribe 2.0 nano: 14 bahasa yang dikenalinya sendiri, bertanda baca, dan gumamannya sudah dibuang.
 * Bobotnya 4-bit: di Dimensity 9500 satu utas sudah secepat tiga utas versi 8-bit, dengan sepertiga tenaga CPU-nya.
 * @param folder berisi encoder.int4.onnx dan decoder.int4.onnx (dari scripts/ringkas_cohere.py), serta tokens.txt
 */
class PembacaSuara(private val folder: File, utas: Int = 1) : AutoCloseable {
    private val env = onnx
    private fun muat(nama: String, utas: Int): OrtSession =
        OrtSession.SessionOptions().use { it.setIntraOpNumThreads(utas); env.createSession(File(folder, nama).path, it) }
    private val pengode = muat("encoder.int4.onnx", utas)
    private val pengurai = muat("decoder.int4.onnx", 1)
    private val kosakata = File(folder, "tokens.txt").readLines().map { it.substringBeforeLast(' ') }
    private val perintah = listOf("\u2581", "<|startofcontext|>", "<|startoftranscript|>", "<|pnc|>", "<|clean|>", "<|unklang|>").map { kosakata.indexOf(it).toLong() }.toLongArray()

    /**
     * [tebakan] adalah token bacaan sebelumnya untuk suara yang berawal sama. Token yang memang sama cukup diperiksa sekaligus,
     * tidak ditulis satu per satu. Hasilnya persis sama dengan tanpa tebakan, dengan separuh langkah.
     */
    fun baca(suara: FloatArray, tebakan: List<Int> = emptyList()): Dengaran {
        val ciri = logMel(suara)
        val token = mutableListOf<Int>(); val puncak = mutableListOf<Float>()
        // Paling cepat pun orang bicara di bawah 12 token per detik. Batas ini juga menghentikan model yang berputar-putar.
        val panjang = perintah.size + 16 + suara.size * 12 / 16_000
        tensor(seragamkan(ciri), 1, MEL.toLong(), ciri.size.toLong()).use { mel ->
            pengode.run(mapOf("mel" to mel)).use { sandi ->
                var lalu: OrtSession.Result? = null
                val k = tensor(FloatArray(LAPIS * 4 * panjang * 128), LAPIS.toLong(), 1, 4, panjang.toLong(), 128)
                try {
                    var masuk = perintah + tebakan.take(maxOf(0, panjang - perintah.size - 1)).map { it.toLong() }
                    var terkaan = masuk.size - perintah.size // banyaknya tebakan di ujung [masuk]
                    var letak = 0
                    menulis@ while (letak + masuk.size < panjang) {
                        val baru = OnnxTensor.createTensor(env, LongBuffer.wrap(masuk), longArrayOf(1, masuk.size.toLong())).use { t ->
                            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(letak.toLong())), longArrayOf()).use { o ->
                                pengurai.run(
                                    mapOf(
                                        "tokens" to t, "offset" to o,
                                        "in_n_layer_self_k_cache" to (lalu?.ambil("out_n_layer_self_k_cache") ?: k),
                                        "in_n_layer_self_v_cache" to (lalu?.ambil("out_n_layer_self_v_cache") ?: k),
                                        "n_layer_cross_k" to sandi.ambil("n_layer_cross_k"), "n_layer_cross_v" to sandi.ambil("n_layer_cross_v"),
                                    ),
                                )
                            }
                        }
                        lalu?.close(); lalu = baru
                        val nilai = baru.ambil("logits").floatBuffer
                        // Kepala perhatian pertama menunjuk bagian suara yang sedang ditulis.
                        val p = baru.ambil("perhatian")
                        val lebar = p.info.shape[3].toInt(); val tunjuk = p.floatBuffer
                        var baris = masuk.size - 1 - terkaan
                        while (true) {
                            val terpilih = nilai.terbesar(baris * kosakata.size, kosakata.size)
                            if (terpilih == SELESAI) break@menulis
                            puncak += tunjuk.terbesar(baris * lebar, lebar) * suara.size / 16_000f / lebar
                            token += terpilih
                            if (masuk.getOrNull(++baris) != terpilih.toLong()) break
                        }
                        letak += baris // ingatan model sesudah titik ini berisi tebakan yang salah, dan akan ditimpa
                        masuk = longArrayOf(token.last().toLong())
                        terkaan = 0
                    }
                } finally {
                    lalu?.close(); k.close()
                }
            }
        }
        return Dengaran(tulisan(token), puncak.toFloatArray(), token)
    }

    /** Tulisan sampai tiap token. Aksara yang jarang dipakai dipecah menjadi beberapa token byte, misalnya <0xE4>. */
    private fun tulisan(token: List<Int>): List<String> {
        val isi = ByteArrayOutputStream()
        return token.map { i ->
            val t = kosakata[i]
            when {
                t.startsWith("<|") -> Unit
                BYTE.matches(t) -> isi.write(t.substring(3, 5).toInt(16))
                else -> isi.write(t.replace('\u2581', ' ').toByteArray())
            }
            isi.toString("UTF-8").trimStart()
        }
    }

    private fun tensor(x: FloatArray, vararg bentuk: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), bentuk)
    private fun OrtSession.Result.ambil(nama: String) = get(nama).get() as OnnxTensor
    private fun FloatBuffer.terbesar(awal: Int, banyak: Int): Int {
        var j = 0
        for (i in 1 until banyak) if (get(awal + i) > get(awal + j)) j = i
        return j
    }

    override fun close() { pengode.close(); pengurai.close() }

    private companion object {
        const val SELESAI = 3
        const val LAPIS = 4
        val BYTE = Regex("<0x[0-9A-Fa-f]{2}>")
    }
}

private const val MEL = 128
private const val FFT = 512
private const val LANGKAH = 160

/** Ciri suara gaya NeMo per 10 milidetik: pra-penekanan 0,97, jendela Hann 25 ms, 128 pita mel, logaritma. */
internal fun logMel(suara: FloatArray): Array<FloatArray> {
    val re = DoubleArray(FFT); val im = DoubleArray(FFT); val daya = DoubleArray(FFT / 2 + 1)
    return Array(suara.size / LANGKAH) { b ->
        for (i in 0 until FFT) {
            val j = b * LANGKAH - FFT / 2 + i
            re[i] = if (j !in suara.indices || HANN[i] == 0.0) 0.0 else HANN[i] * (suara[j] - if (j > 0) 0.97 * suara[j - 1] else 0.0)
            im[i] = 0.0
        }
        fourier(re, im)
        for (i in daya.indices) daya[i] = re[i] * re[i] + im[i] * im[i]
        FloatArray(MEL) { m -> val p = PITA[m]; var s = 0.0; for (i in p.bobot.indices) s += p.bobot[i] * daya[p.awal + i]; ln(s + GUARD).toFloat() }
    }
}

/** Tiap pita dibuat berata-rata nol dan bersimpangan satu, lalu disusun per pita seperti yang diminta modelnya. */
private fun seragamkan(c: Array<FloatArray>) = FloatArray(MEL * c.size).also { h ->
    for (m in 0 until MEL) {
        val rata = c.sumOf { it[m].toDouble() } / c.size
        val simpang = sqrt(c.sumOf { (it[m] - rata) * (it[m] - rata) } / maxOf(1, c.size - 1)) + 1e-5
        for (b in c.indices) h[m * c.size + b] = ((c[b][m] - rata) / simpang).toFloat()
    }
}

private const val GUARD = 1.0 / (1 shl 24)
private val HANN = DoubleArray(FFT) { i -> if (i in 56 until 456) 0.5 - 0.5 * cos(2 * PI * (i - 56) / 399) else 0.0 }

private class Pita(val awal: Int, val bobot: DoubleArray)

private val PITA: List<Pita> = run {
    fun keMel(f: Double) = if (f < 1000) f * 3 / 200 else 15 + ln(f / 1000) * 27 / ln(6.4)
    fun keHz(m: Double) = if (m < 15) m * 200 / 3 else 1000 * exp((m - 15) * ln(6.4) / 27)
    val t = DoubleArray(MEL + 2) { keHz(keMel(8000.0) * it / (MEL + 1)) }
    List(MEL) { m ->
        val semua = DoubleArray(FFT / 2 + 1) { val f = it * 16_000.0 / FFT; maxOf(0.0, minOf((f - t[m]) / (t[m + 1] - t[m]), (t[m + 2] - f) / (t[m + 2] - t[m + 1]))) * 2 / (t[m + 2] - t[m]) }
        val awal = semua.indexOfFirst { it > 0 }.coerceAtLeast(0)
        Pita(awal, semua.copyOfRange(awal, semua.indexOfLast { it > 0 }.coerceAtLeast(awal) + 1))
    }
}

private val COS = DoubleArray(FFT / 2) { cos(2 * PI * it / FFT) }
private val SIN = DoubleArray(FFT / 2) { -sin(2 * PI * it / FFT) }

/** Transformasi Fourier cepat di tempat. */
private fun fourier(re: DoubleArray, im: DoubleArray) {
    var j = 0
    for (i in 1 until FFT) {
        var b = FFT shr 1
        while (j and b != 0) { j = j xor b; b = b shr 1 }
        j = j or b
        if (i < j) { re[i] = re[j].also { re[j] = re[i] }; im[i] = im[j].also { im[j] = im[i] } }
    }
    var lebar = 2
    while (lebar <= FFT) {
        val h = lebar / 2; val lompat = FFT / lebar
        for (a in 0 until FFT step lebar) for (k in 0 until h) {
            val c = COS[k * lompat]; val s = SIN[k * lompat]; val x = a + k; val y = x + h
            val r = re[y] * c - im[y] * s; val i = re[y] * s + im[y] * c
            re[y] = re[x] - r; im[y] = im[x] - i; re[x] += r; im[x] += i
        }
        lebar *= 2
    }
}
