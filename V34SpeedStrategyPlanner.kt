package jp.championsai.v6

import kotlin.math.floor

/** V34: exact level/stat speed calculation from entered build data, speed-tier inference,
 * and a compact opening strategy planner. Scores are heuristic, not win probabilities. */
object V34SpeedStrategyPlanner {
    data class Move(val name: String, val type: String, val power: Int, val category: String)
    data class Pokemon(
        val name: String, val types: List<String>, val role: String,
        val baseSpeed: Int?, val iv: Int, val ev: Int, val nature: String,
        val level: Int, val stage: Int, val moves: List<Move>
    )
    data class SpeedInfo(val stat: Int?, val tier: String, val detail: String)
    data class Pairing(val own: String, val foe: String, val ownSpeed: SpeedInfo, val foeSpeed: SpeedInfo,
                       val order: String, val recommendedMove: String, val moveScore: Int,
                       val matchup: Int, val tacticalPlan: String, val score: Int)
    data class Strategy(val title: String, val score: Int, val risk: Int, val sequence: String, val rationale: String)
    data class Result(val pairings: List<Pairing>, val strategies: List<Strategy>, val notes: List<String>)

    private val validTypes = setOf("ノーマル","ほのお","みず","でんき","くさ","こおり","かくとう","どく","じめん","ひこう","エスパー","むし","いわ","ゴースト","ドラゴン","あく","はがね","フェアリー")
    private val strengths = mapOf(
        "ほのお" to setOf("くさ","こおり","むし","はがね"), "みず" to setOf("ほのお","じめん","いわ"), "でんき" to setOf("みず","ひこう"),
        "くさ" to setOf("みず","じめん","いわ"), "こおり" to setOf("くさ","じめん","ひこう","ドラゴン"), "かくとう" to setOf("ノーマル","こおり","いわ","あく","はがね"),
        "どく" to setOf("くさ","フェアリー"), "じめん" to setOf("ほのお","でんき","どく","いわ","はがね"), "ひこう" to setOf("くさ","かくとう","むし"),
        "エスパー" to setOf("かくとう","どく"), "むし" to setOf("くさ","エスパー","あく"), "いわ" to setOf("ほのお","こおり","ひこう","むし"),
        "ゴースト" to setOf("エスパー","ゴースト"), "ドラゴン" to setOf("ドラゴン"), "あく" to setOf("エスパー","ゴースト"),
        "はがね" to setOf("こおり","いわ","フェアリー"), "フェアリー" to setOf("かくとう","ドラゴン","あく"))
    private val resist = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("ほのお","みず","いわ","ドラゴン"), "みず" to setOf("みず","くさ","ドラゴン"),
        "でんき" to setOf("でんき","くさ","ドラゴン"), "くさ" to setOf("ほのお","くさ","どく","ひこう","むし","ドラゴン","はがね"),
        "こおり" to setOf("ほのお","みず","こおり","はがね"), "かくとう" to setOf("どく","ひこう","エスパー","むし","フェアリー"),
        "どく" to setOf("どく","じめん","いわ","ゴースト"), "じめん" to setOf("くさ","むし"), "ひこう" to setOf("でんき","いわ","はがね"),
        "エスパー" to setOf("エスパー","はがね"), "むし" to setOf("ほのお","かくとう","どく","ひこう","ゴースト","はがね","フェアリー"),
        "いわ" to setOf("かくとう","じめん","はがね"), "ゴースト" to setOf("あく"), "ドラゴン" to setOf("はがね"),
        "あく" to setOf("かくとう","あく","フェアリー"), "はがね" to setOf("ほのお","みず","でんき","はがね"), "フェアリー" to setOf("ほのお","どく","はがね"))
    private val immunities = mapOf("ノーマル" to setOf("ゴースト"), "でんき" to setOf("じめん"), "かくとう" to setOf("ゴースト"), "どく" to setOf("はがね"), "じめん" to setOf("ひこう"), "エスパー" to setOf("あく"), "ゴースト" to setOf("ノーマル"), "ドラゴン" to setOf("フェアリー"))

    /** Format: name|types|role|baseSpeed|IV|EV|nature|level|speedStage|move:name:type:power:category;... */
    fun analyze(ownRaw: String, foeRaw: String): Result {
        val own = parse(ownRaw); val foes = parse(foeRaw)
        if (own.isEmpty() || foes.isEmpty()) return Result(emptyList(), emptyList(), listOf("自分と相手を1匹以上入力してください。", formatHelp()))
        val pairs = own.flatMap { a -> foes.map { f ->
            val aspeed = speedInfo(a); val fspeed = speedInfo(f)
            val order = when { aspeed.stat == null || fspeed.stat == null -> "素早さ未確定"; aspeed.stat > fspeed.stat -> "自分が先手"; aspeed.stat < fspeed.stat -> "相手が先手"; else -> "同速" }
            val best = a.moves.filter { it.power > 0 && it.type in validTypes }.map { it to moveScore(a, f, it) }.maxByOrNull { it.second }
            val match = matchup(a, f)
            val moveName = best?.first?.name ?: "技情報不足"
            val ms = best?.second ?: 0
            val plan = when {
                order == "自分が先手" && ms >= 12 -> "先手で有効打を狙う。相手の交代先が有利なら交代読みも比較"
                order == "相手が先手" && match < 0 -> "被弾前提。耐える見込みがなければ有利な控えへの交代を優先検討"
                order == "相手が先手" -> "相手の先手技を想定し、攻撃継続と受け先への交代を比較"
                match > 0 -> "対面有利を活かす。ただし相手の交代・先制技・スカーフ等を警戒"
                else -> "即決せず、攻撃・交代・補助技のリスクを比較"
            }
            val score = ms + match * 3 + when(order) { "自分が先手" -> 8; "同速" -> 1; "相手が先手" -> -5; else -> 0 }
            Pairing(a.name, f.name, aspeed, fspeed, order, moveName, ms, match, plan, score)
        }}.sortedByDescending { it.score }.take(18)

        val strategies = mutableListOf<Strategy>()
        val top = pairs.take(3)
        top.forEach { p ->
            val score = p.score + if (p.order == "自分が先手") 4 else 0
            strategies += Strategy("対面維持・攻撃", score, if (p.order == "相手が先手") 7 else 3,
                "1ターン目：${p.recommendedMove} → 2ターン目：相手の残HP/交代先を確認して再選択",
                "${p.own} vs ${p.foe}。${p.order}。${p.tacticalPlan}")
            if (p.matchup < 0 || p.order == "相手が先手") strategies += Strategy("先手を取れる控えへ交代", p.score + 2, 4,
                "1ターン目：交代 → 2ターン目：新しい対面で有効打/再交代を判断",
                "初手の被弾や不利対面を避ける案。交代先の入力がないため具体的な交代先・被ダメージは未確定")
            if (p.order == "自分が先手" && p.matchup >= 0) strategies += Strategy("有利対面を維持して圧力", p.score + 3, 5,
                "1ターン目：攻撃で圧力 → 2ターン目：相手の居座り/交代を見て技を再選択",
                "先手と対面評価を活かす案。相手の交代読みを外すリスクは残る")
        }
        return Result(pairs, strategies.distinctBy { it.title to it.sequence }.sortedByDescending { it.score }.take(8), listOf(
            "準速＝性格補正なし・努力値252、最速＝素早さ上昇性格・努力値252として分類。入力された実数値も併記します。",
            "素早さ実数値はレベル・種族値・個体値・努力値・性格・ランク補正から計算。麻痺、天候、特性、持ち物、素早さ順を変える技/効果、先制技、同速乱数は別途未反映です。",
            "努力値252かつ上昇性格/無補正の時だけ最速/準速と分類。それ以外は入力条件に応じた分類です。準速・最速はその種族の基準配分の呼称で、相手より速い保証ではありません。",
            "戦術スコアは対面・技・素早さに基づく相対的なヒューリスティックで、勝率や確定行動ではありません。ダメージ乱数・耐久・相手の型の不確実性は完全再現しません。"
        ))
    }

    private fun parse(raw: String): List<Pokemon> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }; if (p.size < 4 || p[0].isBlank()) return@mapNotNull null
        val ts = p[1].split('/', '・', ',').map { it.trim() }.filter { it in validTypes }.distinct().take(2)
        if (ts.isEmpty()) return@mapNotNull null
        val base = p[3].toIntOrNull()?.takeIf { it in 1..255 }
        val iv = p.getOrNull(4)?.toIntOrNull()?.coerceIn(0,31) ?: 31
        val ev = p.getOrNull(5)?.toIntOrNull()?.coerceIn(0,252) ?: 0
        val nature = p.getOrNull(6).orEmpty().ifBlank { "無補正" }
        val level = p.getOrNull(7)?.toIntOrNull()?.coerceIn(1,100) ?: 50
        val stage = p.getOrNull(8)?.toIntOrNull()?.coerceIn(-6,6) ?: 0
        val moveField = p.getOrNull(9).orEmpty()
        val moves = moveField.split(';').mapNotNull { rawMove ->
            val m = rawMove.split(':').map { it.trim() }; if (m.size < 4) null else Move(m[0], m[1], m[2].toIntOrNull() ?: 0, m.getOrElse(3) { "物理" })
        }.take(4)
        Pokemon(p[0], ts, p.getOrNull(2).orEmpty(), base, iv, ev, nature, level, stage, moves)
    }.distinctBy { it.name }.take(6)

    private fun natureMultiplier(n: String): Double = when (n) {
        "最速","ようき","おくびょう","せっかち","むじゃき","上昇" -> 1.1
        "下降","ゆうかん","のんき","れいせい","なまいき" -> 0.9
        else -> 1.0
    }
    private fun speedInfo(p: Pokemon): SpeedInfo {
        val base = p.baseSpeed ?: return SpeedInfo(null, "種族値未入力", "種族値がないため計算できません")
        val raw = floor((floor((2.0 * base + p.iv + floor(p.ev / 4.0)) * p.level / 100.0) + 5.0) * natureMultiplier(p.nature)).toInt()
        val stageAdjusted = when {
            p.stage >= 0 -> floor(raw * (2.0 + p.stage) / 2.0).toInt()
            else -> floor(raw * 2.0 / (2.0 - p.stage)).toInt()
        }
        val tier = when {
            p.ev == 252 && natureMultiplier(p.nature) > 1.0 -> "最速配分"
            p.ev == 252 && natureMultiplier(p.nature) == 1.0 -> "準速配分"
            p.ev == 0 && natureMultiplier(p.nature) == 1.0 -> "無振り目安"
            p.ev == 0 && natureMultiplier(p.nature) > 1.0 -> "無振り＋上昇性格"
            else -> "調整配分"
        }
        return SpeedInfo(stageAdjusted, tier, "実数値目安 $stageAdjusted（種族値$base・個体値${p.iv}・努力値${p.ev}・${p.nature}・Lv${p.level}・ランク${p.stage}）")
    }
    private fun effectiveness(move: String, defender: Pokemon): Double {
        var x = 1.0
        defender.types.forEach { t -> x *= when { t in (immunities[move] ?: emptySet()) -> 0.0; t in (strengths[move] ?: emptySet()) -> 2.0; t in (resist[move] ?: emptySet()) -> 0.5; else -> 1.0 } }
        return x
    }
    private fun moveScore(a: Pokemon, d: Pokemon, m: Move): Int = (m.power * (if (m.type in a.types) 1.5 else 1.0) * effectiveness(m.type, d) / 10.0).toInt().coerceAtMost(150)
    private fun matchup(a: Pokemon, d: Pokemon): Int {
        val off = a.types.map { t -> d.types.map { target -> when { target in (strengths[t] ?: emptySet()) -> 2; target in (immunities[t] ?: emptySet()) -> -3; target in (resist[t] ?: emptySet()) -> -1; else -> 0 } }.sum() }.maxOrNull() ?: 0
        val def = d.types.map { t -> a.types.map { target -> when { target in (strengths[t] ?: emptySet()) -> 2; target in (immunities[t] ?: emptySet()) -> -2; target in (resist[t] ?: emptySet()) -> -1; else -> 0 } }.sum() }.maxOrNull() ?: 0
        return off - def
    }
    fun formatHelp() = "形式：名前|タイプ1/タイプ2|役割|素早さ種族値|個体値|努力値|性格|レベル|素早さランク|技名:タイプ:威力:分類;技2:タイプ:威力:分類\n例：ガブリアス|ドラゴン/じめん|先発/物理|102|31|252|ようき|50|0|じしん:じめん:100:物理;げきりん:ドラゴン:120:物理\n性格は ようき/おくびょう/せっかち/むじゃき（上昇）、無補正、下降 を入力。"
}
