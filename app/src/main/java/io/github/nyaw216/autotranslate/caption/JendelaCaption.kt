package io.github.nyaw216.autotranslate.caption

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import io.github.nyaw216.autotranslate.GELEMBUNG
import io.github.nyaw216.autotranslate.R
import io.github.nyaw216.autotranslate.SISI_GELEMBUNG
import io.github.nyaw216.autotranslate.atasGelembung
import io.github.nyaw216.autotranslate.hindariGelembung
import io.github.nyaw216.autotranslate.setelan
import io.github.nyaw216.autotranslate.tepiSistem
import io.github.nyaw216.autotranslate.tujuan
import kotlin.math.abs
import kotlin.math.min

/** Subtitle melayang. Geser ke atas atau bawah untuk memindahkan, ketuk untuk memunculkan tombolnya. */
class JendelaCaption(private val ctx: Context, berhenti: () -> Unit) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val setelan = ctx.setelan()
    private val dp = ctx.resources.displayMetrics.density
    private var tinggi = setelan.getFloat(TINGGI, 0.12f)
    private var ukuran = setelan.getInt(UKURAN, 1)
    private var denganAsli = setelan.getBoolean(ASLI, false)
    private var terpasang = false
    private var baris = 3

    private val berjalan = TeksBerjalan()
    private val asli = tulisan(ctx.getColor(R.color.kuning)).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.START; gravity = Gravity.START }
    private val kini = tulisan(0xFFFFFFFF.toInt())
    private val kotak = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = alas(0xF216181D.toInt(), 14f)
        setPadding(px(16), px(10), px(16), px(12))
        addView(asli, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); addView(kini, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }
    private val tombolAsli = tombol("") { denganAsli = !denganAsli; setelan.edit { putBoolean(ASLI, denganAsli) }; terapkan() }
    private val tombolTujuan = tombol("") { ctx.tujuan = ctx.tujuan.lain; terapkan() }
    private val kendali = LinearLayout(ctx).apply {
        background = alas(0xFF16181D.toInt(), 24f)
        visibility = View.GONE
        addView(tombol("Huruf") { ukuran = (ukuran + 1) % HURUF.size; setelan.edit { putInt(UKURAN, ukuran) }; terapkan() })
        addView(tombolAsli)
        addView(tombolTujuan)
        addView(tombol("Matikan") { berhenti() })
    }

    @SuppressLint("ClickableViewAccessibility") // ketukan diteruskan ke performClick
    private val isi = object : LinearLayout(ctx) {
        private val geser = ViewConfiguration.get(ctx).scaledTouchSlop
        private var awalY = 0f; private var dari = 0; private var diseret = false

        override fun performClick(): Boolean {
            super.performClick()
            terapkan() // bahasanya bisa sudah diganti dari tempat lain
            kendali.visibility = if (kendali.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            sesuaikan()
            return true
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { awalY = e.rawY; dari = posisi.y; diseret = false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - awalY
                    if (abs(dy) > geser) diseret = true
                    if (diseret) {
                        val bawah = wm.tepiSistem().second
                        posisi.y = (dari - dy).toInt().coerceIn(bawah, (wm.currentWindowMetrics.bounds.height() - height).coerceAtLeast(bawah))
                        wm.updateViewLayout(this, posisi)
                    }
                }
                MotionEvent.ACTION_UP -> if (!diseret) performClick() else {
                    tinggi = posisi.y / wm.currentWindowMetrics.bounds.height().toFloat()
                    setelan.edit { putFloat(TINGGI, tinggi) }
                }
            }
            return true
        }
    }.apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        contentDescription = "Caption. Ketuk untuk pengaturan."
        addView(kendali, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = px(8) })
        addView(kotak, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    private val posisi = LayoutParams(
        0, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        // Tanpa ini, setiap baris baru membuat captionnya meluncur, dan sesaat jatuh ke luar layar.
        if (Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
    }

    init { terapkan(); kini.viewTreeObserver.addOnPreDrawListener(::gulirkan) }

    private val gelembungPindah = SharedPreferences.OnSharedPreferenceChangeListener { _, kunci -> if (kunci == GELEMBUNG || kunci == "tinggi") letakkan() }

    fun pasang() { letakkan(); wm.addView(isi, posisi); terpasang = true; setelan.registerOnSharedPreferenceChangeListener(gelembungPindah) }
    fun lepas() { setelan.unregisterOnSharedPreferenceChangeListener(gelembungPindah); isi.removeCallbacks(ketik); isi.removeCallbacks(hilang); if (terpasang) wm.removeView(isi); terpasang = false }

    /** Dipanggil juga saat layar diputar. */
    fun letakkan() {
        val b = wm.currentWindowMetrics.bounds
        posisi.width = min(b.width() - px(24), px(600))
        baris = if (b.width() > b.height()) 2 else 3 // di layar mendatar videonya jangan sampai tertutup
        kini.maxLines = baris
        posisi.y = (tinggi * b.height()).toInt().coerceAtLeast(wm.tepiSistem().second)
        val sisi = px(SISI_GELEMBUNG)
        // Di layar mendatar captionnya di tengah, jauh dari gelembung.
        if (setelan.getBoolean(GELEMBUNG, true) && (b.width() - posisi.width) / 2 < sisi) posisi.y = hindariGelembung(posisi.y, b.height(), wm.atasGelembung(setelan, sisi), sisi)
        susunKendali()
        if (terpasang) wm.updateViewLayout(isi, posisi)
    }

    /** Pesan keadaan, misalnya sedang menyiapkan. Null menyembunyikan kotaknya. */
    fun pesan(teks: String?, sebentar: Boolean = false) {
        isi.removeCallbacks(ketik)
        isi.removeCallbacks(hilang)
        berjalan.kosongkan()
        asli.visibility = View.GONE
        kini.gravity = Gravity.CENTER
        kini.text = teks
        kini.alpha = 0.8f
        kotak.visibility = if (teks == null) View.GONE else View.VISIBLE
        sesuaikan()
        if (sebentar) isi.postDelayed(hilang, TAHAN_MS)
    }

    /** [jadi] adalah terjemahan satu ucapan sejauh ini. Kata yang sudah tampil tidak pernah berubah. */
    fun tampilkan(teksAsli: String, jadi: String, selesai: Boolean) {
        asli.text = teksAsli
        if (selesai) berjalan.selesai(jadi) else berjalan.tulis(jadi)
        if (berjalan.tertinggal <= 0) return // pesan sebelumnya tetap tampil sampai ada yang bisa dibaca
        isi.removeCallbacks(hilang)
        isi.removeCallbacks(ketik)
        isi.post(ketik)
    }

    private var jatah = 0f
    private val hilang = Runnable { pesan(null) }

    /** Mengeluarkan kata dengan kecepatan baca. Kalau tertinggal banyak, kecepatannya naik sedikit demi sedikit. */
    private val ketik = object : Runnable {
        override fun run() {
            jatah += maxOf(HURUF_PER_DETIK, berjalan.tertinggal / 4f) * KETIK_MS / 1000
            var pakai = berjalan.maju(jatah.toInt())
            while (pakai > 0) { jatah -= pakai; pakai = berjalan.maju(jatah.toInt()) }
            if (berjalan.teks.isNotEmpty()) {
                asli.visibility = if (denganAsli) View.VISIBLE else View.GONE
                kini.gravity = Gravity.START
                kini.text = bertingkat(berjalan.teks)
                kini.alpha = 1f
                kotak.visibility = View.VISIBLE
                sesuaikan()
            }
            if (berjalan.tertinggal > 0) isi.postDelayed(this, KETIK_MS) else { jatah = 0f; isi.postDelayed(hilang, TAHAN_MS) }
        }
    }

    /** Kalimat sebelumnya diredupkan, supaya kalimat yang sedang diucapkan langsung ketemu. */
    private fun bertingkat(teks: String): CharSequence {
        val awalKini = teks.lastIndexOf('\n') + 1
        return if (awalKini == 0) teks else SpannableString(teks).apply { setSpan(ForegroundColorSpan(0xFFA9ACB3.toInt()), 0, awalKini, 0) }
    }

    /** Yang terlihat selalu [baris] baris terakhir. Dibuang per baris utuh, supaya kata yang tersisa tidak berpindah tempat. */
    private fun gulirkan(): Boolean {
        val l = kini.layout ?: return true
        if (berjalan.teks.isEmpty() || l.lineCount <= baris) return true
        berjalan.gulir(l.getLineStart(l.lineCount - baris))
        kini.text = bertingkat(berjalan.teks)
        return false // bingkai yang belum digulir tidak perlu digambar
    }

    /** Jendela yang kosong harus benar-benar hilang. Kalau hanya bening, ia menahan sentuhan ke aplikasi di bawahnya. */
    private fun sesuaikan() {
        isi.visibility = if (kotak.visibility == View.GONE && kendali.visibility == View.GONE) View.GONE else View.VISIBLE
    }

    private fun terapkan() {
        kini.textSize = HURUF[ukuran]
        asli.textSize = HURUF[ukuran] * 0.8f
        tombolAsli.text = if (denganAsli) "Teks asli ✓" else "Teks asli"
        tombolAsli.contentDescription = if (denganAsli) "Sembunyikan teks asli" else "Tampilkan teks asli"
        tombolTujuan.text = "Ke ${ctx.tujuan.lain.nama}"
        if (!denganAsli) asli.visibility = View.GONE
        susunKendali()
    }

    /** Di layar sempit atau huruf besar, tombolnya ditumpuk supaya tidak ada yang terpotong. */
    private fun susunKendali() {
        kendali.orientation = LinearLayout.HORIZONTAL
        kendali.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        if (kendali.measuredWidth > posisi.width) kendali.orientation = LinearLayout.VERTICAL
    }

    private fun px(n: Int) = (n * dp).toInt()
    private fun alas(warna: Int, sudut: Float) = GradientDrawable().apply { setColor(warna); cornerRadius = sudut * dp }
    private fun tulisan(warna: Int) = TextView(ctx).apply {
        setTextColor(warna)
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.1f)
    }
    private fun tombol(teks: String, aksi: () -> Unit) = TextView(ctx).apply {
        text = teks
        textSize = 14f
        setTextColor(ctx.getColor(R.color.kuning))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        minHeight = px(48)
        setPadding(px(12), 0, px(12), 0)
        setOnClickListener { aksi() }
    }

    private companion object {
        const val HURUF_PER_DETIK = 26f
        const val KETIK_MS = 60L
        const val TAHAN_MS = 5_000L
        val HURUF = floatArrayOf(16f, 19f, 24f)
        const val TINGGI = "captionTinggi"
        const val UKURAN = "captionUkuran"
        const val ASLI = "captionAsli"
    }
}
