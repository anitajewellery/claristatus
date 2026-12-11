package com.claristatus.app.domain

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CompanionStatus(
    val isOnline: Boolean,
    val isWhatsAppConnected: Boolean,
    val defaultPhone: String?
)

data class DiscoveredCompanion(
    val ip: String,
    val name: String,
    val port: Int = 3000,
    val isWhatsAppConnected: Boolean
)

/** Which stage of companion discovery is currently running. */
enum class CompanionDiscoveryPhase {
    UDP_BROADCAST,
    SUBNET_SCAN
}

/**
 * Progress snapshot for companion discovery, so the send dialog can show
 * what is actually happening instead of an indeterminate spinner.
 * Address counts are only meaningful during [CompanionDiscoveryPhase.SUBNET_SCAN].
 */
data class CompanionDiscoveryProgress(
    val phase: CompanionDiscoveryPhase,
    val attempt: Int = 1,
    val maxAttempts: Int = 1,
    val checkedAddresses: Int = 0,
    val totalAddresses: Int = 0,
    val subnetPrefix: String? = null
) {
    /** Scan completion in 0f..1f; 0f when no address total is known yet. */
    val fraction: Float
        get() = if (totalAddresses <= 0) {
            0f
        } else {
            (checkedAddresses.toFloat() / totalAddresses.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Pure discovery bounds, kept separate so the retry/progress arithmetic
 * is unit-testable without sockets.
 */
internal object CompanionDiscoveryPolicy {
    // Three short UDP rounds instead of one long one: a single dropped
    // broadcast/reply no longer sends discovery straight to the much
    // slower subnet sweep. Worst case is 3 x 700ms = 2.1s before the
    // sweep; a valid reply on any round stops discovery immediately.
    const val UDP_ATTEMPTS = 3
    const val UDP_TIMEOUT_MS = 700

    fun shouldRetryUdp(attempt: Int, found: Boolean): Boolean =
        !found && attempt < UDP_ATTEMPTS

    /** Addresses checked after finishing batch [batchIndex] (0-based). */
    fun checkedAfterBatch(batchIndex: Int, batchSize: Int, totalAddresses: Int): Int =
        minOf((batchIndex + 1) * batchSize, totalAddresses).coerceAtLeast(0)
}

/**
 * The companion accepted the video but had not confirmed WhatsApp delivery
 * within the phone's polling window. This is not a terminal failure: the
 * job may still deliver, so callers must keep the jobId and resume polling
 * instead of POSTing the video again (a re-POST would duplicate the send).
 */
class CompanionSendStillUploadingException(message: String) : Exception(message)

/**
 * One-shot answer from `GET /send-status/:jobId`, used when restoring a
 * persisted pending send after process death: check whether the send
 * landed before offering any retry, so a delivered video is never
 * re-POSTed. Unlike polling, a single check distinguishes "companion
 * unreachable" from a terminal answer.
 */
sealed interface CompanionSendStatusCheck {
    data class Delivered(val message: String) : CompanionSendStatusCheck
    data class Failed(val error: String) : CompanionSendStatusCheck
    object Uploading : CompanionSendStatusCheck

    /** 404: the companion has no such job (e.g. it restarted). */
    object UnknownJob : CompanionSendStatusCheck

    /** No usable answer: network error or unexpected response. */
    object Unreachable : CompanionSendStatusCheck
}

object CompanionClient {

    private const val PREFS_NAME = "claristatus_companion_prefs"
    private const val KEY_SERVER_IP = "companion_server_ip"
    private const val KEY_PHONE_NUMBER = "companion_phone_number"
    private const val KEY_SERVER_PORT = "companion_server_port"
    const val DEFAULT_IP = "192.168.1.5"
    const val DEFAULT_PORT = 3000

    // /send-status polling cadence and window, settled with the companion's
    // reply-before-upload contract: poll about every 2 s for about 5 min.
    private const val SEND_STATUS_POLL_INTERVAL_MS = 2_000L
    private const val SEND_STATUS_POLL_WINDOW_MS = 5 * 60_000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    // Status polls are tiny GETs; a short read timeout keeps one hung poll
    // from stretching the polling window far past its deadline.
    private val pollClient = client.newBuilder()
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getServerIp(context: Context): String {
        return getPrefs(context).getString(KEY_SERVER_IP, DEFAULT_IP) ?: DEFAULT_IP
    }

    fun setServerIp(context: Context, ip: String) {
        getPrefs(context).edit().putString(KEY_SERVER_IP, ip.trim()).apply()
    }

    /**
     * Last port discovery actually found the companion on (default
     * [DEFAULT_PORT]). The subnet scan probes this port: UDP discovery
     * carries the real port, but when UDP is blocked the scan is the
     * fallback, and probing only 3000 would miss a companion that
     * moved ports.
     */
    fun getServerPort(context: Context): Int {
        return getPrefs(context).getInt(KEY_SERVER_PORT, DEFAULT_PORT)
    }

    fun setServerPort(context: Context, port: Int) {
        getPrefs(context).edit().putInt(KEY_SERVER_PORT, port).apply()
    }

    fun getPhoneNumber(context: Context): String {
        return getPrefs(context).getString(KEY_PHONE_NUMBER, "") ?: ""
    }

    fun setPhoneNumber(context: Context, phone: String) {
        val cleanPhone = phone.replace(Regex("\\D"), "")
        getPrefs(context).edit().putString(KEY_PHONE_NUMBER, cleanPhone).apply()
    }

    suspend fun checkCompanionStatus(
        context: Context,
        serverIp: String = getServerIp(context),
        serverPort: Int = DEFAULT_PORT
    ): Result<CompanionStatus> =
        withContext(Dispatchers.IO) {
            try {
                val url = "http://${serverIp.trim()}:$serverPort/status"
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP error ${response.code}"))
                    }
                    val jsonStr = response.body?.string().orEmpty()
                    val json = JSONObject(jsonStr)
                    val isConnected = json.optBoolean("isWhatsAppConnected", false)
                    val defaultPhone = if (json.has("defaultPhone") && !json.isNull("defaultPhone")) {
                        json.getString("defaultPhone")
                    } else if (json.has("linkedPhone") && !json.isNull("linkedPhone")) {
                        json.getString("linkedPhone")
                    } else null

                    Result.success(CompanionStatus(isOnline = true, isWhatsAppConnected = isConnected, defaultPhone = defaultPhone))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Finds active IPv4 subnet prefixes on all network interfaces (e.g. 192.168.1, 192.168.43).
     */
    fun getLocalSubnetPrefixes(): List<String> {
        val prefixes = linkedSetOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val netIf = interfaces.nextElement()
                if (netIf.isLoopback || !netIf.isUp) continue
                val addrs = netIf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        val parts = host.split(".")
                        if (parts.size == 4) {
                            prefixes.add("${parts[0]}.${parts[1]}.${parts[2]}")
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        // Android Mobile Hotspot default gateway is 192.168.43.1.
        // On some Android builds, the hotspot AP interface is hidden from standard enumeration,
        // so we always include the standard 192.168.43 subnet prefix.
        prefixes.add("192.168.43")
        return prefixes.toList()
    }

    /**
     * UDP broadcast discovery across all active network interfaces and
     * standard subnets, retried for a few short rounds before the caller
     * falls back to the subnet sweep. Each round uses a fresh socket and
     * accepts only the first valid ClariStatus reply, so duplicate or
     * unrelated responders cannot produce duplicate discoveries: the
     * first valid reply wins and no further rounds run.
     */
    suspend fun discoverCompanionOnLan(
        onProgress: (CompanionDiscoveryProgress) -> Unit = {}
    ): DiscoveredCompanion? {
        for (attempt in 1..CompanionDiscoveryPolicy.UDP_ATTEMPTS) {
            onProgress(
                CompanionDiscoveryProgress(
                    phase = CompanionDiscoveryPhase.UDP_BROADCAST,
                    attempt = attempt,
                    maxAttempts = CompanionDiscoveryPolicy.UDP_ATTEMPTS
                )
            )
            val found = discoverCompanionOnce(CompanionDiscoveryPolicy.UDP_TIMEOUT_MS)
            if (!CompanionDiscoveryPolicy.shouldRetryUdp(attempt, found != null)) {
                return found
            }
        }
        return null
    }

    /** One UDP broadcast round: send to every target, await one reply. */
    private suspend fun discoverCompanionOnce(timeoutMs: Int): DiscoveredCompanion? = withContext(Dispatchers.IO) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = timeoutMs
            }

            val query = "claristatus-discover".toByteArray()
            val broadcastTargets = mutableSetOf<InetAddress>()

            try {
                broadcastTargets.add(InetAddress.getByName("255.255.255.255"))
            } catch (_: Exception) {}

            try {
                broadcastTargets.add(InetAddress.getByName("192.168.43.255"))
            } catch (_: Exception) {}

            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val netIf = interfaces.nextElement()
                    if (netIf.isLoopback || !netIf.isUp) continue
                    for (ifaceAddr in netIf.interfaceAddresses) {
                        val bcast = ifaceAddr.broadcast
                        if (bcast != null) {
                            broadcastTargets.add(bcast)
                        }
                    }
                }
            } catch (_: Exception) {}

            for (target in broadcastTargets) {
                try {
                    val packet = DatagramPacket(query, query.size, target, 3001)
                    socket.send(packet)
                } catch (_: Exception) {}
            }

            val buffer = ByteArray(1024)
            val receivePacket = DatagramPacket(buffer, buffer.size)
            socket.receive(receivePacket)

            val responseStr = String(receivePacket.data, 0, receivePacket.length)
            val json = JSONObject(responseStr)
            val service = json.optString("service")
            if (service.contains("claristatus", ignoreCase = true)) {
                DiscoveredCompanion(
                    ip = receivePacket.address.hostAddress ?: "",
                    name = json.optString("name", "PC Companion"),
                    port = json.optInt("port", 3000),
                    isWhatsAppConnected = json.optBoolean("isWhatsAppConnected", false)
                )
            } else null
        } catch (_: Exception) {
            null
        } finally {
            socket?.close()
        }
    }

    /**
     * Parallel HTTP subnet probe (sweeps [port] on active subnets).
     * Especially effective on Mobile Hotspot and routers with AP isolation where UDP broadcast is blocked.
     */
    suspend fun scanSubnetForCompanion(
        port: Int = 3000,
        onProgress: (CompanionDiscoveryProgress) -> Unit = {}
    ): DiscoveredCompanion? = withContext(Dispatchers.IO) {
        val prefixes = getLocalSubnetPrefixes()
        val fastClient = OkHttpClient.Builder()
            .connectTimeout(350, TimeUnit.MILLISECONDS)
            .readTimeout(800, TimeUnit.MILLISECONDS)
            .build()

        val candidateIps = mutableListOf<String>()

        // Prioritize Hotspot subnet (192.168.43.x) first, then Wi-Fi subnets
        val sortedPrefixes = prefixes.sortedByDescending { it == "192.168.43" }

        for (prefix in sortedPrefixes) {
            // First wave: common device assignments (2..35)
            for (i in 2..35) candidateIps.add("$prefix.$i")
            // Second wave: intermediate assignments (36..100)
            for (i in 36..100) candidateIps.add("$prefix.$i")
            // Third wave: higher range (101..254)
            for (i in 101..254) candidateIps.add("$prefix.$i")
        }

        // Probe in parallel batches of 35 to limit socket exhaustion.
        // Duration depends on how many subnets are active and how many
        // addresses time out (350ms connect / 800ms read per probe), so
        // report the real probe count after each batch instead of
        // promising a fixed completion time. Bounds are unchanged:
        // same candidate range, batch size and timeouts as PR 14.
        val batchSize = 35
        val chunks = candidateIps.chunked(batchSize)
        onProgress(
            CompanionDiscoveryProgress(
                phase = CompanionDiscoveryPhase.SUBNET_SCAN,
                checkedAddresses = 0,
                totalAddresses = candidateIps.size,
                subnetPrefix = chunks.firstOrNull()?.firstOrNull()
                    ?.substringBeforeLast('.')
            )
        )
        for ((batchIndex, chunk) in chunks.withIndex()) {
            val deferred = chunk.map { ip ->
                async {
                    probeCompanionAtIp(fastClient, ip, port)
                }
            }
            val results = deferred.awaitAll()
            onProgress(
                CompanionDiscoveryProgress(
                    phase = CompanionDiscoveryPhase.SUBNET_SCAN,
                    checkedAddresses = CompanionDiscoveryPolicy.checkedAfterBatch(
                        batchIndex = batchIndex,
                        batchSize = batchSize,
                        totalAddresses = candidateIps.size
                    ),
                    totalAddresses = candidateIps.size,
                    subnetPrefix = chunk.lastOrNull()?.substringBeforeLast('.')
                )
            )
            val found = results.firstOrNull { it != null }
            if (found != null) {
                return@withContext found
            }
        }
        null
    }

    private fun probeCompanionAtIp(fastClient: OkHttpClient, ip: String, port: Int): DiscoveredCompanion? {
        return try {
            val request = Request.Builder()
                .url("http://$ip:$port/status")
                .get()
                .build()
            fastClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val service = json.optString("service")
                    if (service.contains("claristatus", ignoreCase = true)) {
                        DiscoveredCompanion(
                            ip = ip,
                            name = json.optString("name", "PC Companion"),
                            port = port,
                            isWhatsAppConnected = json.optBoolean("isWhatsAppConnected", false)
                        )
                    } else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Unified auto-finder: tries retried UDP broadcast first; falls back to the
     * parallel HTTP subnet probe. The probe sweeps the last discovered
     * port (see [getServerPort]) with exactly the same bounds as the
     * old :3000 sweep — same subnet range, batch size and timeouts —
     * and a successful find, by either route, records the port for
     * next time.
     */
    suspend fun autoFindCompanion(
        context: Context,
        onProgress: (CompanionDiscoveryProgress) -> Unit = {}
    ): DiscoveredCompanion? = withContext(Dispatchers.IO) {
        val udpResult = discoverCompanionOnLan(onProgress)
        if (udpResult != null) {
            setServerPort(context, udpResult.port)
            return@withContext udpResult
        }

        val scanResult = scanSubnetForCompanion(
            port = getServerPort(context),
            onProgress = onProgress
        )
        if (scanResult != null) {
            setServerPort(context, scanResult.port)
            return@withContext scanResult
        }

        null
    }

    /**
     * POSTs the video to the companion and, on the companion's
     * reply-before-upload contract, waits for the real delivery result.
     *
     * The companion answers `202 Accepted` with a `jobId` as soon as the
     * video body is received — deliberately with no success flag, because
     * the WhatsApp upload has not happened yet. A 202 is therefore never
     * reported as success here: [onJobAccepted] fires with the jobId (so
     * the caller can keep it for re-attach), then this polls
     * `GET /send-status/:jobId` via [pollCompanionSendStatus] and only a
     * terminal `delivered` becomes [Result.success].
     *
     * A non-202 2xx (an older companion that still replies synchronously)
     * keeps the previous behaviour of surfacing its `message` as success.
     * Non-2xx responses keep the existing error mapping.
     */
    suspend fun sendVideoViaCompanion(
        context: Context,
        videoFile: File,
        serverIp: String = getServerIp(context),
        phoneNumber: String = getPhoneNumber(context),
        serverPort: Int = DEFAULT_PORT,
        onJobAccepted: (jobId: String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanPhone = phoneNumber.replace(Regex("\\D"), "")
            if (cleanPhone.isEmpty()) {
                return@withContext Result.failure(Exception("Phone number with country code is required"))
            }

            val url = "http://${serverIp.trim()}:$serverPort/send-hd"
            val requestBody = videoFile.asRequestBody("video/mp4".toMediaType())

            val request = Request.Builder()
                .url(url)
                .header("x-target-phone", cleanPhone)
                .post(requestBody)
                .build()

            // The response is closed before polling starts, so the poll
            // loop never holds the POST connection open.
            val acceptedJobId: String? = client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = try {
                        JSONObject(bodyStr).optString("error", "HTTP error ${response.code}")
                    } catch (_: Exception) {
                        "HTTP error ${response.code}: $bodyStr"
                    }
                    return@withContext Result.failure(Exception(errMsg))
                }

                if (response.code != 202) {
                    val msg = try {
                        JSONObject(bodyStr).optString("message", "Video sent to WhatsApp!")
                    } catch (_: Exception) {
                        "Video sent to WhatsApp!"
                    }
                    return@withContext Result.success(msg)
                }

                // 202: accepted, not delivered. Never surface its message
                // text as a success — only the jobId matters.
                try {
                    JSONObject(bodyStr).optString("jobId").takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                }
            }

            if (acceptedJobId == null) {
                // The PC has the video but gave us nothing to poll. Sending
                // again could duplicate it, so say so plainly.
                return@withContext Result.failure(
                    Exception("PC accepted the video but returned no send job to track. Check WhatsApp before sending again.")
                )
            }

            onJobAccepted(acceptedJobId)
            pollCompanionSendStatus(serverIp, serverPort, acceptedJobId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Single `GET /send-status/:jobId` check (no polling), for restore
     * after process death. Never throws for network problems: they come
     * back as [CompanionSendStatusCheck.Unreachable] so the caller can
     * park the send in a status-unknown state instead of guessing.
     */
    suspend fun checkSendStatusOnce(
        serverIp: String,
        serverPort: Int = DEFAULT_PORT,
        jobId: String
    ): CompanionSendStatusCheck = withContext(Dispatchers.IO) {
        try {
            val encodedJobId = URLEncoder.encode(jobId, "UTF-8")
            val url = "http://${serverIp.trim()}:$serverPort/send-status/$encodedJobId"
            val request = Request.Builder().url(url).get().build()
            pollClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext CompanionSendStatusCheck.UnknownJob
                }
                if (!response.isSuccessful) {
                    return@withContext CompanionSendStatusCheck.Unreachable
                }
                val json = try {
                    JSONObject(response.body?.string().orEmpty())
                } catch (_: Exception) {
                    null
                } ?: return@withContext CompanionSendStatusCheck.Unreachable
                when (json.optString("status")) {
                    "delivered" -> CompanionSendStatusCheck.Delivered(
                        json.optString("message", "Video sent to WhatsApp!")
                            .ifBlank { "Video sent to WhatsApp!" }
                    )
                    "failed" -> CompanionSendStatusCheck.Failed(
                        json.optString("error", "WhatsApp upload failed on PC")
                            .ifBlank { "WhatsApp upload failed on PC" }
                    )
                    "uploading" -> CompanionSendStatusCheck.Uploading
                    else -> CompanionSendStatusCheck.Unreachable
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CompanionSendStatusCheck.Unreachable
        }
    }

    /**
     * Polls `GET /send-status/:jobId` about every 2 seconds for up to
     * about 5 minutes until the companion reports a terminal state:
     * `delivered` -> success with its `message`, `failed` -> failure with
     * its `error`, and 404 (unknown job, e.g. the companion restarted and
     * lost its in-memory jobs) -> failure immediately, per contract.
     *
     * If the window expires while still `uploading`, this fails with
     * [CompanionSendStillUploadingException]. It never re-POSTs: there is
     * no idempotency key, so a re-POST would send the video twice. The
     * caller keeps the jobId and may call this again to resume polling
     * the same job.
     *
     * Transient poll errors (a dropped connection, a non-404 HTTP error,
     * an unrecognised status) do not end the wait; polling continues until
     * the window expires, because the job itself may still deliver.
     */
    suspend fun pollCompanionSendStatus(
        serverIp: String,
        serverPort: Int = DEFAULT_PORT,
        jobId: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val encodedJobId = URLEncoder.encode(jobId, "UTF-8")
        val url = "http://${serverIp.trim()}:$serverPort/send-status/$encodedJobId"
        val deadlineMs = System.currentTimeMillis() + SEND_STATUS_POLL_WINDOW_MS

        while (System.currentTimeMillis() <= deadlineMs) {
            try {
                val request = Request.Builder().url(url).get().build()
                pollClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (response.code == 404) {
                        // Unknown job = failed, stop polling at once.
                        val errMsg = try {
                            JSONObject(bodyStr).optString("error", "Unknown send job")
                        } catch (_: Exception) {
                            "Unknown send job"
                        }
                        return@withContext Result.failure(
                            Exception("$errMsg. Check WhatsApp before sending again.")
                        )
                    }
                    if (response.isSuccessful) {
                        val json = try {
                            JSONObject(bodyStr)
                        } catch (_: Exception) {
                            null
                        }
                        when (json?.optString("status")) {
                            "delivered" -> return@withContext Result.success(
                                json?.optString("message", "Video sent to WhatsApp!")
                                    ?.ifBlank { "Video sent to WhatsApp!" }
                                    ?: "Video sent to WhatsApp!"
                            )
                            "failed" -> return@withContext Result.failure(
                                Exception(
                                    json?.optString("error", "WhatsApp upload failed on PC")
                                        ?.ifBlank { "WhatsApp upload failed on PC" }
                                        ?: "WhatsApp upload failed on PC"
                                )
                            )
                            // "uploading" (or anything unrecognised): keep waiting.
                        }
                    }
                    // Non-404 HTTP errors are treated as transient.
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Transient network error: keep polling until the window ends.
            }

            val remainingMs = deadlineMs - System.currentTimeMillis()
            if (remainingMs <= 0) break
            delay(minOf(SEND_STATUS_POLL_INTERVAL_MS, remainingMs))
        }

        Result.failure(
            CompanionSendStillUploadingException(
                "Still uploading via PC — check WhatsApp before sending again."
            )
        )
    }
}
