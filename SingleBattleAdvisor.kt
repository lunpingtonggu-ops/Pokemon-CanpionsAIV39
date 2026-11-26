package jp.championsai.v6

/** Explainable rule-based decision support for Pokémon singles. */
object SingleBattleAdvisor {
    data class Input(
        val ownPokemon: String, val opponentPokemon: String,
        val ownHp: Int?, val opponentHp: Int?,
        val ownMoves: String, val revealedOpponentMoves: String,
        val opponentStatus: String, val field: String, val situation: String,
        val damageIfStay: Int? = null, val damageIfSwitch: Int? = null,
        val switchMatchupValue: Int? = null, val stayPressureValue: Int? = null,
        val opponentSwitchProbability: Int? = null, val opponentSetupProbability: Int? = null
    )
    data class Result(val headline: String, val actions: List<String>, val checks: List<String>, val caveat: String)

    private val setup = listOf("つるぎのまい", "りゅうのまい", "わるだくみ", "めいそう", "ちょうのまい", "からをやぶる", "ビルドアップ", "こうそくいどう")
    private val recovery = listOf("じこさいせい", "はねやすめ", "タマゴうみ", "ねむる", "こうごうせい", "なまける", "ちからをすいとる")
    private val priority = listOf("しんそく", "ふいうち", "かげうち", "こおりのつぶて", "アクアジェット", "マッハパンチ", "バレットパンチ", "でんこうせっか", "ねこだまし")
    private val pivot = listOf("とんぼがえり", "ボルトチェンジ", "クイックターン", "すてゼリフ")
    private val hazards = listOf("ステルスロック", "まきびし", "どくびし", "ねばねばネット")
    private val disruption = listOf("おにび", "でんじは", "あくび", "どくどく", "ちょうはつ", "アンコール", "トリック")

