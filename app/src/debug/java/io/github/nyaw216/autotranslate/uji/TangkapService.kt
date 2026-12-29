package io.github.nyaw216.autotranslate.uji

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.util.Log
import io.github.nyaw216.autotranslate.HZ
import io.github.nyaw216.autotranslate.TAG
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.sqrt

/** Tahap 0: mengukur keras suara internal selama 60 detik. Suaranya tidak disimpan. */
class TangkapService : Service() {
    @Volatile private var jalan = true

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val izin = intent?.getParcelableExtra("izin", Intent::class.java) ?: return START_NOT_STICKY.also { stopSelf() }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("uji", "Uji audio", NotificationManager.IMPORTANCE_LOW))
        val notif = Notification.Builder(this, "uji").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Mengukur audio internal").build()
        startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val proyeksi = getSystemService(MediaProjectionManager::class.java).getMediaProjection(-1, izin)!!
        proyeksi.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { Log.i(TAG, "tangkap: dihentikan sistem"); jalan = false }
        }, mainThreadHandler())
        thread { ukur(proyeksi) }
        return START_NOT_STICKY
    }

    private fun mainThreadHandler() = android.os.Handler(mainLooper)

    @Suppress("MissingPermission")
    private fun ukur(proyeksi: MediaProjection) {
        try {
            val rekam = AudioRecord.Builder()
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(HZ).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
                )
                .setAudioPlaybackCaptureConfig(
                    AudioPlaybackCaptureConfiguration.Builder(proyeksi)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build(),
                ).build()
            rekam.startRecording()
            val buf = ShortArray(HZ)
            for (detik in 1..60) {
                if (!jalan) break
                var n = 0
                while (n < buf.size) n += rekam.read(buf, n, buf.size - n).also { if (it < 0) error("read $it") }
                val rms = sqrt(buf.sumOf { it.toDouble() * it } / buf.size)
                Log.i(TAG, "tangkap: detik $detik ${if (rms < 1) "SENYAP" else "%.0f dBFS".format(20 * log10(rms / 32768))}")
            }
            rekam.release()
        } catch (e: Exception) {
            Log.e(TAG, "tangkap: gagal", e)
        } finally {
            proyeksi.stop()
            stopSelf()
        }
    }
}
