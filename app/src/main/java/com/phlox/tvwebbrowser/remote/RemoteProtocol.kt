package com.phlox.tvwebbrowser.remote

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Brief summary of an open TV browser tab for the phone tab switcher */
data class RemoteTabInfo(
    val index: Int,
    val title: String,
    val url: String,
    val active: Boolean
)

/** Current TV browser state pushed to connected phone remotes */
data class RemoteState(
    val title: String = "",
    val url: String = "",
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    /** desktop | tablet | mobile */
    val siteView: String = "desktop",
    /** mouse | touch */
    val pointerMode: String = "mouse",
    val zoomPercent: Int = 100,
    val hasMedia: Boolean = false,
    val mediaPlaying: Boolean = false,
    val mediaFullscreen: Boolean = false,
    val tabs: List<RemoteTabInfo> = emptyList()
)

/** Commands sent from the phone H5 remote to the TV browser */
sealed class RemoteCommand {
    data class Move(val dx: Float, val dy: Float) : RemoteCommand()
    data object Click : RemoteCommand()
    data object DoubleClick : RemoteCommand()
    data object RightClick : RemoteCommand()
    data object Down : RemoteCommand()
    data object Up : RemoteCommand()
    data class Scroll(val dx: Float, val dy: Float) : RemoteCommand()
    data class OpenUrl(val url: String, val newTab: Boolean = false) : RemoteCommand()
    data class InputText(val text: String, val submit: Boolean = false, val append: Boolean = false) : RemoteCommand()
    data class Key(val name: String) : RemoteCommand()
    data class Action(val name: String) : RemoteCommand()
    data class Media(val cmd: String) : RemoteCommand()
    data class SwitchTab(val index: Int) : RemoteCommand()
    data class CloseTabAt(val index: Int) : RemoteCommand()
    data object Ping : RemoteCommand()
}

object RemoteProtocol {
    private const val MAX_DELTA = 400f
    private const val MAX_URL_LENGTH = 4096
    private const val MAX_TEXT_LENGTH = 2048

    fun parse(raw: String): RemoteCommand? {
        val json = try {
            JSONObject(raw)
        } catch (_: JSONException) {
            return null
        }
        return when (json.optString("t")) {
            "move" -> {
                val dx = json.optDouble("dx", 0.0).toFloat().coerceIn(-MAX_DELTA, MAX_DELTA)
                val dy = json.optDouble("dy", 0.0).toFloat().coerceIn(-MAX_DELTA, MAX_DELTA)
                if (dx == 0f && dy == 0f) null else RemoteCommand.Move(dx, dy)
            }
            "click" -> RemoteCommand.Click
            "dblclick" -> RemoteCommand.DoubleClick
            "rclick" -> RemoteCommand.RightClick
            "down" -> RemoteCommand.Down
            "up" -> RemoteCommand.Up
            "scroll" -> {
                val dx = json.optDouble("dx", 0.0).toFloat().coerceIn(-MAX_DELTA * 2, MAX_DELTA * 2)
                val dy = json.optDouble("dy", 0.0).toFloat().coerceIn(-MAX_DELTA * 2, MAX_DELTA * 2)
                if (dx == 0f && dy == 0f) null else RemoteCommand.Scroll(dx, dy)
            }
            "open_url" -> {
                val url = json.optString("url").trim().take(MAX_URL_LENGTH)
                if (url.isEmpty()) null else RemoteCommand.OpenUrl(url, json.optBoolean("newTab", false))
            }
            "input_text" -> {
                val text = json.optString("text").take(MAX_TEXT_LENGTH)
                val submit = json.optBoolean("submit", false)
                val append = json.optBoolean("append", false)
                if (text.isEmpty() && !submit) null
                else RemoteCommand.InputText(text, submit, append)
            }
            "key" -> {
                val name = json.optString("k").trim().lowercase()
                if (name.isEmpty()) null else RemoteCommand.Key(name)
            }
            "action" -> {
                val name = json.optString("a").trim().lowercase()
                if (name.isEmpty()) null else RemoteCommand.Action(name)
            }
            "media" -> {
                val cmd = json.optString("cmd").trim().lowercase()
                if (cmd.isEmpty()) null else RemoteCommand.Media(cmd)
            }
            "switch_tab" -> {
                val idx = json.optInt("index", -1)
                if (idx < 0) null else RemoteCommand.SwitchTab(idx)
            }
            "close_tab_at" -> {
                val idx = json.optInt("index", -1)
                if (idx < 0) null else RemoteCommand.CloseTabAt(idx)
            }
            "ping" -> RemoteCommand.Ping
            else -> null
        }
    }

    fun encodeState(state: RemoteState): String {
        val tabsArr = JSONArray()
        state.tabs.forEach { t ->
            tabsArr.put(
                JSONObject()
                    .put("index", t.index)
                    .put("title", t.title)
                    .put("url", t.url)
                    .put("active", t.active)
            )
        }
        return JSONObject()
            .put("t", "state")
            .put("title", state.title)
            .put("url", state.url)
            .put("loading", state.loading)
            .put("canGoBack", state.canGoBack)
            .put("canGoForward", state.canGoForward)
            .put("siteView", state.siteView)
            .put("pointerMode", state.pointerMode)
            .put("zoomPercent", state.zoomPercent)
            .put("hasMedia", state.hasMedia)
            .put("mediaPlaying", state.mediaPlaying)
            .put("mediaFullscreen", state.mediaFullscreen)
            .put("tabs", tabsArr)
            .toString()
    }

    fun encodePong(): String = """{"t":"pong"}"""

    fun encodeAck(action: String, ok: Boolean = true, message: String? = null): String {
        val obj = JSONObject()
            .put("t", "ack")
            .put("action", action)
            .put("ok", ok)
        if (!message.isNullOrEmpty()) obj.put("msg", message)
        return obj.toString()
    }
}
