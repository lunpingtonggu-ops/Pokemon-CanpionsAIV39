package jp.championsai.v6

import kotlin.math.max
import kotlin.math.min

/** Two-ply, bounded expectimax-style comparison for singles. Scores are relative utilities, never win rates. */
object V21MultiTurnSearchEngine {
    data class SwitchCandidate(
        val name: String,
        val matchup: Int,
        val incomingDamage: Int,
        val entryCost: Int = 0
    )
    data class Input(
        val ownHp: Int?,
        val foeHp: Int?,
        val incomingDamageIfStay: Int?,
        val ownDamageToFoe: Int?,
        val stayPressure: Int?,
        val defaultSwitchDamage: Int?,
        val defaultSwitchMatchup: Int?,
        val switchCandidates: List<SwitchCandidate>,
        val revealedFoeMoves: String,
        val field: String = "",
        val historicalActionCounts: Map<V21OpponentActionPredictor.Action, Int> = emptyMap()
    )
    data class OptionResult(val action: String, val expectedScore: Double, val worstBranch: Int, val explanation: List<String>)
    data class Result(
        val recommendation: String,
        val options: List<OptionResult>,
        val prediction: V21OpponentActionPredictor.Prediction,
        val horizon: String,
        val confidence: String,
        val notes: List<String>
    )

    private data class Branch(val action: V21OpponentActionPredictor.Action, val p: Int)

    fun parseSwitchCandidates(raw: String, fallbackDamage: Int?, fallbackMatchup: Int?): List<SwitchCandidate> {
        val parsed = raw.lineSequence().mapNotNull { line ->
            val p = line.split('|').map { it.trim() }
            if (p.size < 3 || p[0].isBlank()) null else {
                val matchup = p[1].toIntOrNull()?.coerceIn(-50, 50) ?: return@mapNotNull null
                val damage = p[2].toIntOrNull()?.coerceIn(0, 100) ?: return@mapNotNull null
                val cost = p.getOrNull(3)?.toIntOrNull()?.coerceIn(0, 40) ?: 0
                SwitchCandidate(p[0], matchup, damage, cost)
            }
        }.distinctBy { it.name }.toList()
        if (parsed.isNotEmpty()) return parsed.take(6)
        if (fallbackDamage != null && fallbackMatchup != null) {
            return listOf(SwitchCandidate("入力した交代先", fallbackMatchup, fallbackDamage, 0))
        }
        return emptyList()
    }

