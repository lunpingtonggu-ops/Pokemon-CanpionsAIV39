package jp.championsai.v6

/** V32: heuristic lead prediction and opening-turn planning for singles. */
object V32LeadAndOpeningPlanner {
    data class Pokemon(val name: String, val types: List<String>, val roles: Set<String>)
    data class Lead(val name: String, val score: Int, val expectedMatchup: Int, val worstMatchup: Int, val reasons: List<String>)
    data class OpponentLead(val name: String, val likelihood: Int, val matchupAgainstBestLead: Int)
    data class OpeningAction(val action: String, val score: Int, val risk: Int, val explanation: String)
    data class Result(val ownLeads: List<Lead>, val opponentLeads: List<OpponentLead>, val openings: List<OpeningAction>, val notes: List<String>)

    private val types = setOf("ノーマル","ほのお","みず","でんき","くさ","こおり","かくとう","どく","じめん","ひこう","エスパー","むし","いわ","ゴースト","ドラゴン","あく","はがね","フェアリー")
    private val attack = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("くさ","こおり","むし","はがね"), "みず" to setOf("ほのお","じめん","いわ"),
        "でんき" to setOf("みず","ひこう"), "くさ" to setOf("みず","じめん","いわ"), "こおり" to setOf("くさ","じめん","ひこう","ドラゴン"),
        "かくとう" to setOf("ノーマル","こおり","いわ","あく","はがね"), "どく" to setOf("くさ","フェアリー"), "じめん" to setOf("ほのお","でんき","どく","いわ","はがね"),
        "ひこう" to setOf("くさ","かくとう","むし"), "エスパー" to setOf("かくとう","どく"), "むし" to setOf("くさ","エスパー","あく"),
        "いわ" to setOf("ほのお","こおり","ひこう","むし"), "ゴースト" to setOf("エスパー","ゴースト"), "ドラゴン" to setOf("ドラゴン"),
        "あく" to setOf("エスパー","ゴースト"), "はがね" to setOf("こおり","いわ","フェアリー"), "フェアリー" to setOf("かくとう","ドラゴン","あく")
    )
    private val resist = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("ほのお","みず","いわ","ドラゴン"), "みず" to setOf("みず","くさ","ドラゴン"),
        "でんき" to setOf("でんき","くさ","ドラゴン"), "くさ" to setOf("ほのお","くさ","どく","ひこう","むし","ドラゴン","はがね"),
        "こおり" to setOf("ほのお","みず","こおり","はがね"), "かくとう" to setOf("どく","ひこう","エスパー","むし","フェアリー"),
        "どく" to setOf("どく","じめん","いわ","ゴースト"), "じめん" to setOf("くさ","むし"), "ひこう" to setOf("でんき","いわ","はがね"),
        "エスパー" to setOf("エスパー","はがね"), "むし" to setOf("ほのお","かくとう","どく","ひこう","ゴースト","はがね","フェアリー"),
        "いわ" to setOf("かくとう","じめん","はがね"), "ゴースト" to setOf("あく"), "ドラゴン" to setOf("はがね"),
        "あく" to setOf("かくとう","あく","フェアリー"), "はがね" to setOf("ほのお","みず","でんき","はがね"), "フェアリー" to setOf("ほのお","どく","はがね")
    )
    private val immune = mapOf("ノーマル" to setOf("ゴースト"),"でんき" to setOf("じめん"),"かくとう" to setOf("ゴースト"),"どく" to setOf("はがね"),"じめん" to setOf("ひこう"),"エスパー" to setOf("あく"),"ゴースト" to setOf("ノーマル"),"ドラゴン" to setOf("フェアリー"))

    fun analyze(ownRaw: String, foeRaw: String): Result {
        val own = parse(ownRaw); val foes = parse(foeRaw)
        if (own.size < 3 || foes.isEmpty()) return Result(emptyList(), emptyList(), emptyList(), listOf("自分の選出済み3匹以上と、相手の分かる範囲のポケモンを入力してください。", "形式：名前|タイプ1/タイプ2|役割（例：ガブリアス|ドラゴン/じめん|先発/物理）。"))
        val leadRank = own.map { p ->
            val matchup = foes.map { f -> matchupScore(p, f) }
            val expected = if (matchup.isEmpty()) 0 else matchup.average().toInt()
            val worst = matchup.minOrNull() ?: 0
            val role = when {
                "先発" in p.roles -> 8
                "サポート" in p.roles -> 4
                "高速" in p.roles -> 3
                else -> 0
            }
            val score = expected * 2 + worst + role
            val reasons = mutableListOf<String>()
            if ("先発" in p.roles) reasons += "先発役割タグあり"
            if (expected >= 2) reasons += "相手候補への平均相性が良好"
            if (worst <= -3) reasons += "苦手な相手先発候補がいる"
            if (reasons.isEmpty()) reasons += "タイプ相性を中心に評価"
            Lead(p.name, score, expected, worst, reasons)
        }.sortedByDescending { it.score }

        val foeLeadRank = foes.map { f ->
            val against = own.map { matchupScore(f, it) }
            val bestOpp = against.maxOrNull() ?: 0
            val role = when {
                "先発" in f.roles -> 8
                "サポート" in f.roles -> 4
                "高速" in f.roles -> 3
                else -> 0
            }
            val likelihood = (50 + role + bestOpp * 3).coerceIn(5, 95)
            OpponentLead(f.name, likelihood, bestOpp)
        }.sortedByDescending { it.likelihood }.take(5)

        val bestOwn = own.firstOrNull { it.name == leadRank.firstOrNull()?.name } ?: own.first()
        val worstAgainstBest = foeLeadRank.mapNotNull { f -> foes.firstOrNull { it.name == f.name }?.let { f to matchupScore(bestOwn, it) } }
        val worst = worstAgainstBest.minByOrNull { it.second }
        val best = worstAgainstBest.maxByOrNull { it.second }
        val openingActions = mutableListOf<OpeningAction>()
        val bestScore = best?.second ?: 0
        val worstScore = worst?.second ?: 0
        openingActions += OpeningAction("攻撃", 10 + bestScore * 2, maxOf(0, -worstScore), "相手先発候補への攻撃相性を基準に評価。実際の技威力・命中・素早さは未入力。")
        if ("崩し" in bestOwn.roles || "物理" in bestOwn.roles || "特殊" in bestOwn.roles) openingActions += OpeningAction("積み・強化", 7 + bestScore - maxOf(0, -worstScore), maxOf(0, -worstScore) + 3, "崩し/攻撃役割タグを参考にした候補。相手の妨害技や即時火力は未計算。")
        if (own.any { it.name != bestOwn.name && ("受け" in it.roles || "ストッパー" in it.roles) }) openingActions += OpeningAction("交代", 8 + worstScore, maxOf(0, bestScore), "控えに受け/ストッパー役がいることを評価。交代先の実際の被ダメージは未計算。")
        if ("サポート" in bestOwn.roles || "先発" in bestOwn.roles) openingActions += OpeningAction("サポート行動", 8 + bestScore, maxOf(0, -worstScore) + 1, "サポート/先発タグを参考にした候補。設置技・壁・妨害の具体的な技構成は未確認。")
        return Result(leadRank, foeLeadRank, openingActions.sortedByDescending { it.score }, listOf(
            "先発候補はタイプ相性と入力された役割タグから推定。相手の選出・先発を確定するものではありません。",
            "相手先発の尤度スコアは確率として校正されていません。表示値は候補の優先度目安です。",
            "技・持ち物・特性・性格・努力値・素早さ実数値・ダメージ計算・相手のプレイ傾向は未反映です。",
            "初手行動は攻撃/積み/交代/サポートの粗い候補比較です。実際の技選択は技情報を確認して判断してください。"
        ))
    }

    private fun parse(raw: String): List<Pokemon> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }; if (p.size < 2 || p[0].isBlank()) return@mapNotNull null
        val ts = p[1].split('/', '・', ',').map { it.trim() }.filter { it in types }.distinct().take(2)
        if (ts.isEmpty()) return@mapNotNull null
        Pokemon(p[0], ts, if (p.size > 2) p[2].split('/', '・', ',').map { it.trim() }.filter { it.isNotBlank() }.toSet() else emptySet())
    }.distinctBy { it.name }.take(6)

    private fun matchupScore(a: Pokemon, d: Pokemon): Int {
        val offense = a.types.map { t -> d.types.fold(0) { acc, target -> acc + when { target in (attack[t] ?: emptySet()) -> 2; target in (immune[t] ?: emptySet()) -> -3; target in (resist[t] ?: emptySet()) -> -1; else -> 0 } } }.maxOrNull() ?: 0
        val defense = d.types.map { t -> a.types.fold(0) { acc, target -> acc + when { target in (attack[t] ?: emptySet()) -> 2; target in (immune[t] ?: emptySet()) -> -2; target in (resist[t] ?: emptySet()) -> -1; else -> 0 } } }.maxOrNull() ?: 0
        return offense - defense
    }
}
