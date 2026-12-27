package com.example.nearby

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** WebSocket to the relay server. Lines are "target<TAB>message" out and "from<TAB>message" in. */
class OnlineLink(
    room: String,
    private val onMessage: (OnlineLink, String, String) -> Unit,
    private val onFail: (OnlineLink, Int?) -> Unit
) {
    private val socket: WebSocket = client.newWebSocket(
        Request.Builder().url("$SERVER/room/$room").build(),
        object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val tab = text.indexOf('\t')
                if (tab > 0) onMessage(this@OnlineLink, text.substring(0, tab), text.substring(tab + 1))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onFail(this@OnlineLink, response?.code)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                onFail(this@OnlineLink, null)
            }
        }
    )

    fun send(target: String, message: String) {
        socket.send("$target\t$message")
    }

    fun close() {
        socket.close(1000, null)
    }

    private companion object {
        // Shared so a new room reuses threads and the TLS session.
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
        const val SERVER = "https://pulse-server.praveensahani9273.workers.dev"
    }
}
