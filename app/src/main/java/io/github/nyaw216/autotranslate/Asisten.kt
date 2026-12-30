package io.github.nyaw216.autotranslate

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.edit
import io.github.nyaw216.autotranslate.baca.Potong
import io.github.nyaw216.autotranslate.baca.Sidik
import io.github.nyaw216.autotranslate.baca.jejakLayar
import io.github.nyaw216.autotranslate.baca.tanpaBilahSistem
import io.github.nyaw216.autotranslate.caption.CaptionService
import io.github.nyaw216.autotranslate.caption.IzinCaption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

const val TAG = "AutoTranslate"

/** Selalu dijalankan sistem selama aplikasi ini menjadi asisten, jadi gelembungnya dipasang di sini. */
class AsistenService : VoiceInteractionService() {
    private var gelembung: Gelembung? = null
    private val lingkup = MainScope()
    private val nanti = Handler(Looper.getMainLooper())

    override fun onReady() {
        super.onReady()
        aktif = this
        segarkan()
        lingkup.launch { CaptionService.menyala.collect { gelembung?.caption = it } }
    }

    override fun onShutdown() {
        aktif = null
        lingkup.cancel()
        gelembung?.lepas()
        gelembung = null
        super.onShutdown()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        gelembung?.letakkan()
    }

    /** Menyesuaikan gelembung dengan izin dan setelan terbaru. */
    fun segarkan() {
        if (Settings.canDrawOverlays(this) && setelan().getBoolean(GELEMBUNG, true)) {
            (gelembung ?: Gelembung(this, ::panggil, { startActivity(IzinCaption.niat(this)) }, ::sembunyikan).also { gelembung = it; it.caption = CaptionService.menyala.value }).tampil()
        } else {
            gelembung?.lepas()
            gelembung = null
            ingatanLayar.values.forEach { it.kosongkan() }
            jejakLayar.kosongkan()
        }
    }

    fun gelembungTampil(ya: Boolean) {
        nanti.removeCallbacksAndMessages(null)
        if (ya) segarkan() else gelembung?.sembunyi()
    }

    /** Menerjemahkan layar yang sedang tampil. */
    fun panggil() {
        Gemma.hangatkan(this)
        mulaiMs = SystemClock.elapsedRealtime()
        nanti.removeCallbacksAndMessages(null)
        // Sejak Android 17, gambar layar hanya diberikan bila aplikasi ini punya jendela yang terlihat saat meminta.
        // Jadi gelembungnya dibeningkan supaya tidak ikut terpotret, bukan disembunyikan.
        // SHOW_WITH_SCREENSHOT saja tidak menghasilkan gambar. Data asisten lainnya tidak dibaca.
        val mulai = { showSession(Bundle(), VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT) }
        gelembung?.beningkan(mulai) ?: mulai() // tanpa gelembung, panggilannya dari layar utama yang jendelanya sendiri terlihat
        nanti.postDelayed({ segarkan() }, 2_000) // kalau sesinya batal muncul
    }

    private fun sembunyikan() {
        setelan().edit { putBoolean(GELEMBUNG, false) }
        segarkan()
        Toast.makeText(this, "Gelembung mati. Nyalakan lagi di ${getString(R.string.app_name)}.", Toast.LENGTH_LONG).show()
    }

    companion object {
        /** Terisi selama aplikasi ini menjadi asisten. */
        var aktif: AsistenService? = null
            private set
        var mulaiMs = 0L
    }
}

class SesiService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = Sesi(this)
}

/** Satu kali terjemahan layar. Back menutupnya, dan aplikasi di bawahnya tidak pernah ditinggalkan. */
class Sesi(service: SesiService) : VoiceInteractionSession(service) {
    private val pembaca get() = Hangat.pembaca(context)
    private val layar by lazy { LayarTerjemahan(context, ::gantiTujuan, ::hide) }
    private var potret: Bitmap? = null // selama hasilnya tampil, supaya bisa diterjemahkan ulang ke bahasa lain
    private val lingkup = MainScope()
    private var tujuan = Tujuan.INDONESIA
    private var kerja: Job? = null

    override fun onCreate() {
        super.onCreate()
        window.window?.apply {
            setDecorFitsSystemWindows(false)
            navigationBarColor = Color.TRANSPARENT
            isNavigationBarContrastEnforced = false
            insetsController?.hide(WindowInsets.Type.statusBars()) // sudah ada di gambar layarnya
            attributes = attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        }
    }

