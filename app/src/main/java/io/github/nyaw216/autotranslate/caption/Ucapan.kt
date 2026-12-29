package io.github.nyaw216.autotranslate.caption

import io.github.nyaw216.autotranslate.HZ

/** Banyaknya sampel yang dinilai sekali jalan oleh pendeteksi suara. */
const val JENDELA = 512

/**
 * Memotong suara menjadi ucapan pendek, sebisanya di jeda napas.
 * Potongan panjang lebih tepat dibaca, potongan pendek lebih cepat tampil. Batasnya diukur di docs/UJI_CAPTION.md.
 */
class PemotongSuara {
    private val simpanan = FloatArray(HZ * 6)
    private var isi = 0
    private var bicara = false
    private var diam = 0f

    /** [suara] sepanjang [JENDELA], [peluang] adalah peluang ada orang bicara. Mengembalikan ucapan yang baru selesai. */
    fun tambah(suara: FloatArray, peluang: Float): FloatArray? {
        val ada = peluang > if (bicara) 0.35f else 0.5f
        if (!bicara && !ada && isi + suara.size > RUANG_DEPAN) buang(isi + suara.size - RUANG_DEPAN)
        suara.copyInto(simpanan, isi); isi += suara.size
        if (!bicara) {
            if (ada) { bicara = true; diam = 0f }
            return null
        }
        diam = if (ada) 0f else diam + suara.size / HZ.toFloat()
        val lama = isi / HZ.toFloat()
        if (diam >= 0.55f || (lama >= 1.2f && diam >= 0.32f) || (lama >= 3f && diam >= 0.15f)) {
            bicara = false
            return ambil(isi)
        }
        return if (lama >= MAKS) ambil(palingSepi()) else null
    }

    /** Orang yang bicara tanpa jeda dipotong di celah antarkata, yaitu 0,1 detik yang paling sepi menjelang akhir. */
    private fun palingSepi(): Int {
        val lebar = HZ / 10
        return (isi - HZ * 6 / 5..isi - lebar step lebar / 4).minBy { a -> (a until a + lebar).sumOf { (simpanan[it] * simpanan[it]).toDouble() } } + lebar / 2
    }

    private fun ambil(n: Int) = simpanan.copyOf(n).also { buang(n) }
    private fun buang(n: Int) { simpanan.copyInto(simpanan, 0, n, isi); isi -= n }

    private companion object {
        const val RUANG_DEPAN = HZ * 3 / 10
        const val MAKS = 4.5f
    }
}

enum class Telinga { UMUM, JEPANG, LAIN }

/**
 * Setiap model hanya lancar di bahasanya: pada ucapan Inggris model Jepang nyaris diam atau mengeja dengan katakana,
 * dan pada ucapan Jepang model umum tersendat. Jadi banyaknya huruf per detik sudah cukup untuk mengenali bahasanya.
 */
fun pilihTelinga(detik: Float, umum: String, jepang: String): Telinga {
    val a = hurufUmum(umum) / detik; val b = hurufJepang(jepang) / detik
    return when {
        b >= 2.5f && b * 2.5f > a -> Telinga.JEPANG
        a >= 4f -> Telinga.UMUM
        else -> Telinga.LAIN
    }
}

/** Bahasa jarang berganti di tengah video, jadi satu ucapan yang meragukan tidak langsung mengganti pilihan. */
class PemilihTelinga {
    var pilihan = Telinga.UMUM
        private set
    private var pernah = false
    private var calon = Telinga.UMUM
    private var beruntun = 0

    fun putuskan(detik: Float, umum: String, jepang: String): Telinga {
        val suara = pilihTelinga(detik, umum, jepang)
        beruntun = if (suara == calon) beruntun + 1 else 1
        calon = suara
        val tegas = when (suara) {
            Telinga.JEPANG -> !pernah || hurufJepang(jepang) / detik >= 4f
            Telinga.UMUM -> !pernah || hurufUmum(umum) / detik >= 9f
            Telinga.LAIN -> beruntun >= 3 // model besarnya lambat; tawa atau gumaman tidak perlu memanggilnya
        }
        if (tegas || (suara != Telinga.LAIN && beruntun >= 2)) { pilihan = suara; pernah = true }
        return pilihan
    }
}

private fun hurufUmum(t: String) = t.count { it.isLetter() }
private fun hurufJepang(t: String) = t.count { it in '\u3041'..'\u309f' || it in '\u3400'..'\u9fff' }

/** Hasil satu model saja sudah meyakinkan, jadi model satunya tidak perlu ditanya. */
fun meyakinkan(detik: Float, pilihan: Telinga, teks: String) = when (pilihan) {
    Telinga.JEPANG -> pilihTelinga(detik, "", teks) == Telinga.JEPANG
    Telinga.UMUM -> hurufUmum(teks) / detik >= 9f && teks.none { it.isLetter() && it.code > 0x17f }
    Telinga.LAIN -> false
}

/** Gagap dan kata pengisi dibuang sebelum diterjemahkan. Model tidak bisa diandalkan untuk itu. */
fun bersihkanGagap(teks: String): String {
    var t = teks.replace(PENGISI, "")
    for (pola in ULANGAN) t = t.replace(pola, "$1")
    return t.trim()
}

private val PENGISI = Regex("\\b(um+|uh+|erm)\\b[,.]?\\s*", RegexOption.IGNORE_CASE)
private val ULANGAN = (3 downTo 0).map { n -> Regex("\\b((?:[A-Za-z']+\\s+){$n}[A-Za-z']+)(?:,?\\s+\\1\\b)+", RegexOption.IGNORE_CASE) }

/** Ucapan terbaru yang jumlah hurufnya masih wajar untuk satu permintaan. Yang paling baru selalu ikut. */
fun <T> terbaru(semua: List<T>, huruf: (T) -> Int): List<T> {
    var sisa = 300
    return semua.takeLastWhile { t -> (sisa == 300 || sisa >= huruf(t)).also { sisa -= huruf(t) } }
}

/** Teks berjalan seperti caption YouTube: hanya bertambah di belakang, tidak pernah ditulis ulang. */
class TeksBerjalan {
    private var tetap = ""
    private var baru = ""
    private var tergulir = 0 // huruf dari ucapan yang masih ditulis yang sudah keluar layar
    val teks get() = (tetap + baru).trimEnd()

    /** [sejauhIni] adalah terjemahan ucapan yang masih ditulis. Kata terakhirnya ditahan sampai utuh. */
    fun tulis(sejauhIni: String) { baru = sejauhIni.substringBeforeLast(' ', "").drop(tergulir) }

    fun selesai(utuh: String) {
        utuh.drop(tergulir).trimEnd().let { if (it.isNotEmpty()) tetap += "$it " }
        baru = ""; tergulir = 0
    }

    /** Membuang [n] huruf pertama, yaitu baris yang sudah bergulir keluar. */
    fun gulir(n: Int) {
        val lama = minOf(n, tetap.length)
        tetap = tetap.drop(lama)
        baru = baru.drop(n - lama)
        tergulir += n - lama
    }

    fun kosongkan() { tetap = ""; baru = ""; tergulir = 0 }
}
