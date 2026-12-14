package com.qin.hazard.inference

import android.graphics.Bitmap
import com.qin.hazard.data.Detection

/** 推理后端抽象：LiteRT（.tflite）与 ONNX Runtime（.onnx）共用 */
interface DetectorApi : AutoCloseable {
    val acceleratorName: String

    fun load()

    /** 返回检测结果与推理耗时（毫秒） */
    fun detect(bitmap: Bitmap): Pair<List<Detection>, Long>
}
