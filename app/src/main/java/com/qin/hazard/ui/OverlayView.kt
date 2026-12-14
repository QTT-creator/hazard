package com.qin.hazard.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.qin.hazard.data.Detection
import kotlin.math.min

/** 在成片 Bitmap 上绘制检测框，保证检测结果与照片严格对齐 */
class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var photo: Bitmap? = null
    private var detections: List<Detection> = emptyList()

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 34f
        color = Color.WHITE
    }
    private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 0, 0, 0)
        style = Paint.Style.FILL
    }

    fun showResult(bitmap: Bitmap, detections: List<Detection>) {
        this.photo = bitmap
        this.detections = detections
        invalidate()
    }

    fun clear() {
        photo = null
        detections = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = photo ?: return
        val scale = min(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val offsetX = (width - drawW) / 2f
        val offsetY = (height - drawH) / 2f
        val dst = RectF(offsetX, offsetY, offsetX + drawW, offsetY + drawH)
        canvas.drawBitmap(bmp, null, dst, null)

        detections.forEach { detection ->
            val box = RectF(
                offsetX + detection.box.left * scale,
                offsetY + detection.box.top * scale,
                offsetX + detection.box.right * scale,
                offsetY + detection.box.bottom * scale
            )
            if (!box.intersect(dst) || box.isEmpty) return@forEach
            boxPaint.color = colorFor(detection.label)
            canvas.drawRect(box, boxPaint)

            val label = "${detection.label} ${(detection.confidence * 100).toInt()}%"
            val textWidth = textPaint.measureText(label)
            val textHeight = textPaint.textSize
            val tx = box.left.coerceIn(dst.left, dst.right - textWidth - 12f)
            val ty = (box.top - textHeight - 8f).coerceAtLeast(dst.top)
            canvas.drawRect(tx, ty, tx + textWidth + 12f, ty + textHeight + 8f, textBgPaint)
            canvas.drawText(label, tx + 6f, ty + textHeight, textPaint)
        }
    }

    private fun colorFor(label: String): Int =
        if (label in DANGER_LABELS) Color.rgb(255, 64, 64) else Color.rgb(64, 220, 96)

    companion object {
        private val DANGER_LABELS = setOf(
            "head", "no_helmet", "NO-Hardhat",
            "no_vest", "NO-Safety Vest",
            "cigarette", "smoke"
        )
    }
}
