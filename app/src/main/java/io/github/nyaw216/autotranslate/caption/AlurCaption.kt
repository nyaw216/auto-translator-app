package io.github.nyaw216.autotranslate.caption

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import io.github.nyaw216.autotranslate.Gemma
import io.github.nyaw216.autotranslate.HZ
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.baca.bahasaTiapBlok
import io.github.nyaw216.autotranslate.folderModel
import io.github.nyaw216.autotranslate.muatParakeet
import io.github.nyaw216.autotranslate.muatParakeetJepang
import io.github.nyaw216.autotranslate.muatQwen3
import io.github.nyaw216.autotranslate.terjemahCepat
import io.github.nyaw216.autotranslate.tunggu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Dari suara sampai terjemahan: dipotong per ucapan, dibaca, lalu diterjemahkan sambil ditulis.
 * [tampil] dipanggil di thread utama dengan teks asli dan terjemahannya sejauh ini.
 */
class AlurCaption(private val ctx: Context, private val tampil: (asli: String, jadi: String, selesai: Boolean) -> Unit) {
    private class Ucapan(val suara: FloatArray, val potongMs: Long) { val detik get() = suara.size / HZ.toFloat() }
    private class Terbaca(val teks: String, val detik: Float, val potongMs: Long, val bacaMs: Long)

    private val pemotong = PemotongSuara()
    /** HP yang tidak sanggup mengejar melewati ucapan terlama. Lebih baik ada yang hilang daripada captionnya makin tertinggal. */
    private val ucapan = Channel<Ucapan>(3, BufferOverflow.DROP_OLDEST)
    private val terbaca = Channel<Terbaca>(Channel.UNLIMITED)
    private val vad by lazy { Vad(ctx.assets, VadModelConfig(SileroVadModelConfig(model = "silero_vad.onnx"), sampleRate = HZ, numThreads = 1)) }
    private var bahasaTerakhir = "en"
    @Volatile private var siap = false

    /** Dipanggil thread perekam, setiap kali [JENDELA] sampel. */
    fun masuk(suara: FloatArray) {
        if (!siap) return
        pemotong.tambah(suara, vad.compute(suara))?.let { ucapan.trySend(Ucapan(it, SystemClock.elapsedRealtime())) }
    }

    /** Setelah thread perekam berhenti. */
    fun lepas() = vad.release()

    /** Berjalan sampai dibatalkan. Membaca memakai CPU dan menerjemahkan memakai GPU, jadi keduanya jalan bersamaan. */
    suspend fun jalan(saatSiap: () -> Unit) = coroutineScope {
        launch(Dispatchers.Default) { baca(saatSiap) }
        launch(Dispatchers.Default) { terjemahkan() }
    }

    private suspend fun baca(saatSiap: () -> Unit) {
        val pendengar = Pendengar(ctx.folderModel())
        try {
            Gemma.mulaiCaption(ctx)
            siap = true
            withContext(Dispatchers.Main) { saatSiap() }
            for (u in ucapan) {
                val mulai = SystemClock.elapsedRealtime()
                val teks = bersihkanGagap(pendengar.dengar(u.suara))
                if (teks.any { it.isLetter() }) terbaca.send(Terbaca(teks, u.detik, u.potongMs, SystemClock.elapsedRealtime() - mulai))
            }
        } finally {
            pendengar.close()
        }
    }

