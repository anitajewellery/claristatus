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

    @Test
    fun `scan progress counts checked addresses per batch`() {
        assertEquals(
            35,
            CompanionDiscoveryPolicy.checkedAfterBatch(
                batchIndex = 0,
                batchSize = 35,
                totalAddresses = 253
            )
        )
        assertEquals(
            70,
            CompanionDiscoveryPolicy.checkedAfterBatch(
                batchIndex = 1,
                batchSize = 35,
                totalAddresses = 253
            )
        )
        // Final partial batch clamps to the real total.
        assertEquals(
            253,
            CompanionDiscoveryPolicy.checkedAfterBatch(
                batchIndex = 7,
                batchSize = 35,
                totalAddresses = 253
            )
        )
    }

    @Test
    fun `progress fraction is clamped and safe without a total`() {
        assertEquals(
            0f,
            CompanionDiscoveryProgress(
                phase = CompanionDiscoveryPhase.SUBNET_SCAN,
                checkedAddresses = 10,
                totalAddresses = 0
            ).fraction,
            0.0001f
        )
        assertEquals(
            0.5f,
            CompanionDiscoveryProgress(
                phase = CompanionDiscoveryPhase.SUBNET_SCAN,
                checkedAddresses = 50,
                totalAddresses = 100
            ).fraction,
            0.0001f
        )
        assertEquals(
            1f,
            CompanionDiscoveryProgress(
                phase = CompanionDiscoveryPhase.SUBNET_SCAN,
                checkedAddresses = 120,
                totalAddresses = 100
            ).fraction,
            0.0001f
        )
    }
}
