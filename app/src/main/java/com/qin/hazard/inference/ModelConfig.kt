package com.qin.hazard.inference

import android.content.Context
import org.json.JSONObject

/**
 * 模型规格配置，对应 assets/model_config.json。
 * 更换模型（如工地 PPE 模型）时修改该 JSON 即可，无需改代码。
 */
data class ModelConfig(
    val modelFile: String,
    val modelVersion: String,
    val runtime: String,
    val labelsFile: String,
    val inputWidth: Int,
    val inputHeight: Int,
    val inputLayout: String,
    val normalize: Boolean,
    val outputFormat: String,
    val outputCoordinates: String,
    val confidenceThreshold: Float
) {
    companion object {
        fun load(context: Context, assetName: String = "model_config.json"): ModelConfig {
            val json = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val obj = JSONObject(json)
            return ModelConfig(
                modelFile = obj.getString("modelFile"),
                modelVersion = obj.optString("modelVersion", "v1"),
                runtime = obj.optString("runtime", "litert"),
                labelsFile = obj.getString("labelsFile"),
                inputWidth = obj.getInt("inputWidth"),
                inputHeight = obj.getInt("inputHeight"),
                inputLayout = obj.getString("inputLayout"),
                normalize = obj.getBoolean("normalize"),
                outputFormat = obj.getString("outputFormat"),
                outputCoordinates = obj.optString("outputCoordinates", "pixels"),
                confidenceThreshold = obj.getDouble("confidenceThreshold").toFloat()
            )
        }
    }
}
