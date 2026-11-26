package jp.championsai.v6

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.TextRecognition
import java.util.concurrent.atomic.AtomicBoolean

class CaptureService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "champions_ai_capture"
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var overlay: TextView? = null
    private var windowManager: WindowManager? = null
    private var worker: Handler? = null
    private var thread: HandlerThread? = null
    private val processing = AtomicBoolean(false)
    private val recognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }
    private var lastRun = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(61, buildNotification())
        thread = HandlerThread("ChampionsAI-OCR").also { it.start() }
        worker = Handler(thread!!.looper)
        BattleScreenAnalyzer.updatePokemonNames(MetaTrendStore(this).cachedNames())
        OcrTemporalConsensus.reset()
        showOverlay("Champions AI V39｜シングル専用\n画面を読み取り中…")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                   else intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (data == null || resultCode == 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, worker)
            setupCapture()
        } catch (e: Exception) {
            showOverlay("画面取得を開始できませんでした\n${e.javaClass.simpleName}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun setupCapture() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader?.setOnImageAvailableListener({ reader ->
            val now = System.currentTimeMillis()
            if (now - lastRun < 1800 || !processing.compareAndSet(false, true)) {
                reader.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            lastRun = now
            val image = reader.acquireLatestImage()
            if (image == null) { processing.set(false); return@setOnImageAvailableListener }
            val bitmap = imageToBitmap(image)
            image.close()
            if (bitmap == null) { processing.set(false); return@setOnImageAvailableListener }
            // Upscale and apply mild contrast to improve small Japanese UI text.
            // Keep the original frame untouched for memory-safe cleanup.
            val enhanced = enhanceForOcr(bitmap)
            val input = InputImage.fromBitmap(enhanced, 0)
            recognizer.process(input)
                .addOnSuccessListener { result -> showOverlay(makeAdvice(result)) }
                .addOnFailureListener { showOverlay("文字認識に失敗しました。\nゲーム画面を確認してください。") }
                .addOnCompleteListener {
                    if (enhanced !== bitmap) enhanced.recycle()
                    bitmap.recycle()
                    processing.set(false)
                }
        }, worker)
        virtualDisplay = projection?.createVirtualDisplay(
            "ChampionsAI-Display", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, worker
        )
    }


    private fun enhanceForOcr(source: Bitmap): Bitmap {
        val scale = 1.35f
        val out = Bitmap.createBitmap(
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix = ColorMatrix().apply { set(floatArrayOf(
            1.12f, 0f, 0f, 0f, -12f,
            0f, 1.12f, 0f, 0f, -12f,
            0f, 0f, 1.12f, 0f, -12f,
            0f, 0f, 0f, 1f, 0f
        )) }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, out.width, out.height), paint)
        return out
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val full = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height, Bitmap.Config.ARGB_8888
            )
            full.copyPixelsFromBuffer(buffer)
            Bitmap.createBitmap(full, 0, 0, image.width, image.height).also { full.recycle() }
        } catch (_: Exception) { null }
    }

    private fun makeAdvice(result: Text): String {
        BattleScreenAnalyzer.updatePokemonNames(MetaTrendStore(this).cachedNames())
        val snapshot = BattleScreenAnalyzer.analyze(result)
        val consensus = OcrTemporalConsensus.update(snapshot.pokemon, snapshot.moves, snapshot.phase)
        val confirmedPokemon = consensus.stablePokemon.ifEmpty { snapshot.pokemon }
        val confirmedMoves = consensus.stableMoves.ifEmpty { snapshot.moves }
        AutoCaptureStore(this).save(snapshot.upperPokemon, snapshot.lowerPokemon, snapshot.moves, snapshot.hp,
            snapshot.phase, snapshot.raw, snapshot.confidence)
        BattleObservationStore(this).record(snapshot.pokemon, snapshot.moves, snapshot.hp, snapshot.phase, snapshot.confidence)
        val personal = LearningStore(this).liveHint(confirmedPokemon, confirmedMoves)
        val video = VideoStudyStore(this).liveHint(confirmedPokemon, confirmedMoves)
        val singles = SingleBattleAdvisor.liveSingleHint(confirmedPokemon, confirmedMoves, snapshot.phase)
        val creatorResearch = CreatorResearchStore.livePrinciples(confirmedPokemon + confirmedMoves)
        val stableText = "【連続フレーム照合：${consensus.frames}/3】\n安定候補ポケモン：${consensus.stablePokemon.joinToString("、").ifBlank { "まだなし" }}\n暫定候補ポケモン：${consensus.tentativePokemon.joinToString("、").ifBlank { "なし" }}\n安定候補技：${consensus.stableMoves.joinToString("、").ifBlank { "まだなし" }}\n暫定候補技：${consensus.tentativeMoves.joinToString("、").ifBlank { "なし" }}\n※安定候補は直近3回のOCR中2回以上で検出された項目。ゲーム内の確定情報ではありません。"
        return "Champions AI V39｜シングル専用解析\n${snapshot.confidence}\n${snapshot.advice}\n$stableText\n$singles\n$personal\n$video\n$creatorResearch\n\n【OCR原文】\n${snapshot.raw.take(420).ifBlank { "文字を検出できません。" }}"
    }

    private fun showOverlay(message: String) {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        if (!android.provider.Settings.canDrawOverlays(this)) return
        if (overlay == null) {
            overlay = TextView(this).apply {
                textSize = 12f
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundColor(0xDD10264D.toInt())
                setPadding(18, 14, 18, 14)
                maxLines = 18
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                       else WindowManager.LayoutParams.TYPE_PHONE
            val params = WindowManager.LayoutParams(
                (resources.displayMetrics.widthPixels * 0.78f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.END; x = 10; y = 120 }
            try { wm.addView(overlay, params) } catch (_: Exception) { overlay = null }
        }
        overlay?.post { overlay?.text = message }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Champions AI画面読み取り", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Champions AI V39")
                .setContentText("画面を読み取り中です。停止するにはアプリを開いてください。")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("Champions AI V39")
                .setContentText("画面を読み取り中です")
                .setSmallIcon(android.R.drawable.ic_menu_view).build()
        }
    }

    override fun onDestroy() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        try { overlay?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        try { recognizer.close() } catch (_: Exception) {}
        thread?.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
