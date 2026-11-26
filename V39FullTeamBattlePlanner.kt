package jp.championsai.v6

/**
 * V39: integrates six-to-three selection, lead planning and role-based win-condition coverage.
 * All scores are relative heuristics from entered species/types/roles, not win probabilities.
 */
object V39FullTeamBattlePlanner {
    data class RankedPlan(
        val members: List<String>, val totalScore: Int, val selectionScore: Int,
        val leadName: String, val leadScore: Int, val winCondition: String,
        val roleCoverage: Int, val matchupSummary: List<String>, val openingActions: List<String>
    )
    data class Result(val ranking: List<RankedPlan>, val ownCount: Int, val foeCount: Int, val recommendation: String, val notes: List<String>)

    private data class Entry(val name: String, val line: String, val roles: Set<String>)

    fun analyze(ownRaw: String, foeRaw: String): Result {
        val own = parse(ownRaw)
        val foes = parse(foeRaw)
        if (own.size != 6 || foes.isEmpty()) return Result(emptyList(), own.size, foes.size, "入力不足", listOf(
            "自分の6匹を入力し、相手も分かる範囲で1匹以上入力してください。",
            "形式：名前|タイプ1/タイプ2|役割タグ（1行1匹）",
            "役割タグ例：先発/崩し/受け/ストッパー/掃除役/高速/物理/特殊/サポート/積み/対面操作",
            "例：ガブリアス|ドラゴン/じめん|先発/物理/崩し"
        ))

        val base = V31TeamSelectionOptimizer.analyze(ownRaw, foeRaw)
        if (base.ranking.isEmpty()) return Result(emptyList(), own.size, foes.size, "選出評価を作成できません", base.notes)
        val byName = own.associateBy { it.name }
        val plans = base.ranking.mapNotNull { selection ->
            val trio = selection.members.mapNotNull(byName::get)
            if (trio.size != 3) return@mapNotNull null
            val trioRaw = trio.joinToString("\n") { it.line }
            val lead = V32LeadAndOpeningPlanner.analyze(trioRaw, foeRaw)
            val bestLead = lead.ownLeads.firstOrNull()
            val tags = trio.flatMap { it.roles }.toSet()
            val coverage = roleCoverage(tags)
            val winPath = winCondition(tags)
            val leadScore = bestLead?.score ?: 0
            val opening = lead.openings.take(3).map { "${it.action}(${it.score})" }
            val total = (selection.score + leadScore * 2 + coverage * 3).coerceIn(-300, 300)
            RankedPlan(
                selection.members, total, selection.score, bestLead?.name ?: "未判定", leadScore,
                winPath, coverage, selection.matchups, opening
            )
        }.sortedWith(compareByDescending<RankedPlan> { it.totalScore }.thenByDescending { it.roleCoverage })
            .distinctBy { it.members }.take(10)
        if (plans.isEmpty()) return Result(emptyList(), own.size, foes.size, "選出候補なし", listOf("入力したタイプ・役割タグを確認してください。"))
        val best = plans.first()
        return Result(plans, own.size, foes.size,
            "推奨選出：${best.members.joinToString("・")}／先発候補：${best.leadName}／勝ち筋：${best.winCondition}",
            listOf(
                "自分6匹から3匹の全20通りを基礎評価し、上位候補に先発評価と役割・勝ち筋評価を統合しています。",
                "相手の入力が一部だけなら未入力の相手ポケモンは評価されません。相手6匹が揃うほど比較対象が増えます。",
                "タイプ相性はV31、先発と初手候補はV32の既存ヒューリスティックを利用しています。技・持ち物・特性・実数値・ダメージを完全再現しません。",
                "役割タグから崩し・受け・ストッパー・掃除役・サポート等の役割バランスと想定勝ち筋を文章化します。実際の勝ち筋の成立を保証するものではありません。",
                "総合スコアは相対評価であり、勝率・最善手の保証ではありません。選出後は対戦中のHP・技公開・場の状態に応じて再評価してください。"
            ))
    }

    private fun parse(raw: String): List<Entry> = raw.lines().mapNotNull { line ->
        val p = line.split('|').map(String::trim)
        if (p.size < 2 || p[0].isBlank()) return@mapNotNull null
        val roles = if (p.size >= 3) p[2].split('/', '・', ',').map(String::trim).filter(String::isNotBlank).toSet() else emptySet()
        Entry(p[0], line.trim(), roles)
    }.distinctBy { it.name }.take(6)

    private fun roleCoverage(tags: Set<String>): Int {
        var score = 0
        listOf("先発", "崩し", "受け", "ストッパー", "掃除役", "高速", "サポート", "対面操作").forEach { if (it in tags) score += 2 }
        if ("物理" in tags && "特殊" in tags) score += 3
        if ("積み" in tags && ("ストッパー" in tags || "受け" in tags)) score += 2
        return score
    }

    private fun winCondition(tags: Set<String>): String = when {
        "積み" in tags && "掃除役" in tags -> "積みで崩し、終盤に掃除役で締める"
        "崩し" in tags && "掃除役" in tags -> "崩し役で相手を削り、掃除役を通す"
        "対面操作" in tags && "崩し" in tags -> "対面操作で崩し役を安全に着地させる"
        "受け" in tags && "ストッパー" in tags -> "受けで消耗を抑え、ストッパーで相手の展開を止める"
        "サポート" in tags && "高速" in tags -> "サポートで盤面を整え、高速枠で主導権を取る"
        "崩し" in tags -> "崩し役を中心に相手の受け先を削る"
        "掃除役" in tags -> "終盤まで掃除役を温存して詰める"
        else -> "対面相性を活かして有利交換を重ねる（役割タグの追加で精度向上）"
    }
}
