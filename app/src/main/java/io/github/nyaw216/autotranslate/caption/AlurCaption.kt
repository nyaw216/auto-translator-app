package io.github.nyaw216.autotranslate.caption

import android.content.Context
import android.os.Process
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
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.Executors

/**
 * Dari suara sampai terjemahan: dipotong per ucapan, dibaca, lalu diterjemahkan sambil ditulis.
 * [tampil] dipanggil di thread utama dengan teks asli dan terjemahannya sejauh ini.
 */
class AlurCaption(private val ctx: Context, private val tampil: (asli: String, jadi: String, selesai: Boolean) -> Unit) {
    private class Ucapan(val suara: FloatArray, val dipaksa: Boolean)
    private class Terbaca(val teks: String, val detik: Float, val potongMs: Long, val bacaMs: Long)

    private val pemotong = PemotongSuara()
    /** HP yang tidak sanggup mengejar melewati ucapan terlama. Lebih baik ada yang hilang daripada captionnya makin tertinggal. */
    private val ucapan = Channel<Ucapan>(4, BufferOverflow.DROP_OLDEST)
    private val terbaca = Channel<Terbaca>(Channel.UNLIMITED)
    private val vad by lazy { Vad(ctx.assets, VadModelConfig(SileroVadModelConfig(model = "silero_vad.onnx"), sampleRate = HZ, numThreads = 1)) }
    private var bahasaTerakhir = "en"
    @Volatile private var siap = false
    @Volatile private var bicaraMs = 0L

    /** Dipanggil thread perekam, setiap kali [JENDELA] sampel. */
    fun masuk(suara: FloatArray) {
        if (!siap) return
        pemotong.tambah(suara, vad.compute(suara))?.let { ucapan.trySend(Ucapan(it, pemotong.dipaksa)) }
        if (pemotong.bicara) bicaraMs = SystemClock.elapsedRealtime()
    }

    /** Setelah thread perekam berhenti. */
    fun lepas() = vad.release()

    /** Berjalan sampai dibatalkan. Membaca memakai CPU dan menerjemahkan memakai GPU, jadi keduanya jalan bersamaan. */
    suspend fun jalan(saatSiap: () -> Unit) = coroutineScope {
        launch {
            // Selagi video di depan, aplikasi ini di belakang dan kebagian CPU sisa. Prioritasnya menurun ke thread milik model.
            Executors.newSingleThreadExecutor { Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY); it.run() }, "baca") }
                .asCoroutineDispatcher().use { withContext(it) { baca(saatSiap) } }
        }
        launch(Dispatchers.Default) { terjemahkan() }
    }

    private suspend fun baca(saatSiap: () -> Unit) {
        val pendengar = Pendengar(ctx.folderModel())
        try {
            Gemma.mulaiCaption(ctx)
            siap = true
            withContext(Dispatchers.Main) { saatSiap() }
            val pengumpul = PengumpulKalimat()
            while (true) {
                val u = if (pengumpul.kosong) ucapan.receive() else withTimeoutOrNull(200) { ucapan.receive() }
                // Orangnya berhenti bicara: kalimat yang menggantung pun harus tampil.
                val tuntas = if (u != null) pengumpul.tambah(u.suara, pendengar.dengar(u.suara), u.dipaksa) else SystemClock.elapsedRealtime() - bicaraMs > 700
                if (!tuntas || pengumpul.kosong) continue
                val mulai = SystemClock.elapsedRealtime()
                val k = pengumpul.ambil()
                // Dibaca sekali lagi secara utuh: kata di sambungan potongan sering salah dengar.
                val teks = bersihkanGagap(if (k.potongan > 1) pendengar.ulang(k.suara).ifBlank { k.teks } else k.teks)
                if (teks.count { it.isLetter() } >= 4) terbaca.send(Terbaca(teks, k.suara.size / HZ.toFloat(), mulai, SystemClock.elapsedRealtime() - mulai))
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
                Log.i(TAG, "caption: ucapan ${"%.1f".format(u.last().detik)} dtk, baca ulang ${u.last().bacaMs} ms, mulai ${(if (awalMs > 0) awalMs else kini) - u.last().potongMs} ms, lengkap ${kini - u.last().potongMs} ms, digabung ${u.size}")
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
    private val pemilih = PemilihTelinga()
    private var sejakPeriksa = PERIKSA

    fun dengar(suara: FloatArray): String {
        val detik = suara.size / HZ.toFloat()
        if (jepang == null) return baca(umum, suara)
        // Kedua model hanya diadu sesekali, atau saat hasil yang sedang dipakai mencurigakan.
        val satu = when (pemilih.pilihan) { Telinga.UMUM -> baca(umum, suara); Telinga.JEPANG -> baca(jepang, suara); Telinga.LAIN -> "" }
        if (sejakPeriksa < PERIKSA && meyakinkan(detik, pemilih.pilihan, satu)) { sejakPeriksa++; return satu }
        val a = if (pemilih.pilihan == Telinga.UMUM) satu else baca(umum, suara)
        val b = if (pemilih.pilihan == Telinga.JEPANG) satu else baca(jepang, suara)
        sejakPeriksa = 0
        return when (pemilih.putuskan(detik, a, b)) {
            Telinga.JEPANG -> b
            Telinga.UMUM -> a
            Telinga.LAIN -> lain.value?.let { baca(it, suara) } ?: a
        }
    }

    /** Membaca lagi dengan model yang terakhir dipilih. */
    fun ulang(suara: FloatArray): String = when (pemilih.pilihan) {
        Telinga.UMUM -> baca(umum, suara)
        Telinga.JEPANG -> baca(jepang ?: umum, suara)
        Telinga.LAIN -> lain.value?.let { baca(it, suara) }.orEmpty()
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
