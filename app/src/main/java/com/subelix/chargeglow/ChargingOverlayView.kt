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

    var showEstimate: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    var sizeScale: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.6f, 1.2f)
            if (width > 0 && height > 0) calculateGeometry(width, height)
            invalidate()
        }

    private var wavePhase = 0f
    private var pulsePhase = 0f
    private var rippleProgress = 0f
    private var animator: ValueAnimator? = null

    private val bgDimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E605100F")
    }
    private val shellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        color = Color.parseColor("#88FFFFFF")
    }
    private val glassReflectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#33FFFFFF")
    }
    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#AAFFFFFF")
    }
    private val liquidBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6619C8F0")
    }
    private val liquidFrontPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#99E6FFF5")
    }
    private val boltGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 22f
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#662BF0A6")
    }
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A2BF0A6")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7CEFD0")
        textSize = 32f
        letterSpacing = 0.22f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val percentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 90f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B0C4CE")
        textSize = 38f
        textAlign = Paint.Align.CENTER
    }

    private val badgeRect = RectF()
    private val batteryRect = RectF()
    private val clipPath = Path()
    private val wavePath = Path()
    private val boltPath = Path()

    private data class Bubble(var x: Float, var y: Float, var r: Float, var speed: Float)
    private val bubbles = Array(20) {
        Bubble(
            Random.nextFloat(),
            Random.nextFloat(),
            4f + Random.nextFloat() * 7f,
            0.008f + Random.nextFloat() * 0.014f
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        calculateGeometry(w, h)
    }

    private fun calculateGeometry(w: Int, h: Int) {
        val cx = w / 2f
        val cy = h / 2f

        val batW = w * 0.56f * sizeScale
        val batH = h * 0.52f * sizeScale
        batteryRect.set(cx - batW / 2f, cy - batH / 2f - 40f, cx + batW / 2f, cy + batH / 2f - 40f)

        labelPaint.textSize = w * 0.030f
        percentPaint.textSize = w * 0.12f
        subPaint.textSize = w * 0.042f
        badgeRect.set(cx - w * 0.22f, batteryRect.top - w * 0.13f, cx + w * 0.22f, batteryRect.top - w * 0.06f)

        clipPath.reset()
        clipPath.addRoundRect(batteryRect, 54f, 54f, Path.Direction.CW)

        liquidFrontPaint.shader = LinearGradient(
            batteryRect.left, batteryRect.bottom,
            batteryRect.right, batteryRect.top,
            Color.parseColor("#19C8F0"),
            Color.parseColor("#2BF0A6"),
            Shader.TileMode.CLAMP
        )

        glowPaint.shader = RadialGradient(
            cx, batteryRect.centerY(), batW * 1.35f,
            intArrayOf(Color.parseColor("#552BF0A6"), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )

        val bx = batteryRect.centerX()
        val by = batteryRect.centerY()
        val bs = batW * 0.30f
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
                rippleProgress = (rippleProgress + 0.016f) % 1f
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

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgDimPaint)

        val rippleRadius = batteryRect.width() * (0.65f + rippleProgress * 0.9f)
        val rippleAlpha = ((1f - rippleProgress) * 120).toInt().coerceIn(0, 255)
        ripplePaint.color = Color.argb(rippleAlpha, 43, 240, 166)
        canvas.drawCircle(cx, bcy, rippleRadius, ripplePaint)

        val glowScale = 0.94f + 0.12f * sin(pulsePhase.toDouble()).toFloat()
        canvas.save()
        canvas.scale(glowScale, glowScale, cx, bcy)
        canvas.drawCircle(cx, bcy, batteryRect.width() * 1.35f, glowPaint)
        canvas.restore()

        canvas.drawRoundRect(badgeRect, 32f, 32f, badgePaint)
        val badgeTextY = badgeRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
        canvas.drawText(if (batteryPercent >= 100) "FULLY CHARGED" else "CHARGING", cx, badgeTextY, labelPaint)

        canvas.save()
        canvas.clipPath(clipPath)
        val fillRatio = (batteryPercent / 100f).coerceIn(0.06f, 1f)
        val waterTop = batteryRect.bottom - batteryRect.height() * fillRatio
        drawWave(canvas, waterTop, 14f, wavePhase * 1.18f + 1.4f, liquidBackPaint)
        drawWave(canvas, waterTop + 4f, 11f, wavePhase, liquidFrontPaint)

        for (b in bubbles) {
            val px = batteryRect.left + b.x * batteryRect.width()
            val py = waterTop + b.y * (batteryRect.bottom - waterTop)
            if (py > waterTop + 8f) {
                canvas.drawCircle(px, py, b.r, bubblePaint)
            }
        }
        canvas.restore()

        canvas.drawLine(
            batteryRect.left + 26f, batteryRect.top + 56f,
            batteryRect.left + 26f, batteryRect.bottom - 56f,
            glassReflectPaint
        )

        val capW = batteryRect.width() * 0.40f
        canvas.drawRoundRect(
            cx - capW / 2f, batteryRect.top - 30f,
            cx + capW / 2f, batteryRect.top - 8f,
            12f, 12f, capPaint
        )
        canvas.drawRoundRect(batteryRect, 54f, 54f, shellPaint)

        val boltScale = 0.94f + 0.08f * sin(pulsePhase.toDouble()).toFloat()
        canvas.save()
        canvas.scale(boltScale, boltScale, batteryRect.centerX(), bcy)
        canvas.drawPath(boltPath, boltGlowPaint)
        canvas.drawPath(boltPath, boltPaint)
        canvas.restore()

        canvas.drawText("$batteryPercent%", cx, batteryRect.bottom + width * 0.14f, percentPaint)
        if (showEstimate && batteryPercent < 100) {
            canvas.drawText(estimatedText, cx, batteryRect.bottom + width * 0.21f, subPaint)
        }
    }

    private fun drawWave(canvas: Canvas, baseY: Float, amp: Float, phase: Float, paint: Paint) {
        wavePath.reset()
        wavePath.moveTo(batteryRect.left, batteryRect.bottom)
        wavePath.lineTo(batteryRect.left, baseY)
        val w = batteryRect.width()
        val steps = 28
        for (i in 0..steps) {
            val ratio = i.toFloat() / steps
            val x = batteryRect.left + ratio * w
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
