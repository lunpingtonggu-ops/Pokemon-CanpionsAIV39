package jp.championsai.v6

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stores user-authored notes from publicly viewable battle videos.
 * It does not download, transcribe, or automatically learn from YouTube.
 */
class VideoStudyStore(context: Context) {
    private val prefs = context.getSharedPreferences("champions_ai_video_study_v10", Context.MODE_PRIVATE)
    private val key = "observations"

    @Synchronized
    fun save(creator: String, url: String, pokemon: String, situation: String,
             action: String, outcome: String, takeaway: String) {
        val rows = read()
        rows.put(JSONObject().apply {
            put("date", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.JAPAN).format(Date()))
            put("creator", creator.trim())
            put("url", url.trim())
            put("pokemon", pokemon.trim())
            put("situation", situation.trim())
            put("action", action.trim())
            put("outcome", outcome.trim())
            put("takeaway", takeaway.trim())
        })
        prefs.edit().putString(key, rows.toString()).apply()
    }

    private fun read(): JSONArray = try {
        JSONArray(prefs.getString(key, "[]") ?: "[]")
    } catch (_: Exception) { JSONArray() }


    /** V11: retrieve user-entered observations relevant to a proposed selection. */
    fun matchingAdvice(team: String, opponent: String = ""): String {
        val tokens = (team + "," + opponent).split(",", "、", "，", "/", " ")
            .map { it.trim().lowercase(Locale.ROOT) }.filter { it.length >= 2 }.distinct()
        if (tokens.isEmpty()) return "【動画研究との照合】選出ポケモンを入力すると関連メモを探します。"
        val rows = read()
        val matches = mutableListOf<JSONObject>()
        for (i in 0 until rows.length()) {
            val o = rows.optJSONObject(i) ?: continue
            val searchable = listOf("pokemon", "situation", "action", "outcome", "takeaway")
                .joinToString(" ") { o.optString(it) }.lowercase(Locale.ROOT)
            if (tokens.any { searchable.contains(it) }) matches.add(o)
        }
        if (matches.isEmpty()) return "【動画研究との照合】今回の選出・相手に直接一致する研究メモはありません。メモの注目ポケモン欄にポケモン名を入れると照合しやすくなります。"
        val out = StringBuilder("【動画研究との照合】関連メモ ${matches.size}件\n")
        matches.takeLast(5).asReversed().forEach { o ->
            out.append("・${o.optString("creator")}｜${o.optString("pokemon")}\n")
            out.append("  状況：${o.optString("situation")}\n  判断：${o.optString("action")}／結果：${o.optString("outcome")}\n")
            if (o.optString("takeaway").isNotBlank()) out.append("  学び：${o.optString("takeaway")}\n")
        }
        out.append("※手入力メモとの文字列照合です。動画の盤面や最善手を自動判定した結果ではありません。")
        return out.toString()
    }


    /** V12 live hint: match on-screen OCR names against user-authored creator notes. */
    fun liveHint(detectedPokemon: List<String>, detectedMoves: List<String>): String {
        val tokens = (detectedPokemon + detectedMoves).distinct()
        if (tokens.isEmpty()) return "【動画研究】一致検索できる検出候補がありません。"
        val rows = read()
        val matches = mutableListOf<JSONObject>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val searchable = listOf("pokemon", "situation", "action", "outcome", "takeaway").joinToString(" ") { row.optString(it) }
            if (tokens.any { searchable.contains(it, ignoreCase = true) }) matches.add(row)
        }
        if (matches.isEmpty()) return "【動画研究】検出候補に一致する手入力メモなし。"
        val lines = matches.takeLast(2).asReversed().map {
            "${it.optString("creator")}：${it.optString("action").ifBlank { "判断メモ" }}／${it.optString("takeaway").ifBlank { it.optString("outcome") }}"
        }
        return "【動画研究】関連メモ ${matches.size}件\n" + lines.joinToString("\n") + "\n※実況者の判断を再現・保証するものではありません。"
    }

    fun clear() { prefs.edit().remove(key).apply() }

    fun summary(): String {
        val a = read()
        if (a.length() == 0) return "動画研究メモ：まだありません。"
        val counts = linkedMapOf<String, Int>()
        val actions = linkedMapOf<String, Int>()
        val out = StringBuilder("保存した動画研究メモ：${a.length()}件\n")
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val c = o.optString("creator", "不明")
            counts[c] = (counts[c] ?: 0) + 1
            val act = o.optString("action").ifBlank { "判断未分類" }
            actions[act] = (actions[act] ?: 0) + 1
        }
        out.append("\n【実況者別メモ数】\n")
        counts.forEach { (k, v) -> out.append("$k：${v}件\n") }
        out.append("\n【記録した判断の種類】\n")
        actions.forEach { (k, v) -> out.append("$k：${v}件\n") }
        out.append("\n【最近のメモ】\n")
        for (i in (a.length() - 1 downTo maxOf(0, a.length() - 5))) {
            val o = a.optJSONObject(i) ?: continue
            out.append("・${o.optString("creator")}｜${o.optString("pokemon")}\n")
            out.append("  判断：${o.optString("action")}／結果：${o.optString("outcome")}\n")
            out.append("  学び：${o.optString("takeaway")}\n")
            if (o.optString("url").isNotBlank()) out.append("  URL：${o.optString("url")}\n")
        }
        out.append("\n※このメモはユーザーが動画を見て入力した観察記録です。動画の自動解析・自動文字起こし・AIモデルの再学習ではありません。")
        return out.toString()
    }
}
