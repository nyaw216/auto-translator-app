package io.github.nyaw216.autotranslate

import org.junit.Assert.assertEquals
import org.junit.Test

class GelembungTest {
    @Test fun `caption naik bila bertumpuk dengan gelembung, selain itu tetap di tempatnya`() {
        fun letak(y: Int, atasGelembung: Int) = hindariGelembung(y, layar = 2400, atasGelembung, sisi = 160)
        assertEquals("letak bawaan keduanya berjauhan", 288, letak(288, 1584))
        assertEquals("gelembung di pojok bawah", 240, letak(100, 2160))
        assertEquals("gelembung tepat di atas caption", 560, letak(288, 1840))
        assertEquals("gelembung di tepi atas, tidak ada tempat lagi di atasnya", 2400 - 100 - 160 - 266, letak(1920, 100))
        assertEquals("caption sudah di atas gelembung", 288, letak(288, 2160))
    }
}
