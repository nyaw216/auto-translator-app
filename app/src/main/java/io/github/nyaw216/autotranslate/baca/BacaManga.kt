package io.github.nyaw216.autotranslate.baca

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pembaca teks manga Jepang: detektor RT-DETR v2 mencari balon dan teks, lalu manga-ocr membacanya.
 * @param folder berisi detector-v4-s_int8.onnx, encoder_model.onnx, decoder_model_merged.onnx, vocab.txt
 */
class BacaManga(private val folder: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private fun muat(nama: String, thread: Int): OrtSession =
        OrtSession.SessionOptions().use { it.setIntraOpNumThreads(thread); env.createSession(File(folder, nama).path, it) }
    private val detektor = muat("detector-v4-s_int8.onnx", 4)
    // Satu thread per balon: modelnya kecil, jadi membaca beberapa balon bersamaan jauh lebih cepat daripada membagi satu balon.
    private val pengode = muat("encoder_model.onnx", 1)
    private val pengurai = muat("decoder_model_merged.onnx", 1)
    private val kosakata = File(folder, "vocab.txt").readLines()

    /** px = ARGB. Hasil berurutan sesuai urutan baca manga: kanan ke kiri, atas ke bawah. */
    fun baca(px: IntArray, lebar: Int, tinggi: Int): List<BlokTeks> =
        cari(px, lebar, tinggi).mapNotNull { eja(px, lebar, tinggi, it) }

    /** Letak setiap teks komik, apa pun bahasanya. */
    fun cari(px: IntArray, lebar: Int, tinggi: Int): List<Temuan> {
        // Satu lintasan seluruh layar sudah cukup untuk dialog. Teks kecil disusulkan lewat [cariKecil].
        val semua = deteksi(px, lebar, Kotak(0, 0, lebar, tinggi), AMBANG).filter { it.kelas != KELAS_BEBAS || it.skor >= AMBANG_BEBAS }
        val (balon, teks) = saring(semua).partition { it.kelas == KELAS_BALON }
        return urutkan(gabungBalon(teks.map { it.kotak }, balon.map { it.kotak })) { it.wadah ?: it.kotak }
    }

    /** Membaca satu temuan sebagai teks Jepang, atau null bila isinya hanya tanda baca. Boleh dipanggil dari beberapa thread. */
    fun eja(px: IntArray, lebar: Int, tinggi: Int, t: Temuan): BlokTeks? {
        val (hasil, yakin) = kenali(px, lebar, berTepi(t.kotak, lebar, tinggi))
        return if (bermakna(hasil)) BlokTeks(t.kotak, hasil, t.wadah, yakin = yakin) else null
    }

    /**
     * Calon teks kecil dan efek suara: layar dipotong jadi ubin supaya hurufnya tidak menyusut, dan ambangnya
     * diturunkan. Banyak salah temu, jadi hasilnya wajib dibaca dengan [ejaBebas].
     */
    fun cariKecil(px: IntArray, lebar: Int, tinggi: Int): List<Temuan> {
        val layar = Kotak(0, 0, lebar, tinggi)
        val semua = (ubin(lebar, tinggi) + layar).flatMap { u ->
            deteksi(px, lebar, u, AMBANG_KECIL).filter { d ->
                // Yang menempel di sisi dalam ubin terpotong; ubin sebelahnya melihatnya utuh.
                val k = d.kotak
                d.kelas != KELAS_BALON && (k.kiri > u.kiri + 2 || u.kiri == 0) && (k.atas > u.atas + 2 || u.atas == 0) &&
                    (k.kanan < u.kanan - 2 || u.kanan == lebar) && (k.bawah < u.bawah - 2 || u.bawah == tinggi)
            }
        }
        return saring(semua).take(MAKS_KECIL).map { Temuan(it.kotak, null) }
    }

    /** Seperti [eja] untuk teks di luar balon: dicoba dimiringkan, dan null bila tetap tidak meyakinkan. */
    fun ejaBebas(px: IntArray, lebar: Int, tinggi: Int, t: Temuan): BlokTeks? {
        val p = berTepi(t.kotak, lebar, tinggi)
        val hasil = bacaUlang({ sudut ->
            if (sudut == 0) kenali(px, lebar, p)
            else putar(px, lebar, p, sudut).let { (q, l, tg) -> kenali(q, l, Kotak(0, 0, l, tg)) }
        }) {
            // Deretan bunyi yang panjang tergencet jadi tak terbaca; cukup baca sepotong ujung kirinya.
            if (p.lebar <= 1.8 * p.tinggi) emptyList()
            else listOf(8, 5).map { kenali(px, lebar, p.copy(kanan = p.kiri + p.tinggi * it / 10)) }
        }
        return hasil?.let { BlokTeks(t.kotak, it.first, yakin = it.second) }
    }

    // Tepi kotak detektor sering memotong huruf paling luar.
    private fun berTepi(k: Kotak, lebar: Int, tinggi: Int) =
        Kotak(maxOf(0, k.kiri - TEPI), maxOf(0, k.atas - TEPI), minOf(lebar, k.kanan + TEPI), minOf(tinggi, k.bawah + TEPI))

    private fun kenali(px: IntArray, lebar: Int, k: Kotak) =
        eja(praproses(px, lebar, k, SISI_HURUF, abu = true)).let { rapikan(it.first) to it.second }

    private fun deteksi(px: IntArray, lebarGambar: Int, area: Kotak, ambang: Float): List<Deteksi> {
        val x = praproses(px, lebarGambar, area, SISI_DETEKTOR, abu = false)
        tensor(x, 1, 3, SISI_DETEKTOR.toLong(), SISI_DETEKTOR.toLong()).use { gambar ->
            val lebar = area.lebar; val tinggi = area.tinggi
            val asli = LongBuffer.wrap(longArrayOf(lebar.toLong(), tinggi.toLong()))
            OnnxTensor.createTensor(env, asli, longArrayOf(1, 2)).use { ukuran ->
                detektor.run(mapOf("images" to gambar, "orig_target_sizes" to ukuran)).use { r ->
                    val kelas = r.ambil("labels").longBuffer
                    val kotak = r.ambil("boxes").floatBuffer
                    val skor = r.ambil("scores").floatBuffer
                    return (0 until skor.limit()).filter { skor[it] >= ambang }.map { i ->
                        fun tepi(j: Int, maks: Int) = kotak[i * 4 + j].toInt().coerceIn(0, maks)
                        val k = Kotak(tepi(0, lebar), tepi(1, tinggi), tepi(2, lebar), tepi(3, tinggi))
                        Deteksi(kelas[i].toInt(), skor[i], Kotak(k.kiri + area.kiri, k.atas + area.atas, k.kanan + area.kiri, k.bawah + area.atas))
                    }.filter { it.kotak.lebar >= SISI_MIN && it.kotak.tinggi >= SISI_MIN }
                }
            }
        }
    }

    /** Greedy dengan KV-cache. Mengembalikan teks dan rata-rata peluang tokennya. */
    private fun eja(x: FloatArray): Pair<String, Float> {
        var peluang = 0f
        var langkah = 0
        for (i in x.indices) x[i] = x[i] * 2 - 1
        val ids = mutableListOf(CLS)
        tensor(x, 1, 3, SISI_HURUF.toLong(), SISI_HURUF.toLong()).use { gambar ->
            pengode.run(mapOf("pixel_values" to gambar)).use { sandi ->
                tensor(FloatArray(0), 1, 12, 0, 64).use { kosong ->
                    // Keluaran encoder.* hanya terisi di langkah pertama, jadi hasil pertama disimpan sampai selesai.
                    var awal: OrtSession.Result? = null
                    var lalu: OrtSession.Result? = null
                    try {
                        while (ids.size <= MAKS_TOKEN) {
                            val masuk = hashMapOf("encoder_hidden_states" to sandi[0] as OnnxTensor)
                            for (l in 0..1) for (b in listOf("key", "value")) {
                                masuk["past_key_values.$l.decoder.$b"] = lalu?.ambil("present.$l.decoder.$b") ?: kosong
                                masuk["past_key_values.$l.encoder.$b"] = awal?.ambil("present.$l.encoder.$b") ?: kosong
                            }
                            val baru = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(ids.last().toLong())), longArrayOf(1, 1)).use { id ->
                                OnnxTensor.createTensor(env, booleanArrayOf(awal != null)).use { pakai ->
                                    masuk["input_ids"] = id
                                    masuk["use_cache_branch"] = pakai
                                    pengurai.run(masuk)
                                }
                            }
                            if (lalu !== awal) lalu?.close()
                            lalu = baru
                            if (awal == null) awal = baru
                            val logit = baru.ambil("logits").floatBuffer
                            var token = 0
                            for (i in 1 until logit.limit()) if (logit[i] > logit[token]) token = i
                            var jumlah = 0f
                            for (i in 0 until logit.limit()) jumlah += exp(logit[i] - logit[token])
                            peluang += 1 / jumlah
                            langkah++
                            if (token == SEP) break
                            ids += token
                            val buang = ulangan(ids)
                            if (buang > 0) {
                                repeat(buang) { ids.removeAt(ids.lastIndex) }
                                break
                            }
                        }
                    } finally {
                        if (lalu !== awal) lalu?.close()
                        awal?.close()
                    }
                }
            }
        }
        // Id di bawah 5 adalah token khusus.
        return ids.filter { it >= 5 }.joinToString("") { kosakata[it].removePrefix("##") } to peluang / maxOf(1, langkah)
    }

    private fun tensor(x: FloatArray, vararg bentuk: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), bentuk)

    private fun OrtSession.Result.ambil(nama: String) = get(nama).get() as OnnxTensor

    override fun close() {
        detektor.close()
        pengode.close()
        pengurai.close()
    }

    private companion object {
        const val SISI_DETEKTOR = 640
        const val SISI_HURUF = 224
        const val AMBANG = 0.3f
        // Teks di luar balon dengan skor rendah biasanya efek suara yang lalu dibaca ngawur.
        const val AMBANG_BEBAS = 0.4f
        const val AMBANG_KECIL = 0.2f
        const val MAKS_KECIL = 24
        const val KELAS_BEBAS = 2
        const val SISI_MIN = 10
        const val TEPI = 8
        const val CLS = 2
        const val SEP = 3
        const val MAKS_TOKEN = 100
    }
}

