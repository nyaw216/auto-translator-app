package io.github.nyaw216.autotranslate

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
}
