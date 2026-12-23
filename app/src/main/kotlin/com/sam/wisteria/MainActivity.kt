package com.sam.wisteria

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Display
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val prefsName = "wisteria_launcher_prefs"
    private val audioPrefsKey = "custom_audio_map_json"
    private val wallpaperPrefsKey = "custom_wallpaper_json"
    private val localHost = "wisteria.local"
    private var pendingAudioTargetId: String? = null
    private var lastMotionNavTime: Long = 0L
    private var lastMotionDir: String? = null

    private val audioDir: File
        get() = File(filesDir, "custom_audio").apply { if (!exists()) mkdirs() }

    private val wallpaperDir: File
        get() = File(filesDir, "custom_wallpaper").apply { if (!exists()) mkdirs() }

    private val pickAudioLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val targetId = pendingAudioTargetId ?: return@registerForActivityResult
            pendingAudioTargetId = null
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val uri = result.data?.data ?: return@registerForActivityResult
            handlePickedAudio(targetId, uri)
        }

    private val pickWallpaperLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val uri = result.data?.data ?: return@registerForActivityResult
            handlePickedWallpaper(uri)
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableImmersiveFullscreen()
        requestHighRefreshRate()

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#233342"))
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
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url ?: return super.shouldInterceptRequest(view, request)
                    if (uri.scheme == "https" && uri.host == localHost) {
                        val path = uri.path ?: ""
                        if (path.startsWith("/audio/")) {
                            return serveLocalFile(audioDir, uri.lastPathSegment, true, request)
                        }
                        if (path.startsWith("/wallpaper/")) {
                            return serveLocalFile(wallpaperDir, uri.lastPathSegment, false, request)
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
            addJavascriptInterface(WisteriaBridge(), "WisteriaNative")
            loadUrl("file:///android_asset/wisteria_launcher.html")
        }

        setContentView(webView)
    }

    private fun serveLocalFile(
        dir: File,
        fileName: String?,
        isAudio: Boolean,
        request: WebResourceRequest
    ): WebResourceResponse? {
        if (fileName.isNullOrBlank() || fileName.contains("..") || fileName.contains("/")) return null
        val file = File(dir, fileName)
        if (!file.exists() || !file.isFile) return null
        return try {
            val mime = if (isAudio) guessAudioMime(file.name) else guessImageMime(file.name)
            val headers = mapOf(
                "Access-Control-Allow-Origin" to "*",
                "Accept-Ranges" to "bytes",
                "Cache-Control" to "public, max-age=31536000"
            )
            if (isAudio) {
                val rangeHeader = request.requestHeaders?.get("Range")
                    ?: request.requestHeaders?.get("range")
                if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    val totalLen = file.length()
                    val parts = rangeHeader.removePrefix("bytes=").split("-")
                    val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    val end = parts.getOrNull(1)?.toLongOrNull()
                        ?.coerceAtMost(totalLen - 1) ?: (totalLen - 1)
                    if (start in 0..end && start < totalLen) {
                        val stream = FileInputStream(file)
                        stream.skip(start)
                        return WebResourceResponse(
                            mime,
                            null,
                            206,
                            "Partial Content",
                            headers + mapOf(
                                "Content-Range" to "bytes $start-$end/$totalLen",
                                "Content-Length" to (end - start + 1).toString()
                            ),
                            stream
                        )
                    }
                }
            }
            WebResourceResponse(
                mime,
                null,
                200,
                "OK",
                headers + mapOf("Content-Length" to file.length().toString()),
                FileInputStream(file)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun guessAudioMime(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.getDefault())) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "m4a", "mp4" -> "audio/mp4"
            "aac" -> "audio/aac"
            "webm" -> "audio/webm"
            else -> "audio/*"
        }
    }

    private fun guessImageMime(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase(Locale.getDefault())) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "image/jpeg"
        }
    }

    private fun getDisplayName(uri: Uri, fallback: String): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
        } catch (_: Throwable) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: fallback
    }

    private fun handlePickedAudio(targetId: String, uri: Uri) {
        Thread {
            try {
                val displayName = getDisplayName(uri, "Custom Track")
                val rawExt = displayName.substringAfterLast('.', "").lowercase(Locale.getDefault())
                val safeExt = if (rawExt.matches(Regex("[a-z0-9]{2,5}"))) rawExt else "mp3"
                val safeId = targetId.replace(Regex("[^a-zA-Z0-9_-]"), "_")

                val mapObj = loadAudioMapObj()
                if (mapObj.has(targetId)) {
                    val oldFile = mapObj.optJSONObject(targetId)?.optString("fileName", "").orEmpty()
                    if (oldFile.isNotEmpty()) runCatching { File(audioDir, oldFile).delete() }
                }

                val outName = "${safeId}_${System.currentTimeMillis()}.$safeExt"
                val outFile = File(audioDir, outName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output, 16 * 1024) }
                } ?: return@Thread

                val url = "https://$localHost/audio/$outName"
                mapObj.put(targetId, JSONObject().apply {
                    put("url", url)
                    put("name", displayName)
                    put("fileName", outName)
                })
                saveAudioMapObj(mapObj)

                runOnUiThread {
                    if (::webView.isInitialized) {
                        webView.evaluateJavascript(
                            "if(window.WisteriaAudioPicked) window.WisteriaAudioPicked(${JSONObject.quote(targetId)}, ${JSONObject.quote(url)}, ${JSONObject.quote(displayName)});",
                            null
                        )
                    }
                }
            } catch (_: Throwable) {}
        }.start()
    }

    private fun handlePickedWallpaper(uri: Uri) {
        Thread {
            try {
                val displayName = getDisplayName(uri, "Custom Wallpaper")
                val rawExt = displayName.substringAfterLast('.', "").lowercase(Locale.getDefault())
                val safeExt = if (rawExt in listOf("jpg", "jpeg", "png", "webp", "gif")) rawExt else "jpg"

                // Remove old wallpaper file
                wallpaperDir.listFiles()?.forEach { runCatching { it.delete() } }

                val outName = "bg_${System.currentTimeMillis()}.$safeExt"
                val outFile = File(wallpaperDir, outName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output, 16 * 1024) }
                } ?: return@Thread

                val url = "https://$localHost/wallpaper/$outName"
                val obj = JSONObject().apply {
                    put("url", url)
                    put("name", displayName)
                    put("fileName", outName)
                }
                getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    .edit()
                    .putString(wallpaperPrefsKey, obj.toString())
                    .apply()

                runOnUiThread {
                    if (::webView.isInitialized) {
                        webView.evaluateJavascript(
                            "if(window.WisteriaWallpaperPicked) window.WisteriaWallpaperPicked(${JSONObject.quote(url)}, ${JSONObject.quote(displayName)});",
                            null
                        )
                    }
                }
            } catch (_: Throwable) {}
        }.start()
    }

    private fun loadAudioMapObj(): JSONObject {
        val raw = getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .getString(audioPrefsKey, "{}") ?: "{}"
        return try { JSONObject(raw) } catch (_: Throwable) { JSONObject() }
    }

    private fun saveAudioMapObj(obj: JSONObject) {
        getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .putString(audioPrefsKey, obj.toString())
            .apply()
    }

    private fun isWifiConnected(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Throwable) {
            false
        }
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
        // Explicitly swallow L3 / R3 so thumbstick clicks never trigger app launches
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL ||
            event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR
        ) {
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            val mappedAction = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> "left"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
                KeyEvent.KEYCODE_DPAD_UP -> "up"
                KeyEvent.KEYCODE_DPAD_DOWN -> "down"
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> "confirm"
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> "back"
                KeyEvent.KEYCODE_BUTTON_R1 -> "topbar"
                KeyEvent.KEYCODE_BUTTON_L1 -> "layout"
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
                KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_MENU -> "topbar"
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

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != 0 &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val deadzone = 0.45f
            val axisX = event.getAxisValue(MotionEvent.AXIS_X)
            val axisY = event.getAxisValue(MotionEvent.AXIS_Y)
            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)

            val x = if (kotlin.math.abs(hatX) > kotlin.math.abs(axisX)) hatX else axisX
            val y = if (kotlin.math.abs(hatY) > kotlin.math.abs(axisY)) hatY else axisY

            val dir = when {
                kotlin.math.abs(x) >= deadzone && kotlin.math.abs(x) >= kotlin.math.abs(y) ->
                    if (x < 0) "left" else "right"
                kotlin.math.abs(y) >= deadzone ->
                    if (y < 0) "up" else "down"
                else -> null
            }

            val now = android.os.SystemClock.uptimeMillis()
            if (dir == null) {
                lastMotionDir = null
            } else if (dir != lastMotionDir || now - lastMotionNavTime >= 210L) {
                lastMotionDir = dir
                lastMotionNavTime = now
                if (::webView.isInitialized) {
                    webView.evaluateJavascript(
                        "if(window.wisteriaNativeKey) window.wisteriaNativeKey('$dir');",
                        null
                    )
                }
                return true
            }
        }
        return super.onGenericMotionEvent(event)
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
                ) return true
                if ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) return true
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
        fun pickAudioFile(targetId: String) {
            runOnUiThread {
                try {
                    pendingAudioTargetId = targetId
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "audio/*"
                    }
                    pickAudioLauncher.launch(intent)
                } catch (_: Throwable) {
                    pendingAudioTargetId = null
                }
            }
        }

        @JavascriptInterface
        fun clearCustomAudio(targetId: String) {
            try {
                val mapObj = loadAudioMapObj()
                if (mapObj.has(targetId)) {
                    val oldFile = mapObj.optJSONObject(targetId)?.optString("fileName", "").orEmpty()
                    if (oldFile.isNotEmpty()) runCatching { File(audioDir, oldFile).delete() }
                    mapObj.remove(targetId)
                    saveAudioMapObj(mapObj)
                }
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun getCustomAudioMap(): String = loadAudioMapObj().toString()

        @JavascriptInterface
        fun pickWallpaper() {
            runOnUiThread {
                try {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                    }
                    pickWallpaperLauncher.launch(intent)
                } catch (_: Throwable) {}
            }
        }

        @JavascriptInterface
        fun clearWallpaper() {
            try {
                wallpaperDir.listFiles()?.forEach { runCatching { it.delete() } }
                getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    .edit()
                    .remove(wallpaperPrefsKey)
                    .apply()
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun getCustomWallpaper(): String {
            return getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                .getString(wallpaperPrefsKey, "{}") ?: "{}"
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
            obj.put("wifi", isWifiConnected())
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
