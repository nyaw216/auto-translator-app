package io.github.nyaw216.autotranslate.baca

import io.github.nyaw216.autotranslate.Tujuan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaringTest {
    private fun p(kiri: Int, atas: Int, kanan: Int, bawah: Int, teks: String, yakin: Float = 0.9f) =
        Paragraf(listOf(Baris(Kotak(kiri, atas, kanan, bawah), teks, yakin)))

    // Angka-angka di bawah berasal dari pembacaan nyata halaman uji di emulator.
    @Test fun `judul yang terbelah dua digabung lagi`() {
        val h = gabung(listOf(p(61, 354, 882, 421, "Week 3: Why the learning"), p(63, 451, 449, 496, "rate matters"), p(860, 162, 988, 202, "Sign in")))
        assertEquals(listOf("Sign in", "Week 3: Why the learning rate matters"), h.map { it.teks }.sorted())
        assertEquals(Kotak(61, 354, 882, 496), h.first { it.teks.startsWith("Week") }.kotak)
    }

    @Test fun `kalimat Korea yang terpotong digabung dengan spasi, Jepang tanpa spasi`() {
        val ko = gabung(listOf(p(48, 834, 707, 885, "영업시간은 오전 10시부터 오후"), p(62, 912, 733, 955, "8시까지입니다.")))
        assertEquals(listOf("영업시간은 오전 10시부터 오후 8시까지입니다."), ko.map { it.teks })
        val ja = gabung(listOf(p(60, 333, 1008, 400, "週末に行きたい小さな喫"), p(60, 425, 210, 487, "茶店")))
        assertEquals(listOf("週末に行きたい小さな喫茶店"), ja.map { it.teks })
    }

    @Test fun `baris akhir tanpa huruf tinggi tetap disambung ke paragrafnya`() {
        val ru = gabung(listOf(p(42, 560, 900, 606, "трёх местах, которые особенно любят местные"), p(42, 640, 196, 664, "жители.")))
        assertEquals(listOf("трёх местах, которые особенно любят местные жители."), ru.map { it.teks })
        val en = gabung(listOf(p(42, 560, 900, 606, "This is the place that everybody likes and"), p(42, 640, 196, 664, "we are sure someone new")))
        assertEquals(1, en.size)
    }

    @Test fun `paragraf, daftar menu, dan judul pendek di atas isi tidak ikut digabung`() {
        val paragraf = listOf(p(62, 912, 979, 960, "Late submissions lose 10% per day."), p(62, 1039, 814, 1087, "Need help? Post your question"))
        val menu = listOf(p(60, 100, 300, 140, "Settings"), p(60, 200, 320, 240, "Privacy"))
        val judul = listOf(p(60, 100, 200, 140, "Notes"), p(60, 160, 1000, 200, "A long line of body text under the title"))
        for (x in listOf(paragraf, menu, judul)) assertEquals(x.size, gabung(x).size)
    }

    @Test fun `aksara dipilih dari yang paling diyakini, bukan yang paling banyak`() {
        val ja = listOf(p(0, 0, 9, 9, "京都には昔ながらの喫茶店がたくさん", 0.81f))
        val koSalah = listOf(p(0, 0, 9, 9, "이에는자가의이에는자가의가나다라마바사", 0.26f))
        assertTrue(cocok("ja", ja)); assertFalse(cocok("ko", koSalah))
        val zh = listOf(p(0, 0, 9, 9, "上海有许多很有特色的小书店一", 0.6f))
        assertTrue(cocok("zh", zh))
        assertFalse("halaman Mandarin bukan Jepang", cocok("ja", listOf(p(0, 0, 9, 9, "上海有ロ多很有特色的小书店一这次我们介绍", 0.54f))))
        assertFalse("satu ikon yang salah baca belum cukup", cocok("zh", listOf(p(0, 0, 9, 9, "口", 0.9f))))
    }

    @Test fun `angka, alamat, dan nama akun tidak diterjemahkan`() {
        for (t in listOf("9:41", "12.5K", "https://pixiv.net/art", "pixiv.net", "@nyaw216", "a", "100%")) assertFalse(t, perluDiterjemahkan(t))
        for (t in listOf("OK", "次の日", "え…?", "Sign in", "야", "See example.com for details")) assertTrue(t, perluDiterjemahkan(t))
    }

    @Test fun `halaman Indonesia tidak diterjemahkan, sisipan asingnya iya`() {
        val teks = listOf("Beranda", "Harga kopi naik lagi minggu ini karena panen gagal", "Home", "The weather will be sunny tomorrow morning")
        assertEquals(listOf(null, null, null, "en"), bahasaTiapBlok(teks, listOf("und", "id", "en", "en")))
    }

    @Test fun `teks pendek yang tak dikenali mengikuti bahasa halamannya`() =
        assertEquals(listOf("en", "en"), bahasaTiapBlok(listOf("Menu", "In this lecture we will discuss gradient descent"), listOf("und", "en")))

    @Test fun `tujuan Inggris membiarkan teks Inggris dan menerjemahkan yang Indonesia`() =
        assertEquals(listOf(null, "id", "ja"), bahasaTiapBlok(listOf("In this lecture we will discuss gradient descent", "Hari ini kita akan membahas optimisasi", "待てよ!"), listOf("en", "id", "und"), Tujuan.INGGRIS))

    @Test fun `baris Kiril dikenali walau bercampur merek Latin`() =
        assertEquals(listOf(true, true, false, false), listOf("Мы работаем с 8 утра", "Скачать Telegram бесплатно", "Open the app", "2026").map(::kiril))

    @Test fun `aksara mengalahkan tebakan bahasa, dan kanji mengikuti ada tidaknya kana di halaman`() {
        assertEquals(listOf("ja", "ja"), bahasaTiapBlok(listOf("待てよ!", "次日"), listOf("und", "zh")))
        assertEquals(listOf("zh", "ko"), bahasaTiapBlok(listOf("登录", "안녕"), listOf("und", "en")))
    }

    @Test fun `baris-baris di satu balon menjadi satu ucapan, teks di luarnya tetap sendiri`() {
        val balon = Kotak(0, 0, 200, 200)
        val h = gabungKeBalon(listOf(p(20, 80, 180, 100, "DOING HERE?"), p(40, 20, 160, 40, "WHAT ARE YOU"), p(300, 20, 400, 40, "Later")), listOf(balon))
        assertEquals(setOf("WHAT ARE YOU DOING HERE?" to balon, "Later" to null), h.map { it.first.teks to it.second }.toSet())
    }

    @Test fun `kolom tegak dibaca dari kanan ke kiri, walau atasnya tidak persis sejajar`() {
        val balon = Kotak(0, 0, 200, 200)
        val kiri = p(40, 18, 60, 160, "不要忘记"); val tengah = p(80, 22, 100, 160, "明天早上"); val kanan = p(120, 20, 140, 160, "千万")
        assertEquals(listOf("千万明天早上不要忘记"), gabungKeBalon(listOf(kiri, tengah, kanan), listOf(balon)).map { it.first.teks })
        assertTrue(kanan.tegak)
        assertFalse(p(0, 0, 300, 40, "Teks biasa").tegak)
    }

    // Ukurannya diambil dari halaman web, layar utama aplikasi ini, dan halaman manga sungguhan.
    private fun b(kiri: Int, atas: Int, lebar: Int, tinggi: Int, yakin: Float, teks: String = "いろはに") = Baris(Kotak(kiri, atas, kiri + lebar, atas + tinggi), teks, yakin)

    @Test fun `teks web yang sudah terbaca jelas tidak dibaca ulang sebagai manga`() {
        val paragraf = Temuan(Kotak(24, 199, 1056, 1027), null)
        val tombol = Temuan(Kotak(400, 1082, 689, 1165), Kotak(380, 1070, 710, 1180))
        assertEquals(emptyList<Temuan>(), khasManga(listOf(paragraf, tombol), listOf(b(40, 210, 941, 60, 0.82f), b(40, 300, 913, 39, 0.88f), b(440, 1100, 204, 40, 0.74f))))
    }

    @Test fun `kolom tegak, tulisan meragukan, dan balon yang tak terbaca memakai pembaca manga`() {
        val tegak = Temuan(Kotak(800, 0, 950, 300), Kotak(780, 0, 970, 320))
        val ragu = Temuan(Kotak(400, 0, 600, 100), Kotak(390, 0, 610, 110))
        val kosong = Temuan(Kotak(0, 0, 100, 300), Kotak(0, 0, 110, 310))
        val pinggir = Temuan(Kotak(0, 600, 60, 900), null)
        val semua = listOf(tegak, ragu, kosong, pinggir)
        assertEquals(semua, khasManga(semua, listOf(b(810, 10, 38, 212, 0.68f), b(880, 10, 41, 209, 0.81f), b(410, 20, 160, 30, 0.55f))))
        assertEquals("tanpa kolom tegak ini bukan manga Jepang", listOf(kosong), khasManga(listOf(kosong, pinggir), emptyList()))
    }

    @Test fun `halaman novel tegak terlalu panjang untuk pembaca manga`() {
        val novel = Temuan(Kotak(0, 0, 1000, 1500), null)
        assertEquals(emptyList<Temuan>(), khasManga(listOf(novel), List(14) { b(20 + it * 70, 10, 40, 1400, 0.8f) }))
    }

    @Test fun `bunyi luar balon yang tak dikenal kamus dibaca ulang pembaca manga`() {
        val t = Temuan(Kotak(400, 1600, 700, 1760), null)
        fun baca(teks: String) = bunyiBebas(listOf(t), listOf(b(440, 1620, 220, 130, 0.6f, teks)))
        assertEquals(listOf(t), baca("パチバチ"))
        for (biar in listOf("くるくる", "ハズレ", "大吉", "OK", "1000")) assertEquals(biar, emptyList<Temuan>(), baca(biar))
        assertEquals(emptyList<Temuan>(), bunyiBebas(listOf(Temuan(t.kotak, t.kotak)), listOf(b(440, 1620, 220, 130, 0.6f, "パチバチ"))))
    }

    @Test fun `tulisan roda undian dijawab tanpa model`() {
        val k = Kotak(0, 0, 9, 9)
        assertEquals("zonk", siap(BlokTeks(k, "ハズレ"), "ja")?.jadi)
        assertEquals("hoki besar", siap(BlokTeks(k, "大吉！"), "ja")?.jadi)
        assertEquals(null, siap(BlokTeks(k, "大吉", wadah = k), "ja")?.jadi)
    }

    // Dua halaman tampil sekaligus: balon di tepi bawah halaman 1 tepat di atas balon halaman 2.
    @Test fun `kolom tegak tidak disambung ke kolom di bawahnya`() {
        val h = gabung(listOf(p(700, 1000, 740, 1190, "また明日ね"), p(700, 1240, 740, 1430, "おはようございます")))
        assertEquals(2, h.size)
    }

    @Test fun `baris dari dua balon tidak disambung walau berdekatan`() {
        val atas = p(50, 80, 350, 120, "SEE YOU"); val bawah = p(50, 145, 350, 185, "GOOD MORNING")
        assertEquals(1, gabung(listOf(atas, bawah)).size) // tanpa balon keduanya tampak satu paragraf
        assertEquals(2, gabung(listOf(atas, bawah), listOf(Kotak(0, 0, 400, 130), Kotak(0, 138, 400, 270))).size)
        assertEquals(2, gabung(listOf(atas, bawah), listOf(Kotak(0, 0, 400, 130))).size)
    }

    @Test fun `baris masuk ke balon terkecil yang memuatnya`() {
        val besar = Kotak(0, 0, 400, 600); val kecil = Kotak(20, 300, 380, 500)
        val h = gabungKeBalon(listOf(p(50, 40, 350, 80, "FIRST"), p(50, 360, 350, 400, "SECOND")), listOf(besar, kecil))
        assertEquals(setOf("FIRST" to besar, "SECOND" to kecil), h.map { it.first.teks to it.second }.toSet())
    }

    // Gemma kacau bila diberi huruf kapital semua: ada baris hilang, "PRINCESS" jadi "Prinses".
    @Test fun `kapital semua diubah ke huruf kalimat`() {
        assertEquals("I won't give up information so easily.", rapikanPindaian("I WON'T GIVE UP INFORMATION SO EASILY."))
        assertEquals("H-hey, that tickles! Stop it.", rapikanPindaian("H-HEY, THAT TICKLES! STOP IT."))
        assertEquals("Chapter 3: the contest", rapikanPindaian("CHAPTER 3: THE CONTEST"))
        assertEquals("Princess!", rapikanPindaian("PRINCESS!"))
        for (biar in listOf("Sign in", "I told NASA about it.", "OK", "USA!", "次の日")) assertEquals(biar, rapikanPindaian(biar))
    }

    @Test fun `kata terpenggal dan huruf yang terbaca sebagai angka diperbaiki`() {
        assertEquals("I can't believe you", rapikanPindaian("l CAN'T BE- LIEVE Y0U"))
        assertEquals("I- I have 20 of them", rapikanPindaian("I- I H4VE 20 OF THEM"))
    }

    @Test fun `gagap Jepang dibuang, kata yang kebetulan bersambung tidak`() {
        assertEquals("くすぐったいよ", rapikanPindaian("く、くすぐったいよ"))
        assertEquals("そんな、だめ", rapikanPindaian("そんな、だ、だめ"))
        assertEquals("はい、いいえ", rapikanPindaian("はい、いいえ"))
    }

    @Test fun `jam dan garis gestur tidak ikut dibaca, isi halaman utuh`() {
        val px = IntArray(10 * 6) { it + 1 }
        val b = tanpaBilahSistem(px, lebar = 10, tinggi = 6, atas = 1, bawah = 2)
        assertEquals(List(10) { -1 }, b.take(10))
        assertEquals(px.slice(10 until 40), b.slice(10 until 40))
        assertEquals(listOf(41, 42, 43, -1, -1, -1, -1, 48, 49, 50), b.slice(40 until 50))
        assertEquals("gambar aslinya tidak berubah", 1, px[0])
    }
}
