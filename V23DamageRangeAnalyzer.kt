package jp.championsai.v6

/** V23: estimates KO/survival chances from user-entered damage ranges. Uniform integer rolls are an approximation. */
object V23DamageRangeAnalyzer {
    data class Range(val min: Int, val max: Int) {
        init { require(min in 0..100 && max in 0..100 && min <= max) }
        fun values(): IntRange = min..max
    }
    data class Result(
        val ownKoChance: Int,
        val foeKoChance: Int,
        val ownSurvivalChance: Int,
        val worstIncomingHp: Int,
        val bestIncomingHp: Int,
        val summary: String,
        val notes: List<String>
    )

    fun analyze(ownHp: Int, foeHp: Int, damageToFoe: Range, damageToUs: Range): Result {
        require(ownHp in 1..100 && foeHp in 1..100)
        val foeKo = damageToFoe.values().count { it >= foeHp }
        val ownKo = damageToUs.values().count { it >= ownHp }
        val nFoe = damageToFoe.max - damageToFoe.min + 1
        val nOwn = damageToUs.max - damageToUs.min + 1
        val foeChance = (foeKo * 100.0 / nFoe).toInt()
        val ownChance = (ownKo * 100.0 / nOwn).toInt()
        val survival = 100 - ownChance
        val worstHp = (ownHp - damageToUs.max).coerceAtLeast(0)
        val bestHp = (ownHp - damageToUs.min).coerceAtLeast(0)
        val summary = when {
            foeChance == 100 && ownChance == 0 -> "確定撃破・確定生存（入力範囲内）"
            foeChance > 0 && ownChance == 0 -> "撃破乱数あり／被撃破なし（入力範囲内）"
            foeChance == 0 && ownChance > 0 -> "撃破不可／被撃破乱数あり（入力範囲内）"
            foeChance > 0 && ownChance > 0 -> "相打ち・先手順に注意。両側に撃破乱数あり"
            else -> "このダメージ範囲では双方とも確定撃破圏外"
        }
        return Result(ownChance, foeChance, survival, worstHp, bestHp, summary, listOf(
            "相手への撃破確率：約${foeChance}%（入力した整数ダメージを同じ確率と仮定）",
            "こちらが撃破される確率：約${ownChance}%／生存：約${survival}%",
            "被弾後HPの範囲：${bestHp}%〜${worstHp}%",
            "これは入力されたダメージ範囲だけを使う概算。急所・乱数分布・能力変化・特性・持ち物・先制技・回復・複数回攻撃などは別途考慮が必要。"
        ))
    }
}
