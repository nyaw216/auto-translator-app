package io.github.nyaw216.autotranslate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.nl.languageid.LanguageIdentification
import io.github.nyaw216.autotranslate.baca.bahasaTiapBlok
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Menerjemahkan teks yang diblok, dibagikan, atau diketik, tanpa meninggalkan aplikasi yang sedang dibuka.
 * Teks di kotak ketik bisa langsung diganti dengan terjemahannya, misalnya untuk membalas pesan dalam bahasa Inggris.
 */
class TeksActivity : ComponentActivity() {
    private var asli by mutableStateOf("")
    private var jadi by mutableStateOf("")
    private var bahasa by mutableStateOf("und")
    private var ke by mutableStateOf(Tujuan.INDONESIA)
    private var status by mutableStateOf<String?>(null)
    private var kurang by mutableStateOf(emptySet<String>())
    private var lengkap by mutableStateOf(false)
    private var diblok: String? = null // hanya bila teksnya boleh diganti
    private var kerja: Job? = null
    private val lafal by lazy { Lafal(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val kiriman = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: "").toString()
        // Teks yang terpotong tidak boleh diganti: sisanya akan ikut terhapus.
        if (intent.action == Intent.ACTION_PROCESS_TEXT && !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) && kiriman.length <= MAKS) diblok = kiriman
        asli = kiriman.trim().take(MAKS)
        ke = tujuan
        Gemma.hangatkan(this)
        if (asli.isNotEmpty()) terjemahkan(ke)
        setContent { Tema { Lembar(mengetik = asli.isEmpty()) } }
    }

    override fun onStop() { super.onStop(); lafal.tutup() }

    private fun terjemahkan(tujuan: Tujuan, balikBilaSama: Boolean = true) {
        kerja?.cancel()
        kerja = lifecycleScope.launch {
            jadi = ""; lengkap = false; ke = tujuan; kurang = emptySet(); status = "Menerjemahkan…"
            val baris = asli.lines().map { bagiKalimat(it) }
            val isi = baris.flatMapIndexed { i, potong -> potong.indices.filter { potong[it].isNotBlank() }.map { i to it } }
            fun teks(p: Pair<Int, Int>) = baris[p.first][p.second]
            try {
                val tebakan = LanguageIdentification.getClient().use { p -> isi.map { p.identifyLanguage(teks(it)).tunggu() } }
                var kode = bahasaTiapBlok(isi.map(::teks), tebakan, tujuan)
                // Menulis dalam bahasa tujuannya sendiri berarti ingin diterjemahkan ke arah sebaliknya.
                if (kode.all { it == null } && balikBilaSama) { ke = tujuan.lain; kode = bahasaTiapBlok(isi.map(::teks), tebakan, ke) }
                bahasa = kode.firstNotNullOfOrNull { it } ?: ke.kode
                val hasil = baris.map { it.toMutableList() }
                val kerjakan = isi.zip(kode).filter { it.second != null }
                val terisi = mutableSetOf<Int>()
                val cepat = mutableMapOf<Int, String>()
                /** Null: jawaban Gemma ditarik, kembali ke terjemahan cepat atau teks aslinya. */
                fun isi(i: Int, t: String?) {
                    val (b, k) = kerjakan[i].first
                    val pakai = t ?: cepat[i]
                    hasil[b][k] = pakai ?: baris[b][k]
                    if (pakai != null) terisi += i else terisi -= i
                    jadi = hasil.joinToString("\n") { it.joinToString(" ") }
                }
                if (kerjakan.isEmpty()) jadi = asli
                val belum = terjemahCepat(kerjakan.map { teks(it.first) to it.second!! }, ke) { i, t -> cepat[i] = t; isi(i, t) }
                if (Gemma.ada(this@TeksActivity)) {
                    if (jadi.isNotEmpty()) status = "Merapikan…"
                    Gemma.terjemahkan(this@TeksActivity, kerjakan.map { teks(it.first) }, ke) { i, t -> runOnUiThread { isi(i, t) } }
                } else kurang = belum
                lengkap = terisi.size == kerjakan.size
                status = if (lengkap) null else if (kurang.isEmpty()) "Sebagian belum bisa diterjemahkan." else "Bahasanya belum terpasang. Unduh lewat ${getString(R.string.app_name)}."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "teks gagal diterjemahkan", e)
                status = if (jadi.isEmpty()) "Gagal diterjemahkan. Coba sekali lagi." else null
            }
        }
    }

    private fun ganti() {
        val semula = diblok!!
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, semula.takeWhile(Char::isWhitespace) + jadi + semula.takeLastWhile(Char::isWhitespace)))
        finish()
    }

    @Composable
    private fun Lembar(mengetik: Boolean) = Box(
        Modifier.fillMaxSize().background(Color(0x66000000)).pointerInput(Unit) { detectTapGestures { finish() } }.safeDrawingPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val warna = MaterialTheme.colorScheme
        val fokus = LocalFocusManager.current
        var berubah by remember { mutableStateOf(false) }
        var tersalin by remember(jadi) { mutableStateOf(false) }
        Surface(Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp).widthIn(max = 600.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }, RoundedCornerShape(24.dp)) { Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PilihTujuan(ke) { t -> tujuan = t; if (asli.isBlank()) ke = t else { berubah = false; fokus.clearFocus(); terjemahkan(t, balikBilaSama = false) } }
            val minta = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (mengetik) minta.requestFocus() }
            BasicTextField(
                asli, { asli = it.take(MAKS); berubah = true },
                Modifier.fillMaxWidth().heightIn(min = 48.dp, max = if (jadi.isEmpty()) 200.dp else 96.dp).focusRequester(minta),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (jadi.isEmpty()) warna.onSurface else warna.onSurfaceVariant),
                cursorBrush = SolidColor(warna.primary),
                decorationBox = { kolom -> Box { if (asli.isEmpty()) Text("Ketik atau tempel teks", color = warna.onSurfaceVariant); kolom() } },
            )
            if (jadi.isNotEmpty() || status != null) {
                HorizontalDivider()
                if (jadi.isNotEmpty()) SelectionContainer {
                    Text(jadi, fontSize = 20.sp, lineHeight = 28.sp)
                }
                status?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = warna.onSurfaceVariant) }
            }
            if (asli.isEmpty()) TextButton({ asli = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this@TeksActivity)?.toString().orEmpty().trim().take(MAKS); berubah = true }, Modifier.offset(x = (-12).dp)) { Text("Tempel") }
            if (berubah && asli.isNotBlank() || jadi.isEmpty() && status == null) Button(
                { berubah = false; fokus.clearFocus(); terjemahkan(ke) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = asli.isNotBlank(), shape = RoundedCornerShape(16.dp),
            ) { Text("Terjemahkan", fontSize = 16.sp) }
            else if (jadi.isNotEmpty()) FlowRow(Modifier.offset(x = (-12).dp)) {
                TextButton({ getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Terjemahan", jadi)); tersalin = true }) { Text(if (tersalin) "Tersalin" else "Salin") }
                TextButton({ lafal.ucapkan(jadi, ke.kode) }) { Text("Dengarkan") }
                TextButton({ lafal.ucapkan(asli, bahasa) }) { Text("Dengarkan aslinya") }
            }
            if (diblok != null && lengkap && !berubah) Button(::ganti, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("Ganti teks aslinya", fontSize = 16.sp) }
        } }
    }

    companion object {
        private const val MAKS = 5_000
        fun niat(ctx: Context) = Intent(ctx, TeksActivity::class.java)
    }
}

/** Paragraf panjang dipecah di akhir kalimat, supaya tidak ada yang melebihi sekali kerja model. */
internal fun bagiKalimat(paragraf: String, maks: Int = 400): List<String> {
    val hasil = mutableListOf("")
    for (k in paragraf.split(Regex("(?<=[.!?])\\s+|(?<=[。！？])")).flatMap { if (it.isEmpty()) listOf(it) else it.chunked(maks) }) {
        val sambung = if (hasil.last().isEmpty() || hasil.last().last() in "。！？") hasil.last() + k else "${hasil.last()} $k"
        if (sambung.length <= maks || hasil.last().isEmpty()) hasil[hasil.lastIndex] = sambung else hasil += k
    }
    return hasil
}
