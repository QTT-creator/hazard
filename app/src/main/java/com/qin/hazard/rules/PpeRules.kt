package com.qin.hazard.rules

import android.graphics.RectF
import com.qin.hazard.data.Detection
import com.qin.hazard.data.Finding
import com.qin.hazard.data.FindingState

/**
 * PPE 判定规则（纯 Kotlin，可单元测试）。
 *
 * 判定逻辑：
 * - 以 person 框为基准，检查框内是否存在 helmet / vest 检测
 * - 存在明确的负类（head / no_vest）时输出"确认"
 * - 只有 person 而没有任何 PPE 类别证据时输出"疑似"，交由人工复核
 */
object PpeRules {

    fun evaluate(detections: List<Detection>, scene: SceneConfig): List<Finding> {
        val persons = detections.filter { it.label in scene.personLabels }
        if (persons.isEmpty()) return emptyList()

        val helmets = detections.filter { it.label in scene.helmetLabels }
        val heads = detections.filter { it.label in scene.noHelmetLabels }
        val vests = detections.filter { it.label in scene.vestLabels }
        val noVests = detections.filter { it.label in scene.noVestLabels }

        val modelHasPpe = (helmets + heads + vests + noVests).isNotEmpty()
        if (!modelHasPpe) {
            return listOf(
                Finding(
                    ruleId = "ppe_model_missing",
                    title = "当前模型不含 PPE 类别，无法判定违规",
                    state = FindingState.UNKNOWN,
                    confidence = 0f,
                    evidence = "检测到 ${persons.size} 人；请替换为工地 PPE 模型（helmet/vest 类别）"
                )
            )
        }

        val findings = mutableListOf<Finding>()
        persons.forEachIndexed { index, person ->
            val personId = "人员${index + 1}"

            val helmet = helmets.firstOrNull { centerIn(it.box, person.box) }
            val head = heads.firstOrNull { centerIn(it.box, person.box) }
            when {
                helmet != null -> Unit
                head != null -> findings += Finding(
                    ruleId = "no_helmet",
                    title = "$personId 未戴安全帽",
                    state = FindingState.CONFIRMED,
                    confidence = head.confidence,
                    evidence = "头部（未戴帽）检测置信度 ${percent(head.confidence)}"
                )
                else -> findings += Finding(
                    ruleId = "no_helmet",
                    title = "$personId 未戴安全帽",
                    state = FindingState.SUSPECTED,
                    confidence = 0.5f,
                    evidence = "未检测到安全帽，请人工复核是否被遮挡"
                )
            }

            val vest = vests.firstOrNull { overlapRatio(it.box, person.box) > 0.2f }
            val noVest = noVests.firstOrNull { overlapRatio(it.box, person.box) > 0.2f }
            when {
                vest != null -> Unit
                noVest != null -> findings += Finding(
                    ruleId = "no_vest",
                    title = "$personId 未穿反光服",
                    state = FindingState.CONFIRMED,
                    confidence = noVest.confidence,
                    evidence = "无反光服检测置信度 ${percent(noVest.confidence)}"
                )
                else -> findings += Finding(
                    ruleId = "no_vest",
                    title = "$personId 未穿反光服",
                    state = FindingState.SUSPECTED,
                    confidence = 0.5f,
                    evidence = "未检测到反光服，请人工复核"
                )
            }
        }
        return findings
    }

    private fun percent(value: Float): String = "${(value * 100).toInt()}%"

    private fun centerIn(inner: RectF, outer: RectF): Boolean {
        val cx = inner.centerX()
        val cy = inner.centerY()
        return cx in outer.left..outer.right && cy in outer.top..outer.bottom
    }

    private fun overlapRatio(a: RectF, b: RectF): Float {
        val inter = RectF(a)
        if (!inter.intersect(b)) return 0f
        val area = a.width() * a.height()
        return if (area <= 0f) 0f else inter.width() * inter.height() / area
    }
}
