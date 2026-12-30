package io.github.nyaw216.autotranslate.baca

import io.github.nyaw216.autotranslate.Tujuan
import kotlin.math.max

val jejakLayar = Jejak()

/**
 * Halaman yang pernah dibaca, dikenali dari gambarnya. Model bisa membaca coretan yang sama secara berbeda hanya karena
 * halamannya tergeser, jadi bagian yang gambarnya persis sama memakai bacaan lamanya. Yang disimpan sidiknya, bukan gambarnya,
 * dan hanya di RAM.
 */
class Jejak(private val maks: Int = 30) {
    internal class Layar(val sidik: Sidik, val tujuan: Tujuan, val potong: List<Potong>)

    private val isi = ArrayDeque<Layar>() // yang terbaru paling depan

    @Synchronized fun simpan(sidik: Sidik, tujuan: Tujuan, potong: List<Potong>) {
        isi.removeAll { it.tujuan == tujuan && it.sidik.sama(sidik) }
        isi.addFirst(Layar(sidik, tujuan, potong))
        if (isi.size > maks) isi.removeLast()
    }

    @Synchronized fun kosongkan() = isi.clear()

    /** Null bila tidak ada bagian layar ini yang pernah dibaca. */
    @Synchronized fun cari(baru: Sidik, tujuan: Tujuan): Kenal? {
        val letak = baru.letak()
        return isi.filter { it.tujuan == tujuan && it.sidik.seukuran(baru) }
            .flatMap { l -> l.sidik.geseran(letak).map { (geser, suara) -> Triple(l, geser, suara) } }
            .sortedByDescending { it.third }
            .map { (l, geser) -> Lapis(baru, l, geser) }.ifEmpty { null }?.let(::Kenal)
    }
}

/** Bagian layar [baru] yang sudah pernah dibaca di layar [lama], [geser] baris lebih ke bawah. */
internal class Lapis(private val baru: Sidik, private val lama: Jejak.Layar, private val geser: Int) {
    /** Bacaan lama di letaknya yang sekarang beserta luasnya semula. */
    val pakai: List<Pair<Potong, Int>>
    /** Letak bacaan lama yang tidak bisa dipakai, karena gambarnya berubah atau dulu terpotong. */
    private val gugur: List<Kotak>
    init {
        val (ada, tidak) = lama.potong.map { it.naik(geser) }.map { it to tampak(it.letak, it.blok.tinggiBaris) }.partition { it.second != null }
        pakai = ada.map { (p, t) -> p.potong(t!!) to p.letak.lebar * p.letak.tinggi }
        gugur = tidak.map { it.first.letak }
    }

    val utuh get() = geser == 0 && baru.sama(lama.sidik)
    fun tahu(k: Kotak, tinggiBaris: Int) = pakai.any { menutupi(it.first.letak, k) } || (tampak(k, tinggiBaris) != null && gugur.none { menutupi(it, k) })

    // Sekelilingnya ikut diperiksa: teks yang dulu terpotong tepi layar punya sambungan yang baru terlihat sekarang.
    private fun tampak(k: Kotak, tinggiBaris: Int) = baru.tampak(lama.sidik, geser, k, max(TEPI, 2 * tinggiBaris))

    private companion object { const val TEPI = 24 }
}

/** Gabungan [lapis] layar lama, dari yang paling banyak sama. */
class Kenal internal constructor(private val lapis: List<Lapis>) {
    /** Seluruh layarnya sama, jadi tidak ada yang perlu dibaca. */
    val utuh = lapis.first().utuh

    /** Bila teks yang sama pernah dibaca di beberapa layar, yang dipakai yang waktu itu paling utuh. */
    val potong: List<Potong> = if (utuh) lapis.first().pakai.map { it.first } else {
        val semua = lapis.flatMapIndexed { i, l -> l.pakai.map { (p, luas) -> Triple(i, p, luas) } }
        semua.filter { (i, p, luas) -> semua.none { (j, q, l) -> j != i && (l > luas || l == luas && j < i) && menutupi(q.letak, p.letak) } }.map { it.second }
    }

    /** Benar bila [k] sudah diwakili [potong], atau dulu memang diputuskan bukan teks asing. */
    fun tahu(k: Kotak, tinggiBaris: Int = 0) = lapis.any { it.tahu(k, tinggiBaris) }
}

