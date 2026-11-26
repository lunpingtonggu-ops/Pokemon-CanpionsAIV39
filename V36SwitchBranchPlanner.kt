package jp.championsai.v6

/**
 * V36: explicit opponent-stay/opponent-switch branches.
 * All damage, HP, matchup and switch probability values are user estimates.
 * Scores are relative heuristics, not calibrated win probabilities.
 */
object V36SwitchBranchPlanner {
    data class SwitchInTarget(val name: String, val hp: Int, val attackMin: Int, val attackMax: Int, val matchup: Int)
    data class OwnSwitch(val name: String, val hp: Int, val incomingMin: Int, val incomingMax: Int, val matchup: Int)
    data class Plan(
        val title: String,
        val score: Int,
        val stayBranch: Int,
        val switchBranch: Int,
        val worstBranch: Int,
        val risk: Int,
        val sequence: String,
        val explanation: String
    )
    data class Result(
        val opponentSwitchProbability: Int,
        val predictedTarget: String?,
        val plans: List<Plan>,
        val staySummary: String,
        val switchSummary: String,
        val notes: List<String>
    )

    fun analyze(
        foeHp: Int,
        ownHp: Int,
        damageToCurrentMin: Int,
        damageToCurrentMax: Int,
        incomingIfStayMin: Int,
        incomingIfStayMax: Int,
        opponentSwitchProbability: Int,
        foeSwitchTargetsRaw: String,
        ownSwitchesRaw: String,
        setupValue: Int = 28
    ): Result {
        val fh = foeHp.coerceIn(1, 100)
        val oh = ownHp.coerceIn(1, 100)
        val dMin = damageToCurrentMin.coerceIn(0, 100)
        val dMax = damageToCurrentMax.coerceIn(dMin, 100)
        val inMin = incomingIfStayMin.coerceIn(0, 100)
        val inMax = incomingIfStayMax.coerceIn(inMin, 100)
        val switchP = opponentSwitchProbability.coerceIn(0, 100)
        val stayP = 100 - switchP
        val targets = parseTargets(foeSwitchTargetsRaw)
        val ownSwitches = parseOwnSwitches(ownSwitchesRaw)
        val target = targets.maxByOrNull { it.matchup * 3 + (it.attackMin + it.attackMax) / 2 }

        val stayDamage = ((dMin + dMax) / 2).coerceAtMost(fh)
        val stayIncoming = ((inMin + inMax) / 2)
        val stayKoBonus = if (dMin >= fh) 35 else if (dMax >= fh) 18 else 0
        val stayBase = (stayDamage * 2 / 3) + stayKoBonus - (stayIncoming * 3 / 5) + if (oh - inMax <= 0) -30 else 0

        val switchDamage = target?.let { ((it.attackMin + it.attackMax) / 2).coerceAtMost(it.hp) } ?: 0
        val switchKoBonus = target?.let { if (it.attackMin >= it.hp) 35 else if (it.attackMax >= it.hp) 18 else 0 } ?: 0
        val switchBase = if (target == null) -8 else switchDamage * 2 / 3 + switchKoBonus + target.matchup * 3

        val plans = mutableListOf<Plan>()
        val attackScore = weighted(stayBase, switchBase, stayP, switchP)
        plans += Plan(
            "攻撃して居座る（交代にも技を当てる）", attackScore, stayBase, switchBase,
            minOf(stayBase, switchBase), riskFrom(minOf(stayBase, switchBase), oh - inMax),
            "相手居座り：現在の相手に${dMin}〜${dMax}% → 被弾${inMin}〜${inMax}%想定。相手交代：${target?.name ?: "交代先不明"}に${target?.attackMin ?: 0}〜${target?.attackMax ?: 0}%想定",
            "相手の交代率を${switchP}%として、居座り分岐と交代分岐を別々に評価"
        )

        if (target != null) {
            val punishStay = stayBase - 8 // switch-punish move may be less efficient into a stay
            val punishSwitch = switchBase + 12 + target.matchup.coerceAtLeast(0) * 2
            plans += Plan(
                "交代読みで${target.name}に刺さる技", weighted(punishStay, punishSwitch, stayP, switchP),
                punishStay, punishSwitch, minOf(punishStay, punishSwitch), riskFrom(minOf(punishStay, punishSwitch), oh - inMax),
                "相手居座り：読み外しの損失を想定 → 相手交代：${target.name}に技が刺さる想定",
                "交代先候補の中で、入力されたダメージと対面評価が高い対象を狙うプラン"
            )
        }

        ownSwitches.forEach { s ->
            val hpAfter = (s.hp - s.incomingMax).coerceAtLeast(0)
            val stayBranch = s.matchup * 4 + (hpAfter - 50) / 2 - if (hpAfter == 0) 40 else 0
            val switchBranch = s.matchup * 4 + 12 // opponent's switch gives a free positional transition
            plans += Plan(
                "${s.name}へ交代", weighted(stayBranch, switchBranch, stayP, switchP),
                stayBranch, switchBranch, minOf(stayBranch, switchBranch), riskFrom(minOf(stayBranch, switchBranch), hpAfter),
                "相手居座り：${s.name}が被弾後${hpAfter}〜${(s.hp - s.incomingMin).coerceAtLeast(0)}%。相手交代：新対面を作る",
                "交代先の入力対面評価 ${s.matchup}、被ダメージ ${s.incomingMin}〜${s.incomingMax}%"
            )
        }

        val setupStay = setupValue.coerceIn(0, 60) - stayIncoming * 3 / 5 - if (oh - inMax <= 0) 35 else 0
        val setupSwitch = setupValue.coerceIn(0, 60) + 16
        plans += Plan(
            "積み技・展開技を使う", weighted(setupStay, setupSwitch, stayP, switchP),
            setupStay, setupSwitch, minOf(setupStay, setupSwitch), riskFrom(minOf(setupStay, setupSwitch), oh - inMax),
            "相手居座り：被弾しながら展開。相手交代：交代ターンに展開する想定",
            "積みの価値は仮の${setupValue.coerceIn(0, 60)}点。実際の技効果・相手の妨害技は別途確認"
        )

        return Result(
            switchP, target?.name, plans.sortedByDescending { it.score }.take(8),
            "相手が居座る確率 ${stayP}%：現在の相手へのダメージ ${dMin}〜${dMax}%、こちらの被ダメージ ${inMin}〜${inMax}%",
            "相手が交代する確率 ${switchP}%：${if (target == null) "交代先情報なし" else "有力交代先 ${target.name}、こちらの技が${target.attackMin}〜${target.attackMax}%"}",
            listOf(
                "相手の交代確率は手入力の推定値。実際の対戦履歴から学習した確率ではありません.",
                "交代先候補のHP・被ダメージ・対面評価も手入力です。候補にないポケモンへの交代は予測できません.",
                "交代読み技は、居座られた場合の損失と交代先への刺さりを別分岐で比較します。相手の技選択や複数の交代先への完全なゲーム木探索ではありません.",
                "スコアは相対的なヒューリスティック評価であり、勝率・最善手の保証ではありません。命中率、急所、追加効果、持ち物、特性、状態異常、天候、設置技などは入力に含めていません."
            )
        )
    }

