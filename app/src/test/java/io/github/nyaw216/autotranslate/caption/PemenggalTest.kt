package io.github.nyaw216.autotranslate.caption

import io.github.nyaw216.autotranslate.HZ
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sin

/** Waktu di sini dalam detik. Suaranya berisi nomor bingkai, supaya terlihat bagian mana yang masih disimpan. */
class PemenggalTest {
    private val p = Pemenggal()
    private var bingkai = 0

    private fun putar(detik: Double, bicara: Boolean, isi: (Int) -> Float = { 1f + it }): Boolean {
        var perlu = false
        repeat((detik * HZ / JENDELA).toInt()) { perlu = p.tambah(FloatArray(JENDELA) { _ -> isi(bingkai) }, if (bicara) 0.9f else 0.05f); bingkai++ }
        return perlu
    }

    /** "teks@detik teks@detik", tanda _ menjadi spasi. */
    private fun dengar(s: String): Dengaran {
        val t = s.split(' ').map { it.split('@') }
        return Dengaran(t.indices.map { i -> t.take(i + 1).joinToString("") { it[0].replace('_', ' ') }.trim() }, FloatArray(t.size) { t[it][1].toFloat() })
    }

    private fun lepas(s: String) = p.potret()!!.let { p.putuskan(it, dengar(s)) }
    private fun awalSisa() = (p.potret()!!.suara.first() - 1) * JENDELA / HZ

    @Test fun `hening tidak pernah minta dibaca`() {
        assertTrue(!putar(60.0, false)); assertNull(p.potret())
    }

    @Test fun `bicara yang baru mulai belum dibaca, kecuali orangnya berhenti`() {
        p.jarak = 1.2f
        assertTrue(!putar(1.8, true)); assertTrue(putar(0.4, true))
        val lain = PemenggalTest(); lain.p.jarak = 1.2f
        lain.putar(1.0, true); assertTrue(lain.putar(0.4, false))
    }

    @Test fun `jeda sesaat di tengah bicara dibaca sekali, begitu sambungannya terdengar`() {
        p.jarak = 4f
        putar(2.5, true); p.potret()
        assertTrue("jedanya terlalu pendek untuk dianggap berhenti", !putar(0.2, false))
        assertTrue("sambungannya baru sebentar", !putar(0.5, true))
        assertTrue(putar(0.2, true))
        p.potret()
        assertTrue("sudah dibaca", !putar(1.0, true))
    }

    @Test fun `kalimat yang tuntas dilepas walaupun orangnya terus bicara, sisanya disimpan`() {
        assertTrue(putar(5.0, true))
        assertEquals("昨日の夜に家に行ったのよ。", lepas("昨日の夜に家に@1.0 行ったのよ@1.8 。@2.0 あいつ@3.0 ね@4.8")?.teks)
        assertTrue("${awalSisa()}", awalSisa() in 2.0..3.0)
    }

    @Test fun `kalimat yang belum tuntas ditahan`() {
        putar(4.0, true)
        assertNull(lepas("たまに寝てる間に話の文字起こしを@2.0 読んで@3.8"))
        assertTrue(awalSisa() < 0.1)
    }

    @Test fun `jeda panjang melepas yang belum tuntas, tanpa dibaca ulang`() {
        putar(3.0, true); assertTrue("jeda pendek dibaca", putar(0.32, false))
        assertNull(lepas("話の文字起こしを読んで@1.0 カットするとか@2.9"))
        assertTrue("jeda panjang diperiksa lagi", putar(0.4, false))
        val foto = p.potret()!!
        assertNotNull("suaranya sama, jadi bacaannya dipakai lagi", foto.sudah)
        assertEquals("話の文字起こしを読んでカットするとか", p.putuskan(foto, foto.sudah!!)?.teks)
    }

