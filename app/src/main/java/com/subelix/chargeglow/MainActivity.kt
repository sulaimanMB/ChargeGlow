package com.subelix.chargeglow

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private var showingSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PowerMonitorService.PREFS_NAME, MODE_PRIVATE)

        window.statusBarColor = Color.parseColor("#070C0E")
        window.navigationBarColor = Color.parseColor("#070C0E")
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false

        renderHome()
    }

    override fun onResume() {
        super.onResume()
        if (!showingSettings) renderHome()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (showingSettings) {
            renderHome()
        } else {
            super.onBackPressed()
        }
    }

    private fun renderHome() {
        showingSettings = false
        val overlayOk = Settings.canDrawOverlays(this)
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        val allReady = overlayOk && notifOk

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#070C0E"))
            setPadding(64, 72, 64, 72)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appName = TextView(this).apply {
            text = "ChargeGlow"
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#E6EEF2"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val settingsBtn = TextView(this).apply {
            text = "Settings"
            textSize = 15f
            setTextColor(Color.parseColor("#9EB3BE"))
            setPadding(32, 20, 32, 20)
            background = roundedBox("#111A1E", 24f)
            setOnClickListener { renderSettings() }
        }
        topBar.addView(appName)
        topBar.addView(settingsBtn)
        root.addView(topBar)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        val statusTitle = TextView(this).apply {
            text = if (allReady) "Active" else "Setup Needed"
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val statusSub = TextView(this).apply {
            text = if (allReady) {
                "Always-on charging overlay is ready"
            } else {
                "Grant the missing permission below"
            }
            textSize = 16f
            setTextColor(Color.parseColor("#8FA3AD"))
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 56)
        }
        hero.addView(statusTitle)
        hero.addView(statusSub)

        if (!overlayOk) {
            hero.addView(actionRow("Display Over Other Apps", "Tap to grant") {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            })
        }
        if (!notifOk) {
            hero.addView(actionRow("Notifications", "Tap to grant") {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            })
        }

        root.addView(hero)

        val testBtn = makePrimaryButton("Test Charging Overlay") {
            if (allReady) {
                ContextCompat.startForegroundService(
                    this@MainActivity,
                    Intent(this@MainActivity, PowerMonitorService::class.java).apply {
                        action = PowerMonitorService.ACTION_TEST_OVERLAY
                    }
                )
            } else {
                Toast.makeText(this@MainActivity, "Grant required permissions first", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(testBtn)

        val restartBtn = TextView(this).apply {
            text = "Restart Background Service"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#8FA3AD"))
            setPadding(0, 36, 0, 12)
            setOnClickListener {
                ContextCompat.startForegroundService(
                    this@MainActivity,
                    Intent(this@MainActivity, PowerMonitorService::class.java)
                )
                Toast.makeText(this@MainActivity, "Service restarted", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(restartBtn)

        setContentView(root)
    }

    private fun renderSettings() {
        showingSettings = true

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#070C0E"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(64, 72, 64, 80)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 48)
        }
        val backBtn = TextView(this).apply {
            text = "← Back"
            textSize = 15f
            setTextColor(Color.parseColor("#E6EEF2"))
            setPadding(28, 18, 28, 18)
            background = roundedBox("#111A1E", 24f)
            setOnClickListener { renderHome() }
        }
        val heading = TextView(this).apply {
            text = "Settings"
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(36, 0, 0, 0)
        }
        topBar.addView(backBtn)
        topBar.addView(heading)
        root.addView(topBar)

        // Overlay settings
        val durationLabel = sectionTitle("Overlay duration: ${prefs.getInt(PowerMonitorService.KEY_DURATION_SEC, 3)}s")
        val durationBar = SeekBar(this).apply {
            max = 8
            progress = (prefs.getInt(PowerMonitorService.KEY_DURATION_SEC, 3) - 2).coerceIn(0, 8)
            setPadding(0, 20, 0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val sec = p + 2
                    durationLabel.text = "Overlay duration: ${sec}s"
                    prefs.edit().putInt(PowerMonitorService.KEY_DURATION_SEC, sec).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(durationLabel)
        root.addView(durationBar)

        val sizeLabel = sectionTitle("Battery size: ${prefs.getInt(PowerMonitorService.KEY_BATTERY_SCALE, 105)}%")
        val sizeBar = SeekBar(this).apply {
            max = 60
            progress = (prefs.getInt(PowerMonitorService.KEY_BATTERY_SCALE, 105) - 60).coerceIn(0, 60)
            setPadding(0, 20, 0, 48)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val pct = p + 60
                    sizeLabel.text = "Battery size: $pct%"
                    prefs.edit().putInt(PowerMonitorService.KEY_BATTERY_SCALE, pct).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(sizeLabel)
        root.addView(sizeBar)

        root.addView(toggleRow("Voice on charger connect", PowerMonitorService.KEY_VOICE_CONNECT, true))
        root.addView(toggleRow("Voice on charger disconnect", PowerMonitorService.KEY_VOICE_DISCONNECT, true))
        root.addView(toggleRow("Show estimated time to full", PowerMonitorService.KEY_SHOW_ESTIMATE, true))

        // Battery Full Alert section
        val fullHeader = TextView(this).apply {
            text = "BATTERY FULL ALERT"
            textSize = 12f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#6E8894"))
            setPadding(4, 32, 0, 20)
        }
        root.addView(fullHeader)

        root.addView(toggleRow("Battery full voice alert (3x)", PowerMonitorService.KEY_FULL_ALERT_ENABLED, true))

        val thresholdLabel = sectionTitle("Alert threshold: ${prefs.getInt(PowerMonitorService.KEY_FULL_ALERT_THRESHOLD, 100)}%")
        val thresholdBar = SeekBar(this).apply {
            max = 20 // 80%..100%
            progress = (prefs.getInt(PowerMonitorService.KEY_FULL_ALERT_THRESHOLD, 100) - 80).coerceIn(0, 20)
            setPadding(0, 20, 0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val pct = p + 80
                    thresholdLabel.text = "Alert threshold: $pct%"
                    prefs.edit().putInt(PowerMonitorService.KEY_FULL_ALERT_THRESHOLD, pct).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(thresholdLabel)
        root.addView(thresholdBar)

        root.addView(toggleRow("Repeat reminder if still plugged in", PowerMonitorService.KEY_FULL_ALERT_CONTINUOUS, false))

        val currentInterval = prefs.getInt(PowerMonitorService.KEY_FULL_ALERT_INTERVAL_MIN, 5).coerceIn(5, 15)
        val intervalLabel = sectionTitle("Repeat interval: ${currentInterval} min")
        val intervalBar = SeekBar(this).apply {
            max = 2 // 0 = 5m, 1 = 10m, 2 = 15m
            progress = when {
                currentInterval <= 5 -> 0
                currentInterval <= 10 -> 1
                else -> 2
            }
            setPadding(0, 20, 0, 40)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val mins = (p + 1) * 5
                    intervalLabel.text = "Repeat interval: $mins min"
                    prefs.edit().putInt(PowerMonitorService.KEY_FULL_ALERT_INTERVAL_MIN, mins).apply()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(intervalLabel)
        root.addView(intervalBar)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setTextColor(Color.WHITE)
    }

    private fun actionRow(label: String, actionText: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(44, 40, 44, 40)
            background = roundedBox("#111A1E", 28f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }

            val title = TextView(context).apply {
                text = label
                textSize = 16f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val badge = TextView(context).apply {
                text = actionText
                textSize = 14f
                setTextColor(Color.parseColor("#8FA3AD"))
            }
            addView(title)
            addView(badge)
            setOnClickListener { onClick() }
        }
    }

    private fun toggleRow(label: String, key: String, defaultValue: Boolean): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(44, 38, 44, 38)
            background = roundedBox("#111A1E", 28f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }

            val text = TextView(context).apply {
                this.text = label
                textSize = 16f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val toggle = Switch(context).apply {
                isChecked = prefs.getBoolean(key, defaultValue)
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                }
            }
            addView(text)
            addView(toggle)
            setOnClickListener { toggle.isChecked = !toggle.isChecked }
        }
    }

    private fun makePrimaryButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 17f
            isAllCaps = false
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor("#04120C"))
            background = roundedBox("#00E096", 32f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(36, 48, 36, 48)
            setOnClickListener { onClick() }
        }
    }

    private fun roundedBox(hex: String, radius: Float) = GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius = radius
    }
}
