package com.claristatus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingSendRestoreTest {

    private fun record(jobId: String?, startedAtMs: Long) = PersistedPendingSend(
        fileKey = "/tmp/part.mp4|100|1",
        filePath = "/tmp/part.mp4",
        ip = "192.168.1.5",
        port = 3000,
        jobId = jobId,
        phone = "919876543210",
        startedAtMs = startedAtMs
    )

    @Test
    fun `record with jobId checks status first`() {
        assertEquals(
            PendingSendRestore.Initial.CHECK_STATUS,
            PendingSendRestore.initial(record("job-1", 1_000L), nowMs = 2_000L)
        )
    }

    @Test
    fun `record without jobId is unknown, never auto-resent`() {
        assertEquals(
            PendingSendRestore.Initial.UNKNOWN_NO_JOB,
            PendingSendRestore.initial(record(null, 1_000L), nowMs = 2_000L)
        )
        assertEquals(
            PendingSendRestore.Initial.UNKNOWN_NO_JOB,
            PendingSendRestore.initial(record("  ", 1_000L), nowMs = 2_000L)
        )
    }

    @Test
    fun `record past the companion job TTL expires`() {
        val started = 1_000L
        // Exactly at the TTL the companion may still know the job.
        assertEquals(
            PendingSendRestore.Initial.CHECK_STATUS,
            PendingSendRestore.initial(
                record("job-1", started),
                nowMs = started + PendingSendRestore.TTL_MS
            )
        )
        assertEquals(
            PendingSendRestore.Initial.EXPIRED,
            PendingSendRestore.initial(
                record("job-1", started),
                nowMs = started + PendingSendRestore.TTL_MS + 1
            )
        )
        // Expiry wins even without a jobId.
        assertEquals(
            PendingSendRestore.Initial.EXPIRED,
            PendingSendRestore.initial(
                record(null, started),
                nowMs = started + PendingSendRestore.TTL_MS + 1
            )
        )
    }

    @Test
    fun `probe outcomes map to restore actions`() {
        assertEquals(
            PendingSendRestore.AfterProbe.MARK_SENT,
            PendingSendRestore.afterProbe(CompanionSendStatusCheck.Delivered("ok"))
        )
        assertEquals(
            PendingSendRestore.AfterProbe.MARK_FAILED,
            PendingSendRestore.afterProbe(CompanionSendStatusCheck.Failed("nope"))
        )
        assertEquals(
            PendingSendRestore.AfterProbe.RESUME_POLLING,
            PendingSendRestore.afterProbe(CompanionSendStatusCheck.Uploading)
        )
        // 404 and unreachable both park as unknown: no guess, no POST.
        assertEquals(
            PendingSendRestore.AfterProbe.UNKNOWN,
            PendingSendRestore.afterProbe(CompanionSendStatusCheck.UnknownJob)
        )
        assertEquals(
            PendingSendRestore.AfterProbe.UNKNOWN,
            PendingSendRestore.afterProbe(CompanionSendStatusCheck.Unreachable)
        )
    }
}