    @Test fun `sepatah kata menunggu sambungannya sebentar`() {
        putar(0.8, true); putar(0.75, false)
        assertNull(lepas("And@0.4"))
        putar(0.8, false)
        assertEquals("And", lepas("And@0.4")?.teks)
    }

    @Test fun `model yang berhenti di kalimat pertama tidak membuang kalimat kedua`() {
        putar(6.0, true); putar(0.4, false)
        assertEquals("プーチン大統領が発表しました。", lepas("プーチン大統領が@1.0 発表しました@2.0 。@2.2")?.teks)
        assertTrue("${awalSisa()}", awalSisa() in 2.2..2.8)
    }

    @Test fun `bicara panjang tanpa titik dipotong di ujung anak kalimat`() {
        putar(8.0, true)
        assertEquals("その収録の中で彼女が言ってることが分かったんだけど", lepas("その収録の中で@1.0 彼女が言ってることが@3.0 分かったんだけど@4.6 収録が終わって帰って@6.2 から考え始めた@7.6")?.teks)
    }

    @Test fun `kata Latin tidak terbelah`() {
        putar(8.0, true)
        val k = lepas("_I@0.2 _know@2.0 _that@2.6 _un@4.0 be@4.5 liev@5.0 ably@5.6 _long@7.6")!!.teks
        assertTrue(k, k in listOf("I know that", "I know that unbelievably"))
    }

    @Test fun `titik potong jatuh di saat paling sepi`() {
        putar(5.0, true) { if (it * JENDELA / HZ.toFloat() in 2.5f..2.6f) 0f else 1f }
        lepas("昨日の夜に家に@1.0 行ったのよ@1.8 。@2.0 あいつ@3.0 ね@4.8")
        assertEquals(0f, p.potret()!!.suara.first())
    }

    @Test fun `pembaca yang tertinggal tidak membuat simpanannya meluap`() {
        putar(100.0, true)
        val s = p.potret()!!.suara
        assertTrue(s.size <= 30 * HZ && s.last() == bingkai.toFloat())
    }

    @Test fun `ekor kata yang terdengar lagi di sambungannya dibuang`() {
        assertEquals("なんかじわじわ聞いてきて", tanpaUlangan("収録が終わって帰ってから", "から、なんかじわじわ聞いてきて"))
        assertEquals("なんとかになれないぞ。", tanpaUlangan("見たらそのなんかそれは素敵", "それは素敵なんとかになれないぞ。"))
        assertEquals("go home", tanpaUlangan("because I want to", "to go home"))
        // Yang bukan ulangan tetap utuh.
        assertEquals("them all", tanpaUlangan("we saw the", "them all"))
        assertEquals("そうですね", tanpaUlangan("それはそう。", "そうですね"))
        assertEquals("から", tanpaUlangan("帰ってから", "から"))
    }

    @Test fun `gumaman tidak menjadi caption`() {
        for (t in listOf("うん。", "うん、はい。", "。", "Yeah.", "そうですね。", "Mm-hmm.", "")) assertTrue(t, !layakTampil(t))
        for (t in listOf("ひどいね。", "He loses, yes.", "네, 맞아요.")) assertTrue(t, layakTampil(t))
    }

    /** Angka acuannya dari kaldi-native-fbank, pustaka yang dipakai contoh resmi modelnya. */
    @Test fun `ciri suara sama dengan contoh resmi`() {
        val c = logMel(FloatArray(8_000) { (0.3 * sin(it.toDouble().pow(1.35) * 0.004)).toFloat() })
        assertEquals(50, c.size)
        val acuan = mapOf(0 to listOf(-4.535f, -12.235f, -15.245f, -16.564f), 10 to listOf(-12.13f, -16.557f, -16.635f, -16.636f), 49 to listOf(-10.816f, -10.607f, -16.153f, -16.628f))
        for ((i, a) in acuan) listOf(0, 20, 64, 127).zip(a) { j, x -> assertEquals("$i,$j", x, c[i][j], 0.01f) }
    }
}
