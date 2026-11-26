package jp.championsai.v6

/**
 * Conditional response planner. It re-estimates opponent choices after the user's selected action
 * and after a hypothetical follow-up. This is a transparent heuristic scenario tree, not a full
 * battle simulator or calibrated win-probability model.
 */
object V25ConditionalTurnAnalyzer {
    data class Input(
        val plannedAction: String,
        val ownHpAfterAction: Int,
        val foeHpAfterAction: Int,
        val revealedMoves: String,
        val resultingField: String,
        val ownFollowUp: String,
        val ownHpAfterFollowUp: Int,
        val foeHpAfterFollowUp: Int,
        val followUpField: String,
        val historicalCounts: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()
    )
    data class Response(val label: String, val probability: Int, val reason: String)
    data class Result(
        val firstResponses: List<Response>,
        val followUpResponses: List<Response>,
        val mostLikelyLine: String,
        val warnings: List<String>
    )

    fun analyze(input: Input): Result {
        val p1 = V21OpponentActionPredictor.predict(input.revealedMoves, input.ownHpAfterAction,
            input.foeHpAfterAction, input.resultingField, input.historicalCounts)
        // The second estimate deliberately uses the post-follow-up state and field, not the initial state.
        val p2 = V21OpponentActionPredictor.predict(input.revealedMoves, input.ownHpAfterFollowUp,
            input.foeHpAfterFollowUp, input.followUpField, input.historicalCounts)
        fun responses(p: V21OpponentActionPredictor.Prediction): List<Response> = p.probabilities.entries
            .sortedByDescending { it.value }.map { (a, chance) ->
                val label = when (a) {
                    V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
                    V21OpponentActionPredictor.Action.SWITCH -> "交代・対面操作"
                    V21OpponentActionPredictor.Action.SETUP -> "積み"
                    V21OpponentActionPredictor.Action.RECOVER -> "回復"
                    V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
                    V21OpponentActionPredictor.Action.HAZARD -> "設置"
                }
                val reason = when (a) {
                    V21OpponentActionPredictor.Action.ATTACK -> if ((input.ownHpAfterAction) <= 35) "こちらのHPが少なく、攻撃で処理を狙う可能性" else "基本行動として攻撃を選ぶ可能性"
                    V21OpponentActionPredictor.Action.SWITCH -> if (input.foeHpAfterAction <= 25) "相手HPが少なく、温存・対面操作を警戒" else "有利対面を作る交代・対面操作の可能性"
                    V21OpponentActionPredictor.Action.SETUP -> "公開技に積み技がある場合、起点化を警戒"
                    V21OpponentActionPredictor.Action.RECOVER -> "回復技が公開済みでHPが減っている場合に注意"
                    V21OpponentActionPredictor.Action.DISRUPT -> "状態異常・行動制限技による妨害を警戒"
                    V21OpponentActionPredictor.Action.HAZARD -> "設置技による場作りを警戒"
                }
                Response(label, chance, reason)
            }
        val r1 = responses(p1)
        val r2 = responses(p2)
        val top1 = r1.firstOrNull()
        val top2 = r2.firstOrNull()
        val warnings = listOf(
            "1段目は『${input.plannedAction}』を実行した後のHP・場の状態を使って予測しています。",
            "2段目は『${input.ownFollowUp}』を続けた後の状態から、相手の行動をもう一度予測しています。",
            "各段階の確率は公開技・HP・場の情報からのルールベース推定。相手の控え、未公開技、交代先、ダメージ乱数を完全には再現しません。",
            "2段階目の予測は、1段階目の相手行動が確定した場合の分岐を個別展開する完全なゲーム木ではなく、入力した想定状態に対する再予測です。"
        )
        return Result(r1, r2,
            if (top1 != null && top2 != null) "${input.plannedAction} → 相手は${top1.label}（${top1.probability}%が最多）→ ${input.ownFollowUp} → 次の相手は${top2.label}（${top2.probability}%が最多）"
            else "入力情報不足", warnings)
    }
}
