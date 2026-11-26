package jp.championsai.v6

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores user-confirmed revealed moves per opponent Pokemon and keeps archetype hypotheses separate. */
class OpponentSetTracker(context: Context) {
    private val prefs = context.getSharedPreferences("opponent_set_tracker_v19", Context.MODE_PRIVATE)

    @Synchronized fun addObservedMoves(pokemon: String, movesInput: String) {
        val name = pokemon.trim()
        val moves = split(movesInput)
        if (name.isBlank() || moves.isEmpty()) return
        val all = read()
        val key = name.lowercase()
        val row = all.optJSONObject(key) ?: JSONObject()
        val old = row.optJSONArray("moves") ?: JSONArray()
        val merged = (0 until old.length()).map { old.optString(it) }.filter { it.isNotBlank() }.toMutableSet()
        merged.addAll(moves)
        row.put("moves", JSONArray(merged.toList().sorted()))
        row.put("observations", row.optInt("observations", 0) + 1)
        all.put(key, row)
        prefs.edit().putString("sets", all.toString()).apply()
    }

    fun report(pokemon: String): String {
        val name = pokemon.trim()
        if (name.isBlank()) return "相手ポケモン名を入力してください。"
        val row = read().optJSONObject(name.lowercase()) ?: return "${name}：記録なし。相手の公開された技を確認してから登録してください。"
        val moves = row.optJSONArray("moves") ?: JSONArray()
        val list = (0 until moves.length()).map { moves.optString(it) }.filter { it.isNotBlank() }
        val hypotheses = SingleBattleV14Engine.inferSet(list.joinToString("、"))
        return buildString {
            append("【${name}：公開技の記録】\n")
            append("確認済みとして手入力した技候補：${list.joinToString("・").ifBlank { "なし" }}\n")
            append("記録更新回数：${row.optInt("observations", 0)}回\n")
            append("【型の複数仮説】\n")
            hypotheses.forEach { append("・$it\n") }
            append("【未確定情報】\n持ち物・特性・性格・努力値は、この記録だけでは判定できません。観測できていない項目は未判明のまま保持します。")
        }
    }

    private fun split(input: String) = input.split(',', '、', '，', '/', '\n').map { it.trim() }.filter { it.isNotBlank() }.distinct()
    private fun read() = try { JSONObject(prefs.getString("sets", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
}
