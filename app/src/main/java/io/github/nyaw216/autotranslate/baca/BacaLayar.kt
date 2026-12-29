package io.github.nyaw216.autotranslate.baca

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.edit
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.tunggu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import java.io.File

/** Teks beserta bahasanya. */
data class Potong(val blok: BlokTeks, val bahasa: String)

/** [adaTeks] membedakan layar tanpa teks dari layar yang teksnya sudah berbahasa Indonesia. */
data class Bacaan(val potong: List<Potong>, val adaTeks: Boolean)

/** [folderManga] boleh belum ada. Tanpa itu komik tetap dibaca, hanya kurang rapi. */
class BacaLayar(private val setelan: SharedPreferences, private val folderManga: File) : AutoCloseable {
    private val pengenal = mapOf(
        "latin" to lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) },
        "ja" to lazy { TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()) },
        "ko" to lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) },
        "zh" to lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) },
    )
    private val penebak = lazy { LanguageIdentification.getClient() }
    private val manga = lazy {
        folderManga.takeIf { it.exists() }?.let { f -> runCatching { BacaManga(f) }.onFailure { Log.e(TAG, "model manga gagal dimuat", it) }.getOrNull() }
    }

    /**
     * Hasil dikirim bertahap. ML Kit menjalankan pengenal satu per satu, jadi aksara yang terakhir
     * dipakai didahulukan, dan sisanya hanya dicoba bila layar itu ternyata bukan beraksara tersebut.
     * [px] adalah piksel [gambar], [atasIsi] batas bawah bilah status.
     */
    fun baca(gambar: Bitmap, px: IntArray, atasIsi: Int): Flow<Bacaan> = flow {
        coroutineScope {
            val komik = async(Dispatchers.Default) {
                manga.value?.cari(px, gambar.width, gambar.height)?.filter { it.kotak.bawah > atasIsi }.orEmpty()
            }
            val dulu = setelan.getString(AKSARA, "latin")!!
            val sudah = mutableListOf<Kotak>()
            for (aksara in listOf(dulu) + (pengenal.keys - dulu)) {
                val hasil = kenali(aksara, gambar).filter { it.kotak.bawah > atasIsi }
                val milikSendiri = cocok(aksara, hasil)
                val balon = komik.await().mapNotNull { it.wadah }
                if (milikSendiri) setelan.edit { putString(AKSARA, aksara) }
                val khas = if (milikSendiri && aksara == "ja") khasManga(komik.await(), hasil.flatMap { it.baris }) else emptyList()
                ejaManga(px, gambar, khas)
                sudah += khas.map { it.wadah ?: it.kotak } // termasuk efek suara yang sengaja dilewati
                // Pengenal Jepang, Korea, dan Mandarin juga membaca huruf Latin, tetapi hanya sekali yang diambil.
                val ambil = if (milikSendiri) hasil.filter { it.yakin >= 0.3f } else hasil.filter { p -> p.yakin >= 0.6f && p.teks.all { it.code < 0x3000 } }
                val baru = ambil.filter { p -> sudah.none { bertumpuk(it, p.kotak) } }
                sudah += baru.map { it.kotak }
                emit(Bacaan(beriBahasa(gabungKeBalon(gabung(baru), balon)).filterNot { khas.isNotEmpty() && efekSuara(it.blok) }, sudah.isNotEmpty()))
                if (milikSendiri) return@coroutineScope
            }
            // Tulisan tangan tegak kadang tidak dikenali ML Kit sama sekali.
            // Kalau sebagian balonnya terbaca, ini komik berbahasa lain, dan membacanya sebagai Jepang hanya mengarang.
            val sisa = komik.await().filter { it.wadah != null }
            if (sisa.isNotEmpty() && sisa.none { t -> sudah.any { bertumpuk(it, t.kotak) } }) ejaManga(px, gambar, sisa)
        }
    }

    /** Beberapa balon dibaca bersamaan dan langsung dikirim, jadi balon pertama tidak menunggu yang terakhir. */
    private suspend fun FlowCollector<Bacaan>.ejaManga(px: IntArray, gambar: Bitmap, temuan: List<Temuan>) {
        for (sebagian in temuan.chunked(SEKALIGUS)) {
            val dibaca = coroutineScope {
                sebagian.map { t -> async(Dispatchers.Default) { manga.value!!.eja(px, gambar.width, gambar.height, t) } }.awaitAll()
            }
            emit(Bacaan(dibaca.filterNotNull().filterNot(::efekSuara).map { Potong(it.copy(teks = it.teks.replace(TITIK, "…")), "ja") }, adaTeks = true))
        }
    }

    private suspend fun kenali(aksara: String, gambar: Bitmap): List<Paragraf> =
        pengenal.getValue(aksara).value.process(InputImage.fromBitmap(gambar, 0)).tunggu().textBlocks.mapNotNull { b ->
            b.lines.mapNotNull { l ->
                l.boundingBox?.takeIf { l.text.isNotBlank() }?.let { Baris(Kotak(it.left, it.top, it.right, it.bottom), l.text, l.confidence) }
            }.takeIf { it.isNotEmpty() }?.let { Paragraf(it).urut() }
        }

    private suspend fun beriBahasa(p: List<Pair<Paragraf, Kotak?>>): List<Potong> {
        val layak = p.filter { perluDiterjemahkan(it.first.teks) }
        val teks = layak.map { it.first.teks }
        return layak.zip(bahasaTiapBlok(teks, teks.map { penebak.value.identifyLanguage(it).tunggu() })).mapNotNull { (q, kode) ->
            val (isi, wadah) = q
            kode?.let { Potong(BlokTeks(isi.kotak, isi.teks, wadah, if (isi.tegak) 0 else isi.baris.map { b -> b.kotak.tinggi }.average().toInt()), it) }
        }
    }

    override fun close() {
        pengenal.values.filter { it.isInitialized() }.forEach { it.value.close() }
        if (penebak.isInitialized()) penebak.value.close()
        if (manga.isInitialized()) manga.value?.close()
    }

    private companion object {
        const val AKSARA = "aksara"
        const val SEKALIGUS = 4
    }
}

private val TITIK = Regex("[．.・]{2,}")
private val Paragraf.yakin get() = baris.map { it.yakin }.average()

private fun bertumpuk(a: Kotak, b: Kotak) = a.kiri < b.kanan && b.kiri < a.kanan && a.atas < b.bawah && b.atas < a.bawah
