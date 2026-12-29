package io.github.nyaw216.autotranslate.baca

import io.github.nyaw216.autotranslate.Tujuan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnomatopeTest {
    @Test fun `hiragana, katakana, panjang bunyi, dan ulangan dianggap sama`() {
        for (t in listOf("くるくる", "クルクル", "くるくるくる", "くるーくるー", "くるくるっ！")) assertEquals(t, "putar-putar", onomatope(t)?.menurut(Tujuan.INDONESIA))
        for (t in listOf("ドドドド", "ドドドドッ", "どど…")) assertEquals(t, "DRAP DRAP", onomatope(t)?.menurut(Tujuan.INDONESIA))
        assertEquals("prok prok", onomatope("パチパチ")?.menurut(Tujuan.INDONESIA))
        assertEquals("BRAK!", onomatope("バァン！")?.menurut(Tujuan.INDONESIA))
        assertEquals("hening…", onomatope("しーん…")?.menurut(Tujuan.INDONESIA))
        assertEquals("senyum", onomatope("にこつ")?.menurut(Tujuan.INDONESIA)) // っ yang terbaca つ
    }

    @Test fun `desah dan tawa tidak tertukar`() {
        assertEquals("haah…", onomatope("はぁ…")?.menurut(Tujuan.INDONESIA))
        assertEquals("haha", onomatope("ははは")?.menurut(Tujuan.INDONESIA))
    }

    @Test fun `kata biasa, kanji, dan satu huruf bukan tiruan bunyi`() {
        for (t in listOf("なに？", "ありがとう", "大吉", "ど", "ド！", "1000円", "いい", "コーヒー")) assertNull(t, onomatope(t))
    }

    private val k = Kotak(0, 0, 9, 9)

    @Test fun `tiruan bunyi di luar balon memakai kamus, di dalam balon tidak`() {
        assertEquals("prok prok", siap(BlokTeks(k, "パチパチ"), "ja")?.jadi)
        assertNull(siap(BlokTeks(k, "パチパチ", wadah = k), "ja")?.jadi)
        assertEquals("clap clap", siap(BlokTeks(k, "パチパチ"), "ja", Tujuan.INGGRIS)?.jadi)
        assertEquals("great luck", siap(BlokTeks(k, "大吉"), "ja", Tujuan.INGGRIS)?.jadi)
    }

    @Test fun `bunyi yang tak dikenal dibiarkan, kata pendek biasa diterjemahkan model`() {
        for (t in listOf("ペケペケ", "ズモッ", "ヌーッ")) assertNull(t, siap(BlokTeks(k, t), "ja"))
        val kata = siap(BlokTeks(k, "ボーナス"), "ja")!!
        assertNull(kata.jadi)
        assertEquals("ボーナス", kata.blok.teks)
        assertTrue(siap(BlokTeks(k, "次の日"), "ja") != null)
        assertFalse(siap(BlokTeks(k, "ズモッ", wadah = k), "ja") == null)
    }
}
