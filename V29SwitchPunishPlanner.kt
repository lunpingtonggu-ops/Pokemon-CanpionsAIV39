package jp.championsai.v6

/**
 * V29: compares actions that punish an opponent switch with actions that are safer if it stays.
 * Inputs are manual estimates. Scores are relative heuristics, never win percentages.
 */
object V29SwitchPunishPlanner {
    data class Bench(val name: String, val matchup: Int, val hp: Int, val role: String, val tendency: Int)
    data class Action(val name: String, val stayScore: Int, val risk: Int, val tempo: Int, val vsBench: Map<String, Int>)
    data class Target(val name: String, val probability: Int, val reason: String)
    data class Branch(val action: String, val target: String, val targetProbability: Int, val score: Int)
    data class Ranked(val action: String, val expected: Int, val worst: Int, val stayScore: Int, val punishScore: Int)
    data class Result(val switchProbability: Int, val targets: List<Target>, val ranking: List<Ranked>, val branches: List<Branch>, val bestLine: String, val notes: List<String>)

    fun analyze(benchRaw: String, actionsRaw: String, revealedMoves: String, ownHp: Int, foeHp: Int, field: String = "", history: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()): Result {
        val bench = benchRaw.lines().mapNotNull { line ->
            val p = line.split('|').map(String::trim)
            if (p.size < 5 || p[0].isBlank()) return@mapNotNull null
            val matchup = p[1].toIntOrNull()?.takeIf { it in -50..50 } ?: return@mapNotNull null
            val hp = p[2].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
            val tendency = p[4].toIntOrNull()?.takeIf { it in -20..20 } ?: return@mapNotNull null
            Bench(p[0], matchup, hp, p[3], tendency)
        }.take(5)
        val actions = actionsRaw.lines().mapNotNull { line ->
            val p = line.split('|').map(String::trim)
            if (p.size != 5 || p[0].isBlank()) return@mapNotNull null
            val stay = p[1].toIntOrNull()?.takeIf { it in -50..50 } ?: return@mapNotNull null
            val risk = p[2].toIntOrNull()?.takeIf { it in -30..30 } ?: return@mapNotNull null
            val tempo = p[3].toIntOrNull()?.takeIf { it in -20..20 } ?: return@mapNotNull null
            val scores = p[4].split(',').mapNotNull { token ->
                val pair = token.split(':').map(String::trim)
                if (pair.size != 2 || pair[0].isBlank()) null else pair[1].toIntOrNull()?.takeIf { it in -50..50 }?.let { pair[0] to it }
            }.toMap()
            Action(p[0], stay, risk, tempo, scores)
        }.take(8)
        if (bench.isEmpty() || actions.isEmpty() || ownHp !in 0..100 || foeHp !in 0..100) {
            return Result(0, emptyList(), emptyList(), emptyList(), "入力不足", listOf(
                "相手控え：名前|現在の対面相性(-50〜50)|HP|役割|交代傾向(-20〜20)",
                "自分の行動：行動名|相手が居座る場合の評価(-50〜50)|リスク(-30〜30)|テンポ(-20〜20)|相手控え名:交代読み評価,...",
                "例：れいとうビーム|10|5|8|カイリュー:40,ドヒドイデ:-10"
            ))
        }
        val prior = V21OpponentActionPredictor.predict(revealedMoves, ownHp, foeHp, field, history)
        val switchChance = prior.probabilities[V21OpponentActionPredictor.Action.SWITCH] ?: 0
        val weighted = bench.map { b ->
            val roleBonus = when {
                b.role.contains("受け") || b.role.contains("壁") -> 4
                b.role.contains("積み") || b.role.contains("エース") -> 3
                b.role.contains("高速") || b.role.contains("スカーフ") -> 2
                else -> 0
            }
            val weight = (25 + b.matchup + b.tendency + roleBonus + (b.hp - 50) / 10).coerceAtLeast(1)
            b to weight
        }
        val totalWeight = weighted.sumOf { it.second }.coerceAtLeast(1)
        val targets = weighted.mapIndexed { i, pair ->
            val (b, w) = pair
            val prob = if (i == weighted.lastIndex) 0 else w * 100 / totalWeight
            Target(b.name, prob, "相性${b.matchup}・HP${b.hp}%・${b.role.ifBlank { "役割不明" }}")
        }.toMutableList()
        if (targets.isNotEmpty()) targets[targets.lastIndex] = targets.last().copy(probability = 100 - targets.sumOf { it.probability })
        val branches = mutableListOf<Branch>()
        val ranking = actions.map { action ->
            val targetScores = weighted.map { (b, weight) ->
                val base = action.vsBench[b.name] ?: action.stayScore
                val score = (base - action.risk + action.tempo).coerceIn(-100, 100)
                branches += Branch(action.name, b.name, weight * 100 / totalWeight, score)
                score to weight
            }
            val punish = targetScores.sumOf { (score, weight) -> score * weight } / totalWeight
            val expected = ((100 - switchChance) * action.stayScore + switchChance * punish) / 100
            val worst = minOf(action.stayScore, targetScores.minOfOrNull { it.first } ?: action.stayScore)
            Ranked(action.name, expected, worst, action.stayScore, punish)
        }.sortedWith(compareByDescending<Ranked> { it.expected * 2 + it.worst }.thenByDescending { it.worst })
        val best = ranking.first()
        val mostLikelyTarget = targets.maxByOrNull { it.probability }
        val line = "${best.action} → 相手の交代確率推定${switchChance}% → ${mostLikelyTarget?.name ?: "控え不明"}を含む交代先候補を考慮（期待評価${best.expected}／最悪${best.worst}）"
        return Result(switchChance, targets.sortedByDescending { it.probability }, ranking, branches, line, listOf(
            "相手の交代確率は公開技・HP・場・任意の行動履歴からV21のルールベース予測を利用しています。",
            "相手が居座る場合の評価と、控え候補へ交代した場合の評価を、交代確率で加重して比較します。",
            "各行動の控え名:評価はユーザーが入力する仮定値です。未入力の相手控えは居座り評価を代用します。",
            "相手控え候補の比率は交代が起きた場合の相対的な候補配分であり、実際の交代確率や勝率ではありません。",
            "タイプ相性・技威力・素早さ・特性・持ち物・ダメージ乱数・相手の実際の選択を完全再現するものではありません。"
        ))
    }
}
