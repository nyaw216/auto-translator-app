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

    private val kafe = listOf("В старом центре города осталось много небольших кофеен.", "жители.", "Мы работаем с 8 утра до 5 вечера.", "Подробнее", "Что попробовать")

    @Test fun `jawaban yang bergeser dari nomornya diminta lagi mulai dari yang bergeser`() {
        val geser = mapOf(0 to "Many small coffee shops remain in the old city center.", 1 to "We work from 8 a.m. to 5 p.m.", 2 to "More details", 4 to "What to try")
        assertEquals(listOf(1, 2, 3, 4), diragukan(kafe, geser))
        val panjang = mapOf(0 to "Satu", 1 to "Semua pengunjung yang membawa anak kecil selalu diterima dengan senang hati.", 2 to "Kami buka.", 3 to "a", 4 to "b")
        assertEquals(listOf(1, 2, 3, 4), diragukan(kafe, panjang))
    }

    @Test fun `jawaban yang hanya terlewat diminta lagi sendiri, yang sudah benar tidak`() {
        assertEquals(listOf(3), diragukan(kafe, mapOf(0 to "Banyak kafe kecil.", 1 to "penduduk.", 2 to "Kami buka dari pukul 8 pagi sampai 5 sore.", 4 to "Yang patut dicoba")))
        val jam = listOf("午後8時半まで", "二つください", "一万円です")
        assertEquals(emptyList<Int>(), diragukan(jam, mapOf(0 to "Sampai pukul 20.30", 1 to "Minta 2, ya.", 2 to "Harganya 10.000 yen.")))
    }
}
