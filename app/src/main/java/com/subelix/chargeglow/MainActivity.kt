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
    private lateinit var overlayRowStatus: TextView
    private lateinit var notifRowStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PowerMonitorService.PREFS_NAME, MODE_PRIVATE)

        window.statusBarColor = Color.parseColor("#070C0E")
        window.navigationBarColor = Color.parseColor("#070C0E")
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#070C0E"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(52, 80, 52, 80)
        }

        val title = TextView(this).apply {
            text = "ChargeGlow"
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(this).apply {
            text = "Charging Overlay & Voice Engine"
            textSize = 14f
            setTextColor(Color.parseColor("#7CEFD0"))
            setPadding(0, 4, 0, 48)
        }
        root.addView(title)
        root.addView(subtitle)

        root.addView(sectionLabel("PERMISSIONS"))
        overlayRowStatus = TextView(this)
        root.addView(permissionCard("Display Over Other Apps", overlayRowStatus) {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })

        notifRowStatus = TextView(this)
        root.addView(permissionCard("Notifications (Always-On)", notifRowStatus) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        })

        root.addView(sectionLabel("SETTINGS"))
        val settingsCard = makeCard()

        val durationLabel = settingTitle("Overlay duration: ${prefs.getInt(PowerMonitorService.KEY_DURATION_SEC, 3)}s")
        val durationBar = SeekBar(this).apply {
            max = 8
            progress = (prefs.getInt(PowerMonitorService.KEY_DURATION_SEC, 3) - 2).coerceIn(0, 8)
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
        settingsCard.addView(durationLabel)
        settingsCard.addView(durationBar)

        val sizeLabel = settingTitle("Battery size: ${prefs.getInt(PowerMonitorService.KEY_BATTERY_SCALE, 105)}%").apply {
            setPadding(0, 28, 0, 8)
        }
        val sizeBar = SeekBar(this).apply {
            max = 60
            progress = (prefs.getInt(PowerMonitorService.KEY_BATTERY_SCALE, 105) - 60).coerceIn(0, 60)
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
        settingsCard.addView(sizeLabel)
        settingsCard.addView(sizeBar)

        settingsCard.addView(makeSwitch("Voice on charger connect", PowerMonitorService.KEY_VOICE_CONNECT, true))
        settingsCard.addView(makeSwitch("Voice on charger disconnect", PowerMonitorService.KEY_VOICE_DISCONNECT, true))
        settingsCard.addView(makeSwitch("Show estimated time to full", PowerMonitorService.KEY_SHOW_ESTIMATE, true))
        root.addView(settingsCard)

        root.addView(sectionLabel("CONTROLS"))
        root.addView(makeButton("Start / Restart Always-On Service", "#00A870") {
            ContextCompat.startForegroundService(
                this,
                Intent(this, PowerMonitorService::class.java)
            )
            Toast.makeText(this, "ChargeGlow service active", Toast.LENGTH_SHORT).show()
        })

        root.addView(makeButton("Test Overlay & Voice Now", "#16242B") {
            val testIntent = Intent(this, PowerMonitorService::class.java).apply {
                action = PowerMonitorService.ACTION_TEST_OVERLAY
            }
            ContextCompat.startForegroundService(this, testIntent)
        })

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        updatePermissionTicks()
    }

    private fun updatePermissionTicks() {
        val overlayOk = Settings.canDrawOverlays(this)
        overlayRowStatus.text = if (overlayOk) "✓ Granted" else "Tap to grant"
        overlayRowStatus.setTextColor(Color.parseColor(if (overlayOk) "#00F59B" else "#FFB74D"))

        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
        notifRowStatus.text = if (notifOk) "✓ Granted" else "Tap to grant"
        notifRowStatus.setTextColor(Color.parseColor(if (notifOk) "#00F59B" else "#FFB74D"))
    }

    private fun sectionLabel(text: String) = TextView(this).apply {
        this.text = text
        textSize = 12f
        letterSpacing = 0.14f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setTextColor(Color.parseColor("#6E8894"))
        setPadding(4, 28, 0, 14)
    }

    private fun settingTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(Color.WHITE)
        setPadding(0, 0, 0, 8)
    }

    private fun makeCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(40, 36, 40, 36)
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#111A1E"))
            cornerRadius = 32f
            setStroke(2, Color.parseColor("#1F333B"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 20 }
    }

    private fun permissionCard(title: String, statusView: TextView, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(40, 34, 40, 34)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111A1E"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#1F333B"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 18 }

            val label = TextView(context).apply {
                text = title
                textSize = 15f
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            statusView.apply {
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            addView(label)
            addView(statusView)
            setOnClickListener { onClick() }
        }
    }

    private fun makeSwitch(label: String, key: String, defaultValue: Boolean): Switch {
        return Switch(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean(key, defaultValue)
            setPadding(0, 26, 0, 10)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean(key, isChecked).apply()
            }
        }
    }

    private fun makeButton(label: String, hexColor: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            isAllCaps = false
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hexColor))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
            setPadding(32, 36, 32, 36)
            setOnClickListener { onClick() }
        }
    }
}
