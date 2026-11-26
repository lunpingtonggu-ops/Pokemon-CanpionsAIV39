package jp.championsai.v6

/**
 * V38: branch-aware matchup planner for up to six own switch candidates and six revealed/likely
 * opposing switch targets. Scores are relative heuristics based on user-entered estimates.
 */
object V38AdaptiveMatchupPlanner {
    data class OwnOption(val name: String, val hp: Int, val matchup: Int, val speed: Int, val role: Int)
    data class FoeTarget(val name: String, val hp: Int, val damageMin: Int, val damageMax: Int, val matchup: Int, val reSwitch: Int)
    data class Line(
        val ownName: String, val foeName: String, val ownHpAfter: Int,
        val expectedScore: Int, val worstScore: Int, val stayScore: Int,
        val switchScore: Int, val secondSwitchScore: Int, val recommendation: String,
        val explanation: String
    )
    data class Result(val ranking: List<Line>, val ownCount: Int, val foeCount: Int, val bestLine: String, val notes: List<String>)

    fun analyze(ownRaw: String, foeRaw: String, currentOwnHp: Int, currentFoeHp: Int, switchProbability: Int): Result {
        val own = ownRaw.lines().mapNotNull(::parseOwn).take(6)
        val foes = foeRaw.lines().mapNotNull(::parseFoe).take(6)
        if (own.isEmpty() || foes.isEmpty() || currentOwnHp !in 1..100 || currentFoeHp !in 1..100 || switchProbability !in 0..100) {
            return Result(emptyList(), own.size, foes.size, "入力不足", listOf(
                "自分・相手の候補をそれぞれ1〜6匹入力してください。",
                "自分：名前|交代後HP%|対面評価(-10〜10)|素早さ評価(-10〜10)|役割価値(-10〜10)",
                "相手：名前|HP%|こちらへの被ダメ最小%|最大%|対面評価(-10〜10)|再交代確率%",
                "例：ガブリアス|90|7|5|8　／　カイリュー|80|20|35|-3|40"
            ))
        }
        val rows = mutableListOf<Line>()
        own.forEach { a -> foes.forEach { b ->
            val ownAfter = (a.hp - (b.damageMin + b.damageMax) / 2).coerceIn(0, 100)
            val stay = (a.matchup * 5 + a.speed * 2 + a.role * 2 + (100 - b.damageMax) / 5).coerceIn(-100, 100)
            val switchIn = (a.matchup * 5 + a.speed * 2 + a.role * 2 - (b.damageMin + b.damageMax) / 4).coerceIn(-100, 100)
            val secondSwitch = (switchIn * (100 - b.reSwitch) + (switchIn - b.damageMax / 2 - 8) * b.reSwitch) / 100
            val switchWeighted = (switchIn * (100 - b.reSwitch) + secondSwitch * b.reSwitch) / 100
            val expected = (stay * (100 - switchProbability) + switchWeighted * switchProbability) / 100
            val worst = minOf(stay, switchIn, secondSwitch)
            val robust = (expected * 65 + worst * 35) / 100
            val rec = when {
                robust >= 28 && a.speed >= 0 -> "交代先として有力：対面維持を狙う"
                robust >= 10 -> "交代候補：相手の再交代に注意"
                robust <= -25 -> "危険：この対面への交代は避けたい"
                else -> "状況次第：居座り案とも比較"
            }
            rows += Line(a.name, b.name, ownAfter, robust, worst, stay, switchIn, secondSwitch, rec,
                "相手${b.name}着地を想定。交代時HP目安${ownAfter}%。再交代確率${b.reSwitch}%を反映。素早さ評価と役割価値は入力値。")
        } }
        val ranking = rows.sortedWith(compareByDescending<Line> { it.expectedScore * 2 + it.worstScore }.thenByDescending { it.worstScore }).take(12)
        val best = ranking.first()
        return Result(ranking, own.size, foes.size,
            "${best.ownName} を交代先候補にして、${best.foeName} 着地への対応を優先（総合 ${best.expectedScore}／最悪 ${best.worstScore}）",
            listOf(
                "自分最大6匹×相手最大6匹を組み合わせ、最大36対面を比較します。",
                "相手の居座り・交代確率はユーザー入力。交代先ごとの再交代確率も分岐評価に含めます。",
                "HP・被ダメージ・対面/素早さ/役割評価は入力値に基づく簡易モデルです。タイプ相性や実ダメージを自動算出するものではありません。",
                "期待評価と最悪分岐を混ぜた相対スコアであり、勝率・最善手の保証ではありません。交代時の設置技ダメージや特性等は別途考慮してください。"
            ))
    }

    private fun parseOwn(s: String): OwnOption? {
        val p = s.split('|').map(String::trim); if (p.size != 5 || p[0].isBlank()) return null
        val n = p.drop(1).map { it.toIntOrNull() ?: return null }
        if (n[0] !in 1..100 || n.drop(1).any { it !in -10..10 }) return null
        return OwnOption(p[0], n[0], n[1], n[2], n[3])
    }
    private fun parseFoe(s: String): FoeTarget? {
        val p = s.split('|').map(String::trim); if (p.size != 6 || p[0].isBlank()) return null
        val n = p.drop(1).map { it.toIntOrNull() ?: return null }
        if (n[0] !in 1..100 || n[1] !in 0..100 || n[2] !in n[1]..100 || n[3] !in -10..10 || n[4] !in 0..100) return null
        return FoeTarget(p[0], n[0], n[1], n[2], n[3], n[4])
    }
    fun formatHelp() = "自分：名前|交代後HP%|対面評価(-10〜10)|素早さ評価(-10〜10)|役割価値(-10〜10)。相手：名前|HP%|こちらへの被ダメ最小%|最大%|対面評価(-10〜10)|再交代確率%。各最大6匹。"
}
