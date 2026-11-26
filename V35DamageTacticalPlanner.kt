package jp.championsai.v6

/** V35: user-entered damage ranges are combined with V34 speed tiers to compare attack/stay/switch lines.
 * Damage percentages are approximations supplied by the user, not a game damage calculator. */
object V35DamageTacticalPlanner {
    data class SwitchOption(val name: String, val hp: Int, val incomingMin: Int, val incomingMax: Int, val matchup: Int)
    data class Plan(val title: String, val score: Int, val risk: Int, val ownHpAfter: String,
                    val foeHpAfter: String, val sequence: String, val reason: String)
    data class Result(val attackKoChance: Int?, val foeHpAfterMin: Int?, val foeHpAfterMax: Int?,
                      val ownHpAfterMin: Int?, val ownHpAfterMax: Int?, val plans: List<Plan>, val notes: List<String>)

    fun analyze(ownHp: Int, foeHp: Int, outgoingMin: Int, outgoingMax: Int,
                incomingMin: Int, incomingMax: Int, ownActsFirst: Boolean?,
                switchesRaw: String): Result {
        val oh = ownHp.coerceIn(1, 100); val fh = foeHp.coerceIn(1, 100)
        val omin = outgoingMin.coerceIn(0, 100); val omax = outgoingMax.coerceIn(omin, 100)
        val imin = incomingMin.coerceIn(0, 100); val imax = incomingMax.coerceIn(imin, 100)
        val ko = if (omin == omax) if (omin >= fh) 100 else 0 else {
            val rolls = (omin..omax).toList(); (rolls.count { it >= fh } * 100.0 / rolls.size).toInt()
        }
        val foeAfterMin = (fh - omax).coerceAtLeast(0)
        val foeAfterMax = (fh - omin).coerceAtLeast(0)
        val ownAfterMin = (oh - imax).coerceAtLeast(0)
        val ownAfterMax = (oh - imin).coerceAtLeast(0)
        val plans = mutableListOf<Plan>()
        val attackScore = (ko * 2) + (if (ownActsFirst == true) 18 else if (ownActsFirst == false) -8 else 0) + (if (foeAfterMax == 0) 12 else 0) - (if (ownAfterMin == 0) 35 else if (ownAfterMin <= 20) 12 else 0)
        plans += Plan("居座って攻撃", attackScore, if (ownAfterMin == 0) 90 else if (ownAfterMin <= 20) 55 else 25,
            "$ownAfterMin〜$ownAfterMax%", "$foeAfterMin〜$foeAfterMax%",
            "攻撃（${omin}〜${omax}%）→ 相手の残HPを確認して次ターン再判断",
            "相手のKO見込み ${ko}%。自分は被弾後に$ownAfterMin〜$ownAfterMax%。${if (ownActsFirst == true) "先手想定" else if (ownActsFirst == false) "後手想定" else "行動順未確定"}")
        parseSwitches(switchesRaw).forEach { s ->
            val afterMin = (s.hp - s.incomingMax).coerceAtLeast(0)
            val afterMax = (s.hp - s.incomingMin).coerceAtLeast(0)
            val score = 35 + s.matchup * 3 + (if (afterMin > 50) 12 else if (afterMin > 20) 4 else -18) - (if (afterMin == 0) 35 else 0)
            plans += Plan("${s.name}へ交代", score, if (afterMin == 0) 90 else if (afterMin <= 20) 60 else 30,
                "$afterMin〜$afterMax%", "相手HPは概ね${fh}%維持",
                "交代 → ${s.name}が被弾後$afterMin〜$afterMax% → 次ターンに対面を再評価",
                "交代先の入力上の対面評価 ${s.matchup}。交代時の被ダメージ${s.incomingMin}〜${s.incomingMax}%を想定")
        }
        return Result(ko, foeAfterMin, foeAfterMax, ownAfterMin, ownAfterMax,
            plans.sortedByDescending { it.score }.take(8), listOf(
                "ダメージ幅・HPはユーザー入力の割合。実際のダメージ計算や乱数分布を自動再現した値ではありません。",
                "KO見込みは最小〜最大の整数％を同じ確率と仮定した簡易目安です。命中率・急所・追加効果・相手の交代は別扱いです。",
                "交代先の評価は入力した対面評価と被ダメージに依存します。相手の交代読み・設置技・交代技・先制技・特性/持ち物の全分岐は未計算です。",
                "素早さ先手/後手はV34の結果を参照して入力してください。戦術スコアは相対評価で勝率ではありません。"
            ))
    }

    private fun parseSwitches(raw: String): List<SwitchOption> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }
        if (p.size < 5 || p[0].isBlank()) null else {
            val hp = p[1].toIntOrNull() ?: return@mapNotNull null
            val mn = p[2].toIntOrNull() ?: return@mapNotNull null
            val mx = p[3].toIntOrNull() ?: return@mapNotNull null
            val matchup = p[4].toIntOrNull() ?: 0
            if (hp !in 1..100 || mn !in 0..100 || mx !in mn..100) null
            else SwitchOption(p[0], hp, mn, mx, matchup.coerceIn(-10, 10))
        }
    }.take(5)

    fun formatHelp() = "自分HP%・相手HP%・自分の攻撃ダメージ幅%・相手の攻撃ダメージ幅%を入力。交代候補は1行：名前|交代時HP%|被ダメ最小%|被ダメ最大%|対面評価(-10〜10)。例：ドヒドイデ|100|15|25|5"
}
