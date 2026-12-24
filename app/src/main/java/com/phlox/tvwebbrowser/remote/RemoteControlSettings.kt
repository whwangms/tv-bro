package com.phlox.tvwebbrowser.remote

import android.content.Context
import android.content.SharedPreferences
import com.phlox.tvwebbrowser.send.SendLinks
import com.phlox.tvwebbrowser.send.SendSettings

/**
 * Persistent settings for the always-on LAN HTTP + WebSocket remote control server.
 * Reuses [SendSettings] for reliable local IPv4 address discovery.
 */
class RemoteControlSettings(context: Context, private val prefs: SharedPreferences) {
    private val sendSettings = SendSettings(context, prefs)

    companion object {
        private const val ENABLED_KEY = "remote_control_enabled"
        private const val PORT_KEY = "remote_control_port"
        private const val TOKEN_KEY = "remote_control_token"
        const val DEFAULT_PORT = 8899
    }

    var enabled: Boolean
        get() = prefs.getBoolean(ENABLED_KEY, true)
        set(value) {
            prefs.edit().putBoolean(ENABLED_KEY, value).apply()
        }

    var port: Int
        get() = prefs.getInt(PORT_KEY, DEFAULT_PORT).let { if (it in 1024..65535) it else DEFAULT_PORT }
        set(value) {
            prefs.edit().putInt(PORT_KEY, value).apply()
        }

    val token: String
        get() = prefs.getString(TOKEN_KEY, null)?.takeIf { it.isNotBlank() } ?: regenerateToken()

    fun regenerateToken(): String = SendLinks.newKey().also {
        prefs.edit().putString(TOKEN_KEY, it).apply()
    }

    fun localAddresses(): List<String> = sendSettings.localAddresses()
}
