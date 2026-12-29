package io.github.nyaw216.autotranslate

import android.content.Context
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
        if (!siap || m.setLanguage(logat) < TextToSpeech.LANG_AVAILABLE) {
            tutup()
            Toast.makeText(ctx, "HP ini belum punya suara bahasa ${logat.getDisplayLanguage(Locale.forLanguageTag("id"))}.", Toast.LENGTH_LONG).show()
            return
        }
        // Suara yang diolah di internet dihindari, supaya teksnya tetap di HP.
        if (m.voice?.isNetworkConnectionRequired == true) m.voices.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == logat.language }?.let { m.voice = it }
        m.speak(teks.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "lafal")
    }

    fun diam() { mesin?.stop() }

    fun tutup() { antre = null; mesin?.shutdown(); mesin = null; siap = false }
}
