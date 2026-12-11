package com.claristatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionDiscoveryTest {

    @Test
    fun `udp discovery retries only while attempts remain and nothing found`() {
        assertTrue(CompanionDiscoveryPolicy.shouldRetryUdp(attempt = 1, found = false))
        assertTrue(CompanionDiscoveryPolicy.shouldRetryUdp(attempt = 2, found = false))
        assertFalse(
            CompanionDiscoveryPolicy.shouldRetryUdp(
                attempt = CompanionDiscoveryPolicy.UDP_ATTEMPTS,
                found = false
            )
        )
        // A valid reply on any round stops discovery immediately, so
        // duplicate responders cannot trigger further rounds.
        assertFalse(CompanionDiscoveryPolicy.shouldRetryUdp(attempt = 1, found = true))
    }

    @Test
    fun `udp retry budget stays bounded`() {
        assertEquals(3, CompanionDiscoveryPolicy.UDP_ATTEMPTS)
        assertEquals(
            2_100,
            CompanionDiscoveryPolicy.UDP_ATTEMPTS * CompanionDiscoveryPolicy.UDP_TIMEOUT_MS
        )
    }
}
