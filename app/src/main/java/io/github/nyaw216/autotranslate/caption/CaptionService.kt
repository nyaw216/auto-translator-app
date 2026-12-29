package io.github.nyaw216.autotranslate.caption

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.nyaw216.autotranslate.HZ
import io.github.nyaw216.autotranslate.R
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.folderModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import kotlin.concurrent.thread

/** Mendengar suara dari HP (bukan mikrofon), lalu menampilkan terjemahannya sebagai subtitle. Isinya di [AlurCaption]. */
class CaptionService : Service() {
    private val lingkup = MainScope()
    private val utama = Handler(Looper.getMainLooper())
    private val jendela by lazy { JendelaCaption(this) { stopSelf() } }
    private val alur by lazy { AlurCaption(this, ::tampilkan) }
    private var proyeksi: MediaProjection? = null
    @Volatile private var jalan = false

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val izin = intent?.getParcelableExtra(IZIN, Intent::class.java)
        if (izin == null) return START_NOT_STICKY.also { stopSelf() }
        if (jalan) return START_NOT_STICKY
        startForeground(ID_JALAN, notifikasi("Caption menyala", "Ketuk untuk mematikan", henti(this)), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        proyeksi = getSystemService(MediaProjectionManager::class.java).getMediaProjection(android.app.Activity.RESULT_OK, izin)!!.apply {
            registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { if (jalan) dihentikanSistem() }
            }, utama)
        }
        jalan = true
        nyala.value = true
        jendela.pasang()
        jendela.pesan("Menyiapkan caption…")
        thread(name = "dengar") { dengar(proyeksi!!) }
        lingkup.launch {
            try {
                alur.jalan { jendela.pesan("Mendengarkan…") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "caption: gagal disiapkan", e)
                gagal()
            }
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        jendela.letakkan()
    }

    override fun onDestroy() {
        jalan = false
        nyala.value = false
        lingkup.cancel()
        proyeksi?.stop()
        jendela.lepas()
        utama.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Android menghentikan perekaman saat layar terkunci, atau user menutupnya dari bilah status. */
    private fun dihentikanSistem() {
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) getSystemService(NotificationManager::class.java)
            .notify(ID_BERHENTI, notifikasi("Caption berhenti", "Android mematikannya saat layar terkunci. Ketuk untuk menyalakan lagi.", IzinCaption.niat(this), tetap = false))
        stopSelf()
    }

    @Suppress("MissingPermission") // sudah diminta IzinCaption
    private fun dengar(p: MediaProjection) {
        try {
            val rekam = AudioRecord.Builder()
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(HZ).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(HZ * 2 * 5) // 5 detik cadangan saat HP sedang sibuk
                .setAudioPlaybackCaptureConfig(
                    AudioPlaybackCaptureConfiguration.Builder(p)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build(),
                ).build()
            try {
                rekam.startRecording()
                val potongan = ShortArray(JENDELA)
                var senyap = 0
                while (jalan) {
                    val n = rekam.read(potongan, 0, JENDELA)
                    if (n != JENDELA) error("AudioRecord.read $n")
                    val hening = potongan.all { it.toInt() == 0 }
                    if (!hening && senyap >= 5 * HZ / JENDELA) utama.post(::kabariBersuara)
                    senyap = if (hening) senyap + 1 else 0
                    if (senyap == 5 * HZ / JENDELA) utama.post(::kabariSenyap)
                    if (senyap > 2 * HZ / JENDELA) continue // tidak ada yang diputar; ucapan terakhir sudah selesai dipotong
                    alur.masuk(FloatArray(JENDELA) { potongan[it] / 32768f })
                }
            } finally {
                rekam.release()
                alur.lepas()
            }
        } catch (e: Exception) {
            Log.e(TAG, "caption: gagal mendengar", e)
            utama.post(::gagal)
        }
    }

    private var pernahTampil = false
    private val redup = Runnable { jendela.pesan(null) }

    private fun tampilkan(asli: String, jadi: String, selesai: Boolean) {
        if (!jalan) return
        pernahTampil = true
        jendela.tampilkan(asli, jadi, selesai)
        utama.removeCallbacks(redup)
        utama.postDelayed(redup, 4_500)
    }

    private fun gagal() {
        if (!jalan) return
        utama.removeCallbacks(redup)
        jendela.pesan("Caption gagal dimulai. Matikan, lalu nyalakan lagi.")
    }

    private fun kabariBersuara() {
        if (!jalan || pernahTampil) return
        jendela.pesan("Mendengarkan…")
        utama.postDelayed(redup, 4_500)
    }

    private fun kabariSenyap() {
        if (!jalan || pernahTampil) return // sesudah itu, hening hanya berarti videonya dijeda
        val adaPemutar = getSystemService(AudioManager::class.java).isMusicActive
        jendela.pesan(if (adaPemutar) "Aplikasi ini melarang suaranya dibaca. Coba buka videonya di browser." else "Belum ada suara. Putar videonya.")
    }

    private fun notifikasi(judul: String, isi: String, aksi: Intent, tetap: Boolean = true): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("caption", "Caption", NotificationManager.IMPORTANCE_LOW))
        val tanda = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val ketuk = if (tetap) PendingIntent.getService(this, 0, aksi, tanda) else PendingIntent.getActivity(this, 0, aksi, tanda)
        return Notification.Builder(this, "caption").setSmallIcon(R.drawable.ic_notifikasi)
            .setContentTitle(judul).setContentText(isi).setContentIntent(ketuk).setOngoing(tetap).setAutoCancel(!tetap).build()
    }

    companion object {
        private const val IZIN = "izin"
        private const val ID_JALAN = 1
        private const val ID_BERHENTI = 2
        private val nyala = MutableStateFlow(false)
        val menyala: StateFlow<Boolean> get() = nyala

        fun ada(ctx: Context) = File(ctx.folderModel(), "parakeet").exists()
        fun mulai(ctx: Context, izin: Intent) { ctx.startForegroundService(Intent(ctx, CaptionService::class.java).putExtra(IZIN, izin)) }
        fun hentikan(ctx: Context) { ctx.stopService(Intent(ctx, CaptionService::class.java)) }
        /** Perintah tanpa izin rekam berarti berhenti. */
        private fun henti(ctx: Context) = Intent(ctx, CaptionService::class.java)
    }
}
