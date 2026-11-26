package jp.championsai.v6

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private val requestCapture = 4102
    private lateinit var projectionManager: MediaProjectionManager
    private lateinit var stats: TextView
    private lateinit var report: TextView
    private lateinit var ownTeam: EditText
    private lateinit var opponent: EditText
    private lateinit var lead: EditText
    private lateinit var moves: EditText
    private lateinit var notes: EditText
    private lateinit var resultSpinner: Spinner
    private lateinit var adviceSpinner: Spinner
    private lateinit var creatorSpinner: Spinner
    private lateinit var videoUrl: EditText
    private lateinit var videoPokemon: EditText
    private lateinit var videoSituation: EditText
    private lateinit var videoAction: EditText
    private lateinit var videoOutcome: EditText
    private lateinit var videoTakeaway: EditText
    private lateinit var videoReport: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 36)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        layout.addView(label("⚔ Champions AI V39｜シングル総合コーチ", 25))
        layout.addView(label("V38までの全機能を継承。V39では6匹からの選出・先発・初手・役割バランス・勝ち筋をまとめて評価します。", 14))
        scheduleMetaRefresh()
        val metaStore = MetaTrendStore(this)
        val metaReport = label(metaStore.summary(), 13)
        if (!metaStore.isFresh()) {
            Thread {
                val updated = try { metaStore.refresh(force = true) } catch (_: Exception) { null }
                if (updated != null) runOnUiThread { metaReport.text = updated }
            }.start()
        }
        layout.addView(label("① 最新シングル環境・流行データ", 21))
        layout.addView(label("公開APIからランキング順位と上位ポケモンの技・持ち物・特性などを取得します。通信環境が必要です。", 13))
        layout.addView(Button(this).apply {
            text = "最新環境を取得・更新"
            setOnClickListener {
                isEnabled = false; text = "取得中…"
                Thread {
                    val message = try { MetaTrendStore(this@MainActivity).refresh(force = true) }
                    catch (e: Exception) { "取得できませんでした：${e.message ?: "通信エラー"}\nネット接続を確認して再試行してください。" }
                    runOnUiThread { metaReport.text = message; isEnabled = true; text = "最新環境を取得・更新" }
                }.start()
            }
        })
        layout.addView(metaReport)
        layout.addView(label("データ出典：Champions Battle Data API（非公式）。取得データはキャッシュし、約12時間ごとに自動更新を試みます。", 11))
        layout.addView(Button(this).apply {
            text = "マルチウィンドウの使い方"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("画面分割で使う方法")
                    .setMessage("1. このアプリとポケモンチャンピオンズを一度ずつ開く\n2. Androidの履歴画面を開く\n3. アプリのアイコンをタップして「分割画面」を選ぶ\n4. もう片方にポケモンチャンピオンズを選ぶ\n\n端末・Androidバージョン・ゲーム側の対応状況によって表示できない場合があります。")
                    .setPositiveButton("閉じる", null).show()
            }
        })
        layout.addView(label("V12までの機能を引き継ぎ、V13ではシングルバトルの判断補助を追加。ダブルバトルの盤面判断には対応しません。", 14))
        val overlayButton = Button(this).apply {
            text = "① 他のアプリの上に表示を許可"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else toast("オーバーレイは許可済みです")
            }
        }
        val startButton = Button(this).apply {
            text = "② 画面読み取りを開始"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) { toast("先に①の許可をしてください"); return@setOnClickListener }
                startActivityForResult(projectionManager.createScreenCaptureIntent(), requestCapture)
            }
        }
        val stopButton = Button(this).apply {
            text = "③ 読み取りを停止"
            setOnClickListener { stopService(Intent(this@MainActivity, CaptureService::class.java)); toast("読み取りを停止しました") }
        }
        layout.addView(overlayButton); layout.addView(startButton); layout.addView(stopButton)
        layout.addView(label("V13シングル専用：OCR候補に加え、1対1の対面・交代・積み技・先制技・回復・終盤の詰めを確認します。自分側／相手側の自動判別は未確定です。", 13))

        layout.addView(label("④ 対戦結果を記録", 20))
        ownTeam = edit("自分の選出（例：ガブリアス、ゲンガー、カイリュー）")
        opponent = edit("相手のポケモン・構築（分かる範囲で）")
        lead = edit("自分の先発ポケモン（V9）")
        moves = edit("使用した技（カンマ・読点区切り、V9）")
        layout.addView(ownTeam); layout.addView(opponent); layout.addView(lead); layout.addView(moves)
        val resultGroup = spinnerGroup(listOf("勝ち", "負け", "引き分け", "未記録"), "勝敗")
        resultSpinner = resultGroup.second; layout.addView(resultGroup.first)
        val adviceGroup = spinnerGroup(listOf("AIの助言が役立った", "一部役立った", "役立たなかった", "助言を使っていない"), "AI助言の評価")
        adviceSpinner = adviceGroup.second; layout.addView(adviceGroup.first)
        notes = edit("対戦メモ（相手の型、反省点など）")
        val save = Button(this).apply {
            text = "対戦記録を保存"
            setOnClickListener {
                if (ownTeam.text.toString().isBlank()) { ownTeam.error = "自分の選出を入力してください"; return@setOnClickListener }
                LearningStore(this@MainActivity).save(
                    ownTeam.text.toString(), opponent.text.toString(), resultSpinner.selectedItem.toString(),
                    adviceSpinner.selectedItem.toString(), notes.text.toString(), lead.text.toString(), moves.text.toString()
                )
                toast("対戦記録を保存しました（V8までの記録も保持）")
                ownTeam.text.clear(); opponent.text.clear(); lead.text.clear(); moves.text.clear(); notes.text.clear()
                refreshReports()
            }
        }
        layout.addView(notes); layout.addView(save)

        layout.addView(label("⑤ 選出候補を総合評価（V11：自分の履歴＋動画研究）", 20))
        val candidateTeam = edit("評価したい選出3匹")
        val candidateOpponent = edit("相手のポケモン・構築（任意）")
        val estimateText = label("選出候補を入力して評価してください。", 15)
        layout.addView(Button(this).apply {
            text = "自分の履歴＋動画研究で総合評価"
            setOnClickListener {
                if (candidateTeam.text.isBlank()) { candidateTeam.error = "選出を入力してください"; return@setOnClickListener }
                val e = LearningStore(this@MainActivity).estimate(candidateTeam.text.toString(), candidateOpponent.text.toString())
                val personal = LearningStore(this@MainActivity).personalAdvice(candidateTeam.text.toString())
                val video = VideoStudyStore(this@MainActivity).matchingAdvice(candidateTeam.text.toString(), candidateOpponent.text.toString())
                estimateText.text = "【過去ログ評価】\n参考スコア：${e.percent}%／参照試合数：${e.samples}\n${e.label}\n\n$personal\n\n$video\n\n※参考情報です。対戦中の盤面を完全に理解して最善手を保証するものではありません。"
            }
        })
        layout.addView(candidateTeam); layout.addView(candidateOpponent); layout.addView(estimateText)

        layout.addView(label("⑥ V8までの学習状況", 20))
        stats = label("", 15); layout.addView(stats)
        layout.addView(Button(this).apply { text = "学習状況を更新"; setOnClickListener { refreshReports() } })
        layout.addView(Button(this).apply {
            text = "保存した対戦データを表示"
            setOnClickListener { android.app.AlertDialog.Builder(this@MainActivity).setTitle("対戦データ").setMessage(LearningStore(this@MainActivity).exportText().take(5000).ifBlank { "まだ記録がありません" }).setPositiveButton("閉じる", null).show() }
        })

        layout.addView(label("⑦ V9 詳細集計レポート", 20))
        report = label("", 14); layout.addView(report)
        layout.addView(Button(this).apply { text = "V9集計を更新"; setOnClickListener { refreshReports() } })
        layout.addView(Button(this).apply {
            text = "対戦ログをすべて削除"
            setOnClickListener { android.app.AlertDialog.Builder(this@MainActivity).setMessage("端末内の過去ログをすべて削除しますか？").setNegativeButton("キャンセル", null).setPositiveButton("削除") { _, _ -> LearningStore(this@MainActivity).clear(); refreshReports() }.show() }
        })
        layout.addView(label("⑧ 実況者研究（5人を同じ優先度で分析）", 20))
        layout.addView(label("くろこ・バンビー・ムー・シグマ・あいまるの公開動画一覧、説明文、公開記事から整理した一般的な判断軸を対戦助言に反映します。動画全編の自動視聴・字幕取得ではありません。動画を見て気づいた局面は下から追加記録できます。", 13))
        layout.addView(label(CreatorResearchStore.summary(), 13))
        layout.addView(label("⑨ OCR画面推移の記録", 20))
        layout.addView(label("連続フレームで繰り返し検出されたポケモン名・技名を安定候補として表示します。また、変化したOCR画面候補を端末内に保存し、対戦後に見返せます。表示内容は確定した行動ログではありません。", 13))
        val observationReport = label(BattleObservationStore(this).summary(), 12)
        layout.addView(Button(this).apply {
            text = "直近のOCR推移を表示"
            setOnClickListener { observationReport.text = BattleObservationStore(this@MainActivity).summary() }
        })
        layout.addView(observationReport)
        layout.addView(Button(this).apply {
            text = "OCR推移データを削除"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setMessage("端末内のOCR推移データを削除しますか？")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("削除") { _, _ ->
                        BattleObservationStore(this@MainActivity).clear()
                        observationReport.text = "OCR推移データを削除しました。"
                    }.show()
            }
        })
        creatorSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("くろこ", "バンビー", "ムー", "シグマ", "あいまる"))
        }
        layout.addView(label("実況者", 14)); layout.addView(creatorSpinner)
        videoUrl = edit("YouTube動画URL")
        videoPokemon = edit("注目したポケモン・構築")
        videoSituation = edit("状況（例：相手の交代読み、終盤）")
        videoAction = edit("判断（例：交代、技選択、選出）")
        videoOutcome = edit("結果（例：有利対面を維持、読み外し）")
        videoTakeaway = edit("学んだこと・AIに参考にしてほしい点")
        layout.addView(videoUrl); layout.addView(videoPokemon); layout.addView(videoSituation)
        layout.addView(videoAction); layout.addView(videoOutcome); layout.addView(videoTakeaway)
        layout.addView(Button(this).apply {
            text = "動画研究メモを保存"
            setOnClickListener {
                if (videoUrl.text.isBlank() && videoTakeaway.text.isBlank()) {
                    toast("動画URLまたは学んだことを入力してください"); return@setOnClickListener
                }
                VideoStudyStore(this@MainActivity).save(
                    creatorSpinner.selectedItem.toString(), videoUrl.text.toString(),
                    videoPokemon.text.toString(), videoSituation.text.toString(),
                    videoAction.text.toString(), videoOutcome.text.toString(), videoTakeaway.text.toString()
                )
                videoUrl.text.clear(); videoPokemon.text.clear(); videoSituation.text.clear()
                videoAction.text.clear(); videoOutcome.text.clear(); videoTakeaway.text.clear()
                toast("動画研究メモを保存しました"); refreshVideoReport()
            }
        })
        videoReport = label("", 14); layout.addView(videoReport)
        layout.addView(Button(this).apply { text = "動画研究データを更新"; setOnClickListener { refreshVideoReport() } })
        layout.addView(Button(this).apply {
            text = "動画研究メモをすべて削除"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity).setMessage("動画研究メモをすべて削除しますか？")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("削除") { _, _ -> VideoStudyStore(this@MainActivity).clear(); refreshVideoReport() }.show()
            }
        })

        layout.addView(label("⑨ V13 シングルバトル専用・ターン判断", 21))
        layout.addView(label("自分と相手の現在の対面を入力すると、攻撃・交代・積み・回復・妨害の判断材料を整理します。ダブルバトルの複数対面には対応しません。", 13))
        val singleOwn = edit("自分の場のポケモン")
        val singleFoe = edit("相手の場のポケモン")
        val singleOwnHp = edit("自分のHP割合（0〜100）")
        val singleFoeHp = edit("相手のHP割合（0〜100）")
        val singleOwnMoves = edit("自分の技（例：じしん、つるぎのまい、まもる）")
        val singleFoeMoves = edit("相手の判明した技（分かる範囲）")
        val singleStatus = edit("相手の状態（例：麻痺、火傷、毒、なし）")
        val singleField = edit("場の状態（例：ステロ、天候、壁、フィールド）")
        val singleSituation = edit("状況（例：有利対面、交代読み、終盤の詰め）")
        layout.addView(label("V20：交代・居座りの裏目比較（V22では行動記録も反映）", 18))
        val damageStay = edit("居座った場合に受ける予想ダメージ％（0〜100）")
        val damageSwitch = edit("交代先が受ける予想ダメージ％（0〜100）")
        val switchMatchup = edit("交代先の対面評価（-50不利〜+50有利）")
        val stayPressure = edit("居座り時に相手へ与える圧力（0〜50）")
        val foeSwitchProb = edit("相手が交代する予想確率％（0〜100）")
        val foeSetupProb = edit("相手が積み・補助技を使う予想確率％（残りは攻撃）")
        listOf(singleOwn, singleFoe, singleOwnHp, singleFoeHp, singleOwnMoves, singleFoeMoves, singleStatus, singleField, singleSituation,
            damageStay, damageSwitch, switchMatchup, stayPressure, foeSwitchProb, foeSetupProb).forEach { layout.addView(it) }
        val singleReport = label("対面情報を入力して分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "シングルのターン判断を分析"
            setOnClickListener {
                fun hpValue(field: EditText): Int? = field.text.toString().trim().removeSuffix("%").toIntOrNull()?.takeIf { it in 0..100 }
                fun number(field: EditText, min: Int, max: Int): Int? = field.text.toString().trim().toIntOrNull()?.takeIf { it in min..max }
                val result = SingleBattleAdvisor.advise(SingleBattleAdvisor.Input(
                    singleOwn.text.toString(), singleFoe.text.toString(), hpValue(singleOwnHp), hpValue(singleFoeHp),
                    singleOwnMoves.text.toString(), singleFoeMoves.text.toString(), singleStatus.text.toString(),
                    singleField.text.toString(), singleSituation.text.toString(),
                    number(damageStay, 0, 100), number(damageSwitch, 0, 100), number(switchMatchup, -50, 50),
                    number(stayPressure, 0, 50), number(foeSwitchProb, 0, 100), number(foeSetupProb, 0, 100)
                ))
                singleReport.text = "【${result.headline}】\n\n" + result.actions.joinToString("\n・", prefix = "・") +
                    "\n\n【確認事項】\n" + result.checks.joinToString("\n・", prefix = "・") + "\n\n【注意】\n${result.caveat}"
            }
        })
        layout.addView(singleReport)

        layout.addView(label("V22：相手の行動予測＋最大2ターンの交代先比較", 19))
        layout.addView(label("相手の公開技とHPから、攻撃・交代/対面操作・積み・回復・妨害・設置の行動傾向をルールベースで推定。交代先を複数登録して居座りと比較します。", 13))
        val v21OwnAttackDamage = edit("こちらが攻撃した場合の相手への予想ダメージ％")
        val v21SwitchCandidates = EditText(this).apply {
            hint = "交代先候補（1行に1匹）\nポケモン名|対面評価(-50〜50)|交代時被ダメージ％|設置技など追加負荷％\n例：ドヒドイデ|35|18|12\n例：カイリュー|20|25|0"
            minLines = 4; gravity = Gravity.TOP; textSize = 14f; setPadding(12, 10, 12, 10)
        }
        val v21Field = edit("場の追加情報（例：ステロ、壁、天候、残りターン）")
        layout.addView(v21OwnAttackDamage); layout.addView(v21SwitchCandidates); layout.addView(v21Field)
        val v21Report = label("相手の公開技・HP・交代候補を入力して分析してください。", 14)
        val v22Learning = V22ActionLearningStore(this)
        var latestPrediction: V21OpponentActionPredictor.Prediction? = null
        val actualActionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("攻撃", "交代/対面操作", "積み", "回復", "妨害", "設置"))
        }
        layout.addView(Button(this).apply {
            text = "V22：行動予測＋2ターン比較"
            setOnClickListener {
                fun v21Number(field: EditText, minValue: Int, maxValue: Int): Int? =
                    field.text.toString().trim().removeSuffix("%").toIntOrNull()?.takeIf { it in minValue..maxValue }
                val candidates = V21MultiTurnSearchEngine.parseSwitchCandidates(
                    v21SwitchCandidates.text.toString(), v21Number(damageSwitch, 0, 100), v21Number(switchMatchup, -50, 50)
                )
                val result = V21MultiTurnSearchEngine.evaluate(V21MultiTurnSearchEngine.Input(
                    v21Number(singleOwnHp, 0, 100), v21Number(singleFoeHp, 0, 100),
                    v21Number(damageStay, 0, 100), v21Number(v21OwnAttackDamage, 0, 100),
                    v21Number(stayPressure, 0, 50), v21Number(damageSwitch, 0, 100),
                    v21Number(switchMatchup, -50, 50), candidates,
                    singleFoeMoves.text.toString(), listOf(singleField.text.toString(), v21Field.text.toString()).filter { it.isNotBlank() }.joinToString("、"),
                    v22Learning.counts()
                ))
                latestPrediction = result.prediction
                v21Report.text = buildString {
                    append("【V22：${result.recommendation}】\n")
                    append("探索範囲：${result.horizon}／参考信頼度：${result.confidence}\n\n")
                    append("【相手の行動予測】\n")
                    append(result.prediction.probabilities.entries.joinToString("\n") { "${when (it.key) {
                        V21OpponentActionPredictor.Action.ATTACK -> "攻撃"
                        V21OpponentActionPredictor.Action.SWITCH -> "交代/対面操作"
                        V21OpponentActionPredictor.Action.SETUP -> "積み"
                        V21OpponentActionPredictor.Action.RECOVER -> "回復"
                        V21OpponentActionPredictor.Action.DISRUPT -> "妨害"
                        V21OpponentActionPredictor.Action.HAZARD -> "設置"
                    }}：${it.value}%" })
                    append("\n予測根拠：${result.prediction.evidence.joinToString("；")}\n")
                    if (result.options.isNotEmpty()) {
                        append("\n【選択肢ランキング】\n")
                        result.options.forEachIndexed { index, option ->
                            append("${index + 1}位 ${option.action}：${"%.1f".format(option.expectedScore)}点（最悪分岐 ${option.worstBranch}点）\n")
                            option.explanation.forEach { append("・$it\n") }
                        }
                    }
                    append("\n【注意】\n${result.notes.joinToString("\n・", prefix = "・")}\n")
                    append(result.prediction.caveat)
                }
            }
        })
        layout.addView(v21Report)
        layout.addView(label("V22：実際の相手行動を記録して予測を改善", 18))
        layout.addView(label("分析後、相手が実際に選んだ行動を選択して記録。記録件数に応じて、行動予測へ最大40%まで反映します。", 13))
        layout.addView(actualActionSpinner)
        layout.addView(Button(this).apply {
            text = "実際の相手行動を記録"
            setOnClickListener {
                if (latestPrediction == null) { toast("先にV22分析を実行してください"); return@setOnClickListener }
                val action = when (actualActionSpinner.selectedItemPosition) {
                    0 -> V21OpponentActionPredictor.Action.ATTACK
                    1 -> V21OpponentActionPredictor.Action.SWITCH
                    2 -> V21OpponentActionPredictor.Action.SETUP
                    3 -> V21OpponentActionPredictor.Action.RECOVER
                    4 -> V21OpponentActionPredictor.Action.DISRUPT
                    else -> V21OpponentActionPredictor.Action.HAZARD
                }
                v22Learning.record(action)
                v21Report.append("\n\n【V22学習記録】実際の行動：${actualActionSpinner.selectedItem}／累計${v22Learning.sampleCount()}件。次回分析から反映します。")
            }
        })
        layout.addView(Button(this).apply {
            text = "V22の行動記録をリセット"
            setOnClickListener { v22Learning.clear(); toast("行動記録をリセットしました") }
        })

        layout.addView(label("V23：ダメージ乱数・撃破圏チェック", 19))
        layout.addView(label("最低〜最高ダメージを入力して、相手を倒せる確率と自分が倒される確率を概算します。HP・ダメージは％で入力。", 13))
        val v23OwnMin = edit("こちらの攻撃：最低ダメージ％")
        val v23OwnMax = edit("こちらの攻撃：最高ダメージ％")
        val v23FoeMin = edit("相手の攻撃：最低ダメージ％")
        val v23FoeMax = edit("相手の攻撃：最高ダメージ％")
        layout.addView(v23OwnMin); layout.addView(v23OwnMax); layout.addView(v23FoeMin); layout.addView(v23FoeMax)
        val v23DamageReport = label("自分・相手の残りHPとダメージ範囲を入力してください。", 14)
        layout.addView(Button(this).apply {
            text = "V23：撃破・生存確率を計算"
            setOnClickListener {
                fun v23Num(field: EditText): Int? = field.text.toString().trim().removeSuffix("%").toIntOrNull()?.takeIf { it in 0..100 }
                val ownHp = v23Num(singleOwnHp); val foeHp = v23Num(singleFoeHp)
                val a = v23Num(v23OwnMin); val b = v23Num(v23OwnMax)
                val c = v23Num(v23FoeMin); val d = v23Num(v23FoeMax)
                if (ownHp == null || ownHp == 0 || foeHp == null || foeHp == 0 || a == null || b == null || c == null || d == null || a > b || c > d) {
                    toast("HPは1〜100、ダメージは0〜100で、最低値≦最高値にしてください"); return@setOnClickListener
                }
                val result = V23DamageRangeAnalyzer.analyze(ownHp, foeHp,
                    V23DamageRangeAnalyzer.Range(a, b), V23DamageRangeAnalyzer.Range(c, d))
                v23DamageReport.text = buildString {
                    append("【${result.summary}】\n\n")
                    append("相手撃破：約${result.foeKoChance}%\n自分の被撃破：約${result.ownKoChance}%\n生存：約${result.ownSurvivalChance}%\n")
                    append("被弾後HP：約${result.bestIncomingHp}〜${result.worstIncomingHp}%\n\n")
                    append(result.notes.joinToString("\n・", prefix = "・"))
                }
            }
        })
        layout.addView(v23DamageReport)

        layout.addView(label("V24：相手の型・役割推定と対策整理", 19))
        layout.addView(label("相手の判明技を入力すると、積み・物理・特殊・受け・設置・妨害などの役割候補を根拠付きで推定します。", 13))
        val v24Moves = edit("相手の判明技（例：じしん、りゅうのまい、とんぼがえり）")
        val v24Notes = edit("観察メモ（例：HPの減り方、交代傾向、確認できた行動）")
        layout.addView(v24Moves); layout.addView(v24Notes)
        val v24Report = label("判明技を入力して分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V24：相手の役割と対策を分析"
            setOnClickListener {
                if (v24Moves.text.isBlank()) { v24Moves.error = "判明技を1つ以上入力してください"; return@setOnClickListener }
                val profile = V24OpponentProfileAnalyzer.analyze(v24Moves.text.toString(), v24Notes.text.toString())
                v24Report.text = buildString {
                    append("【役割候補】${profile.role}\n【信頼度】${profile.confidence}\n\n")
                    append("【推定根拠】\n・${profile.evidence.joinToString("\n・")}\n\n")
                    append("【対策候補】\n・${profile.advice.joinToString("\n・")}\n\n")
                    append("【注意】\n・${profile.cautions.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v24Report)

        layout.addView(label("V25：自分の行動後→相手の返し→次の相手行動を連続予測", 20))
        layout.addView(label("自分が選ぶ行動と、その行動後に想定するHP・場の状態を入力。相手の返しを予測し、さらに次の自分の行動後に相手がどう動くかを再分析します。", 13))
        val v25Planned = edit("最初に自分がする行動（例：りゅうせいぐん／交代：ドヒドイデ／りゅうのまい）")
        val v25OwnHp1 = edit("その行動後の自分の残りHP％")
        val v25FoeHp1 = edit("その行動後の相手の残りHP％")
        val v25Field1 = edit("その行動後の場（例：ステロ設置済み、雨残り3ターン）")
        val v25Follow = edit("相手の返しを受けた後、自分が次にする想定行動")
        val v25OwnHp2 = edit("次の自分の行動後の残りHP％（相手の返しも考慮）")
        val v25FoeHp2 = edit("次の自分の行動後の相手残りHP％")
        val v25Field2 = edit("その時点の場（天候・壁・設置物など）")
        listOf(v25Planned, v25OwnHp1, v25FoeHp1, v25Field1, v25Follow, v25OwnHp2, v25FoeHp2, v25Field2).forEach { layout.addView(it) }
        val v25Report = label("行動後の想定状態を入力して、相手の返しを分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V25：行動後の相手予測を連続分析"
            setOnClickListener {
                fun v25Num(f: EditText): Int? = f.text.toString().trim().removeSuffix("%").toIntOrNull()?.takeIf { it in 0..100 }
                val a = v25Num(v25OwnHp1); val b = v25Num(v25FoeHp1)
                val c = v25Num(v25OwnHp2); val d = v25Num(v25FoeHp2)
                if (v25Planned.text.isBlank() || v25Follow.text.isBlank() || a == null || b == null || c == null || d == null) {
                    toast("行動名と、各段階のHP（0〜100％）を入力してください"); return@setOnClickListener
                }
                val result = V25ConditionalTurnAnalyzer.analyze(V25ConditionalTurnAnalyzer.Input(
                    v25Planned.text.toString(), a, b, singleFoeMoves.text.toString(), v25Field1.text.toString(),
                    v25Follow.text.toString(), c, d, v25Field2.text.toString(), v22Learning.counts()
                ))
                v25Report.text = buildString {
                    append("【想定される連続展開】\n${result.mostLikelyLine}\n\n")
                    append("【1段目：${v25Planned.text}の後に相手が選びそうな行動】\n")
                    result.firstResponses.forEach { append("・${it.label}：${it.probability}%／${it.reason}\n") }
                    append("\n【2段目：${v25Follow.text}の後に相手が選びそうな行動】\n")
                    result.followUpResponses.forEach { append("・${it.label}：${it.probability}%／${it.reason}\n") }
                    append("\n【分析上の注意】\n・${result.warnings.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v25Report)

        layout.addView(label("V26：複数未来分岐・数ターン先の行動比較", 20))
        layout.addView(label("自分の候補手を複数入力すると、各候補について相手の6種類の行動を分岐。分岐ごとに自分の対応策後の盤面から、次の相手行動を再予測して期待値と最悪ケースを比較します。", 13))
        val v26Candidates = EditText(this).apply {
            hint = "1行に1候補。形式：自分の行動|行動後自分HP|相手HP|場|相手の返しへの対応策|対応後自分HP|相手HP|対応後の場\nりゅうせいぐん|65|40|晴れ|交代してドヒドイデ|58|40|晴れ\n交代してドヒドイデ|90|80|ステロ|どくどく|90|80|ステロ"
            minLines = 5; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v26Candidates)
        val v26Report = label("候補手を2つ以上入力して未来分岐を比較してください。", 14)
        layout.addView(Button(this).apply {
            text = "V26：未来分岐を探索・比較"
            setOnClickListener {
                val result = V26BranchSearchEngine.search(v26Candidates.text.toString(), singleFoeMoves.text.toString(), v22Learning.counts())
                v26Report.text = buildString {
                    append("【最有力の展開】\n${result.bestLine}\n\n【候補手ランキング】\n")
                    result.ranking.forEachIndexed { i, r -> append("${i + 1}. ${r.action}：期待スコア ${r.expectedUtility}／最悪分岐 ${r.worstBranch}／${r.branches}分岐\n") }
                    append("\n【相手の応手分岐（上位）】\n")
                    result.branches.take(18).forEach { b -> append("・${b.firstAction} → 相手${b.opponentAction} ${b.probability}% → ${b.plannedReply} → 次の相手${b.secondOpponentMostLikely} ${b.secondOpponentProbability}%／評価 ${b.utility}\n") }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v26Report)

        layout.addView(label("V27：相手の行動ごとに最善の返しを選ぶ適応型分岐", 20))
        layout.addView(label("V26の未来分岐を発展。相手が攻撃・交代・積み・回復・妨害・設置のどれを選んだかに応じて、自分の対応策候補を個別に比較し、その後の相手行動まで再予測します。", 13))
        val v27Candidates = EditText(this).apply {
            hint = """1行に1つの最初の行動。形式：最初の行動|自分HP|相手HP|場|対応策1|対応後自分HP|相手HP|対応後の場|対応策2|自分HP|相手HP|場（対応策は最大4つ）
りゅうせいぐん|70|45|晴れ|攻撃で押す|55|20|晴れ|ドヒドイデに交代|62|45|晴れ
ドヒドイデに交代|90|80|ステロ|どくどく|90|80|ステロ|じこさいせい|100|80|ステロ"""
            minLines = 6; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v27Candidates)
        val v27Report = label("最初の行動ごとに対応策を2つ以上入力して分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V27：状況別の最善対応を探索"
            setOnClickListener {
                val result = V27AdaptiveReplySearch.search(v27Candidates.text.toString(), singleFoeMoves.text.toString(), v22Learning.counts())
                v27Report.text = buildString {
                    append("【最有力の展開】\n${result.bestLine}\n\n【最初の行動ランキング】\n")
                    result.ranking.forEachIndexed { i, r -> append("${i + 1}. ${r.opening}：期待スコア ${r.expectedScore}／最悪ケース ${r.worstCase}／${r.branches}分岐\n") }
                    append("\n【相手の行動ごとに選ばれた対応策】\n")
                    result.choices.take(24).forEach { b ->
                        append("・${b.opening} → 相手${b.opponentFirst} ${b.firstProbability}% → 自分は『${b.chosenReply}』 → 次の相手${b.secondOpponent} ${b.secondProbability}%／評価 ${b.branchScore}\n")
                        if (b.alternatives.isNotEmpty()) append("  他候補：${b.alternatives.joinToString("、")}\n")
                    }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v27Report)

        layout.addView(label("V28：相手の交代先予測＋居座り／交代比較", 20))
        layout.addView(label("相手の控え候補を相性・HP・役割・交代傾向から評価し、相手が交代した場合の行き先を推定。自分の居座りと交代候補も比較します。", 13))
        val v28Bench = EditText(this).apply {
            hint = "相手の控え候補：名前|自分の現在のポケモンに対する相性(-50〜50)|HP|役割|交代しやすさ(-20〜20)\nカイリュー|35|80|積みエース|10\nドヒドイデ|20|65|受け|5"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        val v28Plans = EditText(this).apply {
            hint = "自分の行動候補：行動名|居座り評価(-50〜50)|交代先名|交代時評価(-50〜50)|交代コスト(0〜30)\n居座って攻撃|20|交代先A|15|0\n交代してガブリアス|10|ガブリアス|35|5"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v28Bench); layout.addView(v28Plans)
        val v28Report = label("相手控え候補と自分の行動候補を入力してください。", 14)
        layout.addView(Button(this).apply {
            text = "V28：交代先と居座り／交代を分析"
            setOnClickListener {
                val result = V28SwitchReadAnalyzer.analyze(v28Bench.text.toString(), v28Plans.text.toString())
                v28Report.text = buildString {
                    append("【推奨候補】\n${result.bestPlan}\n\n【相手の交代先候補】\n")
                    result.targets.forEach { append("・${it.name}：相対候補比率 ${it.probability}%／評価 ${it.score}／${it.reason}\n") }
                    append("\n【自分の行動ランキング】\n")
                    result.plans.forEachIndexed { i, p -> append("${i + 1}. ${p.action}：総合評価 ${p.expected}／最悪 ${p.worst}（居座り ${p.stayExpected}・交代 ${p.switchExpected}）\n") }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v28Report)

        layout.addView(label("V29：交代読みを利用した交代狩り・対面操作プランナー", 20))
        layout.addView(label("相手が居座る場合と控えへ交代する場合を分け、交代先に刺さる技・積み・こちらの交代などを比較します。相手控えの候補はV28と同じ形式です。", 13))
        val v29Bench = EditText(this).apply {
            hint = "相手の控え：名前|現在の対面相性(-50〜50)|HP|役割|交代傾向(-20〜20)\nカイリュー|30|80|積みエース|10\nドヒドイデ|10|65|受け|5"
            minLines = 3; gravity = Gravity.TOP; textSize = 13f
        }
        val v29Actions = EditText(this).apply {
            hint = "行動：行動名|相手が居座る評価(-50〜50)|リスク(-30〜30)|テンポ(-20〜20)|控え名:交代読み評価,...\nれいとうビーム|10|2|8|カイリュー:42,ドヒドイデ:-8\nりゅうのまい|20|8|10|カイリュー:5,ドヒドイデ:12\n交代してガブリアス|8|5|6|カイリュー:20,ドヒドイデ:18"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        val v29OwnHp = EditText(this).apply { hint = "自分のHP（0〜100）"; setText("80"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val v29FoeHp = EditText(this).apply { hint = "相手のHP（0〜100）"; setText("60"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val v29Field = EditText(this).apply { hint = "場の状態（例：ステロ、晴れ、なし）" }
        layout.addView(v29Bench); layout.addView(v29Actions); layout.addView(v29OwnHp); layout.addView(v29FoeHp); layout.addView(v29Field)
        val v29Report = label("相手控え・自分の行動候補・HPを入力してください。公開技は上部の相手技欄を利用します。", 14)
        layout.addView(Button(this).apply {
            text = "V29：交代読みと交代狩りを分析"
            setOnClickListener {
                val own = v29OwnHp.text.toString().toIntOrNull() ?: -1
                val foe = v29FoeHp.text.toString().toIntOrNull() ?: -1
                val result = V29SwitchPunishPlanner.analyze(v29Bench.text.toString(), v29Actions.text.toString(), singleFoeMoves.text.toString(), own, foe, v29Field.text.toString(), v22Learning.counts())
                v29Report.text = buildString {
                    append("【最有力プラン】\n${result.bestLine}\n\n【相手の交代予測】交代確率 ${result.switchProbability}%\n")
                    result.targets.forEach { append("・${it.name}：交代時の相対候補比率 ${it.probability}%／${it.reason}\n") }
                    append("\n【自分の行動ランキング】\n")
                    result.ranking.forEachIndexed { i, r -> append("${i + 1}. ${r.action}：期待評価 ${r.expected}／最悪 ${r.worst}（居座り ${r.stayScore}・交代狩り ${r.punishScore}）\n") }
                    append("\n【交代先別の評価】\n")
                    result.branches.take(30).forEach { b -> append("・${b.action} → ${b.target}：評価 ${b.score}（候補比率 ${b.targetProbability}%）\n") }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v29Report)

        layout.addView(label("V30：3ターン先の勝ち筋・プラン比較", 20))
        layout.addView(label("自分が考える3ターンの行動プランを複数入力し、相手の攻撃・交代・積みなどへの弱さと勝ち筋への貢献を加味して比較します。", 13))
        val v30Plans = EditText(this).apply {
            hint = "プラン名|1手目評価|2手目評価|3手目評価|攻撃への弱さ|交代への弱さ|積みへの弱さ|勝ち筋貢献\n対面維持|15|10|20|5|8|12|15\n積み展開|8|25|30|12|10|18|20\nサイクル|12|14|16|4|5|6|8"
            minLines = 5; gravity = Gravity.TOP; textSize = 13f
        }
        val v30OwnHp = EditText(this).apply { hint = "自分のHP（0〜100）"; setText("80"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val v30FoeHp = EditText(this).apply { hint = "相手のHP（0〜100）"; setText("60"); inputType = android.text.InputType.TYPE_CLASS_NUMBER }
        val v30Field = EditText(this).apply { hint = "場の状態（例：ステロ、晴れ、なし）" }
        layout.addView(v30Plans); layout.addView(v30OwnHp); layout.addView(v30FoeHp); layout.addView(v30Field)
        val v30Report = label("3ターンのプラン候補を入力して分析してください。公開技は上部の相手技欄を利用します。", 14)
        layout.addView(Button(this).apply {
            text = "V30：3ターンの勝ち筋を比較"
            setOnClickListener {
                val own = v30OwnHp.text.toString().toIntOrNull() ?: -1
                val foe = v30FoeHp.text.toString().toIntOrNull() ?: -1
                val result = V30WinPathPlanner.analyze(v30Plans.text.toString(), singleFoeMoves.text.toString(), own, foe, v30Field.text.toString(), v22Learning.counts())
                v30Report.text = buildString {
                    append("【最有力の勝ち筋プラン】\n${result.bestLine}\n\n【相手の行動予測】\n")
                    result.opponent.forEach { (action, probability) -> append("・$action：$probability%\n") }
                    append("\n【3ターンプランランキング】\n")
                    result.ranking.forEachIndexed { i, plan ->
                        append("${i + 1}. ${plan.name}：総合 ${plan.total}／最悪 ${plan.worst}／勝ち筋貢献 ${plan.winPath}\n")
                        plan.turns.forEach { turn -> append("  ${turn.turn}手目：期待 ${turn.expected}／最悪 ${turn.worst}／主な相手行動 ${turn.dominantReply}\n") }
                    }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v30Report)

        layout.addView(label("V31：6匹対6匹から最適な3匹を選出", 20))
        layout.addView(label("自分と相手の6匹を入力し、全20通りの選出をタイプ相性・役割バランス・防御面のリスクで比較します。", 13))
        val v31OwnSix = EditText(this).apply {
            hint = "自分の6匹（名前|タイプ1/タイプ2|役割）\nガブリアス|ドラゴン/じめん|先発/崩し/物理\nゲンガー|ゴースト/どく|高速/特殊\nカイリュー|ドラゴン/ひこう|掃除役/物理\nバシャーモ|ほのお/かくとう|崩し/物理\nドヒドイデ|どく/みず|受け/サポート\nガルーラ|ノーマル|先発/物理"
            minLines = 6; gravity = Gravity.TOP; textSize = 13f
        }
        val v31FoeSix = EditText(this).apply {
            hint = "相手の6匹（分かる範囲）\nポケモン名|タイプ1/タイプ2|役割"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v31OwnSix); layout.addView(v31FoeSix)
        val v31Report = label("自分と相手のパーティを入力して選出を分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V31：選出20通りを比較"
            setOnClickListener {
                val result = V31TeamSelectionOptimizer.analyze(v31OwnSix.text.toString(), v31FoeSix.text.toString())
                v31Report.text = buildString {
                    append("【選出ランキング】\n")
                    if (result.ranking.isEmpty()) append("有効な選出を作れません。入力形式を確認してください。\n")
                    result.ranking.forEachIndexed { i, item ->
                        append("${i + 1}位：${item.members.joinToString("・")}｜総合 ${item.score}（相性 ${item.coverage}／役割 ${item.roleBalance}／防御リスク ${item.defensiveRisk}）\n")
                        append("  対面目安：${item.matchups.joinToString("、")}\n")
                    }
                    append("\n【説明・注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v31Report)

        layout.addView(label("V32：先発予測＋初手行動プラン", 20))
        layout.addView(label("V31で選んだ3匹を入力し、先発候補・相手の先発候補・初手の大まかな方針を比較します。", 13))
        val v32OwnThree = EditText(this).apply {
            hint = "自分の選出3匹（名前|タイプ1/タイプ2|役割）\nガブリアス|ドラゴン/じめん|先発/物理\nゲンガー|ゴースト/どく|高速/特殊\nドヒドイデ|どく/みず|受け/サポート"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        val v32FoeSix = EditText(this).apply {
            hint = "相手の6匹（分かる範囲）\nポケモン名|タイプ1/タイプ2|役割"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v32OwnThree); layout.addView(v32FoeSix)
        val v32Report = label("選出した3匹と相手の候補を入力して先発を分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V32：先発と初手を分析"
            setOnClickListener {
                val result = V32LeadAndOpeningPlanner.analyze(v32OwnThree.text.toString(), v32FoeSix.text.toString())
                v32Report.text = buildString {
                    append("【自分の先発候補】\n")
                    result.ownLeads.forEachIndexed { i, lead -> append("${i + 1}位：${lead.name}｜評価 ${lead.score}｜平均相性 ${lead.expectedMatchup}｜最悪 ${lead.worstMatchup}\n  ${lead.reasons.joinToString("／")}\n") }
                    append("\n【相手の先発候補（優先度目安）】\n")
                    result.opponentLeads.forEachIndexed { i, foe -> append("${i + 1}位：${foe.name}｜候補スコア ${foe.likelihood}｜こちらへの相性指標 ${foe.matchupAgainstBestLead}\n") }
                    append("\n【初手行動候補】\n")
                    result.openings.forEachIndexed { i, action -> append("${i + 1}位：${action.action}｜評価 ${action.score}｜リスク ${action.risk}\n  ${action.explanation}\n") }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v32Report)

        layout.addView(label("V33：技構成・素早さを考慮した初手戦術分析", 20))
        layout.addView(label("1行に1匹。形式は 名前|タイプ1/タイプ2|役割|素早さ|技名:タイプ:威力:分類;技2:タイプ:威力:分類。分類は物理/特殊/変化。最大4技。", 13))
        val v33Own = EditText(this).apply {
            hint = """自分の選出3匹
ガブリアス|ドラゴン/じめん|先発/物理|169|じしん:じめん:100:物理;げきりん:ドラゴン:120:物理"""
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        val v33Foe = EditText(this).apply {
            hint = """相手の先発候補（分かる範囲）
ヒードラン|ほのお/はがね|特殊|97|かえんほうしゃ:ほのお:90:特殊"""
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v33Own); layout.addView(v33Foe)
        val v33Report = label("技・素早さ情報を入力して分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V33：初手の技・素早さ・交代を分析"
            setOnClickListener {
                val result = V33OpeningTacticalAnalyzer.analyze(v33Own.text.toString(), v33Foe.text.toString())
                v33Report.text = buildString {
                    append("【先発対面ごとの分析】\n")
                    result.pairings.forEachIndexed { i, p -> append("${i + 1}位：${p.own} vs ${p.foe}｜${p.speedOrder}｜候補技 ${p.bestMove}｜技評価 ${p.moveScore}｜相性 ${p.matchup}\n  ${p.explanation}\n") }
                    append("\n【初手の選択肢】\n")
                    result.actions.forEachIndexed { i, a -> append("${i + 1}位：${a.label}｜評価 ${a.score}｜リスク ${a.risk}\n  ${a.reason}\n") }
                    append("\n【注意】\n・${result.notes.joinToString("\n・")}\n\n${V33OpeningTacticalAnalyzer.formatHelp()}")
                }
            }
        })
        layout.addView(v33Report)

        layout.addView(label("V34：準速・最速判定＋実数値計算＋戦術構築", 20))
        layout.addView(label("1行に1匹。形式：名前|タイプ1/タイプ2|役割|素早さ種族値|個体値|努力値|性格|レベル|素早さランク|技名:タイプ:威力:分類;技2:タイプ:威力:分類。準速/最速の基準配分と、対面ごとの初手→2ターン目の方針を比較します。", 13))
        val v34Own = EditText(this).apply {
            hint = """自分の選出3匹
ガブリアス|ドラゴン/じめん|先発/物理|102|31|252|ようき|50|0|じしん:じめん:100:物理;げきりん:ドラゴン:120:物理
ゲンガー|ゴースト/どく|高速/特殊|110|31|252|おくびょう|50|0|シャドーボール:ゴースト:80:特殊"""
            minLines = 5; gravity = Gravity.TOP; textSize = 13f
        }
        val v34Foe = EditText(this).apply {
            hint = """相手の先発候補（分かる範囲）
ヒードラン|ほのお/はがね|特殊|77|31|252|おくびょう|50|0|かえんほうしゃ:ほのお:90:特殊;だいちのちから:じめん:90:特殊"""
            minLines = 5; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v34Own); layout.addView(v34Foe)
        val v34Report = label("種族値・個体値・努力値・性格を入力して分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V34：準速/最速・素早さ・戦術を総合判断"
            setOnClickListener {
                val result = V34SpeedStrategyPlanner.analyze(v34Own.text.toString(), v34Foe.text.toString())
                v34Report.text = buildString {
                    append("【先発対面・素早さ判定】\n")
                    result.pairings.forEachIndexed { i, p ->
                        append("${i + 1}位：${p.own} vs ${p.foe}｜${p.order}\n")
                        append("  自分：${p.ownSpeed.tier} / ${p.ownSpeed.detail}\n  相手：${p.foeSpeed.tier} / ${p.foeSpeed.detail}\n")
                        append("  推奨技：${p.recommendedMove}｜技評価 ${p.moveScore}｜対面 ${p.matchup}｜総合 ${p.score}\n  方針：${p.tacticalPlan}\n")
                    }
                    append("\n【初手からの戦術プラン】\n")
                    result.strategies.forEachIndexed { i, st -> append("${i + 1}位：${st.title}｜評価 ${st.score}｜リスク ${st.risk}\n  ${st.sequence}\n  ${st.rationale}\n") }
                    append("\n【注意・判定条件】\n・${result.notes.joinToString("\n・")}\n\n${V34SpeedStrategyPlanner.formatHelp()}")
                }
            }
        })
        layout.addView(v34Report)

        layout.addView(label("V35：ダメージ幅・KO目安・居座り/交代比較", 20))
        layout.addView(label("V34で確認した素早さ順も踏まえて、攻撃後/被弾後のHPと交代先のリスクを比較します。ダメージ幅は実戦や別計算機で確認した割合を入力してください。", 13))
        val v35OwnHp = EditText(this).apply { hint = "自分の現在HP%（例：100）"; setText("100"); inputType = 2 }
        val v35FoeHp = EditText(this).apply { hint = "相手の現在HP%（例：65）"; setText("65"); inputType = 2 }
        val v35OutMin = EditText(this).apply { hint = "自分の攻撃ダメージ最小%（例：45）"; setText("45"); inputType = 2 }
        val v35OutMax = EditText(this).apply { hint = "自分の攻撃ダメージ最大%（例：53）"; setText("53"); inputType = 2 }
        val v35InMin = EditText(this).apply { hint = "相手の攻撃ダメージ最小%（例：35）"; setText("35"); inputType = 2 }
        val v35InMax = EditText(this).apply { hint = "相手の攻撃ダメージ最大%（例：42）"; setText("42"); inputType = 2 }
        val v35Order = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("行動順不明", "自分が先手", "相手が先手")) }
        val v35Switches = EditText(this).apply { hint = "交代候補（1行ずつ）\nドヒドイデ|100|15|25|5\nカイリュー|80|25|40|2"; minLines = 3; gravity = Gravity.TOP; textSize = 13f }
        listOf(v35OwnHp, v35FoeHp, v35OutMin, v35OutMax, v35InMin, v35InMax).forEach { layout.addView(it) }
        layout.addView(label("行動順（V34の判定を参考に選択）", 13)); layout.addView(v35Order); layout.addView(v35Switches)
        val v35Report = label("HPとダメージ幅を入力して比較してください。", 14)
        layout.addView(Button(this).apply {
            text = "V35：攻撃・居座り・交代を総合比較"
            setOnClickListener {
                val values = listOf(v35OwnHp, v35FoeHp, v35OutMin, v35OutMax, v35InMin, v35InMax).map { it.text.toString().trim().toIntOrNull() }
                if (values.any { it == null }) { toast("HPとダメージ幅は整数で入力してください"); return@setOnClickListener }
                val order = when (v35Order.selectedItemPosition) { 1 -> true; 2 -> false; else -> null }
                val r = V35DamageTacticalPlanner.analyze(values[0]!!, values[1]!!, values[2]!!, values[3]!!, values[4]!!, values[5]!!, order, v35Switches.text.toString())
                v35Report.text = buildString {
                    append("【攻撃結果の目安】\n相手KO見込み：${r.attackKoChance}%\n相手残HP：${r.foeHpAfterMin}〜${r.foeHpAfterMax}%\n自分の被弾後HP：${r.ownHpAfterMin}〜${r.ownHpAfterMax}%\n")
                    append("\n【行動プラン比較】\n")
                    r.plans.forEachIndexed { i, p -> append("${i + 1}位：${p.title}｜評価 ${p.score}｜リスク ${p.risk}\n  ${p.sequence}\n  ${p.reason}\n") }
                    append("\n【注意】\n・${r.notes.joinToString("\n・")}\n\n${V35DamageTacticalPlanner.formatHelp()}")
                }
            }
        })
        layout.addView(v35Report)

        layout.addView(label("V36：相手の居座り/交代分岐・交代読み戦術", 20))
        layout.addView(label("相手が居座る場合と交代する場合を別々に評価。交代先に技を当てるプラン、こちらの交代、積み展開を比較します。数値は分かる範囲で入力してください。", 13))
        val v36SwitchProbability = EditText(this).apply { hint = "相手が交代する確率%（例：60）"; setText("40"); inputType = 2 }
        val v36FoeTargets = EditText(this).apply { hint = "相手の交代先候補（1行ずつ）\n名前|相手HP%|こちらの技ダメージ最小%|最大%|対面評価(-10〜10)\n例：カイリュー|80|55|65|7"; minLines = 3; gravity = Gravity.TOP; textSize = 13f }
        val v36OwnSwitches = EditText(this).apply { hint = "自分の交代先候補（1行ずつ）\n名前|交代時HP%|相手からの被ダメ最小%|最大%|対面評価(-10〜10)\n例：ドヒドイデ|90|10|20|6"; minLines = 3; gravity = Gravity.TOP; textSize = 13f }
        layout.addView(v36SwitchProbability); layout.addView(v36FoeTargets); layout.addView(v36OwnSwitches)
        val v36Report = label("相手の交代確率と交代先候補を入力して分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V36：交代分岐・交代読みを総合分析"
            setOnClickListener {
                val probability = v36SwitchProbability.text.toString().trim().toIntOrNull()
                if (probability == null) { toast("相手の交代確率を整数で入力してください"); return@setOnClickListener }
                val r = V36SwitchBranchPlanner.analyze(
                    foeHp = v35FoeHp.text.toString().trim().toIntOrNull() ?: 65,
                    ownHp = v35OwnHp.text.toString().trim().toIntOrNull() ?: 100,
                    damageToCurrentMin = v35OutMin.text.toString().trim().toIntOrNull() ?: 0,
                    damageToCurrentMax = v35OutMax.text.toString().trim().toIntOrNull() ?: 0,
                    incomingIfStayMin = v35InMin.text.toString().trim().toIntOrNull() ?: 0,
                    incomingIfStayMax = v35InMax.text.toString().trim().toIntOrNull() ?: 0,
                    opponentSwitchProbability = probability,
                    foeSwitchTargetsRaw = v36FoeTargets.text.toString(),
                    ownSwitchesRaw = v36OwnSwitches.text.toString()
                )
                v36Report.text = buildString {
                    append("【相手の行動分岐】\n${r.staySummary}\n${r.switchSummary}\n")
                    append("\n【戦術ランキング】\n")
                    r.plans.forEachIndexed { i, plan ->
                        append("${i + 1}位：${plan.title}｜総合 ${plan.score}｜居座り ${plan.stayBranch}｜交代 ${plan.switchBranch}｜最悪分岐 ${plan.worstBranch}｜リスク ${plan.risk}\n  ${plan.sequence}\n  ${plan.explanation}\n")
                    }
                    append("\n【注意】\n・${r.notes.joinToString("\n・")}\n\n${V36SwitchBranchPlanner.formatHelp()}")
                }
            }
        })
        layout.addView(v36Report)

        layout.addView(label("V37：相手の反応を連鎖予測・数手先の戦術比較", 20))
        layout.addView(label("最初の行動後に相手が攻撃・交代・積みなどを選ぶ分岐を予測し、その盤面を仮定して次の自分の行動後、相手の反応をもう一度予測します。", 13))
        val v37OwnHp = EditText(this).apply { hint = "現在の自分HP%（例：82）"; setText("82"); inputType = 2 }
        val v37FoeHp = EditText(this).apply { hint = "現在の相手HP%（例：75）"; setText("75"); inputType = 2 }
        val v37Moves = EditText(this).apply { hint = "相手の公開技（読点・カンマ区切り）例：とんぼがえり,じこさいせい,つるぎのまい"; minLines = 2; gravity = Gravity.TOP; textSize = 13f }
        val v37Field = EditText(this).apply { hint = "場の状態（例：ステルスロック、雨、壁など）"; textSize = 13f }
        val v37Candidates = EditText(this).apply { hint = "候補を1行ずつ入力（最大8候補）\n最初の行動|その後の自分HP%|相手HP%|次に自分が使う行動|次手の価値(-30〜30)|攻撃への弱さ|交代への弱さ|積みへの弱さ\n例：高火力技で居座る|72|48|先制技で詰める|18|8|12|10\n例：交代で有利対面|88|70|弱点技で圧力|14|5|7|8"; minLines = 5; gravity = Gravity.TOP; textSize = 13f }
        listOf(v37OwnHp, v37FoeHp, v37Moves, v37Field, v37Candidates).forEach { layout.addView(it) }
        val v37Report = label("候補を入力して、2段階の相手反応を分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V37：数手先の連鎖予測を実行"
            setOnClickListener {
                val own = v37OwnHp.text.toString().trim().toIntOrNull()
                val foe = v37FoeHp.text.toString().trim().toIntOrNull()
                if (own == null || foe == null) { toast("現在HPは整数で入力してください"); return@setOnClickListener }
                val r = V37SequentialBranchPlanner.analyze(v37Candidates.text.toString(), v37Moves.text.toString(), own, foe, v37Field.text.toString())
                v37Report.text = buildString {
                    append("【推奨ライン】\n${r.bestLine}\n")
                    r.firstPrediction?.let { p -> append("\n【最初の相手行動予測】\n${p.probabilities.entries.sortedByDescending { it.value }.joinToString("\n") { "${it.key}：${it.value}%" }}\n信頼度：${p.confidence}\n") }
                    append("\n【戦術ランキング】\n")
                    r.ranking.forEachIndexed { i, plan ->
                        append("${i + 1}位：${plan.firstAction} → ${plan.followUp}｜総合 ${plan.total}｜1段目 ${plan.expectedFirst}｜2段目 ${plan.expectedSecond}｜最悪 ${plan.worst}\n")
                        plan.branches.forEach { b -> append("  相手${b.firstReply}(${b.probability}%) → 次は${b.secondReply}(${b.secondProbability}%)｜評価 ${b.score}\n    ${b.explanation}\n") }
                    }
                    append("\n【注意】\n・${r.notes.joinToString("\n・")}\n\n${V37SequentialBranchPlanner.formatHelp()}")
                }
            }
        })
        layout.addView(v37Report)

        layout.addView(label("V38：6匹×6匹の対面・再交代読みプランナー", 20))
        layout.addView(label("自分の交代候補と相手の交代先候補を最大6匹ずつ入力。最大36通りの対面を比較し、相手がさらに交代する分岐と最悪ケースも評価します。", 13))
        val v38SwitchProbability = EditText(this).apply { hint = "相手が最初に交代する確率%（例：55）"; setText("50"); inputType = 2 }
        val v38OwnCandidates = EditText(this).apply { hint = "自分の交代候補（最大6匹・1行ずつ）\n名前|交代後HP%|対面評価(-10〜10)|素早さ評価(-10〜10)|役割価値(-10〜10)\n例：ガブリアス|90|7|5|8\n例：ドヒドイデ|95|4|-5|9"; minLines = 4; gravity = Gravity.TOP; textSize = 13f }
        val v38FoeCandidates = EditText(this).apply { hint = "相手の交代先候補（最大6匹・1行ずつ）\n名前|HP%|こちらへの被ダメ最小%|最大%|対面評価(-10〜10)|再交代確率%\n例：カイリュー|80|20|35|-3|40"; minLines = 4; gravity = Gravity.TOP; textSize = 13f }
        listOf(v38SwitchProbability, v38OwnCandidates, v38FoeCandidates).forEach { layout.addView(it) }
        val v38Report = label("候補を入力して最大36通りの対面を比較してください。", 14)
        layout.addView(Button(this).apply {
            text = "V38：対面・再交代まで一括分析"
            setOnClickListener {
                val probability = v38SwitchProbability.text.toString().trim().toIntOrNull()
                if (probability == null) { toast("相手の交代確率を整数で入力してください"); return@setOnClickListener }
                val ownHp = v35OwnHp.text.toString().trim().toIntOrNull() ?: 100
                val foeHp = v35FoeHp.text.toString().trim().toIntOrNull() ?: 100
                val r = V38AdaptiveMatchupPlanner.analyze(v38OwnCandidates.text.toString(), v38FoeCandidates.text.toString(), ownHp, foeHp, probability)
                v38Report.text = buildString {
                    append("【推奨プラン】\n${r.bestLine}\n")
                    append("\n【比較対象】自分 ${r.ownCount}匹 × 相手 ${r.foeCount}匹\n")
                    append("\n【対面ランキング】\n")
                    r.ranking.forEachIndexed { i, line ->
                        append("${i + 1}位：${line.ownName} vs ${line.foeName}｜総合 ${line.expectedScore}｜最悪 ${line.worstScore}｜居座り ${line.stayScore}｜着地 ${line.switchScore}｜再交代 ${line.secondSwitchScore}\n  ${line.recommendation}\n  ${line.explanation}\n")
                    }
                    append("\n【注意】\n・${r.notes.joinToString("\n・")}\n\n${V38AdaptiveMatchupPlanner.formatHelp()}")
                }
            }
        })
        layout.addView(v38Report)

        layout.addView(label("V39：6匹の選出・先発・勝ち筋を統合判断", 21))
        layout.addView(label("自分の6匹と相手の分かる範囲のポケモンを入力。全20通りの3匹選出を比較し、先発候補・初手行動・役割バランス・勝ち筋を統合して上位10プランを表示します。", 13))
        val v39OwnSix = EditText(this).apply {
            hint = "自分の6匹（1行1匹）\n名前|タイプ1/タイプ2|役割タグ\nガブリアス|ドラゴン/じめん|先発/物理/崩し\nゲンガー|ゴースト/どく|高速/特殊/掃除役\nドヒドイデ|どく/みず|受け/サポート"
            minLines = 5; gravity = Gravity.TOP; textSize = 13f
        }
        val v39FoeSix = EditText(this).apply {
            hint = "相手の6匹（分かる範囲・1行1匹）\n名前|タイプ1/タイプ2|役割タグ\nカイリュー|ドラゴン/ひこう|積み/物理"
            minLines = 4; gravity = Gravity.TOP; textSize = 13f
        }
        layout.addView(v39OwnSix); layout.addView(v39FoeSix)
        val v39Report = label("自分の6匹と相手の候補を入力して統合分析してください。", 14)
        layout.addView(Button(this).apply {
            text = "V39：選出・先発・勝ち筋を一括分析"
            setOnClickListener {
                val r = V39FullTeamBattlePlanner.analyze(v39OwnSix.text.toString(), v39FoeSix.text.toString())
                v39Report.text = buildString {
                    append("【総合推奨】\n${r.recommendation}\n")
                    append("\n【分析対象】自分 ${r.ownCount}匹／相手 ${r.foeCount}匹\n")
                    append("\n【選出プランランキング】\n")
                    r.ranking.forEachIndexed { i, plan ->
                        append("${i + 1}位：${plan.members.joinToString("・")}｜総合 ${plan.totalScore}（選出 ${plan.selectionScore}／先発 ${plan.leadScore}／役割 ${plan.roleCoverage}）\n")
                        append("  先発候補：${plan.leadName}\n  想定勝ち筋：${plan.winCondition}\n  対面：${plan.matchupSummary.joinToString("、")}\n  初手候補：${plan.openingActions.joinToString("、")}\n")
                    }
                    append("\n【注意】\n・${r.notes.joinToString("\n・")}")
                }
            }
        })
        layout.addView(v39Report)

        layout.addView(label("⑩ V14：6匹から3匹の選出評価（シングル専用）", 21))
        layout.addView(label("1行に1匹ずつ入力：名前|タイプ1/タイプ2|役割タグ。タイプは日本語（例：ほのお/ひこう）。役割タグ例：先発、崩し、受け、ストッパー、掃除役、高速。相手も分かる範囲で入力。", 13))
        val ownSix = EditText(this).apply { hint = "自分の6匹\nガブリアス|ドラゴン/じめん|先発/崩し\nゲンガー|ゴースト/どく|高速/特殊"; minLines = 4; gravity = Gravity.TOP; textSize = 14f }
        val foeSix = EditText(this).apply { hint = "相手の6匹（分かる範囲）\nポケモン名|タイプ1/タイプ2|役割"; minLines = 4; gravity = Gravity.TOP; textSize = 14f }
        layout.addView(ownSix); layout.addView(foeSix)
        val selectionReport = label("自分の6匹を入力して選出評価してください。", 14)
        layout.addView(Button(this).apply {
            text = "画面OCRから自動反映（ボタン1回）"
            setOnClickListener {
                val snap = AutoCaptureStore(this@MainActivity).latest()
                if (snap == null) { toast("先に画面読み取りを開始し、対戦画面を表示してください"); return@setOnClickListener }
                ownSix.setText(snap.lowerCandidates.joinToString("\n") { name -> "$name|${MetaTrendStore(this@MainActivity).japaneseTypesFor(name)}|" })
                foeSix.setText(snap.upperCandidates.joinToString("\n") { name -> "$name|${MetaTrendStore(this@MainActivity).japaneseTypesFor(name)}|" })
                ownTeam.setText(snap.lowerCandidates.joinToString("、"))
                opponent.setText(snap.upperCandidates.joinToString("、"))
                lead.setText(snap.lowerCandidates.firstOrNull().orEmpty())
                moves.setText(snap.moves.joinToString("、"))
                val detectedResult = when {
                    listOf("勝利", "勝ち", "WIN").any { snap.raw.contains(it, true) } -> "勝ち"
                    listOf("敗北", "負け", "LOSE").any { snap.raw.contains(it, true) } -> "負け"
                    snap.raw.contains("引き分け") -> "引き分け"
                    else -> "未記録"
                }
                resultSpinner.setSelection(listOf("勝ち", "負け", "引き分け", "未記録").indexOf(detectedResult).coerceAtLeast(0))
                notes.setText("OCR自動取得：${snap.phase}／${snap.confidence}。判定は候補です。")
                toast("画面情報を反映しました。上下位置は推定です")
                selectionReport.text = "画面解析：${snap.phase}\n${snap.confidence}\n自分側候補（画面下側）：${snap.lowerCandidates.joinToString("、").ifBlank { "未検出" }}\n相手側候補（画面上側）：${snap.upperCandidates.joinToString("、").ifBlank { "未検出" }}\n技候補：${snap.moves.joinToString("、").ifBlank { "未検出" }}\nHP候補：${snap.hp.joinToString("、").ifBlank { "未検出" }}\n\n※画面の上下位置からの推定。選出画面・リプレイ・画面分割では左右/上下の判定が異なる場合があります。"
            }
        })
        layout.addView(Button(this).apply { text = "3匹の選出候補をランキング"; setOnClickListener {
            val ranked = SingleBattleV14Engine.selectThree(ownSix.text.toString(), foeSix.text.toString())
            selectionReport.text = if (ranked.isEmpty()) "自分のポケモンを3匹以上入力してください。\nタイプ・役割の入力がない場合は評価が限定されます。" else ranked.mapIndexed { i, r ->
                "【${i + 1}位：${r.score}点】${r.members.joinToString("・") { it.name }}\n${r.reasons.joinToString("\n・", prefix = "・")}"
            }.joinToString("\n\n") + "\n\n※タイプ相性と役割タグによる簡易評価。技構成・特性・持ち物・素早さ・環境を完全に考慮した最適解ではありません。"
        } })
        layout.addView(selectionReport)
        val coach = BattleCoachV16Engine(this)
        layout.addView(Button(this).apply {
            text = "自分の6匹を登録・更新（初回のみ）"
            setOnClickListener {
                val raw = ownSix.text.toString().trim()
                if (SingleBattleV14Engine.parseMembers(raw).size < 3) {
                    toast("最低3匹、できれば6匹を入力してください")
                } else {
                    coach.saveRoster(raw)
                    toast("自分の構築を端末に保存しました。次回から再入力不要です")
                }
            }
        })
        layout.addView(Button(this).apply {
            text = "V22：ワンタップ総合判断（選出＋技・交代）"
            setOnClickListener {
                val snap = AutoCaptureStore(this@MainActivity).latest()
                if (snap == null) {
                    toast("先に画面読み取りを開始してください")
                } else {
                    val savedRoster = coach.roster()
                    if (SingleBattleV14Engine.parseMembers(savedRoster).size < 3) {
                        toast("先に『自分の6匹を登録・更新』を押してください")
                    } else {
                        val result = coach.analyze(snap, MetaTrendStore(this@MainActivity))
                        selectionReport.text = result.text
                    }
                }
            }
        })
        layout.addView(label("登録済み構築：${coach.roster().lineSequence().filter { it.contains('|') }.count()}匹。構築は端末内に保存され、次回以降はボタン操作だけで呼び出せます。", 12))
        layout.addView(Button(this).apply {
            text = "読み取った画面情報で対戦ログを保存"
            setOnClickListener {
                val snap = AutoCaptureStore(this@MainActivity).latest()
                if (snap == null) { toast("画面読み取りデータがありません"); return@setOnClickListener }
                val result = when {
                    listOf("勝利", "勝ち", "WIN").any { snap.raw.contains(it, true) } -> "勝ち"
                    listOf("敗北", "負け", "LOSE").any { snap.raw.contains(it, true) } -> "負け"
                    snap.raw.contains("引き分け") -> "引き分け"
                    else -> "未記録"
                }
                LearningStore(this@MainActivity).save(
                    snap.lowerCandidates.joinToString(",").ifBlank { "OCR未検出" },
                    snap.upperCandidates.joinToString(","), result, "未評価",
                    "ボタン操作によるOCR自動記録。${snap.phase}／${snap.confidence}。未確認の候補を含む。",
                    snap.lowerCandidates.firstOrNull().orEmpty(), snap.moves.joinToString(",")
                )
                refreshReports(); toast("OCRから対戦ログを保存しました（勝敗は読み取れた場合のみ）")
            }
        })

        layout.addView(label("⑪ V14：ダメージ計算（入力値ベース）", 21))
        layout.addView(label("レベル・技威力・攻撃/特攻・防御/特防・STAB・タイプ倍率・相手HPを入力。持ち物、天候、壁、乱数以外の補正、急所、特性などは別途考慮が必要です。", 13))
        val dmgLevel = edit("レベル（例：50）").apply { setText("50") }
        val dmgPower = edit("技の威力").apply { setText("80") }
        val dmgAtk = edit("攻撃側の攻撃/特攻実数値").apply { setText("150") }
        val dmgDef = edit("防御側の防御/特防実数値").apply { setText("100") }
        val dmgStab = edit("STAB倍率（1.0 / 1.5 / 2.0）").apply { setText("1.5") }
        val dmgEff = edit("タイプ倍率（0 / 0.25 / 0.5 / 1 / 2 / 4）").apply { setText("1.0") }
        val dmgHp = edit("相手の最大HP").apply { setText("180") }
        listOf(dmgLevel,dmgPower,dmgAtk,dmgDef,dmgStab,dmgEff,dmgHp).forEach { layout.addView(it) }
        val damageReport = label("計算結果がここに表示されます。", 14)
        layout.addView(Button(this).apply { text = "ダメージ目安を計算"; setOnClickListener {
            val result = SingleBattleV14Engine.calculateDamage(dmgLevel.text.toString().toIntOrNull() ?: -1, dmgPower.text.toString().toIntOrNull() ?: -1, dmgAtk.text.toString().toIntOrNull() ?: -1, dmgDef.text.toString().toIntOrNull() ?: -1, dmgStab.text.toString().toDoubleOrNull() ?: -1.0, dmgEff.text.toString().toDoubleOrNull() ?: -1.0, dmgHp.text.toString().toIntOrNull() ?: -1)
            damageReport.text = result?.let { "推定ダメージ：${it.min}〜${it.max}\n相手最大HP比：約${it.minPercent}〜${it.maxPercent}%\n確定数の目安：${if (it.minPercent >= 100) "最低乱数でも一撃圏" else if (it.maxPercent >= 100) "乱数次第で一撃圏" else if (it.minPercent * 2 >= 100) "最低乱数2回で撃破圏" else "追加の攻撃回数・回復を考慮"}" } ?: "入力値を確認してください。"
        } })
        layout.addView(damageReport)

        layout.addView(label("⑫ 相手の型候補を蓄積", 21))
        layout.addView(label("相手ポケモンごとに、実際に公開されたと確認できた技を記録します。積み・対面操作・耐久回復・設置・妨害など複数の型仮説を残し、持ち物や特性は未確認のまま扱います。OCRで見ただけの候補は、確認してから記録してください。", 13))
        val foeTrackedName = edit("相手ポケモン名（例：ガブリアス）")
        val revealed = edit("相手の公開された技（例：りゅうのまい、じしん）")
        val incoming = edit("交代先候補のタイプ（任意）")
        val inferenceReport = label("公開技を入力すると型の傾向を整理します。", 14)
        layout.addView(foeTrackedName); layout.addView(revealed); layout.addView(incoming)
        layout.addView(Button(this).apply {
            text = "公開技を相手ポケモン別に保存"
            setOnClickListener {
                if (foeTrackedName.text.isBlank() || revealed.text.isBlank()) {
                    toast("相手ポケモン名と公開技を入力してください")
                } else {
                    val tracker = OpponentSetTracker(this@MainActivity)
                    tracker.addObservedMoves(foeTrackedName.text.toString(), revealed.text.toString())
                    inferenceReport.text = tracker.report(foeTrackedName.text.toString())
                    toast("公開技を端末内に保存しました")
                }
            }
        })
        layout.addView(Button(this).apply {
            text = "保存済みの型候補を表示"
            setOnClickListener { inferenceReport.text = OpponentSetTracker(this@MainActivity).report(foeTrackedName.text.toString()) }
        })
        layout.addView(Button(this).apply { text = "型・交代のヒントを分析"; setOnClickListener {
            val sets = SingleBattleV14Engine.inferSet(revealed.text.toString()).joinToString("\n・", prefix = "・")
            val switches = SingleBattleV14Engine.predictSwitch(revealed.text.toString(), incoming.text.toString())
            val stored = if (foeTrackedName.text.isNotBlank()) OpponentSetTracker(this@MainActivity).report(foeTrackedName.text.toString()) else "相手別の保存記録なし"
            inferenceReport.text = "【今回入力された公開技からの仮説】\n$sets\n\n【交代判断】\n$switches\n\n$stored\n\n※技の型傾向は複数仮説です。持ち物・特性・努力値を断定しません。"
        } })
        layout.addView(inferenceReport)

        layout.addView(label("⑬ V14：対戦後レビュー・改善メモ", 21))
        val reviewInput = EditText(this).apply { hint = "反省点・成功した判断・次回修正する点を入力"; minLines = 3; gravity = Gravity.TOP }
        val reviewReport = label(BattleReviewStore(this).export().ifBlank { "保存したレビューはありません。" }, 13)
        layout.addView(reviewInput)
        layout.addView(Button(this).apply { text = "レビューを保存"; setOnClickListener {
            val value = reviewInput.text.toString().trim()
            if (value.isBlank()) { toast("レビューを入力してください") } else { BattleReviewStore(this@MainActivity).save(value); reviewInput.text.clear(); reviewReport.text = BattleReviewStore(this@MainActivity).export(); toast("レビューを保存しました") }
        } })
        layout.addView(reviewReport)
        layout.addView(Button(this).apply { text = "レビュー履歴を削除"; setOnClickListener { android.app.AlertDialog.Builder(this@MainActivity).setMessage("V14のレビュー履歴を削除しますか？").setNegativeButton("キャンセル", null).setPositiveButton("削除") { _, _ -> BattleReviewStore(this@MainActivity).clear(); reviewReport.text = "保存したレビューはありません。" }.show() } })

        setContentView(ScrollView(this).apply { addView(layout) })
        refreshReports()
        refreshVideoReport()
    }

    private fun scheduleMetaRefresh() {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<MetaTrendWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "champions-single-meta-refresh", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    private fun refreshReports() {
        val store = LearningStore(this)
        stats.text = store.summary()
        report.text = store.v9Report()
    }
    private fun refreshVideoReport() {
        videoReport.text = VideoStudyStore(this).summary()
    }
    private fun label(s: String, size: Int) = TextView(this).apply { text=s; textSize=size.toFloat(); setPadding(0,12,0,10) }
    private fun edit(h: String) = EditText(this).apply { hint=h; textSize=15f; setPadding(12,8,12,8); setSingleLine(true) }.also { }
    private fun spinnerGroup(values: List<String>, title: String): Pair<LinearLayout, Spinner> {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(label(title, 14))
        val sp = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, values) }
        box.addView(sp)
        return Pair(box, sp)
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    @Deprecated("Deprecated Android callback retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestCapture && resultCode == RESULT_OK && data != null) {
            val intent = Intent(this, CaptureService::class.java).apply {
                putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(CaptureService.EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            toast("画面読み取りを開始します")
        }
    }
}