    fun advise(input: Input): Result {
        val own = split(input.ownMoves)
        val foe = split(input.revealedOpponentMoves)
        val actions = mutableListOf<String>()
        val checks = mutableListOf<String>()
        val oh = input.ownHp
        val eh = input.opponentHp
        val s = input.situation
        val decision = TurnDecisionEngine.evaluate(TurnDecisionEngine.Input(
            oh, eh, input.damageIfStay, input.damageIfSwitch, input.switchMatchupValue,
            input.stayPressureValue, input.opponentSwitchProbability, input.opponentSetupProbability
        ))
        actions += "【交代 vs 居座り比較】${decision.recommendation}"
        actions += decision.explanation
        actions += "比較信頼度：${decision.confidence}"

        if (oh != null && oh <= 25) actions += "自分のHPが25%以下。相手の先制技・素早さ・技固定の可能性を確認し、居座りと交代を比較。"
        else if (oh != null && oh <= 50) actions += "自分のHPが半分以下。回復・交代・攻撃で負荷をかける選択を比較。"
        if (eh != null && eh <= 25) actions += "相手のHPが25%以下。先制技で縛れるか、交代で温存されるかを確認。"
        else if (eh != null && eh <= 50) actions += "相手のHPが半分以下。確実な処理と交代先への負荷を比較。"
        if (own.any { it in priority }) actions += "自分に先制技候補あり。相手の優先度・無効特性・残HPを確認。"
        if (own.any { it in setup }) actions += "積み技候補あり。相手の交代・状態異常・挑発・アンコールで妨害されない盤面か確認。"
        if (own.any { it in recovery }) actions += "回復技候補あり。相手の積み技や挑発、回復読み交代でテンポを失わないか確認。"
        if (own.any { it in pivot }) actions += "対面操作技候補あり。有利な味方を安全に着地させられるか、相手の交代先まで考慮。"
        if (own.any { it in hazards }) actions += "設置技候補あり。相手の残数・除去技・交代頻度に対して設置ターンの価値を確認。"
        if (own.any { it in disruption }) actions += "妨害技候補あり。ラムのみ等の対策、身代わり、既存状態、挑発を確認。"
        if (foe.any { it in setup }) actions += "相手の積み技が判明。起点を与えないため、即時の妨害・切り返し・特性による対策を確認。"
        if (foe.any { it in hazards }) actions += "相手の設置技が判明。交代回数を抑えるか、除去・無効化手段を検討。"
        if (foe.any { it in disruption }) actions += "相手の妨害技が判明。状態異常・挑発・アンコール・トリック等を警戒。"
        if (s.contains("終盤") || s.contains("詰め") || s.contains("ラス")) actions += "終盤の詰めを優先。相手の残数・先制技・スカーフ候補と自分の勝ち筋を整理し、不要な読み合いを避ける。"
        if (s.contains("交代") || s.contains("サイクル")) actions += "交代判断では受け出し時の被弾、設置技の負荷、次ターンの有利対面まで確認。"
        if (input.ownPokemon.isNotBlank() || input.opponentPokemon.isNotBlank()) checks += "対面：${input.ownPokemon.ifBlank { "自分側未入力" }} vs ${input.opponentPokemon.ifBlank { "相手側未入力" }}。両者のタイプ・特性・持ち物を確認。"
        if (input.opponentStatus.isNotBlank()) checks += "相手の状態：${input.opponentStatus}。火力・素早さ・行動制限への影響を考慮。"
        if (input.field.isNotBlank()) checks += "場の状態：${input.field}。設置技、天候、壁、フィールドの残りターンを確認。"
        if (foe.isNotEmpty()) checks += "判明した相手の技：${foe.joinToString("、")}。未公開技は推測として扱い、断定しない。"
        if (own.isEmpty()) checks += "自分の技が未入力。技候補を入力すると役割を整理できます。"
        checks += "素早さ・タイプ相性・特性・持ち物・ダメージ乱数は入力だけでは確定できません。"
        val headline = when {
            oh != null && oh <= 25 -> "低HP局面：被弾前の処理・先制技・交代を比較"
            eh != null && eh <= 25 -> "相手が瀕死圏の可能性：確実な処理と交代読みを比較"
            foe.any { it in setup } -> "相手の積み技に警戒：起点を与えないことを優先"
            s.contains("終盤") || s.contains("詰め") -> "終盤戦：勝ち筋を残す詰めを優先"
            else -> "シングル対面分析：技・交代・盤面維持を比較"
        }
        if (actions.isEmpty()) actions += "情報不足。相手の公開技、HP、場の状態を追加すると判断材料が増えます。"
        return Result(headline, actions.distinct().take(12), checks.distinct().take(8), decision.caveat + " 入力情報に基づくルールベースの候補であり、最善手や勝利を保証しません。OCRの誤認識にも注意してください。")
    }

    fun liveSingleHint(pokemon: List<String>, moves: List<String>, phase: String): String {
        val out = StringBuilder("【シングル専用チェック】\n")
        if (phase.contains("選出")) out.append("3匹選出を想定し、先発・崩し役・ストッパー・終盤の勝ち筋を分担。\n")
        if (phase.contains("コマンド") || phase.contains("技選択")) out.append("1対1の対面として、居座り／交代／積み／回復／妨害を比較。交代時の被弾と次ターンまで考慮。\n")
        val a = moves.filter { it in setup }; if (a.isNotEmpty()) out.append("積み技候補：${a.joinToString("、")}。積む隙があるか確認。\n")
        val b = moves.filter { it in pivot }; if (b.isNotEmpty()) out.append("対面操作技候補：${b.joinToString("、")}。交代先を安全に着地できるか確認。\n")
        val c = moves.filter { it in priority }; if (c.isNotEmpty()) out.append("先制技候補：${c.joinToString("、")}。相手の残HP・優先度・無効特性を確認。\n")
        if (pokemon.size >= 2) out.append("複数のポケモン名を検出。自分側／相手側の区別は未確定なので画面で確認。\n")
        if (a.isEmpty() && b.isEmpty() && c.isEmpty()) out.append("技の役割は未確定。技名・HP・相手の公開技を確認。\n")
        return out.toString()
    }

    private fun split(text: String) = text.split(',', '、', '/', ' ').map { it.trim() }.filter { it.isNotBlank() }
}
