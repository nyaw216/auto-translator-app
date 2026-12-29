package io.github.nyaw216.autotranslate

import org.junit.Assert.assertEquals
import org.junit.Test

class IngatanTest {
    private val halaman = listOf("お前は誰だ！", "俺はこの学校の生徒だ", "くすぐったいからやめて", "10時に集合ね")
    private val arti = listOf("Siapa kamu?!", "Aku murid sekolah ini.", "Geli, hentikan!", "Kumpul jam 10, ya.")
    private fun terisi() = Ingatan().apply { mulai(); halaman.zip(arti).forEach { (a, b) -> simpan(a, b) } }

    @Test fun `halaman yang sama artinya persis sama`() = assertEquals(arti, terisi().cari(halaman))

    @Test fun `arti yang ditarik tidak muncul lagi`() =
        assertEquals(listOf(arti[0], null), terisi().apply { lupakan(halaman[1]) }.cari(halaman.take(2)))

    @Test fun `spasi, tanda baca, dan lebar huruf tidak membuatnya lupa`() =
        assertEquals(arti.take(2), terisi().cari(listOf("お前は誰だ!", "俺はこの 学校の生徒だ。")))

    @Test fun `digulir sedikit, balon lama tetap dan balon baru dikerjakan`() =
        assertEquals(listOf(arti[2], arti[3], null), terisi().cari(listOf(halaman[2], halaman[3], "また明日な")))

    @Test fun `satu huruf salah baca tetap dikenali di halaman yang sama`() =
        assertEquals(arti, terisi().cari(listOf(halaman[0], "俺はこの学校の生従だ", halaman[2], halaman[3])))

    @Test fun `kalimat mirip dari halaman lain tidak dianggap sama`() {
        val ingatan = Ingatan().apply { mulai(); simpan("I can do that myself", "Aku bisa sendiri."); simpan("See you later", "Sampai nanti.") }
        assertEquals(listOf(null, null), ingatan.cari(listOf("I can't do that myself", "Who are you?")))
    }

    @Test fun `ingkaran di obrolan yang sama bukan salah baca`() {
        val ingatan = Ingatan().apply { mulai(); simpan("Group chat", "Obrolan grup"); simpan("Type a message", "Tulis pesan"); simpan("I can come", "Aku bisa datang") }
        assertEquals(listOf("Obrolan grup", "Tulis pesan", null), ingatan.cari(listOf("Group chat", "Type a message", "I can't come")))
    }

    @Test fun `angka yang berbeda bukan salah baca`() =
        assertEquals(listOf(arti[0], arti[1], null), terisi().cari(listOf(halaman[0], halaman[1], "11時に集合ね")))

    @Test fun `dua balon yang mirip di halaman yang sama tidak tertukar`() {
        val ingatan = Ingatan().apply { mulai(); simpan("絶対に行くからな", "Aku pasti datang."); simpan("お前は誰だ", "Siapa kamu?") }
        assertEquals(listOf("Aku pasti datang.", null, "Siapa kamu?"), ingatan.cari(listOf("絶対に行くからな", "絶対に行くかよな", "お前は誰だ")))
    }

    @Test fun `tanda tanya membedakan pertanyaan dari pernyataan`() =
        assertEquals(listOf(null), Ingatan().apply { mulai(); simpan("行くの？", "Kamu pergi?") }.cari(listOf("行くの。")))

    @Test fun `yang paling lama tidak dipakai dilupakan lebih dulu`() {
        val ingatan = Ingatan(maks = 2).apply { mulai(); simpan("satu", "1"); simpan("dua", "2"); cari(listOf("satu")); simpan("tiga", "3") }
        assertEquals(listOf("1", null, "3"), ingatan.cari(listOf("satu", "dua", "tiga")))
    }

    @Test fun `teks tanpa huruf tidak saling tertukar`() =
        assertEquals(listOf(null), Ingatan().apply { mulai(); simpan("……", "...") }.cari(listOf("！！")))
}
