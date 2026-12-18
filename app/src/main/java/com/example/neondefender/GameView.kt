package com.example.neondefender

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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

typealias ScoreCallback = (Int) -> Unit
typealias LevelCallback = (Int) -> Unit
typealias GameOverCallback = (Int) -> Unit
typealias LevelCompleteCallback = () -> Unit

data class Entity(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val w: Float,
    val h: Float,
    var life: Float = 1f,
    val color: Int = Color.WHITE,
    val glow: Int = Color.WHITE,
    var active: Boolean = true,
    var rotation: Float = 0f,
    val kind: Int = 0
)

data class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val color: Int,
    val size: Float
)

class GameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs), Runnable {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = android.graphics.BlurMaskFilter(16f, android.graphics.BlurMaskFilter.Blur.SOLID) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fakeBoldText = true
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private var screenW = 0f
    private var screenH = 0f

    // Player
    private var playerX = 0f
    private var playerY = 0f
    private val playerSize = 30f
    private var playerSpeed = 600f
    private var playerInvincible = 0f
    private var playerShootCooldown = 0f
    private var playerRapidFire = 0f
    private var playerSpread = 0f
    private var playerShield = 0
    private var playerColor = Color.parseColor("#00ffff")

    // Entities
    private val bullets = mutableListOf<Entity>()
    private val enemyBullets = mutableListOf<Entity>()
    private val enemies = mutableListOf<Entity>()
    private val powerUps = mutableListOf<Entity>()
    private val particles = mutableListOf<Particle>()

    // Game state
    private var score = 0
    private var bestScore = 0
    private val preferences = context.getSharedPreferences("neon_defender", Context.MODE_PRIVATE)
    private var level = 1
    private var wave = 1
    private var enemiesToSpawn = 0
    private var enemiesRemaining = 0
    private var spawnTimer = 0f
    private var waveTimer = 0f
    private var waveInterval = 8f

    private var isPlaying = false
    private var isPaused = false
    private var isGameOver = false
    private var levelComplete = false
    private var levelCompleteTimer = 0f

    // Difficulty
    private var baseEnemySpeed = 120f
    private var baseEnemyShoot = 1.5f
    private var spawnInterval = 1.2f

    // Screen shake
    private var shakeIntensity = 0f
    private var shakeDuration = 0f

    // Touch
    private var touchX = 0f
    private var touchY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var touchDown = false
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var touchStartTime = 0L

    // Callbacks
    private var onScoreChanged: ScoreCallback? = null
    private var onLevelChanged: LevelCallback? = null
    private var onGameOver: GameOverCallback? = null
    private var onLevelComplete: LevelCompleteCallback? = null

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastFrameTime = 0L

    fun setCallbacks(
        onScoreChanged: ScoreCallback?,
        onLevelChanged: LevelCallback?,
        onGameOver: GameOverCallback?,
        onLevelComplete: LevelCompleteCallback?
    ) {
        this.onScoreChanged = onScoreChanged
        this.onLevelChanged = onLevelChanged
        this.onGameOver = onGameOver
        this.onLevelComplete = onLevelComplete
    }

    init {
        bestScore = preferences.getInt("best_score", 0)
        textPaint.textSize = resources.displayMetrics.scaledDensity * 32f
        smallPaint.textSize = resources.displayMetrics.scaledDensity * 18f
    }

    fun resume() {
        if (isGameOver || levelComplete) return
        isPlaying = true
        lastFrameTime = System.nanoTime()
        handler.post(this)
    }

    fun pause() {
        isPlaying = false
        handler.removeCallbacks(this)
    }

    fun restart() {
        score = 0
        level = 1
        wave = 1
        bestScore = max(bestScore, score)
        resetLevel()
        playerX = screenW / 2f
        playerY = screenH - 120f
        playerInvincible = 0f
        playerShootCooldown = 0f
        playerRapidFire = 0f
        playerSpread = 0f
        playerShield = 0
        bullets.clear()
        enemyBullets.clear()
        enemies.clear()
        powerUps.clear()
        particles.clear()
        isGameOver = false
        levelComplete = false
        shakeIntensity = 0f
        spawnTimer = 0f
        waveTimer = 0f
        updateHUD()
        lastFrameTime = System.nanoTime()
        isPlaying = true
        handler.post(this)
    }

    private fun resetLevel() {
        enemiesToSpawn = 3 + level * 2
        enemiesRemaining = enemiesToSpawn
        spawnInterval = max(0.5f, 1.2f - (level * 0.08f))
        baseEnemySpeed = 100f + (level * 20f)
        baseEnemyShoot = max(0.6f, 1.5f - (level * 0.1f))
    }

