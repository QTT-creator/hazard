package com.qin.hazard.data

import android.graphics.RectF

/** 单个检测目标，box 为原图像素坐标 */
data class Detection(
    val label: String,
    val classIndex: Int,
    val confidence: Float,
    val box: RectF
)

/** 违规判定状态：确认 / 疑似 / 无法判定 */
enum class FindingState(val text: String) {
    CONFIRMED("确认"),
    SUSPECTED("疑似"),
    UNKNOWN("无法判定")
}

/** 规则引擎输出 */
data class Finding(
    val ruleId: String,
    val title: String,
    val state: FindingState,
    val confidence: Float,
    val evidence: String
)
