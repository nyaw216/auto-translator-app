package io.github.nyaw216.autotranslate.baca

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

class BacaMangaTest {
    private val hitam = 0xFF000000.toInt()
    private val putih = 0xFFFFFFFF.toInt()

    @Test fun praprosesPotonganJadiCHW() {
        // 2x1: merah lalu biru, diambil yang biru saja
        val px = intArrayOf(0xFFFF0000.toInt(), 0xFF0000FF.toInt())
        val x = praproses(px, 2, Kotak(1, 0, 2, 1), 2, abu = false)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f), x, 1e-3f)
    }

    @Test fun praprosesAbuDanMengecilTanpaAlias() {
        // garis selang-seling yang diperkecil harus jadi abu, bukan hitam atau putih
        val px = IntArray(64) { if (it % 2 == 0) hitam else putih }
        val x = praproses(px, 8, Kotak(0, 0, 8, 8), 2, abu = true)
        assertTrue(x.all { it in 0.3f..0.7f })
        val merah = praproses(intArrayOf(0xFFFF0000.toInt()), 1, Kotak(0, 0, 1, 1), 1, abu = true)
        assertArrayEquals(FloatArray(3) { 76 / 255f }, merah, 1e-2f)
    }

    @Test fun nmsMembuangDuplikatDanPotonganDiDalamnya() {
        val a = Deteksi(1, 0.9f, Kotak(0, 0, 100, 100))
        val dobel = Deteksi(2, 0.8f, Kotak(5, 5, 105, 105))
        val sebagian = Deteksi(1, 0.7f, Kotak(10, 10, 40, 40))
        val balon = Deteksi(0, 0.6f, Kotak(0, 0, 100, 100))
        val jauh = Deteksi(1, 0.5f, Kotak(300, 0, 400, 100))
        assertEquals(listOf(a, balon, jauh), saring(listOf(sebagian, jauh, dobel, balon, a)))
    }

    @Test fun teksSatuBalonDigabung() {
        val balon = Kotak(0, 0, 200, 200)
        val hasil = gabungBalon(listOf(Kotak(20, 20, 180, 80), Kotak(50, 100, 150, 140), Kotak(300, 0, 350, 50)), listOf(balon))
        assertEquals(listOf(Temuan(Kotak(20, 20, 180, 140), balon), Temuan(Kotak(300, 0, 350, 50), null)), hasil)
    }

    private fun urut(vararg k: Kotak) = urutkan(k.toList()) { it }

    @Test fun urutanKananKeKiriAtasKeBawah() {
        val kanan = Kotak(600, 100, 800, 300)
        val kiri = Kotak(100, 60, 300, 260)
        val bawah = Kotak(100, 500, 300, 700)
        assertEquals(listOf(kanan, kiri, bawah), urut(bawah, kiri, kanan))
    }

    @Test fun kolomKananBertumpukDibacaSebelumBalonKiriYangTinggi() {
        val atas = Kotak(600, 0, 800, 200)
        val bawah = Kotak(600, 300, 800, 500)
        val tinggi = Kotak(100, 50, 300, 450)
        assertEquals(listOf(atas, bawah, tinggi), urut(tinggi, bawah, atas))
    }

    @Test fun `dua halaman yang tampil sekaligus, halaman atas dibaca habis dulu`() {
        val kananBawah = Kotak(700, 900, 900, 1190); val kiriBawah = Kotak(150, 880, 350, 1190)
        val kananAtas2 = Kotak(700, 1210, 900, 1500); val kiriAtas2 = Kotak(150, 1210, 350, 1520)
        assertEquals(listOf(kananBawah, kiriBawah, kananAtas2, kiriAtas2), urut(kiriAtas2, kananAtas2, kiriBawah, kananBawah))
    }

    @Test fun rapikanSepertiMangaOcr() {
        assertEquals("えっ！？", rapikan("え っ !?"))
        assertEquals("．．．そう．．．", rapikan("…そう・・・"))
        assertEquals("ＡＢ１２", rapikan("AB12"))
        assertEquals("カバン", rapikan("ｶﾊﾞﾝ"))
    }

    @Test fun tandaBacaSajaTidakBermakna() {
        listOf("", "！！！", "．．．", "ー", "〜？").forEach { assertFalse(it, bermakna(it)) }
        listOf("あ", "え？", "漢", "１").forEach { assertTrue(it, bermakna(it)) }
    }

    @Test fun putaranBerulangDipotong() {
        assertEquals(0, ulangan(listOf(7, 8, 9)))
        assertEquals(0, ulangan(List(8) { 7 })) // ドドドド yang wajar dibiarkan
        assertEquals(13, ulangan(List(16) { 7 }))
        val putar = listOf(1, 2) + List(6) { listOf(5, 6, 7) }.flatten()
        assertEquals(9, ulangan(putar)) // sisakan tiga kali "5 6 7"
    }

    @Test fun `memutar 90 derajat berlawanan jarum jam`() {
        val (px, lebar, tinggi) = putar(intArrayOf(hitam, putih), 2, Kotak(0, 0, 2, 1), 90)
        assertEquals(1, lebar)
        assertEquals(2, tinggi)
        assertArrayEquals(intArrayOf(putih, hitam), px)
    }

    @Test fun `ubin menutup seluruh layar dan saling tumpang`() {
        val u = ubin(1080, 2424)
        assertEquals(8, u.size)
        assertEquals(1080 to 2424, u.maxOf { it.kanan } to u.maxOf { it.bawah })
        assertTrue(u.all { it.lebar == 720 && it.tinggi == 720 })
        assertEquals(listOf(0, 568, 1136, 1704), u.map { it.atas }.distinct())
    }

    @Test fun `bacaan tegak yang yakin tidak diputar`() {
        var putaran = 0
        assertEquals("くるくる", bacaUlang({ if (it != 0) putaran++; "くるくる" to 0.95f }, { emptyList() })?.first)
        assertEquals(0, putaran)
    }

    @Test fun `teks miring diambil dari putaran yang paling yakin, putaran jauh harus lebih yakin`() {
        val dekat = mapOf(0 to ("ははは" to 0.7f), 20 to ("くるくる" to 0.97f))
        assertEquals("くるくる", bacaUlang({ dekat[it] ?: ("あ" to 0.5f) }, { emptyList() })?.first)
        assertEquals(null, bacaUlang({ if (it == -65) "母乳" to 0.97f else "あ" to 0.5f }, { emptyList() }))
        assertEquals("１００円", bacaUlang({ if (it == 65) "１００円" to 0.99f else "あ" to 0.5f }, { emptyList() })?.first)
    }

    @Test fun `gugusan bunyi yang tak terbaca hanya diterima bila potongannya ada di kamus`() {
        val ragu = { _: Int -> "まてきた子" to 0.6f }
        assertEquals("パチパチ", bacaUlang(ragu) { listOf("手術主催" to 0.9f, "パチパチ" to 0.9f) }?.first)
        assertEquals(null, bacaUlang(ragu) { listOf("ドキドキ" to 0.86f) })
        assertEquals(null, bacaUlang(ragu) { listOf("手術主催" to 0.99f) })
    }

    @Test fun `yang tegaknya sangat ragu tidak diputar`() {
        var putaran = 0
        assertEquals(null, bacaUlang({ if (it != 0) putaran++; "くるくる" to 0.4f }, { emptyList() }))
        assertEquals(0, putaran)
    }

    @Test fun `tanpa aksara Jepang dianggap karangan`() {
        assertEquals(null, bacaUlang({ "ＫＯＤ" to 0.99f }, { emptyList() }))
        assertEquals(null, bacaUlang({ "！！！" to 1f }, { emptyList() }))
        assertEquals("satu kana biasanya hiasan gambar", null, bacaUlang({ "ニ" to 0.97f }, { emptyList() }))
        assertEquals("凶", bacaUlang({ "凶" to 0.97f }, { emptyList() })?.first)
    }

    // ---- model dan gambar sungguhan ----

    private fun norm(s: String) =
        java.text.Normalizer.normalize(s.replace("…", "..."), java.text.Normalizer.Form.NFKC).filterNot { it.isWhitespace() }

    private fun jarak(a: String, b: String): Int {
        var p = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val c = IntArray(b.length + 1)
            c[0] = i + 1
            for (j in b.indices) c[j + 1] = minOf(p[j + 1] + 1, c[j] + 1, p[j] + if (a[i] == b[j]) 0 else 1)
            p = c
        }
        return p[b.length]
    }

    private class Skor(var balon: Int = 0, var kena: Int = 0, var persis: Int = 0, var salah: Int = 0, var huruf: Int = 0) {
        var wadah = 0
        var lebih = 0
        var terbalik = 0
        val cer get() = salah * 100.0 / huruf
    }

    @Test fun bacaGambarNyata() {
        val folder = File(
            System.getProperty("manga.folder") ?: System.getenv("MANGA_FOLDER")
                ?: "${System.getenv("LOCALAPPDATA")}/auto-translate/models/manga",
        )
        val gambar = File(folder, "data/layar").listFiles { f -> f.extension == "png" }.orEmpty().sorted()
        assumeTrue(File(folder, "vocab.txt").exists() && gambar.isNotEmpty())

        val skor = sortedMapOf<String, Skor>()
        val catatan = StringBuilder()
        var blok = 0
        var waktu = 0L
        BacaManga(folder).use { pembaca ->
            gambar.forEachIndexed { n, f ->
                val g = ImageIO.read(f)
                val px = g.getRGB(0, 0, g.width, g.height, null, 0, g.width)
                if (n == 0) pembaca.baca(px, g.width, g.height) // pemanasan
                val mulai = System.nanoTime()
                val hasil = pembaca.baca(px, g.width, g.height)
                waktu += System.nanoTime() - mulai
                blok += hasil.size
                val buatan = f.name.startsWith("buat")
                val s = skor.getOrPut(if (buatan) "a" else "b") { Skor() }
                val terpakai = mutableSetOf<Int>()
                var sebelum = -1
                for (baris in File(f.path.removeSuffix("png") + "tsv").readLines()) {
                    val (x, y, teks) = baris.split('\t')
                    val i = hasil.indexOfFirst { with(it.kotak) { x.toInt() in kiri until kanan && y.toInt() in atas until bawah } }
                    val benar = norm(teks)
                    val baca = if (i < 0) "" else norm(hasil[i].teks)
                    s.balon++
                    s.huruf += benar.length
                    s.salah += jarak(baca, benar)
                    if (baca == benar) s.persis++ else catatan.appendLine("${f.name} | $teks | ${if (i < 0) "(tidak ada)" else hasil[i].teks}")
                    if (i < 0) continue
                    s.kena++
                    if (hasil[i].wadah != null) s.wadah++
                    terpakai += i
                    if (i < sebelum) s.terbalik++
                    sebelum = i
                }
                hasil.filterIndexed { i, _ -> i !in terpakai }.forEach { s.lebih++; catatan.appendLine("${f.name} | (lebih) | ${it.kotak} | ${it.teks}") }
            }
        }
        val laporan = skor.entries.joinToString("\n") { (k, s) ->
            "($k) kena ${s.kena}/${s.balon}, persis ${s.persis}/${s.balon}, CER ${"%.2f".format(s.cer)}%, berwadah ${s.wadah}, blok lebih ${s.lebih}, urutan terbalik ${s.terbalik}"
        } + "\n${waktu / 1_000_000 / gambar.size} ms/gambar, $blok blok, ${waktu / 1_000_000 / blok} ms/blok\n\n$catatan"
        File(folder, "laporan.txt").writeText(laporan)

        // Hanya (a) yang tata letaknya kanan ke kiri; komik (b) kiri ke kanan.
        skor["a"]?.let { assertEquals(laporan, 0, it.terbalik) }
        skor.values.forEach {
            assertTrue(laporan, it.kena >= it.balon * 0.95)
            assertTrue(laporan, it.cer <= 5.0)
        }
    }
}
