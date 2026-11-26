package jp.championsai.v6

/** V33: move-set/speed-aware opening comparison. Heuristic only; not a battle simulator. */
object V33OpeningTacticalAnalyzer {
    data class Move(val name: String, val type: String, val power: Int, val category: String)
    data class Pokemon(val name: String, val types: List<String>, val roles: Set<String>, val speed: Int?, val moves: List<Move>)
    data class Pairing(val own: String, val foe: String, val speedOrder: String, val bestMove: String, val moveScore: Int, val matchup: Int, val explanation: String)
    data class Action(val label: String, val score: Int, val risk: Int, val reason: String)
    data class Result(val pairings: List<Pairing>, val actions: List<Action>, val notes: List<String>)

    private val types = setOf("ノーマル","ほのお","みず","でんき","くさ","こおり","かくとう","どく","じめん","ひこう","エスパー","むし","いわ","ゴースト","ドラゴン","あく","はがね","フェアリー")
    private val strong = mapOf(
        "ノーマル" to setOf(""), "ほのお" to setOf("くさ","こおり","むし","はがね"), "みず" to setOf("ほのお","じめん","いわ"),
        "でんき" to setOf("みず","ひこう"), "くさ" to setOf("みず","じめん","いわ"), "こおり" to setOf("くさ","じめん","ひこう","ドラゴン"),
        "かくとう" to setOf("ノーマル","こおり","いわ","あく","はがね"), "どく" to setOf("くさ","フェアリー"), "じめん" to setOf("ほのお","でんき","どく","いわ","はがね"),
        "ひこう" to setOf("くさ","かくとう","むし"), "エスパー" to setOf("かくとう","どく"), "むし" to setOf("くさ","エスパー","あく"),
        "いわ" to setOf("ほのお","こおり","ひこう","むし"), "ゴースト" to setOf("エスパー","ゴースト"), "ドラゴン" to setOf("ドラゴン"),
        "あく" to setOf("エスパー","ゴースト"), "はがね" to setOf("こおり","いわ","フェアリー"), "フェアリー" to setOf("かくとう","ドラゴン","あく"))
    private val weak = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("ほのお","みず","いわ","ドラゴン"), "みず" to setOf("みず","くさ","ドラゴン"),
        "でんき" to setOf("でんき","くさ","ドラゴン"), "くさ" to setOf("ほのお","くさ","どく","ひこう","むし","ドラゴン","はがね"),
        "こおり" to setOf("ほのお","みず","こおり","はがね"), "かくとう" to setOf("どく","ひこう","エスパー","むし","フェアリー"),
        "どく" to setOf("どく","じめん","いわ","ゴースト"), "じめん" to setOf("くさ","むし"), "ひこう" to setOf("でんき","いわ","はがね"),
        "エスパー" to setOf("エスパー","はがね"), "むし" to setOf("ほのお","かくとう","どく","ひこう","ゴースト","はがね","フェアリー"),
        "いわ" to setOf("かくとう","じめん","はがね"), "ゴースト" to setOf("あく"), "ドラゴン" to setOf("はがね"),
        "あく" to setOf("かくとう","あく","フェアリー"), "はがね" to setOf("ほのお","みず","でんき","はがね"), "フェアリー" to setOf("ほのお","どく","はがね"))
    private val immune = mapOf("ノーマル" to setOf("ゴースト"),"でんき" to setOf("じめん"),"かくとう" to setOf("ゴースト"),"どく" to setOf("はがね"),"じめん" to setOf("ひこう"),"エスパー" to setOf("あく"),"ゴースト" to setOf("ノーマル"),"ドラゴン" to setOf("フェアリー"))

    fun analyze(ownRaw: String, foeRaw: String): Result {
        val own = parse(ownRaw); val foes = parse(foeRaw)
        if (own.isEmpty() || foes.isEmpty()) return Result(emptyList(), emptyList(), listOf("自分と相手の先発候補を1匹以上入力してください。", formatHelp()))
        val pairings = own.flatMap { a -> foes.map { f ->
            val best = a.moves.filter { it.power > 0 && it.type in types }.map { m -> m to moveScore(a, f, m) }.maxByOrNull { it.second }
            val matchup = matchup(a, f)
            val speed = when { a.speed == null || f.speed == null -> "素早さ未入力"; a.speed > f.speed -> "自分が先手目安"; a.speed < f.speed -> "相手が先手目安"; else -> "同速" }
            val moveName = best?.first?.name ?: "技情報不足"
            val moveVal = best?.second ?: 0
            Pairing(a.name, f.name, speed, moveName, moveVal, matchup,
                "技威力・タイプ相性${if (best != null) "・STAB" else "未評価"}と入力素早さを参考。実ダメージ/先手確定ではありません。")
        }}.sortedByDescending { it.moveScore + it.matchup * 2 + if (it.speedOrder == "自分が先手目安") 3 else 0 }.take(12)
        val best = pairings.firstOrNull()
        val ownMon = own.firstOrNull { it.name == best?.own }
        val actions = mutableListOf<Action>()
        if (best != null) actions += Action("${best.bestMove}で攻撃", 10 + best.moveScore + best.matchup, maxOf(0, -best.matchup), "最上位の相手先発候補 ${best.foe} に対する入力技の相対評価")
        if (ownMon?.moves?.any { it.category == "変化" || it.power == 0 } == true) actions += Action("変化技を検討", 7 + (ownMon.roles.size.coerceAtMost(3)), 4, "変化技が登録されています。技の効果・相手の妨害は未評価")
        actions += Action("交代を検討", 6 + (pairings.minOfOrNull { it.matchup } ?: 0), maxOf(0, -(pairings.minOfOrNull { it.matchup } ?: 0)) + 2, "控え候補との比較が必要。交代先の被ダメージは入力されていません")
        val speedKnown = own.any { it.speed != null } && foes.any { it.speed != null }
        return Result(pairings, actions.sortedByDescending { it.score }, listOf(
            "素早さは入力された数値の大小だけを比較。性格・努力値・ランク補正・天候・特性・持ち物・先制技・同速乱数は未反映。",
            "技評価は威力・タイプ相性・STABの簡易相対スコア。ダメージ乱数、命中、急所、能力ランク、耐久実数値は計算しません。",
            if (speedKnown) "素早さ比較は数値が入力された組み合わせのみ。" else "素早さ情報が不足しています。分かる範囲で入力すると比較できます。",
            "相手先発候補は入力された候補のみ。予測確率や勝率ではなく、候補比較の補助です。"
        ))
    }

    private fun parse(raw: String): List<Pokemon> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }; if (p.size < 2 || p[0].isBlank()) return@mapNotNull null
        val ts = p[1].split('/', '・', ',').map { it.trim() }.filter { it in types }.distinct().take(2)
        if (ts.isEmpty()) return@mapNotNull null
        val roles = p.getOrNull(2).orEmpty().split('/', '・', ',').map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val speed = p.getOrNull(3)?.toIntOrNull()?.takeIf { it > 0 }
        val moves = p.getOrNull(4).orEmpty().split(';').mapNotNull { rawMove ->
            val m = rawMove.split(':').map { it.trim() }; if (m.size < 3) null else {
                val power = m[2].toIntOrNull() ?: 0
                Move(m[0], m[1], power, m.getOrNull(3) ?: "物理")
            }
        }.take(4)
        Pokemon(p[0], ts, roles, speed, moves)
    }.distinctBy { it.name }.take(6)

    private fun multiplier(moveType: String, defender: Pokemon): Double {
        var v = 1.0
        defender.types.forEach { t -> v *= when {
            t in (immune[moveType] ?: emptySet()) -> 0.0
            t in (strong[moveType] ?: emptySet()) -> 2.0
            t in (weak[moveType] ?: emptySet()) -> 0.5
            else -> 1.0
        } }
        return v
    }
    private fun moveScore(a: Pokemon, d: Pokemon, m: Move): Int {
        if (m.power <= 0) return 0
        val stab = if (m.type in a.types) 1.5 else 1.0
        val mult = multiplier(m.type, d)
        return (m.power * stab * mult / 10.0).toInt().coerceAtMost(100)
    }
    private fun matchup(a: Pokemon, d: Pokemon): Int {
        val offense = a.types.map { t -> d.types.fold(0) { acc, target -> acc + when { target in (strong[t] ?: emptySet()) -> 2; target in (immune[t] ?: emptySet()) -> -3; target in (weak[t] ?: emptySet()) -> -1; else -> 0 } } }.maxOrNull() ?: 0
        val defense = d.types.map { t -> a.types.fold(0) { acc, target -> acc + when { target in (strong[t] ?: emptySet()) -> 2; target in (immune[t] ?: emptySet()) -> -2; target in (weak[t] ?: emptySet()) -> -1; else -> 0 } } }.maxOrNull() ?: 0
        return offense - defense
    }
    fun formatHelp() = "形式：名前|タイプ1/タイプ2|役割|素早さ|技名:タイプ:威力:分類;技2:タイプ:威力:分類\n例：ガブリアス|ドラゴン/じめん|先発/物理|169|じしん:じめん:100:物理;げきりん:ドラゴン:120:物理;かえんほうしゃ:ほのお:90:特殊"
}
