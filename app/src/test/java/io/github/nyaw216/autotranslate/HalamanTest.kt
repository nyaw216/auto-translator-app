package io.github.nyaw216.autotranslate

import org.junit.Assert.assertEquals
import org.junit.Test

class HalamanTest {
    @Test fun `teks bernomor tetap satu baris walau aslinya berbaris-baris`() =
        assertEquals("[1] Halo dunia\n[2] Dua", nomori(listOf("Halo\ndunia", " Dua ")))

    @Test fun `baris yang masih ditulis model belum dianggap jadi`() =
        assertEquals(mapOf(0 to "Tunggu!"), bacaNomor("[1] Tunggu!\n[2] Ada ap", jumlah = 2, selesai = false))

    @Test fun `baris terakhir diambil setelah model selesai`() =
        assertEquals(mapOf(0 to "Tunggu!", 1 to "Ada apa?"), bacaNomor("[1] Tunggu!\n[2] Ada apa?", jumlah = 2, selesai = true))

    @Test fun `nomor di luar daftar, ganda, dan baris tanpa nomor diabaikan`() =
        assertEquals(
            mapOf(0 to "Satu"),
            bacaNomor("Berikut terjemahannya:\n[1] Satu\n[1] Ganda\n[9] Mengada-ada\n[2]\n", jumlah = 2, selesai = true),
        )

    @Test fun `layar panjang dibagi tanpa kehilangan atau menukar urutan`() {
        val teks = List(30) { "x".repeat(100) + it }
        val bagian = bagiHalaman(teks, maksHuruf = 600)
        assertEquals(teks.indices.toList(), bagian.flatten())
        assert(bagian.all { b -> b.sumOf { teks[it].length } <= 600 })
    }

    @Test fun `satu teks yang melebihi batas tetap dikirim sendirian`() =
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), bagiHalaman(listOf("a", "b".repeat(900), "c"), maksHuruf = 600))
}
