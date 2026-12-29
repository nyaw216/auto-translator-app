package io.github.nyaw216.autotranslate

import io.github.nyaw216.autotranslate.baca.Kotak
import io.github.nyaw216.autotranslate.baca.menutupi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TambalTest {
    private val putih = 0xFFFFFFFF.toInt()
    private val hitam = 0xFF000000.toInt()

    /** Gambar 40x20 berlatar [latar] dengan garis-garis tulisan [tinta] di dalam kotak 10,5..30,15. */
    private fun gambar(latar: Int, tinta: Int) = IntArray(40 * 20) { i ->
        val x = i % 40; val y = i / 40
        if (x in 12..27 && y in 7..12 && x % 3 == 0) tinta else latar
    }
    private val kotak = Kotak(10, 5, 30, 15)

    @Test fun `warna latar dan tulisan mengikuti aslinya`() {
        val biru = 0xFF1A3FB0.toInt()
        assertEquals(Warna(putih, biru), warnaTambalan(gambar(putih, biru), 40, 20, kotak))
        assertEquals(Warna(hitam, putih), warnaTambalan(gambar(hitam, putih), 40, 20, kotak))
    }

    @Test fun `tulisan yang terlalu samar diganti hitam atau putih`() {
        val abu = 0xFFCCCCCC.toInt()
        assertEquals(Warna(putih, hitam), warnaTambalan(gambar(putih, abu), 40, 20, kotak))
    }

    @Test fun `kotak yang keluar dari gambar tidak membuat galat`() {
        assertEquals(putih, warnaTambalan(gambar(putih, hitam), 40, 20, Kotak(-5, -5, 50, 40)).latar)
    }

    @Test fun `teks pendek boleh melebar sampai tetangganya, tidak menimpanya`() {
        val a = Kotak(100, 100, 180, 140)
        val kanan = Kotak(400, 110, 500, 150)
        val bawah = Kotak(100, 300, 900, 340)
        val r = ruangBebas(a, listOf(a, kanan, bawah), lebarLayar = 1080, jarak = 10)
        assertEquals(390, r.kanan)
        assertEquals(100, r.atas); assertEquals(140, r.bawah)
        assertEquals(10, r.kiri)
    }

    @Test fun `kotak yang sudah bertumpuk tidak menyusut`() {
        val a = Kotak(100, 100, 300, 140)
        val r = ruangBebas(a, listOf(a, Kotak(250, 100, 500, 140)), lebarLayar = 1080, jarak = 10)
        assertTrue(r.kiri <= a.kiri && r.kanan >= a.kanan)
    }

    /** Balon oval 60x40 berlatar putih bergaris tepi hitam, tulisan hitam di tengah, abu-abu di luarnya. */
    @Test fun `tambalan mengikuti bentuk balon`() {
        val abu = 0xFF808080.toInt()
        val gambar = IntArray(60 * 40) { i ->
            val x = (i % 60 - 29.5) / 29.5; val y = (i / 60 - 19.5) / 19.5; val r = x * x + y * y
            when {
                r > 1.0 -> abu
                r > 0.8 -> hitam
                i % 60 in 25..34 && i / 60 in 15..24 && i % 2 == 0 -> hitam
                else -> putih
            }
        }
        val isi = isiBalon(gambar, 60, 40, Kotak(0, 0, 60, 40), putih)
        fun di(x: Int, y: Int) = isi[y * 60 + x]
        assertEquals("sudut di luar balon", 0, di(1, 1))
        assertEquals("garis tepi", 0, di(29, 0))
        assertEquals("tulisan", putih, di(26, 16))
        assertEquals("ruang kosong di dalam", putih, di(15, 20))
    }

    @Test fun `label bunyi di bawahnya, pindah ke atas lalu menumpang bila terhalang`() {
        val bunyi = Kotak(100, 100, 200, 200)
        assertEquals(Kotak(120, 200, 180, 230), tempatLabel(bunyi, 60, 30, emptyList(), 1000, 1000))
        val bawah = Kotak(0, 210, 300, 300)
        assertEquals(Kotak(120, 70, 180, 100), tempatLabel(bunyi, 60, 30, listOf(bawah), 1000, 1000))
        assertEquals(Kotak(120, 170, 180, 200), tempatLabel(bunyi, 60, 30, listOf(bawah, Kotak(0, 0, 300, 90)), 1000, 1000))
        assertEquals("tidak keluar layar", Kotak(0, 200, 160, 230), tempatLabel(Kotak(0, 100, 40, 200), 160, 30, emptyList(), 1000, 1000))
    }

    @Test fun `teks yang cuma bersenggolan dengan balon sebelah bukan teks yang sama`() {
        val balon = Kotak(100, 850, 500, 1000)
        assertFalse(menutupi(balon, Kotak(100, 780, 300, 855)))
        assertTrue(menutupi(balon, Kotak(200, 870, 400, 930)))
    }

    @Test fun `bilah menepi hanya bila tempat lain lebih kosong`() {
        val bilah = Kotak(400, 2000, 700, 2100); val pilihan = listOf(0, 350, -350)
        assertEquals(0, geserBilah(bilah, emptyList(), pilihan))
        assertEquals(0, geserBilah(bilah, listOf(Kotak(0, 1500, 1080, 1900)), pilihan))
        assertEquals(350, geserBilah(bilah, listOf(Kotak(50, 1990, 600, 2050)), pilihan))
        assertEquals(-350, geserBilah(bilah, listOf(Kotak(450, 1990, 1000, 2050)), pilihan))
        assertEquals(0, geserBilah(bilah, listOf(Kotak(0, 1990, 1080, 2150)), pilihan)) // di mana pun sama saja
    }
}
