package jp.championsai.v6

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Local timeline of OCR observations. It records visible candidates, not confirmed player actions. */
class BattleObservationStore(context: Context) {
    private val prefs = context.getSharedPreferences("battle_observation_v19", Context.MODE_PRIVATE)

    @Synchronized fun record(
        pokemon: List<String>, moves: List<String>, hp: List<String>, phase: String, confidence: String
    ) {
        val signature = listOf(pokemon.sorted().joinToString(","), moves.sorted().joinToString(","), hp.sorted().joinToString(","), phase).joinToString("|")
        val rows = read()
        val last = rows.optJSONObject(rows.length() - 1)
        if (last?.optString("signature") == signature) return
        rows.put(JSONObject().apply {
            put("time", SimpleDateFormat("HH:mm:ss", Locale.JAPAN).format(Date()))
            put("signature", signature)
            put("pokemon", JSONArray(pokemon))
            put("moves", JSONArray(moves))
            put("hp", JSONArray(hp))
            put("phase", phase)
            put("confidence", confidence)
        })
        while (rows.length() > 80) rows.remove(0)
        prefs.edit().putString("timeline", rows.toString()).apply()
    }

    private fun read() = try { JSONArray(prefs.getString("timeline", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }

    fun summary(): String {
        val rows = read()
        if (rows.length() == 0) return "まだOCR推移データがありません。画面読み取りを開始すると、変化した画面候補を端末内に記録します。"
        return (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.takeLast(15).joinToString("\n") { row ->
            fun values(key: String): String {
                val a = row.optJSONArray(key) ?: JSONArray()
                return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.joinToString("・").ifBlank { "なし" }
            }
            "${row.optString("time")}｜${row.optString("phase")}\n  ポケモン候補：${values("pokemon")}／技候補：${values("moves")}／HP候補：${values("hp")}\n  ${row.optString("confidence")}"
        }.ifBlank { "まだOCR推移データがありません。" }
    }

    fun clear() { prefs.edit().remove("timeline").apply() }
}
