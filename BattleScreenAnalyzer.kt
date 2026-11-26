package jp.championsai.v6

import com.google.mlkit.vision.text.Text

/** Explainable OCR post-processor. Text matches are clues, never authoritative battle state. */
object BattleScreenAnalyzer {
    private val pokemonNames = listOf(
        "フシギバナ","リザードン","カメックス","ピカチュウ","ライチュウ","ニャース","ペルシアン","ウインディ","フーディン","カイリキー","ゲンガー","ガルーラ","スターミー","カビゴン","カイリュー","ミュウツー",
        "メガニウム","バクフーン","オーダイル","クロバット","ランターン","エーフィ","ブラッキー","ハッサム","ヘラクロス","バンギラス","サーナイト","ヤミラミ","クチート","ボーマンダ","メタグロス",
        "ゴウカザル","エンペルト","ドダイトス","ムクホーク","ルカリオ","ガブリアス","ロトム","ユキノオー","マニューラ","ドサイドン","ポリゴンZ",
        "ジャローダ","エンブオー","ダイケンキ","ドリュウズ","ローブシン","ゾロアーク","シャンデラ","サザンドラ","ウルガモス","オノノクス",
        "ブリガロン","マフォクシー","ゲッコウガ","ファイアロー","ギルガルド","ニンフィア","ヌメルゴン","クレッフィ","オンバーン",
        "ジュナイパー","ガオガエン","アシレーヌ","ミミッキュ","カプ・コケコ","カプ・テテフ","カプ・ブルル","カプ・レヒレ","ウツロイド","マッシブーン","フェローチェ","テッカグヤ","カミツルギ","アクジキング","ネクロズマ",
        "ゴリランダー","エースバーン","インテレオン","アーマーガア","オーロンゲ","ドラパルト","ミミズズ","ドドゲザン","サーフゴー","セグレイブ","パオジアン","ディンルー","イーユイ","チオンジェン","テツノカイナ","テツノツツミ","ハバタクカミ","トドロクツキ","コライドン","ミライドン",
        "マスカーニャ","ラウドボーン","ウェーニバル","キョジオーン","ガチグマ","イダイトウ","オオニューラ","アヤシシ","ドヒドイデ","バシャーモ","メガジュペッタ","ジュペッタ","アマージョ","メガガルーラ"
    ).distinct().sortedByDescending { it.length }

    @Volatile private var extraPokemonNames: List<String> = emptyList()
    fun updatePokemonNames(names: List<String>) { extraPokemonNames = names.distinct().sortedByDescending { it.length } }

