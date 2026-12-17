package com.youramon.pantrymon.sync

import com.youramon.pantrymon.data.SyncStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

sealed interface ResponderResult {
    /** [bodyJson] is the merged state; [sig] signs it with [tsMs] so the client can authenticate the responder. */
    data class Ok(val bodyJson: String, val tsMs: Long, val sig: String) : ResponderResult
    data object Unauthorized : ResponderResult
    data object ClockSkew : ResponderResult
    data object BadRequest : ResponderResult
}

internal val SyncJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    // The wire format must carry every field explicitly (e.g. `v`), other implementations rely on it.
    encodeDefaults = true
}

/** Server-side logic of `POST /sync`, shared by the in-app peer server. */
class SyncResponder(
    private val store: SyncStore,
    private val key: () -> ByteArray?,
    private val deviceId: () -> String,
    private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun handle(tsHeader: String?, sigHeader: String?, body: String): ResponderResult {
        val k = key() ?: return ResponderResult.Unauthorized
        val ts = tsHeader?.toLongOrNull() ?: return ResponderResult.Unauthorized
        val sig = sigHeader ?: return ResponderResult.Unauthorized
        val now = clock()
        when (SyncAuth.verify(k, ts, body, sig, now)) {
            VerifyResult.BAD_SIGNATURE -> return ResponderResult.Unauthorized
            VerifyResult.CLOCK_SKEW -> return ResponderResult.ClockSkew
            VerifyResult.OK -> Unit
        }
        val remote = runCatching { SyncJson.decodeFromString<SyncState>(body) }.getOrNull()
            ?.takeIf { it.v == 1 } ?: return ResponderResult.BadRequest
        val merged = SyncMerge.merge(store.snapshot(deviceId()), remote, now).copy(device = deviceId())
        store.apply(merged)
        val out = SyncJson.encodeToString(merged)
        return ResponderResult.Ok(out, now, SyncAuth.sign(k, now, out))
    }
}
