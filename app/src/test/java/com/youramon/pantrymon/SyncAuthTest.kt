package com.youramon.pantrymon

import com.youramon.pantrymon.sync.SyncAuth
import com.youramon.pantrymon.sync.VerifyResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class SyncAuthTest {
    private val key = SyncAuth.deriveKey("ABCD-EFGH-IJKL-MNOP")
    private val now = 1_800_000_000_000L

    @Test
    fun signVerifyRoundTrip() {
        val sig = SyncAuth.sign(key, now, "{}")
        assertEquals(VerifyResult.OK, SyncAuth.verify(key, now, "{}", sig, now))
    }

    @Test
    fun wrongKeyFails() {
        val sig = SyncAuth.sign(SyncAuth.deriveKey("WXYZ-WXYZ-WXYZ-WXYZ"), now, "{}")
        assertEquals(VerifyResult.BAD_SIGNATURE, SyncAuth.verify(key, now, "{}", sig, now))
    }

    @Test
    fun tamperedBodyFails() {
        val sig = SyncAuth.sign(key, now, "{\"a\":1}")
        assertEquals(VerifyResult.BAD_SIGNATURE, SyncAuth.verify(key, now, "{\"a\":2}", sig, now))
    }

    @Test
    fun skewedTimestampReturnsClockSkew() {
        val ts = now - 6 * 60_000
        val sig = SyncAuth.sign(key, ts, "{}")
        assertEquals(VerifyResult.CLOCK_SKEW, SyncAuth.verify(key, ts, "{}", sig, now))
    }

    @Test
    fun codeNormalizationYieldsSameKey() {
        assertTrue(SyncAuth.deriveKey("abcd efgh-ijkl-mnop").contentEquals(key))
        assertEquals(SyncAuth.householdId(key), SyncAuth.householdId(SyncAuth.deriveKey("ABCDEFGHIJKLMNOP")))
        assertEquals(8, SyncAuth.peerTag(key).length)
    }

    @Test
    fun generatedCodeHasExpectedFormat() {
        val code = SyncAuth.generateCode(SecureRandom())
        assertTrue(code, Regex("[A-Z2-7]{4}(-[A-Z2-7]{4}){3}").matches(code))
    }

    @Test
    fun knownVector() {
        assertEquals("e70d5792ca18b735f3b397df3977f8c895e61ec602c7d371eaa0c5708633f9b2", SyncAuth.householdId(key))
        assertEquals("23ae283aae0f6cafdd8f8c5624876beca7dbf4c2f24db592cee82434f8178cc3", SyncAuth.sign(key, 1_800_000_000_000L, "{\"v\":1}"))
    }
}
