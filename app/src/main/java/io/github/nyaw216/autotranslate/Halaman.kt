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

/**
 * Model kecil kadang melebur dua baris, lalu semua nomor sesudahnya bergeser dan terjemahannya menempel di tempat yang salah.
 * Tandanya: angka milik baris tetangga, atau jawaban yang jauh lebih panjang dari aslinya. Mulai dari situ semuanya diminta lagi;
 * tanpa tanda itu, hanya yang terlewat.
 */
fun diragukan(asal: List<String>, jawaban: Map<Int, String>): List<Int> {
    val angka = asal.map(::angka)
    val geser = asal.indices.firstOrNull { i ->
        val j = jawaban[i] ?: return@firstOrNull false
        val a = angka(j)
        val milikTetangga = a.isNotEmpty() && a.none { it in angka[i] } && listOf(i - 1, i + 1).any { angka.getOrNull(it)?.containsAll(a) == true }
        milikTetangga || j.length > 40 && j.length > asal[i].length * (if (adaSisaAksara(asal[i])) 12 else 5)
    }
    return asal.indices.filter { it !in jawaban || geser != null && it >= geser }
}

private fun angka(t: String) = ANGKA.findAll(t).map { it.value }.toSet()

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

private val ANGKA = Regex("\\d+")
private val SPASI = Regex("\\s+")
private val BARIS = Regex("\\[(\\d+)]\\s*(?:\\[\\d+]\\s*)?(\\S.*)") // model kecil kadang menulis nomornya dua kali
