package io.github.nyaw216.autotranslate.baca

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import android.graphics.Bitmap
import java.nio.FloatBuffer
import kotlin.math.roundToInt

/**
 * ML Kit menemukan letak baris berhuruf Kiril (Rusia, Ukraina, Bulgaria), tetapi membacanya sebagai huruf Latin yang mirip.
 * Baris itu dibaca ulang dengan PP-OCRv5 eslav, 8 MB. Huruf Latin di antaranya juga terbaca.
 */
class BacaKiril(aset: AssetManager) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val sesi = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(2); env.createSession(aset.open("kiril.onnx").use { b -> b.readBytes() }, it) }
    private val aksara = listOf("") + aset.open("kiril.txt").bufferedReader().use { it.readLines() }.filter { it.isNotEmpty() } + " "

    /** Mengembalikan [p] apa adanya bila tiga baris terpanjangnya ternyata bukan Kiril. */
    fun sulih(gambar: Bitmap, p: List<Paragraf>): List<Paragraf> {
        val contoh = p.flatMap { it.baris }.filter { b -> b.teks.count { it.isLetter() } >= 4 && b.teks.all { it.code < 0x3000 } }.sortedByDescending { it.teks.length }.take(3)
        if (contoh.isEmpty() || contoh.count { b -> baca(gambar, b.kotak).let { (t, yakin) -> yakin >= 0.8f && kiril(t) } } * 2 <= contoh.size) return p
        return p.mapNotNull { q ->
            q.baris.map { b -> val (t, yakin) = baca(gambar, b.kotak); b.copy(teks = t, yakin = yakin) }.filter { it.teks.isNotEmpty() }.takeIf { it.isNotEmpty() }?.let(::Paragraf)
        }
    }

    private fun baca(gambar: Bitmap, k: Kotak): Pair<String, Float> {
        val kiri = (k.kiri - 4).coerceAtLeast(0); val atas = (k.atas - 2).coerceAtLeast(0)
        val lebar = minOf(k.kanan + 4, gambar.width) - kiri; val tinggi = minOf(k.bawah + 2, gambar.height) - atas
        if (lebar < 4 || tinggi < 4) return "" to 0f
        val w = (lebar * TINGGI / tinggi.toFloat()).roundToInt().coerceIn(16, 3_200)
        val px = IntArray(w * TINGGI)
        Bitmap.createScaledBitmap(Bitmap.createBitmap(gambar, kiri, atas, lebar, tinggi), w, TINGGI, true).getPixels(px, 0, w, 0, 0, w, TINGGI)
        val masuk = FloatArray(3 * px.size) { i -> (px[i % px.size] shr (8 * (i / px.size)) and 255) / 127.5f - 1 } // urutan biru, hijau, merah
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(masuk), longArrayOf(1, 3, TINGGI.toLong(), w.toLong())).use { x ->
            sesi.run(mapOf("x" to x)).use { hasil ->
                val h = hasil[0] as OnnxTensor
                val isi = h.floatBuffer; val langkah = h.info.shape[1].toInt(); val n = h.info.shape[2].toInt()
                val teks = StringBuilder(); var jumlah = 0f; var banyak = 0; var lalu = 0
                for (t in 0 until langkah) {
                    var j = 0
                    for (c in 1 until n) if (isi[t * n + c] > isi[t * n + j]) j = c
                    if (j != 0 && j != lalu) { teks.append(aksara[j]); jumlah += isi[t * n + j]; banyak++ }
                    lalu = j
                }
                teks.toString().trim() to if (banyak == 0) 0f else jumlah / banyak
            }
        }
    }

    override fun close() = sesi.close()

    private companion object { const val TINGGI = 48 }
}

/** Kebanyakan hurufnya Kiril. */
internal fun kiril(t: String) = t.count { it in '\u0400'..'\u04ff' } * 10 >= t.count { it.isLetter() } * 6 && t.any { it in '\u0400'..'\u04ff' }