/** Ubin persegi dua pertiga sisi pendek layar, saling tumpang supaya tiap teks kecil utuh di salah satunya. */
internal fun ubin(lebar: Int, tinggi: Int): List<Kotak> {
    val sisi = minOf(lebar, tinggi) * 2 / 3
    fun posisi(n: Int): List<Int> {
        val banyak = ceil((n - sisi) / (sisi * 0.85f)).toInt() + 1
        return List(banyak) { if (banyak == 1) 0 else (it * (n - sisi).toFloat() / (banyak - 1)).roundToInt() }
    }
    return posisi(tinggi).flatMap { y -> posisi(lebar).map { x -> Kotak(x, y, x + sisi, y + sisi) } }
}

/** Potongan [k] diputar [derajat] berlawanan jarum jam; bidang kosongnya diisi warna tepi. Mengembalikan piksel, lebar, tinggi. */
internal fun putar(px: IntArray, lebar: Int, k: Kotak, derajat: Int): Triple<IntArray, Int, Int> {
    val c = cos(Math.toRadians(derajat.toDouble())).toFloat()
    val s = sin(Math.toRadians(derajat.toDouble())).toFloat()
    val w = k.lebar; val h = k.tinggi
    val lw = (abs(w * c) + abs(h * s)).roundToInt()
    val lh = (abs(w * s) + abs(h * c)).roundToInt()
    fun asal(x: Int, y: Int) = px[(k.atas + y) * lebar + k.kiri + x]
    val tepi = (0 until w).flatMap { listOf(asal(it, 0), asal(it, h - 1)) } + (0 until h).flatMap { listOf(asal(0, it), asal(w - 1, it)) }
    val latar = tepi.sortedBy { (it shr 16 and 255) * 3 + (it shr 8 and 255) * 6 + (it and 255) }[tepi.size / 2]
    val hasil = IntArray(lw * lh) { i ->
        val dx = i % lw + 0.5f - lw / 2f
        val dy = i / lw + 0.5f - lh / 2f
        val x = dx * c - dy * s + w / 2f - 0.5f
        val y = dx * s + dy * c + h / 2f - 0.5f
        if (x < -0.5f || y < -0.5f || x > w - 0.5f || y > h - 0.5f) latar else {
            val xx = x.coerceIn(0f, w - 1f); val yy = y.coerceIn(0f, h - 1f)
            val x0 = xx.toInt(); val y0 = yy.toInt()
            val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
            val fx = xx - x0; val fy = yy - y0
            var warna = 0xFF shl 24
            for (geser in 0..16 step 8) {
                fun n(a: Int, b: Int) = asal(a, b) shr geser and 255
                val v = (n(x0, y0) * (1 - fx) + n(x1, y0) * fx) * (1 - fy) + (n(x0, y1) * (1 - fx) + n(x1, y1) * fx) * fy
                warna = warna or (v.roundToInt() shl geser)
            }
            warna
        }
    }
    return Triple(hasil, lw, lh)
}

