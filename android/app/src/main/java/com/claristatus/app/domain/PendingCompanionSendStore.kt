package com.claristatus.app.domain

import android.content.Context

/**
 * A companion send that had not reached a terminal outcome when it was
 * persisted. Written when a send starts (jobId still null) and updated
 * when the companion accepts it (202 + jobId), so process death mid-send
 * no longer loses the jobId. Cleared on terminal delivered/failed, on
 * explicit discard, and on TTL expiry.
 *
 * [fileKey] is the same file identity the ViewModel keys pending sends
 * by (path + size + mtime); [filePath] lets the dialog reopen on the
 * same part after relaunch.
 */
data class PersistedPendingSend(
    val fileKey: String,
    val filePath: String,
    val ip: String,
    val port: Int,
    val jobId: String?,
    val phone: String,
    val startedAtMs: Long
)

/**
 * Pure restore decisions, kept separate from Android/prefs so they are
 * unit-testable. The rule that shapes everything here: a restored send
 * is never re-POSTed automatically. If the app was killed after
 * WhatsApp accepted the video but before the ack, an auto-resend would
 * duplicate it, so restore only ever checks status, resumes polling,
 * or waits for an explicit user retry/discard.
 */
object PendingSendRestore {

    // Matches the companion's in-memory job TTL (SEND_JOB_TTL_MS = 1h):
    // past it the companion has forgotten the job, so a status check
    // could only 404 and the record is dead weight.
    const val TTL_MS = 60 * 60 * 1000L

    enum class Initial {
        /** Older than the companion's job TTL: drop the record. */
        EXPIRED,

        /** Has a jobId: ask the companion what happened first. */
        CHECK_STATUS,

        /** No jobId: outcome unknowable, explicit retry/discard. */
        UNKNOWN_NO_JOB
    }

    enum class AfterProbe {
        MARK_SENT,
        MARK_FAILED,
        RESUME_POLLING,

        /** 404 or unreachable: status unknown, explicit retry/discard. */
        UNKNOWN
    }

    fun initial(record: PersistedPendingSend, nowMs: Long): Initial = when {
        nowMs - record.startedAtMs > TTL_MS -> Initial.EXPIRED
        record.jobId.isNullOrBlank() -> Initial.UNKNOWN_NO_JOB
        else -> Initial.CHECK_STATUS
    }

    fun afterProbe(check: CompanionSendStatusCheck): AfterProbe = when (check) {
        is CompanionSendStatusCheck.Delivered -> AfterProbe.MARK_SENT
        is CompanionSendStatusCheck.Failed -> AfterProbe.MARK_FAILED
        CompanionSendStatusCheck.Uploading -> AfterProbe.RESUME_POLLING
        CompanionSendStatusCheck.UnknownJob,
        CompanionSendStatusCheck.Unreachable -> AfterProbe.UNKNOWN
    }
}

/** SharedPreferences persistence for the single in-flight pending send. */
object PendingCompanionSendStore {

    private const val PREFS_NAME = "claristatus_pending_send"
    private const val KEY_FILE_KEY = "file_key"
    private const val KEY_FILE_PATH = "file_path"
    private const val KEY_IP = "ip"
    private const val KEY_PORT = "port"
    private const val KEY_JOB_ID = "job_id"
    private const val KEY_PHONE = "phone"
    private const val KEY_STARTED_AT_MS = "started_at_ms"

    fun save(context: Context, record: PersistedPendingSend) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FILE_KEY, record.fileKey)
            .putString(KEY_FILE_PATH, record.filePath)
            .putString(KEY_IP, record.ip)
            .putInt(KEY_PORT, record.port)
            .putString(KEY_JOB_ID, record.jobId)
            .putString(KEY_PHONE, record.phone)
            .putLong(KEY_STARTED_AT_MS, record.startedAtMs)
            .apply()
    }

    fun load(context: Context): PersistedPendingSend? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fileKey = prefs.getString(KEY_FILE_KEY, null)?.takeIf { it.isNotBlank() } ?: return null
        val filePath = prefs.getString(KEY_FILE_PATH, null)?.takeIf { it.isNotBlank() } ?: return null
        val ip = prefs.getString(KEY_IP, null)?.takeIf { it.isNotBlank() } ?: return null
        val startedAtMs = prefs.getLong(KEY_STARTED_AT_MS, 0L)
        if (startedAtMs <= 0L) return null
        return PersistedPendingSend(
            fileKey = fileKey,
            filePath = filePath,
            ip = ip,
            port = prefs.getInt(KEY_PORT, CompanionClient.DEFAULT_PORT),
            jobId = prefs.getString(KEY_JOB_ID, null)?.takeIf { it.isNotBlank() },
            phone = prefs.getString(KEY_PHONE, "") ?: "",
            startedAtMs = startedAtMs
        )
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}