    private fun weighted(stay: Int, switched: Int, stayP: Int, switchP: Int): Int =
        ((stay * stayP + switched * switchP) / 100.0).toInt()

    private fun riskFrom(worst: Int, hpAfter: Int): Int =
        (50 - worst / 2 + if (hpAfter <= 0) 45 else if (hpAfter <= 20) 25 else 0).coerceIn(0, 100)

    private fun parseTargets(raw: String): List<SwitchInTarget> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }
        if (p.size < 5 || p[0].isBlank()) null else {
            val hp = p[1].toIntOrNull() ?: return@mapNotNull null
            val mn = p[2].toIntOrNull() ?: return@mapNotNull null
            val mx = p[3].toIntOrNull() ?: return@mapNotNull null
            val matchup = p[4].toIntOrNull() ?: 0
            if (hp !in 1..100 || mn !in 0..100 || mx !in mn..100) null
            else SwitchInTarget(p[0], hp, mn, mx, matchup.coerceIn(-10, 10))
        }
    }.take(6)

    private fun parseOwnSwitches(raw: String): List<OwnSwitch> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }
        if (p.size < 5 || p[0].isBlank()) null else {
            val hp = p[1].toIntOrNull() ?: return@mapNotNull null
            val mn = p[2].toIntOrNull() ?: return@mapNotNull null
            val mx = p[3].toIntOrNull() ?: return@mapNotNull null
            val matchup = p[4].toIntOrNull() ?: 0
            if (hp !in 1..100 || mn !in 0..100 || mx !in mn..100) null
            else OwnSwitch(p[0], hp, mn, mx, matchup.coerceIn(-10, 10))
        }
    }.take(5)

    fun formatHelp() = "相手交代先：名前|相手HP%|こちらの技のダメージ最小%|最大%|対面評価(-10〜10)。自分の交代先：名前|交代時HP%|相手からの被ダメ最小%|最大%|対面評価(-10〜10)。"
}