    fun evaluate(input: Input): Result {
        val prediction = V21OpponentActionPredictor.predict(input.revealedFoeMoves, input.ownHp, input.foeHp, input.field, input.historicalActionCounts)
        val notes = mutableListOf<String>()
        val requiredMissing = mutableListOf<String>()
        if (input.incomingDamageIfStay == null) requiredMissing += "居座り時の被ダメージ"
        if (input.ownDamageToFoe == null) requiredMissing += "こちらの攻撃ダメージ"
        if (input.stayPressure == null) requiredMissing += "居座り時の圧力"
        if (input.switchCandidates.isEmpty()) requiredMissing += "交代先候補（相性・被ダメージ）"
        if (requiredMissing.isNotEmpty()) {
            return Result("まだ推奨を断定しない（入力不足）", emptyList(), prediction, "2ターン評価は未実施", "低", listOf(
                "不足：${requiredMissing.joinToString("、")}",
                "交代候補は1行ずつ『ポケモン名|対面評価(-50〜50)|交代時被ダメージ％|設置技等の追加負荷％』で入力。",
                "相手の公開技：${input.revealedFoeMoves.ifBlank { "未入力" }}",
                "公開技とHPから行動確率を推定しますが、未公開技・相手の癖は分かりません。"
            ))
        }
        val probabilities = prediction.probabilities
        val branches = probabilities.map { Branch(it.key, it.value) }.filter { it.p > 0 }
        val attackDamage = input.incomingDamageIfStay!!.coerceIn(0, 100)
        val ownAttack = input.ownDamageToFoe!!.coerceIn(0, 100)
        val pressure = input.stayPressure!!.coerceIn(0, 50)
        val ownHp = (input.ownHp ?: 100).coerceIn(1, 100)
        val foeHp = (input.foeHp ?: 100).coerceIn(1, 100)

        fun scoreStay(b: Branch): Int {
            val killBonus = if (ownAttack >= foeHp) 42 else 0
            val danger = if (attackDamage >= ownHp) 38 else 0
            return when (b.action) {
                V21OpponentActionPredictor.Action.ATTACK -> pressure + ownAttack / 2 + killBonus - attackDamage * 9 / 10 - danger
                V21OpponentActionPredictor.Action.SWITCH -> pressure + ownAttack / 3 + 5
                V21OpponentActionPredictor.Action.SETUP -> pressure + ownAttack / 2 + killBonus - 24
                V21OpponentActionPredictor.Action.RECOVER -> ownAttack + pressure / 2 - 8
                V21OpponentActionPredictor.Action.DISRUPT -> pressure + ownAttack / 3 - 18
                V21OpponentActionPredictor.Action.HAZARD -> pressure + ownAttack / 3 - 14
            }
        }
        fun scoreSwitch(candidate: SwitchCandidate, b: Branch): Int {
            val damage = (candidate.incomingDamage + candidate.entryCost).coerceIn(0, 100)
            val lethal = if (damage >= ownHp) 38 else 0
            return when (b.action) {
                V21OpponentActionPredictor.Action.ATTACK -> candidate.matchup - damage * 4 / 5 - lethal + 5
                V21OpponentActionPredictor.Action.SWITCH -> candidate.matchup - candidate.entryCost + 3
                V21OpponentActionPredictor.Action.SETUP -> candidate.matchup - 22 - candidate.entryCost
                V21OpponentActionPredictor.Action.RECOVER -> candidate.matchup - 8 - candidate.entryCost
                V21OpponentActionPredictor.Action.DISRUPT -> candidate.matchup - 15 - candidate.entryCost
                V21OpponentActionPredictor.Action.HAZARD -> candidate.matchup - 12 - candidate.entryCost
            }
        }
        fun secondTurnValue(action: V21OpponentActionPredictor.Action, switch: SwitchCandidate?): Int {
            // A conservative positional continuation term. It intentionally avoids claiming exact move-tree simulation.
            val base = if (switch == null) pressure / 2 else switch.matchup / 2
            val hpPenalty = if (switch == null) attackDamage / 3 else (switch.incomingDamage + switch.entryCost) / 4
            val opponentTempoPenalty = when (action) {
                V21OpponentActionPredictor.Action.SETUP -> 13
                V21OpponentActionPredictor.Action.RECOVER -> 7
                V21OpponentActionPredictor.Action.DISRUPT -> 8
                V21OpponentActionPredictor.Action.HAZARD -> 7
                V21OpponentActionPredictor.Action.SWITCH -> 4
                V21OpponentActionPredictor.Action.ATTACK -> 0
            }
            return (base - hpPenalty - opponentTempoPenalty).coerceIn(-35, 25)
        }
        fun expected(actionName: String, switch: SwitchCandidate?): OptionResult {
            var total = 0.0
            var worst = Int.MAX_VALUE
            val detail = mutableListOf<String>()
            branches.forEach { b ->
                val immediate = if (switch == null) scoreStay(b) else scoreSwitch(switch, b)
                val continuation = secondTurnValue(b.action, switch)
                val combined = immediate + (continuation * 0.45).toInt()
                total += combined * b.p / 100.0
                worst = min(worst, combined)
                detail += "${label(b.action)} ${b.p}%：1手目 ${immediate}点＋次ターン補正 ${((continuation * 0.45).toInt())}点"
            }
            return OptionResult(actionName, total, if (worst == Int.MAX_VALUE) 0 else worst, detail)
        }
        val options = mutableListOf(expected("居座り", null))
        input.switchCandidates.forEach { options += expected("交代：${it.name}", it) }
        val ranked = options.sortedByDescending { it.expectedScore }
        val best = ranked.first()
        val gap = if (ranked.size >= 2) best.expectedScore - ranked[1].expectedScore else 0.0
        val confidence = when {
            prediction.confidence.startsWith("低") || requiredMissing.isNotEmpty() -> "低"
            gap >= 18 -> "中（仮定の範囲で差が大きい）"
            else -> "低〜中（僅差または相手行動の不確実性あり）"
        }
        notes += "相手行動の推定：${probabilities.entries.joinToString("／") { "${label(it.key)} ${it.value}%" }}"
        notes += "V22行動記録：${prediction.calibrationSamples}件。記録が増えるほど過去の実測行動を最大40%まで反映します。"
        notes += "公開技からの手掛かり：${prediction.evidence.joinToString("；")}"
        notes += "2ターン目は盤面維持・HP負荷・相手のテンポを簡易補正した近似評価。全技選択の完全なゲーム木ではありません。"
        notes += "スコアは相対評価であり、勝率や勝利確率ではありません。"
        return Result(
            if (ranked.size > 1 && gap < 5.0) "僅差：${best.action}がわずかに上位。相手の癖と勝ち筋を優先" else "推奨候補：${best.action}",
            ranked, prediction, "最大2ターン（相手行動分岐＋簡易継続評価）", confidence, notes
        )
    }

    private fun label(action: V21OpponentActionPredictor.Action): String = when (action) {
        V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
        V21OpponentActionPredictor.Action.SWITCH -> "交代/対面操作"
        V21OpponentActionPredictor.Action.SETUP -> "積み"
        V21OpponentActionPredictor.Action.RECOVER -> "回復"
        V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
        V21OpponentActionPredictor.Action.HAZARD -> "設置"
    }
}
