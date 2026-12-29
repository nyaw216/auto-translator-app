package io.github.nyaw216.autotranslate

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.DecelerateInterpolator
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import kotlin.math.hypot
import kotlin.math.roundToInt

const val SISI_GELEMBUNG = 60 // dp

/** Tombol melayang di atas aplikasi lain. Ketuk untuk menerjemahkan layar, tahan untuk caption, seret ke bawah untuk menyembunyikan. */
class Gelembung(ctx: Context, ketuk: () -> Unit, tahan: () -> Unit, sembunyikan: () -> Unit) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val setelan = ctx.setelan()
    private val dp = ctx.resources.displayMetrics.density
    private val sisi = (SISI_GELEMBUNG * dp).toInt()
    private val target = Bulatan(ctx, R.drawable.ic_tutup, 0.5f)
    private val posisiTarget = parameter(LayoutParams.FLAG_NOT_TOUCHABLE).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        y = (72 * dp).toInt()
    }
    private val posisi = parameter(0).apply { gravity = Gravity.TOP or Gravity.START }
    private val tombol = Tombol(ctx, ketuk, tahan, sembunyikan)
    private var terpasang = false

    /** Cincin kuning menandai caption sedang menyala. */
    var caption = false
        set(ya) { field = ya; tombol.segarkan() }

    fun tampil() {
        if (!terpasang) { letakkan(); wm.addView(tombol, posisi); terpasang = true }
        tombol.visibility = View.VISIBLE
        tombol.alpha = 1f
    }

    /** Tidak terlihat, tetapi jendelanya tetap ada. [lalu] dipanggil setelah beningnya benar-benar sampai ke layar, atau paling lama 0,3 detik kemudian. */
    fun beningkan(lalu: () -> Unit) {
        val sekali = object : Runnable { var sudah = false; override fun run() { if (!sudah) { sudah = true; lalu() } } }
        tombol.viewTreeObserver.registerFrameCommitCallback { tombol.postDelayed(sekali, 34) }
        tombol.alpha = 0f
        tombol.invalidate()
        tombol.postDelayed(sekali, 300)
    }

    fun sembunyi() { tombol.visibility = View.INVISIBLE }

    fun lepas() { if (terpasang) wm.removeView(tombol); terpasang = false }

    /** Dipanggil juga saat layar diputar. */
    fun letakkan() {
        val b = wm.currentWindowMetrics.bounds
        posisi.x = if (setelan.getBoolean("kanan", true)) b.width() - sisi else 0
        posisi.y = wm.atasGelembung(setelan, sisi)
        if (terpasang) wm.updateViewLayout(tombol, posisi)
    }

    private fun parameter(tambahan: Int) = LayoutParams(
        sisi, sisi, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_LAYOUT_IN_SCREEN or tambahan,
        PixelFormat.TRANSLUCENT,
    )

    private open class Bulatan(ctx: Context, ikon: Int, private val isi: Float) : View(ctx) {
        private val gambar = ctx.getDrawable(ikon)!!
        private val cat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ctx.getColor(R.color.tinta) }
        protected val tepi = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40FFFFFF; style = Paint.Style.STROKE; strokeWidth = resources.displayMetrics.density }

        override fun onDraw(canvas: Canvas) {
            val r = width * 0.4f
            canvas.drawCircle(width / 2f, height / 2f, r, cat)
            canvas.drawCircle(width / 2f, height / 2f, r, tepi) // tetap terlihat di atas latar gelap
            val s = (r * isi).toInt()
            gambar.setBounds(width / 2 - s, height / 2 - s, width / 2 + s, height / 2 + s)
            gambar.draw(canvas)
        }
    }

    private inner class Tombol(ctx: Context, private val ketuk: () -> Unit, private val tahan: () -> Unit, private val sembunyikan: () -> Unit) :
        Bulatan(ctx, R.drawable.ic_gelembung, 0.74f) {
        private val geser = ViewConfiguration.get(ctx).scaledTouchSlop
        private var awalX = 0f; private var awalY = 0f; private var dariX = 0; private var dariY = 0
        private var diseret = false
        private var diTarget = false
        private var ditahan = false
        private val tungguTahan = Runnable { ditahan = true; performLongClick() }

        init { contentDescription = "Terjemahkan layar"; segarkan() }

        fun segarkan() {
            tepi.color = if (caption) context.getColor(R.color.kuning) else 0x40FFFFFF
            tepi.strokeWidth = (if (caption) 3 else 1) * dp
            stateDescription = if (caption) "Caption menyala" else null
            ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_LONG_CLICK, if (caption) "Matikan caption" else "Nyalakan caption") { _, _ -> performLongClick() }
            invalidate()
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
        }

        override fun performClick(): Boolean {
            super.performClick()
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            ketuk()
            return true
        }

        override fun performLongClick(): Boolean {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            tahan()
            return true
        }

        @SuppressLint("ClickableViewAccessibility") // performClick dipanggil di ACTION_UP
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    awalX = e.rawX; awalY = e.rawY; dariX = posisi.x; dariY = posisi.y; diseret = false; ditahan = false
                    postDelayed(tungguTahan, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - awalX; val dy = e.rawY - awalY
                    if (!diseret && !ditahan && hypot(dx, dy) > geser) { diseret = true; removeCallbacks(tungguTahan); wm.addView(target, posisiTarget) }
                    if (diseret) {
                        posisi.x = dariX + dx.roundToInt(); posisi.y = dariY + dy.roundToInt()
                        wm.updateViewLayout(this, posisi)
                        periksaTarget()
                    }
                }
                MotionEvent.ACTION_UP -> { removeCallbacks(tungguTahan); if (diseret) selesaiSeret() else if (!ditahan) performClick() }
                MotionEvent.ACTION_CANCEL -> { removeCallbacks(tungguTahan); if (diseret) selesaiSeret() }
            }
            return true
        }

        private fun periksaTarget() {
            val b = wm.currentWindowMetrics.bounds
            val jarak = hypot(posisi.x + sisi / 2f - b.width() / 2f, posisi.y + sisi / 2f - (b.height() - posisiTarget.y - sisi / 2f))
            val kena = jarak < sisi
            if (kena != diTarget) {
                diTarget = kena
                target.animate().scaleX(if (kena) 1.2f else 1f).scaleY(if (kena) 1.2f else 1f).setDuration(120)
                if (kena) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }

        private fun selesaiSeret() {
            wm.removeView(target)
            if (diTarget) { diTarget = false; sembunyikan(); return }
            val b = wm.currentWindowMetrics.bounds
            val kanan = posisi.x + sisi / 2 > b.width() / 2
            setelan.edit { putBoolean("kanan", kanan); putFloat("tinggi", posisi.y / b.height().toFloat()) }
            val dari = posisi.x; val ke = if (kanan) b.width() - sisi else 0
            val y = wm.dalamBatas(posisi.y, sisi)
            ValueAnimator.ofInt(dari, ke).setDuration(180).apply {
                interpolator = DecelerateInterpolator()
                addUpdateListener { if (terpasang) { posisi.x = it.animatedValue as Int; posisi.y = y; wm.updateViewLayout(this@Tombol, posisi) } }
            }.start()
        }
    }
}

