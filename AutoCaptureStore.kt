package jp.championsai.v6

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores only the latest OCR-derived candidates locally. OCR candidates are never treated as confirmed facts. */
class AutoCaptureStore(context: Context) {
    private val prefs = context.getSharedPreferences("auto_capture_v15", Context.MODE_PRIVATE)

    fun save(top: List<String>, bottom: List<String>, moves: List<String>, hp: List<String>, phase: String, raw: String, confidence: String) {
        prefs.edit()
            .putString("top", JSONArray(top).toString())
            .putString("bottom", JSONArray(bottom).toString())
            .putString("moves", JSONArray(moves).toString())
            .putString("hp", JSONArray(hp).toString())
            .putString("phase", phase).putString("raw", raw.take(1800))
            .putString("confidence", confidence).putLong("updated", System.currentTimeMillis()).apply()
    }

    fun latest(): Snapshot? {
        val time = prefs.getLong("updated", 0L)
        if (time == 0L) return null
        fun list(key: String): List<String> = try {
            val a = JSONArray(prefs.getString(key, "[]"))
            (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }
        } catch (_: Exception) { emptyList() }
        return Snapshot(list("top"), list("bottom"), list("moves"), list("hp"),
            prefs.getString("phase", "画面解析中") ?: "画面解析中",
            prefs.getString("raw", "") ?: "", prefs.getString("confidence", "未確定") ?: "未確定", time)
    }

    data class Snapshot(val upperCandidates: List<String>, val lowerCandidates: List<String>, val moves: List<String>, val hp: List<String>, val phase: String, val raw: String, val confidence: String, val updatedAt: Long)
}
