package jp.championsai.v6

/**
 * V21 heuristic opponent-action prior. This is an explainable estimate from revealed moves
 * and visible HP/state, not a learned or calibrated probability model.
 */
object V21OpponentActionPredictor {
    enum class Action { ATTACK, SWITCH, SETUP, RECOVER, DISRUPT, HAZARD }
    data class Prediction(
        val probabilities: Map<Action, Int>,
        val confidence: String,
        val evidence: List<String>,
        val caveat: String,
        val calibrationSamples: Int = 0
    )

    private val setupMoves = listOf("つるぎのまい", "りゅうのまい", "わるだくみ", "めいそう", "ちょうのまい", "からをやぶる", "ビルドアップ", "こうそくいどう", "のろい")
    private val recoveryMoves = listOf("じこさいせい", "はねやすめ", "タマゴうみ", "ねむる", "こうごうせい", "なまける", "ちからをすいとる", "じょうか")
    private val pivotMoves = listOf("とんぼがえり", "ボルトチェンジ", "クイックターン", "すてゼリフ")
    private val disruptMoves = listOf("おにび", "でんじは", "あくび", "どくどく", "ちょうはつ", "アンコール", "トリック", "いばる")
    private val hazardMoves = listOf("ステルスロック", "まきびし", "どくびし", "ねばねばネット")

    fun predict(revealedMoves: String, ownHp: Int?, foeHp: Int?, field: String = "", historicalCounts: Map<Action, Int> = emptyMap()): Prediction {
        val moves = revealedMoves.split(',', '、', '，', '/', '\n').map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val weights = linkedMapOf(
            Action.ATTACK to 52.0, Action.SWITCH to 12.0, Action.SETUP to 10.0,
            Action.RECOVER to 7.0, Action.DISRUPT to 10.0, Action.HAZARD to 9.0
        )
        val evidence = mutableListOf<String>()
        fun boost(action: Action, amount: Double, note: String) {
            weights[action] = (weights[action] ?: 0.0) + amount
            evidence += note
        }
        if (moves.any { m -> pivotMoves.any { it in m } }) boost(Action.SWITCH, 24.0, "公開技に対面操作技。攻撃しながら交代する選択肢を警戒")
        if (moves.any { m -> setupMoves.any { it in m } }) boost(Action.SETUP, 22.0, "公開技に積み技。起点を作る行動の可能性")
        if (moves.any { m -> recoveryMoves.any { it in m } }) boost(Action.RECOVER, 20.0, "公開技に回復技。HPが減った局面では回復を警戒")
        if (moves.any { m -> disruptMoves.any { it in m } }) boost(Action.DISRUPT, 18.0, "公開技に妨害技。状態異常・行動制限の可能性")
        if (moves.any { m -> hazardMoves.any { it in m } }) boost(Action.HAZARD, 18.0, "公開技に設置技。場作りの可能性")
        if (foeHp != null && foeHp <= 35 && moves.any { m -> recoveryMoves.any { it in m } }) boost(Action.RECOVER, 12.0, "相手HPが低く、回復技が公開済み")
        if (foeHp != null && foeHp <= 25) boost(Action.SWITCH, 7.0, "相手HPが低く、温存交代の可能性")
        if (ownHp != null && ownHp <= 35) boost(Action.ATTACK, 10.0, "こちらのHPが低く、相手が攻撃で処理を狙う可能性")
        if (field.contains("ステロ") || field.contains("まきびし") || field.contains("どくびし")) {
            weights[Action.HAZARD] = (weights[Action.HAZARD] ?: 0.0) * 0.55
            evidence += "設置技が既に場にあるため、追加設置の重みを控えめに調整"
        }
        val total = weights.values.sum().coerceAtLeast(1.0)
        val base = weights.mapValues { (_, v) -> v / total }
        val samples = historicalCounts.values.sum().coerceAtLeast(0)
        // Empirical frequency is blended conservatively; two pseudo-counts per class prevent tiny samples dominating.
        val pseudo = 2.0 * Action.values().size
        val empiricalDenominator = samples + pseudo
        val blend = minOf(0.40, samples / 50.0 * 0.40)
        val calibrated = Action.values().associateWith { action ->
            val empirical = ((historicalCounts[action] ?: 0) + 2.0) / empiricalDenominator
            (base[action] ?: 0.0) * (1.0 - blend) + empirical * blend
        }
        val raw = calibrated.mapValues { (_, v) -> (v * 100.0).toInt() }.toMutableMap()
        // Normalize integer rounding deterministically to exactly 100.
        val remainder = 100 - raw.values.sum()
        raw[Action.ATTACK] = (raw[Action.ATTACK] ?: 0) + remainder
        val confidence = when {
            moves.size >= 3 && evidence.size >= 2 -> "中（公開技と盤面に複数の手掛かり）"
            moves.isNotEmpty() -> "低〜中（公開技は一部のみ）"
            else -> "低（技情報なし・初期傾向）"
        }
        val calibratedConfidence = if (samples >= 20) "$confidence／過去記録${samples}件を最大40%反映" else confidence
        return Prediction(raw, calibratedConfidence, evidence.ifEmpty { listOf("公開技から特定の行動を強く示す手掛かりなし。攻撃寄りの初期分布") } +
            if (samples > 0) listOf("ユーザーが記録した実際の行動${samples}件を弱く反映") else emptyList(),
            "確率はルールベースの仮説値です。記録はユーザーが確認した行動のみ反映し、相手個人の癖を識別するものではありません。少数記録では影響を抑えています。", samples)
    }
}
