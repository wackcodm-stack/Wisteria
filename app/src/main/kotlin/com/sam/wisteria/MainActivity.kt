package com.sam.wisteria

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val prefsName = "wisteria_launcher_prefs"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableImmersiveFullscreen()
        requestHighRefreshRate()

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#14101E"))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                textZoom = 100
                useWideViewPort = true
                loadWithOverviewMode = true
            }

            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(WisteriaBridge(), "WisteriaNative")
            loadUrl("file:///android_asset/wisteria_launcher.html")
        }

        setContentView(webView)
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
        if (::webView.isInitialized) {
            webView.onResume()
            webView.evaluateJavascript("if(window.wisteriaUpdateStatus) window.wisteriaUpdateStatus();", null)
        }
    }

    override fun onPause() {
        if (::webView.isInitialized) webView.onPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveFullscreen()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun requestHighRefreshRate() {
        try {
            val disp: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val bestMode = disp?.supportedModes?.maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.refreshRate >= 90f) {
                val lp = window.attributes
                lp.preferredDisplayModeId = bestMode.modeId
                window.attributes = lp
            }
        } catch (_: Throwable) {}
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val mappedAction = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> "left"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> "confirm"
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> "back"
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> "layout"
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> "settings"
                else -> null
            }
            if (mappedAction != null && ::webView.isInitialized) {
                webView.evaluateJavascript(
                    "if(window.wisteriaNativeKey) window.wisteriaNativeKey('$mappedAction');",
                    null
                )
                return true
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("WisteriaNative")
            webView.destroy()
        }
        super.onDestroy()
    }

    inner class WisteriaBridge {

        private val knownGameKeywords = listOf(
            "hoyoverse", "mihoyo", "genshin", "starrail", "zenless", "wuthering",
            "kurogame", "minecraft", "mojang", "stardew", "terraria", "roblox",
            "activision", "codm", "requiem", "epicgames", "supercell", "riotgames",
            "innersloth", "balatro", "deadcells", "hades", "hollowknight", "celeste",
            "slaythespire", "sega", "capcom", "konami", "square_enix", "bandainamco",
            "devsisters", "garena", "pubg"
        )

        @Suppress("DEPRECATION")
        private fun isAppGame(ai: ApplicationInfo?, label: String, pkg: String): Boolean {
            if (ai != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    ai.category == ApplicationInfo.CATEGORY_GAME
                ) {
                    return true
                }
                if ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
                    return true
                }
            }
            val hay = "$label $pkg".lowercase(Locale.getDefault())
            return knownGameKeywords.any { hay.contains(it) }
        }

        @JavascriptInterface
        fun getInstalledApps(): String {
            return try {
                val pm = packageManager
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolved = pm.queryIntentActivities(intent, 0)
                val seen = HashSet<String>()
                val list = mutableListOf<Triple<String, String, Boolean>>()

                for (ri in resolved) {
                    val pkg = ri.activityInfo?.packageName ?: continue
                    if (pkg == packageName || !seen.add(pkg)) continue
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                    if (label.isNotEmpty()) {
                        val gameFlag = isAppGame(ri.activityInfo?.applicationInfo, label, pkg)
                        list.add(Triple(label, pkg, gameFlag))
                    }
                }
                list.sortBy { it.first.lowercase(Locale.getDefault()) }

                val arr = JSONArray()
                for ((name, pkg, isGame) in list) {
                    arr.put(JSONObject().apply {
                        put("name", name)
                        put("packageName", pkg)
                        put("isGame", isGame)
                    })
                }
                arr.toString()
            } catch (_: Throwable) {
                "[]"
            }
        }

        @JavascriptInterface
        fun launchApp(targetPackage: String, extraUri: String): String {
            val result = JSONObject()
            if (targetPackage.isBlank()) {
                return result.put("ok", false).put("mode", "error").put("message", "No app mapped").toString()
            }
            if (extraUri.isNotBlank()) {
                try {
                    val uriIntent = Intent(Intent.ACTION_VIEW, Uri.parse(extraUri)).apply {
                        setPackage(targetPackage)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(uriIntent)
                    return result.put("ok", true).put("mode", "uri").toString()
                } catch (_: Throwable) {}
            }
            return try {
                val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launchIntent)
                    result.put("ok", true).put("mode", "package").toString()
                } else {
                    result.put("ok", false).put("mode", "error").put("message", "App not found: $targetPackage").toString()
                }
            } catch (e: Throwable) {
                result.put("ok", false).put("mode", "error").put("message", e.message ?: "Launch failed").toString()
            }
        }

        @JavascriptInterface
        fun openSystemSettings() {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun getDeviceStatus(): String {
            val obj = JSONObject()
            try {
                val bm = applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = bm?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = bm?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val status = bm?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 80
                obj.put("battery", pct)
                obj.put("charging", charging)
            } catch (_: Throwable) {
                obj.put("battery", 80)
                obj.put("charging", false)
            }
            obj.put("clock", SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()))
            return obj.toString()
        }

        @JavascriptInterface
        fun loadPrefs(): String {
            return getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                .getString("state_json", "") ?: ""
        }

        @JavascriptInterface
        fun savePrefs(json: String) {
            getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                .edit()
                .putString("state_json", json)
                .apply()
        }
    }
}
