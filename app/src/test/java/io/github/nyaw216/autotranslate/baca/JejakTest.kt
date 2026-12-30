package io.github.nyaw216.autotranslate.baca

import io.github.nyaw216.autotranslate.Tujuan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class JejakTest {
    private val lebar = 80
    private val tinggi = 400
    private fun halaman(benih: Int) = Random(benih).let { r -> IntArray(lebar * 1000) { r.nextInt() } }
    private fun layar(halaman: IntArray, gulir: Int) = halaman.copyOfRange(gulir * lebar, (gulir + tinggi) * lebar)
    private fun sidik(px: IntArray) = Sidik(px, lebar, tinggi, awal = 10)
    private fun potong(teks: String, atas: Int, bawah: Int, tinggiBaris: Int = 0) =
        Potong(BlokTeks(Kotak(20, atas, 60, bawah), teks, tinggiBaris = tinggiBaris), "ja")

    private val manga = halaman(1)
    private val lama = listOf(potong("atas", 50, 80), potong("tengah", 200, 240), potong("terpotong", 385, 399))
    private fun jejak() = Jejak().apply { simpan(sidik(layar(manga, 300)), Tujuan.INDONESIA, lama) }

    @Test fun `halaman yang sama persis tidak perlu dibaca lagi`() {
        val k = jejak().cari(sidik(layar(manga, 300)), Tujuan.INDONESIA)!!
        assertTrue(k.utuh)
        assertEquals(lama, k.potong)
    }

    @Test fun `halaman yang tergeser memakai bacaan lama di tempat barunya`() {
        val k = jejak().cari(sidik(layar(manga, 420)), Tujuan.INDONESIA)!!
        assertFalse(k.utuh)
        // "atas" sudah keluar layar, dan "terpotong" dulu menempel di tepi bawah sehingga harus dibaca utuh.
        assertEquals(listOf(potong("tengah", 80, 120)), k.potong)
        assertTrue("dulu dibaca dan tidak ada teksnya", k.tahu(Kotak(20, 180, 60, 210)))
        assertTrue("sudah diwakili bacaan lama", k.tahu(Kotak(22, 78, 58, 118)))
        assertFalse("dulu terpotong", k.tahu(Kotak(20, 265, 60, 300)))
        assertFalse("belum pernah terlihat", k.tahu(Kotak(20, 330, 60, 360)))
    }

    @Test fun `gambar yang berubah dibaca ulang`() {
        val px = layar(manga, 300)
        px[220 * lebar + 40]++
        val k = jejak().cari(sidik(px), Tujuan.INDONESIA)!!
        assertFalse(k.utuh)
        assertEquals(listOf(lama[0], lama[2]), k.potong)
        assertFalse(k.tahu(Kotak(20, 200, 60, 240)))
        px[y(5)]++
        assertEquals("jam di bilah status tidak berpengaruh", 2, jejak().cari(sidik(px), Tujuan.INDONESIA)!!.potong.size)
    }

    private fun y(baris: Int) = baris * lebar

    @Test fun `paragraf yang lanjutannya baru terlihat dibaca ulang`() {
        val j = Jejak().apply { simpan(sidik(layar(manga, 300)), Tujuan.INDONESIA, listOf(potong("tiga baris", 300, 345, tinggiBaris = 30))) }
        assertEquals(emptyList<Potong>(), j.cari(sidik(layar(manga, 420)), Tujuan.INDONESIA)!!.potong)
    }

    @Test fun `bacaan dari beberapa layar lama digabung tanpa kembar`() {
        val j = jejak()
        val bawah = listOf(potong("tengah versi lain", 50, 90), potong("utuh", 235, 262))
        j.simpan(sidik(layar(manga, 450)), Tujuan.INDONESIA, bawah)
        // Layar di antara keduanya: lebih banyak beririsan dengan yang pertama (300) daripada yang kedua (450).
        val k = j.cari(sidik(layar(manga, 360)), Tujuan.INDONESIA)!!
        assertEquals(listOf(potong("tengah", 140, 180), potong("utuh", 325, 352)), k.potong)
        assertTrue(k.tahu(Kotak(20, 330, 60, 350)))
        assertFalse(k.utuh)
    }

    /** Layar peramban: bilah alat di atas (baris 10-49) dan bawah (360-399) tidak ikut bergulir. */
    private val bilah = halaman(9)
    private fun peramban(gulir: Int) = layar(manga, gulir).also { px ->
        for (y in (0 until 50) + (360 until 400)) bilah.copyInto(px, y * lebar, y * lebar, (y + 1) * lebar)
    }

    @Test fun `balon yang kini terpotong bilah memakai bacaan utuhnya`() {
        val j = Jejak().apply { simpan(sidik(peramban(300)), Tujuan.INDONESIA, listOf(potong("alamat", 12, 24), potong("utuh", 100, 160))) }
        val k = j.cari(sidik(peramban(360)), Tujuan.INDONESIA)!!
        // Balonnya kini di 40-100, sepuluh baris teratasnya tertutup bilah. Teks di bilahnya sendiri tidak ikut bergeser.
        assertEquals(setOf(potong("utuh", 50, 100), potong("alamat", 12, 24)), k.potong.toSet())
        assertEquals("lebih dari sepertiganya tertutup", listOf("alamat"), j.cari(sidik(peramban(375)), Tujuan.INDONESIA)!!.potong.map { it.blok.teks })
    }

    @Test fun `balon yang dulu terpotong bilah dibaca lagi hanya bila kini lebih terlihat`() {
        val j = Jejak().apply { simpan(sidik(peramban(300)), Tujuan.INDONESIA, listOf(potong("terpotong", 320, 360))) }
        assertEquals(emptyList<Potong>(), j.cari(sidik(peramban(320)), Tujuan.INDONESIA)!!.potong)
        assertEquals(listOf(potong("terpotong", 325, 360)), j.cari(sidik(peramban(295)), Tujuan.INDONESIA)!!.potong)
    }

    @Test fun `bacaan yang lebih utuh menang atas layar yang lebih mirip`() {
        val j = Jejak().apply {
            simpan(sidik(peramban(340)), Tujuan.INDONESIA, listOf(potong("utuh", 300, 350)))
            simpan(sidik(peramban(320)), Tujuan.INDONESIA, listOf(potong("sebagian", 320, 360)))
        }
        assertEquals(listOf(potong("utuh", 322, 360)), j.cari(sidik(peramban(318)), Tujuan.INDONESIA)!!.potong)
    }

    @Test fun `layar yang sama hanya diingat sekali`() {
        val j = Jejak(maks = 2)
        for (b in listOf(1, 2, 2, 2)) j.simpan(sidik(layar(halaman(b), 0)), Tujuan.INDONESIA, lama)
        assertTrue(j.cari(sidik(layar(halaman(1), 0)), Tujuan.INDONESIA)!!.utuh)
    }

    @Test fun `halaman lain dan bahasa tujuan lain tidak dikenal`() {
        assertNull(jejak().cari(sidik(layar(halaman(2), 300)), Tujuan.INDONESIA))
        assertNull(jejak().cari(sidik(layar(manga, 300)), Tujuan.INGGRIS))
    }

    @Test fun `yang paling lama dilupakan, dan bisa dikosongkan`() {
        val j = Jejak(maks = 2)
        for (b in 1..3) j.simpan(sidik(layar(halaman(b), 0)), Tujuan.INDONESIA, lama)
        assertNull(j.cari(sidik(layar(halaman(1), 0)), Tujuan.INDONESIA))
        assertTrue(j.cari(sidik(layar(halaman(3), 0)), Tujuan.INDONESIA)!!.utuh)
        j.kosongkan()
        assertNull(j.cari(sidik(layar(halaman(3), 0)), Tujuan.INDONESIA))
    }
}
