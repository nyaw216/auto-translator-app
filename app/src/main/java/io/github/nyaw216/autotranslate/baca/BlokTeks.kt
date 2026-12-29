package io.github.nyaw216.autotranslate.baca

/** Kotak dalam piksel screenshot. Tepi kanan dan bawah tidak termasuk. */
data class Kotak(val kiri: Int, val atas: Int, val kanan: Int, val bawah: Int) {
    val lebar get() = kanan - kiri
    val tinggi get() = bawah - atas
}

/**
 * Satu kesatuan yang diterjemahkan sekaligus: satu paragraf, atau satu bubble komik.
 * @param kotak letak teks aslinya, yang akan ditutup
 * @param wadah ruang yang boleh dipakai terjemahannya, misalnya seluruh bubble. Null berarti sama dengan [kotak]
 */
data class BlokTeks(val kotak: Kotak, val teks: String, val wadah: Kotak? = null)
