package com.opensource.tuentherd

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var isAlarmRingingLocked = false
    private var pendingAlarmIdToTrigger: Int = -1
    private var isPageLoaded = false

    companion object {
        const val DATA_FILE_NAME = "tuen_therd_data.json"
        const val SCHEDULED_IDS_FILE = "scheduled_alarm_ids.json"
        const val EXTRA_TRIGGER_ALARM_ID = "EXTRA_TRIGGER_ALARM_ID"
    }

    private val exportFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val localFile = File(filesDir, DATA_FILE_NAME)
                val content = if (localFile.exists()) localFile.readText(Charsets.UTF_8) else "{}"
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "บันทึกไฟล์สำรองข้อมูลลงเครื่องเรียบร้อย", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "บันทึกไฟล์ไม่สำเร็จ: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val importFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                } ?: return@registerForActivityResult

                JSONObject(content)
                File(filesDir, DATA_FILE_NAME).writeText(content, Charsets.UTF_8)
                runOnUiThread {
                    webView.evaluateJavascript("window.onLocalFileImported && window.onLocalFileImported();", null)
                }
                Toast.makeText(this, "นำเข้าไฟล์ข้อมูลสำเร็จ", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "ไฟล์ไม่ถูกต้องหรือเสียหาย", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            mediaPlaybackRequiresUserGesture = false
        }

        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoaded = true
                if (pendingAlarmIdToTrigger != -1) {
                    triggerAlarmInWebView(pendingAlarmIdToTrigger)
                    pendingAlarmIdToTrigger = -1
                }
            }
        }

        webView.addJavascriptInterface(AndroidLocalBridge(), "AndroidBridge")
        webView.loadUrl("file:///android_asset/www/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isAlarmRingingLocked) {
                    Toast.makeText(
                        this@MainActivity,
                        "กรุณาทำภารกิจให้สำเร็จเพื่อปิดเสียงปลุก!",
                        Toast.LENGTH_SHORT
                    ).show()
                } else if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val alarmId = intent?.getIntExtra(EXTRA_TRIGGER_ALARM_ID, -1) ?: -1
        if (alarmId != -1) {
            if (isPageLoaded) {
                triggerAlarmInWebView(alarmId)
            } else {
                pendingAlarmIdToTrigger = alarmId
            }
        }
    }

    private fun triggerAlarmInWebView(alarmId: Int) {
        runOnUiThread {
            webView.evaluateJavascript("window.triggerNativeAlarm && window.triggerNativeAlarm($alarmId);", null)
        }
    }

    inner class AndroidLocalBridge {

        @JavascriptInterface
        fun saveStateToFile(jsonData: String): Boolean {
            return try {
                val tempFile = File(filesDir, "$DATA_FILE_NAME.tmp")
                val targetFile = File(filesDir, DATA_FILE_NAME)
                tempFile.writeText(jsonData, Charsets.UTF_8)
                tempFile.renameTo(targetFile)
                true
            } catch (e: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun loadStateFromFile(): String {
            return try {
                val file = File(filesDir, DATA_FILE_NAME)
                if (file.exists()) file.readText(Charsets.UTF_8) else ""
            } catch (e: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun getLocalFileInfo(): String {
            val file = File(filesDir, DATA_FILE_NAME)
            val sizeKb = if (file.exists()) String.format("%.1f KB", file.length() / 1024.0) else "0 KB"
            return "${file.name} ($sizeKb)"
        }

        @JavascriptInterface
        fun exportBackupFile() {
            runOnUiThread {
                exportFileLauncher.launch("tuen_therd_backup.json")
            }
        }

        @JavascriptInterface
        fun importBackupFile() {
            runOnUiThread {
                importFileLauncher.launch(arrayOf("application/json", "*/*"))
            }
        }

        @JavascriptInterface
        fun setAlarmRingingLock(locked: Boolean) {
            isAlarmRingingLocked = locked
        }

        @JavascriptInterface
        fun scheduleAlarms(alarmsJson: String) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager

            val idsFile = File(filesDir, SCHEDULED_IDS_FILE)
            if (idsFile.exists()) {
                try {
                    val oldIds = JSONArray(idsFile.readText(Charsets.UTF_8))
                    for (i in 0 until oldIds.length()) {
                        val reqCode = oldIds.getInt(i)
                        val cancelIntent = Intent(this@MainActivity, AlarmReceiver::class.java)
                        val pi = PendingIntent.getBroadcast(
                            this@MainActivity,
                            reqCode,
                            cancelIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        alarmManager.cancel(pi)
                    }
                } catch (_: Exception) {}
            }

            val newScheduledIds = JSONArray()
            try {
                val alarms = JSONArray(alarmsJson)
                for (i in 0 until alarms.length()) {
                    val alarm = alarms.getJSONObject(i)
                    if (!alarm.optBoolean("enabled", false)) continue

                    val alarmId = (alarm.getLong("id") % Int.MAX_VALUE).toInt()
                    val hour = alarm.getInt("hour")
                    val minute = alarm.getInt("minute")
                    val label = alarm.optString("label", "ตื่นเถิดชาวไทย")
                    val daysArr = alarm.optJSONArray("days") ?: JSONArray()

                    val nextTriggerMillis = calculateNextTriggerTime(hour, minute, daysArr)

                    val intent = Intent(this@MainActivity, AlarmReceiver::class.java).apply {
                        putExtra(EXTRA_TRIGGER_ALARM_ID, alarmId)
                        putExtra("ALARM_LABEL", label)
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        this@MainActivity,
                        alarmId,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val showIntent = PendingIntent.getActivity(
                        this@MainActivity,
                        alarmId,
                        Intent(this@MainActivity, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val clockInfo = AlarmManager.AlarmClockInfo(nextTriggerMillis, showIntent)
                    alarmManager.setAlarmClock(clockInfo, pendingIntent)
                    newScheduledIds.put(alarmId)
                }
                idsFile.writeText(newScheduledIds.toString(), Charsets.UTF_8)
            } catch (_: Exception) {}
        }
    }

    private fun calculateNextTriggerTime(hour: Int, minute: Int, daysArr: JSONArray): Long {
        val now = Calendar.getInstance()
        val candidate = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (daysArr.length() == 0) {
            if (candidate.timeInMillis <= now.timeInMillis) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
            return candidate.timeInMillis
        }

        val allowedDays = mutableSetOf<Int>()
        for (i in 0 until daysArr.length()) {
            allowedDays.add(daysArr.getInt(i) + 1)
        }

        for (offset in 0..7) {
            val check = candidate.clone() as Calendar
            check.add(Calendar.DAY_OF_YEAR, offset)
            if (allowedDays.contains(check.get(Calendar.DAY_OF_WEEK)) && check.timeInMillis > now.timeInMillis) {
                return check.timeInMillis
            }
        }
        candidate.add(Calendar.DAY_OF_YEAR, 1)
        return candidate.timeInMillis
    }
}
