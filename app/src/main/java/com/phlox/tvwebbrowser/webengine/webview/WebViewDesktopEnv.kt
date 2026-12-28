package com.phlox.tvwebbrowser.webengine.webview

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Aligns basic JS desktop fingerprints (`navigator.platform`, `navigator.maxTouchPoints`, `window.chrome`)
 * with the Windows desktop User-Agent when [desktopMode] is active, avoiding tablet detection and
 * inconsistent WebView/desktop fingerprint blocks.
 */
internal class WebViewDesktopEnv(private val webView: WebView) {
    private val documentStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    @Volatile
    var desktopMode: Boolean = false

    init {
        webView.addJavascriptInterface(Bridge(), BRIDGE)
        if (documentStart) {
            WebViewCompat.addDocumentStartJavaScript(webView, script(webView.context), setOf("*"))
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun isDesktopMode(): Boolean = desktopMode
    }

    companion object {
        private const val BRIDGE = "DeskTVEnv"
        private var cachedScript: String? = null

        private fun script(context: Context): String = cachedScript ?: context.assets
            .open("desktop_env.js")
            .bufferedReader()
            .use { it.readText() }
            .also { cachedScript = it }
    }
}
