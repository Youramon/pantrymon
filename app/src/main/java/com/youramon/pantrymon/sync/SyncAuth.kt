package com.youramon.pantrymon.sync

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

enum class VerifyResult { OK, BAD_SIGNATURE, CLOCK_SKEW }

/** Household key derivation and HMAC request signing (see design doc, "Protokoll"). */
object SyncAuth {
    private const val KEY_PREFIX = "pantrymon-sync-v1:"
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun normalizeCode(code: String): String =
        code.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun isValidCode(code: String): Boolean {
        val n = normalizeCode(code)
        return n.length == 16 && n.all { it in ALPHABET }
    }

    fun deriveKey(code: String): ByteArray =
        sha256((KEY_PREFIX + normalizeCode(code)).toByteArray(Charsets.UTF_8))

    fun householdId(key: ByteArray): String = sha256(key).toHex()

    fun peerTag(key: ByteArray): String = householdId(key).take(8)

    fun sign(key: ByteArray, tsMs: Long, body: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal("$tsMs.$body".toByteArray(Charsets.UTF_8)).toHex()
    }

    fun verify(key: ByteArray, tsMs: Long, body: String, sig: String, nowMs: Long, windowMs: Long = 300_000): VerifyResult {
        val expected = sign(key, tsMs, body)
        if (!MessageDigest.isEqual(expected.toByteArray(), sig.lowercase(Locale.ROOT).toByteArray())) {
            return VerifyResult.BAD_SIGNATURE
        }
        return if (abs(nowMs - tsMs) > windowMs) VerifyResult.CLOCK_SKEW else VerifyResult.OK
    }

    fun generateCode(random: SecureRandom = SecureRandom()): String =
        (0 until 16).map { ALPHABET[random.nextInt(ALPHABET.length)] }
            .chunked(4).joinToString("-") { it.joinToString("") }

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
