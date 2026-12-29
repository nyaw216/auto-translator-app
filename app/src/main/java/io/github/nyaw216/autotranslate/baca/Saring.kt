package io.github.nyaw216.autotranslate.baca

import io.github.nyaw216.autotranslate.Tujuan
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** [huruf] tinggi hurufnya; pada baris miring jauh lebih kecil daripada tinggi [kotak]. */
data class Baris(val kotak: Kotak, val teks: String, val yakin: Float, val huruf: Int = kotak.tinggi)

data class Paragraf(val baris: List<Baris>) {
    val kotak get() = Kotak(baris.minOf { it.kotak.kiri }, baris.minOf { it.kotak.atas }, baris.maxOf { it.kotak.kanan }, baris.maxOf { it.kotak.bawah })
    /** Benar bila barisnya berupa kolom dari atas ke bawah. */
    val tegak get() = baris.count { it.kotak.tinggi > 1.5 * it.kotak.lebar && it.teks.length > 1 } * 2 > baris.size
    val teks get() = baris.map { it.teks }.reduce { a, b -> if (a.last().tanpaSpasi() && b.first().tanpaSpasi()) a + b else "$a $b" }
}

/**
 * Pengenal teks kadang membelah satu kalimat menjadi dua kotak. Yang jelas bersambung disatukan lagi,
 * kecuali barisnya berada di [balon] yang berbeda (misalnya balon di dua halaman yang tampil sekaligus).
 */
fun gabung(asal: List<Paragraf>, balon: List<Kotak> = emptyList()): List<Paragraf> {
    val hasil = mutableListOf<Paragraf>()
    for (p in asal.sortedBy { it.kotak.atas }) {
        val i = hasil.indexOfLast { bersambung(it, p) && balonDari(it.baris.last().kotak, balon) == balonDari(p.baris.first().kotak, balon) }
        if (i < 0) hasil += p else hasil[i] = Paragraf(hasil[i].baris + p.baris)
    }
    return hasil
}

private fun balonDari(k: Kotak, balon: List<Kotak>): Kotak? {
    val x = (k.kiri + k.kanan) / 2; val y = (k.atas + k.bawah) / 2
    return balon.filter { x in it.kiri..it.kanan && y in it.atas..it.bawah }.minByOrNull { it.lebar * it.tinggi }
}

private fun bersambung(atas: Paragraf, bawah: Paragraf): Boolean {
    // Kolom tegak tidak berlanjut ke bawah, dan "tinggi baris"-nya sepanjang kolom: jarak antarbalon pun tampak dekat.
    if (atas.tegak || bawah.tegak) return false
    val a = atas.baris.last().kotak; val b = bawah.baris.first().kotak
    val besar = max(a.tinggi, b.tinggi)
    // "жители." atau "we are sure" tidak punya huruf tinggi, jadi kotaknya hanya separuh baris di atasnya.
    val pendek = RENDAH.matches(bawah.baris.first().teks)
    val atasB = if (pendek) min(b.atas, b.bawah - besar) else b.atas
    return min(a.tinggi, b.tinggi) >= (if (pendek) 0.4 else 0.6) * besar &&
        atasB - a.bawah in -besar / 3..(0.8 * besar).toInt() &&
        (abs(a.kiri - b.kiri) <= besar / 2 || abs((a.kiri + a.kanan) - (b.kiri + b.kanan)) <= besar) &&
        a.lebar >= 0.5 * b.lebar // baris pendek di atas baris panjang berarti judul, bukan sambungan
}

private val RENDAH = Regex("[acegmnopqrsuvwxyzагежзиклмнопрстухчшъыьэюя.,…\\s]+")

/** Baris mendatar dibaca dari atas, kolom tegak dibaca dari kanan. */
fun Paragraf.urut() = Paragraf(if (tegak) baris.sortedByDescending { it.kotak.kanan } else baris.sortedBy { it.kotak.atas })

/** Teks yang berada di balon yang sama dibaca sebagai satu ucapan. */
fun gabungKeBalon(p: List<Paragraf>, balon: List<Kotak>): List<Pair<Paragraf, Kotak?>> =
    p.groupBy { balonDari(it.kotak, balon) }.flatMap { (wadah, isi) ->
        if (wadah == null) isi.map { it to null }
        else listOf(Paragraf(isi.flatMap { it.baris }).urut() to wadah)
    }

