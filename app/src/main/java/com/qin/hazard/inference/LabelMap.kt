package com.qin.hazard.inference

import android.content.Context
import org.json.JSONObject

/** 读取 {"label": index} 格式的类别表，转换为按索引排列的列表 */
object LabelMap {
    fun load(context: Context, assetName: String): List<String> {
        val json = context.assets.open(assetName).bufferedReader().use { it.readText() }
        val obj = JSONObject(json)
        val names = arrayOfNulls<String>(obj.length())
        for (key in obj.keys()) {
            val index = obj.getInt(key)
            if (index in names.indices) names[index] = key
        }
        return names.map { it ?: "" }.filter { it.isNotEmpty() }
    }
}