/**
 * Memutuskan bacaan teks di luar balon. [baca] menerima sudut putar, [potongan] dipanggil paling akhir.
 * Makin jauh diputar makin mudah model yakin pada karangannya, jadi ambangnya makin tinggi.
 */
internal fun bacaUlang(baca: (Int) -> Pair<String, Float>, potongan: () -> List<Pair<String, Float>>): Pair<String, Float>? {
    // Satu kana sendirian hampir selalu garis gambar yang dikira huruf; satu kanji masih bisa tulisan sungguhan.
    fun jepang(s: String) = bermakna(s) && s.any { it in 'ぁ'..'ヺ' || it in '㐀'..'鿿' } &&
        (s.count { it.isLetterOrDigit() } > 1 || s.any { it in '㐀'..'鿿' })
    val tegak = baca(0)
    if (tegak.second >= 0.9f && jepang(tegak.first)) return tegak
    // Yang tegaknya saja sangat ragu biasanya bukan tulisan; memutarnya hanya membuang waktu.
    if (tegak.second >= 0.5f) for ((sudut, ambang) in listOf(20 to 0.95f, 65 to 0.98f)) {
        val h = listOf(baca(sudut), baca(-sudut)).maxBy { it.second }
        if (h.second >= ambang && jepang(h.first)) return h
    }
    return potongan().firstOrNull { it.second >= 0.88f && onomatope(it.first) != null }
}

