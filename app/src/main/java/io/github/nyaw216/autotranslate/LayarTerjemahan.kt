package io.github.nyaw216.autotranslate

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.withTranslation
import io.github.nyaw216.autotranslate.baca.Kotak
import io.github.nyaw216.autotranslate.baca.Potong
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Gambar layar yang dibekukan, terjemahan di atas teks aslinya, dan bilah kendali di jangkauan jempol. */
@SuppressLint("ViewConstructor")
class LayarTerjemahan(ctx: Context, private val gantiTujuan: () -> Unit, private val tutup: () -> Unit) : FrameLayout(ctx) {
    /** [balon] adalah tambalan seukuran bubble, null untuk teks biasa. */
    class Alas(val warna: Warna, val balon: Bitmap?)

    private class Tambalan(val potong: Potong, val alasnya: Alas) {
        val warna get() = alasnya.warna
        var teks: String? = null
        var susunan: StaticLayout? = null
        var bidang = RectF()
        var alas = RectF()
    }

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private var gambar: Bitmap? = null
    private val tambalan = mutableListOf<Tambalan>()
    private var asli = false
    private val letak = IntArray(2)
    private val cat = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sinar = Paint()
    private var sapuan: ValueAnimator? = null
    // Semua keadaan ditulis di atas `init`, yang sudah memanggil kosongkan().
    private val lafal = Lafal(ctx)
    private var tujuan = Tujuan.INDONESIA
    private var rinci = false // kartunya berisi satu terjemahan, bukan pesan
    private var mulaiX = 0f
    private var mulaiY = 0f

