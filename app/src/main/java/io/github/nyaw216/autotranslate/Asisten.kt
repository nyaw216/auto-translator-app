package io.github.nyaw216.autotranslate

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.TextView

class AsistenService : VoiceInteractionService()

class SesiService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = Sesi(this)
}

/** Tahap 0: membuktikan screenshot diterima dan Back mengembalikan ke aplikasi semula. */
class Sesi(service: SesiService) : VoiceInteractionSession(service) {
    private var teks: TextView? = null
    private var pesan = MENUNGGU

    override fun onCreateContentView(): View = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 18f
        setTextColor(Color.WHITE)
        setBackgroundColor(0xCC000000.toInt())
        text = pesan
        teks = this
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        Log.i(TAG, "asisten: tampil flags=$showFlags")
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        // Bisa datang sebelum onShow, bahkan sebelum tampilannya dibuat.
        // Hanya ukuran dan ragam warnanya yang dicatat. Gambarnya tidak pernah disimpan.
        val hasil = screenshot?.let { "${it.width}x${it.height}, ${ragamWarna(it)} warna" } ?: "kosong"
        pesan = "Gambar layar: $hasil\n\nTekan Back untuk kembali"
        teks?.text = pesan
        Log.i(TAG, "asisten: screenshot $hasil")
    }

    override fun onHide() {
        super.onHide()
        pesan = MENUNGGU
        teks?.text = pesan
        Log.i(TAG, "asisten: ditutup")
    }

    private fun ragamWarna(b: Bitmap): Int {
        val kecil = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 48, 96, true)
        val px = IntArray(48 * 96).also { kecil.getPixels(it, 0, 48, 0, 0, 48, 96) }
        return px.toSet().size
    }
}

class PengenalKosong : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
    }
    override fun onCancel(listener: Callback?) = Unit
    override fun onStopListening(listener: Callback?) = Unit
}

private const val MENUNGGU = "Menunggu gambar layar…"

const val TAG = "AutoTranslate"
