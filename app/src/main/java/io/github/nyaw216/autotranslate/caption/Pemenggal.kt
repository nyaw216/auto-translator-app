package io.github.nyaw216.autotranslate.caption

import io.github.nyaw216.autotranslate.HZ

/** Banyaknya sampel yang dinilai sekali jalan oleh pendeteksi suara. */
const val JENDELA = 512

/** Tulisan satu potong suara. [sampai] ke-i adalah tulisannya sampai token ke-i, [waktu] ke-i saat token itu diucapkan, dalam detik. */
class Dengaran(val sampai: List<String>, val waktu: FloatArray, val token: List<Int> = emptyList()) {
    val teks get() = sampai.lastOrNull().orEmpty()

    /** Benar bila sesudah token ke-[i] boleh dipotong. Kata berhuruf Latin sering terdiri atas beberapa token. */
    fun utuh(i: Int) = i == sampai.lastIndex || sampai[i].lastOrNull()?.let { it in '\u3000'..'\u9fff' || it in '\uff00'..'\uffef' } == true || sampai[i + 1].getOrNull(sampai[i].length) == ' '
}

/** Satu kalimat siap diterjemahkan. [lewat] adalah lamanya sejak kalimat itu selesai diucapkan, dalam detik. [banyak] adalah jumlah tokennya. */
class Kalimat(val teks: String, val detik: Float, val lewat: Float, val banyak: Int)

/** Suara yang tersimpan pada satu saat. [sudah] terisi bila tidak ada ucapan baru sejak terakhir dibaca. */
class Potret(val suara: FloatArray, internal val n: Int, internal val akhir: Int, internal val dibuang: Int, val sudah: Dengaran?)

/**
 * Memenggal ucapan menurut isinya, bukan menurut jeda napas: di obrolan dan video bermusik jedanya nyaris tidak ada.
 * Suara sejak kalimat terakhir disimpan dan dibaca ulang utuh. Begitu satu kalimat tuntas, kalimat itu dilepas dan suaranya
 * dibuang tepat di ujungnya. Suara masuk dari thread perekam, sedangkan dua fungsi lainnya dipanggil thread pembaca.
 */
class Pemenggal {
    private val suara = FloatArray(MAKS * JENDELA)
    private val peluang = FloatArray(MAKS)
    private var n = 0
    private var akhir = -1 // bingkai terakhir yang berisi ucapan
    private var dibaca = 0
    private var akhirDibaca = -1
    private var tahapDibaca = 0
    private var lalu: Dengaran? = null
    private var dibuang = 0
    private var ekor = "" // kalimat terakhir, bila dipotong selagi orangnya masih bicara

    /** Jarak antarpembacaan. Makin rapat makin cepat captionnya muncul, sebatas kemampuan HP. */
    @Volatile var jarak = 2.5f

    /** Mengembalikan benar bila simpanannya perlu dibaca. */
    @Synchronized fun tambah(potongan: FloatArray, adaBicara: Float): Boolean {
        if (n == MAKS) buang(MAKS / 2)
        potongan.copyInto(suara, n * JENDELA)
        peluang[n] = adaBicara
        if (adaBicara > 0.5f) akhir = n
        n++
        if (akhir < 0) {
            if (n > bingkai(0.5f)) buang(n - bingkai(0.3f))
            return false
        }
        // Selagi orangnya terus bicara, potongan yang terlalu pendek belum layak dibaca: hanya memanaskan HP.
        return n >= bingkai(2f) && n - dibaca >= bingkai(jarak) || tahap(diam(n, akhir)) > (if (akhir == akhirDibaca) tahapDibaca else 0) || adaLekuk()
    }

    /**
     * Kalimat sering berakhir di tarikan napas yang lebih pendek daripada jeda sungguhan. Dibaca sekali, begitu cukup
     * banyak sambungannya terdengar untuk memastikan tulisan di ujung kalimat itu tidak berubah lagi.
     */
    private fun adaLekuk(): Boolean {
        val tunggu = bingkai(0.8f)
        val awal = (n - 1 - tunggu downTo bingkai(1f)).firstOrNull { j -> peluang[j] <= 0.5f && peluang[j - 1] > 0.5f && (j until j + bingkai(0.16f)).all { peluang[it] <= 0.5f } }
        return awal != null && dibaca < awal + tunggu - 1
    }

    @Synchronized fun potret(): Potret? {
        if (akhir < 0) return null
        val sudah = if (akhir == akhirDibaca) lalu else null
        dibaca = n; akhirDibaca = akhir; tahapDibaca = tahap(diam(n, akhir)); lalu = null
        return Potret(suara.copyOf(n * JENDELA), n, akhir, dibuang, sudah)
    }

    /** Memutuskan apakah [d], tulisan dari [p], sudah memuat kalimat yang tuntas. */
    @Synchronized fun putuskan(p: Potret, d: Dengaran): Kalimat? {
        if (p.dibuang != dibuang) return null
        val diam = if (akhir == p.akhir) diam(n, akhir) else diam(p.n, p.akhir)
        if (d.sampai.isEmpty()) {
            if (diam >= 0.7f) buang(p.n - bingkai(0.2f))
            return null
        }
        lalu = d
        val ujung = detik(p.akhir + 1)
        val i = cariBatas(d, detik(p.n), ujung, diam) ?: return null
        val putus = i == d.sampai.lastIndex && berhentiAwal(d, ujung)
        val potong = if (i == d.sampai.lastIndex && !putus) maxOf(p.akhir + 1, p.n - bingkai(0.2f)) else {
            // Waktunya menunjuk awal token, jadi beri ruang supaya ekor katanya tidak terbaca lagi di kalimat berikutnya.
            val lanjut = if (putus) d.waktu[i] + 0.5f else d.waktu[i + 1]
            val a = bingkai(d.waktu[i] + minOf(0.16f, (lanjut - d.waktu[i]) * 0.6f)) + 1
            (a..maxOf(a, minOf(bingkai(lanjut) - 1, p.n - 1))).minBy { b -> peluang[b] * 0.01 + (b * JENDELA until (b + 1) * JENDELA).sumOf { suara[it].toDouble() * suara[it] } }
        }
        val selesai = minOf(detik(potong), d.waktu[i] + 0.2f)
        val teks = if (d.waktu[0] < 0.5f) tanpaUlangan(ekor, d.sampai[i].trim()) else d.sampai[i].trim()
        ekor = if (i < d.sampai.lastIndex) teks else ""
        return Kalimat(teks, selesai - d.waktu[0], detik(n) - selesai, i + 1).also {
            buang(potong)
            if (n > bingkai(1.5f)) dibaca = 0
        }
    }

