package io.github.nyaw216.autotranslate.baca

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class Baris(val kotak: Kotak, val teks: String, val yakin: Float)

data class Paragraf(val baris: List<Baris>) {
    val kotak get() = Kotak(baris.minOf { it.kotak.kiri }, baris.minOf { it.kotak.atas }, baris.maxOf { it.kotak.kanan }, baris.maxOf { it.kotak.bawah })
    /** Benar bila barisnya berupa kolom dari atas ke bawah. */
    val tegak get() = baris.count { it.kotak.tinggi > 1.5 * it.kotak.lebar && it.teks.length > 1 } * 2 > baris.size
    val teks get() = baris.map { it.teks }.reduce { a, b -> if (a.last().tanpaSpasi() && b.first().tanpaSpasi()) a + b else "$a $b" }
}

/** Pengenal teks kadang membelah satu kalimat menjadi dua kotak. Yang jelas bersambung disatukan lagi. */
fun gabung(asal: List<Paragraf>): List<Paragraf> {
    val hasil = mutableListOf<Paragraf>()
    for (p in asal.sortedBy { it.kotak.atas }) {
        val i = hasil.indexOfLast { bersambung(it, p) }
        if (i < 0) hasil += p else hasil[i] = Paragraf(hasil[i].baris + p.baris)
    }
    return hasil
}

private fun bersambung(atas: Paragraf, bawah: Paragraf): Boolean {
    val a = atas.baris.last().kotak; val b = bawah.baris.first().kotak
    val besar = max(a.tinggi, b.tinggi)
    return min(a.tinggi, b.tinggi) >= 0.6 * besar &&
        b.atas - a.bawah in -besar / 3..(0.8 * besar).toInt() &&
        (abs(a.kiri - b.kiri) <= besar / 2 || abs((a.kiri + a.kanan) - (b.kiri + b.kanan)) <= besar) &&
        a.lebar >= 0.5 * b.lebar // baris pendek di atas baris panjang berarti judul, bukan sambungan
}

/** Baris mendatar dibaca dari atas, kolom tegak dibaca dari kanan. */
fun Paragraf.urut() = Paragraf(if (tegak) baris.sortedByDescending { it.kotak.kanan } else baris.sortedBy { it.kotak.atas })

/** Teks yang berada di balon yang sama dibaca sebagai satu ucapan. */
fun gabungKeBalon(p: List<Paragraf>, balon: List<Kotak>): List<Pair<Paragraf, Kotak?>> =
    p.groupBy { q ->
        val x = (q.kotak.kiri + q.kotak.kanan) / 2; val y = (q.kotak.atas + q.kotak.bawah) / 2
        balon.firstOrNull { x in it.kiri..it.kanan && y in it.atas..it.bawah }
    }.flatMap { (wadah, isi) ->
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

/** Efek suara di luar balon ("ドドド") hanya menutupi gambarnya bila diterjemahkan. */
fun efekSuara(b: BlokTeks) = b.wadah == null && b.teks.length <= 6 && b.teks.none { it.han() || it in 'Ａ'..'ｚ' }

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

/** Kode bahasa tiap teks, atau null bila tidak perlu diterjemahkan karena sudah berbahasa Indonesia. */
fun bahasaTiapBlok(teks: List<String>, tebakan: List<String>): List<String?> {
    val han = if (teks.any { t -> t.any { it.kana() } }) "ja" else "zh"
    val utama = teks.indices.filter { tebakan[it] != "und" && !teks[it].any { h -> h.kana() || h.han() || h.hangul() } }
        .groupBy { tebakan[it] }.maxByOrNull { (_, i) -> i.sumOf { teks[it].length } }?.key ?: "en"
    return teks.zip(tebakan) { t, kode ->
        val dugaan = if (kode == "und") utama else kode
        when {
            t.any { it.hangul() } -> "ko"
            t.any { it.kana() } -> "ja"
            t.any { it.han() } -> han
            dugaan in SENDIRI -> null
            // Tebakan untuk kata pendek sering salah: di halaman Indonesia hanya kalimat asing yang diambil.
            utama in SENDIRI && t.length < 20 -> null
            else -> dugaan
        }
    }
}

private val SENDIRI = setOf("id", "ms")
private val ALAMAT = Regex("(?i)(https?://|www\\.)\\S+|[\\w-]+(\\.[\\w-]+)*\\.[a-z]{2,}(/\\S*)?|[@#]\\S+|\\S+@\\S+")

private fun Char.kana() = this in '\u3041'..'\u30fa'
private fun Char.han() = this in '\u3400'..'\u9fff'
private fun Char.hangul() = this in '\uac00'..'\ud7a3'
private fun Char.tanpaSpasi() = this in '\u3000'..'\u9fff' || this in '\uff00'..'\uffef'
