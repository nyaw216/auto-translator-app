package io.github.nyaw216.autotranslate.uji

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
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
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.WaveReader
import io.github.nyaw216.autotranslate.HZ
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.aturanTerjemah
import io.github.nyaw216.autotranslate.bungkus
import io.github.nyaw216.autotranslate.folderModel
import io.github.nyaw216.autotranslate.muatGemma
import io.github.nyaw216.autotranslate.muatNemotron
import io.github.nyaw216.autotranslate.muatQwen3
import kotlinx.coroutines.runBlocking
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
                for (u in listOf("tangkap", "asr", "terjemah", "panas")) Button({ mulai(u) }) { Text("Uji $u") }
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
                    "asr" -> ujiAsr()
                    "terjemah" -> ujiTerjemah()
                    "ocr" -> ujiOcr(this)
                    "panas" -> ujiPanas(menit = intent.getIntExtra("menit", 15))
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

    private fun contohSuara() = File(folderModel(), "sampel").listFiles { f -> f.extension == "wav" }!!
        .sorted().map { it.nameWithoutExtension to WaveReader.readWaveFromFile(it.path).samples }

    private fun ketik(r: OnlineRecognizer, suara: FloatArray): String {
        val s = r.createStream("")
        suara.toList().chunked(HZ / 10).forEach { s.acceptWaveform(it.toFloatArray(), HZ); while (r.isReady(s)) r.decode(s) }
        s.acceptWaveform(FloatArray(HZ), HZ)
        s.inputFinished()
        while (r.isReady(s)) r.decode(s)
        return r.getResult(s).text.also { s.release() }
    }

    private fun bacaUlang(r: OfflineRecognizer, suara: FloatArray): String {
        val s = r.createStream()
        s.acceptWaveform(suara, HZ)
        r.decode(s)
        return r.getResult(s).text.also { s.release() }
    }

    private fun ujiAsr() {
        val contoh = contohSuara()
        for (t in listOf(2, 4)) {
            val (cepat, muat) = ms { muatNemotron(folderModel(), t) }
            catat("nemotron thread=$t muat=$muat ms")
            for ((nama, suara) in contoh) {
                val (teks, lama) = ms { ketik(cepat, suara) }
                catat("nemotron t=$t $nama ${"%.1f".format(suara.size / 16000f)}s RTF=${"%.3f".format(lama * 16f / suara.size)} | $teks")
            }
            cepat.release()
            val (akurat, muat2) = ms { muatQwen3(folderModel(), t) }
            catat("qwen3 thread=$t muat=$muat2 ms")
            for ((nama, suara) in contoh) {
                val (teks, lama) = ms { bacaUlang(akurat, suara) }
                catat("qwen3 t=$t $nama ${"%.1f".format(suara.size / 16000f)}s RTF=${"%.3f".format(lama * 16f / suara.size)} | $teks")
            }
            akurat.release()
        }
    }

    /** @return terjemahan, ms ke potongan pertama, ms total */
    private fun gemma(e: Engine, teks: String): Triple<String, Long, Long> = runBlocking {
        e.createConversation(aturanTerjemah()).use { c ->
            val t0 = SystemClock.elapsedRealtime()
            var pertama = 0L
            val sb = StringBuilder()
            c.sendMessageStream(bungkus(teks)).collect {
                if (pertama == 0L) pertama = SystemClock.elapsedRealtime() - t0
                sb.append(it)
            }
            Triple(sb.toString().trim(), pertama, SystemClock.elapsedRealtime() - t0)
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

    /** Beban nyata: ucapan berjalan sesuai waktu, dibaca ulang, lalu diterjemahkan. */
    private fun ujiPanas(menit: Int) {
        val daya = getSystemService(PowerManager::class.java)
        val cepat = muatNemotron(folderModel(), 2)
        val akurat = muatQwen3(folderModel(), 4)
        val e = muatGemma(this, gpu = true)
        val contoh = contohSuara()
        val mulai = SystemClock.elapsedRealtime()
        var putaran = 0
        while (SystemClock.elapsedRealtime() - mulai < menit * 60_000L) {
            val suara = contoh[putaran++ % contoh.size].second
            val s = cepat.createStream("")
            val awal = SystemClock.elapsedRealtime()
            var telatMaks = 0L
            var i = 0
            while (i < suara.size) {
                val akhir = minOf(i + HZ / 10, suara.size)
                val jatah = awal + akhir * 1000L / HZ
                (jatah - SystemClock.elapsedRealtime()).let { if (it > 0) Thread.sleep(it) }
                s.acceptWaveform(suara.copyOfRange(i, akhir), HZ)
                while (cepat.isReady(s)) cepat.decode(s)
                telatMaks = maxOf(telatMaks, SystemClock.elapsedRealtime() - jatah)
                i = akhir
            }
            s.release()
            val (teks, msAkurat) = ms { bacaUlang(akurat, suara) }
            val (_, _, msGemma) = gemma(e, teks)
            val suhu = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))!!
                .getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            catat(
                "panas ${(SystemClock.elapsedRealtime() - mulai) / 1000}s telat=$telatMaks ms akurat=$msAkurat ms gemma=$msGemma ms " +
                    "final=${msAkurat + msGemma} ms status=${daya.currentThermalStatus} sisa=${"%.2f".format(daya.getThermalHeadroom(10))} baterai=$suhu C",
            )
        }
        cepat.release(); akurat.release(); e.close()
    }
}