    private fun updateHUD() {
        onScoreChanged?.invoke(score)
        onLevelChanged?.invoke(level)
    }

    override fun run() {
        if (!isPlaying) return
        val now = System.nanoTime()
        var dt = (now - lastFrameTime) / 1_000_000_000f
        lastFrameTime = now
        if (dt > 0.15f) dt = 0.15f

        update(dt)
        invalidate()
        handler.postDelayed(this, 16)
    }

    private fun update(dt: Float) {
        if (isGameOver || levelComplete) {
            if (levelComplete) {
                levelCompleteTimer += dt
            }
            return
        }

        // Player movement toward touch
        if (touchDown) {
            val targetX = touchX.coerceIn(playerSize, screenW - playerSize)
            val targetY = touchY.coerceIn(playerSize, screenH - playerSize)
            playerX += (targetX - playerX) * min(dt * 10f, 1f)
            playerY += (targetY - playerY) * min(dt * 10f, 1f)
        }

        // Shooting
        playerShootCooldown -= dt
        val shootInterval = if (playerRapidFire > 0) 0.12f else 0.45f
        if (touchDown && playerShootCooldown <= 0f) {
            playerShootCooldown = shootInterval
            shootPlayerBullet()
            if (playerSpread > 0) {
                shootPlayerBullet(-15f)
                shootPlayerBullet(15f)
            }
            addParticles(playerX, playerY + playerSize / 2, Color.parseColor("#00ffff"), 3, 2f)
        }

        playerInvincible = max(0f, playerInvincible - dt)
        playerRapidFire = max(0f, playerRapidFire - dt)
        playerSpread = max(0f, playerSpread - dt)

        // Update bullets
        updateBullets(bullets, dt, true)
        updateBullets(enemyBullets, dt, false)

        // Update enemies
        var i = 0
        while (i < enemies.size) {
            val e = enemies[i]
            e.x += e.vx * dt
            e.y += e.vy * dt
            e.rotation += 90f * dt

            // Enemy shooting
            if (Random.nextFloat() < dt * 0.6f / baseEnemyShoot) {
                val angle = atan2(playerY - e.y, playerX - e.x)
                val speed = 180f + Random.nextFloat() * 60f
                enemyBullets.add(Entity(
                    e.x, e.y,
                    cos(angle) * speed, sin(angle) * speed,
                    8f, 8f,
                    color = Color.parseColor("#ffaa00"),
                    glow = Color.parseColor("#ffaa00")
                ))
            }

            // Bounce off walls
            if (e.x - e.w / 2 < 0 || e.x + e.w / 2 > screenW) e.vx *= -1
            if (e.y < 0 || e.y > screenH * 0.6f) e.vy *= -1

            // Player collision
            if (circlesOverlap(playerX, playerY, playerSize / 2, e.x, e.y, e.w / 2)) {
                hitPlayer(e.color)
            }

            if (e.y > screenH + 100 || !e.active) {
                enemies.removeAt(i)
            } else {
                i++
            }
        }

        // Spawn enemies
        spawnTimer += dt
        waveTimer += dt
        if (enemiesToSpawn > 0 && spawnTimer >= spawnInterval && enemies.size < min(6 + level, 15)) {
            spawnEnemy()
            enemiesToSpawn--
            spawnTimer = 0f
        }

        // Wave transition
        if (enemiesToSpawn <= 0 && enemies.isEmpty()) {
            startNextLevel()
        }

        // Power-ups
        if (Random.nextFloat() < dt * 0.08f && powerUps.size < 2) {
            spawnPowerUp()
        }
        i = 0
        while (i < powerUps.size) {
            val p = powerUps[i]
            p.y += 150f * dt
            if (circlesOverlap(playerX, playerY, playerSize / 2, p.x, p.y, p.w / 2)) {
                applyPowerUp(p.color)
                addParticles(p.x, p.y, p.color, 12, 4f)
                powerUps.removeAt(i)
            } else if (p.y > screenH) {
                powerUps.removeAt(i)
            } else {
                i++
            }
        }

        // Particles
        i = 0
        while (i < particles.size) {
            val p = particles[i]
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt
            if (p.life <= 0) particles.removeAt(i) else i++
        }

        // Screen shake decay
        if (shakeDuration > 0) {
            shakeDuration -= dt
            shakeIntensity = max(0f, shakeIntensity - dt * 8f)
        } else {
            shakeIntensity = 0f
        }
    }

    private fun atan2(y: Float, x: Float): Float = kotlin.math.atan2(y.toDouble(), x.toDouble()).toFloat()

