package jp.championsai.v6

/**
 * V30: ranks manually-described three-turn plans by opponent-action branches.
 * All values are relative heuristic scores, not win probabilities or a battle simulator.
 */
object V30WinPathPlanner {
    data class Plan(
        val name: String,
        val turnScores: List<Int>,
        val attackExposure: Int,
        val switchExposure: Int,
        val setupExposure: Int,
        val winPath: Int
    )
    data class TurnResult(val turn: Int, val expected: Int, val worst: Int, val dominantReply: String)
    data class Ranked(val name: String, val total: Int, val worst: Int, val winPath: Int, val turns: List<TurnResult>)
    data class Result(val ranking: List<Ranked>, val opponent: Map<V21OpponentActionPredictor.Action, Int>, val bestLine: String, val notes: List<String>)

    fun analyze(plansRaw: String, revealedMoves: String, ownHp: Int, foeHp: Int, field: String = "", history: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()): Result {
        val plans = plansRaw.lines().mapNotNull { line ->
            val p = line.split('|').map(String::trim)
            if (p.size != 8 || p[0].isBlank()) return@mapNotNull null
            val nums = p.drop(1).map { it.toIntOrNull() ?: return@mapNotNull null }
            if (nums[0] !in -50..50 || nums[1] !in -50..50 || nums[2] !in -50..50 || nums[3] !in 0..20 || nums[4] !in 0..20 || nums[5] !in 0..20 || nums[6] !in -20..20) return@mapNotNull null
            Plan(p[0], nums.take(3), nums[3], nums[4], nums[5], nums[6])
        }.take(8)
        if (plans.isEmpty() || ownHp !in 0..100 || foeHp !in 0..100) {
            return Result(emptyList(), emptyMap(), "入力不足", listOf(
                "3ターンのプランを1行ずつ入力してください（最大8プラン）。",
                "形式：プラン名|1手目評価|2手目評価|3手目評価|攻撃への弱さ|交代への弱さ|積みへの弱さ|勝ち筋貢献",
                "評価は-50〜50、弱さは0〜20、勝ち筋貢献は-20〜20。例：対面維持|15|10|20|5|8|12|15"
            ))
        }
        val prediction = V21OpponentActionPredictor.predict(revealedMoves, ownHp, foeHp, field, history)
        val probs = prediction.probabilities
        val ranking = plans.map { plan ->
            val turnResults = plan.turnScores.mapIndexed { index, base ->
                val branches = V21OpponentActionPredictor.Action.values().map { action ->
                    val exposure = when (action) {
                        V21OpponentActionPredictor.Action.ATTACK -> plan.attackExposure
                        V21OpponentActionPredictor.Action.SWITCH -> plan.switchExposure
                        V21OpponentActionPredictor.Action.SETUP -> plan.setupExposure
                        V21OpponentActionPredictor.Action.RECOVER -> plan.setupExposure / 2
                        V21OpponentActionPredictor.Action.DISRUPT -> (plan.attackExposure + plan.setupExposure) / 2
                        V21OpponentActionPredictor.Action.HAZARD -> plan.switchExposure / 2
                    }
                    val score = (base - exposure).coerceIn(-70, 70)
                    action to score
                }
                val expected = branches.sumOf { (a, score) -> score * (probs[a] ?: 0) } / 100
                val worst = branches.minOf { it.second }
                val dominant = probs.maxByOrNull { it.value }?.key?.let(::label) ?: "不明"
                TurnResult(index + 1, expected, worst, dominant)
            }
            val weights = listOf(100, 70, 45)
            val weighted = turnResults.mapIndexed { i, t -> t.expected * weights[i] }.sum() / weights.sum()
            val survivalPenalty = if (ownHp <= 25) 8 else if (ownHp <= 45) 4 else 0
            val total = (weighted + plan.winPath - survivalPenalty).coerceIn(-100, 100)
            val worst = (turnResults.minOf { it.worst } + plan.winPath / 2 - survivalPenalty).coerceIn(-100, 100)
            Ranked(plan.name, total, worst, plan.winPath, turnResults)
        }.sortedWith(compareByDescending<Ranked> { it.total * 2 + it.worst }.thenByDescending { it.worst })
        val best = ranking.first()
        val line = "${best.name}：3ターン加重評価 ${best.total}／最悪分岐 ${best.worst}。勝ち筋貢献 ${best.winPath} を反映"
        return Result(ranking, probs, line, listOf(
            "相手の行動分布は公開技・HP・場・任意の履歴からV21のルールベース予測を利用します。",
            "各ターンの評価と、攻撃・交代・積みに対する弱さ、勝ち筋貢献はユーザー入力の仮定値です。",
            "3ターンを重み付けして比較しますが、実際の技選択・ダメージ・交代先・素早さ・状態変化をターンごとに完全シミュレーションしていません。",
            "期待評価・最悪分岐は相対スコアであり、勝率や勝利保証ではありません。情報が不足する場合は入力を増やしてください。"
        ))
    }

    private fun label(action: V21OpponentActionPredictor.Action) = when (action) {
        V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
        V21OpponentActionPredictor.Action.SWITCH -> "交代"
        V21OpponentActionPredictor.Action.SETUP -> "積み"
        V21OpponentActionPredictor.Action.RECOVER -> "回復"
        V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
        V21OpponentActionPredictor.Action.HAZARD -> "設置"
    }
}
