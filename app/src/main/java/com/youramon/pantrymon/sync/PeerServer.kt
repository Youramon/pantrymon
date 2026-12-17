package com.youramon.pantrymon.sync

import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking

/** Minimal in-app HTTP server: `POST /sync` (signed) and `GET /health`. */
class PeerServer(private val responder: SyncResponder) : PeerHost {
    private var server: Server? = null

    /** Starts listening on an ephemeral port and returns it. */
    override fun start(): Int {
        server?.let { return it.listeningPort }
        val s = Server()
        s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
        server = s
        return s.listeningPort
    }

    override fun stop() {
        server?.stop()
        server = null
    }

    private inner class Server : NanoHTTPD(0) {
        override fun serve(session: IHTTPSession): Response {
            val uri = session.uri
            if (session.method == Method.GET && uri == "/health") {
                return newFixedLengthResponse(Response.Status.OK, "text/plain", "ok")
            }
            if (session.method != Method.POST || uri != "/sync") {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found")
            }
            val length = session.headers["content-length"]?.toLongOrNull() ?: 0L
            if (length > MAX_BODY_BYTES) {
                return newFixedLengthResponse(Response.Status.lookup(413) ?: Response.Status.BAD_REQUEST, "text/plain", "too large")
            }
            val files = HashMap<String, String>()
            session.parseBody(files)
            val body = files["postData"] ?: ""
            val result = runBlocking {
                responder.handle(
                    session.headers["x-pantrymon-ts"],
                    session.headers["x-pantrymon-sig"],
                    body
                )
            }
            return when (result) {
                is ResponderResult.Ok -> newFixedLengthResponse(Response.Status.OK, "application/json", result.bodyJson).apply {
                    addHeader("X-Pantrymon-Ts", result.tsMs.toString())
                    addHeader("X-Pantrymon-Sig", result.sig)
                }
                ResponderResult.Unauthorized -> newFixedLengthResponse(Response.Status.UNAUTHORIZED, "text/plain", "unauthorized")
                ResponderResult.ClockSkew -> newFixedLengthResponse(Response.Status.CONFLICT, "text/plain", "clock skew")
                ResponderResult.BadRequest -> newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "bad request")
            }
        }
    }

    companion object {
        const val MAX_BODY_BYTES = 5L * 1024 * 1024
    }
}