    private fun shootPlayerBullet(angleOffset: Float = 0f) {
        val angle = -90f + angleOffset
        val rad = angle * Math.PI / 180
        bullets.add(Entity(
            playerX, playerY - playerSize / 2,
            cos(rad.toFloat()) * 450f, sin(rad.toFloat()) * 450f,
            6f, 14f,
            color = Color.parseColor("#00ff88"),
            glow = Color.parseColor("#00ff88")
        ))
        addParticles(playerX, playerY, Color.parseColor("#00ff88"), 2, 1.5f)
    }

    private fun spawnEnemy() {
        val boss = level % 5 == 0 && enemiesToSpawn == 3 + level * 2
        val type = Random.nextInt(4)
        val size = if (boss) 92f else when (type) {
            0 -> 32f   // basic
            1 -> 48f   // tank
            2 -> 24f   // fast
            else -> 40f // shooter
        }
        val x = Random.nextFloat() * (screenW - size * 2) + size
        val y = -size / 2f
        val speed = if (boss) baseEnemySpeed * 0.35f else when (type) {
            0 -> baseEnemySpeed
            1 -> baseEnemySpeed * 0.5f
            2 -> baseEnemySpeed * 1.8f
            else -> baseEnemySpeed * 0.8f
        }
        val hp = if (boss) 20 + level * 2 else when (type) {
            0 -> 1
            1 -> 3
            2 -> 1
            else -> 2
        }
        val color = if (boss) Color.parseColor("#ff00aa") else when (type) {
            0 -> Color.parseColor("#ff0055")
            1 -> Color.parseColor("#ff4444")
            2 -> Color.parseColor("#ff8800")
            else -> Color.parseColor("#aa00ff")
        }
        val glow = if (boss) Color.parseColor("#ff00aa") else when (type) {
            0 -> Color.parseColor("#ff0055")
            1 -> Color.parseColor("#ff4444")
            2 -> Color.parseColor("#ff8800")
            else -> Color.parseColor("#aa00ff")
        }
        enemies.add(Entity(
            x, y, 0f, speed,
            size, size,
            life = hp.toFloat(),
            color = color,
            glow = glow,
            kind = if (boss) 5 else type
        ))
    }

    private fun spawnPowerUp() {
        val type = Random.nextInt(4)
        val color = when (type) {
            0 -> Color.parseColor("#00ffff") // rapid fire
            1 -> Color.parseColor("#ff00ff") // spread
            2 -> Color.parseColor("#ffffff") // shield
            else -> Color.parseColor("#ffff00") // multi
        }
        powerUps.add(Entity(
            Random.nextFloat() * (screenW - 40) + 20f,
            -30f, 0f, 150f,
            24f, 24f,
            color = color,
            glow = color
        ))
    }

    private fun applyPowerUp(color: Int) {
        when (color) {
            Color.parseColor("#00ffff") -> playerRapidFire = 8f
            Color.parseColor("#ff00ff") -> playerSpread = 8f
            Color.parseColor("#ffffff") -> playerShield = 1
            Color.parseColor("#ffff00") -> playerSpread = 6f
        }
    }

    private fun hitPlayer(enemyColor: Int) {
        if (playerInvincible > 0f || playerShield > 0) {
            if (playerShield > 0) {
                playerShield = 0
                addParticles(playerX, playerY, Color.WHITE, 15, 5f)
                shake(8f, 0.3f)
            }
            return
        }
        gameOver()
    }

    private fun gameOver() {
        isPlaying = false
        isGameOver = true
        handler.removeCallbacks(this)
        if (score > bestScore) {
            bestScore = score
            preferences.edit().putInt("best_score", bestScore).apply()
        }
        onGameOver?.invoke(score)
    }

    private fun startNextLevel() {
        levelComplete = true
        levelCompleteTimer = 0f
        playerInvincible = 1.5f
        bullets.clear()
        enemyBullets.clear()
        onLevelComplete?.invoke()
    }

