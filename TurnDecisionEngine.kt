package jp.championsai.v6

import kotlin.math.abs

/**
 * V20: compares staying and switching against several plausible opponent actions.
 * Inputs are estimates supplied by the player; scores are relative utilities, NOT win probabilities.
 * Missing estimates deliberately produce an uncertainty report instead of a fabricated best move.
 */
object TurnDecisionEngine {
    data class Input(
        val ownHpPercent: Int?,
        val foeHpPercent: Int?,
        val damageIfStay: Int?,
        val damageIfSwitch: Int?,
        val switchMatchupValue: Int?,
        val stayPressureValue: Int?,
        val opponentSwitchProbability: Int?,
        val opponentSetupProbability: Int?
    )

    data class Branch(val opponentAction: String, val probability: Int, val stayUtility: Int, val switchUtility: Int)
    data class Result(
        val recommendation: String,
        val stayExpected: Double?,
        val switchExpected: Double?,
        val branches: List<Branch>,
        val explanation: List<String>,
        val confidence: String,
        val caveat: String
    )

    fun evaluate(input: Input): Result {
        val missing = mutableListOf<String>()
        if (input.damageIfStay == null) missing += "居座り時に受ける予想ダメージ"
        if (input.damageIfSwitch == null) missing += "交代先が受ける予想ダメージ"
        if (input.switchMatchupValue == null) missing += "交代先の対面評価"
        if (input.stayPressureValue == null) missing += "居座り時の相手への圧力"
        if (input.opponentSwitchProbability == null) missing += "相手の交代確率"
        if (input.opponentSetupProbability == null) missing += "相手の積み・補助技確率"

        if (missing.isNotEmpty()) {
            return Result(
                "まだ最善手を決めない（比較情報が不足）", null, null, emptyList(),
                listOf(
                    "居座りの裏目：相手の高火力技・弱点技・積み技・状態異常を受ける展開。",
                    "交代の裏目：交代先への読み技、交代先への弱点技、積み技や設置技を許す展開。",
                    "両方の裏目を比較するには、予想ダメージ・交代先の相性・相手の行動傾向が必要。",
                    "不足情報：${missing.joinToString("、")}。"
                ), "低（数値比較は未実施）",
                "OCRだけでは技威力・持ち物・努力値・交代先の状態を確定できません。空欄を推測で埋めず、判断を保留します。"
            )
        }

        val switchP = input.opponentSwitchProbability!!.coerceIn(0, 100)
        val setupP = input.opponentSetupProbability!!.coerceIn(0, 100 - switchP)
        val attackP = 100 - switchP - setupP
        val stayDamage = input.damageIfStay!!.coerceIn(0, 100)
        val switchDamage = input.damageIfSwitch!!.coerceIn(0, 100)
        val switchMatchup = input.switchMatchupValue!!.coerceIn(-50, 50)
        val pressure = input.stayPressureValue!!.coerceIn(0, 50)

        // Relative utility points: positive is favorable. These are not calibrated win rates.
        val branches = listOf(
            Branch("相手が攻撃", attackP, pressure - stayDamage, switchMatchup - switchDamage),
            Branch("相手が交代", switchP, (pressure * 0.25).toInt() + 5, (switchMatchup * 0.35).toInt() - 5),
            Branch("相手が積み・補助技", setupP, pressure - 20, switchMatchup - 15)
        )
        val stay = branches.sumOf { it.stayUtility * it.probability } / 100.0
        val sw = branches.sumOf { it.switchUtility * it.probability } / 100.0
        val gap = abs(stay - sw)
        val recommendation = when {
            gap < 5.0 -> "ほぼ互角：相手の癖・勝ち筋・次ターンを優先して選ぶ"
            stay > sw -> "居座り寄り（相対評価差 +${"%.1f".format(stay - sw)}）"
            else -> "交代寄り（相対評価差 +${"%.1f".format(sw - stay)}）"
        }
        val explanation = mutableListOf<String>()
        explanation += "相手の想定行動：攻撃${attackP}%／交代${switchP}%／積み・補助${setupP}%（入力した主観確率）"
        explanation += "居座り期待評価：${"%.1f".format(stay)}点／交代期待評価：${"%.1f".format(sw)}点。差が小さい場合は無理に決めません。"
        branches.forEach { branch ->
            explanation += "${branch.opponentAction}（${branch.probability}%）：居座り ${branch.stayUtility}点／交代 ${branch.switchUtility}点"
        }
        if (input.ownHpPercent != null && input.ownHpPercent <= 30) explanation += "自分のHPが低い。居座り時の被弾で倒れるか、先制技圏内に入るかを別途確認。"
        if (input.foeHpPercent != null && input.foeHpPercent <= 30) explanation += "相手のHPが低い。交代で処理機会を逃す裏目と、相手の交代による温存を確認。"
        explanation += "交代先に設置技ダメージ・状態異常・天候ダメージがある場合、交代時ダメージ見積もりに加算してください。"
        val confidence = if (gap >= 12) "中（入力した仮定の範囲で差がある）" else "低〜中（選択差が小さい／仮定に依存）"
        return Result(
            recommendation, stay, sw, branches, explanation, confidence,
            "評価点は入力した予想値と行動確率から作る相対スコアで、勝率・正解率ではありません。相手の読みや確率が外れれば結論も変わります。"
        )
    }
}