    private suspend fun terjemahkan() {
        LanguageIdentification.getClient().use { penebak ->
            var teks = ""
            var sejauhIni = ""
            for (pertama in terbaca) try {
                sejauhIni = ""
                // Yang menumpuk, misalnya selama Mode Teks dipakai, digabung menjadi satu permintaan. Yang terlalu lama dilewati.
                val u = terbaru(generateSequence(pertama) { terbaca.tryReceive().getOrNull() }.toList()) { it.teks.length }
                teks = u.joinToString(" ") { it.teks }
                val tebakan = penebak.identifyLanguage(teks).tunggu()
                val bahasa = bahasaTiapBlok(listOf(teks), listOf(if (tebakan == "und" || teks.length < 12) bahasaTerakhir else tebakan)).single() ?: continue // sudah bahasa Indonesia
                bahasaTerakhir = bahasa
                var awalMs = 0L
                withContext(Dispatchers.Main) { tampil(teks, "", false) }
                val jadi = if (Gemma.ada(ctx)) Gemma.sambung(ctx, teks) { t ->
                    if (awalMs == 0L) awalMs = SystemClock.elapsedRealtime()
                    sejauhIni = t
                    withContext(Dispatchers.Main) { tampil(teks, t, false) }
                } else withContext(Dispatchers.Main) { var h = ""; terjemahCepat(listOf(teks to bahasa)) { _, t -> h = t }; h }
                withContext(Dispatchers.Main) { tampil(teks, jadi, true) }
                // Hanya waktu. Isi ucapan tidak pernah masuk log.
                val kini = SystemClock.elapsedRealtime()
                Log.i(TAG, "caption: ucapan ${"%.1f".format(u.last().detik)} dtk, baca ${u.last().bacaMs} ms, mulai ${(if (awalMs > 0) awalMs else kini) - u.last().potongMs} ms, lengkap ${kini - u.last().potongMs} ms, digabung ${u.size}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "caption: satu ucapan gagal", e)
                withContext(Dispatchers.Main) { tampil(teks, sejauhIni, true) } // yang sudah tampil dianggap selesai
            }
        }
    }
}

/** Memilih model pembaca suara menurut bahasa yang sedang diucapkan. Tidak aman dipakai dari dua thread. */
private class Pendengar(private val folder: File) : AutoCloseable {
    private val umum = muatParakeet(File(folder, "parakeet"))
    private val jepang = File(folder, "parakeet-ja").takeIf { it.exists() }?.let(::muatParakeetJepang)
    private val lain = lazy { File(folder, "qwen3").takeIf { it.exists() }?.let { muatQwen3(folder, 4) } }
    private var pilihan = Telinga.UMUM
    private var sejakPeriksa = PERIKSA

    fun dengar(suara: FloatArray): String {
        val detik = suara.size / HZ.toFloat()
        if (jepang == null) return baca(umum, suara)
        // Bahasanya jarang berganti di tengah video, jadi kedua model hanya diadu sesekali atau saat hasilnya mencurigakan.
        if (sejakPeriksa++ < PERIKSA) {
            val teks = if (pilihan == Telinga.JEPANG) baca(jepang, suara) else baca(umum, suara)
            if (meyakinkan(detik, pilihan, teks)) return teks
        }
        // Bisa membaca ulang ucapan yang sama sekali lagi. Biayanya kecil: sekitar 0,1 detik.
        val a = baca(umum, suara); val b = baca(jepang, suara)
        val baru = pilihTelinga(detik, a, b)
        if (baru != Telinga.LAIN) { sejakPeriksa = if (baru == pilihan) 0 else PERIKSA - 1; pilihan = baru }
        return when (baru) {
            Telinga.JEPANG -> b
            Telinga.UMUM -> a
            // Ucapan pendek sering hanya "hmm". Model besar dipanggil bila ucapannya cukup panjang tetapi keduanya tidak paham.
            Telinga.LAIN -> if (detik < 2f) (if (pilihan == Telinga.JEPANG) b else a) else lain.value?.let { baca(it, suara) }.orEmpty()
        }
    }

    private fun baca(r: OfflineRecognizer, suara: FloatArray): String {
        val s = r.createStream()
        try {
            s.acceptWaveform(suara, HZ)
            r.decode(s)
            return r.getResult(s).text.trim()
        } finally {
            s.release()
        }
    }

    override fun close() {
        umum.release()
        jepang?.release()
        if (lain.isInitialized()) lain.value?.release()
    }

    private companion object { const val PERIKSA = 6 }
}