    override fun onCreateContentView(): View = layar

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        AsistenService.aktif?.gelembungTampil(false)
        // Gambar layar bisa datang lebih dulu dari sini, jadi jangan mengosongkan apa pun.
        if (kerja == null) kerja = lingkup.launch { delay(3_000); tanpaGambar() }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        if (screenshot == null) { kerja?.cancel(); return tanpaGambar() }
        potret = screenshot
        tujuan = context.tujuan
        mulai(screenshot)
    }

    /** Hanya untuk layar ini. Pilihan tetapnya ada di layar utama. */
    private fun gantiTujuan() {
        tujuan = tujuan.lain
        AsistenService.mulaiMs = SystemClock.elapsedRealtime()
        potret?.let(::mulai)
    }

    private fun mulai(gambar: Bitmap) {
        kerja?.cancel()
        kerja = lingkup.launch {
            try {
                terjemahkan(gambar)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "gagal menerjemahkan layar", e)
                layar.pesan("Layar ini gagal diterjemahkan", "Tutup, lalu ketuk gelembungnya sekali lagi.")
            }
        }
    }

    /** Back menutup kartu rincian dulu, baru terjemahannya. */
    @Suppress("OVERRIDE_DEPRECATION") // penggantinya tidak tersedia di sesi asisten
    override fun onBackPressed() { if (!layar.tutupKartu()) hide() }

    override fun onHide() {
        super.onHide()
        kerja?.cancel()
        kerja = null
        potret = null
        layar.kosongkan()
        AsistenService.aktif?.gelembungTampil(true)
    }

    override fun onDestroy() {
        lingkup.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hide() // gambarnya sudah tidak cocok dengan layar yang diputar
    }

    private fun tanpaGambar() {
        if (userDisabledShowContext and SHOW_WITH_SCREENSHOT != 0) {
            layar.pesan("Gambar layar belum diizinkan", "Nyalakan “Gunakan screenshot” di setelan asisten.", "Buka setelan") {
                startAssistantActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                hide()
            }
        } else {
            layar.pesan("Layar ini dilindungi aplikasinya", "Aplikasi seperti bank melarang layarnya dibaca. Aplikasi lain tetap bisa.")
        }
    }

    private suspend fun terjemahkan(asli: Bitmap) {
        val gambar = withContext(Dispatchers.Default) { asli.copy(Bitmap.Config.ARGB_8888, false) }
        layar.kosongkan() // pesan atau hasil sebelumnya bisa masih tampil
        layar.tampilkan(gambar, tujuan)
        val px = withContext(Dispatchers.Default) { IntArray(gambar.width * gambar.height).also { gambar.getPixels(it, 0, gambar.width, 0, 0, gambar.width, gambar.height) } }
        val tepi = window.window!!.windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        val atasIsi = tepi.top
        val sidik = withContext(Dispatchers.Default) { Sidik(tanpaBilahSistem(px, gambar.width, gambar.height, tepi.top, tepi.bottom), gambar.width, gambar.height, atasIsi) }
        val adaGemma = Gemma.ada(context)
        val tujuan = tujuan
        val ingatan = ingatanLayar.getValue(tujuan)
        val belumAda = mutableSetOf<String>()
        val final = mutableSetOf<Int>()
        val terisi = mutableSetOf<Int>()
        val cepat = mutableMapOf<Int, String>()
        var adaTeks = false
        val antre = mutableListOf<Pair<Int, Potong>>() // menunggu Gemma
        val dikenal = mutableListOf<Pair<String, String>>()
        ingatan.mulai()
        var halus: Job? = null
        var jumlah = 0

        fun kabari() = layar.status(
            when {
                terisi.isEmpty() -> "Menerjemahkan…"
                terisi.size < jumlah -> "Menerjemahkan ${terisi.size}/$jumlah"
                adaGemma && final.size < jumlah -> "Merapikan ${final.size}/$jumlah"
                else -> null
            },
        )
        fun isi(i: Int, teks: String, akurat: Boolean) {
            if (!akurat) cepat[i] = teks
            if (!akurat && i in final) return
            if (terisi.isEmpty()) catat("terjemahan pertama")
            if (akurat) final += i
            terisi += i
            layar.isi(i, teks)
            kabari()
        }

        /** Jawaban Gemma yang meragukan ditarik: kembali ke terjemahan cepat, atau ke teks aslinya. */
        fun tarik(i: Int) {
            final -= i
            if (i !in cepat) terisi -= i
            layar.isi(i, cepat[i])
            kabari()
        }

        coroutineScope {
            fun perhalus() {
                val lot = antre.toList()
                antre.clear()
                if (!adaGemma || lot.isEmpty()) return
                val sebelum = halus
                halus = launch {
                    sebelum?.join()
                    haluskan(lot.map { it.second }, tujuan, dikenal.toList()) { i, t ->
                        val (ke, potong) = lot[i]
                        if (t == null) ingatan.lupakan(potong.blok.teks) else ingatan.simpan(potong.blok.teks, t)
                        launch { if (t == null) tarik(ke) else isi(ke, t, akurat = true) } // ikut batal bila terjemahannya diulang
                    }
                }
            }
            pembaca.baca(gambar, px, sidik, atasIsi, tujuan).collect { b ->
                adaTeks = adaTeks || b.adaTeks
                // Dialog sudah lengkap: Gemma tidak perlu menunggu teks kecil susulan.
                if (b.utamaSelesai) perhalus()
                catat("terbaca ${b.potong.size} potong")
                if (b.potong.isEmpty()) return@collect
                val alas = withContext(Dispatchers.Default) { b.potong.map { alas(px, gambar, it) } }
                val awal = layar.tambah(b.potong, alas)
                jumlah += b.potong.size
                kabari()
                // Tiruan bunyi sudah dijawab kamus.
                val (siap, sisa) = b.potong.withIndex().partition { it.value.jadi != null }
                siap.forEach { isi(awal + it.index, it.value.jadi!!, akurat = true) }
                val ingat = ingatan.cari(sisa.map { it.value.blok.teks })
                val model = sisa.filterIndexed { i, p ->
                    ingat[i]?.also { isi(awal + p.index, it, akurat = true); dikenal += p.value.blok.teks to it } == null
                }
                if (model.isEmpty()) return@collect
                launch { belumAda += terjemahCepat(model.map { it.value.blok.teks to it.value.bahasa }, tujuan) { i, t -> isi(awal + model[i].index, t, akurat = false) } }
                antre += model.map { awal + it.index to it.value }
            }
            // Gemma menunggu dialognya terbaca semua: kalimat di satu halaman saling menjelaskan.
            perhalus()
        }
        layar.berhentiMembaca()
        layar.status(null)
        layar.tepikanBilah()
        catat("selesai, ${final.size} dari $jumlah oleh Gemma")
        when {
            // Dengan Gemma, satu-dua baris yang luput tidak perlu ditawari unduhan. Tanpa Gemma, baris itu memang hanya bisa lewat paketnya.
            belumAda.isNotEmpty() && terisi.size < jumlah && (final.size < terisi.size || terisi.size * 2 < jumlah) -> tawarkanPaket(belumAda, asli)
            terisi.isNotEmpty() -> Unit
            jumlah > 0 -> error("tidak ada satu pun yang diterjemahkan")
            adaTeks -> layar.pesan("Tidak ada bahasa asing", "Teks di layar ini sudah berbahasa ${tujuan.nama}.", "Terjemahkan ke ${tujuan.lain.nama}", ::gantiTujuan)
            else -> layar.pesan("Tidak ada teks di layar ini", "Gulir ke bagian yang ada tulisannya, lalu ketuk gelembungnya lagi.")
        }
    }

    private fun alas(px: IntArray, gambar: Bitmap, p: Potong): LayarTerjemahan.Alas {
        val warna = warnaTambalan(px, gambar.width, gambar.height, p.blok.kotak)
        val balon = p.blok.wadah?.let { w ->
            Bitmap.createBitmap(isiBalon(px, gambar.width, gambar.height, w, warna.latar), w.lebar, w.tinggi, Bitmap.Config.ARGB_8888)
        }
        return LayarTerjemahan.Alas(warna, balon)
    }

    /** Gemma gagal bukan akhir segalanya: terjemahan cepatnya sudah tampil. */
    private suspend fun haluskan(potong: List<Potong>, tujuan: Tujuan, dikenal: List<Pair<String, String>>, hasil: (Int, String?) -> Unit) = try {
        Gemma.terjemahkan(context, potong.map { it.blok.teks }, tujuan, dikenal, hasil)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "gemma gagal", e)
        Unit
    }

    private fun tawarkanPaket(bahasa: Set<String>, asli: Bitmap) {
        val nama = bahasa.joinToString(" dan ") { Locale.forLanguageTag(it).getDisplayLanguage(Locale.forLanguageTag("id")) }
        layar.pesan("Bahasa $nama belum terpasang", "Unduh sekali, sekitar ${30 * bahasa.size} MB. Setelah itu bisa dipakai tanpa internet.", "Unduh sekarang") {
            layar.pesan("Mengunduh bahasa $nama…", "Terjemahannya muncul begitu selesai.")
            kerja = lingkup.launch {
                try {
                    (bahasa + tujuan.kode).forEach { PaketBahasa.unduh(it) }
                    layar.kosongkan()
                    terjemahkan(asli)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "paket bahasa gagal diunduh", e)
                    layar.pesan("Unduhan gagal", "Periksa koneksi internet, lalu coba lagi.", "Coba lagi") { tawarkanPaket(bahasa, asli) }
                }
            }
        }
    }

    /** Hanya waktu dan jumlah. Isi layar tidak pernah masuk log. */
    private fun catat(apa: String) = Log.i(TAG, "layar: $apa, ${SystemClock.elapsedRealtime() - AsistenService.mulaiMs} ms")
}

/** Syarat Android agar aplikasi bisa dipilih sebagai asisten. */
class PengenalKosong : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
    }
    override fun onCancel(listener: Callback?) = Unit
    override fun onStopListening(listener: Callback?) = Unit
}
