package com.subelix.chargeglow

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#0A0F12"))
            setPadding(64, 140, 64, 64)
        }

        val title = TextView(this).apply {
            text = "ChargeGlow"
            textSize = 32f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 12)
        }

        statusText = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.parseColor("#7CEFD0"))
            setPadding(0, 0, 0, 64)
        }

        val permBtn = makeButton("1. Grant Overlay Permission", "#16242B") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        val startBtn = makeButton("2. Start Always-On Service", "#008B5E") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
            ContextCompat.startForegroundService(
                this,
                Intent(this, PowerMonitorService::class.java)
            )
            updateStatus()
        }

        val testBtn = makeButton("3. Test 3s Overlay & Voice", "#16242B") {
            val testIntent = Intent(this, PowerMonitorService::class.java).apply {
                action = PowerMonitorService.ACTION_TEST_OVERLAY
            }
            ContextCompat.startForegroundService(this, testIntent)
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(permBtn)
        root.addView(startBtn)
        root.addView(testBtn)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun updateStatus() {
        val hasOverlay = Settings.canDrawOverlays(this)
        statusText.text = if (hasOverlay) {
            "Overlay permission: Ready"
        } else {
            "Overlay permission: Required (tap step 1)"
        }
    }

    private fun makeButton(label: String, hexColor: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            isAllCaps = false
            textSize = 16f
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hexColor))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 28
            }
            setPadding(32, 36, 32, 36)
            setOnClickListener { onClick() }
        }
    }
}

