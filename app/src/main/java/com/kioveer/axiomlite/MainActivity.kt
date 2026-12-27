package com.kioveer.axiomlite

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private data class BrowserTab(
        val id: String,
        var title: String,
        var url: String,
        var isStartPage: Boolean,
        var sleeping: Boolean = false,
        var blockedCount: Int = 0,
        var webView: WebView? = null
    )

    private lateinit var storage: AxiomStorage
    private lateinit var webContainer: FrameLayout
    private lateinit var uiOverlay: PassThroughWebView
    private lateinit var fullscreenContainer: FrameLayout

    private val tabs = mutableListOf<BrowserTab>()
    private var activeTabId: String = "tab-1"
    private var nextTabCounter = 2
    private var defaultUserAgent: String = ""

    private var customVideoView: View? = null
    private var customVideoCallback: WebChromeClient.CustomViewCallback? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()

    private val activeDownloadIds = mutableMapOf<Long, String>()
    private val downloadPoller = object : Runnable {
        override fun run() {
            pollDownloads()
            if (activeDownloadIds.isNotEmpty()) {
                mainHandler.postDelayed(this, 650)
            }
        }
    }

    private var mediaTabId: String? = null
    private var statusBarInsetDp: Float = 28f
    private var navBarInsetDp: Float = 16f

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        storage = AxiomStorage(this)
        webContainer = findViewById(R.id.webContainer)
        uiOverlay = findViewById(R.id.uiOverlayWebView)
        fullscreenContainer = findViewById(R.id.fullscreenVideoContainer)

        defaultUserAgent = WebSettings.getDefaultUserAgent(this)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootContainer)) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val density = resources.displayMetrics.density
            statusBarInsetDp = sys.top / density
            navBarInsetDp = sys.bottom / density
            pushInsetsToUi()
            insets
        }

        setupOverlayUi()

        val initialTab = BrowserTab(
            id = "tab-1",
            title = "Новая вкладка",
            url = "axiom://newtab",
            isStartPage = true
        )
        tabs.add(initialTab)
        activeTabId = initialTab.id

        handleIncomingIntent(intent)
        setupBackNavigation()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (data.startsWith("http://") || data.startsWith("https://")) {
            mainHandler.postDelayed({ loadUrlInActiveTab(data) }, 250)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupOverlayUi() {
        uiOverlay.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        uiOverlay.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        uiOverlay.addJavascriptInterface(AxiomBridge(), "AxiomBridge")
        uiOverlay.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pushInsetsToUi()
                pushStateToUi()
            }
        }
        uiOverlay.loadUrl("file:///android_asset/ui/index.html")
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customVideoView != null) {
                    hideFullscreenVideo()
                    return
                }
                uiOverlay.evaluateJavascript("window.__axiomHandleBack ? window.__axiomHandleBack() : false") { result ->
                    val handledByUi = result?.replace("\"", "")?.trim() == "true"
                    if (!handledByUi) {
                        val active = getActiveTab()
                        val wv = active?.webView
                        if (active != null && !active.isStartPage && wv != null && wv.canGoBack()) {
                            wv.goBack()
                        } else if (active != null && !active.isStartPage) {
                            active.isStartPage = true
                            active.title = "Новая вкладка"
                            active.url = "axiom://newtab"
                            wv?.visibility = View.GONE
                            pushStateToUi()
                        } else {
                            finish()
                        }
                    }
                }
            }
        })
    }

    private fun getActiveTab(): BrowserTab? = tabs.find { it.id == activeTabId } ?: tabs.firstOrNull()

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(tab: BrowserTab): WebView {
        tab.webView?.let { return it }

        val wv = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#06080E"))
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                userAgentString = AxiomAdBlocker.resolveUserAgent(storage.userAgentMode, defaultUserAgent)
            }
        }

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        // Minimal isolated bridge strictly for MediaSession updates
        wv.addJavascriptInterface(object {
            @JavascriptInterface
            fun onMediaUpdate(json: String) {
                mainHandler.post {
                    mediaTabId = tab.id
                    evalUi("window.__axiomOnMedia && window.__axiomOnMedia(${JSONObject.quote(json)})")
                }
            }
        }, "AxiomBridge")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                if (storage.adBlockEnabled && request != null && AxiomAdBlocker.shouldBlock(request.url)) {
                    tab.blockedCount++
                    storage.blockedCount++
                    mainHandler.post { pushBlockedCount() }
                    return AxiomAdBlocker.emptyResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: ""
                if (scheme == "http" || scheme == "https") {
                    if (storage.hideReferer || storage.dntEnabled) {
                        val headers = mutableMapOf<String, String>()
                        if (storage.dntEnabled) headers["DNT"] = "1"
                        if (storage.gpcEnabled) headers["Sec-GPC"] = "1"
                        if (storage.hideReferer) headers["Referrer-Policy"] = "no-referrer"
                        view?.loadUrl(uri.toString(), headers)
                        return true
                    }
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank()) {
                    tab.url = url
                    tab.isStartPage = false
                }
                view?.evaluateJavascript(AxiomMediaHook.getHookScript(), null)
                view?.evaluateJavascript(AxiomAdBlocker.privacyJs(storage.gpcEnabled, storage.dntEnabled), null)
                pushStateToUi()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) {
                    tab.url = url
                    tab.title = view?.title?.takeIf { it.isNotBlank() } ?: url
                    storage.addHistory(tab.title, url)
                }
                if (storage.adBlockEnabled) {
                    view?.evaluateJavascript(AxiomAdBlocker.cosmeticHidingJs(), null)
                }
                view?.evaluateJavascript(AxiomMediaHook.getHookScript(), null)
                pushStateToUi()
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank() && !tab.isStartPage) {
                    tab.title = title
                    pushStateToUi()
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customVideoView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customVideoView = view
                customVideoCallback = callback
                fullscreenContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                fullscreenContainer.visibility = View.VISIBLE
                uiOverlay.visibility = View.GONE
            }

            override fun onHideCustomView() {
                hideFullscreenVideo()
            }
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            enqueueDownload(url, userAgent, contentDisposition, mimetype)
        }

        tab.webView = wv
        webContainer.addView(wv)
        return wv
    }

    private fun hideFullscreenVideo() {
        val v = customVideoView ?: return
        fullscreenContainer.removeView(v)
        fullscreenContainer.visibility = View.GONE
        uiOverlay.visibility = View.VISIBLE
        customVideoView = null
        customVideoCallback?.onCustomViewHidden()
        customVideoCallback = null
    }

    private fun enqueueDownload(url: String, userAgent: String, contentDisposition: String, mimetype: String) {
        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription("Axiom Lite")
                addRequestHeader("User-Agent", userAgent)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(request)
            activeDownloadIds[id] = fileName
            notifyDownloadUpdate(id, fileName, 5, "Загрузка…")
            mainHandler.removeCallbacks(downloadPoller)
            mainHandler.postDelayed(downloadPoller, 500)
        } catch (e: Exception) {
            evalUi("window.__axiomToast && window.__axiomToast(${JSONObject.quote("Не удалось начать загрузку")})")
        }
    }

    private fun pollDownloads() {
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val doneIds = mutableListOf<Long>()
        activeDownloadIds.forEach { (id, name) ->
            var cursor: Cursor? = null
            try {
                cursor = dm.query(DownloadManager.Query().setFilterById(id))
                if (cursor != null && cursor.moveToFirst()) {
                    val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    val progress = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 25
                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            notifyDownloadUpdate(id, name, 100, "Завершено")
                            doneIds.add(id)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            notifyDownloadUpdate(id, name, 0, "Ошибка")
                            doneIds.add(id)
                        }
                        else -> notifyDownloadUpdate(id, name, progress, "Загрузка…")
                    }
                }
            } catch (_: Exception) {
                doneIds.add(id)
            } finally {
                cursor?.close()
            }
        }
        doneIds.forEach { activeDownloadIds.remove(it) }
    }

    private fun notifyDownloadUpdate(id: Long, name: String, progress: Int, status: String) {
        val obj = JSONObject()
            .put("id", id.toString())
            .put("name", name)
            .put("progress", progress)
            .put("status", status)
        evalUi("window.__axiomOnDownload && window.__axiomOnDownload(${JSONObject.quote(obj.toString())})")
    }

    private fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return when (storage.searchEngine) {
            "Google" -> "https://www.google.com/search?q=$encoded"
            "Яндекс" -> "https://yandex.ru/search/?text=$encoded"
            "Brave" -> "https://search.brave.com/search?q=$encoded"
            "Bing" -> "https://www.bing.com/search?q=$encoded"
            else -> "https://duckduckgo.com/?q=$encoded"
        }
    }

    private fun normalizeInputToUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed == "axiom://newtab") return "axiom://newtab"
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (trimmed.contains('.') && !trimmed.contains(' ')) return "https://$trimmed"
        return buildSearchUrl(trimmed)
    }

    private fun loadUrlInActiveTab(rawInput: String) {
        val tab = getActiveTab() ?: return
        val resolved = normalizeInputToUrl(rawInput)
        tab.sleeping = false
        if (resolved == "axiom://newtab") {
            tab.isStartPage = true
            tab.title = "Новая вкладка"
            tab.url = "axiom://newtab"
            tab.webView?.visibility = View.GONE
            pushStateToUi()
            return
        }
        val wv = ensureWebView(tab)
        tab.isStartPage = false
        tab.url = resolved
        showOnlyActiveWebView()
        val headers = mutableMapOf<String, String>()
        if (storage.dntEnabled) headers["DNT"] = "1"
        if (storage.gpcEnabled) headers["Sec-GPC"] = "1"
        if (storage.hideReferer) headers["Referrer-Policy"] = "no-referrer"
        wv.loadUrl(resolved, headers)
        pushStateToUi()
    }

    private fun showOnlyActiveWebView() {
        val active = getActiveTab()
        tabs.forEach { t ->
            val visible = active != null && t.id == active.id && !t.isStartPage
            t.webView?.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) {
                t.webView?.onResume()
                t.sleeping = false
            }
        }
    }

    private fun applyUserAgentToAllTabs() {
        tabs.forEach { t ->
            t.webView?.settings?.userAgentString =
                AxiomAdBlocker.resolveUserAgent(storage.userAgentMode, defaultUserAgent)
        }
    }

    private fun pushInsetsToUi() {
        val obj = JSONObject()
            .put("top", statusBarInsetDp)
            .put("bottom", navBarInsetDp)
        evalUi("window.__axiomOnInsets && window.__axiomOnInsets(${JSONObject.quote(obj.toString())})")
    }

    private fun pushBlockedCount() {
        evalUi("window.__axiomOnBlocked && window.__axiomOnBlocked(${storage.blockedCount})")
    }

    private fun pushStateToUi() {
        val active = getActiveTab()
        val tabsArr = JSONArray()
        tabs.forEach { t ->
            tabsArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("url", t.url)
                    .put("isStartPage", t.isStartPage)
                    .put("sleeping", t.sleeping)
                    .put("canGoBack", t.webView?.canGoBack() ?: false)
                    .put("canGoForward", t.webView?.canGoForward() ?: false)
                    .put("hasMedia", mediaTabId == t.id)
            )
        }
        val stateObj = JSONObject()
            .put("activeTabId", active?.id ?: "")
            .put("tabs", tabsArr)
            .put("settings", storage.toSettingsJson())
            .put("bookmarks", JSONArray(storage.getBookmarksJson()))
            .put("history", JSONArray(storage.getHistoryJson()))

        evalUi("window.__axiomOnState && window.__axiomOnState(${JSONObject.quote(stateObj.toString())})")
    }

    private fun evalUi(script: String) {
        mainHandler.post { uiOverlay.evaluateJavascript(script, null) }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(downloadPoller)
        bgExecutor.shutdownNow()
        tabs.forEach { it.webView?.destroy() }
        super.onDestroy()
    }

    inner class AxiomBridge {
        @JavascriptInterface
        fun requestState() {
            mainHandler.post {
                pushInsetsToUi()
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun setModalOpen(open: Boolean) {
            uiOverlay.modalOpen = open
        }

        @JavascriptInterface
        fun setInteractiveRects(json: String) {
            try {
                val arr = JSONArray(json)
                val list = mutableListOf<RectF>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        RectF(
                            o.optDouble("left", 0.0).toFloat(),
                            o.optDouble("top", 0.0).toFloat(),
                            o.optDouble("right", 0.0).toFloat(),
                            o.optDouble("bottom", 0.0).toFloat()
                        )
                    )
                }
                uiOverlay.updateInteractiveRects(list)
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun navigate(input: String) {
            mainHandler.post { loadUrlInActiveTab(input) }
        }

        @JavascriptInterface
        fun goBack() {
            mainHandler.post {
                val tab = getActiveTab() ?: return@post
                if (!tab.isStartPage && tab.webView?.canGoBack() == true) {
                    tab.webView?.goBack()
                } else {
                    tab.isStartPage = true
                    tab.title = "Новая вкладка"
                    tab.url = "axiom://newtab"
                    tab.webView?.visibility = View.GONE
                    pushStateToUi()
                }
            }
        }

        @JavascriptInterface
        fun goForward() {
            mainHandler.post {
                val tab = getActiveTab() ?: return@post
                if (tab.webView?.canGoForward() == true) {
                    tab.isStartPage = false
                    showOnlyActiveWebView()
                    tab.webView?.goForward()
                }
            }
        }

        @JavascriptInterface
        fun reload() {
            mainHandler.post {
                getActiveTab()?.webView?.reload()
            }
        }

        @JavascriptInterface
        fun newTab(url: String) {
            mainHandler.post {
                val t = BrowserTab(
                    id = "tab-${nextTabCounter++}",
                    title = "Новая вкладка",
                    url = "axiom://newtab",
                    isStartPage = true
                )
                tabs.add(t)
                activeTabId = t.id
                showOnlyActiveWebView()
                if (url.isNotBlank() && url != "axiom://newtab") {
                    loadUrlInActiveTab(url)
                } else {
                    pushStateToUi()
                }
            }
        }

        @JavascriptInterface
        fun switchTab(id: String) {
            mainHandler.post {
                val target = tabs.find { it.id == id } ?: return@post
                activeTabId = target.id
                target.sleeping = false
                showOnlyActiveWebView()
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun closeTab(id: String) {
            mainHandler.post {
                if (tabs.size <= 1) {
                    val only = tabs[0]
                    only.isStartPage = true
                    only.title = "Новая вкладка"
                    only.url = "axiom://newtab"
                    only.webView?.stopLoading()
                    only.webView?.visibility = View.GONE
                    pushStateToUi()
                    return@post
                }
                val idx = tabs.indexOfFirst { it.id == id }
                if (idx == -1) return@post
                val removed = tabs.removeAt(idx)
                removed.webView?.let { wv ->
                    webContainer.removeView(wv)
                    wv.destroy()
                }
                if (mediaTabId == id) mediaTabId = null
                if (activeTabId == id) {
                    activeTabId = tabs[(idx - 1).coerceAtLeast(0)].id
                }
                showOnlyActiveWebView()
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun closeOtherTabs() {
            mainHandler.post {
                val keep = getActiveTab() ?: return@post
                val toRemove = tabs.filter { it.id != keep.id }
                toRemove.forEach { t ->
                    t.webView?.let { wv ->
                        webContainer.removeView(wv)
                        wv.destroy()
                    }
                    if (mediaTabId == t.id) mediaTabId = null
                }
                tabs.clear()
                tabs.add(keep)
                activeTabId = keep.id
                showOnlyActiveWebView()
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun sleepBackgroundTabs() {
            mainHandler.post {
                tabs.forEach { t ->
                    if (t.id != activeTabId && !t.isStartPage && t.id != mediaTabId) {
                        t.sleeping = true
                        t.webView?.onPause()
                    }
                }
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun jumpToMediaTab() {
            mainHandler.post {
                val targetId = mediaTabId ?: return@post
                val target = tabs.find { it.id == targetId } ?: return@post
                activeTabId = target.id
                target.sleeping = false
                showOnlyActiveWebView()
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun mediaControl(action: String, seekSec: Double) {
            mainHandler.post {
                val target = tabs.find { it.id == mediaTabId } ?: getActiveTab()
                target?.webView?.evaluateJavascript(AxiomMediaHook.buildControlJs(action, seekSec), null)
            }
        }

        @JavascriptInterface
        fun updateSetting(key: String, value: String) {
            mainHandler.post {
                when (key) {
                    "themeId" -> { storage.themeId = value; storage.customAccent = "" }
                    "customAccent" -> storage.customAccent = value
                    "searchEngine" -> storage.searchEngine = value
                    "adBlockEnabled" -> storage.adBlockEnabled = value.toBoolean()
                    "gpc" -> storage.gpcEnabled = value.toBoolean()
                    "dnt" -> storage.dntEnabled = value.toBoolean()
                    "hideReferer" -> storage.hideReferer = value.toBoolean()
                    "userAgent" -> { storage.userAgentMode = value; applyUserAgentToAllTabs() }
                    "geminiApiKey" -> storage.geminiApiKey = value
                    "geminiModel" -> storage.geminiModel = value
                }
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun addBookmark(title: String, url: String) {
            mainHandler.post {
                if (url.isBlank() || url.startsWith("axiom://")) return@post
                val arr = try { JSONArray(storage.getBookmarksJson()) } catch (_: Exception) { JSONArray() }
                arr.put(JSONObject().put("title", title.ifBlank { url }).put("url", url))
                storage.setBookmarksJson(arr.toString())
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun clearHistory() {
            mainHandler.post {
                storage.clearHistory()
                pushStateToUi()
            }
        }

        @JavascriptInterface
        fun runGeminiPrompt(prompt: String) {
            val key = storage.geminiApiKey
            val model = storage.geminiModel
            bgExecutor.execute {
                val res = GeminiClient.runPrompt(prompt, key, model)
                val out = JSONObject()
                    .put("prompt", prompt)
                    .put("reply", res.reply)
                    .put("actions", res.actions)
                    .put("offline", res.usedOfflineFallback)
                evalUi("window.__axiomOnAgentResponse && window.__axiomOnAgentResponse(${JSONObject.quote(out.toString())})")
            }
        }
    }
}
