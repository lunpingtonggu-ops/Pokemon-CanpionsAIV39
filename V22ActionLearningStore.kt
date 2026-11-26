package jp.championsai.v6

import android.content.Context
import org.json.JSONObject

/** Stores user-confirmed opponent actions and exposes aggregate counts for cautious prior calibration. */
class V22ActionLearningStore(context: Context) {
    private val prefs = context.getSharedPreferences("champions_ai_v22_action_learning", Context.MODE_PRIVATE)
    private val key = "counts"

    @Synchronized fun record(action: V21OpponentActionPredictor.Action) {
        val counts = read()
        counts[action.name] = (counts[action.name] ?: 0) + 1
        prefs.edit().putString(key, JSONObject(counts as Map<*, *>).toString()).apply()
    }

    @Synchronized fun counts(): Map<V21OpponentActionPredictor.Action, Int> = read().mapNotNull { (name, count) ->
        runCatching { V21OpponentActionPredictor.Action.valueOf(name) }.getOrNull()?.let { it to count }
    }.toMap()

    fun sampleCount(): Int = counts().values.sum()
    fun clear() { prefs.edit().remove(key).apply() }

    private fun read(): MutableMap<String, Int> {
        val json = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrNull() ?: JSONObject()
        val result = mutableMapOf<String, Int>()
        V21OpponentActionPredictor.Action.values().forEach { action ->
            val n = json.optInt(action.name, 0).coerceAtLeast(0)
            if (n > 0) result[action.name] = n
        }
        return result
    }
}
