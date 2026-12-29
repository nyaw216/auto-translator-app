package io.github.nyaw216.autotranslate

import android.app.ActivityManager
import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import java.io.File

const val HZ = 16_000

/** Model besar jauh lebih wajar bahasanya, tetapi butuh HP ber-RAM lapang. */
private const val GEMMA_BESAR = "gemma-besar.litertlm"
private const val GEMMA_KECIL = "gemma.litertlm"

fun berkasGemma(ctx: Context): File? {
    val ram = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem
    return listOfNotNull(GEMMA_BESAR.takeIf { ram > 11_000_000_000 }, GEMMA_KECIL).map { File(ctx.folderModel(), it) }.firstOrNull { it.exists() }
}

fun Context.folderModel() = File(filesDir, "models")

/** [tebak]: model kecil di dalam berkasnya menebak beberapa kata ke depan dan model besarnya memeriksa. Hasilnya sama, waktunya lebih singkat. */
fun muatGemma(ctx: Context, gpu: Boolean, berkas: File = berkasGemma(ctx)!!, tebak: Boolean = gpu): Engine = Engine(
    EngineConfig(
        modelPath = berkas.path,
        backend = if (gpu) Backend.GPU() else Backend.CPU(),
        maxNumTokens = 4096,
        cacheDir = ctx.cacheDir.path,
        speculativeDecodingConfig = SpeculativeDecodingConfig(if (tebak) SpeculativeDecodingMode.ON else SpeculativeDecodingMode.OFF),
    ),
).also { it.initialize() }
