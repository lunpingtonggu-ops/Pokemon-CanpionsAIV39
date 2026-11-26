package jp.championsai.v6

/**
 * V28: estimates which opposing bench member is most likely to enter, then compares
 * stay/switch plans against that distribution. Inputs are user estimates, not live battle state.
 */
object V28SwitchReadAnalyzer {
    data class Bench(val name: String, val matchup: Int, val hp: Int, val role: String, val tendency: Int)
    data class Plan(val action: String, val stayScore: Int, val switchTarget: String, val switchScore: Int, val entryCost: Int)
    data class Target(val name: String, val probability: Int, val score: Int, val reason: String)
    data class PlanResult(val action: String, val expected: Int, val worst: Int, val stayExpected: Int, val switchExpected: Int)
    data class Result(val targets: List<Target>, val plans: List<PlanResult>, val bestPlan: String, val notes: List<String>)

    fun parseBench(raw: String): List<Bench> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map(String::trim)
        if (p.size < 5 || p[0].isBlank()) return@mapNotNull null
        val matchup = p[1].toIntOrNull()?.takeIf { it in -50..50 } ?: return@mapNotNull null
        val hp = p[2].toIntOrNull()?.takeIf { it in 0..100 } ?: return@mapNotNull null
        val tendency = p[4].toIntOrNull()?.takeIf { it in -20..20 } ?: return@mapNotNull null
        Bench(p[0], matchup, hp, p[3], tendency)
    }.take(5)

    fun parsePlans(raw: String): List<Plan> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map(String::trim)
        if (p.size < 5 || p[0].isBlank() || p[2].isBlank()) return@mapNotNull null
        val stay = p[1].toIntOrNull()?.takeIf { it in -50..50 } ?: return@mapNotNull null
        val switch = p[3].toIntOrNull()?.takeIf { it in -50..50 } ?: return@mapNotNull null
        val cost = p[4].toIntOrNull()?.takeIf { it in 0..30 } ?: return@mapNotNull null
        Plan(p[0], stay, p[2], switch, cost)
    }.take(8)

    fun analyze(benchRaw: String, plansRaw: String): Result {
        val bench = parseBench(benchRaw)
        val plans = parsePlans(plansRaw)
        if (bench.isEmpty() || plans.isEmpty()) return Result(emptyList(), emptyList(), "入力不足", listOf(
            "相手控えは『名前|現在の自分に対する相性(-50〜50)|HP(0〜100)|役割|交代しやすさ(-20〜20)』で入力。",
            "自分の候補は『行動名|居座り評価(-50〜50)|交代先名|交代時評価(-50〜50)|交代コスト(0〜30)』で入力。"
        ))
        val weighted = bench.map { b ->
            val roleBonus = when {
                b.role.contains("受け") || b.role.contains("壁") -> 4
                b.role.contains("積み") || b.role.contains("エース") -> 3
                b.role.contains("高速") || b.role.contains("スカーフ") -> 2
                else -> 0
            }
            val raw = (b.matchup + b.tendency + roleBonus + (b.hp - 50) / 10).coerceAtLeast(1)
            b to raw
        }
        val total = weighted.sumOf { it.second }.coerceAtLeast(1)
        val probs = weighted.mapIndexed { index, pair ->
            val b = pair.first
            val probability = if (index == weighted.lastIndex) 0 else pair.second * 100 / total
            Target(b.name, probability, pair.second,
                "相性 ${b.matchup}・HP ${b.hp}%・${b.role.ifBlank { "役割不明" }}・交代傾向 ${b.tendency}")
        }.toMutableList()
        val assigned = probs.sumOf { it.probability }
        if (probs.isNotEmpty()) probs[probs.lastIndex] = probs.last().copy(probability = 100 - assigned)

        val results = plans.map { plan ->
            val matchupAgainstSwitch = weighted.sumOf { (b, w) ->
                val score = (plan.switchScore - (b.matchup * 0.35).toInt() - plan.entryCost).coerceIn(-100, 100)
                score * w
            } / total
            val stay = plan.stayScore
            val expected = (stay * 0.55 + matchupAgainstSwitch * 0.45).toInt()
            val worst = minOf(stay, weighted.minOf { (b, _) ->
                (plan.switchScore - (b.matchup * 0.35).toInt() - plan.entryCost).coerceIn(-100, 100)
            })
            PlanResult(plan.action, expected, worst, stay, matchupAgainstSwitch)
        }.sortedWith(compareByDescending<PlanResult> { it.expected }.thenByDescending { it.worst })
        val best = results.firstOrNull()
        return Result(probs.sortedByDescending { it.probability }, results,
            best?.let { "${it.action}（期待評価 ${it.expected}／最悪ケース ${it.worst}）" } ?: "候補なし",
            listOf(
                "相手控えの交代先候補を、入力された相性・HP・役割・交代傾向から相対評価しました。",
                "居座り評価と交代時評価を55:45で合成。交代時は相手控えの相性評価と自分の交代コストを反映します。",
                "これは相手が必ず交代するという予測ではありません。交代先の候補内で、交代した場合の行き先を比較する補助分析です。",
                "入力値は手動の主観評価です。タイプ相性、技、素早さ、特性、持ち物、ダメージ、相手の選択を自動で完全計算せず、表示値は勝率ではありません。"
            ))
    }
}
