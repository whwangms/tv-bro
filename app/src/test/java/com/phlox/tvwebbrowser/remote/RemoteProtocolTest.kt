package com.phlox.tvwebbrowser.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemoteProtocolTest {
    @Test
    fun parseMoveClampsAndParsesDeltas() {
        val cmd = RemoteProtocol.parse("""{"t":"move","dx":12.5,"dy":-8.0}""")
        assertEquals(RemoteCommand.Move(12.5f, -8.0f), cmd)

        val clamped = RemoteProtocol.parse("""{"t":"move","dx":9999,"dy":-9999}""")
        assertEquals(RemoteCommand.Move(400f, -400f), clamped)

        assertNull(RemoteProtocol.parse("""{"t":"move","dx":0,"dy":0}"""))
    }

    @Test
    fun parseBasicCommands() {
        assertEquals(RemoteCommand.Click, RemoteProtocol.parse("""{"t":"click"}"""))
        assertEquals(RemoteCommand.DoubleClick, RemoteProtocol.parse("""{"t":"dblclick"}"""))
        assertEquals(RemoteCommand.RightClick, RemoteProtocol.parse("""{"t":"rclick"}"""))
        assertEquals(RemoteCommand.Down, RemoteProtocol.parse("""{"t":"down"}"""))
        assertEquals(RemoteCommand.Up, RemoteProtocol.parse("""{"t":"up"}"""))
        assertEquals(RemoteCommand.Ping, RemoteProtocol.parse("""{"t":"ping"}"""))
        assertEquals(
            RemoteCommand.OpenUrl("https://example.com", newTab = true),
            RemoteProtocol.parse("""{"t":"open_url","url":"https://example.com","newTab":true}""")
        )
        assertEquals(
            RemoteCommand.InputText("你好世界", submit = true, append = true),
            RemoteProtocol.parse("""{"t":"input_text","text":"你好世界","submit":true,"append":true}""")
        )
        assertEquals(
            RemoteCommand.Media("play_pause"),
            RemoteProtocol.parse("""{"t":"media","cmd":"PLAY_PAUSE"}""")
        )
        assertEquals(
            RemoteCommand.SwitchTab(2),
            RemoteProtocol.parse("""{"t":"switch_tab","index":2}""")
        )
        assertEquals(
            RemoteCommand.CloseTabAt(1),
            RemoteProtocol.parse("""{"t":"close_tab_at","index":1}""")
        )
        assertEquals(
            RemoteCommand.Key("back"),
            RemoteProtocol.parse("""{"t":"key","k":"BACK"}""")
        )
        assertEquals(
            RemoteCommand.Action("cycle_site_view"),
            RemoteProtocol.parse("""{"t":"action","a":"CYCLE_SITE_VIEW"}""")
        )
    }

    @Test
    fun parseInvalidReturnsNull() {
        assertNull(RemoteProtocol.parse("not json"))
        assertNull(RemoteProtocol.parse("""{"t":"unknown"}"""))
        assertNull(RemoteProtocol.parse("""{"t":"open_url","url":"   "}"""))
        assertNull(RemoteProtocol.parse("""{"t":"input_text","text":"","submit":false}"""))
    }

    @Test
    fun encodeStateProducesExpectedJson() {
        val encoded = RemoteProtocol.encodeState(
            RemoteState(
                title = "Example",
                url = "https://example.com",
                loading = true,
                canGoBack = true,
                canGoForward = false,
                siteView = "desktop",
                pointerMode = "mouse",
                zoomPercent = 125,
                hasMedia = true,
                mediaPlaying = true,
                tabs = listOf(RemoteTabInfo(0, "Example", "https://example.com", active = true))
            )
        )
        assertTrue(encoded.contains(""""t":"state""""))
        assertTrue(encoded.contains(""""siteView":"desktop""""))
        assertTrue(encoded.contains(""""pointerMode":"mouse""""))
        assertTrue(encoded.contains(""""zoomPercent":125"""))
        assertTrue(encoded.contains(""""hasMedia":true"""))
        assertTrue(encoded.contains(""""tabs":[{"index":0"""))
    }

    @Test
    fun webSocketAcceptKeyMatchesRfc6455Vector() {
        // Official RFC 6455 Section 1.3 test vector
        val accept = WebSocketConnection.computeAcceptKey("dGhlIHNhbXBsZSBub25jZQ==")
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", accept)
    }

    @Test
    fun textInjectorEscapesQuotesAndIncludesSubmit() {
        val script = RemoteTextInjector.buildInjectScript("hello \"tv\" 'world'", submit = true, append = true)
        assertNotNull(script)
        assertTrue(script.contains("var submit = true;"))
        assertTrue(script.contains("var append = true;"))
        assertTrue(script.contains("shadowRoot"))
        assertTrue(script.contains("hello \\\"tv\\\""))
    }
}
