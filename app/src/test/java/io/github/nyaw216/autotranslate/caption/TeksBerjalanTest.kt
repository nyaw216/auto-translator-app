package io.github.nyaw216.autotranslate.caption

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeksBerjalanTest {
    @Test fun `ucapan yang menumpuk dibatasi, yang terbaru selalu ikut`() {
        assertEquals(listOf("b", "c"), terbaru(listOf("a", "b", "c")) { if (it == "a") 200 else 120 })
        assertEquals(listOf("panjang"), terbaru(listOf("a", "panjang")) { if (it == "a") 5 else 900 })
    }

    /** Mengeluarkan semua kata yang sudah ada. */
    private fun TeksBerjalan.habiskan(): String { while (maju(99) > 0) Unit; return teks }

    @Test fun `teks yang sudah tampil tidak pernah berubah`() {
        val t = TeksBerjalan(); val tampil = mutableListOf<String>()
        for (s in listOf("Soal", "Soal film", "Soal film itu")) { t.tulis(s); tampil += t.habiskan() }
        t.selesai("Soal film itu,"); tampil += t.habiskan()
        t.tulis("aku suka"); tampil += t.habiskan()
        t.selesai("aku suka banget."); tampil += t.habiskan()
        assertEquals("Soal film itu, aku suka banget.", t.teks)
        tampil.zipWithNext { a, b -> assertTrue("$a -> $b", b.startsWith(a)) }
    }

    @Test fun `kata keluar satu per satu sesuai jatah`() {
        val t = TeksBerjalan(); t.selesai("Satu dua tiga")
        assertEquals(0, t.maju(3))
        assertEquals(4, t.maju(4)); assertEquals("Satu", t.teks)
        assertEquals(4, t.maju(9)); assertEquals("Satu dua", t.teks)
        assertEquals("Satu dua tiga", t.habiskan())
        assertEquals(0, t.tertinggal)
    }

    @Test fun `baris yang bergulir hilang dan tidak kembali saat kalimatnya bertambah`() {
        val t = TeksBerjalan()
        t.selesai("Baris satu"); t.tulis("baris dua masih ditu"); t.habiskan()
        t.gulir("Baris satu baris ".length)
        assertEquals("dua masih", t.teks)
        t.tulis("baris dua masih ditulis teru")
        assertEquals("dua masih ditulis", t.habiskan())
        t.selesai("baris dua masih ditulis terus.")
        assertEquals("dua masih ditulis terus.", t.habiskan())
        t.selesai("Lalu ini."); assertEquals("dua masih ditulis terus.\nLalu ini.", t.habiskan())
    }

    @Test fun `kalimat baru mulai di baris baru, kalimat yang belum selesai tetap disambung`() {
        val t = TeksBerjalan()
        t.selesai("Kamu datang?"); t.selesai("Kalau sempat,"); t.selesai("aku datang.")
        assertEquals("Kamu datang?\nKalau sempat, aku datang.", t.habiskan())
        t.selesai("Tapi soal itu,"); t.habiskan(); t.tulis("Dalam rekaman itu")
        assertEquals("Kamu datang?\nKalau sempat, aku datang.\nTapi soal itu,\nDalam rekaman", t.habiskan())
    }
}
