package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * P0-4: sing-box v1.15.0-beta.2+ treats `fragment` as a string method and rejects
 * `fragment` + `record_fragment` being set at the same time. The builder must emit
 * `fragment: "segment"` without `record_fragment`, keep the existing tls fields,
 * and never override a fragment mode that is already present in the config.
 */
class ConfigBuilderTLSFragmentTest {

    @Test
    fun enabledTlsGetsSegmentFragmentWithoutRecordFragment() {
        val tls = mapOf("enabled" to true, "server_name" to "example.com")
        val result = applyTLSFragmentOptions(tls, "20ms")

        assertEquals("segment", result["fragment"])
        assertFalse(result.containsKey("record_fragment"))
        assertEquals("20ms", result["fragment_fallback_delay"])
        // existing tls fields must survive the merge
        assertEquals(true, result["enabled"])
        assertEquals("example.com", result["server_name"])
    }

    @Test
    fun existingFragmentModeIsNotOverwritten() {
        val tls = mapOf("enabled" to true, "fragment" to "record")
        val result = applyTLSFragmentOptions(tls, "20ms")

        assertEquals("record", result["fragment"])
        assertFalse(result.containsKey("record_fragment"))
        assertEquals("20ms", result["fragment_fallback_delay"])
    }

    @Test
    fun existingRecordFragmentIsLeftAlone() {
        val tls = mapOf("enabled" to true, "record_fragment" to true)
        val result = applyTLSFragmentOptions(tls, "20ms")

        assertEquals(true, result["record_fragment"])
        assertNull(result["fragment"])
        assertEquals("20ms", result["fragment_fallback_delay"])
    }

    @Test
    fun existingFallbackDelayIsNotOverwritten() {
        val tls = mapOf("enabled" to true, "fragment_fallback_delay" to "50ms")
        val result = applyTLSFragmentOptions(tls, "20ms")

        assertEquals("50ms", result["fragment_fallback_delay"])
        assertEquals("segment", result["fragment"])
    }

    @Test
    fun fragmentIntervalUsesFirstNumberInMilliseconds() {
        assertEquals("10ms", fragmentIntervalDelay("10-20"))
        assertEquals("20ms", fragmentIntervalDelay("20-40"))
        assertEquals("25ms", fragmentIntervalDelay(" 25-50 "))
        assertEquals("20ms", fragmentIntervalDelay(""))
        assertEquals("20ms", fragmentIntervalDelay("invalid"))
    }
}
