package jp.championsai.v6

/**
 * V26 bounded scenario-tree search. Each candidate line describes one possible own action,
 * the estimated resulting state, and the intended response to the opponent's next action.
 * It expands all six opponent action categories, then scores the supplied reply plan.
 * Scores are relative heuristic utilities, never calibrated win probabilities.
 */
object V26BranchSearchEngine {
    data class Candidate(
        val action: String, val ownHp: Int, val foeHp: Int, val field: String,
        val replyPlan: String, val ownHpAfterReply: Int, val foeHpAfterReply: Int,
        val replyField: String
    )
    data class Branch(
        val firstAction: String, val opponentAction: String, val probability: Int,
        val plannedReply: String, val secondOpponentMostLikely: String,
        val secondOpponentProbability: Int, val utility: Int, val explanation: String
    )
    data class RankedAction(val action: String, val expectedUtility: Int, val worstBranch: Int, val branches: Int)
    data class Result(val ranking: List<RankedAction>, val branches: List<Branch>, val bestLine: String, val notes: List<String>)

    fun parseCandidates(raw: String): List<Candidate> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }
        if (p.size < 8) return@mapNotNull null
        val own = p[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
        val foe = p[2].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
        val own2 = p[5].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
        val foe2 = p[6].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
        if (p[0].isBlank() || p[4].isBlank()) return@mapNotNull null
        Candidate(p[0], own, foe, p[3], p[4], own2, foe2, p[7])
    }.take(8)

    fun search(rawCandidates: String, revealedMoves: String, historicalCounts: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()): Result {
        val candidates = parseCandidates(rawCandidates)
        if (candidates.isEmpty()) return Result(emptyList(), emptyList(), "候補不足", listOf("8項目を | で区切った候補を1行以上入力してください。"))
        val branches = mutableListOf<Branch>()
        val scores = mutableListOf<RankedAction>()
        for (c in candidates) {
            val p1 = V21OpponentActionPredictor.predict(revealedMoves, c.ownHp, c.foeHp, c.field, historicalCounts)
            val local = mutableListOf<Branch>()
            for ((opp, chance) in p1.probabilities) {
                // Condition on the opponent's branch: a low own HP makes attacking more costly;
                // low foe HP makes preserving it via switching more plausible.
                val replyRisk = when (opp) {
                    V21OpponentActionPredictor.Action.ATTACK -> if (c.ownHp <= 25) 22 else 8
                    V21OpponentActionPredictor.Action.SWITCH -> if (c.foeHp <= 30) 5 else 0
                    V21OpponentActionPredictor.Action.SETUP -> if (c.ownHp <= 45) -18 else -10
                    V21OpponentActionPredictor.Action.RECOVER -> if (c.foeHp <= 35) -14 else -5
                    V21OpponentActionPredictor.Action.DISRUPT -> -9
                    V21OpponentActionPredictor.Action.HAZARD -> if (c.field.contains("ステロ") || c.field.contains("まきびし")) -3 else -8
                }
                val afterReply = V21OpponentActionPredictor.predict(revealedMoves, c.ownHpAfterReply,
                    c.foeHpAfterReply, c.replyField, historicalCounts)
                val second = afterReply.probabilities.maxByOrNull { it.value }
                val ownState = (c.ownHpAfterReply - if (opp == V21OpponentActionPredictor.Action.ATTACK) 12 else 0).coerceIn(0, 100)
                val foePressure = 100 - c.foeHpAfterReply
                val survival = ownState - 50
                val pressure = foePressure - 50
                val tempo = when (opp) {
                    V21OpponentActionPredictor.Action.SETUP, V21OpponentActionPredictor.Action.RECOVER -> -10
                    V21OpponentActionPredictor.Action.SWITCH -> 3
                    V21OpponentActionPredictor.Action.ATTACK -> 0
                    V21OpponentActionPredictor.Action.DISRUPT -> -6
                    V21OpponentActionPredictor.Action.HAZARD -> -4
                }
                val utility = (survival * 0.45 + pressure * 0.55 + tempo + replyRisk).toInt()
                val label = when (opp) {
                    V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
                    V21OpponentActionPredictor.Action.SWITCH -> "交代・対面操作"
                    V21OpponentActionPredictor.Action.SETUP -> "積み"
                    V21OpponentActionPredictor.Action.RECOVER -> "回復"
                    V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
                    V21OpponentActionPredictor.Action.HAZARD -> "設置"
                }
                local += Branch(c.action, label, chance, c.replyPlan, second?.key?.japaneseLabel() ?: "不明",
                    second?.value ?: 0, utility,
                    "相手の${label}分岐後に『${c.replyPlan}』を想定。次の相手候補は${second?.key?.japaneseLabel() ?: "不明"}。")
            }
            branches += local
            val expected = local.sumOf { it.utility * it.probability } / 100
            scores += RankedAction(c.action, expected, local.minOfOrNull { it.utility } ?: 0, local.size)
        }
        val ranked = scores.sortedWith(compareByDescending<RankedAction> { it.expectedUtility }.thenByDescending { it.worstBranch })
        val best = ranked.first()
        val bestBranches = branches.filter { it.firstAction == best.action }.sortedByDescending { it.probability }
        val top = bestBranches.firstOrNull()
        return Result(ranked, branches.sortedByDescending { it.probability },
            if (top != null) "${best.action} → 相手${top.opponentAction}(${top.probability}%) → ${top.plannedReply} → 次の相手${top.secondOpponentMostLikely}(${top.secondOpponentProbability}%)" else "分岐なし",
            listOf("各候補につき相手の6カテゴリを分岐し、分岐ごとに次の相手行動を再予測しています。",
                "期待スコアと最悪分岐で候補を順位付けします。スコアは相対的なヒューリスティック値で勝率ではありません。",
                "候補のHP・場・対応策は手入力の想定値です。正確なダメージ、交代先、速度、技選択、持ち物・特性・状態異常などを完全再現しません。",
                "相手の6カテゴリはルールベース確率です。確率は実測勝率・校正済みAI予測ではありません。"))
    }

    private fun V21OpponentActionPredictor.Action.japaneseLabel() = when (this) {
        V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
        V21OpponentActionPredictor.Action.SWITCH -> "交代・対面操作"
        V21OpponentActionPredictor.Action.SETUP -> "積み"
        V21OpponentActionPredictor.Action.RECOVER -> "回復"
        V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
        V21OpponentActionPredictor.Action.HAZARD -> "設置"
    }
}