/** Kotak teks dan balon bicaranya, bila ada. */
data class Temuan(val kotak: Kotak, val wadah: Kotak?)

internal const val KELAS_BALON = 0

internal data class Deteksi(val kelas: Int, val skor: Float, val kotak: Kotak)

/**
 * Memotong [kotak] dari gambar lalu mengubahnya ke [sisi]x[sisi], format CHW bernilai 0..1.
 * Filternya segitiga dengan antialias seperti PIL, sama dengan praproses saat model dilatih.
 */
internal fun praproses(px: IntArray, lebar: Int, kotak: Kotak, sisi: Int, abu: Boolean): FloatArray {
    val datar = bobot(kotak.lebar, sisi)
    val tegak = bobot(kotak.tinggi, sisi)
    val antara = FloatArray(kotak.tinggi * sisi * 3)
    for (y in 0 until kotak.tinggi) {
        val awal = (kotak.atas + y) * lebar + kotak.kiri
        for (x in 0 until sisi) {
            val b = datar[x]
            var merah = 0f
            var hijau = 0f
            var biru = 0f
            for (i in b.w.indices) {
                val p = px[awal + b.mulai + i]
                merah += b.w[i] * (p shr 16 and 255)
                hijau += b.w[i] * (p shr 8 and 255)
                biru += b.w[i] * (p and 255)
            }
            if (abu) {
                merah = 0.299f * merah + 0.587f * hijau + 0.114f * biru
                hijau = merah
                biru = merah
            }
            val o = (y * sisi + x) * 3
            antara[o] = merah
            antara[o + 1] = hijau
            antara[o + 2] = biru
        }
    }
    val hasil = FloatArray(3 * sisi * sisi)
    for (c in 0..2) for (y in 0 until sisi) {
        val b = tegak[y]
        for (x in 0 until sisi) {
            var v = 0f
            for (i in b.w.indices) v += b.w[i] * antara[((b.mulai + i) * sisi + x) * 3 + c]
            hasil[(c * sisi + y) * sisi + x] = v / 255
        }
    }
    return hasil
}

private class Bobot(val mulai: Int, val w: FloatArray)

private fun bobot(asal: Int, jadi: Int): Array<Bobot> {
    val skala = asal.toFloat() / jadi
    val jari = maxOf(1f, skala)
    return Array(jadi) { i ->
        val pusat = (i + 0.5f) * skala
        val a = maxOf(0, (pusat - jari).toInt())
        val w = FloatArray(minOf(asal, ceil(pusat + jari).toInt()) - a) { maxOf(0f, 1 - abs(a + it + 0.5f - pusat) / jari) }
        val jumlah = w.sum()
        for (j in w.indices) w[j] /= jumlah
        Bobot(a, w)
    }
}

private fun luas(k: Kotak) = maxOf(0, k.lebar).toFloat() * maxOf(0, k.tinggi)

