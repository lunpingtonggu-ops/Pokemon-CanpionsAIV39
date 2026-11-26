package jp.championsai.v6

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * On-device battle history + simple, explainable adaptive heuristic.
 * It does not train or fine-tune an ML model.
 */
class LearningStore(context: Context) {
    private val prefs = context.getSharedPreferences("champions_ai_learning_v8", Context.MODE_PRIVATE)
    private val key = "battle_records"

    @Synchronized
    fun save(team: String, opponent: String, result: String, advice: String, notes: String, lead: String = "", moves: String = "") {
        val records = read()
        val item = JSONObject().apply {
            put("date", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.JAPAN).format(Date()))
            put("team", normalize(team))
            put("opponent", normalize(opponent))
            put("result", result)
            put("advice", advice)
            put("notes", notes.trim())
            put("lead", normalize(lead))
            put("moves", normalize(moves))
        }
        records.put(item)
        prefs.edit().putString(key, records.toString()).apply()
    }

    private fun normalize(value: String) =
        value.trim().lowercase(Locale.ROOT).replace("、", ",").replace("，", ",")

    private fun read(): JSONArray = try {
        JSONArray(prefs.getString(key, "[]") ?: "[]")
    } catch (_: Exception) { JSONArray() }

    data class Estimate(val percent: Int, val samples: Int, val label: String)
    data class HistoryAdjustment(val points: Int, val samples: Int, val winRate: Int?)

    /** Small, capped selection-score adjustment from the user's own completed battle records. */
    fun historicalAdjustment(team: String, opponent: String): HistoryAdjustment {
        val all = read()
        val target = splitNames(team).map { it.lowercase(Locale.ROOT) }.sorted()
        if (target.size < 3) return HistoryAdjustment(0, 0, null)
        val foe = splitNames(opponent).map { it.lowercase(Locale.ROOT) }.sorted()
        val rows = (0 until all.length()).mapNotNull { all.optJSONObject(it) }
            .filter { it.optString("result") == "勝ち" || it.optString("result") == "負け" }
            .filter { splitNames(it.optString("team")).map { n -> n.lowercase(Locale.ROOT) }.sorted() == target }
        val matched = if (foe.isEmpty()) rows else rows.filter { row ->
            val recorded = splitNames(row.optString("opponent")).map { it.lowercase(Locale.ROOT) }.sorted()
            recorded == foe
        }.ifEmpty { rows }
        if (matched.size < 2) return HistoryAdjustment(0, matched.size, null)
        val wins = matched.count { it.optString("result") == "勝ち" }
        val rate = ((wins + 1.0) / (matched.size + 2.0) * 100).roundToInt()
        val points = (((rate - 50) / 10.0).roundToInt()).coerceIn(-5, 5)
        return HistoryAdjustment(points, matched.size, rate)
    }

    /**
     * Estimate is Laplace-smoothed historical win frequency for the exact
     * user-entered trio and opponent description. Falls back to team-only
     * history, then global history. It is descriptive, not a true forecast.
     */
    fun estimate(team: String, opponent: String): Estimate {
        val all = read()
        val valid = mutableListOf<JSONObject>()
        for (i in 0 until all.length()) {
            val o = all.optJSONObject(i) ?: continue
            if (o.optString("result") == "勝ち" || o.optString("result") == "負け") valid.add(o)
        }
        val t = normalize(team)
        val opp = normalize(opponent)
        val exact = valid.filter {
            normalize(it.optString("team")) == t &&
            (opp.isBlank() || normalize(it.optString("opponent")) == opp)
        }
        val teamOnly = valid.filter { normalize(it.optString("team")) == t }
        val sample = when {
            exact.size >= 2 -> exact
            teamOnly.size >= 2 -> teamOnly
            else -> valid
        }
        val wins = sample.count { it.optString("result") == "勝ち" }
        val n = sample.size
        val pct = if (n == 0) 50 else (((wins + 1.0) / (n + 2.0)) * 100).roundToInt()
        val label = when {
            n == 0 -> "データ不足：初期値"
            exact.size >= 2 -> "同じ選出・相手の記録を使用"
            teamOnly.size >= 2 -> "同じ選出の記録を使用"
            else -> "全体記録を参考（参考度は低め）"
        }
        return Estimate(pct, n, label)
    }

    fun summary(): String {
        val a = read()
        var wins = 0; var losses = 0; var draws = 0
        var helpful = 0; var unhelpful = 0
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            when (o.optString("result")) {
                "勝ち" -> wins++
                "負け" -> losses++
                "引き分け" -> draws++
            }
            when (o.optString("advice")) {
                "AIの助言が役立った" -> helpful++
                "役立たなかった" -> unhelpful++
            }
        }
        val decided = wins + losses + draws
        val rate = if (wins + losses == 0) 0 else (wins * 100 / (wins + losses))
        return "保存対戦数：${a.length()}\\n勝ち：$wins / 負け：$losses / 引き分け：$draws\\n勝敗が付いた試合の勝率：$rate%\\n助言が役立った：$helpful / 役立たなかった：$unhelpful\\n\\nV8適応方式：記録に応じて選出候補の参考スコアを更新。"
    }

    fun clear() { prefs.edit().remove(key).apply() }

    private fun splitNames(value: String): List<String> =
        value.split(",", "、", "，", "/").map { it.trim() }.filter { it.isNotBlank() }

    /** V9 descriptive aggregates. Old V8 rows remain valid; new fields are optional. */
    fun v9Report(): String {
        val a = read()
        if (a.length() == 0) return "まだ対戦ログがありません。"
        val picks = linkedMapOf<String, Int>()
        val leads = linkedMapOf<String, Int>()
        val opponents = linkedMapOf<String, IntArray>()
        val moveAppearances = linkedMapOf<String, Int>()
        val moveWinAppearances = linkedMapOf<String, Int>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val win = o.optString("result") == "勝ち"
            splitNames(o.optString("team")).forEach { picks[it] = (picks[it] ?: 0) + 1 }
            o.optString("lead").takeIf { it.isNotBlank() }?.let { leads[it] = (leads[it] ?: 0) + 1 }
            val opp = o.optString("opponent").ifBlank { "未入力" }
            val stat = opponents.getOrPut(opp) { intArrayOf(0, 0, 0, 0) }
            stat[0]++; if (win) stat[1]++; if (o.optString("result") == "負け") stat[2]++; if (o.optString("result") == "引き分け") stat[3]++
            splitNames(o.optString("moves")).forEach {
                moveAppearances[it] = (moveAppearances[it] ?: 0) + 1
                if (win) moveWinAppearances[it] = (moveWinAppearances[it] ?: 0) + 1
            }
        }
        val b = StringBuilder()
        b.append("【ポケモン別選出回数】\\n")
        if (picks.isEmpty()) b.append("データなし\\n") else picks.entries.sortedByDescending { it.value }.forEach { b.append("${it.key}：${it.value}回\\n") }
        b.append("\\n【先発回数】\\n")
        if (leads.isEmpty()) b.append("データなし（V9以降の入力分から集計）\\n") else leads.entries.sortedByDescending { it.value }.forEach { b.append("${it.key}：${it.value}回\\n") }
        b.append("\\n【相手構築別成績】\\n")
        opponents.entries.sortedByDescending { it.value[0] }.forEach { (name, v) ->
            val rate = if (v[0] == 0) 0 else v[1] * 100 / v[0]
            b.append("$name：${v[0]}戦 ${v[1]}勝${v[2]}敗${v[3]}分（勝率${rate}%）\\n")
        }
        b.append("\\n【技別集計】\\n")
        if (moveAppearances.isEmpty()) b.append("データなし（V9以降の入力分から集計）\\n") else moveAppearances.entries.sortedByDescending { it.value }.forEach { (m, n) ->
            b.append("$m：入力登場${n}回／勝利試合で${moveWinAppearances[m] ?: 0}回\\n")
        }
        b.append("\\n※文字列の単純集計です。技の強さや勝利への因果関係は判定しません。V8以前のログは選出・相手・勝敗など集計可能な項目に反映されます。")
        return b.toString().replace("\\\\n", "\\n")
    }


    /** V11: summarize the user's own records for the proposed selection. */
    fun personalAdvice(team: String): String {
        val target = normalize(team)
        val rows = read()
        val matched = mutableListOf<JSONObject>()
        for (i in 0 until rows.length()) {
            val o = rows.optJSONObject(i) ?: continue
            if (normalize(o.optString("team")) == target) matched.add(o)
        }
        if (matched.isEmpty()) return "【自分の対戦履歴】\n同じ選出の記録はまだありません。対戦後に選出・先発・技・結果を保存すると、ここに反映されます。"
        val wins = matched.count { it.optString("result") == "勝ち" }
        val losses = matched.count { it.optString("result") == "負け" }
        val leads = linkedMapOf<String, Int>()
        val moves = linkedMapOf<String, Int>()
        matched.forEach { row ->
            row.optString("lead").takeIf { it.isNotBlank() }?.let { leads[it] = (leads[it] ?: 0) + 1 }
            splitNames(row.optString("moves")).forEach { moves[it] = (moves[it] ?: 0) + 1 }
        }
        val out = StringBuilder("【自分の対戦履歴】\n同じ選出：${matched.size}戦（${wins}勝${losses}敗）\n")
        if (leads.isNotEmpty()) out.append("よく使った先発：${leads.maxByOrNull { it.value }!!.key}（${leads.values.maxOrNull()}回）\n")
        if (moves.isNotEmpty()) out.append("よく使った技：${moves.maxByOrNull { it.value }!!.key}（${moves.values.maxOrNull()}回）\n")
        out.append("※試合数が少ない場合は傾向として扱い、強さの断定には使いません。")
        return out.toString()
    }


    /** V12 live hint: surface prior outcomes only when OCR found a named Pokemon. */
    fun liveHint(detectedPokemon: List<String>, detectedMoves: List<String>): String {
        if (detectedPokemon.isEmpty()) return "【自分の履歴】画面からポケモン名を特定できないため照合保留。"
        val rows = read()
        val hits = mutableListOf<JSONObject>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val searchable = listOf("team", "opponent", "lead", "moves", "notes").joinToString(" ") { row.optString(it) }
            if (detectedPokemon.any { searchable.contains(it, ignoreCase = true) }) hits.add(row)
        }
        if (hits.isEmpty()) return "【自分の履歴】検出候補に一致する過去ログなし。"
        val wins = hits.count { it.optString("result") == "勝ち" }
        val losses = hits.count { it.optString("result") == "負け" }
        val relevantMoves = detectedMoves.filter { move -> hits.any { it.optString("moves").contains(move) } }.distinct()
        return "【自分の履歴】関連ログ ${hits.size}件（${wins}勝${losses}敗）。過去に記録した関連技：${relevantMoves.joinToString("、").ifBlank { "なし" }}。これは過去の記録との一致で、現在の最善手を示すものではありません。"
    }

    fun exportText(): String {
        val a = read()
        return (0 until a.length()).joinToString("\\n\\n") { i ->
            val o = a.optJSONObject(i) ?: JSONObject()
            "${o.optString("date")}｜${o.optString("result")}\\n選出：${o.optString("team")}\\n相手：${o.optString("opponent")}\\n助言評価：${o.optString("advice")}\\nメモ：${o.optString("notes")}"
        }
    }
}
