package com.phlox.tvwebbrowser.webengine.webview

import android.content.Context
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.phlox.tvwebbrowser.utils.HardwareCodecs

/**
 * Prevents sites (Bilibili, YouTube, etc.) from serving software-decoded AV1 streams on TVs
 * without a hardware AV1 decoder, forcing them to fall back to hardware-accelerated H.264/VP9.
 */
internal object WebViewAv1Guard {
    private val hasHardwareAv1: Boolean by lazy { HardwareCodecs.hasHardwareDecoder(HardwareCodecs.AV1) }
    private var cachedScript: String? = null

    fun install(webView: WebView) {
        if (hasHardwareAv1) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        WebViewCompat.addDocumentStartJavaScript(webView, script(webView.context), setOf("*"))
    }

    private fun script(context: Context): String = cachedScript ?: context.assets
        .open("av1_guard.js")
        .bufferedReader()
        .use { it.readText() }
        .also { cachedScript = it }
}
