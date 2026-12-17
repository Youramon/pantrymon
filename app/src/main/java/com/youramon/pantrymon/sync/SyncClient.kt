package com.youramon.pantrymon.sync

import com.youramon.pantrymon.data.SyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

enum class Reason { UNREACHABLE, UNAUTHORIZED, CLOCK_SKEW, SERVER_ERROR }

sealed interface SyncOutcome {
    data object Success : SyncOutcome
    data class Failed(val reason: Reason, val detail: String? = null) : SyncOutcome
}

/** Initiator side of `POST /sync` against a peer or the self-hosted server. */
class SyncClient(
    private val http: OkHttpClient,
    private val store: SyncStore,
    private val deviceId: String,
    private val clock: () -> Long = System::currentTimeMillis
) : SyncTransport {
    suspend fun syncWith(baseUrl: String, key: ByteArray): SyncOutcome = syncWith(baseUrl, key, false)

    override suspend fun syncWith(baseUrl: String, key: ByteArray, registerKey: Boolean): SyncOutcome {
        return try {
            val local = store.snapshot(deviceId)
            val body = SyncJson.encodeToString(local)
            val ts = clock()
            val builder = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/sync")
                .header("X-Pantrymon-Ts", ts.toString())
                .header("X-Pantrymon-Sig", SyncAuth.sign(key, ts, body))
                .header("X-Pantrymon-Household", SyncAuth.householdId(key))
                .post(body.toRequestBody("application/json".toMediaType()))
            if (registerKey) builder.header("X-Pantrymon-Key", key.joinToString("") { "%02x".format(it) })
            val (code, responseBody, respTs, respSig) = withContext(Dispatchers.IO) {
                http.newCall(builder.build()).execute().use { r ->
                    Quad(r.code, r.body?.string().orEmpty(), r.header("X-Pantrymon-Ts"), r.header("X-Pantrymon-Sig"))
                }
            }
            when {
                code == 401 -> SyncOutcome.Failed(Reason.UNAUTHORIZED)
                code == 409 -> SyncOutcome.Failed(Reason.CLOCK_SKEW)
                code != 200 -> SyncOutcome.Failed(Reason.SERVER_ERROR, "HTTP $code")
                else -> {
                    val tsResp = respTs?.toLongOrNull()
                    if (tsResp == null || respSig == null ||
                        SyncAuth.verify(key, tsResp, responseBody, respSig, clock()) != VerifyResult.OK
                    ) {
                        return SyncOutcome.Failed(Reason.UNAUTHORIZED, "bad response signature")
                    }
                    val merged = SyncJson.decodeFromString<SyncState>(responseBody)
                    store.apply(merged)
                    SyncOutcome.Success
                }
            }
        } catch (e: IOException) {
            SyncOutcome.Failed(Reason.UNREACHABLE, e.message)
        } catch (e: kotlinx.serialization.SerializationException) {
            SyncOutcome.Failed(Reason.SERVER_ERROR, "invalid response")
        } catch (e: IllegalArgumentException) {
            SyncOutcome.Failed(Reason.UNREACHABLE, e.message)
        }
    }

    private data class Quad(val a: Int, val b: String, val c: String?, val d: String?)
}
