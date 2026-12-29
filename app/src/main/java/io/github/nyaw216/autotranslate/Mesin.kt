package io.github.nyaw216.autotranslate

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File

const val HZ = 16_000
const val BERKAS_GEMMA = "gemma.litertlm"

fun Context.folderModel() = File(filesDir, "models")

/** Lintasan cepat: teks muncul selagi orang masih bicara. */
fun muatNemotron(models: File, thread: Int): OnlineRecognizer {
    val d = File(models, "nemotron").path
    return OnlineRecognizer(
        config = OnlineRecognizerConfig(
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "$d/encoder.int8.onnx",
                    decoder = "$d/decoder.int8.onnx",
                    joiner = "$d/joiner.int8.onnx",
                ),
                tokens = "$d/tokens.txt",
                numThreads = thread,
            ),
            endpointConfig = EndpointConfig(
                rule1 = EndpointRule(false, 2.0f, 0f),
                rule2 = EndpointRule(true, 0.6f, 0f),
                rule3 = EndpointRule(false, 0f, 12f),
            ),
        ),
    )
}

/** Lintasan akurat: membaca ulang satu kalimat utuh. */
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