/** Tinggi daerah di atas dan di bawah layar yang sentuhannya dipakai Android. */
fun WindowManager.tepiSistem(): Pair<Int, Int> =
    currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.mandatorySystemGestures()).let { it.top to it.bottom }

/** Di tepi atas dan bawah, menahan gelembung ikut menjalankan gestur Android, dan dialog izin captionnya langsung tertutup. */
private fun WindowManager.dalamBatas(y: Int, sisi: Int): Int {
    val (atas, bawah) = tepiSistem()
    return y.coerceIn(atas, currentWindowMetrics.bounds.height() - bawah - sisi)
}

/** Jarak gelembung dari atas layar. */
fun WindowManager.atasGelembung(setelan: SharedPreferences, sisi: Int): Int =
    dalamBatas((setelan.getFloat("tinggi", 0.66f) * currentWindowMetrics.bounds.height()).toInt(), sisi)

/**
 * Letak caption dihitung dari bawah layar. Bila di [y] ia akan bertumpuk dengan gelembung, yang puncaknya [atasGelembung]
 * dari atas layar, caption naik ke atas gelembung itu, atau turun ke bawahnya bila di atas sudah tidak muat.
 */
fun hindariGelembung(y: Int, layar: Int, atasGelembung: Int, sisi: Int): Int {
    val puncak = layar - atasGelembung
    val caption = sisi * 5 / 3 // tiga baris
    return when {
        y >= puncak || y + caption <= puncak - sisi -> y
        puncak + caption <= layar -> puncak
        else -> puncak - sisi - caption
    }
}