    private fun buang(k: Int) {
        if (k <= 0) return
        suara.copyInto(suara, 0, k * JENDELA, n * JENDELA)
        peluang.copyInto(peluang, 0, k, n)
        n -= k
        akhir = maxOf(-1, akhir - k)
        dibaca = maxOf(0, dibaca - k)
        dibuang += k
        akhirDibaca = -1; tahapDibaca = 0; lalu = null
    }

    private companion object {
        const val MAKS = 30 * HZ / JENDELA
        fun bingkai(detik: Float) = (detik * HZ / JENDELA).toInt()
        fun detik(bingkai: Int) = bingkai * JENDELA / HZ.toFloat()
        fun diam(n: Int, akhir: Int) = detik(n - 1 - akhir)
        fun tahap(diam: Float) = when { diam >= 1.5f -> 3; diam >= 0.7f -> 2; diam >= 0.3f -> 1; else -> 0 }
    }
}

/** Model berhenti menulis di akhir satu kalimat, padahal orangnya masih bicara. Sisanya dibaca di putaran berikutnya. */
private fun berhentiAwal(d: Dengaran, ujung: Float) = ujung - d.waktu.last() > 1.5f

/** Nomor token terakhir dari kalimat yang tuntas, atau null bila masih harus ditunggu. Semuanya dalam detik. */
internal fun cariBatas(d: Dengaran, panjang: Float, ujung: Float, diam: Float): Int? {
    val akhir = d.sampai.lastIndex
    val tuntas = TUNTAS.containsMatchIn(d.teks)
    if (berhentiAwal(d, ujung)) return akhir
    if (diam >= 0.7f && (tuntas || cukup(d.teks) || diam >= 1.5f) || diam >= 0.5f && tuntas && cukup(d.teks)) return akhir
    // Tulisan di ujung simpanan masih bisa berubah setelah sambungannya terdengar.
    fun boleh(jeda: Float) = (0 until akhir).filter { d.utuh(it) && panjang - d.waktu[it] >= jeda }
    boleh(0.6f).lastOrNull { TUNTAS.containsMatchIn(d.sampai[it]) && cukup(d.sampai[it]) }?.let { return it }
    if (panjang < 7f) return null
    fun nilai(i: Int) = minOf(1f, d.waktu[i + 1] - d.waktu[i]) * 2 + when {
        ANAK_KALIMAT.containsMatchIn(d.sampai[i]) -> 2f
        PARTIKEL.containsMatchIn(d.sampai[i]) -> 0.8f
        else -> 0f
    }
    return boleh(1f).filter { d.waktu[it] >= 2.5f }.maxByOrNull { nilai(it) + 0.12f * d.waktu[it] }?.takeIf { nilai(it) >= 2f || panjang >= 11f }
}

private fun cukup(t: String) = t.split(' ').size >= 4 || t.count { it.isLetterOrDigit() && it.code >= 0x3000 } >= 10

private val TUNTAS = Regex("[。？！?!…]$|(?<!\\d|\\b(?:Mr|Ms|Mrs|Dr|vs))\\.$")
private val ANAK_KALIMAT = Regex("(?:です|ます|ました|でした|ません|んだ|のよ|よね|だよ|だね|わけ|けど|けれども?|から|ので|んで|よ|ね|[、，,])$")
private val PARTIKEL = Regex("[てでがしとはもにたるらさ]$")

/** Potongan di tengah ucapan kadang membuat kata terakhirnya terdengar lagi di awal sambungannya. */
internal fun tanpaUlangan(sebelum: String, teks: String): String {
    val latin = sebelum.lastOrNull()?.let { it.code < 0x3000 } ?: return teks
    val ulang = if (latin) teks.substringBefore(' ').takeIf { it.any(Char::isLetter) && it.equals(sebelum.substringAfterLast(' '), ignoreCase = true) }
    else (5 downTo 2).map(sebelum::takeLast).firstOrNull { t -> teks.startsWith(t) && t.all(Char::isLetter) }
    return teks.drop(ulang?.length ?: 0).trimStart(' ', '、', ',').ifEmpty { teks }
}

/** Gumaman dan sahutan pendek hanya mengganggu bila ikut tampil. */
fun layakTampil(teks: String) = teks.any { it.isLetter() } && !GUMAM.matches(teks)

private val GUMAM = Regex(
    "(?:(?:うん|うーん|ううん|はい|え[えー]*と?|えっと|あ[あー]*|あの[ー]?|その|まあ|ねえ?|そう(?:ですね|だね|ね)?|なるほど|へ[えー]+|ほう|お[おー]*|ん[ー]?|ふふ|は[はー]+|" +
        "yeah|uh-huh|mm-hmm|h?m+|oh|ha(?:ha)*|네|예|응|음|어)[、。,.!?！？\\s]*)+",
    RegexOption.IGNORE_CASE,
)
