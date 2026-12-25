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

        // Top bar: App name + subtle Settings button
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

        // Hero Status (largest element = clear hierarchy)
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

        // Show permission action rows ONLY if missing (keeps home screen clean)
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

        // Single primary accent button + one quiet secondary action
        val testBtn = makePrimaryButton("Test Charging Overlay") {
            if (allReady) {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, PowerMonitorService::class.java).apply {
                        action = PowerMonitorService.ACTION_TEST_OVERLAY
                    }
                )
            } else {
                Toast.makeText(this, "Grant required permissions first", Toast.LENGTH_SHORT).show()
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
                    this,
                    Intent(this, PowerMonitorService::class.java)
                )
                Toast.makeText(context, "Service restarted", Toast.LENGTH_SHORT).show()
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

        // Top bar with Back button
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 56)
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

        // Duration Slider
        val durationLabel = sectionTitle("Overlay duration: ${prefs.getInt(PowerMonitorService.KEY_DURATION_SEC, 3)}s")
        val durationBar = SeekBar(this).apply {
            max = 8
            progress = (prefs.getInt(PowerMonitorService.KEY_DURATION_SEC, 3) - 2).coerceIn(0, 8)
            setPadding(0, 24, 0, 48)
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

        // Battery Size Slider
        val sizeLabel = sectionTitle("Battery size: ${prefs.getInt(PowerMonitorService.KEY_BATTERY_SCALE, 105)}%")
        val sizeBar = SeekBar(this).apply {
            max = 60
            progress = (prefs.getInt(PowerMonitorService.KEY_BATTERY_SCALE, 105) - 60).coerceIn(0, 60)
            setPadding(0, 24, 0, 56)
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

        // Thumb-friendly full-row switches
        root.addView(toggleRow("Voice on charger connect", PowerMonitorService.KEY_VOICE_CONNECT, true))
        root.addView(toggleRow("Voice on charger disconnect", PowerMonitorService.KEY_VOICE_DISCONNECT, true))
        root.addView(toggleRow("Show estimated time to full", PowerMonitorService.KEY_SHOW_ESTIMATE, true))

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
