package jp.championsai.v6

/**
 * Curated public-source research notes. These are strategy heuristics inferred from
 * public titles/descriptions/articles, not a claim that every video was watched.
 */
object CreatorResearchStore {
    data class Note(val creator: String, val principle: String, val use: String, val weight: Int = 1)

    private val notes = listOf(
        Note("くろこ", "環境に合わせて採用ポケモン・型を更新し、個別ポケモンの強みと対策対象を明確にする", "相手の並びに対して刺さる駒と止められる駒を分け、選出候補を比較する"),
        Note("バンビー", "構築単位の相性・コンボ・型判別を重視し、相手のポケモンから型を推測する", "技・持ち物・特性の判明情報を蓄積し、未判明枠は複数候補で管理する"),
        Note("ムー", "固定選出に頼らず、相手の誰に誰を投げる必要があるか、選出が破綻する相手は誰かを考える", "6匹全員の役割と相手への担当を照合し、特定の相手に選出が崩される場合は警告する"),
        Note("シグマ", "使いたいポケモンの特徴理解→相性の良い構築要素→狙う勝ち筋→構築完成の順で考える", "単体評価だけでなく、構築内の役割圧縮・勝ち筋・補完関係を評価する"),
        Note("あいまる", "高レート帯の実戦配信・試合ごとの択の変化を通じて、局面判断や読み合いを検討する", "技選択・交代の候補を複数提示し、相手の行動別に分岐する"),
    )

    fun livePrinciples(detected: List<String>): String {
        val names = detected.joinToString("、").ifBlank { "未検出" }
        return buildString {
            append("【実況者研究から抽出した判断軸】\n")
            append("検出候補：$names\n")
            notes.forEach { append("・${it.creator}（均等配分 ${it.weight}/5）：${it.use}\n") }
            append("5人を同じ優先度で扱い、特定の実況者の考え方を優先しません。各原則は独立した判断材料として並列に提示します。\n")
            append("※公開動画の一覧・説明文・公開記事から整理した一般原則。各試合の映像を全フレーム解析した結果ではなく、実況者本人の発言を逐語引用したものでもありません。")
        }
    }

    fun summary(): String = notes.joinToString("\n") { "${it.creator}（均等優先度 ${it.weight}/5）：${it.principle}" }
}