private val Potong.letak get() = blok.wadah ?: blok.kotak
private fun Potong.naik(n: Int) = copy(blok = blok.copy(kotak = blok.kotak.naik(n), wadah = blok.wadah?.naik(n)))
private fun Kotak.naik(n: Int) = copy(atas = atas - n, bawah = bawah - n)
private fun Potong.potong(b: IntRange) = copy(blok = blok.copy(kotak = blok.kotak.potong(b), wadah = blok.wadah?.potong(b)))
private fun Kotak.potong(b: IntRange) = copy(atas = atas.coerceIn(b.first, b.last), bawah = bawah.coerceIn(b.first + 1, b.last + 1))

/** Satu angka untuk tiap potongan baris gambar. Baris sebelum [awal] (bilah status) tidak dihitung. */
class Sidik(px: IntArray, private val lebar: Int, private val tinggi: Int, private val awal: Int) {
    private val sel = IntArray(tinggi * KOLOM)

    init {
        for (y in awal until tinggi) for (k in 0 until KOLOM) {
            var h = k + 1
            for (x in y * lebar + lebar * k / KOLOM until y * lebar + lebar * (k + 1) / KOLOM) h = (h.rotateLeft(5) xor px[x]) * CAMPUR
            sel[y * KOLOM + k] = h
        }
    }

    internal fun seukuran(b: Sidik) = lebar == b.lebar && tinggi == b.tinggi && awal == b.awal
    internal fun sama(b: Sidik) = sel.contentEquals(b.sel)

    /** Baris tiap potongan yang hanya muncul sekali. Latar kosong berulang, jadi tidak bisa menunjukkan letak. */
    internal fun letak(): Map<Int, Int> {
        val m = HashMap<Int, Int>(sel.size * 2)
        for (i in awal * KOLOM until sel.size) m[sel[i]] = if (sel[i] in m) -1 else i / KOLOM
        return m
    }

    /** Geseran yang paling banyak disepakati, dan 0 untuk bilah yang diam di tempat, beserta jumlah suaranya. Kosong bila gambarnya memang lain. */
    internal fun geseran(letak: Map<Int, Int>): List<Pair<Int, Int>> {
        val suara = HashMap<Int, Int>()
        for (i in awal * KOLOM until sel.size) letak[sel[i]]?.let { if (it >= 0) suara.merge(i / KOLOM - it, 1, Int::plus) }
        return setOfNotNull(suara.maxByOrNull { it.value }?.key, 0).map { it to (suara[it] ?: 0) }.filter { it.second >= SUARA_MIN }
    }

    /**
     * Baris [k] yang terlihat, bila isinya beserta [tepi] baris di atas dan bawahnya sama dengan [lama] yang letaknya [geser] baris
     * lebih ke bawah. Null bila berbeda, atau lebih dari sepertiganya tertutup. Yang gambarnya diam di tempat saat halamannya
     * bergeser adalah bilah alat atau tombol melayang, jadi dianggap penutup, bukan perbedaan.
     */
    internal fun tampak(lama: Sidik, geser: Int, k: Kotak, tepi: Int): IntRange? {
        val kolom = k.kiri * KOLOM / lebar..(k.kanan - 1).coerceIn(0, lebar - 1) * KOLOM / lebar
        var dari = -1; var sampai = -1; var banyak = 0
        for (y in max(awal, k.atas - tepi) until minOf(tinggi, k.bawah + tepi)) {
            val ada = y + geser in awal until tinggi
            val beda = kolom.filter { !ada || sel[y * KOLOM + it] != lama.sel[(y + geser) * KOLOM + it] }
            if (beda.any { sel[y * KOLOM + it] != lama.sel[y * KOLOM + it] }) return null
            if (beda.isEmpty() && y in k.atas until k.bawah) { if (dari < 0) dari = y; sampai = y; banyak++ }
        }
        return if (banyak > 0 && banyak * 3 >= k.tinggi * 2) dari..sampai else null
    }

    private companion object {
        const val KOLOM = 8
        const val SUARA_MIN = 60
        const val CAMPUR = 0x01000193
    }
}