    private fun updateBullets(list: MutableList<Entity>, dt: Float, fromPlayer: Boolean) {
        var i = 0
        while (i < list.size) {
            val b = list[i]
            b.x += b.vx * dt
            b.y += b.vy * dt

            // Player bullet hits enemy
            if (fromPlayer) {
                var ei = 0
                while (ei < enemies.size) {
                    val e = enemies[ei]
                    if (circlesOverlap(b.x, b.y, b.w / 2, e.x, e.y, e.w / 2)) {
                        e.life--
                        addParticles(b.x, b.y, b.color, 6, 3f)
                        if (e.life <= 0) {
                            score += when {
                                e.kind == 5 -> 1000 + level * 100
                                e.w >= 44f -> 150
                                e.w <= 26f -> 75
                                else -> 100
                            }
                            addParticles(e.x, e.y, e.color, 14, 5f)
                            shake(6f, 0.2f)
                            enemies.removeAt(ei)
                            onScoreChanged?.invoke(score)
                            updateHUD()
                            break
                        } else {
                            ei++
                        }
                        list.removeAt(i)
                        i--
                        break
                    }
                    ei++
                }
            }

            // Enemy bullet hits player
            if (!fromPlayer && circlesOverlap(b.x, b.y, b.w / 2, playerX, playerY, playerSize / 2)) {
                hitPlayer(b.color)
                list.removeAt(i)
                i--
                continue
            }

            if (b.y < -50 || b.y > screenH + 50 || b.x < -50 || b.x > screenW + 50 || !b.active) {
                list.removeAt(i)
            } else {
                i++
            }
        }
    }

    private fun circlesOverlap(x1: Float, y1: Float, r1: Float, x2: Float, y2: Float, r2: Float): Boolean {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy <= (r1 + r2) * (r1 + r2)
    }

    private fun addParticles(x: Float, y: Float, color: Int, count: Int, size: Float) {
        for (i in 0 until count) {
            val angle = Random.nextFloat() * 2 * Math.PI.toFloat()
            val speed = Random.nextFloat() * 120f + 40f
            particles.add(Particle(
                x, y,
                cos(angle) * speed, sin(angle) * speed,
                Random.nextFloat() * 0.6f + 0.4f,
                Random.nextFloat() * 0.6f + 0.4f,
                color,
                size
            ))
        }
    }

