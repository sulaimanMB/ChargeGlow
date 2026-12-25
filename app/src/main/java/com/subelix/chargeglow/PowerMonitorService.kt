package com.subelix.chargeglow

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class PowerMonitorService : Service() {

    private lateinit var soundPool: SoundPool
    private var connectedSoundId = 0
    private var disconnectedSoundId = 0
    private var connectedLoaded = false
    private var disconnectedLoaded = false
    private var lastEventTime = 0L

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: SharedPreferences
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: ChargingOverlayView? = null
    private var isOverlayVisible = false

    private val dismissRunnable = Runnable { hideOverlayAnimated() }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val now = System.currentTimeMillis()
            if (now - lastEventTime < 1000L) return
            lastEventTime = now

            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    if (prefs.getBoolean(KEY_VOICE_CONNECT, true)) {
                        playSound(isConnected = true)
                    }
                    mainHandler.post { showOverlay() }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    if (prefs.getBoolean(KEY_VOICE_DISCONNECT, true)) {
                        playSound(isConnected = false)
                    }
                    mainHandler.post { hideOverlayImmediately() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        initSoundPool()
        startForegroundNotification()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(powerReceiver, filter)
    }

    private fun initSoundPool() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA) // talks even in DND mode
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(attributes)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                if (sampleId == connectedSoundId) connectedLoaded = true
                if (sampleId == disconnectedSoundId) disconnectedLoaded = true
            }
        }

        connectedSoundId = soundPool.load(this, R.raw.charger_connected, 1)
        disconnectedSoundId = soundPool.load(this, R.raw.charger_disconnected, 1)
    }

    private fun playSound(isConnected: Boolean) {
        if (isConnected && connectedLoaded) {
            soundPool.play(connectedSoundId, 1f, 1f, 1, 0, 1f)
        } else if (!isConnected && disconnectedLoaded) {
            soundPool.play(disconnectedSoundId, 1f, 1f, 1, 0, 1f)
        }
    }

    private fun showOverlay() {
        if (!Settings.canDrawOverlays(this)) return
        mainHandler.removeCallbacks(dismissRunnable)
        hideOverlayImmediately()

        val durationSec = prefs.getInt(KEY_DURATION_SEC, 3).coerceIn(2, 10)
        val scalePercent = prefs.getInt(KEY_BATTERY_SCALE, 105).coerceIn(60, 120)
        val showEst = prefs.getBoolean(KEY_SHOW_ESTIMATE, true)

        val view = ChargingOverlayView(this).apply {
            sizeScale = scalePercent / 100f
            showEstimate = showEst
            batteryPercent = getBatteryPercent()
            estimatedText = estimateTimeToFull(batteryPercent)
            alpha = 0f
            scaleX = 0.88f
            scaleY = 0.88f
        }

        @Suppress("DEPRECATION")
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            windowManager.addView(view, params)
            overlayView = view
            isOverlayVisible = true
            view.startAnimation()
            view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(350L)
                .setInterpolator(OvershootInterpolator(1.06f))
                .start()

            mainHandler.postDelayed({
                if (isOverlayVisible) {
                    val pct = getBatteryPercent()
                    overlayView?.batteryPercent = pct
                    overlayView?.estimatedText = estimateTimeToFull(pct)
                }
            }, 1200L)

            val showMs = (durationSec * 1000L - 350L).coerceAtLeast(1000L)
            mainHandler.postDelayed(dismissRunnable, showMs)
        } catch (_: Exception) {
            overlayView = null
            isOverlayVisible = false
        }
    }

    private fun hideOverlayAnimated() {
        val view = overlayView ?: return
        view.animate()
            .alpha(0f)
            .translationY(-40f)
            .setDuration(350L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { hideOverlayImmediately() }
            .start()
    }

    private fun hideOverlayImmediately() {
        mainHandler.removeCallbacks(dismissRunnable)
        overlayView?.let { view ->
            view.stopAnimation()
            try {
                if (isOverlayVisible) windowManager.removeView(view)
            } catch (_: Exception) { }
        }
        overlayView = null
        isOverlayVisible = false
    }

    private fun getBatteryPercent(): Int {
        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct in 0..100) pct else 0
    }

    private fun estimateTimeToFull(percent: Int): String {
        if (percent >= 100) return "Fully charged"
        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        val rawCurrent = abs(bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        if (rawCurrent == 0) return "Calculating..."

        val currentMa = if (rawCurrent > 10_000) rawCurrent / 1000.0 else rawCurrent.toDouble()
        if (currentMa < 150.0) return "Calculating..."

        val nominalCapacityMah = 5000.0
        val remainingMah = nominalCapacityMah * ((100 - percent) / 100.0)
        val totalMinutes = ((remainingMah / currentMa) * 60.0).toInt().coerceIn(1, 600)

        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return if (hours > 0) "~${hours}h ${mins}m to full" else "~${mins}m to full"
    }

    private fun startForegroundNotification() {
        val channelId = "chargeglow_monitor"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Charging Monitor",
                NotificationManager.IMPORTANCE_MIN
            ).apply { setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("ChargeGlow Active")
            .setContentText("Monitoring charger connection")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()

        startForeground(1001, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TEST_OVERLAY) {
            if (prefs.getBoolean(KEY_VOICE_CONNECT, true)) {
                playSound(isConnected = true)
            }
            mainHandler.post { showOverlay() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        hideOverlayImmediately()
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Exception) { }
        soundPool.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_TEST_OVERLAY = "com.subelix.chargeglow.TEST_OVERLAY"
        const val PREFS_NAME = "chargeglow_prefs"
        const val KEY_DURATION_SEC = "duration_sec"
        const val KEY_BATTERY_SCALE = "battery_scale"
        const val KEY_VOICE_CONNECT = "voice_connect"
        const val KEY_VOICE_DISCONNECT = "voice_disconnect"
        const val KEY_SHOW_ESTIMATE = "show_estimate"
    }
}
