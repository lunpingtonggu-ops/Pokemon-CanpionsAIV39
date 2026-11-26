package jp.championsai.v6

/**
 * V37: evaluates a user-described line through two consecutive opponent-response layers.
 * Action distributions come from V21's explainable heuristic prior, re-run after each branch.
 * All line values are user estimates; scores are relative heuristics, never win probabilities.
 */
object V37SequentialBranchPlanner {
    data class Candidate(
        val firstAction: String,
        val ownHpAfter: Int,
        val foeHpAfter: Int,
        val followUp: String,
        val followUpValue: Int,
        val attackExposure: Int,
        val switchExposure: Int,
        val setupExposure: Int
    )
    data class Branch(
        val firstReply: String,
        val probability: Int,
        val secondReply: String,
        val secondProbability: Int,
        val score: Int,
        val explanation: String
    )
    data class Ranked(
        val firstAction: String,
        val followUp: String,
        val total: Int,
        val expectedFirst: Int,
        val expectedSecond: Int,
        val worst: Int,
        val branches: List<Branch>
    )
    data class Result(
        val ranking: List<Ranked>,
        val firstPrediction: V21OpponentActionPredictor.Prediction?,
        val bestLine: String,
        val notes: List<String>
    )

    fun analyze(
        candidatesRaw: String,
        revealedMoves: String,
        ownHp: Int,
        foeHp: Int,
        field: String = "",
        history: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()
    ): Result {
        val candidates = candidatesRaw.lines().mapNotNull(::parseCandidate).take(8)
        if (candidates.isEmpty() || ownHp !in 1..100 || foeHp !in 1..100) {
            return Result(emptyList(), null, "入力不足", listOf(
                "候補を1行ずつ入力してください（最大8候補）。",
                "形式：最初の行動|その後の自分HP%|相手HP%|次に自分が使う行動|次手の価値(-30〜30)|攻撃への弱さ(0〜30)|交代への弱さ(0〜30)|積みへの弱さ(0〜30)",
                "例：高火力技で居座る|72|48|先制技で詰める|18|8|12|10"
            ))
        }
        val first = V21OpponentActionPredictor.predict(revealedMoves, ownHp, foeHp, field, history)
        val ranked = candidates.map { c ->
            val branches = mutableListOf<Branch>()
            var expectedFirst = 0
            var expectedSecond = 0
            var probabilityTotal = 0
            val firstWorst = mutableListOf<Int>()
            V21OpponentActionPredictor.Action.values().forEach { reply ->
                val p1 = first.probabilities[reply] ?: 0
                if (p1 <= 0) return@forEach
                val exposure = exposure(c, reply)
                val afterFirst = (c.followUpValue - exposure + positionBonus(reply)).coerceIn(-70, 70)
                val stateOwnHp = adjustedOwnHp(c.ownHpAfter, reply, exposure)
                val stateFoeHp = adjustedFoeHp(c.foeHpAfter, reply)
                val branchField = "$field / 1段目の相手行動:${label(reply)} / 自分の次手:${c.followUp}"
                val second = V21OpponentActionPredictor.predict(revealedMoves, stateOwnHp, stateFoeHp, branchField, history)
                val secondExpected = V21OpponentActionPredictor.Action.values().sumOf { next ->
                    val p2 = second.probabilities[next] ?: 0
                    val penalty = secondPenalty(next, stateOwnHp)
                    p2 * (c.followUpValue - penalty + positionBonus(next))
                } / 100
                val combined = ((afterFirst * 55 + secondExpected * 45) / 100).coerceIn(-100, 100)
                expectedFirst += afterFirst * p1
                expectedSecond += secondExpected * p1
                probabilityTotal += p1
                firstWorst += combined
                val mostLikelySecond = second.probabilities.maxByOrNull { it.value }
                branches += Branch(
                    label(reply), p1, mostLikelySecond?.key?.let(::label) ?: "不明",
                    mostLikelySecond?.value ?: 0, combined,
                    "1段目${label(reply)}後：自分HP目安${stateOwnHp}%・相手HP目安${stateFoeHp}%。次手「${c.followUp}」後の2段目予測も反映"
                )
            }
            val exp1 = if (probabilityTotal > 0) expectedFirst / probabilityTotal else 0
            val exp2 = if (probabilityTotal > 0) expectedSecond / probabilityTotal else 0
            val worst = firstWorst.minOrNull() ?: -100
            val total = ((exp1 * 45 + exp2 * 55) / 100).coerceIn(-100, 100)
            Ranked(c.firstAction, c.followUp, total, exp1, exp2, worst, branches.sortedByDescending { it.probability })
        }.sortedWith(compareByDescending<Ranked> { it.total * 2 + it.worst }.thenByDescending { it.worst })
        val best = ranked.first()
        return Result(ranked, first,
            "${best.firstAction} → 相手の反応を分岐 → ${best.followUp} → さらに相手の反応を再予測（総合 ${best.total}／最悪分岐 ${best.worst}）",
            listOf(
                "1段目・2段目の相手行動分布はV21のルールベース予測を各仮想盤面で再計算しています。公開技・HP・場の文字情報が主な手掛かりです。",
                "各候補の行動後HP、次の行動、次手価値、各行動への弱さはユーザー入力の仮定値です。相手の実際の交代先・技・ダメージを自動で完全再現しません。",
                "相手の各分岐後は代表HPを簡易補正して次段を再予測します。全ポケモン・全技を展開する完全なゲーム木探索ではありません。",
                "総合点・期待点・最悪分岐は相対スコアであり、勝率や最善手の保証ではありません。情報不足なら候補の入力を増やしてください。"
            ))
    }

