package com.tammarjan.androidaioperator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class RelayPollingService : Service() {
    @Volatile private var running = false
    private var pollThread: Thread? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!running) {
            running = true
            pollThread = Thread({ pollLoop() }, "OperatorRelayPoll").also { it.start() }
        }
        return START_STICKY
    }

    private fun pollLoop() {
        while (running) {
            try {
                val prefs = getSharedPreferences("operator_config", MODE_PRIVATE)
                val base = prefs.getString("endpoint", "").orEmpty()
                val key = prefs.getString("key", "").orEmpty()
                if (base.startsWith("https://") && key.length >= 32) {
                    val response = request("GET", "$base/v1/device/next", key)
                    val command = response?.optJSONObject("command")
                    if (command != null) executeCommand(base, key, command)
                }
            } catch (_: Exception) { }
            try { Thread.sleep(4000) } catch (_: InterruptedException) { break }
        }
    }

    private fun executeCommand(base: String, key: String, command: JSONObject) {
        val id = command.optString("id")
        val action = command.optString("action")
        val p = command.optJSONObject("payload") ?: JSONObject()
        var ok = false
        var message = "unsupported_or_failed"
        try {
            val service = OperatorAccessibilityService.instance
            when (action) {
                "press_back" -> {
                    ok = service?.navigate(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) == true
                    message = if (ok) "back_sent" else "accessibility_not_connected"
                }
                "tap" -> {
                    val x = p.getDouble("x").toFloat()
                    val y = p.getDouble("y").toFloat()
                    ok = service?.tap(x, y) == true
                    message = if (ok) "tap_dispatched" else "accessibility_not_connected"
                }
                "swipe", "scroll" -> {
                    val duration = p.optLong("duration_ms", 350).coerceIn(100, 1500)
                    ok = service?.swipe(
                        p.getDouble("x1").toFloat(), p.getDouble("y1").toFloat(),
                        p.getDouble("x2").toFloat(), p.getDouble("y2").toFloat(), duration
                    ) == true
                    message = if (ok) "gesture_dispatched" else "accessibility_not_connected"
                }
                "type_text" -> {
                    val text = p.optString("text")
                    if (text.length in 1..500) {
                        ok = service?.setFocusedText(text) == true
                        message = if (ok) "text_set" else "no_focused_input"
                    } else message = "text_length_rejected"
                }
                "open_url" -> {
                    val raw = p.optString("url")
                    val uri = Uri.parse(raw)
                    if (uri.scheme == "https" && raw.length <= 2048) {
                        startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        ok = true
                        message = "https_url_opened"
                    } else message = "only_https_urls_allowed"
                }
            }
        } catch (e: Exception) {
            message = (e.message ?: "execution_error").take(200)
        }
        try {
            val result = JSONObject().put("command_id", id).put("success", ok).put("message", message)
            request("POST", "$base/v1/device/result", key, result)
        } catch (_: Exception) { }
    }

    private fun request(method: String, target: String, key: String, body: JSONObject? = null): JSONObject? {
        val connection = (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        return try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: return null
            if (code in 200..299) JSONObject(text) else null
        } finally {
            connection.disconnect()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Android AI Operator", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Android AI Operator")
            .setContentText("Secure command relay is active")
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setOngoing(true)
            .build()

    override fun onDestroy() {
        running = false
        pollThread?.interrupt()
        pollThread = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "operator_relay"
        private const val NOTIFICATION_ID = 4102
    }
}
