package io.github.nyaw216.autotranslate.uji

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.nyaw216.autotranslate.TAG
import io.github.nyaw216.autotranslate.tunggu
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.File

/** Mengukur keempat pengenal pada gambar di files/uji: jumlah aksara, keyakinan, dan waktunya. */
fun ujiOcr(ctx: Context) = runBlocking {
    val pengenal = mapOf(
        "la" to TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS),
        "ja" to TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()),
        "ko" to TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()),
        "zh" to TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()),
    )
    repeat(2) { putaran ->
        for (f in File(ctx.filesDir, "uji").listFiles()!!.filter { it.extension == "png" }.sorted()) {
            val b = BitmapFactory.decodeFile(f.path)
            val t0 = SystemClock.elapsedRealtime()
            pengenal.map { (k, p) ->
                async {
                    val h = p.process(InputImage.fromBitmap(b, 0)).tunggu()
                    val ms = SystemClock.elapsedRealtime() - t0
                    val s = h.text
                    val kana = s.count { it in '\u3040'..'\u30ff' }; val han = s.count { it in '\u3400'..'\u9fff' }
                    val hangul = s.count { it in '\uac00'..'\ud7a3' }; val latin = s.count { it in 'a'..'z' || it in 'A'..'Z' }
                    val yakin = h.textBlocks.flatMap { it.lines }.map { it.confidence }.average()
                    if (putaran == 1) Log.i(TAG, "ocr ${f.name} $k ${ms}ms blok=${h.textBlocks.size} kana=$kana han=$han hangul=$hangul latin=$latin yakin=${"%.2f".format(yakin)}")
                    if (putaran == 1 && f.name.startsWith(k.replace("la", "en"))) h.textBlocks.forEach { t -> Log.i(TAG, "   ${t.boundingBox} ${t.lines.size}b: ${t.text.replace("\n", "|")}") }
                }
            }.awaitAll()
        }
    }
    pengenal.values.forEach { it.close() }
    Log.i(TAG, "ocr selesai")
}