    private val status = tulisan(14f, 0xFFFFFFFF.toInt()).apply { setPadding(px(20), 0, px(4), 0) }
    private val tombolAsli = tulisan(14f, ctx.getColor(R.color.kuning), tebal = true).apply {
        text = LIHAT_ASLI
        gravity = Gravity.CENTER
        minHeight = px(48)
        setPadding(px(16), 0, px(12), 0)
        setOnClickListener { asli = !asli; text = if (asli) "Lihat terjemahan" else LIHAT_ASLI; tutupKartu(); tepikanBilah(); this@LayarTerjemahan.invalidate() }
    }
    private val tombolTujuan = tulisan(14f, ctx.getColor(R.color.kuning), tebal = true).apply {
        gravity = Gravity.CENTER
        minHeight = px(48)
        setPadding(px(12), 0, px(12), 0)
        setOnClickListener { gantiTujuan() }
    }
    private val bilah = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = alas(28f)
        elevation = 6 * dp
        minimumHeight = px(56)
        setPadding(px(4), 0, px(4), 0)
        isClickable = true
        addView(status)
        addView(tombolAsli)
        addView(tombolTujuan)
        addView(ImageButton(ctx).apply {
            setImageResource(R.drawable.ic_tutup)
            background = null
            contentDescription = "Tutup terjemahan"
            setOnClickListener { tutup() }
        }, LinearLayout.LayoutParams(px(48), px(48)))
    }
    private val isiKartu = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(18), px(20), px(8)) }
    private val kartu = ScrollView(ctx).apply {
        background = alas(20f)
        elevation = 6 * dp
        isClickable = true
        addView(isiKartu)
    }

    init {
        setWillNotDraw(false)
        val bawah = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        addView(bilah, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, bawah))
        addView(kartu, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, bawah))
        setOnApplyWindowInsetsListener { _, i ->
            val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val dasar = s.bottom + px(16)
            (bilah.layoutParams as LayoutParams).setMargins(px(16), 0, px(16), dasar)
            (kartu.layoutParams as LayoutParams).setMargins(px(12), s.top + px(64), px(12), dasar + px(56 + 12))
            requestLayout()
            i
        }
        kosongkan()
    }

    fun kosongkan() {
        gambar = null
        tambalan.clear()
        asli = false
        tombolAsli.text = LIHAT_ASLI
        contentDescription = null
        tutupKartu()
        status(null)
        bilah.translationX = 0f
        sapu(false)
        invalidate()
    }

    /** Menampilkan gambar layar apa adanya, lalu garis menyapu tanda sedang dibaca. */
    fun tampilkan(b: Bitmap, ke: Tujuan) {
        gambar = b
        tujuan = ke
        status("Membaca layar…")
        sapu(true)
        invalidate()
    }

    /** Mengembalikan indeks potongan pertama. */
    fun tambah(p: List<Potong>, alas: List<Alas>): Int {
        val awal = tambalan.size
        tambalan += p.zip(alas) { a, b -> Tambalan(a, b) }
        return awal
    }

    /** Null mengembalikan teks aslinya. */
    fun isi(i: Int, teks: String?) {
        val t = tambalan.getOrNull(i) ?: return
        sapu(false)
        t.teks = teks
        if (teks != null) susun(t)
        contentDescription = tambalan.mapNotNull { it.teks }.joinToString("\n")
        invalidate()
    }

    fun status(teks: String?) {
        status.text = teks
        status.visibility = if (teks == null) GONE else VISIBLE
        tombolAsli.visibility = if (tambalan.any { it.teks != null }) VISIBLE else GONE
        tombolTujuan.text = "Ke ${tujuan.lain.nama}"
        tombolTujuan.visibility = if (teks == null) tombolAsli.visibility else GONE
    }

    fun berhentiMembaca() = sapu(false)

    /** Setelah semuanya tampil, bilahnya menepi bila di tengah ia menutupi terjemahan. */
    fun tepikanBilah() { bilah.postDelayed(tepikan, 50) } // lebarnya baru pasti sesudah tata letak berikutnya

    private val tepikan = Runnable {
        val tepi = (width - bilah.width) / 2 - px(16)
        if (gambar == null || tepi <= 0) return@Runnable
        getLocationOnScreen(letak)
        val kini = Kotak(letak[0] + bilah.left, letak[1] + bilah.top, letak[0] + bilah.right, letak[1] + bilah.bottom)
        val isi = tambalan.filter { it.teks != null }.map { it.alas.run { Kotak(left.toInt(), top.toInt(), right.toInt(), bottom.toInt()) } }
        bilah.animate().translationX(geserBilah(kini, isi, listOf(0, tepi, -tepi)).toFloat()).setDuration(180)
    }

    /** Kartu pesan: apa yang terjadi, dan satu langkah berikutnya bila ada. */
    fun pesan(judul: String, isi: String, tombol: String? = null, aksi: () -> Unit = {}) {
        sapu(false)
        status(null)
        rinci = false
        isiKartu.removeAllViews()
        isiKartu.addView(tulisan(18f, 0xFFFFFFFF.toInt(), tebal = true).apply { text = judul })
        isiKartu.addView(tulisan(15f, 0xCCFFFFFF.toInt()).apply { text = isi; setPadding(0, px(6), 0, px(10)) })
        if (tombol != null) isiKartu.addView(tautan(tombol) { aksi() })
        kartu.visibility = VISIBLE
        kartu.announceForAccessibility("$judul. $isi")
    }

    private fun rincian(t: Tambalan) {
        val teks = t.teks ?: return
        rinci = true
        isiKartu.removeAllViews()
        isiKartu.addView(tulisan(20f, 0xFFFFFFFF.toInt()).apply { text = teks; setTextIsSelectable(false); setLineSpacing(0f, 1.15f) })
        isiKartu.addView(tulisan(14f, 0xB3FFFFFF.toInt()).apply { text = t.potong.blok.teks; setPadding(0, px(10), 0, px(6)) })
        isiKartu.addView(LinearLayout(context).apply {
            addView(tautan("Salin") {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Terjemahan", teks))
                (it as TextView).text = "Tersalin"
            }.apply { minWidth = px(48); setPadding(0, 0, px(24), 0) })
            addView(tautan("Dengarkan aslinya") { lafal.ucapkan(t.potong.blok.teks, t.potong.bahasa) })
        })
        kartu.scrollTo(0, 0)
        kartu.visibility = VISIBLE
    }

    /** Benar bila tadinya ada kartu yang terbuka di atas terjemahan. */
    fun tutupKartu(): Boolean = (kartu.visibility == VISIBLE && rinci).also { kartu.visibility = GONE; lafal.tutup() }

    @SuppressLint("ClickableViewAccessibility") // isi seluruh terjemahan ada di contentDescription
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { mulaiX = e.x; mulaiY = e.y }
        // Menggulir berarti user mau lanjut membaca, jadi tidak perlu Back dulu.
        if (e.actionMasked == MotionEvent.ACTION_MOVE && hypot(e.x - mulaiX, e.y - mulaiY) > 64 * dp) { mulaiY = Float.NaN; tutup() }
        if (e.actionMasked == MotionEvent.ACTION_UP && gambar != null && !mulaiY.isNaN()) {
            val x = e.x + letak[0]; val y = e.y + letak[1]
            val kena = tambalan.lastOrNull { it.teks != null && it.alas.contains(x, y) }
            if (kena != null) rincian(kena) else if (kartu.visibility == VISIBLE && !rinci) tutup() else tutupKartu()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val b = gambar ?: return
        getLocationOnScreen(letak)
        canvas.withTranslation(-letak[0].toFloat(), -letak[1].toFloat()) {
            drawBitmap(b, 0f, 0f, null)
            if (!asli) for (t in tambalan) {
                if (t.susunan == null) continue
                val balon = t.alasnya.balon
                if (balon != null) {
                    val w = t.potong.blok.wadah!!
                    drawBitmap(balon, w.kiri.toFloat(), w.atas.toFloat(), null)
                } else {
                    cat.color = if (t.potong.jadi != null) LABEL else t.warna.latar
                    drawRoundRect(t.alas, 4 * dp, 4 * dp, cat)
                }
            }
            // Semua alas dulu baru tulisannya, supaya alas tidak menutupi tulisan di sebelahnya.
            if (!asli) for (t in tambalan) t.susunan?.let { s ->
                withTranslation(t.bidang.left, t.bidang.top) {
                    if (t.alasnya.balon != null) { // garis luar sewarna balon, supaya kata yang menyentuh tepi balon tetap terbaca
                        s.paint.apply { style = Paint.Style.STROKE; strokeWidth = textSize / 4; strokeJoin = Paint.Join.ROUND; color = t.warna.latar }
                        s.draw(this)
                        s.paint.apply { style = Paint.Style.FILL; color = t.warna.tinta }
                    }
                    s.draw(this)
                }
            }
            (sapuan?.animatedValue as? Float)?.let { f ->
                val y = f * b.height
                withTranslation(0f, y) { drawRect(0f, -120 * dp, b.width.toFloat(), 0f, sinar) }
            }
        }
    }

    private fun sapu(jalan: Boolean) {
        sapuan?.cancel()
        sapuan = if (!jalan || !ValueAnimator.areAnimatorsEnabled()) null else ValueAnimator.ofFloat(0f, 1.05f).setDuration(1100).apply {
            val k = context.getColor(R.color.kuning)
            sinar.shader = LinearGradient(0f, -120 * dp, 0f, 0f, k and 0x00FFFFFF, (k and 0x00FFFFFF) or 0x66000000, Shader.TileMode.CLAMP)
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { invalidate() }
            start()
        }
        invalidate()
    }

    /** Mencari ukuran huruf terbesar yang muat, tidak melebihi ukuran aslinya. */
    private fun susun(t: Tambalan) {
        val blok = t.potong.blok
        val teks = t.teks!!
        val lebarLayar = gambar!!.width
        if (t.potong.jadi != null) return susunLabel(t, teks, lebarLayar)
        // Teks tegak di luar bubble juga diperlakukan sebagai ruang yang harus diisi, bukan sebagai baris.
        val wadah = blok.wadah ?: blok.kotak.takeIf { blok.tinggiBaris == 0 }
        val bubble = wadah != null
        val ruang = when {
            wadah != null -> if (blok.wadah == null) wadah else wadah.let { it.copy(kiri = it.kiri + it.lebar / 10, kanan = it.kanan - it.lebar / 10, atas = it.atas + it.tinggi / 10, bawah = it.bawah - it.tinggi / 10) }
            blok.tinggi() <= 1.6 * blok.tinggiBaris -> ruangBebas(blok.kotak, tambalan.map { it.potong.blok.kotak }, lebarLayar, px(8))
            else -> blok.kotak.copy(kanan = min(blok.kotak.kanan + blok.tinggiBaris, lebarLayar - px(8)))
        }
        val besar = if (bubble) 20 * sp else blok.tinggiBaris * 1.05f
        val kecil = min(besar, if (bubble) 7 * sp else max(10 * sp, besar * 0.7f))
        val tinggi = if (bubble) ruang.tinggi.toFloat() else blok.kotak.tinggi * 1.12f
        val huruf = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = t.warna.tinta
            typeface = if (bubble) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
            textLocale = Locale.forLanguageTag(tujuan.kode)
        }
        // Teks satu baris melebar ke kanan dulu; ke kiri hanya bila kanannya tidak cukup.
        var ukuran = besar
        var s: StaticLayout
        while (true) {
            huruf.textSize = ukuran
            val utuh = Layout.getDesiredWidth(teks, huruf)
            val lebar = min(utuh + 1, ruang.lebar.toFloat()).toInt().coerceAtLeast(px(16))
            val kataTerpanjang = teks.split(' ').maxOf { huruf.measureText(it) }
            s = StaticLayout.Builder.obtain(teks, 0, teks.length, huruf, if (bubble) ruang.lebar else lebar)
                .setAlignment(if (bubble) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                .setIncludePad(false)
                .build()
            if (ukuran <= kecil || (s.height <= tinggi && kataTerpanjang <= s.width)) break
            ukuran = max(kecil, ukuran - max(1f, ukuran * 0.05f))
        }
        val k = blok.kotak
        val kiri = if (bubble) ruang.kiri.toFloat() else min(k.kiri.toFloat(), ruang.kanan - s.width.toFloat()).coerceAtLeast(ruang.kiri.toFloat())
        val atas = if (bubble) ruang.atas + (ruang.tinggi - s.height) / 2f
        else if (s.height < k.tinggi) k.atas + (k.tinggi - s.height) / 2f else k.atas.toFloat()
        t.susunan = s
        t.bidang = RectF(kiri, atas, kiri + s.width, atas + s.height)
        val lega = 3 * dp
        t.alas = RectF(k.kiri - lega, k.atas - lega, k.kanan + lega, k.bawah + lega)
        if (!bubble) t.alas.union(RectF(t.bidang).apply { inset(-lega, -lega) }) // di dalam bubble latarnya sudah rata
    }

    /** Efek suara: label kecil di dekat bunyinya, gambarnya tidak dihapus. */
    private fun susunLabel(t: Tambalan, teks: String, lebarLayar: Int) {
        val huruf = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
            textSize = 11 * sp
        }
        val lebar = min(Layout.getDesiredWidth(teks, huruf).toInt() + 1, px(160))
        val s = StaticLayout.Builder.obtain(teks, 0, teks.length, huruf, lebar).setIncludePad(false).build()
        val lega = px(5)
        val halangan = tambalan.filter { it !== t }.flatMap {
            listOfNotNull(it.potong.blok.wadah ?: it.potong.blok.kotak, it.alas.takeIf { a -> it.potong.jadi != null && !a.isEmpty }?.let { a -> Kotak(a.left.toInt(), a.top.toInt(), a.right.toInt(), a.bottom.toInt()) })
        }
        val l = tempatLabel(t.potong.blok.kotak, s.width + 2 * lega, s.height + lega, halangan, lebarLayar, gambar!!.height)
        t.susunan = s
        t.alas = RectF(l.kiri.toFloat(), l.atas.toFloat(), l.kanan.toFloat(), l.bawah.toFloat())
        t.bidang = RectF(t.alas).apply { inset(lega.toFloat(), lega / 2f) }
    }

    private fun io.github.nyaw216.autotranslate.baca.BlokTeks.tinggi() = kotak.tinggi

    private fun px(n: Int) = (n * dp).toInt()
    private fun alas(sudut: Float) = GradientDrawable().apply { setColor(context.getColor(R.color.tinta)); cornerRadius = sudut * dp; setStroke(px(1), 0x33FFFFFF) }
    private fun tulisan(ukuran: Float, warna: Int, tebal: Boolean = false) = TextView(context).apply {
        textSize = ukuran
        setTextColor(warna)
        if (tebal) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun tautan(teks: String, aksi: (View) -> Unit) = tulisan(15f, context.getColor(R.color.kuning), tebal = true).apply {
        text = teks
        gravity = Gravity.CENTER_VERTICAL
        minHeight = px(48)
        isClickable = true
        setOnClickListener(aksi)
    }

    private companion object {
        const val LIHAT_ASLI = "Lihat asli"
        const val LABEL = 0xE617181D.toInt()
    }
}
