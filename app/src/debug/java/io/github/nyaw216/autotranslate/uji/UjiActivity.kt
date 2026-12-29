package io.github.nyaw216.autotranslate.uji

import android.app.ActivityManager
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ai.edge.litertlm.Engine
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.k2fsa.sherpa.onnx.WaveReader
import io.github.nyaw216.autotranslate.HZ
import io.github.nyaw216.autotranslate.caption.PembacaSuara
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.aturanCaption
import io.github.nyaw216.autotranslate.aturanLayar
import io.github.nyaw216.autotranslate.bungkusLayar
import io.github.nyaw216.autotranslate.tujuan
import io.github.nyaw216.autotranslate.folderModel
import io.github.nyaw216.autotranslate.muatGemma
import io.github.nyaw216.autotranslate.caption.AlurCaption
import io.github.nyaw216.autotranslate.caption.JENDELA
import io.github.nyaw216.autotranslate.caption.JendelaCaption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

/** Tahap 0. Jalankan lewat tombol, atau: adb shell am start -n <paket>/.uji.UjiActivity --es uji asr */
class UjiActivity : ComponentActivity() {
    private val baris = mutableStateListOf<String>()
    @Volatile private var sibuk = false

    private val mintaMik = registerForActivityResult(RequestPermission()) { if (it) mintaTangkap() }
    private val hasilTangkap = registerForActivityResult(StartActivityForResult()) {
        it.data?.let { izin -> startForegroundService(Intent(this, TangkapService::class.java).putExtra("izin", izin)) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            Column(Modifier.safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState())) {
                for (u in listOf("tangkap", "caption", "jendela", "terjemah", "gemma")) Button({ mulai(u) }) { Text("Uji $u") }
                baris.forEach { Text(it) }
            }
        }
        intent.getStringExtra("uji")?.let(::mulai)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("uji")?.let(::mulai)
    }

    private fun mintaTangkap() =
        hasilTangkap.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())

    private fun mulai(uji: String) {
        if (uji == "tangkap") return mintaMik.launch(android.Manifest.permission.RECORD_AUDIO)
        if (sibuk) return
        sibuk = true
        thread(name = "uji") {
            try {
                when (uji) {
                    "jendela" -> ujiJendela()
                    "caption" -> ujiCaption(menit = intent.getIntExtra("menit", 0))
                    "terjemah" -> ujiTerjemah()
                    "gemma" -> ujiGemma()
                    "utas" -> ujiUtas()
                    "ocr" -> ujiOcr(this)
                }
                catat("$uji: SELESAI")
            } catch (e: Throwable) {
                Log.e(TAG, "$uji: GAGAL", e)
                catat("$uji: GAGAL ${e.message}")
            } finally {
                sibuk = false
            }
        }
    }

    private fun catat(s: String) {
        Log.i(TAG, s)
        runOnUiThread { baris += s }
    }

    private inline fun <T> ms(f: () -> T): Pair<T, Long> {
        val t = SystemClock.elapsedRealtime()
        return f() to SystemClock.elapsedRealtime() - t
    }

    private fun contohSuara() = File(folderModel(), intent.getStringExtra("folder") ?: "sampel").listFiles { f -> f.extension == "wav" }!!
        .sorted().map { it.nameWithoutExtension to WaveReader.readWaveFromFile(it.path).samples }

    /** Tampilan caption tanpa model: tulisannya datang kata demi kata seperti dari Gemma. */
    private fun ujiJendela() = runBlocking(Dispatchers.Main) {
        val j = JendelaCaption(this@UjiActivity) {}
        j.pasang(); j.pesan("Mendengarkan…"); delay(1_500)
        for (k in listOf("Jadi, film ini tuh sebenarnya", "cerita soal orang yang terlalu percaya diri,", "dan semua orang di sekitarnya", "udah capek ngingetin dia.", "Makanya aku suka banget sama perannya.")) {
            val kata = k.split(' ')
            for (i in 1..kata.size) { j.tampilkan("asli", kata.take(i).joinToString(" "), false); delay(120) }
            j.tampilkan("asli", k, true); catat("jendela: $k"); delay(700)
        }
        delay(3_000); j.pesan(null); delay(500); j.lepas()
    }

    /** Alur caption yang sebenarnya, tetapi suaranya dari berkas dan berjalan sesuai waktu nyata. */
    private fun ujiCaption(menit: Int) = runBlocking {
        val daya = getSystemService(PowerManager::class.java)
        val jendela = withContext(Dispatchers.Main) { JendelaCaption(this@UjiActivity) {}.also { it.pasang() } }
        val alur = AlurCaption(this@UjiActivity) { asli, jadi, selesai ->
            jendela.tampilkan(asli, jadi, selesai)
            if (selesai) catat("caption: $asli => $jadi")
        }
        val siap = CompletableDeferred<Unit>()
        val kerja = launch(Dispatchers.Default) { alur.jalan { siap.complete(Unit) } }
        siap.await()
        val mulai = SystemClock.elapsedRealtime()
        withContext(Dispatchers.IO) {
            do for ((nama, suara) in contohSuara()) {
                catat("caption: berkas $nama, status panas ${daya.currentThermalStatus}")
                val isi = suara + FloatArray(HZ)
                val awal = SystemClock.elapsedRealtime()
                for (i in 0..isi.size - JENDELA step JENDELA) {
                    (awal + (i + JENDELA) * 1000L / HZ - SystemClock.elapsedRealtime()).let { if (it > 0) Thread.sleep(it) }
                    alur.masuk(isi.copyOfRange(i, i + JENDELA))
                }
            } while (SystemClock.elapsedRealtime() - mulai < menit * 60_000L)
        }
        delay(4_000)
        kerja.cancelAndJoin()
        alur.lepas()
        withContext(Dispatchers.Main) { jendela.lepas() }
    }

    /** @return terjemahan, ms ke potongan pertama, ms total */
    private fun gemma(e: Engine, teks: String): Triple<String, Long, Long> = runBlocking {
        e.createConversation(aturanLayar(tujuan)).use { c ->
            val t0 = SystemClock.elapsedRealtime()
            var pertama = 0L
            val sb = StringBuilder()
            c.sendMessageStream(bungkusLayar(listOf(teks), tujuan)).collect {
                if (pertama == 0L) pertama = SystemClock.elapsedRealtime() - t0
                sb.append(it)
            }
            Triple(sb.toString().trim(), pertama, SystemClock.elapsedRealtime() - t0)
        }
    }

    /** Mengadu tiap model Gemma, dengan dan tanpa tebakan, pada kalimat podcast yang sama (podcast/kalimat.txt). */
    /** Waktu dan tenaga CPU pembaca suara untuk beberapa jumlah utas, pada potongan 3, 6, dan 9 detik. */
    /** Mengadu banyaknya utas pengenal suara, dengan ucapan yang dibaca ulang setiap bertambah panjang seperti di pemakaian. */
    private fun ujiUtas() {
        val suara = contohSuara().first().second
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
        val susunan = listOf(1, 2, 3)
        val waktu = susunan.associateWith { mutableListOf<Long>() }; val tenaga = susunan.associateWith { mutableListOf<Long>() }
        repeat(3) { putaran ->
            for (s in susunan) PembacaSuara(File(folderModel(), "cohere"), s).use { p -> // berselang-seling, karena HP makin panas makin lambat
                p.baca(suara.copyOf(3 * HZ))
                val cpu = Process.getElapsedCpuTime(); val t = SystemClock.elapsedRealtime()
                var lalu = emptyList<Int>()
                for (d in listOf(2, 4, 6, 8)) lalu = p.baca(suara.copyOfRange(putaran * 12 * HZ, (putaran * 12 + d) * HZ), lalu).token
                waktu[s]!! += SystemClock.elapsedRealtime() - t; tenaga[s]!! += Process.getElapsedCpuTime() - cpu
            }
            Thread.sleep(3_000)
        }
        for (s in susunan) catat("utas: $s ${waktu[s]} ms, cpu ${tenaga[s]}")
    }

    private fun ujiGemma() = runBlocking {
        val soal = File(folderModel(), "podcast/kalimat.txt").readLines().filter { it.isNotBlank() }
        fun bebas() = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.availMem / 1_000_000
        for (f in folderModel().listFiles { f -> f.extension == "litertlm" }!!.sortedBy { it.length() }) for (tebak in listOf(false, true)) {
            val awal = bebas()
            val (e, muat) = ms { muatGemma(this@UjiActivity, gpu = true, f, tebak) }
            val pertama = mutableListOf<Long>(); val total = mutableListOf<Long>(); var huruf = 0
            e.use { mesin ->
                mesin.createConversation(aturanCaption(tujuan, emptyList())).use { c ->
                    for (s in soal) {
                        val t0 = SystemClock.elapsedRealtime(); var satu = 0L; val sb = StringBuilder()
                        c.sendMessageStream(s).collect { if (satu == 0L) satu = SystemClock.elapsedRealtime() - t0; sb.append(it) }
                        pertama += satu; total += SystemClock.elapsedRealtime() - t0; huruf += sb.length
                        catat("gemma: $s => $sb")
                    }
                }
                catat("gemma: ${f.name} tebak=$tebak muat $muat ms, pertama ${pertama.sorted()[pertama.size / 2]} ms, lengkap ${total.sorted()[total.size / 2]} ms, ${huruf * 1000 / total.sum()} huruf/dtk, RAM bebas $awal -> ${bebas()} MB")
            }
        }
    }

    private fun ujiTerjemah() {
        val soal = JSONArray(File(folderModel(), "kalimat.json").readText())
        val hasil = JSONArray()
        val mlkit = listOf("en", "ja", "ko").associateWith {
            Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.fromLanguageTag(it)!!)
                    .setTargetLanguage(TranslateLanguage.INDONESIAN).build(),
            ).also { k -> Tasks.await(k.downloadModelIfNeeded()) }
        }
        catat("mlkit siap")
        val (e, muat) = ms { muatGemma(this, gpu = true) }
        catat("gemma GPU muat=$muat ms")
        e.use {
            gemma(e, "Hello.") // pemanasan
            for (i in 0 until soal.length()) {
                val s = soal.getJSONObject(i)
                val teks = s.getString("teks")
                val (a, msA) = ms { Tasks.await(mlkit.getValue(s.getString("bahasa")).translate(teks)) }
                val (b, awal, total) = gemma(e, teks)
                hasil.put(JSONObject(s.toString()).put("mlkit", a).put("mlkitMs", msA).put("gemma", b).put("gemmaAwal", awal).put("gemmaMs", total))
                catat("terjemah ${i + 1}: mlkit $msA ms, gemma awal $awal ms total $total ms")
            }
        }
        File(filesDir, "hasil_terjemah.json").writeText(hasil.toString(1))
    }
}
