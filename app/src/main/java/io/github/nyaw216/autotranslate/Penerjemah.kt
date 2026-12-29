package io.github.nyaw216.autotranslate

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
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

/** Model kecil yang tetap siap sampai lima menit setelah pemakaian terakhir. Hanya dari thread utama. */
object Hangat {
    private var pembaca: BacaLayar? = null
    private val penerjemah = mutableMapOf<TranslatorOptions, Translator>()

    private val nanti = Handler(Looper.getMainLooper())
    private val lepas = Runnable {
        pembaca?.close(); pembaca = null
        penerjemah.values.forEach { it.close() }; penerjemah.clear()
    }

    fun pembaca(ctx: Context) = perpanjang().run { pembaca } ?: BacaLayar(ctx.setelan(), File(ctx.folderModel(), "manga"), ctx.assets).also { pembaca = it }
    fun penerjemah(p: TranslatorOptions) = perpanjang().run { penerjemah }.getOrPut(p) { Translation.getClient(p) }

    private fun perpanjang() {
        nanti.removeCallbacks(lepas)
        nanti.postDelayed(lepas, MENGANGGUR_MS)
    }
}

/** Mengembalikan bahasa yang paketnya belum terpasang. */
suspend fun terjemahCepat(teks: List<Pair<String, String>>, tujuan: Tujuan, hasil: (Int, String) -> Unit): Set<String> {
    val ada = PaketBahasa.terpasang()
    val belum = mutableSetOf<String>()
    for ((bahasa, isi) in teks.withIndex().groupBy { it.value.second }) {
        val kode = TranslateLanguage.fromLanguageTag(bahasa)
        if (kode == null) continue // tidak ada paketnya di ML Kit
        if (kode !in ada || tujuan.kode !in ada) { belum += bahasa; continue }
        val pilihan = TranslatorOptions.Builder().setSourceLanguage(kode).setTargetLanguage(tujuan.kode).build()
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
    private var obrolan: Conversation? = null
    private var tujuanObrolan = Tujuan.INDONESIA
    private var terpakai = 0 // perkiraan token percakapan caption
    private val ingatan = ArrayDeque<Pair<String, String>>()

    fun ada(ctx: Context) = berkasGemma(ctx) != null

    fun hangatkan(ctx: Context) {
        if (ada(ctx)) lingkup.launch { runCatching { pakai(ctx) {} }.onFailure { Log.e(TAG, "gemma gagal dimuat", it) } }
    }

    /** [dikenal] adalah teks di layar yang sama yang sudah ada artinya. [hasil] dipanggil per baris selagi model masih menulis; null menarik kembali jawaban yang ternyata meragukan. */
    suspend fun terjemahkan(ctx: Context, teks: List<String>, tujuan: Tujuan, dikenal: List<Pair<String, String>> = emptyList(), hasil: (Int, String?) -> Unit) {
        for (bagian in bagiHalaman(teks, maksHuruf = 700)) {
            val ragu = sekali(ctx, teks, bagian, tujuan, dikenal, hasil)
            ragu.forEach { hasil(it, null) }
            // Sekali saja: yang masih luput memakai terjemahan cepat.
            for (ulang in permintaanUlang(bagian, ragu)) sekali(ctx, teks, ulang, tujuan, dikenal, hasil).forEach { hasil(it, null) }
        }
    }

    /** Mengembalikan indeks [teks] yang perlu diminta lagi. */
    private suspend fun sekali(ctx: Context, teks: List<String>, bagian: List<Int>, tujuan: Tujuan, dikenal: List<Pair<String, String>>, hasil: (Int, String?) -> Unit): List<Int> = pakai(ctx) { e ->
        val isi = bagian.map { teks[it] }
        val jawaban = mutableMapOf<Int, String>()
        fun kirim(keluaran: CharSequence, selesai: Boolean) = bacaNomor(keluaran.toString(), isi.size, selesai).forEach { (i, t) ->
            if (i !in jawaban) rapikanJawaban(t, isi[i])?.let { jawaban[i] = it; hasil(bagian[i], it) }
        }
        kirim(jawab(e, aturanLayar(tujuan, sebatas(dikenal, 600)), bungkusLayar(isi, tujuan)) { potongan, sejauhIni -> if ('\n' in potongan) kirim(sejauhIni, selesai = false) }, selesai = true)
        diragukan(isi, jawaban).also { if (it.isNotEmpty()) Log.w(TAG, "gemma: ${it.size} dari ${isi.size} baris terlewat atau bergeser") }.map { bagian[it] }
    }

    /** Caption yang baru dinyalakan tidak menyambung video sebelumnya. */
    suspend fun mulaiCaption(ctx: Context) { if (ada(ctx)) pakai(ctx) { obrolan?.close(); obrolan = null; ingatan.clear() } }

    /** Menerjemahkan potongan ucapan berikutnya. [sejauhIni] menerima seluruh tulisannya selagi model menulis. */
    suspend fun sambung(ctx: Context, teks: String, tujuan: Tujuan, sejauhIni: suspend (String) -> Unit): String = pakai(ctx) { e ->
        if (tujuan != tujuanObrolan) { obrolan?.close(); obrolan = null; ingatan.clear(); tujuanObrolan = tujuan }
        // Percakapan yang sama dipakai terus supaya jawabannya cepat dan nyambung, lalu diperbarui sebelum ingatannya penuh.
        if (terpakai > 2_600) { obrolan?.close(); obrolan = null }
        val c = obrolan ?: e.createConversation(aturanCaption(tujuan, ingatan.toList())).also { obrolan = it; terpakai = ingatan.sumOf { (a, b) -> kira(a) + kira(b) } }
        try {
            val jadi = buangSisaAksara(tulis(c, teks) { _, t -> sejauhIni(buangSisaAksara(t.toString())) })
            terpakai += 10 + kira(jadi) + kira(teks)
            ingatan += teks to jadi
            if (ingatan.size > 8) ingatan.removeFirst()
            jadi
        } catch (e: Exception) {
            obrolan = null
            c.close()
            throw e
        }
    }

    /** Perkiraan jumlah token. Aksara Jepang, Mandarin, dan Korea sekitar satu token per huruf. */
    private fun kira(t: String) = if (adaSisaAksara(t)) t.length else t.length / 3

    private suspend fun jawab(e: Engine, aturan: ConversationConfig, pesan: String, tiapPotong: suspend (String, CharSequence) -> Unit): String {
        obrolan?.close() // mesin ini hanya melayani satu percakapan
        obrolan = null
        return e.createConversation(aturan).use { tulis(it, pesan, tiapPotong) }
    }

    private suspend fun tulis(c: Conversation, pesan: String, tiapPotong: suspend (String, CharSequence) -> Unit): String {
        val keluaran = StringBuilder()
        try {
            c.sendMessageStream(pesan).collect {
                val potongan = it.toString()
                keluaran.append(potongan)
                tiapPotong(potongan, keluaran)
            }
        } catch (batal: CancellationException) {
            c.cancelProcess() // user sudah menekan Back
            throw batal
        }
        return keluaran.toString()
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
                kunci.withLock { obrolan?.close(); obrolan = null; mesin?.close(); mesin = null }
            }
        }
    }

}
