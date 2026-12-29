package io.github.nyaw216.autotranslate

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.widget.Toast
import java.util.Locale

/** Membacakan teks dengan suara bawaan HP. Hanya dari thread utama. */
class Lafal(private val ctx: Context) {
    private var mesin: TextToSpeech? = null
    private var siap = false
    private var antre: Pair<String, String>? = null

    fun ucapkan(teks: String, bahasa: String) {
        antre = teks to bahasa
        if (mesin == null) mesin = TextToSpeech(ctx) { hasil -> siap = hasil == TextToSpeech.SUCCESS; mulai() } else mulai()
    }

    private fun mulai() {
        val (teks, bahasa) = antre ?: return
        val m = mesin ?: return // sudah ditutup sebelum mesinnya siap
        val logat = Locale.forLanguageTag(bahasa)
        // Hanya suara yang diolah di HP, supaya teksnya tidak dikirim ke internet.
        val suara = if (!siap || m.setLanguage(logat) < TextToSpeech.LANG_AVAILABLE) null else (listOfNotNull(m.voice) + m.voices.orEmpty())
            .firstOrNull { it.locale.language == logat.language && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
        if (suara == null) {
            tutup()
            Toast.makeText(ctx, "HP ini belum punya suara bahasa ${logat.getDisplayLanguage(Locale.forLanguageTag("id"))}.", Toast.LENGTH_LONG).show()
            return
        }
        m.voice = suara
        // Bukan "media", supaya tidak ikut terbaca oleh caption yang sedang menyala.
        m.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        m.speak(teks.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "lafal")
    }

    fun tutup() { antre = null; mesin?.shutdown(); mesin = null; siap = false }
}
