package com.subelix.chargeglow

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

private val BG = Color.parseColor("#05100F")
private val CARD = Color.parseColor("#0E1C1B")
private val MINT = Color.parseColor("#2BF0A6")
private val CYAN = Color.parseColor("#19C8F0")
private val AMBER = Color.parseColor("#FFB547")
private val INK = Color.parseColor("#EAF6F2")
private val MUTED = Color.parseColor("#8AA6A0")
private val TRACK = Color.parseColor("#1D3331")

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private var showingSettings = false

    private var ring: RingView? = null
    private var chargeText: TextView? = null
    private var tempText: TextView? = null
    private var voltText: TextView? = null
    private var healthText: TextView? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent != null) updateBattery(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PowerMonitorService.PREFS_NAME, MODE_PRIVATE)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        showingSettings = savedInstanceState?.getBoolean("settings") ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("settings", showingSettings)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) startMonitor(null)
        if (showingSettings) renderSettings() else renderHome()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onPause() {
        unregisterReceiver(batteryReceiver)
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (showingSettings) {
            renderHome()
            refreshBattery()
        } else {
            super.onBackPressed()
        }
    }

    private fun startMonitor(serviceAction: String?) {
        val intent = Intent(this, PowerMonitorService::class.java).apply { action = serviceAction }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun refreshBattery() {
        val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) updateBattery(sticky)
    }

    private fun updateBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = level * 100 / scale
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        ring?.percent = pct

        var status = if (!plugged) "On battery" else if (pct >= 100) "Fully charged" else "Charging"
        if (plugged && pct < 100 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
            val ms = bm.computeChargeTimeRemaining()
            if (ms > 0) {
                val mins = (ms / 60000L).toInt().coerceAtLeast(1)
                status = if (mins >= 60) "${mins / 60}h ${mins % 60}m to full" else "${mins}m to full"
            }
        }
        chargeText?.text = status
        tempText?.text = "${intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10}°C"
        voltText?.text = String.format("%.2f V", intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f)
        healthText?.text = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Hot"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "High volts"
            else -> "Unknown"
        }
    }

    private fun renderHome() {
        showingSettings = false
        val overlayOk = Settings.canDrawOverlays(this)
        val notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val power = getSystemService(POWER_SERVICE) as PowerManager
        val batteryOk = power.isIgnoringBatteryOptimizations(packageName)
        val ready = overlayOk && notifOk && batteryOk

        val page = column()

        val top = row()
        top.addView(label("ChargeGlow", 22f, INK, true), weighted())
        top.addView(pill("Settings") { renderSettings() })
        page.addView(top)

        val newRing = RingView(this)
        ring = newRing
        page.addView(newRing, LinearLayout.LayoutParams(dp(240), dp(240)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(32)
        })

        val charge = label("", 20f, INK, true)
        charge.gravity = Gravity.CENTER
        chargeText = charge
        page.addView(charge, spaced(16))

        val state = label(
            if (ready) "Monitoring is on" else "Finish setup below",
            14f, if (ready) MINT else AMBER, false
        )
        state.gravity = Gravity.CENTER
        page.addView(state, spaced(4))

        val stats = row()
        tempText = stat(stats, "Temperature")
        voltText = stat(stats, "Voltage")
        healthText = stat(stats, "Health")
        page.addView(stats, spaced(24))

        if (!overlayOk) page.addView(linkCard("Display over other apps", "Allow") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }, spaced(12))
        if (!notifOk) page.addView(linkCard("Notifications", "Allow") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }, spaced(12))
        if (!batteryOk) page.addView(linkCard("Unrestricted battery", "Allow") {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }, spaced(12))

        val preview = label("Preview animation", 17f, BG, true)
        preview.gravity = Gravity.CENTER
        preview.setPadding(0, dp(18), 0, dp(18))
        preview.background = ripple(GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(MINT, CYAN)
        ).apply { cornerRadius = dp(18).toFloat() })
        preview.setOnClickListener {
            if (Settings.canDrawOverlays(this)) {
                startMonitor(PowerMonitorService.ACTION_TEST_OVERLAY)
            } else {
                Toast.makeText(this, "Allow display over other apps first", Toast.LENGTH_SHORT).show()
            }
        }
        page.addView(preview, spaced(24))

        show(page)
    }

    private fun renderSettings() {
        showingSettings = true
        ring = null
        chargeText = null
        tempText = null
        voltText = null
        healthText = null

        val page = column()
        val top = row()
        top.addView(pill("Back") { renderHome(); refreshBattery() })
        val heading = label("Settings", 24f, INK, true)
        heading.setPadding(dp(16), 0, 0, 0)
        top.addView(heading, weighted())
        page.addView(top)

        val alerts = section(page, "Voice alerts")
        alerts.addView(toggle("Charger connected", PowerMonitorService.KEY_VOICE_CONNECT, true))
        alerts.addView(toggle("Charger disconnected", PowerMonitorService.KEY_VOICE_DISCONNECT, true))
        alerts.addView(toggle("Battery full (3 times)", PowerMonitorService.KEY_FULL_ALERT_ENABLED, true))

        val vibes = section(page, "Vibration")
        vibes.addView(toggle("Charger connected", PowerMonitorService.KEY_VIBE_CONNECT, true))
        vibes.addView(toggle("Charger disconnected", PowerMonitorService.KEY_VIBE_DISCONNECT, true))
        vibes.addView(toggle("Battery full", PowerMonitorService.KEY_VIBE_FULL, true))

        val full = section(page, "Battery full alert")
        slider(full, "Alert at", "%", PowerMonitorService.KEY_FULL_ALERT_THRESHOLD, 80, 100, 1, 100)
        full.addView(toggle("Repeat while plugged in", PowerMonitorService.KEY_FULL_ALERT_CONTINUOUS, false))
        slider(full, "Repeat every", " min", PowerMonitorService.KEY_FULL_ALERT_INTERVAL_MIN, 5, 15, 5, 5)

        val overlay = section(page, "Overlay")
        slider(overlay, "Stays for", "s", PowerMonitorService.KEY_DURATION_SEC, 2, 10, 1, 3)
        slider(overlay, "Battery size", "%", PowerMonitorService.KEY_BATTERY_SCALE, 60, 120, 1, 105)
        overlay.addView(toggle("Show time to full", PowerMonitorService.KEY_SHOW_ESTIMATE, true))

        val alive = section(page, "Keep running")
        alive.addView(linkCard("Autostart settings", "Open") { openAutostartSettings() })
        alive.addView(linkCard("Battery restrictions", "Open") { openAppDetails() })
        alive.addView(linkCard("Restart monitoring", "Restart") {
            startMonitor(null)
            Toast.makeText(this, "Monitoring restarted", Toast.LENGTH_SHORT).show()
        })

        show(page)
    }

    private fun openAppDetails() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun openAutostartSettings() {
        val maker = Build.MANUFACTURER.lowercase()
        val target = when {
            maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco") -> ComponentName(
                "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
            maker.contains("oppo") || maker.contains("realme") -> ComponentName(
                "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"
            )
            maker.contains("vivo") -> ComponentName(
                "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
            )
            maker.contains("tecno") || maker.contains("infinix") || maker.contains("itel") -> ComponentName(
                "com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"
            )
            else -> null
        }
        if (target == null) {
            openAppDetails()
            return
        }
        try {
            startActivity(Intent().setComponent(target))
        } catch (_: Exception) {
            openAppDetails()
        }
    }

    private fun show(page: LinearLayout) {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(BG)
        scroll.addView(page)
        setContentView(scroll)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(24), dp(20), dp(32))
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun weighted() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun spaced(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun box(radius: Int) = GradientDrawable().apply {
        setColor(CARD)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), TRACK)
    }

    private fun ripple(content: GradientDrawable) =
        RippleDrawable(ColorStateList.valueOf(Color.parseColor("#332BF0A6")), content, null)

    private fun pill(value: String, onClick: () -> Unit) = label(value, 14f, INK, true).apply {
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = ripple(box(20))
        setOnClickListener { onClick() }
    }

    private fun stat(parent: LinearLayout, name: String): TextView {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(14), dp(4), dp(14))
            background = box(16)
        }
        val value = label("--", 17f, INK, true)
        value.gravity = Gravity.CENTER
        val caption = label(name, 12f, MUTED, false)
        caption.gravity = Gravity.CENTER
        cell.addView(value)
        cell.addView(caption)
        parent.addView(cell, weighted().apply { setMargins(dp(4), 0, dp(4), 0) })
        return value
    }

    private fun section(page: LinearLayout, title: String): LinearLayout {
        page.addView(label(title, 14f, MINT, true), spaced(24))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = box(20)
        }
        page.addView(card, spaced(8))
        return card
    }

    private fun linkCard(title: String, actionText: String, onClick: () -> Unit) = row().apply {
        setPadding(dp(14), dp(16), dp(14), dp(16))
        background = ripple(box(16))
        addView(label(title, 16f, INK, false), weighted())
        addView(label(actionText, 14f, MINT, true))
        setOnClickListener { onClick() }
    }

    private fun toggle(title: String, key: String, fallback: Boolean) = row().apply {
        setPadding(dp(14), dp(10), dp(14), dp(10))
        minimumHeight = dp(52)
        addView(label(title, 16f, INK, false), weighted())
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val control = Switch(context)
        control.thumbTintList = ColorStateList(states, intArrayOf(MINT, MUTED))
        control.trackTintList = ColorStateList(states, intArrayOf(MINT, TRACK))
        control.isChecked = prefs.getBoolean(key, fallback)
        control.setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
        addView(control)
        setOnClickListener { control.toggle() }
    }

    private fun slider(
        card: LinearLayout, title: String, unit: String, key: String,
        lo: Int, hi: Int, step: Int, fallback: Int
    ) {
        val current = prefs.getInt(key, fallback).coerceIn(lo, hi)
        val caption = label("$title: $current$unit", 16f, INK, false)
        caption.setPadding(dp(14), dp(12), dp(14), 0)
        val bar = SeekBar(this)
        bar.max = (hi - lo) / step
        bar.progress = (current - lo) / step
        bar.progressTintList = ColorStateList.valueOf(MINT)
        bar.thumbTintList = ColorStateList.valueOf(MINT)
        bar.setPadding(dp(18), dp(14), dp(18), dp(14))
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = lo + progress * step
                caption.text = "$title: $value$unit"
                prefs.edit().putInt(key, value).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        card.addView(caption)
        card.addView(bar)
    }
}

private class RingView(context: Context) : View(context) {

    var percent = 0
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val stroke = width * 0.07f
        val radius = width / 2f - stroke * 1.5f
        val sweep = percent * 3.6f

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = stroke
        paint.color = TRACK
        canvas.drawCircle(cx, cy, radius, paint)

        paint.strokeWidth = stroke * 2f
        paint.color = Color.parseColor("#262BF0A6")
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, -90f, sweep, false, paint)
        paint.strokeWidth = stroke
        paint.color = MINT
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, -90f, sweep, false, paint)

        paint.style = Paint.Style.FILL
        paint.color = INK
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = width * 0.22f
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        canvas.drawText("$percent%", cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
    }
}
