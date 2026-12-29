package io.github.nyaw216.autotranslate

/** Satu layar dikirim sebagai daftar bernomor, supaya sekali jalan dan setiap baris saling memberi konteks. */
fun nomori(teks: List<String>): String =
    teks.withIndex().joinToString("\n") { (i, t) -> "[${i + 1}] ${t.trim().replace(SPASI, " ")}" }

/** Membaca jawaban bernomor yang mungkin masih ditulis. Kuncinya indeks teks, mulai dari 0. */
fun bacaNomor(keluaran: String, jumlah: Int, selesai: Boolean): Map<Int, String> {
    val utuh = if (selesai) keluaran else keluaran.substringBeforeLast('\n', "")
    val hasil = LinkedHashMap<Int, String>()
    for (baris in utuh.lineSequence()) {
        val (nomor, isi) = BARIS.matchEntire(baris.trim())?.destructured ?: continue
        val i = (nomor.toIntOrNull() ?: continue) - 1
        if (i in 0 until jumlah) hasil.putIfAbsent(i, isi)
    }
    return hasil
}

/** Membagi satu layar panjang menjadi beberapa permintaan, urutannya tetap. */
fun bagiHalaman(teks: List<String>, maksHuruf: Int): List<List<Int>> {
    val bagian = mutableListOf<MutableList<Int>>()
    var isi = 0
    teks.forEachIndexed { i, t ->
        if (bagian.isEmpty() || isi + t.length > maksHuruf) { bagian += mutableListOf<Int>(); isi = 0 }
        bagian.last() += i
        isi += t.length
    }
    return bagian
}

private val SPASI = Regex("\\s+")
private val BARIS = Regex("\\[(\\d+)]\\s*(?:\\[\\d+]\\s*)?(\\S.*)") // model kecil kadang menulis nomornya dua kali
