package com.liquid.launcher

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.webkit.*
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var widgetContainer: FrameLayout
    private lateinit var widgetHost: LauncherWidgetHost
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(2)
    private val iconCache = ConcurrentHashMap<String, ByteArray>()
    private var editingWidgets = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        widgetContainer = FrameLayout(this)
        widgetHost = LauncherWidgetHost(this)

        // 1. LAPISAN BAWAH: Compose Liquid Glass Effect (Mensimulasikan Kyant0)
        val composeBg = ComposeView(this).apply {
            setContent {
                Box(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
                    // Panel kaca cair di bagian bawah (Dock)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 24.dp, start = 16.dp, end = 16.dp)
                            .background(
                                color = Color.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(32.dp)
                            )
                    )
                }
            }
        }

        // Terapkan RenderEffect (Blur & Liquid) jika Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            composeBg.setRenderEffect(
                RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.MIRROR)
            )
        }

        // 2. LAPISAN WEBVIEW: UI Launcher
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
            setBackgroundColor(0x00000000) // Transparan agar Compose terlihat
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(v: WebView?, req: WebResourceRequest?): WebResourceResponse? {
                    val url = req?.url?.toString() ?: return null
                    if (url.startsWith("https://launcher.local/icon/")) {
                        val pkg = url.substringAfter("/icon/")
                        iconCache[pkg]?.let {
                            return WebResourceResponse("image/png", null, ByteArrayInputStream(it))
                        }
                    }
                    return null
                }
            }
            addJavascriptInterface(Bridge(), "AndroidBridge")
            setOnTouchListener { _, ev ->
                if (!editingWidgets) routeToWidget(ev) else false
            }
        }

        // Susun Lapisan: Widget (Bawah) -> Compose Kaca (Tengah) -> WebView (Atas)
        root.addView(widgetContainer, FrameLayout.LayoutParams(-1, -1))
        root.addView(composeBg, FrameLayout.LayoutParams(-1, -1)) 
        root.addView(webView, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        widgetHost.attachTo(widgetContainer)
        webView.loadUrl("file:///android_asset/index.html")

        executor.execute { preloadIcons() }
    }

    private fun routeToWidget(ev: MotionEvent): Boolean {
        for (w in widgetHost.touchTargets()) {
            if (ev.x >= w.left && ev.x <= w.right && ev.y >= w.top && ev.y <= w.bottom) {
                val local = MotionEvent.obtain(ev)
                local.setLocation(ev.x - w.left, ev.y - w.top)
                val handled = w.dispatchTouchEvent(local)
                local.recycle()
                return handled
            }
        }
        return false
    }

    private fun preloadIcons() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val ris = if (Build.VERSION.SDK_INT >= 33)
            pm.queryIntentActivities(intent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)

        for (ri in ris) {
            val pkg = ri.activityInfo.packageName
            if (iconCache.containsKey(pkg)) continue
            try {
                iconCache[pkg] = IconPackHelper.drawableToPng(ri.loadIcon(pm), 144)
            } catch (_: Exception) {}
        }
        mainHandler.post { webView.evaluateJavascript("window.onIconsReady && window.onIconsReady()", null) }
    }

    inner class Bridge {
        @JavascriptInterface fun getApps(): String {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val ris = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(intent, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
            else @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
            val arr = JSONArray()
            for (ri in ris) {
                arr.put(JSONObject().apply {
                    put("pkg", ri.activityInfo.packageName)
                    put("label", ri.loadLabel(pm).toString())
                })
            }
            return arr.toString()
        }

        @JavascriptInterface fun launchApp(pkg: String): Boolean = try {
            val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i); true
        } catch (_: Exception) { false }

        @JavascriptInterface fun openAppInfo(pkg: String) {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        @JavascriptInterface fun uninstallApp(pkg: String) {
            startActivity(Intent(Intent.ACTION_DELETE).setData(Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        @JavascriptInterface fun shareApp(pkg: String) {
            val text = "https://play.google.com/store/apps/details?id=$pkg"
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
            }, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        @JavascriptInterface fun saveSettings(json: String) = getSharedPreferences("launcher", MODE_PRIVATE).edit().putString("settings", json).apply()
        @JavascriptInterface fun loadSettings(): String = getSharedPreferences("launcher", MODE_PRIVATE).getString("settings", "{}") ?: "{}"
        @JavascriptInterface fun saveLayout(json: String) = getSharedPreferences("launcher", MODE_PRIVATE).edit().putString("layout", json).apply()
        @JavascriptInterface fun loadLayout(): String = getSharedPreferences("launcher", MODE_PRIVATE).getString("layout", "{}") ?: "{}"

        @JavascriptInterface fun pickWidget() {
            mainHandler.post {
                val id = widgetHost.host.allocateAppWidgetId()
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply { putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }
                startActivityForResult(intent, 100)
            }
        }

        @JavascriptInterface fun positionWidget(id: Int, x: Int, y: Int, w: Int, h: Int) {
            mainHandler.post { widgetHost.setBounds(id, x, y, w, h) }
        }

        @JavascriptInterface fun setEditMode(active: Boolean) { editingWidgets = active }
        @JavascriptInterface fun getDensity(): Float = resources.displayMetrics.density
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK) {
            val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
            if (id != -1) {
                val awm = AppWidgetManager.getInstance(this)
                widgetHost.createAndAdd(id, awm.getAppWidgetInfo(id) ?: return)
                mainHandler.postDelayed({ webView.evaluateJavascript("window.onWidgetAdded && window.onWidgetAdded($id)", null) }, 300)
            }
        }
    }

    override fun onResume() { super.onResume(); widgetHost.host.startListening() }
    override fun onPause() { super.onPause(); widgetHost.host.stopListening() }
}
