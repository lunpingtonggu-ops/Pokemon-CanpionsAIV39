package jp.championsai.v6

/**
 * V31: evaluates all 3-of-6 selections against a manually entered opposing six.
 * Uses a compact type-effectiveness table and role-balance heuristics.
 * It is a selection aid, not a full battle simulator or win-rate predictor.
 */
object V31TeamSelectionOptimizer {
    data class Pokemon(val name: String, val types: List<String>, val roles: Set<String>)
    data class RankedSelection(
        val members: List<String>, val score: Int, val coverage: Int,
        val roleBalance: Int, val defensiveRisk: Int, val matchups: List<String>
    )
    data class Result(val ranking: List<RankedSelection>, val ownCount: Int, val foeCount: Int, val notes: List<String>)

    private val typeNames = setOf("ノーマル","ほのお","みず","でんき","くさ","こおり","かくとう","どく","じめん","ひこう","エスパー","むし","いわ","ゴースト","ドラゴン","あく","はがね","フェアリー")
    private val superEffective = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("くさ","こおり","むし","はがね"),
        "みず" to setOf("ほのお","じめん","いわ"), "でんき" to setOf("みず","ひこう"),
        "くさ" to setOf("みず","じめん","いわ"), "こおり" to setOf("くさ","じめん","ひこう","ドラゴン"),
        "かくとう" to setOf("ノーマル","こおり","いわ","あく","はがね"), "どく" to setOf("くさ","フェアリー"),
        "じめん" to setOf("ほのお","でんき","どく","いわ","はがね"), "ひこう" to setOf("くさ","かくとう","むし"),
        "エスパー" to setOf("かくとう","どく"), "むし" to setOf("くさ","エスパー","あく"),
        "いわ" to setOf("ほのお","こおり","ひこう","むし"), "ゴースト" to setOf("エスパー","ゴースト"),
        "ドラゴン" to setOf("ドラゴン"), "あく" to setOf("エスパー","ゴースト"),
        "はがね" to setOf("こおり","いわ","フェアリー"), "フェアリー" to setOf("かくとう","ドラゴン","あく")
    )
    private val notVery = mapOf(
        "ノーマル" to setOf("いわ","はがね"), "ほのお" to setOf("ほのお","みず","いわ","ドラゴン"),
        "みず" to setOf("みず","くさ","ドラゴン"), "でんき" to setOf("でんき","くさ","ドラゴン"),
        "くさ" to setOf("ほのお","くさ","どく","ひこう","むし","ドラゴン","はがね"),
        "こおり" to setOf("ほのお","みず","こおり","はがね"), "かくとう" to setOf("どく","ひこう","エスパー","むし","フェアリー"),
        "どく" to setOf("どく","じめん","いわ","ゴースト"), "じめん" to setOf("くさ","むし"),
        "ひこう" to setOf("でんき","いわ","はがね"), "エスパー" to setOf("エスパー","はがね"),
        "むし" to setOf("ほのお","かくとう","どく","ひこう","ゴースト","はがね","フェアリー"),
        "いわ" to setOf("かくとう","じめん","はがね"), "ゴースト" to setOf("あく"),
        "ドラゴン" to setOf("はがね"), "あく" to setOf("かくとう","あく","フェアリー"),
        "はがね" to setOf("ほのお","みず","でんき","はがね"), "フェアリー" to setOf("ほのお","どく","はがね")
    )
    private val immune = mapOf("ノーマル" to setOf("ゴースト"), "でんき" to setOf("じめん"), "かくとう" to setOf("ゴースト"), "どく" to setOf("はがね"), "じめん" to setOf("ひこう"), "エスパー" to setOf("あく"), "ゴースト" to setOf("ノーマル"), "ドラゴン" to setOf("フェアリー"))

    fun analyze(ownRaw: String, foeRaw: String): Result {
        val own = parse(ownRaw)
        val foes = parse(foeRaw)
        if (own.size != 6) return Result(emptyList(), own.size, foes.size, listOf("自分の6匹を正確に入力してください。形式：名前|タイプ1/タイプ2|役割。", "タイプは日本語。役割は先発/崩し/受け/ストッパー/掃除役/高速/物理/特殊/サポートなど。"))
        if (foes.isEmpty()) return Result(emptyList(), own.size, 0, listOf("相手のポケモンを最低1匹入力してください。相手の6匹が分かるほど選出評価が正確になります。"))
        val combos = mutableListOf<RankedSelection>()
        for (a in 0 until 4) for (b in a + 1 until 5) for (c in b + 1 until 6) {
            val trio = listOf(own[a], own[b], own[c])
            val matchupLines = foes.map { foe ->
                val best = trio.maxBy { attackMatchup(it, foe) }
                val value = attackMatchup(best, foe)
                "${foe.name}←${best.name}(${if (value >= 3) "有利" else if (value <= -2) "不利" else "五分"})"
            }
            val coverage = foes.sumOf { foe -> trio.maxOf { attackMatchup(it, foe) } }
            val roleBalance = roleScore(trio)
            val risk = foes.sumOf { foe -> trio.minOf { defensiveRisk(it, foe) } }
            val score = (coverage * 3 + roleBalance - risk * 2).coerceIn(-200, 200)
            combos += RankedSelection(trio.map { it.name }, score, coverage, roleBalance, risk, matchupLines)
        }
        val ranked = combos.sortedWith(compareByDescending<RankedSelection> { it.score }.thenByDescending { it.coverage }.thenBy { it.defensiveRisk }).take(10)
        return Result(ranked, own.size, foes.size, listOf(
            "自分6匹から3匹の全20通りを比較し、上位10候補を表示しています。",
            "タイプ相性と入力された役割タグによる簡易評価です。技・持ち物・特性・努力値・テラスタル等は完全には反映しません。",
            "相手の未入力ポケモンは評価対象外です。相手6匹が揃わない場合、選出順位は暫定です。",
            "スコアは相対評価であり、勝率や勝利保証ではありません。先発候補は役割タグ「先発」を参考にします。"
        ))
    }

    private fun parse(raw: String): List<Pokemon> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map { it.trim() }
        if (p.size < 2 || p[0].isBlank()) return@mapNotNull null
        val types = p[1].split('/', '・', ',').map { it.trim() }.filter { it in typeNames }.distinct().take(2)
        if (types.isEmpty()) return@mapNotNull null
        val roles = if (p.size >= 3) p[2].split('/', '・', ',').map { it.trim() }.filter { it.isNotBlank() }.toSet() else emptySet()
        Pokemon(p[0], types, roles)
    }.distinctBy { it.name }.take(6)

    private fun attackMatchup(attacker: Pokemon, defender: Pokemon): Int {
        val best = attacker.types.maxOf { type ->
            var score = 0
            defender.types.forEach { target ->
                score += when {
                    target in (superEffective[type] ?: emptySet()) -> 2
                    target in (immune[type] ?: emptySet()) -> -3
                    target in (notVery[type] ?: emptySet()) -> -1
                    else -> 0
                }
            }
            score
        }
        val roleBonus = if ("崩し" in attacker.roles || "物理" in attacker.roles || "特殊" in attacker.roles) 1 else 0
        return best + roleBonus
    }

    private fun defensiveRisk(own: Pokemon, foe: Pokemon): Int {
        val worst = foe.types.map { attack ->
            own.types.map { target ->
                when {
                    target in (superEffective[attack] ?: emptySet()) -> 2
                    target in (immune[attack] ?: emptySet()) -> -2
                    target in (notVery[attack] ?: emptySet()) -> -1
                    else -> 0
                }
            }.sum()
        }.maxOrNull() ?: 0
        return worst.coerceAtLeast(0)
    }

    private fun roleScore(team: List<Pokemon>): Int {
        val tags = team.flatMap { it.roles }.toSet()
        var score = 0
        if ("先発" in tags) score += 3
        if ("崩し" in tags) score += 3
        if ("受け" in tags) score += 2
        if ("ストッパー" in tags) score += 3
        if ("掃除役" in tags) score += 3
        if ("高速" in tags) score += 2
        if ("サポート" in tags) score += 2
        if (team.count { "物理" in it.roles } > 0 && team.count { "特殊" in it.roles } > 0) score += 2
        if (team.map { it.types }.flatten().distinct().size >= 5) score += 2
        return score
    }
}