    private fun parseCandidate(line: String): Candidate? {
        val p = line.split('|').map(String::trim)
        if (p.size != 8 || p[0].isBlank() || p[3].isBlank()) return null
        val ownHp = p[1].toIntOrNull() ?: return null
        val foeHp = p[2].toIntOrNull() ?: return null
        val nums = p.drop(4).map { it.toIntOrNull() ?: return null }
        if (ownHp !in 1..100 || foeHp !in 0..100 || nums[0] !in -30..30 || nums[1] !in 0..30 || nums[2] !in 0..30 || nums[3] !in 0..30) return null
        return Candidate(p[0], ownHp, foeHp, p[3], nums[0], nums[1], nums[2], nums[3])
    }

    private fun exposure(c: Candidate, action: V21OpponentActionPredictor.Action) = when (action) {
        V21OpponentActionPredictor.Action.ATTACK -> c.attackExposure
        V21OpponentActionPredictor.Action.SWITCH, V21OpponentActionPredictor.Action.HAZARD -> c.switchExposure
        V21OpponentActionPredictor.Action.SETUP, V21OpponentActionPredictor.Action.RECOVER -> c.setupExposure / 2
        V21OpponentActionPredictor.Action.DISRUPT -> (c.attackExposure + c.setupExposure) / 2
    }
    private fun adjustedOwnHp(hp: Int, action: V21OpponentActionPredictor.Action, exposure: Int) =
        (hp - if (action == V21OpponentActionPredictor.Action.ATTACK) (exposure / 2 + 5) else if (action == V21OpponentActionPredictor.Action.DISRUPT) 3 else 0).coerceIn(0, 100)
    private fun adjustedFoeHp(hp: Int, action: V21OpponentActionPredictor.Action) =
        (hp - if (action == V21OpponentActionPredictor.Action.ATTACK) 0 else 2).coerceIn(0, 100)
    private fun secondPenalty(action: V21OpponentActionPredictor.Action, ownHp: Int) = when (action) {
        V21OpponentActionPredictor.Action.ATTACK -> if (ownHp <= 25) 18 else 12
        V21OpponentActionPredictor.Action.SWITCH -> 5
        V21OpponentActionPredictor.Action.SETUP -> 10
        V21OpponentActionPredictor.Action.RECOVER -> 8
        V21OpponentActionPredictor.Action.DISRUPT -> 9
        V21OpponentActionPredictor.Action.HAZARD -> 6
    }
    private fun positionBonus(action: V21OpponentActionPredictor.Action) = when (action) {
        V21OpponentActionPredictor.Action.ATTACK -> 0
        V21OpponentActionPredictor.Action.SWITCH -> 2
        V21OpponentActionPredictor.Action.SETUP -> 3
        V21OpponentActionPredictor.Action.RECOVER -> -1
        V21OpponentActionPredictor.Action.DISRUPT -> -1
        V21OpponentActionPredictor.Action.HAZARD -> 1
    }
    private fun label(action: V21OpponentActionPredictor.Action) = when (action) {
        V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
        V21OpponentActionPredictor.Action.SWITCH -> "交代"
        V21OpponentActionPredictor.Action.SETUP -> "積み"
        V21OpponentActionPredictor.Action.RECOVER -> "回復"
        V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
        V21OpponentActionPredictor.Action.HAZARD -> "設置"
    }
    fun formatHelp() = "1行1候補・最大8行。形式：最初の行動|その後の自分HP%|相手HP%|次に自分が使う行動|次手の価値(-30〜30)|攻撃への弱さ(0〜30)|交代への弱さ(0〜30)|積みへの弱さ(0〜30)。例：高火力技で居座る|72|48|先制技で詰める|18|8|12|10"
}
