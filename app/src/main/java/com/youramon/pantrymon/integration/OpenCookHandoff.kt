package com.youramon.pantrymon.integration

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import com.youramon.pantrymon.model.ChefMealProposal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Opens a recipe directly in OpenCook.
 *
 * OpenCook has no intent for recipe data, but it imports every shared link that contains a
 * schema.org recipe. So the recipe is offered for a moment as a tiny page on this device only
 * (loopback address, random path) and its link is shared with OpenCook.
 */
object OpenCookHandoff {
    private const val TAG = "PantrymonOpenCook"
    private val PACKAGES = listOf("com.food.opencook", "com.food.opencook.dev", "com.food.opencook.dev2")

    /** @return false if OpenCook is not installed. */
    suspend fun open(context: Context, recipe: ChefMealProposal, german: Boolean): Boolean {
        val server = withContext(Dispatchers.IO) {
            OneShotPageServer(OpenCookExport.toHtmlPage(recipe, german))
        }
        val launched = PACKAGES.any { launch(context, it, server.url) }
        if (!launched) {
            server.close()
            return false
        }
        // Not tied to the screen: OpenCook fetches the page while Pantrymon is in the background.
        thread(name = "opencook-handoff", isDaemon = true) {
            if (!server.serve()) Log.w(TAG, "OpenCook did not fetch the recipe")
        }
        return true
    }

    private fun launch(context: Context, packageName: String, url: String): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .setPackage(packageName)
                .putExtra(Intent.EXTRA_TEXT, url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/** Serves one page to one caller who knows the random path, then shuts down. */
internal class OneShotPageServer(
    html: String,
    private val timeoutMs: Long = 60_000
) : Closeable {
    private val body = html.toByteArray(Charsets.UTF_8)
    private val path = "/${UUID.randomUUID()}"
    private val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))

    val url: String = "http://127.0.0.1:${socket.localPort}$path"

    /** Blocks until the page was delivered (true) or the timeout passed (false). */
    fun serve(): Boolean = use {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            val remainingMs = (deadline - System.nanoTime()) / 1_000_000
            if (remainingMs <= 0) return false
            val client = try {
                socket.soTimeout = remainingMs.toInt()
                socket.accept()
            } catch (_: IOException) {
                return false
            }
            // A caller that hangs up or asks for something else must not end the handoff.
            val delivered = try {
                client.use(::respond)
            } catch (_: IOException) {
                false
            }
            if (delivered) return true
        }
        @Suppress("UNREACHABLE_CODE")
        false
    }

    private fun respond(client: Socket): Boolean {
        client.soTimeout = 3_000
        val requestLine = readRequestHead(client).lineSequence().first()
        val known = requestLine.split(' ').let { it.size >= 2 && it[0] == "GET" && it[1] == path }
        val content = if (known) body else ByteArray(0)
        val head = "HTTP/1.1 ${if (known) "200 OK" else "404 Not Found"}\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${content.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        client.getOutputStream().apply {
            write(head.toByteArray(Charsets.US_ASCII))
            write(content)
            flush()
        }
        return known
    }

    /** Reads up to the blank line, so that closing the socket does not reset the connection. */
    private fun readRequestHead(client: Socket): String {
        val input = client.getInputStream()
        val head = StringBuilder()
        while (head.length < MAX_HEAD_CHARS && !head.endsWith("\r\n\r\n")) {
            val next = input.read()
            if (next < 0) break
            head.append(next.toChar())
        }
        return head.toString()
    }

    override fun close() = socket.close()

    private companion object {
        const val MAX_HEAD_CHARS = 16_384
    }
}
