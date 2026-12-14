package com.qin.hazard.inference

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.qin.hazard.data.Detection
import kotlin.math.min
import kotlin.math.roundToInt

/** letterbox 预处理结果，附带坐标还原参数 */
class Preprocessed(
    val data: FloatArray,
    val scale: Float,
    val padX: Float,
    val padY: Float
)

object YoloDecoder {
    private const val PAD_GRAY = 114

    /**
     * letterbox 缩放 + 归一到模型输入张量。
     * 支持 NCHW / NHWC 布局与 0..1 / 0..255 两种归一化方式，由 ModelConfig 控制。
     */
    fun preprocess(bitmap: Bitmap, config: ModelConfig): Preprocessed {
        val inW = config.inputWidth
        val inH = config.inputHeight
        val scale = min(inW.toFloat() / bitmap.width, inH.toFloat() / bitmap.height)
        val drawW = (bitmap.width * scale).roundToInt()
        val drawH = (bitmap.height * scale).roundToInt()
        val padX = (inW - drawW) / 2f
        val padY = (inH - drawH) / 2f

        val square = Bitmap.createBitmap(inW, inH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawColor(Color.rgb(PAD_GRAY, PAD_GRAY, PAD_GRAY))
        canvas.drawBitmap(
            bitmap, null,
            RectF(padX, padY, padX + drawW, padY + drawH),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )

        val pixels = IntArray(inW * inH)
        square.getPixels(pixels, 0, inW, 0, 0, inW, inH)
        square.recycle()

        val factor = if (config.normalize) 1f / 255f else 1f
        val plane = inW * inH
        val data = FloatArray(3 * plane)
        val nchw = config.inputLayout.equals("nchw", ignoreCase = true)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) * factor
            val g = ((p shr 8) and 0xFF) * factor
            val b = (p and 0xFF) * factor
            if (nchw) {
                data[i] = r
                data[plane + i] = g
                data[2 * plane + i] = b
            } else {
                data[i * 3] = r
                data[i * 3 + 1] = g
                data[i * 3 + 2] = b
            }
        }
        return Preprocessed(data, scale, padX, padY)
    }

    /** 按配置的输出格式解码，坐标统一还原到原图像素坐标 */
    fun decode(
        raw: FloatArray,
        config: ModelConfig,
        labels: List<String>,
        pp: Preprocessed
    ): List<Detection> =
        if (config.outputFormat.equals("end2end", ignoreCase = true)) {
            decodeEnd2End(raw, config, labels, pp)
        } else {
            decodeYoloV8(raw, config, labels, pp)
        }

    /** 端到端输出 [1, N, 6]：x1, y1, x2, y2, score, classIndex（无 NMS） */
    private fun decodeEnd2End(
        raw: FloatArray,
        config: ModelConfig,
        labels: List<String>,
        pp: Preprocessed
    ): List<Detection> {
        val (sx, sy) = coordinateScale(config)
        val count = raw.size / 6
        val result = ArrayList<Detection>()
        for (i in 0 until count) {
            val o = i * 6
            val score = raw[o + 4]
            if (score < config.confidenceThreshold) continue
            val cls = raw[o + 5].toInt()
            val box = toOriginal(raw[o] * sx, raw[o + 1] * sy, raw[o + 2] * sx, raw[o + 3] * sy, pp)
            result += Detection(labels.getOrElse(cls) { "#$cls" }, cls, score, box)
        }
        return result
    }

    /** 传统输出 [1, 4+nc, anchors]：cx, cy, w, h + 各类分数，需要 NMS */
    private fun decodeYoloV8(
        raw: FloatArray,
        config: ModelConfig,
        labels: List<String>,
        pp: Preprocessed
    ): List<Detection> {
        val nc = labels.size
        val stride = 4 + nc
        if (nc == 0 || raw.size % stride != 0) return emptyList()
        val anchors = raw.size / stride
        val result = ArrayList<Detection>()
        for (i in 0 until anchors) {
            var bestScore = 0f
            var bestClass = -1
            for (c in 0 until nc) {
                val s = raw[(4 + c) * anchors + i]
                if (s > bestScore) {
                    bestScore = s
                    bestClass = c
                }
            }
            if (bestClass < 0 || bestScore < config.confidenceThreshold) continue
            val (sx, sy) = coordinateScale(config)
            val cx = raw[i] * sx
            val cy = raw[anchors + i] * sy
            val w = raw[2 * anchors + i] * sx
            val h = raw[3 * anchors + i] * sy
            val box = toOriginal(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, pp)
            result += Detection(labels[bestClass], bestClass, bestScore, box)
        }
        return nms(result, 0.45f)
    }

    /** 归一化坐标（0..1）时乘以输入尺寸；像素坐标时原样返回 */
    private fun coordinateScale(config: ModelConfig): Pair<Float, Float> =
        if (config.outputCoordinates.equals("normalized", ignoreCase = true)) {
            config.inputWidth.toFloat() to config.inputHeight.toFloat()
        } else {
            1f to 1f
        }

    private fun toOriginal(x1: Float, y1: Float, x2: Float, y2: Float, pp: Preprocessed): RectF =
        RectF(
            (x1 - pp.padX) / pp.scale,
            (y1 - pp.padY) / pp.scale,
            (x2 - pp.padX) / pp.scale,
            (y2 - pp.padY) / pp.scale
        )

    private fun nms(items: List<Detection>, iouThreshold: Float): List<Detection> {
        val sorted = items.sortedByDescending { it.confidence }
        val kept = ArrayList<Detection>()
        for (item in sorted) {
            if (kept.none { iou(it.box, item.box) > iouThreshold }) kept += item
        }
        return kept
    }

    private fun iou(a: RectF, b: RectF): Float {
        val inter = RectF(a)
        if (!inter.intersect(b)) return 0f
        val interArea = inter.width() * inter.height()
        val union = a.width() * a.height() + b.width() * b.height() - interArea
        return if (union <= 0f) 0f else interArea / union
    }
}
