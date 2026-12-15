package io.nekohasekai.sagernet.utils

import org.junit.Assert.*
import org.junit.Test

class LandingIpGeoTest {
    @Test fun parsesOnlyMatchingPublicAddressAndBoundedDisplayFields() {
        val result = LandingIpManager.parsePublicIpGeo(
            "2620:fe::fe",
            """{"ip":"2620:fe:0:0:0:0:0:fe","city":"Austin","region":"Texas","country":"United States","country_code":"US","asn":19281,"organization_name":"Quad9"}""",
        )
        assertNotNull(result)
        assertEquals("Austin, Texas, United States", result!!.location)
        assertEquals("AS19281", result.asn)
        assertEquals("Quad9", result.org)
        assertEquals("geojs.io", result.source)
        assertFalse(result.isPrivate)
    }

    @Test fun rejectsMismatchedInvalidOrEmptyProviderResponsesAndControls() {
        listOf(
            """{"ip":"1.1.1.1","city":"London"}""",
            """{"ip":"127.0.0.1","city":"Local"}""",
            """{"ip":"2620:fe::fe","city":"bad\ncity"}""",
            """{"ip":"2620:fe::fe","city":""}""",
            "not JSON",
        ).forEach { assertNull(it, LandingIpManager.parsePublicIpGeo("2620:fe::fe", it)) }
    }

    @Test fun localAddressesNeverLookLikePublicProviderResults() {
        assertTrue(LandingIpManager.localIpGeo("192.168.1.3")!!.isPrivate)
        assertNull(LandingIpManager.localIpGeo("2620:fe::fe"))
        assertNull(LandingIpManager.localIpGeo("not-an-ip"))
    }
}
