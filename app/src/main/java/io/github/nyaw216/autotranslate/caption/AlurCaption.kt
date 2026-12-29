package io.github.nyaw216.autotranslate.caption

import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import io.github.nyaw216.autotranslate.Gemma
import io.github.nyaw216.autotranslate.HZ
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.baca.bahasaTiapBlok
import io.github.nyaw216.autotranslate.folderModel
import io.github.nyaw216.autotranslate.terjemahCepat
import io.github.nyaw216.autotranslate.tujuan
import io.github.nyaw216.autotranslate.tunggu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * Dari suara sampai terjemahan: dibaca, dipenggal per kalimat, lalu diterjemahkan sambil ditulis.
 * [tampil] dipanggil di thread utama dengan teks asli dan terjemahannya sejauh ini.
 */
class AlurCaption(private val ctx: Context, private val tampil: (asli: String, jadi: String, selesai: Boolean) -> Unit) {
    private class Terbaca(val kalimat: Kalimat, val selesaiMs: Long, val bacaMs: Long)

    private val pemenggal = Pemenggal()
    private val perlu = Channel<Unit>(Channel.CONFLATED)
    private val terbaca = Channel<Terbaca>(Channel.UNLIMITED)
    private val vad by lazy { Vad(ctx.assets, VadModelConfig(SileroVadModelConfig(model = "silero_vad.onnx"), sampleRate = HZ, numThreads = 1)) }
    private var bahasaTerakhir = "en"
    @Volatile private var siap = false

    /** Dipanggil thread perekam, setiap kali [JENDELA] sampel. */
    fun masuk(suara: FloatArray) {
        if (!siap) return
        if (pemenggal.tambah(suara, vad.compute(suara))) perlu.trySend(Unit)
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
        PembacaSuara(File(ctx.folderModel(), "cohere")).use { pembaca ->
            Gemma.mulaiCaption(ctx)
            siap = true
            withContext(Dispatchers.Main) { saatSiap() }
            var tebakan = emptyList<Int>() // tulisan yang kemungkinan besar terulang di bacaan berikutnya
            for (isyarat in perlu) {
                val potret = pemenggal.potret() ?: continue
                val mulai = SystemClock.elapsedRealtime()
                val dengaran = potret.sudah ?: pembaca.baca(potret.suara, tebakan)
                val kini = SystemClock.elapsedRealtime()
                // Membaca paling banyak sepertiga waktu, supaya HP tidak panas dan videonya tetap lancar.
                if (potret.sudah == null) pemenggal.jarak = ((kini - mulai) * 3 / 1000f).coerceIn(1.2f, 4f)
                val k = pemenggal.putuskan(potret, dengaran)
                tebakan = dengaran.token.drop(k?.banyak ?: 0)
                if (k == null) continue
                if (layakTampil(k.teks)) terbaca.send(Terbaca(k, kini - (k.lewat * 1000).toLong(), kini - mulai))
            }
        }
    }

    private suspend fun terjemahkan() {
        LanguageIdentification.getClient().use { penebak ->
            var teks = ""
            var sejauhIni = ""
            for (pertama in terbaca) try {
                sejauhIni = ""
                // Yang menumpuk, misalnya selama Mode Teks dipakai, digabung menjadi satu permintaan. Yang terlalu lama dilewati.
                val u = terbaru(generateSequence(pertama) { terbaca.tryReceive().getOrNull() }.toList()) { it.kalimat.teks.length }
                teks = u.joinToString(" ") { it.kalimat.teks }
                val tujuan = ctx.tujuan // bisa diganti selagi berjalan
                val tebakan = penebak.identifyLanguage(teks).tunggu()
                val bahasa = bahasaTiapBlok(listOf(teks), listOf(if (tebakan == "und" || teks.length < 12) bahasaTerakhir else tebakan), tujuan).single()
                if (bahasa == null) { // sudah berbahasa tujuannya: cukup ditulis apa adanya, seperti CC biasa
                    withContext(Dispatchers.Main) { tampil(teks, teks, true) }
                    continue
                }
                bahasaTerakhir = bahasa
                var awalMs = 0L
                withContext(Dispatchers.Main) { tampil(teks, "", false) }
                val jadi = if (Gemma.ada(ctx)) Gemma.sambung(ctx, teks, tujuan) { t ->
                    if (awalMs == 0L) awalMs = SystemClock.elapsedRealtime()
                    sejauhIni = t
                    withContext(Dispatchers.Main) { tampil(teks, t, false) }
                } else withContext(Dispatchers.Main) { var h = ""; terjemahCepat(listOf(teks to bahasa), tujuan) { _, t -> h = t }; h }
                withContext(Dispatchers.Main) { tampil(teks, jadi, true) }
                // Hanya waktu. Isi ucapan tidak pernah masuk log.
                val kini = SystemClock.elapsedRealtime()
                val akhir = u.last()
                Log.i(TAG, "caption: kalimat ${"%.1f".format(akhir.kalimat.detik)} dtk, dilepas ${"%.1f".format(akhir.kalimat.lewat)} dtk, baca ${akhir.bacaMs} ms, mulai ${(if (awalMs > 0) awalMs else kini) - akhir.selesaiMs} ms, lengkap ${kini - akhir.selesaiMs} ms, digabung ${u.size}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "caption: satu ucapan gagal", e)
                withContext(Dispatchers.Main) { tampil(teks, sejauhIni, true) } // yang sudah tampil dianggap selesai
            }
        }
    }
}
