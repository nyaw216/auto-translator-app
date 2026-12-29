package io.github.nyaw216.autotranslate.baca

/** Posisi dalam piksel gambar layar. */
data class Kotak(val kiri: Int, val atas: Int, val kanan: Int, val bawah: Int) {
    val lebar get() = kanan - kiri
    val tinggi get() = bawah - atas
}

/**
 * Satu potong teks yang diterjemahkan sebagai satu kesatuan.
 * [wadah] diisi bila teksnya berada di dalam bubble; terjemahannya boleh memakai seluruh ruang itu.
 * [tinggiBaris] adalah tinggi satu baris teks aslinya, 0 bila teksnya tegak atau tidak diketahui.
 * [yakin] keyakinan pembaca manga; rendah berarti isinya kemungkinan karangan.
 */
data class BlokTeks(val kotak: Kotak, val teks: String, val wadah: Kotak? = null, val tinggiBaris: Int = 0, val yakin: Float = 1f)
