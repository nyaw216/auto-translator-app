package io.github.nyaw216.autotranslate.caption

/** Ucapan terbaru yang jumlah hurufnya masih wajar untuk satu permintaan. Yang paling baru selalu ikut. */
fun <T> terbaru(semua: List<T>, huruf: (T) -> Int): List<T> {
    var sisa = 300
    return semua.takeLastWhile { t -> (sisa == 300 || sisa >= huruf(t)).also { sisa -= huruf(t) } }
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
        if (utuh.isNotBlank()) ganti(utuh.trimEnd().let { it + if (it.last() in ".?!…\"”") "\n" else " " }) // tiap kalimat di barisnya sendiri
        awalUcapan = isi.length
    }

    private fun ganti(ucapan: String) {
        val lalu = isi.take(maxOf(awalUcapan, 0))
        // Koma di akhir belum tentu bersambung: huruf besar berarti model memulai kalimat baru.
        val awal = if (lalu.endsWith(' ') && ucapan.firstOrNull()?.isUpperCase() == true) lalu.dropLast(1) + "\n" else lalu
        isi = awal + ucapan.drop(maxOf(-awalUcapan, 0))
        tampil = minOf(tampil, isi.length)
    }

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
