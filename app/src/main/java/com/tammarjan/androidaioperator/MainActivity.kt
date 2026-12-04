package com.tammarjan.androidaioperator

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var eventStatus: TextView
    private lateinit var endpointInput: EditText
    private lateinit var keyInput: EditText
    private val prefs by lazy { getSharedPreferences("operator_config", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        requestNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun buildScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            gravity = Gravity.TOP
        }
        content.addView(TextView(this).apply {
            text = "Android AI Operator"
            textSize = 26f
        })
        content.addView(TextView(this).apply {
            text = "Phase 2 • On-device control + optional Cloudflare relay"
            textSize = 14f
            setPadding(0, 8, 0, 18)
        })

        status = TextView(this).apply { textSize = 15f }
        content.addView(status)
        content.addView(makeButton("Enable Accessibility Service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(makeButton("Refresh service status") { refreshStatus() })
        content.addView(makeButton("Test root access") { testRoot() })
        content.addView(makeButton("Back") { runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) })
        content.addView(makeButton("Home") { runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME) })
        content.addView(makeButton("Recent apps") { runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS) })

        content.addView(TextView(this).apply {
            text = "Cloudflare connection"
            textSize = 20f
            setPadding(0, 24, 0, 8)
        })
        endpointInput = EditText(this).apply {
            hint = "https://your-worker.your-subdomain.workers.dev"
            setSingleLine(true)
            setText(prefs.getString("endpoint", ""))
        }
        content.addView(endpointInput)
        keyInput = EditText(this).apply {
            hint = "Operator shared key (keep private)"
            setSingleLine(true)
            setText(prefs.getString("key", ""))
        }
        content.addView(keyInput)
        content.addView(makeButton("Save relay settings") { saveRelaySettings() })
        content.addView(makeButton("Start remote control") { startRelay() })
        content.addView(makeButton("Stop remote control") {
            stopService(Intent(this, RelayPollingService::class.java))
            Toast.makeText(this, "Remote control stopped", Toast.LENGTH_SHORT).show()
        })
        content.addView(TextView(this).apply {
            text = "Remote control only runs after you press Start. Keep the shared key private. Allowlisted actions: tap, swipe/scroll, text input, open HTTPS URL, and Back. Do not use remote text input for passwords or OTPs."
            textSize = 12f
            setPadding(0, 12, 0, 0)
        })

        content.addView(TextView(this).apply {
            text = "Latest local screen event"
            textSize = 18f
            setPadding(0, 24, 0, 8)
        })
        eventStatus = TextView(this).apply { textSize = 13f }
        content.addView(eventStatus)
        content.addView(TextView(this).apply {
            text = "Privacy: accessibility event text stays on this phone. It is not sent to Cloudflare."
            textSize = 12f
            setPadding(0, 20, 0, 0)
        })

        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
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
        status.text = if (connected) "Accessibility: CONNECTED" else "Accessibility: NOT ENABLED"
        eventStatus.text = OperatorAccessibilityService.latestEvent
    }

    private fun runGlobalAction(action: Int) {
        val ok = OperatorAccessibilityService.instance?.navigate(action) == true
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
            runOnUiThread { Toast.makeText(this, output.take(180), Toast.LENGTH_LONG).show() }
        }.start()
    }

    private fun saveRelaySettings(): Boolean {
        val endpoint = endpointInput.text.toString().trim().trimEnd('/')
        val key = keyInput.text.toString().trim()
        if (!endpoint.startsWith("https://") || endpoint.contains(" ") || endpoint.length > 200) {
            Toast.makeText(this, "Enter a valid HTTPS Worker URL", Toast.LENGTH_LONG).show()
            return false
        }
        if (key.length < 32) {
            Toast.makeText(this, "Shared key must be at least 32 characters", Toast.LENGTH_LONG).show()
            return false
        }
        prefs.edit().putString("endpoint", endpoint).putString("key", key).apply()
        Toast.makeText(this, "Relay settings saved on this phone", Toast.LENGTH_SHORT).show()
        return true
    }

    private fun startRelay() {
        if (OperatorAccessibilityService.instance == null) {
            refreshStatus()
            Toast.makeText(this, "Accessibility is not connected. Enable the service, then tap Refresh.", Toast.LENGTH_LONG).show()
            return
        }
        if (prefs.getString("endpoint", "").isNullOrBlank() || prefs.getString("key", "").isNullOrBlank()) {
            if (!saveRelaySettings()) return
        } else if (endpointInput.text.toString().isNotBlank() && keyInput.text.toString().length >= 32) {
            if (!saveRelaySettings()) return
        }
        val intent = Intent(this, RelayPollingService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        Toast.makeText(this, "Remote control starting. Accessibility is connected.", Toast.LENGTH_LONG).show()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 90)
        }
    }
}
