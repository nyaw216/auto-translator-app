package io.github.nyaw216.autotranslate

import io.github.nyaw216.autotranslate.baca.Kotak
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

data class Warna(val latar: Int, val tinta: Int)

/** Warna latar diambil dari tepi kotak, warna tulisan dari piksel di dalamnya yang paling berbeda. */
fun warnaTambalan(px: IntArray, lebar: Int, tinggi: Int, k: Kotak): Warna {
    val x0 = (k.kiri - 2).coerceIn(0, lebar - 1); val x1 = (k.kanan + 1).coerceIn(x0, lebar - 1)
    val y0 = (k.atas - 2).coerceIn(0, tinggi - 1); val y1 = (k.bawah + 1).coerceIn(y0, tinggi - 1)
    val tepi = ArrayList<Int>()
    for (x in x0..x1) { tepi += px[y0 * lebar + x]; tepi += px[y1 * lebar + x] }
    for (y in y0..y1) { tepi += px[y * lebar + x0]; tepi += px[y * lebar + x1] }
    val latar = terbanyak(tepi)

    val langkah = max(1, sqrt((x1 - x0) * (y1 - y0) / 20_000.0).toInt())
    val isi = ArrayList<Int>()
    for (y in y0..y1 step langkah) for (x in x0..x1 step langkah) isi += px[y * lebar + x]
    val batas = isi.maxOf { beda(it, latar) } / 2
    val tinta = isi.filter { beda(it, latar) > batas }.takeIf { it.isNotEmpty() }?.let(::terbanyak) ?: latar
    return Warna(latar, if (kontras(tinta, latar) >= 4.5) tinta else if (kontras(HITAM, latar) >= kontras(PUTIH, latar)) HITAM else PUTIH)
}

/**
 * Piksel seluas [balon]: warna [latar] di bagian dalam balon termasuk tulisannya, 0 di garis tepi dan di luarnya.
 * Caranya merambat dari tepi kotak melewati semua yang bukan latar. Tulisan tidak terjangkau karena dikelilingi latar.
 */
fun isiBalon(px: IntArray, lebar: Int, tinggi: Int, balon: Kotak, latar: Int): IntArray {
    val w = balon.lebar; val h = balon.tinggi
    fun asing(x: Int, y: Int): Boolean {
        val gx = balon.kiri + x; val gy = balon.atas + y
        return gx !in 0 until lebar || gy !in 0 until tinggi || beda(px[gy * lebar + gx], latar) > 40 * 40
    }
    val luar = BooleanArray(w * h)
    val antre = ArrayDeque<Int>()
    fun coba(x: Int, y: Int) {
        if (x in 0 until w && y in 0 until h && !luar[y * w + x] && asing(x, y)) { luar[y * w + x] = true; antre += y * w + x }
    }
    for (x in 0 until w) { coba(x, 0); coba(x, h - 1) }
    for (y in 0 until h) { coba(0, y); coba(w - 1, y) }
    while (antre.isNotEmpty()) {
        val i = antre.removeFirst()
        coba(i % w - 1, i / w); coba(i % w + 1, i / w); coba(i % w, i / w - 1); coba(i % w, i / w + 1)
    }
    return IntArray(w * h) { if (luar[it]) 0 else latar }
}

/** Terjemahan sering lebih panjang dari aslinya: kotak boleh melebar sampai hampir menyentuh teks di sebelahnya. */
fun ruangBebas(k: Kotak, semua: List<Kotak>, lebarLayar: Int, jarak: Int): Kotak {
    val sebaris = semua.filter { it !== k && it.atas < k.bawah && it.bawah > k.atas }
    val kanan = sebaris.filter { it.kiri >= k.kanan }.minOfOrNull { it.kiri } ?: lebarLayar
    val kiri = sebaris.filter { it.kanan <= k.kiri }.maxOfOrNull { it.kanan } ?: 0
    return k.copy(kiri = min(k.kiri, kiri + jarak), kanan = max(k.kanan, kanan - jarak))
}

/** Label kecil untuk efek suara: di bawah bunyinya, kalau terhalang di atasnya, kalau tetap terhalang menumpang di dalamnya. */
fun tempatLabel(bunyi: Kotak, lebar: Int, tinggi: Int, halangan: List<Kotak>, layarLebar: Int, layarTinggi: Int): Kotak {
    val kiri = ((bunyi.kiri + bunyi.kanan - lebar) / 2).coerceIn(0, max(0, layarLebar - lebar))
    val calon = listOf(bunyi.bawah, bunyi.atas - tinggi, bunyi.bawah - tinggi).map { Kotak(kiri, it, kiri + lebar, it + tinggi) }
    return calon.firstOrNull { l ->
        l.atas >= 0 && l.bawah <= layarTinggi && halangan.none { it.kiri < l.kanan && l.kiri < it.kanan && it.atas < l.bawah && l.atas < it.bawah }
    } ?: calon.last()
}

private const val HITAM = 0xFF000000.toInt()
private const val PUTIH = 0xFFFFFFFF.toInt()

private fun Int.r() = this shr 16 and 255
private fun Int.g() = this shr 8 and 255
private fun Int.b() = this and 255

private fun beda(a: Int, b: Int): Int {
    val r = a.r() - b.r(); val g = a.g() - b.g(); val u = a.b() - b.b()
    return r * r + g * g + u * u
}

/** Rata-rata dari kelompok warna yang paling sering muncul. */
private fun terbanyak(px: List<Int>): Int {
    val k = px.groupBy { it and 0xF0F0F0 }.maxBy { it.value.size }.value
    return HITAM or (k.sumOf { it.r() } / k.size shl 16) or (k.sumOf { it.g() } / k.size shl 8) or (k.sumOf { it.b() } / k.size)
}

private fun terang(c: Int): Double {
    fun f(v: Int) = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * f(c.r()) + 0.7152 * f(c.g()) + 0.0722 * f(c.b())
}

private fun kontras(a: Int, b: Int): Double {
    val x = terang(a); val y = terang(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)
}

/** Geseran yang paling sedikit menutupi [isi]. Kalau sama, yang disebut lebih dulu menang. */
fun geserBilah(bilah: Kotak, isi: List<Kotak>, geseran: List<Int>): Int = geseran.minBy { g ->
    isi.sumOf { k ->
        val lebar = minOf(bilah.kanan + g, k.kanan) - maxOf(bilah.kiri + g, k.kiri)
        val tinggi = minOf(bilah.bawah, k.bawah) - maxOf(bilah.atas, k.atas)
        maxOf(0, lebar).toLong() * maxOf(0, tinggi)
    }
}
