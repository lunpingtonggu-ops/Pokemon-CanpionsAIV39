package jp.championsai.v6

/** V24: transparent heuristic role profiling from confirmed/revealed moves. Not a hidden-set detector. */
object V24OpponentProfileAnalyzer {
    data class Profile(val role: String, val confidence: String, val evidence: List<String>, val cautions: List<String>, val advice: List<String>)

    private data class Rule(val label: String, val words: List<String>, val advice: String)

    private val rules = listOf(
        Rule("積みアタッカー", listOf("つるぎのまい", "りゅうのまい", "わるだくみ", "ちょうのまい", "ビルドアップ", "めいそう", "からをやぶる", "はらだいこ"), "積みを許さず、起点回避やストッパーを残す"),
        Rule("物理アタッカー", listOf("じしん", "インファイト", "フレアドライブ", "とんぼがえり", "すてみタックル", "アイアンヘッド", "じゃれつく", "かげうち"), "物理受け・威嚇・火傷などを候補にする"),
        Rule("特殊アタッカー", listOf("かえんほうしゃ", "りゅうせいぐん", "シャドーボール", "10まんボルト", "ハイドロポンプ", "ムーンフォース", "れいとうビーム", "エナジーボール"), "特殊耐久や技の一貫切りを確認する"),
        Rule("受け・耐久型", listOf("じこさいせい", "なまける", "はねやすめ", "タマゴうみ", "ねむる", "まもる", "どくどく", "やどりぎのタネ"), "回復量を上回る崩し・挑発・積みの可否を考える"),
        Rule("展開・設置サポート", listOf("ステルスロック", "まきびし", "どくびし", "ねばねばネット", "リフレクター", "ひかりのかべ", "おいかぜ", "トリックルーム"), "設置・展開を許す前に挑発や除去手段を検討する"),
        Rule("妨害・状態異常型", listOf("でんじは", "おにび", "あくび", "アンコール", "ちょうはつ", "トリック", "いばる", "キノコのほうし"), "状態異常・技固定・持ち物交換への対策を確認する"),
        Rule("対面操作・交代技型", listOf("とんぼがえり", "ボルトチェンジ", "クイックターン", "すてゼリフ"), "交代先まで想定し、安易な受け出しを避ける")
    )

    fun analyze(revealedMoves: String, observedNotes: String = ""): Profile {
        val moves = revealedMoves.split(',', '、', '/', '\n', ' ').map { it.trim() }.filter { it.isNotBlank() }
        val evidence = mutableListOf<String>()
        val advice = mutableListOf<String>()
        val cautions = mutableListOf<String>()
        val scores = linkedMapOf<String, Int>()
        for (rule in rules) {
            val hits = moves.filter { move -> rule.words.any { key -> move.contains(key) || key.contains(move) && move.length >= 4 } }.distinct()
            if (hits.isNotEmpty()) {
                scores[rule.label] = hits.size
                evidence += "${rule.label}の根拠：${hits.joinToString("・")}"
                advice += rule.advice
            }
        }
        val sorted = scores.entries.sortedByDescending { it.value }
        val role = when {
            sorted.isEmpty() -> "役割未判定"
            sorted.size > 1 && sorted[0].value == sorted[1].value -> "複合型（${sorted[0].key}／${sorted[1].key}）"
            else -> sorted[0].key
        }
        val confidence = when {
            moves.size >= 4 && sorted.isNotEmpty() -> "中（判明技${moves.size}個）"
            moves.size in 1..3 && sorted.isNotEmpty() -> "低〜中（判明技${moves.size}個）"
            else -> "低（技情報不足）"
        }
        if (observedNotes.isNotBlank()) evidence += "追加観察：${observedNotes.trim()}"
        cautions += "技から推測した役割候補であり、型・持ち物・特性・性格・努力値を確定するものではありません。"
        cautions += "同じ技でも複数の役割があり、未公開技や選出・対戦状況で評価は変わります。"
        if (moves.size < 4) cautions += "技が4つ揃っていないため、判定の信頼度は限定的です。"
        if (advice.isEmpty()) advice += "判明技を増やし、実際のダメージ・行動・交代先を観察してから判断する。"
        return Profile(role, confidence, evidence.ifEmpty { listOf("役割を推定できる技の根拠がまだありません。") }, cautions, advice.distinct())
    }
}
