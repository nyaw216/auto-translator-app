package io.github.nyaw216.autotranslate

import java.text.Normalizer
import kotlin.math.max

/** Terpisah per bahasa tujuan, supaya mengganti bahasa bolak-balik juga langsung. */
val ingatanLayar = Tujuan.entries.associateWith { Ingatan() }

/**
 * Terjemahan yang sudah pernah tampil, per balon atau baris, supaya bolak-balik halaman artinya tidak berubah.
 * Hanya di RAM: layar bisa berisi obrolan atau kode OTP, jadi tidak pernah ditulis ke penyimpanan.
 */
class Ingatan(private val maks: Int = 2_000) {
    private class Isi(val jadi: String, val layar: Int)

    private val isi = object : LinkedHashMap<String, Isi>(64, .75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Isi>) = size > maks
    }
    private var layar = 0

    /** Dipanggil sekali tiap layar baru diterjemahkan. */
    @Synchronized fun mulai() { layar++ }

    @Synchronized fun simpan(asal: String, jadi: String) { isi[kunci(asal)] = Isi(jadi, layar) }

    @Synchronized fun lupakan(asal: String) { isi.remove(kunci(asal)) }

    @Synchronized fun kosongkan() = isi.clear()

    /** Null untuk teks yang belum pernah diterjemahkan. */
    @Synchronized fun cari(teks: List<String>): List<String?> {
        val kunci = teks.map(::kunci)
        val persis = kunci.map { isi[it] }
        // Pengenal huruf kadang salah satu huruf. Itu dimaafkan hanya bila teks lain membuktikan ini halaman yang sama:
        // di halaman lain, "I can" dan "I can't" memang dua kalimat berbeda. Panjangnya pun harus sama, karena obrolan yang sama bisa memuat keduanya.
        val kenal = persis.filterNotNull().groupingBy { it.layar }.eachCount().filterValues { it >= 2 }.keys
        val calon = isi.entries.filter { it.value.layar in kenal && it.key !in kunci }.map { it.key to it.value }
        return persis.mapIndexed { i, p -> (p ?: calon.filter { mirip(kunci[i], it.first) }.minByOrNull { jarak(kunci[i], it.first) }?.second)?.jadi }
    }

    private fun kunci(t: String): String {
        val rata = Normalizer.normalize(t, Normalizer.Form.NFKC).lowercase().filterNot(Char::isWhitespace)
        return rata.filter { it.isLetterOrDigit() || it == '?' }.ifEmpty { rata }
    }

    private fun mirip(a: String, b: String): Boolean {
        val batas = max(a.length, b.length) / 6
        return batas > 0 && a.length == b.length && a.filter(Char::isDigit) == b.filter(Char::isDigit) && jarak(a, b) <= batas
    }

    private fun jarak(a: String, b: String): Int {
        var baris = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val baru = IntArray(b.length + 1); baru[0] = i + 1
            for (j in b.indices) baru[j + 1] = minOf(baris[j + 1] + 1, baru[j] + 1, baris[j] + if (a[i] == b[j]) 0 else 1)
            baris = baru
        }
        return baris[b.length]
    }
}
