package io.github.nyaw216.autotranslate.caption

import io.github.nyaw216.autotranslate.HZ
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PemotongSuaraTest {
    /** Memutar suara selama [detik]; [bicara] menentukan kapan ada orang bicara. Mengembalikan (detik dipotong, lama potongan). */
    private fun putar(detik: Double, bicara: (Double) -> Boolean): List<Pair<Double, Double>> {
        val p = PemotongSuara()
        return (1..(detik * HZ / JENDELA).toInt()).mapNotNull { i ->
            val t = i * JENDELA / HZ.toDouble()
            val ada = bicara(t)
            p.tambah(FloatArray(JENDELA) { if (ada) 0.3f else 0f }, if (ada) 0.9f else 0.05f)?.let { t to it.size / HZ.toDouble() }
        }
    }

    @Test fun `jeda napas mengakhiri ucapan, dengan sedikit ruang di depannya`() {
        val (kapan, lama) = putar(6.0) { it in 1.0..3.0 }.single()
        assertEquals(3.35, kapan, 0.07)
        assertEquals(2.65, lama, 0.1)
    }

    @Test fun `hening tidak pernah menghasilkan ucapan`() = assertEquals(emptyList<Any>(), putar(60.0) { false })

    @Test fun `kata pendek tidak dipotong di jeda yang terlalu singkat`() =
        assertEquals(1, putar(5.0) { it in 1.0..1.4 || it in 1.8..2.6 }.size)

    @Test fun `bicara tanpa jeda dipotong tanpa kehilangan suara`() {
        val h = putar(30.0) { it > 1.0 }
        assertTrue("$h", h.all { it.second <= 4.6 })
        assertTrue("semua suara ikut: ${h.sumOf { it.second }}", h.sumOf { it.second } > 30 - 1 - 4.6)
    }

    @Test fun `potongan paksa jatuh di celah antarkata`() {
        // Celah 0,1 detik terlalu singkat untuk dianggap jeda, tetapi tempat terbaik untuk memotong.
        val (_, lama) = putar(8.0) { it > 1.0 && it !in 4.7..4.8 }.first()
        assertEquals(4.75 - 1.0 + 0.3, lama, 0.12)
    }
}

class TelingaTest {
    @Test fun `model yang banyak menulis huruf menang`() {
        assertEquals(Telinga.JEPANG, pilihTelinga(4f, "Anasi dživo armas to getune džimini orto", "そこの上流から丸太を組んでいかだにして"))
        assertEquals(Telinga.UMUM, pilihTelinga(4f, "You also saw that we have a new leader, she joined us", "そう"))
        assertEquals(Telinga.LAIN, pilihTelinga(4f, "It's mono", "はい"))
        assertEquals("Inggris yang dieja dengan katakana", Telinga.UMUM, pilihTelinga(2.3f, "and it goes down to the", "マロスマクロスマます"))
    }

    @Test fun `satu ucapan yang meragukan tidak mengganti bahasa, tetapi pergantian yang jelas langsung diikuti`() {
        val p = PemilihTelinga()
        val inggris = "You also saw that we have a new leader, she joined us"
        assertEquals(Telinga.UMUM, p.putuskan(4f, inggris, "そう"))
        assertEquals("tawa", Telinga.UMUM, p.putuskan(3f, "ha", "はは"))
        assertEquals("meleset sekali", Telinga.UMUM, p.putuskan(3f, "Oh hashi wa", "おはしわさんね、は"))
        assertEquals("jelas Jepang", Telinga.JEPANG, p.putuskan(4f, "Anasi armas to getune", "そこの上流から丸太を組んでいかだにして"))
        assertEquals("kembali ke Inggris", Telinga.UMUM, p.putuskan(4f, inggris, "はい"))
        repeat(2) { assertEquals(Telinga.UMUM, p.putuskan(4f, "mono", "はい")) }
        assertEquals("bahasa ketiga", Telinga.LAIN, p.putuskan(4f, "mono", "はい"))
    }

    @Test fun `tulisan ngawur dari model yang salah membuat model satunya ditanya`() {
        assertTrue(meyakinkan(4.4f, Telinga.UMUM, "use cases and success stories as a reference for other customers."))
        assertTrue(!meyakinkan(4f, Telinga.UMUM, "Sono Giorgio Carà, valutavo!"))
        assertTrue(!meyakinkan(1.6f, Telinga.JEPANG, "無理"))
    }
}

class TeksCaptionTest {
    @Test fun `gagap dan pengisi dibuang`() {
        assertEquals("I guess that was fine", bersihkanGagap("um I guess I guess that was uh fine"))
        assertEquals("the film is great", bersihkanGagap("the the film is, is great").replace(",", ""))
        assertEquals("そうですね", bersihkanGagap("そうですね"))
    }

    @Test fun `ucapan yang menumpuk dibatasi, yang terbaru selalu ikut`() {
        assertEquals(listOf("b", "c"), terbaru(listOf("a", "b", "c")) { if (it == "a") 200 else 120 })
        assertEquals(listOf("panjang"), terbaru(listOf("a", "panjang")) { if (it == "a") 5 else 900 })
    }

    @Test fun `teks yang sudah tampil tidak pernah berubah`() {
        val t = TeksBerjalan(); val tampil = mutableListOf<String>()
        for (s in listOf("Soal", "Soal film", "Soal film itu")) { t.tulis(s); tampil += t.teks }
        t.selesai("Soal film itu,"); tampil += t.teks
        t.tulis("aku suka"); tampil += t.teks
        t.selesai("aku suka banget."); tampil += t.teks
        assertEquals("Soal film itu, aku suka banget.", t.teks)
        tampil.zipWithNext { a, b -> assertTrue("$a -> $b", b.startsWith(a)) }
    }

    @Test fun `baris yang bergulir hilang dan tidak kembali saat kalimatnya bertambah`() {
        val t = TeksBerjalan()
        t.selesai("Baris satu"); t.tulis("baris dua masih ditu")
        t.gulir("Baris satu baris ".length)
        assertEquals("dua masih", t.teks)
        t.tulis("baris dua masih ditulis teru")
        assertEquals("dua masih ditulis", t.teks)
        t.selesai("baris dua masih ditulis terus.")
        assertEquals("dua masih ditulis terus.", t.teks)
    }
}
