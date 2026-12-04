package com.tammarjan.androidaioperator

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var eventStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            gravity = Gravity.TOP
        }

        val title = TextView(this).apply {
            text = "Android AI Operator"
            textSize = 26f
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Phase 1 • On-device accessibility foundation"
            textSize = 14f
            setPadding(0, 8, 0, 22)
        }
        root.addView(subtitle)

        status = TextView(this).apply { textSize = 16f }
        root.addView(status)

        root.addView(makeButton("Enable Accessibility Service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(makeButton("Refresh service status") { refreshStatus() })
        root.addView(makeButton("Test root access") { testRoot() })
        root.addView(makeButton("Back") { runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) })
        root.addView(makeButton("Home") { runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME) })
        root.addView(makeButton("Recent apps") { runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS) })

        val eventsTitle = TextView(this).apply {
            text = "Latest local screen event"
            textSize = 17f
            setPadding(0, 22, 0, 8)
        }
        root.addView(eventsTitle)
        eventStatus = TextView(this).apply { textSize = 13f }
        root.addView(eventStatus)

        val note = TextView(this).apply {
            text = "Privacy: this build keeps accessibility events on this phone. No screen text, passwords, OTPs, or app data are sent to a server."
            textSize = 12f
            setPadding(0, 22, 0, 0)
        }
        root.addView(note)

        setContentView(root)
        refreshStatus()
    }

    private fun makeButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = 48
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

    private fun refreshStatus() {
        val connected = OperatorAccessibilityService.instance != null
        status.text = if (connected) {
            "Accessibility: CONNECTED"
        } else {
            "Accessibility: NOT ENABLED"
        }
        eventStatus.text = OperatorAccessibilityService.latestEvent
    }

    private fun runGlobalAction(action: Int) {
        val service = OperatorAccessibilityService.instance
        val ok = service?.navigate(action) == true
        Toast.makeText(this, if (ok) "Action sent" else "Enable Accessibility first", Toast.LENGTH_SHORT).show()
        refreshStatus()
    }

    private fun testRoot() {
        Thread {
            val output = try {
                val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
                val result = process.inputStream.bufferedReader().readText().trim()
                val code = process.waitFor()
                "Exit $code: $result"
            } catch (e: Exception) {
                "Root test failed: ${e.message}"
            }
            runOnUiThread {
                Toast.makeText(this, output.take(180), Toast.LENGTH_LONG).show()
            }
        }.start()
    }
}
