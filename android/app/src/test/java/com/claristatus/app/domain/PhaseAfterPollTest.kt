package com.claristatus.app.domain

import com.claristatus.app.ui.components.phaseAfterPoll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Lucy finding on PR #64: a failed nativeState poll must never keep
 * showing a remembered "connected". Seed displays only until the
 * first poll returns; after that, Connected needs a fresh reading.
 */
class PhaseAfterPollTest {
    @Test fun rememberedConnectedCheckFailsShowsChecking() {
        // Seed was "connected"; the check produced no phase.
        assertEquals("checking", phaseAfterPoll(null))
        assertNotEquals("connected", phaseAfterPoll(null))
    }

    @Test fun recoversOnlyOnFreshConnectedReading() {
        assertEquals("checking", phaseAfterPoll(null))
        assertEquals("connected", phaseAfterPoll("connected"))
    }

    @Test fun freshPhasesPassThroughUnchanged() {
        for (phase in listOf(
            "connected", "starting", "disconnected", "logged-out",
            "pair-code-pending", "not-started", "stream-error"
        )) {
            assertEquals(phase, phaseAfterPoll(phase))
        }
    }

    @Test fun repeatedFailuresStayCheckingNeverConnected() {
        var shown = "connected" // remembered seed
        repeat(5) { shown = phaseAfterPoll(null) }
        assertEquals("checking", shown)
    }

    @Test fun rapidFlipsLastPollWinsNoLatch() {
        assertEquals("connected", phaseAfterPoll("connected"))
        assertEquals("checking", phaseAfterPoll(null))
        assertEquals("disconnected", phaseAfterPoll("disconnected"))
        assertEquals("checking", phaseAfterPoll(null))
        assertEquals("connected", phaseAfterPoll("connected"))
    }
}