/**
 * Memilih yang perlu dibaca ulang oleh pembaca manga. Pembaca itu hanya paham potongan kecil tulisan komik:
 * paragraf web yang diberikan kepadanya dijawab dengan karangan. Jadi teks mendatar yang sudah terbaca jelas tidak ikut.
 */
fun khasManga(temuan: List<Temuan>, baris: List<Baris>): List<Temuan> {
    val isi = temuan.map { t ->
        baris.filter { b -> (b.kotak.kiri + b.kotak.kanan) / 2 in t.kotak.kiri..t.kotak.kanan && (b.kotak.atas + b.kotak.bawah) / 2 in t.kotak.atas..t.kotak.bawah }
    }
    val adaTegak = isi.any { it.isNotEmpty() && Paragraf(it).tegak }
    return temuan.filterIndexed { i, t ->
        when {
            isi[i].isEmpty() -> t.wadah != null || adaTegak
            Paragraf(isi[i]).tegak -> isi[i].size <= 8
            else -> t.wadah != null && isi[i].map { it.yakin }.average() < 0.7
        }
    }
}

/**
 * Teks komik yang siap diterjemahkan. Bunyi di luar balon dijawab kamus ([Potong.jadi]); bunyi yang tak dikenal
 * menghasilkan null, karena terjemahan mesinnya ngawur dan hanya menutupi gambar.
 */
fun siap(blok: BlokTeks, bahasa: String, tujuan: Tujuan = Tujuan.INDONESIA): Potong? {
    if (blok.wadah != null) return Potong(blok, bahasa)
    (onomatope(blok.teks) ?: papan(blok.teks))?.let { return Potong(blok, bahasa, it.menurut(tujuan)) }
    val pendek = blok.teks.length <= 6 && blok.teks.none { it.han() || it in 'Ａ'..'ｚ' }
    return Potong(blok, bahasa).takeUnless { pendek && (miripBunyi(blok.teks) || blok.teks.count { it.kana() } <= 2) }
}

/**
 * Bunyi di luar balon yang terbaca ML Kit tetapi tidak ada di kamus: sering salah satu-dua hurufnya
 * (パチパチ jadi パチバチ), jadi dibaca ulang oleh pembaca manga yang paham huruf gambar.
 */
fun bunyiBebas(temuan: List<Temuan>, baris: List<Baris>): List<Temuan> = temuan.filter { t ->
    val teks = baris.filter { b -> (b.kotak.kiri + b.kotak.kanan) / 2 in t.kotak.kiri..t.kotak.kanan && (b.kotak.atas + b.kotak.bawah) / 2 in t.kotak.atas..t.kotak.bawah }
        .joinToString("") { it.teks }
    t.wadah == null && teks.length in 1..8 && teks.none { it.han() || it.isDigit() || (it.isLetter() && it.code < 0x3000) } &&
        onomatope(teks) == null && papan(teks) == null
}

/** Benar bila [a] dan [b] teks yang sama di layar, bukan sekadar bersenggolan dengan balon sebelahnya. */
fun menutupi(a: Kotak, b: Kotak): Boolean {
    val lebar = min(a.kanan, b.kanan) - max(a.kiri, b.kiri)
    val tinggi = min(a.bawah, b.bawah) - max(a.atas, b.atas)
    return lebar > 0 && tinggi > 0 && lebar * tinggi > 0.3 * min(a.lebar * a.tinggi, b.lebar * b.tinggi)
}

/** Benar bila pengenal [aksara] memang membaca aksaranya sendiri, bukan menebak-nebak aksara lain. */
fun cocok(aksara: String, p: List<Paragraf>): Boolean {
    val teks = p.flatMap { it.baris }.filter { it.yakin >= 0.45f }.joinToString("") { it.teks }
    val kana = teks.count { it.kana() }; val han = teks.count { it.han() }
    val banyakKana = kana * 10 >= kana + han
    return when (aksara) {
        "ja" -> kana + han >= 2 && banyakKana
        "zh" -> han >= 2 && !banyakKana
        "ko" -> teks.count { it.hangul() } >= 2
        else -> false
    }
}

fun perluDiterjemahkan(teks: String): Boolean {
    val t = teks.trim()
    return (t.any { it.kana() || it.han() || it.hangul() } || t.count { it.isLetter() } >= 2) && !ALAMAT.matches(t)
}

/**
 * Memperbaiki hasil pindai sebelum diterjemahkan. Komik sering ditulis kapital semua, dan itu membuat penerjemahnya kacau:
 * baris hilang, "PRINCESS" jadi "Prinses". Diubah ke huruf kalimat, sekalian kata yang terpenggal dan angka di tengah kata.
 */
