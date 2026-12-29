package io.github.nyaw216.autotranslate

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Engine
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import io.github.nyaw216.autotranslate.baca.BacaLayar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

const val TUJUAN = TranslateLanguage.INDONESIAN
const val MENGANGGUR_MS = 5 * 60_000L

/** Lintasan cepat: paket bahasa ML Kit, sekitar 30 MB per bahasa. */
object PaketBahasa {
    private val pengelola get() = RemoteModelManager.getInstance()

    suspend fun terpasang(): Set<String> =
        pengelola.getDownloadedModels(TranslateRemoteModel::class.java).tunggu().map { it.language }.toSet()

    suspend fun unduh(bahasa: String) {
        pengelola.download(TranslateRemoteModel.Builder(bahasa).build(), DownloadConditions.Builder().build()).tunggu()
    }
}

/** Model kecil yang dibiarkan siap di antara dua ketukan, supaya ketukan berikutnya langsung jalan. Hanya dari thread utama. */
object Hangat {
    private var pembaca: BacaLayar? = null
    private val penerjemah = mutableMapOf<TranslatorOptions, Translator>()

    fun pembaca(ctx: Context) = pembaca ?: BacaLayar(ctx.setelan(), File(ctx.folderModel(), "manga")).also { pembaca = it }
    fun penerjemah(p: TranslatorOptions) = penerjemah.getOrPut(p) { Translation.getClient(p) }

    fun lepas() {
        pembaca?.close(); pembaca = null
        penerjemah.values.forEach { it.close() }; penerjemah.clear()
    }
}

/** Mengembalikan bahasa yang paketnya belum terpasang. */
suspend fun terjemahCepat(teks: List<Pair<String, String>>, hasil: (Int, String) -> Unit): Set<String> {
    val ada = PaketBahasa.terpasang()
    val belum = mutableSetOf<String>()
    for ((bahasa, isi) in teks.withIndex().groupBy { it.value.second }) {
        val kode = TranslateLanguage.fromLanguageTag(bahasa)
        if (kode == null || kode !in ada || TUJUAN !in ada) { belum += bahasa; continue }
        val pilihan = TranslatorOptions.Builder().setSourceLanguage(kode).setTargetLanguage(TUJUAN).build()
        val penerjemah = Hangat.penerjemah(pilihan)
        for ((i, t) in isi) hasil(i, penerjemah.translate(t.first).tunggu())
    }
    return belum
}

/** Lintasan akurat: Gemma. Memorinya besar, jadi dimuat saat dibutuhkan dan dilepas setelah lama menganggur. */
object Gemma {
    private val lingkup = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val kunci = Mutex()
    private var mesin: Engine? = null
    private var pelepas: Job? = null

    fun ada(ctx: Context) = File(ctx.folderModel(), BERKAS_GEMMA).exists()

    fun hangatkan(ctx: Context) {
        if (ada(ctx)) lingkup.launch { runCatching { pakai(ctx) {} }.onFailure { Log.e(TAG, "gemma gagal dimuat", it) } }
    }

    /** [hasil] dipanggil per baris selagi model masih menulis. */
    suspend fun terjemahkan(ctx: Context, teks: List<String>, hasil: (Int, String) -> Unit) {
        for (bagian in bagiHalaman(teks, maksHuruf = 700)) pakai(ctx) { e ->
            val isi = bagian.map { teks[it] }
            val terkirim = mutableSetOf<Int>()
            fun kirim(keluaran: CharSequence, selesai: Boolean) = bacaNomor(keluaran.toString(), isi.size, selesai)
                .forEach { (i, t) -> if (terkirim.add(i)) hasil(bagian[i], t) }
            val keluaran = StringBuilder()
            e.createConversation(aturanLayar()).use { c ->
                try {
                    c.sendMessageStream(bungkusLayar(isi)).collect {
                        val potongan = it.toString()
                        keluaran.append(potongan)
                        if ('\n' in potongan) kirim(keluaran, selesai = false)
                    }
                } catch (e: CancellationException) {
                    c.cancelProcess() // user sudah menekan Back
                    throw e
                }
            }
            kirim(keluaran, selesai = true)
            if (terkirim.size < isi.size) Log.w(TAG, "gemma melewatkan ${isi.size - terkirim.size} dari ${isi.size} baris")
        }
    }

    /** Sebagian HP tidak punya OpenCL. CPU jauh lebih lambat, tetapi tetap jalan. */
    private fun muat(ctx: Context): Engine = try {
        muatGemma(ctx, gpu = true)
    } catch (e: Exception) {
        Log.w(TAG, "gemma tidak bisa memakai GPU, pindah ke CPU", e)
        muatGemma(ctx, gpu = false)
    }

    private suspend fun <T> pakai(ctx: Context, kerja: suspend (Engine) -> T): T = kunci.withLock {
        pelepas?.cancel()
        try {
            withContext(Dispatchers.Default) { kerja(mesin ?: muat(ctx.applicationContext).also { mesin = it }) }
        } finally {
            pelepas = lingkup.launch {
                delay(MENGANGGUR_MS)
                kunci.withLock { mesin?.close(); mesin = null }
            }
        }
    }

}
