package com.sam.wisteria

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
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
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val prefsName = "wisteria_launcher_prefs"
    private val audioPrefsKey = "custom_audio_map_json"
    private val iconPrefsKey = "custom_icon_map_json"
    private val wallpaperPrefsKey = "custom_wallpaper_json"
    private val localHost = "wisteria.local"
    private var pendingAudioTargetId: String? = null
    private var pendingIconTargetId: String? = null
    private var lastMotionNavTime: Long = 0L
    private var lastMotionDir: String? = null
    private var lastLaunchedPkg: String? = null
    private var lastLaunchedName: String? = null

    private val audioDir: File
        get() = File(filesDir, "custom_audio").apply { if (!exists()) mkdirs() }
    private val iconDir: File
        get() = File(filesDir, "custom_icons").apply { if (!exists()) mkdirs() }
    private val wallpaperDir: File
        get() = File(filesDir, "custom_wallpaper").apply { if (!exists()) mkdirs() }
    private val appIconCacheDir: File
        get() = File(cacheDir, "app_icons").apply { if (!exists()) mkdirs() }

    private val pickAudioLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val targetId = pendingAudioTargetId ?: return@registerForActivityResult
            pendingAudioTargetId = null
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val uri = result.data?.data ?: return@registerForActivityResult
            handlePickedAudio(targetId, uri)
        }

    private val pickIconLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val targetId = pendingIconTargetId ?: return@registerForActivityResult
            pendingIconTargetId = null
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val uri = result.data?.data ?: return@registerForActivityResult
            handlePickedIcon(targetId, uri)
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
                        return when {
                            path.startsWith("/audio/") -> serveLocalFile(audioDir, uri.lastPathSegment, true, request)
                            path.startsWith("/wallpaper/") -> serveLocalFile(wallpaperDir, uri.lastPathSegment, false, request)
                            path.startsWith("/icon/") -> serveLocalFile(iconDir, uri.lastPathSegment, false, request)
                            path.startsWith("/appicon/") -> serveNativeAppIcon(uri.lastPathSegment)
                            else -> super.shouldInterceptRequest(view, request)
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

    private fun serveNativeAppIcon(pkgRaw: String?): WebResourceResponse? {
        val pkg = pkgRaw?.takeIf { it.isNotBlank() && !it.contains("/") && !it.contains("..") } ?: return null
        return try {
            val cached = File(appIconCacheDir, "$pkg.png")
            if (!cached.exists()) {
                val drawable = packageManager.getApplicationIcon(pkg)
                val bmp = drawableToBitmap(drawable, 192)
                FileOutputStream(cached).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
                }
                bmp.recycle()
            }
            WebResourceResponse(
                "image/png",
                null,
                200,
                "OK",
                mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "public, max-age=604800"),
                FileInputStream(cached)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, size: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, size, size, true)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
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
                            mime, null, 206, "Partial Content",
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
                mime, null, 200, "OK",
                headers + mapOf("Content-Length" to file.length().toString()),
                FileInputStream(file)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun guessAudioMime(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.getDefault())) {
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "ogg", "opus" -> "audio/ogg"
        "m4a", "mp4" -> "audio/mp4"
        "aac" -> "audio/aac"
        "webm" -> "audio/webm"
        else -> "audio/*"
    }

    private fun guessImageMime(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.getDefault())) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }

    private fun getDisplayName(uri: Uri, fallback: String): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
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
                val mapObj = loadJsonPrefs(audioPrefsKey)
                mapObj.optJSONObject(targetId)?.optString("fileName", "")?.takeIf { it.isNotEmpty() }?.let {
                    runCatching { File(audioDir, it).delete() }
                }
                val outName = "${safeId}_${System.currentTimeMillis()}.$safeExt"
                val outFile = File(audioDir, outName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output, 16 * 1024) }
                } ?: return@Thread
                val url = "https://$localHost/audio/$outName"
                mapObj.put(targetId, JSONObject().put("url", url).put("name", displayName).put("fileName", outName))
                saveJsonPrefs(audioPrefsKey, mapObj)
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

    private fun handlePickedIcon(targetId: String, uri: Uri) {
        Thread {
            try {
                val displayName = getDisplayName(uri, "Custom Icon")
                val rawExt = displayName.substringAfterLast('.', "").lowercase(Locale.getDefault())
                val safeExt = if (rawExt in listOf("jpg", "jpeg", "png", "webp", "gif")) rawExt else "png"
                val safeId = targetId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val mapObj = loadJsonPrefs(iconPrefsKey)
                mapObj.optJSONObject(targetId)?.optString("fileName", "")?.takeIf { it.isNotEmpty() }?.let {
                    runCatching { File(iconDir, it).delete() }
                }
                val outName = "${safeId}_${System.currentTimeMillis()}.$safeExt"
                val outFile = File(iconDir, outName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output, 16 * 1024) }
                } ?: return@Thread
                val url = "https://$localHost/icon/$outName"
                mapObj.put(targetId, JSONObject().put("url", url).put("name", displayName).put("fileName", outName))
                saveJsonPrefs(iconPrefsKey, mapObj)
                runOnUiThread {
                    if (::webView.isInitialized) {
                        webView.evaluateJavascript(
                            "if(window.ShireIconPicked) window.ShireIconPicked(${JSONObject.quote(targetId)}, ${JSONObject.quote(url)}, ${JSONObject.quote(displayName)});",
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
                wallpaperDir.listFiles()?.forEach { runCatching { it.delete() } }
                val outName = "bg_${System.currentTimeMillis()}.$safeExt"
                val outFile = File(wallpaperDir, outName)
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output, 16 * 1024) }
                } ?: return@Thread
                val url = "https://$localHost/wallpaper/$outName"
                saveJsonPrefs(wallpaperPrefsKey, JSONObject().put("url", url).put("name", displayName).put("fileName", outName))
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

    private fun loadJsonPrefs(key: String): JSONObject {
        val raw = getSharedPreferences(prefsName, Context.MODE_PRIVATE).getString(key, "{}") ?: "{}"
        return try { JSONObject(raw) } catch (_: Throwable) { JSONObject() }
    }

    private fun saveJsonPrefs(key: String, obj: JSONObject) {
        getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putString(key, obj.toString()).apply()
    }

    private fun isWifiConnected(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    } catch (_: Throwable) { false }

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
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun requestHighRefreshRate() {
        try {
            val disp: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
            val best = disp?.supportedModes?.maxByOrNull { it.refreshRate }
            if (best != null && best.refreshRate >= 90f) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
            }
        } catch (_: Throwable) {}
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Strictly swallow L3 / R3 so thumbstick clicks never trigger actions
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL ||
            event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR
        ) return true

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
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> "menu"
                KeyEvent.KEYCODE_BUTTON_Y -> "info"
                KeyEvent.KEYCODE_BUTTON_X -> "close_app"
                KeyEvent.KEYCODE_BUTTON_SELECT -> "topbar"
                else -> null
            }
            if (mappedAction != null && ::webView.isInitialized) {
                webView.evaluateJavascript("if(window.wisteriaNativeKey) window.wisteriaNativeKey('$mappedAction');", null)
                return true
            }
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) != 0 && event.action == MotionEvent.ACTION_MOVE) {
            val dz = 0.45f
            val ax = event.getAxisValue(MotionEvent.AXIS_X)
            val ay = event.getAxisValue(MotionEvent.AXIS_Y)
            val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val x = if (abs(hx) > abs(ax)) hx else ax
            val y = if (abs(hy) > abs(ay)) hy else ay
            val dir = when {
                abs(x) >= dz && abs(x) >= abs(y) -> if (x < 0) "left" else "right"
                abs(y) >= dz -> if (y < 0) "up" else "down"
                else -> null
            }
            val now = SystemClock.uptimeMillis()
            if (dir == null) {
                lastMotionDir = null
            } else if (dir != lastMotionDir || now - lastMotionNavTime >= 210L) {
                lastMotionDir = dir
                lastMotionNavTime = now
                if (::webView.isInitialized) {
                    webView.evaluateJavascript("if(window.wisteriaNativeKey) window.wisteriaNativeKey('$dir');", null)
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ai.category == ApplicationInfo.CATEGORY_GAME) return true
                if ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) return true
            }
            val hay = "$label $pkg".lowercase(Locale.getDefault())
            return knownGameKeywords.any { hay.contains(it) }
        }

        @JavascriptInterface
        fun getInstalledApps(): String = try {
            val pm = packageManager
            val resolved = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val seen = HashSet<String>()
            val list = mutableListOf<Triple<String, String, Boolean>>()
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == packageName || !seen.add(pkg)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isNotEmpty()) list.add(Triple(label, pkg, isAppGame(ri.activityInfo?.applicationInfo, label, pkg)))
            }
            list.sortBy { it.first.lowercase(Locale.getDefault()) }
            val arr = JSONArray()
            for ((name, pkg, isGame) in list) {
                arr.put(JSONObject().put("name", name).put("packageName", pkg).put("isGame", isGame))
            }
            arr.toString()
        } catch (_: Throwable) { "[]" }

        @JavascriptInterface
        fun pickAudioFile(targetId: String) = runOnUiThread {
            try {
                pendingAudioTargetId = targetId
                pickAudioLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"))
            } catch (_: Throwable) { pendingAudioTargetId = null }
        }

        @JavascriptInterface
        fun clearCustomAudio(targetId: String) {
            try {
                val m = loadJsonPrefs(audioPrefsKey)
                m.optJSONObject(targetId)?.optString("fileName", "")?.takeIf { it.isNotEmpty() }?.let { runCatching { File(audioDir, it).delete() } }
                m.remove(targetId); saveJsonPrefs(audioPrefsKey, m)
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun getCustomAudioMap(): String = loadJsonPrefs(audioPrefsKey).toString()

        @JavascriptInterface
        fun pickIconFile(targetId: String) = runOnUiThread {
            try {
                pendingIconTargetId = targetId
                pickIconLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"))
            } catch (_: Throwable) { pendingIconTargetId = null }
        }

        @JavascriptInterface
        fun clearCustomIcon(targetId: String) {
            try {
                val m = loadJsonPrefs(iconPrefsKey)
                m.optJSONObject(targetId)?.optString("fileName", "")?.takeIf { it.isNotEmpty() }?.let { runCatching { File(iconDir, it).delete() } }
                m.remove(targetId); saveJsonPrefs(iconPrefsKey, m)
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun getCustomIconMap(): String = loadJsonPrefs(iconPrefsKey).toString()

        @JavascriptInterface
        fun pickWallpaper() = runOnUiThread {
            try {
                pickWallpaperLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"))
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun clearWallpaper() {
            try {
                wallpaperDir.listFiles()?.forEach { runCatching { it.delete() } }
                getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().remove(wallpaperPrefsKey).apply()
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun getCustomWallpaper(): String = loadJsonPrefs(wallpaperPrefsKey).toString()

        @JavascriptInterface
        fun launchApp(targetPackage: String, extraUri: String): String {
            val result = JSONObject()
            if (targetPackage.isBlank()) return result.put("ok", false).put("message", "No app mapped").toString()
            if (extraUri.isNotBlank()) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(extraUri)).setPackage(targetPackage)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    lastLaunchedPkg = targetPackage
                    lastLaunchedName = resolveAppName(targetPackage)
                    return result.put("ok", true).put("mode", "uri").toString()
                } catch (_: Throwable) {}
            }
            return try {
                val i = packageManager.getLaunchIntentForPackage(targetPackage)
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(i)
                    lastLaunchedPkg = targetPackage
                    lastLaunchedName = resolveAppName(targetPackage)
                    result.put("ok", true).put("mode", "package").toString()
                } else result.put("ok", false).put("message", "App not found").toString()
            } catch (e: Throwable) {
                result.put("ok", false).put("message", e.message ?: "Launch failed").toString()
            }
        }

        private fun resolveAppName(pkg: String): String = try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Throwable) { pkg }

        @JavascriptInterface
        fun getLastLaunchedApp(): String {
            val o = JSONObject()
            o.put("packageName", lastLaunchedPkg ?: "")
            o.put("name", lastLaunchedName ?: "")
            return o.toString()
        }

        @JavascriptInterface
        fun closeApp(pkg: String): String {
            val target = pkg.ifBlank { lastLaunchedPkg ?: "" }
            val res = JSONObject()
            if (target.isBlank()) return res.put("ok", false).put("message", "No recent app running").toString()
            return try {
                val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.killBackgroundProcesses(target)
                if (target == lastLaunchedPkg) { lastLaunchedPkg = null; lastLaunchedName = null }
                res.put("ok", true).put("message", "Closed background process").toString()
            } catch (e: Throwable) {
                res.put("ok", false).put("message", e.message ?: "Could not close").toString()
            }
        }

        @JavascriptInterface
        fun openAppInfo(pkg: String) {
            if (pkg.isBlank()) return
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {}
        }

        @JavascriptInterface
        fun openSystemSettings() {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
                val chg = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                obj.put("battery", if (level >= 0 && scale > 0) (level * 100) / scale else 80)
                obj.put("charging", chg)
            } catch (_: Throwable) {
                obj.put("battery", 80); obj.put("charging", false)
            }
            obj.put("wifi", isWifiConnected())
            obj.put("clock", SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()))
            return obj.toString()
        }

        @JavascriptInterface
        fun loadPrefs(): String = getSharedPreferences(prefsName, Context.MODE_PRIVATE).getString("state_json", "") ?: ""

        @JavascriptInterface
        fun savePrefs(json: String) {
            getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putString("state_json", json).apply()
        }
    }
}