    private val moveNames = listOf(
        "じしん","げきりん","りゅうせいぐん","ドラゴンアロー","インファイト","フレアドライブ","とびひざげり","ブレイブバード","しんそく","ふいうち","かげうち","シャドーボール","ヘドロばくだん","きあいだま","れいとうビーム","ふぶき","１０まんボルト","10まんボルト","かみなり","ボルトチェンジ","オーバーヒート","だいもんじ","かえんほうしゃ","ハイドロポンプ","なみのり","ねっとう","ムーンフォース","マジカルシャイン","じゃれつく","アイアンヘッド","バレットパンチ","とんぼがえり"," Uターン","ボルトチェンジ","ステルスロック","まきびし","どくびし","おにび","でんじは","あくび","ちょうはつ","アンコール","みがわり","つるぎのまい","りゅうのまい","わるだくみ","めいそう","はねやすめ","じこさいせい","タマゴうみ","こうそくスピン","はたきおとす","はたきおとす","じゃれつく","アイススピナー","こおりのつぶて","アクアジェット","アクアブレイク","ウッドハンマー","グラススライダー","ねこだまし","すてみタックル","おんがえし","のしかかり","ボディプレス","ドレインパンチ","マッハパンチ","きょけんとつげき","テラバースト"
    ).map { it.trim() }.filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }

    data class Snapshot(
        val raw: String,
        val pokemon: List<String>,
        val moves: List<String>,
        val hpHints: List<String>,
        val phase: String,
        val confidence: String,
        val advice: String,
        val upperPokemon: List<String>,
        val lowerPokemon: List<String>
    )

    fun analyze(result: Text): Snapshot {
        val raw = result.text.take(1800)
        val normalized = raw.replace("\n", " ").replace("　", " ")
        val allPokemonNames = (pokemonNames + extraPokemonNames).distinct().sortedByDescending { it.length }
        val pokemonHits = OcrTextMatcher.find(normalized, allPokemonNames).take(8)
        val pokemon = pokemonHits.map { it.name }
        val fuzzyPokemonCount = pokemonHits.count { it.fuzzy }
        // Approximate battle-side grouping from OCR block position. In the usual portrait battle layout,
        // the opponent is upper and the player's active Pokemon is lower; this is only a candidate.
        val positioned = result.textBlocks.mapNotNull { block ->
            val box = block.boundingBox ?: return@mapNotNull null
            val found = OcrTextMatcher.find(block.text, allPokemonNames).map { it.name }
            if (found.isEmpty()) null else Pair(box.centerY(), found)
        }
        val minY = positioned.minOfOrNull { it.first } ?: 0
        val maxY = positioned.maxOfOrNull { it.first } ?: 0
        val midY = (minY + maxY) / 2
        val upperPokemon = positioned.filter { it.first <= midY }.flatMap { it.second }.distinct().take(6)
        val lowerPokemon = positioned.filter { it.first > midY }.flatMap { it.second }.distinct().take(6)
        val moveHits = OcrTextMatcher.find(normalized, moveNames).take(8)
        val moves = moveHits.map { it.name }
        val fuzzyMoveCount = moveHits.count { it.fuzzy }
        val hp = Regex("(?:HP|ＨＰ)?\\s*(\\d{1,3})\\s*%|(?:HP|ＨＰ)\\s*(\\d{1,3})\\s*/\\s*(\\d{1,3})", RegexOption.IGNORE_CASE)
            .findAll(normalized).mapNotNull { m ->
                val percent = m.groupValues[1].takeIf { it.isNotBlank() }?.toIntOrNull()
                    ?: run {
                        val a = m.groupValues[2].toIntOrNull(); val b = m.groupValues[3].toIntOrNull()
                        if (a != null && b != null && b > 0) (a * 100 / b) else null
                    }
                percent?.takeIf { it in 0..100 }?.let { "HPらしき数値 ${it}%" }
            }.distinct().take(4).toList()

        val phase = when {
            listOf("たたかう", "ポケモン", "にげる").all { normalized.contains(it) } -> "コマンド選択画面の可能性"
            listOf("わざ", "PP").all { normalized.contains(it) } || moves.size >= 3 -> "技選択画面の可能性"
            normalized.contains("選出") || normalized.contains("バトルチーム") || normalized.contains("チームを") -> "選出画面の可能性"
            listOf("勝利", "敗北", "WIN", "LOSE", "引き分け").any { normalized.contains(it, true) } -> "対戦結果画面の可能性"
            else -> "対戦画面を確認中"
        }
        val clues = pokemon.size + moves.size + hp.size
        // Confidence is intentionally conservative: a large number of matches is not
        // enough if all text came from one block or the screen phase is unknown.
        val distinctBlocks = positioned.size
        val rawQuality = pokemon.size * 12 + moves.size * 8 + hp.size * 10 + distinctBlocks * 5
        // Fuzzy matches contribute less and reduce the displayed score because they need confirmation.
        val quality = (rawQuality - fuzzyPokemonCount * 7 - fuzzyMoveCount * 5).coerceIn(0, 100)
        val confidence = when {
            quality >= 65 && distinctBlocks >= 3 -> "OCR信頼度：比較的高い（参考値 ${quality}%）"
            quality >= 30 -> "OCR信頼度：中程度・要確認（参考値 ${quality}%）"
            else -> "OCR信頼度：低い・自動判断を保留（参考値 ${quality}%）"
        }
        val advice = buildAdvice(pokemon, moves, hp, phase, fuzzyPokemonCount, fuzzyMoveCount) + "\n【認識精度対策】完全一致と近似一致を分離し、近似一致は確定情報に昇格させません。"
        return Snapshot(raw, pokemon, moves, hp, phase, confidence, advice, upperPokemon, lowerPokemon)
    }

    private fun buildAdvice(pokemon: List<String>, moves: List<String>, hp: List<String>, phase: String, fuzzyPokemonCount: Int, fuzzyMoveCount: Int): String {
        val out = StringBuilder()
        out.append("【画面状況】$phase\n")
        out.append("【あいまい認識】ポケモン${fuzzyPokemonCount}件／技${fuzzyMoveCount}件（候補扱い）\n")
        out.append("【検出ポケモン】${pokemon.joinToString("、").ifBlank { "未確定" }}\n")
        out.append("【検出技】${moves.joinToString("、").ifBlank { "未確定" }}\n")
        out.append("【HP情報】${hp.joinToString("／").ifBlank { "未確定" }}\n")
        out.append("【位置情報】上側候補=${upperPokemon.joinToString("、").ifBlank { "なし" }}／下側候補=${lowerPokemon.joinToString("、").ifBlank { "なし" }}\n")
        if (hp.any { Regex("(\\d+)%").find(it)?.groupValues?.get(1)?.toIntOrNull()?.let { n -> n <= 25 } == true }) {
            out.append("【注意】HPが低い可能性のある表示を検出。先制技・相手の素早さ・交代先への負荷を確認してから判断。\n")
        }
        if (phase.contains("技選択")) out.append("【技選択ヒント】技名の読み取り候補を表示中。相手のタイプ・特性・残りHP・技の命中率を確認し、効果抜群だけで決めない。\n")
        else if (phase.contains("コマンド")) out.append("【行動ヒント】交代する場合は受け先の耐性と次のターンの展開を確認。居座る場合は相手の技範囲と素早さ関係を確認。\n")
        else out.append("【行動ヒント】画面情報が揃うまで選出・技・交代の断定は保留。\n")
        out.append("※信頼度はOCR一致数などから算出した参考値で、正解率ではありません。上下位置は画面全体の文字配置からの推定です。低信頼度では自動選出・技判断を確定しません。")
        return out.toString()
    }
}
