
package com.subelix.chargeglow

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class ChargingOverlayView(context: Context) : View(context) {

    var batteryPercent: Int = 50
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    var estimatedText: String = "Calculating..."
        set(value) {
            field = value
            invalidate()
        }

    private var wavePhase = 0f
    private var pulsePhase = 0f
    private var rippleProgress = 0f
    private var animator: ValueAnimator? = null

    // Pre-allocated paints (zero GC per frame)
    private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E8090F12")
    }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#3800F59B")
    }
    private val innerHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = Color.parseColor("#22FFFFFF")
    }
    private val shellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.parseColor("#66FFFFFF")
    }
    private val glassReflectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#28FFFFFF")
    }
    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#88FFFFFF")
    }
    private val liquidBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6600C9FF")
    }
    private val liquidFrontPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#99E6FFF5")
    }
    private val boltGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 16f
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#5500F59B")
    }
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2400F59B")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7CEFD0")
        textSize = 28f
        letterSpacing = 0.2f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val percentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 58f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9EB3BE")
        textSize = 32f
        textAlign = Paint.Align.CENTER
    }

    private val cardRect = RectF()
    private val badgeRect = RectF()
    private val batteryRect = RectF()
    private val clipPath = Path()
    private val wavePath = Path()
    private val boltPath = Path()

    private data class Bubble(var x: Float, var y: Float, var r: Float, var speed: Float)
    private val bubbles = Array(16) {
        Bubble(
            Random.nextFloat(),
            Random.nextFloat(),
            3f + Random.nextFloat() * 5.5f,
            0.008f + Random.nextFloat() * 0.013f
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w / 2f
        val cy = h / 2f
        val cardW = (w * 0.78f).coerceAtMost(760f)
        val cardH = cardW * 1.18f

        cardRect.set(cx - cardW / 2f, cy - cardH / 2f, cx + cardW / 2f, cy + cardH / 2f)
        badgeRect.set(cx - 120f, cardRect.top + 48f, cx + 120f, cardRect.top + 100f)

        val batW = cardW * 0.34f
        val batH = cardH * 0.43f
        batteryRect.set(cx - batW / 2f, cy - batH / 2f - 12f, cx + batW / 2f, cy + batH / 2f - 12f)

        clipPath.reset()
        clipPath.addRoundRect(batteryRect, 34f, 34f, Path.Direction.CW)

        liquidFrontPaint.shader = LinearGradient(
            batteryRect.left, batteryRect.bottom,
            batteryRect.right, batteryRect.top,
            Color.parseColor("#00D1FF"),
            Color.parseColor("#00F59B"),
            Shader.TileMode.CLAMP
        )

        glowPaint.shader = RadialGradient(
            cx, batteryRect.centerY(), batW * 1.25f,
            intArrayOf(Color.parseColor("#4D00F59B"), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )

        val bx = batteryRect.centerX()
        val by = batteryRect.centerY()
        val bs = batW * 0.28f
        boltPath.reset()
        boltPath.moveTo(bx + bs * 0.15f, by - bs * 1.25f)
        boltPath.lineTo(bx - bs * 0.65f, by + bs * 0.10f)
        boltPath.lineTo(bx + bs * 0.05f, by + bs * 0.10f)
        boltPath.lineTo(bx - bs * 0.20f, by + bs * 1.25f)
        boltPath.lineTo(bx + bs * 0.65f, by - bs * 0.12f)
        boltPath.lineTo(bx - bs * 0.05f, by - bs * 0.12f)
        boltPath.close()
    }

    fun startAnimation() {
        animator?.cancel()
        rippleProgress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                wavePhase += 0.16f
                pulsePhase += 0.09f
                rippleProgress = (rippleProgress + 0.018f) % 1f
                for (b in bubbles) {
                    b.y -= b.speed
                    if (b.y < 0f) {
                        b.y = 1f
                        b.x = Random.nextFloat()
                    }
                }
                invalidate()
            }
            start()
        }
    }

    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val bcy = batteryRect.centerY()

        // 1. Glassmorphic card + crisp outer & top specular border
        canvas.drawRoundRect(cardRect, 64f, 64f, cardBgPaint)
        canvas.drawRoundRect(cardRect, 64f, 64f, cardBorderPaint)
        canvas.drawLine(
            cardRect.left + 64f, cardRect.top + 3f,
            cardRect.right - 64f, cardRect.top + 3f,
            innerHighlightPaint
        )

        // 2. Expanding shockwave ring behind battery
        val rippleRadius = batteryRect.width() * (0.6f + rippleProgress * 0.75f)
        val rippleAlpha = ((1f - rippleProgress) * 110).toInt().coerceIn(0, 255)
        ripplePaint.color = Color.argb(rippleAlpha, 0, 245, 155)
        canvas.drawCircle(cx, bcy, rippleRadius, ripplePaint)

        // 3. Ambient pulse glow
        val glowScale = 0.92f + 0.12f * sin(pulsePhase.toDouble()).toFloat()
        canvas.save()
        canvas.scale(glowScale, glowScale, cx, bcy)
        canvas.drawCircle(cx, bcy, batteryRect.width() * 1.25f, glowPaint)
        canvas.restore()

        // 4. Top pill badge
        canvas.drawRoundRect(badgeRect, 28f, 28f, badgePaint)
        val badgeTextY = badgeRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
        canvas.drawText("BATTERY", cx, badgeTextY, labelPaint)

        // 5. Clipped liquid waves + rising bubbles
        canvas.save()
        canvas.clipPath(clipPath)
        val fillRatio = (batteryPercent / 100f).coerceIn(0.06f, 1f)
        val waterTop = batteryRect.bottom - batteryRect.height() * fillRatio
        drawWave(canvas, waterTop, 10f, wavePhase * 1.18f + 1.4f, liquidBackPaint)
        drawWave(canvas, waterTop + 3f, 8f, wavePhase, liquidFrontPaint)

        for (b in bubbles) {
            val px = batteryRect.left + b.x * batteryRect.width()
            val py = waterTop + b.y * (batteryRect.bottom - waterTop)
            if (py > waterTop + 6f) {
                canvas.drawCircle(px, py, b.r, bubblePaint)
            }
        }
        canvas.restore()

        // 6. Glass highlight strip on left edge of cylinder
        canvas.drawLine(
            batteryRect.left + 18f, batteryRect.top + 38f,
            batteryRect.left + 18f, batteryRect.bottom - 38f,
            glassReflectPaint
        )

        // 7. Terminal cap & outer cylinder shell
        val capW = batteryRect.width() * 0.38f
        canvas.drawRoundRect(
            cx - capW / 2f, batteryRect.top - 22f,
            cx + capW / 2f, batteryRect.top - 6f,
            10f, 10f, capPaint
        )
        canvas.drawRoundRect(batteryRect, 34f, 34f, shellPaint)

        // 8. Hardware-accelerated breathing lightning bolt with halo
        val boltScale = 0.94f + 0.08f * sin(pulsePhase.toDouble()).toFloat()
        canvas.save()
        canvas.scale(boltScale, boltScale, batteryRect.centerX(), bcy)
        canvas.drawPath(boltPath, boltGlowPaint)
        canvas.drawPath(boltPath, boltPaint)
        canvas.restore()

        // 9. Minimal crisp typography
        canvas.drawText("$batteryPercent% • Charging", cx, batteryRect.bottom + 88f, percentPaint)
        canvas.drawText(estimatedText, cx, batteryRect.bottom + 140f, subPaint)
    }

    private fun drawWave(canvas: Canvas, baseY: Float, amp: Float, phase: Float, paint: Paint) {
        wavePath.reset()
        wavePath.moveTo(batteryRect.left, batteryRect.bottom)
        wavePath.lineTo(batteryRect.left, baseY)
        val width = batteryRect.width()
        val steps = 24
        for (i in 0..steps) {
            val ratio = i.toFloat() / steps
            val x = batteryRect.left + ratio * width
            val y = baseY + sin(ratio * 2f * PI + phase).toFloat() * amp
            wavePath.lineTo(x, y)
        }
        wavePath.lineTo(batteryRect.right, batteryRect.bottom)
        wavePath.close()
        canvas.drawPath(wavePath, paint)
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }
}
