package io.github.nyaw216.autotranslate.baca

import android.content.SharedPreferences
import android.content.res.AssetManager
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
import io.github.nyaw216.autotranslate.Tujuan
import io.github.nyaw216.autotranslate.tunggu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

/** Teks beserta bahasanya. [jadi] terjemahan siap pakai untuk tiruan bunyi, tidak perlu model. */
data class Potong(val blok: BlokTeks, val bahasa: String, val jadi: String? = null)

/**
 * [adaTeks] membedakan layar tanpa teks dari layar yang teksnya sudah berbahasa tujuan.
 * [utamaSelesai] menandai dialog sudah lengkap; yang datang sesudahnya teks kecil susulan.
 */
data class Bacaan(val potong: List<Potong>, val adaTeks: Boolean, val utamaSelesai: Boolean = false)

/** [folderManga] boleh belum ada. Tanpa itu komik tetap dibaca, hanya kurang rapi. */
class BacaLayar(private val setelan: SharedPreferences, private val folderManga: File, aset: AssetManager) : AutoCloseable {
    private val pengenal = mapOf(
        "latin" to lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) },
        "ja" to lazy { TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()) },
        "ko" to lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) },
        "zh" to lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) },
    )
    private var tujuan = Tujuan.INDONESIA
    private val penebak = lazy { LanguageIdentification.getClient() }
    private val kiril = lazy { BacaKiril(aset) }
    private val manga = lazy {
        folderManga.takeIf { it.exists() }?.let { f -> runCatching { BacaManga(f) }.onFailure { Log.e(TAG, "model manga gagal dimuat", it) }.getOrNull() }
    }

    /**
     * Hasil dikirim bertahap. ML Kit menjalankan pengenal satu per satu, jadi aksara yang terakhir
     * dipakai didahulukan, dan sisanya hanya dicoba bila layar itu ternyata bukan beraksara tersebut.
     * [px] adalah piksel [gambar], [sidik] pengenal halamannya, [atasIsi] batas bawah bilah status.
     */
    fun baca(gambar: Bitmap, px: IntArray, sidik: Sidik, atasIsi: Int, tujuan: Tujuan): Flow<Bacaan> = flow {
        val kenal = withContext(Dispatchers.Default) { jejakLayar.cari(sidik, tujuan) }
        val semua = kenal?.potong.orEmpty().toMutableList()
        if (semua.isNotEmpty()) emit(Bacaan(semua.toList(), adaTeks = true))
        if (kenal?.utuh != true) bacaBaru(gambar, px, atasIsi, tujuan, kenal).collect { semua += it.potong; emit(it) }
        // Hanya sampai di sini bila bacaannya tuntas, jadi yang diingat selalu lengkap.
        if (semua.isNotEmpty()) jejakLayar.simpan(sidik, tujuan, semua)
    }

    private fun bacaBaru(gambar: Bitmap, px: IntArray, atasIsi: Int, tujuan: Tujuan, kenal: Kenal?): Flow<Bacaan> = flow {
        this@BacaLayar.tujuan = tujuan
        fun List<Temuan>.asing() = filter { kenal?.tahu(it.wadah ?: it.kotak) != true }
        coroutineScope {
            val komik = async(Dispatchers.Default) {
                manga.value?.cari(px, gambar.width, gambar.height)?.filter { it.kotak.bawah > atasIsi }.orEmpty()
            }
            val dulu = setelan.getString(AKSARA, "latin")!!
            val sudah = mutableListOf<Kotak>()
            val tampil = mutableListOf<Kotak>() // yang sudah punya terjemahan; sisanya boleh disusulkan
            for (aksara in listOf(dulu) + (pengenal.keys - dulu)) {
                val hasil = kenali(aksara, gambar).filter { it.kotak.bawah > atasIsi }
                val milikSendiri = cocok(aksara, hasil)
                val balon = komik.await().mapNotNull { it.wadah }
                if (milikSendiri) setelan.edit { putString(AKSARA, aksara) }
                val khas = if (milikSendiri && aksara == "ja") khasManga(komik.await(), hasil.flatMap { it.baris }) else emptyList()
                val bunyi = if (khas.isEmpty()) emptyList() else bunyiBebas(komik.await() - khas.toSet(), hasil.flatMap { it.baris })
                val ragu = ejaManga(px, gambar, (khas + bunyi).asing(), tampil)
                sudah += (khas + bunyi).map { it.wadah ?: it.kotak } // termasuk efek suara yang sengaja dilewati
                // Pengenal Jepang, Korea, dan Mandarin juga membaca huruf Latin, tetapi hanya sekali yang diambil.
                val ambil = if (milikSendiri) hasil.filter { it.yakin >= 0.3f } else hasil.filter { p -> p.yakin >= 0.6f && p.teks.all { it.code < 0x3000 } }
                val baru = ambil.filter { p -> sudah.none { menutupi(it, p.kotak) } }
                sudah += baru.map { it.kotak }
                val terbaca = beriBahasa(gabungKeBalon(gabung(baru, balon), balon))
                val potong = (if (khas.isEmpty()) terbaca else terbaca.mapNotNull { siap(it.blok, it.bahasa, tujuan) })
                    .filter { kenal?.tahu(it.blok.wadah ?: it.blok.kotak, it.blok.tinggiBaris) != true }
                tampil += potong.map { it.blok.kotak }
                emit(Bacaan(potong, sudah.isNotEmpty()))
                if (milikSendiri) {
                    // Hanya halaman komik. Tulisan Latin yang sudah terbaca tidak perlu dicoba lagi sebagai Jepang.
                    if (khas.isNotEmpty()) {
                        val latin = hasil.flatMap { it.baris }.filter { b -> b.yakin >= 0.6f && b.teks.all { it.code < 0x3000 } && b.teks.count { it.isLetter() } >= 4 }
                        // Kotak yang dibaca ML Kit dengan sangat ragu biasanya tulisan kecil miring, misalnya di roda undian.
                        val samar = hasil.flatMap { it.baris }.filter { it.yakin < 0.3f }.map { Temuan(it.kotak, null) }
                        susulan(px, gambar, atasIsi, tampil + khas.mapNotNull { it.wadah } + latin.map { it.kotak }, ragu + samar) { it.asing() }
                    }
                    return@coroutineScope
                }
            }
            // Tulisan tangan tegak kadang tidak dikenali ML Kit sama sekali.
            // Kalau sebagian balonnya terbaca, ini komik berbahasa lain, dan membacanya sebagai Jepang hanya mengarang.
            val sisa = komik.await().filter { it.wadah != null }
            if (sisa.isNotEmpty() && sisa.none { t -> sudah.any { menutupi(it, t.kotak) } }) ejaManga(px, gambar, sisa.asing(), tampil)
        }
    }

    /**
     * Beberapa balon dibaca bersamaan dan langsung dikirim, jadi balon pertama tidak menunggu yang terakhir.
     * Mengembalikan teks luar balon yang bacaannya meragukan, untuk dicoba lagi belakangan.
     */
    private suspend fun FlowCollector<Bacaan>.ejaManga(
        px: IntArray, gambar: Bitmap, temuan: List<Temuan>, tampil: MutableList<Kotak>, susulan: Boolean = false,
    ): List<Temuan> {
        val ragu = mutableListOf<Temuan>()
        for (sebagian in temuan.chunked(SEKALIGUS)) {
            val dibaca = coroutineScope {
                sebagian.map { t ->
                    async(Dispatchers.Default) {
                        val m = manga.value!!
                        if (susulan) m.ejaBebas(px, gambar.width, gambar.height, t) else m.eja(px, gambar.width, gambar.height, t)
                    }
                }.awaitAll()
            }
            val potong = sebagian.zip(dibaca).mapNotNull { (t, b) ->
                if (!susulan && t.wadah == null && (b == null || b.yakin < YAKIN_BEBAS)) { ragu += t; return@mapNotNull null }
                b?.let {
                    // Catatan mendatar disusun sebagai satu baris, bukan diisikan seperti balon.
                    val baris = if (it.wadah == null && it.kotak.lebar > 2.5 * it.kotak.tinggi) it.kotak.tinggi else 0
                    siap(it.copy(teks = it.teks.replace(TITIK, "…"), tinggiBaris = baris), "ja", tujuan)
                }
            }
            tampil += potong.map { it.blok.kotak }
            emit(Bacaan(potong, adaTeks = true))
        }
        return ragu
    }

    /** Teks kecil dan bunyi yang luput atau meragukan di lintasan utama. Dialog sudah tampil lebih dulu. */
    private suspend fun FlowCollector<Bacaan>.susulan(
        px: IntArray, gambar: Bitmap, atasIsi: Int, tampil: List<Kotak>, ragu: List<Temuan>, asing: (List<Temuan>) -> List<Temuan>,
    ) {
        emit(Bacaan(emptyList(), adaTeks = tampil.isNotEmpty(), utamaSelesai = true))
        val baru = withContext(Dispatchers.Default) { manga.value!!.cariKecil(px, gambar.width, gambar.height) }.filter { t ->
            ragu.none { menutupi(it.kotak, t.kotak) }
        }
        val calon = (ragu + baru).filter { t -> t.kotak.bawah > atasIsi && tampil.none { menutupi(it, t.kotak) } }
        ejaManga(px, gambar, asing(calon), mutableListOf(), susulan = true)
    }

    private suspend fun kenali(aksara: String, gambar: Bitmap): List<Paragraf> =
        pengenal.getValue(aksara).value.process(InputImage.fromBitmap(gambar, 0)).tunggu().textBlocks.mapNotNull { b ->
            b.lines.mapNotNull { l ->
                l.boundingBox?.takeIf { l.text.isNotBlank() }?.let {
                    val sudut = l.cornerPoints
                    val huruf = if (sudut == null) it.height() else hypot((sudut[3].x - sudut[0].x).toFloat(), (sudut[3].y - sudut[0].y).toFloat()).toInt()
                    Baris(Kotak(it.left, it.top, it.right, it.bottom), l.text, l.confidence, huruf)
                }
            }.takeIf { it.isNotEmpty() }?.let { Paragraf(it).urut() }
        }.let { p -> withContext(Dispatchers.Default) { kiril.value.sulih(gambar, p) } }

    private suspend fun beriBahasa(p: List<Pair<Paragraf, Kotak?>>): List<Potong> {
        val layak = p.filter { perluDiterjemahkan(it.first.teks) }
        val teks = layak.map { rapikanPindaian(it.first.teks.replace(SAMPAH_CATATAN, "")) }
        val bahasa = bahasaTiapBlok(teks, teks.map { penebak.value.identifyLanguage(it).tunggu() }, tujuan)
        return layak.indices.mapNotNull { i ->
            val (isi, wadah) = layak[i]
            bahasa[i]?.let { Potong(BlokTeks(isi.kotak, teks[i], wadah, if (isi.tegak) 0 else isi.baris.map { b -> b.huruf }.average().toInt()), it) }
        }
    }

    override fun close() {
        pengenal.values.filter { it.isInitialized() }.forEach { it.value.close() }
        if (kiril.isInitialized()) kiril.value.close()
        if (penebak.isInitialized()) penebak.value.close()
        if (manga.isInitialized()) manga.value?.close()
    }

    private companion object {
        const val AKSARA = "aksara"
        const val SEKALIGUS = 4
        const val YAKIN_BEBAS = 0.8f
    }
}

private val TITIK = Regex("[．.・]{2,}")
// ML Kit kadang membaca garis panel sebagai "/" di depan tanda catatan.
private val SAMPAH_CATATAN = Regex("^[/|\\\\]+(?=[※＊*])")
private val Paragraf.yakin get() = baris.map { it.yakin }.average()
