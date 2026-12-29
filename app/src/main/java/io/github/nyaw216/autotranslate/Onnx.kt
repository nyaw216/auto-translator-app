package io.github.nyaw216.autotranslate

import ai.onnxruntime.OrtEnvironment

/** Satu lingkungan untuk semua model ONNX, dengan telemetrinya dimatikan. */
val onnx: OrtEnvironment by lazy { OrtEnvironment.getEnvironment().also { it.setTelemetry(false) } }