private fun dobel(a: Kotak, b: Kotak): Boolean {
    val irisan = luas(Kotak(maxOf(a.kiri, b.kiri), maxOf(a.atas, b.atas), minOf(a.kanan, b.kanan), minOf(a.bawah, b.bawah)))
    // IoU > 0,5, atau yang kecil hampir seluruhnya di dalam yang besar.
    return irisan > 0.5f * (luas(a) + luas(b) - irisan) || irisan > 0.8f * minOf(luas(a), luas(b))
}

/** NMS: balon dan teks disaring sendiri-sendiri, kedua kelas teks dianggap satu. */
internal fun saring(semua: List<Deteksi>): List<Deteksi> {
    val hasil = mutableListOf<Deteksi>()
    for (d in semua.sortedByDescending { it.skor }) {
        if (hasil.none { (it.kelas == KELAS_BALON) == (d.kelas == KELAS_BALON) && dobel(it.kotak, d.kotak) }) hasil += d
    }
    return hasil
}

private fun rangkum(a: Kotak, b: Kotak) =
    Kotak(minOf(a.kiri, b.kiri), minOf(a.atas, b.atas), maxOf(a.kanan, b.kanan), maxOf(a.bawah, b.bawah))

/** Teks yang pusatnya ada di balon yang sama menjadi satu. */
internal fun gabungBalon(teks: List<Kotak>, balon: List<Kotak>): List<Temuan> =
    teks.groupBy { t ->
        val x = (t.kiri + t.kanan) / 2
        val y = (t.atas + t.bawah) / 2
        balon.filter { x in it.kiri until it.kanan && y in it.atas until it.bawah }.minByOrNull(::luas) ?: t
    }.map { (kunci, isi) ->
        val kotak = isi.reduce(::rangkum)
        Temuan(kotak, if (kunci in balon) rangkum(kunci, kotak) else null)
    }

/** Urutan baca manga: belah per baris (atas dulu), kalau tidak bisa per kolom (kanan dulu), lalu ulangi. */
internal fun <T> urutkan(isi: List<T>, kotak: (T) -> Kotak): List<T> {
    if (isi.size < 2) return isi
    val (a, b) = belah(isi, { kotak(it).atas }, { kotak(it).bawah })
        ?: belah(isi, { -kotak(it).kanan }, { -kotak(it).kiri })
        ?: return isi.sortedBy { kotak(it).atas - kotak(it).kanan }
    return urutkan(a, kotak) + urutkan(b, kotak)
}

private fun <T> belah(isi: List<T>, awal: (T) -> Int, akhir: (T) -> Int): Pair<List<T>, List<T>>? {
    // Tumpang tindih sampai 10% masih dianggap terpisah.
    fun longgar(t: T) = (akhir(t) - awal(t)) / 10
    val urut = isi.sortedBy { awal(it) + longgar(it) }
    var ujung = Int.MIN_VALUE
    for (i in 1 until urut.size) {
        ujung = maxOf(ujung, akhir(urut[i - 1]) - longgar(urut[i - 1]))
        if (awal(urut[i]) + longgar(urut[i]) >= ujung) return urut.take(i) to urut.drop(i)
    }
    return null
}

/** Pascaproses manga-ocr: tanpa spasi, titik diseragamkan, ASCII dan katakana dijadikan lebar standar Jepang. */
internal fun rapikan(s: String): String {
    val titik = s.filterNot { it.isWhitespace() }.replace("…", "...")
        .replace(Regex("[・.]{2,}")) { ".".repeat(it.value.length) }
    val kana = Regex("[｡-ﾟ]+").replace(titik) { Normalizer.normalize(it.value, Normalizer.Form.NFKC) }
    return String(CharArray(kana.length) { i -> kana[i].let { if (it in '!'..'~') it + 0xFEE0 else it } })
}

internal fun bermakna(s: String) = s.any { it.isLetterOrDigit() && it != 'ー' }

/**
 * Model kadang berputar mengulang potongan yang sama. Kalau ekornya berulang sepanjang 16 token atau lebih,
 * kembalikan banyaknya token yang dibuang (disisakan tiga ulangan), selain itu 0.
 */
internal fun ulangan(ids: List<Int>): Int {
    for (p in 1..8) {
        var sama = 0
        while (sama + p < ids.size && ids[ids.lastIndex - sama] == ids[ids.lastIndex - sama - p]) sama++
        if (sama + p >= 16 && sama >= 3 * p) return sama + p - 3 * p
    }
    return 0
}
