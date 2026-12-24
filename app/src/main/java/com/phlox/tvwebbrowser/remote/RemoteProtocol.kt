package com.phlox.tvwebbrowser.remote

import org.json.JSONException
import org.json.JSONObject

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
    val zoomPercent: Int = 100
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
    data class InputText(val text: String, val submit: Boolean = false) : RemoteCommand()
    data class Key(val name: String) : RemoteCommand()
    data class Action(val name: String) : RemoteCommand()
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
                if (text.isEmpty() && !json.optBoolean("submit", false)) null
                else RemoteCommand.InputText(text, json.optBoolean("submit", false))
            }
            "key" -> {
                val name = json.optString("k").trim().lowercase()
                if (name.isEmpty()) null else RemoteCommand.Key(name)
            }
            "action" -> {
                val name = json.optString("a").trim().lowercase()
                if (name.isEmpty()) null else RemoteCommand.Action(name)
            }
            "ping" -> RemoteCommand.Ping
            else -> null
        }
    }

    fun encodeState(state: RemoteState): String = JSONObject()
        .put("t", "state")
        .put("title", state.title)
        .put("url", state.url)
        .put("loading", state.loading)
        .put("canGoBack", state.canGoBack)
        .put("canGoForward", state.canGoForward)
        .put("siteView", state.siteView)
        .put("pointerMode", state.pointerMode)
        .put("zoomPercent", state.zoomPercent)
        .toString()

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
