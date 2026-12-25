package com.subelix.chargeglow

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.MediaPlayer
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

    private var hasAlertedFull = false
    private var isPluggedIn = false
    private var fullAlertPlayer: MediaPlayer? = null
    private var fullRepeatRemaining = 0

    private val dismissRunnable = Runnable { hideOverlayAnimated() }
    private val nextFullRoundRunnable = Runnable { triggerFullBatteryRound() }
    private val nextFullRepeatRunnable = Runnable { playNextFullRepeat() }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    isPluggedIn = true
                    val now = System.currentTimeMillis()
                    if (now - lastEventTime < 1000L) return
                    lastEventTime = now
                    if (prefs.getBoolean(KEY_VOICE_CONNECT, true)) {
                        playSound(isConnected = true)
                    }
                    mainHandler.post { showOverlay() }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isPluggedIn = false
                    cancelFullBatteryAlerts()
                    hasAlertedFull = false
                    val now = System.currentTimeMillis()
                    if (now - lastEventTime < 1000L) return
                    lastEventTime = now
                    if (prefs.getBoolean(KEY_VOICE_DISCONNECT, true)) {
                        playSound(isConnected = false)
                    }
                    mainHandler.post { hideOverlayImmediately() }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    isPluggedIn = plugged ||
                        status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    val pct = if (scale > 0 && level >= 0) (level * 100) / scale else getBatteryPercent()

                    val enabled = prefs.getBoolean(KEY_FULL_ALERT_ENABLED, true)
                    val threshold = prefs.getInt(KEY_FULL_ALERT_THRESHOLD, 100).coerceIn(80, 100)

                    if (!isPluggedIn) {
                        if (hasAlertedFull) {
                            cancelFullBatteryAlerts()
                            hasAlertedFull = false
                        }
                        return
                    }

                    if (pct <= threshold - 2) {
                        hasAlertedFull = false
                    }

                    if (enabled && isPluggedIn && pct >= threshold && !hasAlertedFull) {
                        hasAlertedFull = true
                        triggerFullBatteryRound()
                    }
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
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        registerReceiver(powerReceiver, filter)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val restartIntent = Intent(applicationContext, PowerMonitorService::class.java)
        val pendingIntent = PendingIntent.getService(
            applicationContext,
            2026,
            restartIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
        alarmManager.set(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + 1000L,
            pendingIntent
        )
        super.onTaskRemoved(rootIntent)
    }

    private fun initSoundPool() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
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

    private fun triggerFullBatteryRound() {
        if (!isPluggedIn || !prefs.getBoolean(KEY_FULL_ALERT_ENABLED, true)) {
            cancelFullBatteryAlerts()
            return
        }
        mainHandler.removeCallbacks(nextFullRoundRunnable)
        mainHandler.post { showOverlay() }
        fullRepeatRemaining = 3
        playNextFullRepeat()
    }

    private fun playNextFullRepeat() {
        if (!isPluggedIn || fullRepeatRemaining <= 0) {
            scheduleNextRoundIfContinuous()
            return
        }
        fullRepeatRemaining -= 1
        releaseFullAlertPlayer()

        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val afd = resources.openRawResourceFd(R.raw.battery_full) ?: return
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setOnCompletionListener {
                    releaseFullAlertPlayer()
                    if (isPluggedIn && fullRepeatRemaining > 0) {
                        mainHandler.postDelayed(nextFullRepeatRunnable, 1000L)
                    } else {
                        scheduleNextRoundIfContinuous()
                    }
                }
                setOnErrorListener { _, _, _ ->
                    releaseFullAlertPlayer()
                    false
                }
                prepare()
                start()
            }
            fullAlertPlayer = mp
        } catch (_: Exception) {
            releaseFullAlertPlayer()
        }
    }

    private fun scheduleNextRoundIfContinuous() {
        mainHandler.removeCallbacks(nextFullRoundRunnable)
        val continuous = prefs.getBoolean(KEY_FULL_ALERT_CONTINUOUS, false)
        val enabled = prefs.getBoolean(KEY_FULL_ALERT_ENABLED, true)
        if (enabled && continuous && isPluggedIn) {
            val intervalMin = prefs.getInt(KEY_FULL_ALERT_INTERVAL_MIN, 5).coerceIn(5, 15)
            mainHandler.postDelayed(nextFullRoundRunnable, intervalMin * 60_000L)
        }
    }

    private fun cancelFullBatteryAlerts() {
        mainHandler.removeCallbacks(nextFullRoundRunnable)
        mainHandler.removeCallbacks(nextFullRepeatRunnable)
        fullRepeatRemaining = 0
        releaseFullAlertPlayer()
    }

    private fun releaseFullAlertPlayer() {
        fullAlertPlayer?.let {
            try {
                if (it.isPlaying) it.stop()
                it.release()
            } catch (_: Exception) { }
        }
        fullAlertPlayer = null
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
        when (intent?.action) {
            ACTION_TEST_OVERLAY -> {
                if (prefs.getBoolean(KEY_VOICE_CONNECT, true)) {
                    playSound(isConnected = true)
                }
                mainHandler.post { showOverlay() }
            }
            ACTION_STOP_FULL_ALERT -> {
                cancelFullBatteryAlerts()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        cancelFullBatteryAlerts()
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
        const val ACTION_STOP_FULL_ALERT = "com.subelix.chargeglow.STOP_FULL_ALERT"
        const val PREFS_NAME = "chargeglow_prefs"
        const val KEY_DURATION_SEC = "duration_sec"
        const val KEY_BATTERY_SCALE = "battery_scale"
        const val KEY_VOICE_CONNECT = "voice_connect"
        const val KEY_VOICE_DISCONNECT = "voice_disconnect"
        const val KEY_SHOW_ESTIMATE = "show_estimate"
        const val KEY_FULL_ALERT_ENABLED = "full_alert_enabled"
        const val KEY_FULL_ALERT_THRESHOLD = "full_alert_threshold"
        const val KEY_FULL_ALERT_CONTINUOUS = "full_alert_continuous"
        const val KEY_FULL_ALERT_INTERVAL_MIN = "full_alert_interval_min"
    }
}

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
        when (intent?.action) {
            ACTION_TEST_OVERLAY -> {
                if (prefs.getBoolean(KEY_VOICE_CONNECT, true)) {
                    playSound(isConnected = true)
                }
                mainHandler.post { showOverlay() }
            }
            ACTION_STOP_FULL_ALERT -> {
                cancelFullBatteryAlerts()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        cancelFullBatteryAlerts()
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
        const val ACTION_STOP_FULL_ALERT = "com.subelix.chargeglow.STOP_FULL_ALERT"
        const val PREFS_NAME = "chargeglow_prefs"
        const val KEY_DURATION_SEC = "duration_sec"
        const val KEY_BATTERY_SCALE = "battery_scale"
        const val KEY_VOICE_CONNECT = "voice_connect"
        const val KEY_VOICE_DISCONNECT = "voice_disconnect"
        const val KEY_SHOW_ESTIMATE = "show_estimate"
        const val KEY_FULL_ALERT_ENABLED = "full_alert_enabled"
        const val KEY_FULL_ALERT_THRESHOLD = "full_alert_threshold"
        const val KEY_FULL_ALERT_CONTINUOUS = "full_alert_continuous"
        const val KEY_FULL_ALERT_INTERVAL_MIN = "full_alert_interval_min"
    }
}
