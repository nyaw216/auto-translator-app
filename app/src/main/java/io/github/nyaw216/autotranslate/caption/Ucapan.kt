package io.github.nyaw216.autotranslate.caption

import io.github.nyaw216.autotranslate.HZ

/** Banyaknya sampel yang dinilai sekali jalan oleh pendeteksi suara. */
const val JENDELA = 512

/**
 * Memotong suara menjadi ucapan pendek, sebisanya di jeda napas.
 * Potongan panjang lebih tepat dibaca, potongan pendek lebih cepat tampil. Batasnya diukur di docs/UJI_CAPTION.md.
 */
class PemotongSuara {
    /** Benar selama ada orang bicara. */
    @Volatile var bicara = false
        private set
    /** Benar bila potongan terakhir dipaksa di tengah kalimat karena orangnya tidak berhenti. */
    var dipaksa = false
        private set
    private val simpanan = FloatArray(HZ * 6)
    private var isi = 0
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
            dipaksa = false
            return ambil(isi)
        }
        if (lama < MAKS) return null
        dipaksa = true
        return ambil(palingSepi())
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
    var t = teks.replace(PENGISI, "").replace(PENGISI_JEPANG, "")
    for (pola in ULANGAN) t = t.replace(pola, "$1")
    return t.trim()
}

private val PENGISI = Regex("\\b(um+|uh+|erm)\\b[,.]?\\s*", RegexOption.IGNORE_CASE)
private val PENGISI_JEPANG = Regex("^(?:(?:うん|うーん|えーと?|えっと|ああ|あー|あの[ー]?|まあ|んー)[、。\\s]*)+(?=.)")
private val ULANGAN = (3 downTo 0).map { n -> Regex("\\b((?:[A-Za-z']+\\s+){$n}[A-Za-z']+)(?:,?\\s+\\1\\b)+", RegexOption.IGNORE_CASE) }

/** Ucapan terbaru yang jumlah hurufnya masih wajar untuk satu permintaan. Yang paling baru selalu ikut. */
fun <T> terbaru(semua: List<T>, huruf: (T) -> Int): List<T> {
    var sisa = 300
    return semua.takeLastWhile { t -> (sisa == 300 || sisa >= huruf(t)).also { sisa -= huruf(t) } }
}

/** Satu kalimat utuh, siap dibaca ulang dan diterjemahkan. [potongan] adalah banyaknya potongan suara yang menyusunnya. */
class Kalimat(val suara: FloatArray, val teks: String, val potongan: Int)

/**
 * Mengumpulkan potongan suara sampai kalimatnya tuntas. Bahasa Jepang menaruh kata kerja dan "tidak" di akhir, dan orang
 * mengambil napas di tengah kalimat, jadi potongan yang diterjemahkan sendiri-sendiri menghasilkan arti yang salah.
 */
class PengumpulKalimat {
    private val suara = mutableListOf<FloatArray>()
    private var teks = ""
    val kosong get() = suara.isEmpty()

    /** Benar bila kalimatnya sudah tuntas dan boleh diambil. [dipaksa] berarti potongan ini terputus di tengah bicara. */
    fun tambah(potongan: FloatArray, tulisan: String, dipaksa: Boolean): Boolean {
        val t = tulisan.trim()
        if (t.none { it.isLetter() } || GUMAM.matches(t)) return false
        teks += if (teks.isEmpty() || t.first().code >= 0x3000) t else " $t"
        suara += potongan
        val detik = suara.sumOf { it.size } / HZ.toFloat()
        if (detik >= 11f) return true
        if (teks.any { it in '\u3041'..'\u309f' }) return teks.length >= 48 || (!dipaksa && teks.length >= 14 && TUNTAS_JEPANG.containsMatchIn(teks))
        val kata = teks.count { it == ' ' } + 1
        return kata >= 24 || (!dipaksa && kata >= 5 && teks.last() in ".?!…。？！") || (!dipaksa && kata >= 12)
    }

    fun ambil(): Kalimat {
        val utuh = FloatArray(suara.sumOf { it.size }); var i = 0
        for (p in suara) { p.copyInto(utuh, i); i += p.size }
        return Kalimat(utuh, teks, suara.size).also { suara.clear(); teks = "" }
    }

    private companion object {
        val GUMAM = Regex("(?:(?:うん|うーん|ううん|はい|え[えー]*と?|えっと|あ[あー]*|あの[ー]?|その|まあ|ねえ?|そう(?:ですね|だね|ね)?|なるほど|へ[えー]+|ほう|お[おー]*|ん[ー]?|ふふ|は[はー]+|yeah|uh-huh|mm-hmm|hmm+|oh|ha(?:ha)*)[、。,.!?！？\\s]*)+", RegexOption.IGNORE_CASE)
        val TUNTAS_JEPANG = Regex("(?:[。！？!?]|です|ます|ました|でした|ません|だよ|だね|よね|かな|けどね?|と思う|からね?|ので|よ|ね)[。]?$")
    }
}

/**
 * Teks berjalan seperti caption YouTube: hanya bertambah di belakang, tidak pernah ditulis ulang.
 * Model menulis lebih cepat daripada orang membaca, jadi kata-katanya dikeluarkan satu per satu lewat [maju].
 */
class TeksBerjalan {
    private var isi = ""
    private var awalUcapan = 0 // boleh negatif: sebagian ucapannya sudah bergulir keluar
    private var tampil = 0
    val teks get() = isi.take(tampil).trimEnd()
    val tertinggal get() = isi.trimEnd().length - tampil

    /** [sejauhIni] adalah terjemahan ucapan yang masih ditulis. Kata terakhirnya ditahan sampai utuh. */
    fun tulis(sejauhIni: String) = ganti(sejauhIni.substringBeforeLast(' ', ""))

    fun selesai(utuh: String) {
        if (utuh.isNotBlank()) ganti(utuh.trimEnd() + " ")
        awalUcapan = isi.length
    }

    private fun ganti(ucapan: String) { isi = isi.take(maxOf(awalUcapan, 0)) + ucapan.drop(maxOf(-awalUcapan, 0)); tampil = minOf(tampil, isi.length) }

    /** Menampilkan satu kata lagi bila [jatah] hurufnya cukup. Mengembalikan jatah yang terpakai. */
    fun maju(jatah: Int): Int {
        if (tertinggal <= 0) return 0
        val ujung = isi.indexOf(' ', tampil + 1).let { if (it < 0) isi.length else it }
        val panjang = ujung - tampil
        if (panjang > jatah) return 0
        tampil = ujung
        return panjang
    }

    /** Membuang [n] huruf pertama, yaitu baris yang sudah bergulir keluar. */
    fun gulir(n: Int) { isi = isi.drop(n); tampil -= n; awalUcapan -= n }

    fun kosongkan() { isi = ""; awalUcapan = 0; tampil = 0 }
}
