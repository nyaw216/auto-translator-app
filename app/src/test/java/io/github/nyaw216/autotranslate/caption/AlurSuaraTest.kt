package io.github.nyaw216.autotranslate.caption

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import io.github.nyaw216.autotranslate.HZ
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import javax.sound.sampled.AudioSystem

/**
 * Suara sungguhan lewat model aslinya. Hanya jalan bila berkasnya ada:
 * AUTOTRANSLATE_COHERE=folder model, AUTOTRANSLATE_WAV=daftar berkas wav 16 kHz dipisah titik koma. Kalimatnya ditulis ke <wav>.kalimat.txt.
 */
class AlurSuaraTest {
    @Test fun `podcast sungguhan menjadi kalimat`() {
        val folder = System.getenv("AUTOTRANSLATE_COHERE")?.let(::File); val wav = System.getenv("AUTOTRANSLATE_WAV").orEmpty()
        assumeTrue(folder?.exists() == true && wav.isNotEmpty())
        PembacaSuara(folder!!).use { pembaca ->
            for (berkas in wav.split(';')) {
                val y = AudioSystem.getAudioInputStream(File(berkas)).use { it.readAllBytes() }.let { b -> FloatArray(b.size / 2) { ((b[2 * it + 1].toInt() shl 8) or (b[2 * it].toInt() and 255)) / 32768f } }
                val p = Pemenggal(); val silero = Silero()
                val hasil = StringBuilder(); var bacaMs = 0L; var kali = 0
                for (i in 0..y.size - JENDELA step JENDELA) {
                    val x = y.copyOfRange(i, i + JENDELA)
                    if (!p.tambah(x, silero.nilai(x))) continue
                    val foto = p.potret()!!
                    val t = System.nanoTime()
                    val d = foto.sudah ?: pembaca.baca(foto.suara).also { val ms = (System.nanoTime() - t) / 1_000_000; bacaMs += ms; kali++; p.jarak = (ms * 3 / 1000f).coerceIn(1.2f, 4f) }
                    val k = p.putuskan(foto, d) ?: continue
                    if (layakTampil(k.teks)) hasil.appendLine("%.1f\t%.1f\t%.1f\t%s".format(java.util.Locale.ROOT, (i + JENDELA) / HZ.toFloat() - k.lewat - k.detik, k.detik, k.lewat, k.teks))
                }
                hasil.appendLine("# dibaca $kali kali, beban ${"%.3f".format(bacaMs / 1000.0 / (y.size / HZ.toDouble()))}")
                File("$berkas.kalimat.txt").writeText(hasil.toString())
                assertTrue(hasil.lines().size > 5)
            }
        }
    }

    /** Pendeteksi suara yang sama dengan di aplikasi, tetapi lewat onnxruntime supaya bisa jalan di laptop. */
    private class Silero {
        private val env = OrtEnvironment.getEnvironment()
        private val s = env.createSession("src/main/assets/silero_vad.onnx")
        private var h = FloatArray(128); private var c = FloatArray(128)
        fun nilai(x: FloatArray): Float {
            fun t(a: FloatArray, vararg b: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(a), b)
            val masuk = s.inputNames.associateWith { n ->
                when (n) { "x", "input" -> t(x, 1, JENDELA.toLong()); "h" -> t(h, 2, 1, 64); "c" -> t(c, 2, 1, 64); else -> OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(16_000)), longArrayOf()) }
            }
            return s.run(masuk).use { r ->
                fun ambil(i: Int) = (r[i] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) }
                h = ambil(1); c = ambil(2); ambil(0)[0]
            }
        }
    }
}
