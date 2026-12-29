package io.github.nyaw216.autotranslate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BagiKalimatTest {
    @Test fun `paragraf pendek dan baris kosong dibiarkan utuh`() {
        assertEquals(listOf("Halo. Apa kabar?"), bagiKalimat("Halo. Apa kabar?"))
        assertEquals(listOf(""), bagiKalimat(""))
    }

    @Test fun `paragraf panjang dipecah di akhir kalimat tanpa kehilangan isi`() {
        val satu = "Kalimat ini cukup panjang untuk mengisi satu baris penuh."
        val hasil = bagiKalimat(List(20) { satu }.joinToString(" "), 200)
        assertTrue(hasil.all { it.length <= 200 && it.endsWith(".") })
        assertEquals(20, hasil.sumOf { h -> h.count { it == '.' } })
    }

    @Test fun `kalimat Jepang disambung tanpa spasi`() =
        assertEquals(listOf("行くぞ！早く！", "待って。"), bagiKalimat("行くぞ！早く！待って。", 8))
}
