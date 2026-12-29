package io.github.nyaw216.autotranslate

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File

const val HZ = 16_000
const val BERKAS_GEMMA = "gemma.litertlm"

fun Context.folderModel() = File(filesDir, "models")

private fun kenali(thread: Int, model: OfflineModelConfig) =
    OfflineRecognizer(config = OfflineRecognizerConfig(modelConfig = model.apply { numThreads = thread }))

/** Inggris dan 24 bahasa Eropa. */
fun muatParakeet(d: File) = kenali(
    4,
    OfflineModelConfig(
        transducer = OfflineTransducerModelConfig("$d/encoder.int8.onnx", "$d/decoder.int8.onnx", "$d/joiner.int8.onnx"),
        tokens = "$d/tokens.txt", modelType = "nemo_transducer",
    ),
)

fun muatParakeetJepang(d: File) =
    kenali(4, OfflineModelConfig(nemo = OfflineNemoEncDecCtcModelConfig("$d/model.int8.onnx"), tokens = "$d/tokens.txt"))

/** Korea, Mandarin, dan bahasa lain. Lebih lambat, jadi hanya dimuat bila dibutuhkan. */
fun muatQwen3(models: File, thread: Int): OfflineRecognizer {
    val d = File(models, "qwen3").path
    return OfflineRecognizer(
        config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                qwen3Asr = OfflineQwen3AsrModelConfig(
                    convFrontend = "$d/conv_frontend.onnx",
                    encoder = "$d/encoder.int8.onnx",
                    decoder = "$d/decoder.int8.onnx",
                    tokenizer = "$d/tokenizer",
                ),
                tokens = "",
                numThreads = thread,
            ),
        ),
    )
}

fun muatGemma(ctx: Context, gpu: Boolean): Engine = Engine(
    EngineConfig(
        modelPath = File(ctx.folderModel(), BERKAS_GEMMA).path,
        backend = if (gpu) Backend.GPU() else Backend.CPU(),
        maxNumTokens = 2048,
        cacheDir = ctx.cacheDir.path,
    ),
).also { it.initialize() }
