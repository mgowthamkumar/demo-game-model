package com.example.simpledodgegame

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

typealias ScoreCallback = (Int) -> Unit
typealias GameOverCallback = (Int) -> Unit
typealias RestartCallback = () -> Unit

class GameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs), Runnable {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 48f
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        fakeBoldText = true
    }
    private val smallTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 24f
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    // Player paddle
    private var playerX = 0f
    private var playerY = 0f
    private val playerHalfWidth = 60f
    private val playerHalfHeight = 18f
    private var playerRect = RectF()

    // Obstacles
    private data class Obstacle(
        var x: Float,
        var y: Float,
        val w: Float,
        val h: Float,
        val speed: Float,
        val color: Int
    )
    private val obstacles = mutableListOf<Obstacle>()
    private val obstacleColors = intArrayOf(
        ContextCompat.getColor(context, R.color.obstacle),
        Color.parseColor("#03DAC5"),
        Color.parseColor("#BB86FC"),
        Color.parseColor("#FFEB3B")
    )

    // Game state
    private var screenW = 0f
    private var screenH = 0f
    private var score = 0
    private var bestScore = 0
    private var isPlaying = false
    private var isGameOver = false

    // Timing / difficulty
    private var lastFrameTime = 0L
    private var spawnTimer = 0f
    private var spawnInterval = 1.0f
    private var baseSpeed = 400f // px per second
    private var speed = 400f

    // Touch
    private var touchX = 0f

    // Callbacks
    private var onScoreChanged: ScoreCallback? = null
    private var onHighScoreChanged: ScoreCallback? = null
    private var onGameOver: GameOverCallback? = null
    private var onRestart: RestartCallback? = null

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    fun setUiCallbacks(
        onScoreChanged: ScoreCallback?,
        onHighScoreChanged: ScoreCallback?,
        onGameOver: GameOverCallback?,
        onRestart: RestartCallback?
    ) {
        this.onScoreChanged = onScoreChanged
        this.onHighScoreChanged = onHighScoreChanged
        this.onGameOver = onGameOver
        this.onRestart = onRestart
    }

    init {
        textPaint.textSize = resources.displayMetrics.scaledDensity * 40f
        smallTextPaint.textSize = resources.displayMetrics.scaledDensity * 20f
    }

    fun resume() {
        isPlaying = true
        isGameOver = false
        lastFrameTime = System.nanoTime()
        handler.post(this)
    }

    fun pause() {
        isPlaying = false
        handler.removeCallbacks(this)
    }

    fun restart() {
        score = 0
        speed = baseSpeed
        spawnInterval = 1.0f
        obstacles.clear()
        spawnTimer = 0f
        isGameOver = false
        isPlaying = true
        playerX = screenW / 2f
        playerY = screenH - 120f
        updatePlayerRect()
        onScoreChanged?.invoke(0)
        lastFrameTime = System.nanoTime()
        handler.post(this)
    }

    override fun run() {
        if (!isPlaying) return

        val now = System.nanoTime()
        var dt = (now - lastFrameTime) / 1_000_000_000f
        lastFrameTime = now
        if (dt > 0.1f) dt = 0.1f // cap spiral of death

        update(dt)
        invalidate()
        handler.postDelayed(this, 16) // ~60 fps
    }

    private fun update(dt: Float) {
        // Move player toward touch position with smoothing
        val targetX = touchX.coerceIn(playerHalfWidth, screenW - playerHalfWidth)
        playerX += (targetX - playerX) * min(dt * 12f, 1f)
        updatePlayerRect()

        if (isGameOver) return

        // Spawn obstacles
        spawnTimer += dt
        if (spawnTimer >= spawnInterval) {
            spawnObstacle()
            spawnTimer = 0f
            // Gradually increase difficulty
            spawnInterval = max(0.45f, spawnInterval - 0.02f)
            speed += 15f
        }

        // Move obstacles
        var i = 0
        while (i < obstacles.size) {
            val obs = obstacles[i]
            obs.y += obs.speed * dt

            // Collision check (circle-ish rect overlap)
            if (rectsOverlap(playerRect, obs)) {
                gameOver()
                return
            }

            // Passed bottom -> score
            if (obs.y - obs.h / 2f > screenH) {
                score++
                onScoreChanged?.invoke(score)
                obstacles.removeAt(i)
            } else {
                i++
            }
        }

        if (score > bestScore) {
            bestScore = score
            onHighScoreChanged?.invoke(bestScore)
        }
    }

    private fun spawnObstacle() {
        val w = Random.nextInt(40, 90).toFloat()
        val h = Random.nextInt(20, 40).toFloat()
        val x = Random.nextFloat() * (screenW - w) + w / 2f
        val obs = Obstacle(
            x = x,
            y = -h / 2f,
            w = w,
            h = h,
            speed = speed + Random.nextFloat() * 120f,
            color = obstacleColors[Random.nextInt(obstacleColors.size)]
        )
        obstacles.add(obs)
    }

    private fun gameOver() {
        isPlaying = false
        isGameOver = true
        handler.removeCallbacks(this)
        onGameOver?.invoke(score)
    }

    private fun rectsOverlap(player: RectF, obs: Obstacle): Boolean {
        val obsRect = RectF(
            obs.x - obs.w / 2f,
            obs.y - obs.h / 2f,
            obs.x + obs.w / 2f,
            obs.y + obs.h / 2f
        )
        return !(
            player.right < obsRect.left ||
            player.left > obsRect.right ||
            player.bottom < obsRect.top ||
            player.top > obsRect.bottom
        )
    }

    private fun updatePlayerRect() {
        playerRect.set(
            playerX - playerHalfWidth,
            playerY - playerHalfHeight,
            playerX + playerHalfWidth,
            playerY + playerHalfHeight
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                touchX = event.x
                if (isGameOver) restart()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isGameOver) restart()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        screenW = w.toFloat()
        screenH = h.toFloat()
        playerX = screenW / 2f
        playerY = screenH - 120f
        updatePlayerRect()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Background gradient-ish (solid)
        canvas.drawColor(ContextCompat.getColor(context, R.color.bg))

        // Draw obstacles
        for (obs in obstacles) {
            paint.color = obs.color
            canvas.drawRoundRect(
                obs.x - obs.w / 2f,
                obs.y - obs.h / 2f,
                obs.x + obs.w / 2f,
                obs.y + obs.h / 2f,
                8f, 8f, paint
            )
        }

        // Draw player (glow + rect)
        paint.color = ContextCompat.getColor(context, R.color.player)
        canvas.drawRoundRect(
            playerRect.left, playerRect.top,
            playerRect.right, playerRect.bottom,
            10f, 10f, paint
        )

        // Decorative border
        paint.color = Color.parseColor("#333333")
        paint.strokeWidth = 4f
        paint.style = Paint.Style.STROKE
        canvas.drawRect(2f, 2f, screenW - 2f, screenH - 2f, paint)
        paint.style = Paint.Style.FILL

        // Game over overlay text
        if (isGameOver) {
            textPaint.color = Color.parseColor("#CF6679")
            canvas.drawText("GAME OVER", screenW / 2f, screenH / 2f - 40f, textPaint)
            smallTextPaint.color = Color.WHITE
            canvas.drawText("Score: $score", screenW / 2f, screenH / 2f + 20f, smallTextPaint)
            canvas.drawText("Tap anywhere to restart", screenW / 2f, screenH / 2f + 60f, smallTextPaint)
        }
    }
}
