package jp.championsai.v6

/**
 * V27: response choice is selected separately inside each first opponent-action branch.
 * Input rows: openingAction|ownHp|foeHp|field|replyAction|ownHpAfterReply|foeHpAfterReply|fieldAfterReply
 * Add 1-4 reply groups (4 fields each) to each row. HP values are user-entered hypothetical values.
 * All scores are relative heuristics, not calibrated win probabilities.
 */
object V27AdaptiveReplySearch {
    data class Reply(val action: String, val ownHp: Int, val foeHp: Int, val field: String)
    data class Candidate(val opening: String, val ownHp: Int, val foeHp: Int, val field: String, val replies: List<Reply>)
    data class BranchChoice(
        val opening: String, val opponentFirst: String, val firstProbability: Int,
        val chosenReply: String, val secondOpponent: String, val secondProbability: Int,
        val branchScore: Int, val alternatives: List<String>
    )
    data class Ranked(val opening: String, val expectedScore: Int, val worstCase: Int, val branches: Int)
    data class Result(val ranking: List<Ranked>, val choices: List<BranchChoice>, val bestLine: String, val notes: List<String>)

    fun parse(raw: String): List<Candidate> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map(String::trim)
        if (p.size < 8 || (p.size - 4) % 4 != 0 || p.size > 20) return@mapNotNull null
        fun hp(i: Int) = p.getOrNull(i)?.toIntOrNull()?.takeIf { it in 0..100 }
        val own = hp(1) ?: return@mapNotNull null
        val foe = hp(2) ?: return@mapNotNull null
        if (p[0].isBlank() || p[3].isBlank()) return@mapNotNull null
        val replies = (4 until p.size step 4).map { i ->
            val a = p[i]
            val oh = hp(i + 1)
            val fh = hp(i + 2)
            val field = p[i + 3]
            if (a.isBlank() || oh == null || fh == null) return@mapNotNull null
            Reply(a, oh, fh, field)
        }
        Candidate(p[0], own, foe, p[3], replies)
    }.take(8)

    fun search(raw: String, revealedMoves: String, history: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()): Result {
        val candidates = parse(raw)
        if (candidates.isEmpty()) return Result(emptyList(), emptyList(), "候補不足", listOf("各行は8項目以上・4項目単位。最大4つの対応策を入力してください。"))
        val allChoices = mutableListOf<BranchChoice>()
        val ranking = candidates.map { c ->
            val first = V21OpponentActionPredictor.predict(revealedMoves, c.ownHp, c.foeHp, c.field, history)
            val branchChoices = first.probabilities.map { (opp, probability) ->
                val scoredReplies = c.replies.map { reply ->
                    val ownAfter = (reply.ownHp - firstBranchDamage(opp, c.ownHp)).coerceIn(0, 100)
                    val foeAfter = (reply.foeHp + firstBranchHealing(opp, c.foeHp)).coerceIn(0, 100)
                    val second = V21OpponentActionPredictor.predict(revealedMoves, ownAfter, foeAfter, reply.field, history)
                    val expectedSecond = second.probabilities.entries.sumOf { (a, p) -> p * secondTurnUtility(a, ownAfter, foeAfter) } / 100
                    val worstSecond = second.probabilities.keys.minOfOrNull { secondTurnUtility(it, ownAfter, foeAfter) } ?: -50
                    val score = (expectedSecond * 0.8 + worstSecond * 0.2).toInt() + tempoBonus(opp)
                    Triple(reply, score, second)
                }.sortedByDescending { it.second }
                val best = scoredReplies.first()
                val topSecond = best.third.probabilities.maxByOrNull { it.value }
                BranchChoice(c.opening, opp.label(), probability, best.first.action,
                    topSecond?.key?.label() ?: "不明", topSecond?.value ?: 0, best.second,
                    scoredReplies.drop(1).map { "${it.first.action}(${it.second})" })
            }
            allChoices += branchChoices
            val expected = branchChoices.sumOf { it.branchScore * it.firstProbability } / 100
            Ranked(c.opening, expected, branchChoices.minOfOrNull { it.branchScore } ?: 0, branchChoices.size)
        }.sortedWith(compareByDescending<Ranked> { it.expectedScore }.thenByDescending { it.worstCase })
        val best = ranking.first()
        val line = allChoices.filter { it.opening == best.opening }.maxByOrNull { it.firstProbability }
        val bestLine = if (line == null) "分岐なし" else
            "${best.opening} → 相手${line.opponentFirst}(${line.firstProbability}%) → 状況別に${line.chosenReply} → 次の相手${line.secondOpponent}(${line.secondProbability}%)"
        return Result(ranking, allChoices.sortedByDescending { it.firstProbability }, bestLine, listOf(
            "相手の最初の行動カテゴリごとに、自分の対応策候補を個別評価し、その分岐で最も良い対応策を選びます。",
            "対応策の後に相手の行動分布を再計算し、期待値80%＋最悪ケース20%で対応策を比較します。",
            "相手の初手分岐によるHP補正は簡易ルールです（攻撃時の被害など）。技ごとの正確なダメージ計算ではありません。",
            "HP・盤面・対応策後の状態は手入力の仮定です。相手の控え・技選択・速度・急所・状態異常・持ち物・特性を完全再現しません。",
            "表示スコアは相対的なヒューリスティック評価で、勝率や勝利保証ではありません。予測確率も実測・校正済みではありません。"
        ))
    }

    private fun firstBranchDamage(a: V21OpponentActionPredictor.Action, ownHp: Int) = when (a) {
        V21OpponentActionPredictor.Action.ATTACK -> if (ownHp <= 30) 20 else 12
        V21OpponentActionPredictor.Action.DISRUPT -> 2
        V21OpponentActionPredictor.Action.HAZARD -> 3
        else -> 0
    }
    private fun firstBranchHealing(a: V21OpponentActionPredictor.Action, foeHp: Int) = when (a) {
        V21OpponentActionPredictor.Action.RECOVER -> minOf(18, 100 - foeHp)
        else -> 0
    }
    private fun secondTurnUtility(a: V21OpponentActionPredictor.Action, ownHp: Int, foeHp: Int): Int {
        val survival = ownHp - 50
        val pressure = 50 - foeHp
        val risk = when (a) {
            V21OpponentActionPredictor.Action.ATTACK -> if (ownHp <= 25) -24 else -12
            V21OpponentActionPredictor.Action.SETUP -> -14
            V21OpponentActionPredictor.Action.RECOVER -> -10
            V21OpponentActionPredictor.Action.DISRUPT -> -8
            V21OpponentActionPredictor.Action.HAZARD -> -5
            V21OpponentActionPredictor.Action.SWITCH -> 2
        }
        return (survival * 0.45 + pressure * 0.55 + risk).toInt()
    }
    private fun tempoBonus(a: V21OpponentActionPredictor.Action) = when (a) {
        V21OpponentActionPredictor.Action.ATTACK -> 0
        V21OpponentActionPredictor.Action.SWITCH -> 2
        V21OpponentActionPredictor.Action.SETUP -> -8
        V21OpponentActionPredictor.Action.RECOVER -> -6
        V21OpponentActionPredictor.Action.DISRUPT -> -4
        V21OpponentActionPredictor.Action.HAZARD -> -3
    }
    private fun V21OpponentActionPredictor.Action.label() = when (this) {
        V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
        V21OpponentActionPredictor.Action.SWITCH -> "交代・対面操作"
        V21OpponentActionPredictor.Action.SETUP -> "積み"
        V21OpponentActionPredictor.Action.RECOVER -> "回復"
        V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
        V21OpponentActionPredictor.Action.HAZARD -> "設置"
    }
}