fun rapikanPindaian(teks: String): String {
    val t = teks.trim().replace(Regex("\\s+"), " ").replace(GAGAP, "")
    val huruf = t.filter { it in 'A'..'Z' || it in 'a'..'z' && it != 'l' } // l kecil sering sebenarnya I
    val singkatan = huruf.length < if (' ' in t) 2 else 4
    if (singkatan || AKSARA_TIMUR.containsMatchIn(t) || huruf.count(Char::isUpperCase) < huruf.length * 0.9) return t
    return TERPENGGAL.replace(t) { m -> val (a, b) = m.destructured; if (b.startsWith(a)) m.value else a + b } // "I- I" itu gagap
        .split(' ').joinToString(" ", transform = ::hurufMirip).lowercase()
        .replace(AWAL_KALIMAT) { it.groupValues[1] + it.groupValues[2].uppercase() }
        .replace(Regex("\\bi\\b"), "I")
}

private fun hurufMirip(kata: String): String {
    if (kata.none(Char::isLetter)) return kata
    val k = kata.replace('l', 'I').replace('|', 'I')
    if (k.count(Char::isDigit) != 1) return k
    return k.replace(Regex("(?<=[A-Z])0|0(?=[A-Z])"), "O").replace(Regex("(?<=[A-Z])1(?=[A-Z])"), "I").replace(Regex("(?<=[A-Z])4(?=[A-Z])"), "A")
}

private val GAGAP = Regex("(?<![\\p{L}ー])([ぁ-んァ-ン])(?:[、…・]|っ、)+(?=\\1)")
private val TERPENGGAL = Regex("([A-Za-z]{2,})- ([A-Za-z]{2,})")
private val AWAL_KALIMAT = Regex("(^[^a-z0-9]*|[.!?…]+[\"')\\]]* +)([a-z])")
private val AKSARA_TIMUR = Regex("[\\u3040-\\u30ff\\u3400-\\u9fff\\uac00-\\ud7a3]")

/** Kode bahasa tiap teks, atau null bila tidak perlu diterjemahkan karena sudah berbahasa tujuannya. */
fun bahasaTiapBlok(teks: List<String>, tebakan: List<String>, tujuan: Tujuan = Tujuan.INDONESIA): List<String?> {
    val han = if (teks.any { t -> t.any { it.kana() } }) "ja" else "zh"
    val utama = teks.indices.filter { tebakan[it] != "und" && !teks[it].any { h -> h.kana() || h.han() || h.hangul() } }
        .groupBy { tebakan[it] }.maxByOrNull { (_, i) -> i.sumOf { teks[it].length } }?.key ?: "en"
    return teks.zip(tebakan) { t, kode ->
        val dugaan = if (kode == "und") utama else kode
        when {
            t.any { it.hangul() } -> "ko"
            t.any { it.kana() } -> "ja"
            t.any { it.han() } -> han
            dugaan in tujuan.sendiri -> null
            // Tebakan untuk kata pendek sering salah: di halaman berbahasa tujuan hanya kalimat asing yang diambil.
            utama in tujuan.sendiri && t.length < 20 -> null
            else -> dugaan
        }
    }
}

private val ALAMAT = Regex("(?i)(https?://|www\\.)\\S+|[\\w-]+(\\.[\\w-]+)*\\.[a-z]{2,}(/\\S*)?|[@#]\\S+|\\S+@\\S+")

private fun Char.kana() = this in '\u3041'..'\u30fa'
private fun Char.han() = this in '\u3400'..'\u9fff'
private fun Char.hangul() = this in '\uac00'..'\ud7a3'
private fun Char.tanpaSpasi() = this in '\u3000'..'\u9fff' || this in '\uff00'..'\uffef'

/**
 * Salinan gambar tanpa bilah status dan garis gestur. Jam, ikon baterai, dan warna garisnya berubah terus, dan perubahan
 * sekecil itu pun membuat coretan kecil di halaman yang sama terbaca lain. Di bawah, hanya bagian tengahnya yang ditutup.
 */
fun tanpaBilahSistem(px: IntArray, lebar: Int, tinggi: Int, atas: Int, bawah: Int): IntArray = px.copyOf().also { b ->
    b.fill(PUTIH, 0, minOf(atas, tinggi) * lebar)
    for (y in maxOf(0, tinggi - bawah) until tinggi) b.fill(PUTIH, y * lebar + lebar * 3 / 10, y * lebar + lebar * 7 / 10)
}

private const val PUTIH = -1
