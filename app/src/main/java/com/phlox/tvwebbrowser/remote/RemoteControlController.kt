package com.phlox.tvwebbrowser.remote

import android.app.Activity
import android.content.Context
import android.view.KeyEvent
import com.phlox.tvwebbrowser.Config
import com.phlox.tvwebbrowser.browser.BrowserController
import com.phlox.tvwebbrowser.browser.UrlInputResolver
import com.phlox.tvwebbrowser.webengine.SiteView
import com.phlox.tvwebbrowser.webengine.pageZoom
import com.phlox.tvwebbrowser.webengine.siteView
import com.phlox.tvwebbrowser.webengine.virtualCursor
import com.phlox.tvwebbrowser.widgets.cursor.PointerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Owns the lifecycle of [RemoteControlServer] inside [TvShell] and routes incoming
 * phone commands to [BrowserController], the active [VirtualCursorSupport], and the WebView.
 */
class RemoteControlController(
    private val activity: Activity,
    private val config: Config,
    private val controller: BrowserController,
    private val scope: CoroutineScope,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun toggleBar()
        fun hideBar()
        fun openHome()
        fun showToast(message: String)
        fun onNavigateBack()
    }

    val settings = RemoteControlSettings(activity.applicationContext, config.prefs)

    private var server: RemoteControlServer? = null
    private var clientCountJob: Job? = null

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _port = MutableStateFlow(0)
    val port: StateFlow<Int> = _port

    private val _clientCount = MutableStateFlow(0)
    val clientCount: StateFlow<Int> = _clientCount

    private var lastZoomPercent = 100

    init {
        scope.launch {
            controller.currentTabState.collect {
                pushState()
            }
        }
    }

    private val serverHost = object : RemoteControlServer.Host {
        override fun asset(path: String): RemoteControlServer.Asset? {
            val safe = when (path) {
                "/", "/index.html" -> "pages/remote/index.html" to "text/html; charset=utf-8"
                "/remote.css" -> "pages/remote/remote.css" to "text/css; charset=utf-8"
                "/remote.js" -> "pages/remote/remote.js" to "application/javascript; charset=utf-8"
                else -> return null
            }
            return try {
                val bytes = activity.assets.open(safe.first).use { it.readBytes() }
                RemoteControlServer.Asset(bytes, safe.second)
            } catch (_: Exception) {
                null
            }
        }

        override fun currentState(): RemoteState = buildState()

        override fun onCommand(command: RemoteCommand, reply: (String) -> Unit) {
            handleCommand(command, reply)
        }
    }

    fun startIfEnabled() {
        if (settings.enabled) start()
    }

    fun start(): Int {
        server?.let {
            if (it.port > 0) return it.port
        }
        val srv = RemoteControlServer(settings.token, serverHost, Dispatchers.Main)
        val boundPort = srv.start(settings.port)
        if (boundPort > 0) {
            settings.port = boundPort
            server = srv
            _port.value = boundPort
            _running.value = true
            clientCountJob?.cancel()
            clientCountJob = scope.launch {
                srv.clientCount.collect { _clientCount.value = it }
            }
        }
        return boundPort
    }

    fun stop() {
        clientCountJob?.cancel()
        clientCountJob = null
        server?.stop()
        server = null
        _running.value = false
        _port.value = 0
        _clientCount.value = 0
    }

    fun setEnabled(enabled: Boolean) {
        settings.enabled = enabled
        if (enabled) start() else stop()
    }

    fun rotateToken(): String {
        val next = settings.regenerateToken()
        server?.rotateToken(next)
        return next
    }

    fun remoteUrls(): List<String> {
        val p = _port.value
        if (p <= 0) return emptyList()
        val token = settings.token
        return settings.localAddresses().map { ip -> "http://$ip:$p/#k=$token" }
    }

    fun pushState() {
        server?.broadcastState(buildState())
    }

    private fun buildState(): RemoteState {
        val tabState = controller.currentTabState.value
        val tab = controller.currentTab.value
        val view = tab?.let {
            if (it.isWebEngineCreated) it.webEngine.siteView?.view else null
        } ?: controller.defaultSiteViewOf(tabState.host)
        val pointer = tab?.let {
            if (it.isWebEngineCreated) it.webEngine.virtualCursor?.getCursorDrawerDelegate()?.pointerMode else null
        } ?: config.cursorPointer.pointerModeOf(view)
        val zoom = tab?.let {
            if (it.isWebEngineCreated) it.webEngine.pageZoom?.let { lastZoomPercent } else null
        } ?: 100

        return RemoteState(
            title = tabState.title,
            url = tabState.url,
            loading = tabState.loading,
            canGoBack = tabState.canGoBack,
            canGoForward = tabState.canGoForward,
            siteView = view.name.lowercase(),
            pointerMode = if (pointer == PointerMode.MOUSE) "mouse" else "touch",
            zoomPercent = zoom
        )
    }

    private fun handleCommand(command: RemoteCommand, reply: (String) -> Unit) {
        val tab = controller.currentTab.value
        val engine = if (tab != null && tab.isWebEngineCreated) tab.webEngine else null
        val cursor = engine?.virtualCursor

        when (command) {
            is RemoteCommand.Move -> cursor?.moveCursorBy(command.dx, command.dy)
            RemoteCommand.Click -> cursor?.remoteClick()
            RemoteCommand.DoubleClick -> cursor?.remoteDoubleClick()
            RemoteCommand.RightClick -> cursor?.remoteContextClick()
            RemoteCommand.Down -> cursor?.remotePressDown()
            RemoteCommand.Up -> cursor?.remotePressUp()
            is RemoteCommand.Scroll -> cursor?.remoteScroll(command.dx, command.dy)
            is RemoteCommand.OpenUrl -> {
                val resolved = UrlInputResolver.resolve(command.url, config.searchEngineURL.value)
                if (resolved == null) {
                    reply(RemoteProtocol.encodeAck("open_url", false, "无效网址"))
                    return
                }
                if (command.newTab) {
                    controller.openInNewTabAfterCurrent(resolved, navigateImmediately = true)
                } else {
                    controller.navigate(resolved)
                }
                callbacks.hideBar()
                reply(RemoteProtocol.encodeAck("open_url", true, "已打开网址"))
                pushState()
            }
            is RemoteCommand.InputText -> {
                if (engine != null) {
                    val script = RemoteTextInjector.buildInjectScript(command.text, command.submit)
                    engine.evaluateJavascript(script)
                    reply(RemoteProtocol.encodeAck("input_text", true))
                } else {
                    reply(RemoteProtocol.encodeAck("input_text", false, "当前无打开网页"))
                }
            }
            is RemoteCommand.Key -> dispatchKey(command.name)
            is RemoteCommand.Action -> handleAction(command.name, reply)
            RemoteCommand.Ping -> reply(RemoteProtocol.encodePong())
        }
    }

    private fun dispatchKey(name: String) {
        val keyCode = when (name) {
            "back" -> {
                callbacks.onNavigateBack()
                return
            }
            "home" -> {
                callbacks.openHome()
                return
            }
            "enter", "ok" -> KeyEvent.KEYCODE_ENTER
            "up" -> KeyEvent.KEYCODE_DPAD_UP
            "down" -> KeyEvent.KEYCODE_DPAD_DOWN
            "left" -> KeyEvent.KEYCODE_DPAD_LEFT
            "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "backspace", "del" -> KeyEvent.KEYCODE_DEL
            else -> return
        }
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        val holdMs = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> 90L
            else -> 0L
        }
        if (holdMs > 0L) {
            scope.launch(Dispatchers.Main) {
                delay(holdMs)
                activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        } else {
            activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun handleAction(name: String, reply: (String) -> Unit) {
        val tab = controller.currentTab.value
        when (name) {
            "back" -> callbacks.onNavigateBack()
            "forward" -> controller.goForward()
            "reload" -> controller.reload()
            "toggle_bar" -> callbacks.toggleBar()
            "new_tab" -> controller.openInNewTabAfterCurrent(Config.HOME_URL_ALIAS, navigateImmediately = true)
            "close_tab" -> if (tab != null) controller.closeTab(tab)
            "zoom_in" -> if (tab != null) {
                controller.zoomIn(tab) { z ->
                    lastZoomPercent = z
                    callbacks.showToast("缩放 $z%")
                    pushState()
                }
            }
            "zoom_out" -> if (tab != null) {
                controller.zoomOut(tab) { z ->
                    lastZoomPercent = z
                    callbacks.showToast("缩放 $z%")
                    pushState()
                }
            }
            "cycle_site_view" -> if (tab != null) {
                val current = if (tab.isWebEngineCreated) tab.webEngine.siteView?.view else null
                val next = when (current ?: SiteView.DESKTOP) {
                    SiteView.DESKTOP -> SiteView.TABLET
                    SiteView.TABLET -> SiteView.MOBILE
                    SiteView.MOBILE -> SiteView.DESKTOP
                }
                controller.setSiteView(tab, next)
                val label = when (next) {
                    SiteView.DESKTOP -> "桌面模式"
                    SiteView.TABLET -> "平板模式"
                    SiteView.MOBILE -> "移动模式"
                }
                callbacks.showToast("已切换为$label")
                reply(RemoteProtocol.encodeAck("cycle_site_view", true, "已切换为$label"))
                pushState()
            }
        }
    }
}
