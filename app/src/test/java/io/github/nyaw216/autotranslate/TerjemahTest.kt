package io.github.nyaw216.autotranslate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerjemahTest {
    @Test fun `menangkap aksara asal yang tertinggal`() {
        assertTrue(adaSisaAksara("cara membuat親子丼 yang mudah"))
        assertTrue(adaSisaAksara("Kamu serius ですか?"))
        assertTrue(adaSisaAksara("Ini 대박 banget"))
    }

    @Test fun `tidak salah menuduh teks Indonesia`() {
        assertFalse(adaSisaAksara("Takoyaki paling enak, café jam 02.00… “serius?” 😄"))
        assertFalse(adaSisaAksara(""))
    }

    @Test fun `istilah asli yang disalin di samping artinya dibuang`() {
        assertEquals("Puding buatan tangan", rapikanJawaban("手作りプリン (puding buatan tangan)"))
        assertEquals("Roti tebal", rapikanJawaban("・厚切りトースト（roti tebal）"))
        assertEquals("Pesan kopi seduh dingin di sini", rapikanJawaban("Pesan kopi seduh dingin (水出しコーヒー) di sini"))
        assertEquals("Harga (sudah termasuk pajak)", rapikanJawaban("Harga (sudah termasuk pajak)"))
    }

    @Test fun `keterangan tambahan dari model dibuang bila aslinya tidak berkurung`() {
        assertEquals("Lepas", rapikanJawaban("Lepas (sambil menarik)", "はなして"))
        assertEquals("Harga (sudah termasuk pajak)", rapikanJawaban("Harga (sudah termasuk pajak)", "価格（税込）"))
        assertEquals("(Hehe)", rapikanJawaban("(Hehe)", "ふふ"))
    }

    @Test fun `jawaban yang masih beraksara asing ditolak`() = assertEquals(null, rapikanJawaban("Kamu serius ですか?"))
}
