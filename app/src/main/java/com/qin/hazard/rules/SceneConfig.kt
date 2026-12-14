package com.qin.hazard.rules

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 场景配置：不同场景（工地/后厨/工厂）对应不同的 PPE 类别集合 */
data class SceneConfig(
    val name: String,
    val personLabels: Set<String>,
    val helmetLabels: Set<String>,
    val noHelmetLabels: Set<String>,
    val vestLabels: Set<String>,
    val noVestLabels: Set<String>
) {
    companion object {
        fun load(context: Context, assetName: String = "scenes/construction.json"): SceneConfig {
            val json = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val obj = JSONObject(json)
            return SceneConfig(
                name = obj.getString("name"),
                personLabels = obj.getJSONArray("personLabels").toStringSet(),
                helmetLabels = obj.getJSONArray("helmetLabels").toStringSet(),
                noHelmetLabels = obj.getJSONArray("noHelmetLabels").toStringSet(),
                vestLabels = obj.getJSONArray("vestLabels").toStringSet(),
                noVestLabels = obj.getJSONArray("noVestLabels").toStringSet()
            )
        }

        private fun JSONArray.toStringSet(): Set<String> =
            (0 until length()).map { getString(it) }.toSet()
    }
}