    private fun shake(intensity: Float, duration: Float) {
        shakeIntensity = max(shakeIntensity, intensity)
        shakeDuration = max(shakeDuration, duration)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDown = true
                touchX = event.x
                touchY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                touchStartX = event.x
                touchStartY = event.y
                touchStartTime = System.currentTimeMillis()
                if (isGameOver) restart()
                if (levelComplete) {
                    continueToNextLevel()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                touchX = event.x
                touchY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchDown = false
                if (isGameOver) restart()
                if (levelComplete) {
                    continueToNextLevel()
                }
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
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawColor(ContextCompat.getColor(context, R.color.bg))

        val shakeX = if (shakeIntensity > 0) (Random.nextFloat() - 0.5f) * shakeIntensity * 20f else 0f
        val shakeY = if (shakeIntensity > 0) (Random.nextFloat() - 0.5f) * shakeIntensity * 20f else 0f
        canvas.save()
        canvas.translate(shakeX, shakeY)

        // Grid background
        paint.color = Color.parseColor("#0a0a0a")
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        val grid = 40f
        for (i in 0..(screenW / grid).toInt() + 1) {
            canvas.drawLine(i * grid, 0, i * grid, screenH, paint)
        }
        for (i in 0..(screenH / grid).toInt() + 1) {
            canvas.drawLine(0, i * grid, screenW, i * grid, paint)
        }

        // Particles
        for (p in particles) {
            paint.alpha = (255 * (p.life / p.maxLife)).toInt().coerceIn(0, 255)
            paint.color = p.color
            paint.style = Paint.Style.FILL
            canvas.drawCircle(p.x, p.y, p.size, paint)
        }
        paint.alpha = 255

        // Bullets
        for (b in bullets) {
            paint.color = b.color
            canvas.drawCircle(b.x, b.y, b.w / 2, paint)
            glowPaint.color = b.glow
            canvas.drawCircle(b.x, b.y, b.w / 2 + 4f, glowPaint)
        }
        for (b in enemyBullets) {
            paint.color = b.color
            canvas.drawRect(b.x - b.w / 2, b.y - b.h / 2, b.x + b.w / 2, b.y + b.h / 2, paint)
            glowPaint.color = b.glow
            canvas.drawRect(b.x - b.w / 2 - 3f, b.y - b.h / 2 - 3f, b.x + b.w / 2 + 3f, b.y + b.h / 2 + 3f, glowPaint)
        }

        // Enemies
        for (e in enemies) {
            paint.color = e.color
            canvas.save()
            canvas.rotate(e.rotation, e.x, e.y)
            when {
                e.w >= 44f -> canvas.drawRect(e.x - e.w / 2, e.y - e.h / 2, e.x + e.w / 2, e.y + e.h / 2, paint)
                e.w <= 26f -> canvas.drawCircle(e.x, e.y, e.w / 2, paint)
                else -> {
                    val path = android.graphics.Path()
                    path.moveTo(e.x, e.y - e.h / 2)
                    path.lineTo(e.x + e.w / 2, e.y + e.h / 2)
                    path.lineTo(e.x - e.w / 2, e.y + e.h / 2)
                    path.close()
                    canvas.drawPath(path, paint)
                }
            }
            canvas.restore()
            glowPaint.color = e.glow
            glowPaint.alpha = 120
            canvas.drawCircle(e.x, e.y, e.w / 2 + 6f, glowPaint)
            glowPaint.alpha = 255
        }

        // Power-ups
        for (p in powerUps) {
            paint.color = p.color
            canvas.save()
            canvas.rotate(System.currentTimeMillis() % 3600 / 10f, p.x, p.y)
            canvas.drawRect(p.x - p.w / 2, p.y - p.h / 2, p.x + p.w / 2, p.y + p.h / 2, paint)
            canvas.restore()
            glowPaint.color = p.glow
            glowPaint.alpha = 100
            canvas.drawCircle(p.x, p.y, p.w / 2 + 4f, glowPaint)
            glowPaint.alpha = 255
        }

        // Player
        paint.color = playerColor
        val playerAlpha = if (playerInvincible > 0f && (System.currentTimeMillis() / 100 % 2).toInt() == 0) 100 else 255
        paint.alpha = playerAlpha
        canvas.save()
        canvas.rotate(0, playerX, playerY)
        val path = android.graphics.Path()
        path.moveTo(playerX, playerY - playerSize / 2)
        path.lineTo(playerX + playerSize / 2, playerY + playerSize / 2)
        path.lineTo(playerX - playerSize / 2, playerY + playerSize / 2)
        path.close()
        canvas.drawPath(path, paint)
        canvas.restore()
        paint.alpha = 255

        // Shield
        if (playerShield > 0) {
            paint.color = Color.WHITE
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            canvas.drawCircle(playerX, playerY, playerSize / 2 + 8f, paint)
            paint.style = Paint.Style.FILL
        }

        // HUD - combo text
        smallPaint.color = Color.parseColor("#ff00ff")
        smallPaint.alpha = 200

        canvas.restore()

        // Level complete overlay
        if (levelComplete) {
            val alpha = min(255, (levelCompleteTimer / 2.5f * 255).toInt())
            paint.color = Color.argb(alpha, 20, 20, 20)
            canvas.drawRect(0f, 0f, screenW, screenH, paint)
            textPaint.color = Color.argb(alpha, 0, 255, 255)
            textPaint.textSize = 48f * resources.displayMetrics.scaledDensity
            canvas.drawText("LEVEL COMPLETE", screenW / 2f, screenH / 2f - 40f, textPaint)
            smallPaint.color = Color.argb(alpha, 255, 255, 255)
            smallPaint.textSize = 24f * resources.displayMetrics.scaledDensity
            canvas.drawText("Score: $score", screenW / 2f, screenH / 2f + 20f, smallPaint)
            canvas.drawText("Tap to continue", screenW / 2f, screenH / 2f + 60f, smallPaint)
        }

        // Game over overlay
        if (isGameOver) {
            paint.color = Color.argb(220, 10, 10, 10)
            canvas.drawRect(0f, 0f, screenW, screenH, paint)
            textPaint.color = Color.parseColor("#ff0055")
            textPaint.textSize = 56f * resources.displayMetrics.scaledDensity
            canvas.drawText("GAME OVER", screenW / 2f, screenH / 2f - 60f, textPaint)
            smallPaint.color = Color.WHITE
            smallPaint.textSize = 28f * resources.displayMetrics.scaledDensity
            canvas.drawText("Score: $score", screenW / 2f, screenH / 2f)
            canvas.drawText("Best: $bestScore", screenW / 2f, screenH / 2f + 40f)
            canvas.drawText("Tap to restart", screenW / 2f, screenH / 2f + 100f, smallPaint)
        }
    }

    val currentScore: Int
        get() = score

    val currentWave: Int
        get() = wave

    val isLevelComplete: Boolean
        get() = levelComplete

    fun continueToNextLevel() {
        if (!levelComplete) return
        levelComplete = false
        level++
        wave++
        resetLevel()
        playerInvincible = 1.5f
        bullets.clear()
        enemyBullets.clear()
        levelCompleteTimer = 0f
        updateHUD()
        if (!isPlaying) {
            isPlaying = true
            lastFrameTime = System.nanoTime()
            handler.post(this)
        }
    }
}
