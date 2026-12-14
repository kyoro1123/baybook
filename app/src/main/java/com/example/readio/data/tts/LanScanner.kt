package com.example.readio.data.tts

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finding the reading server on the network the phone is already on.
 *
 * A subnet sweep rather than mDNS, for one practical reason: home access points very
 * often block multicast between wireless clients, and when they do, service discovery
 * simply never answers — with nothing to show for it but a spinner. Two hundred and
 * fifty-four probes are inelegant and they always work.
 *
 * The probe is `/discover`, which is unauthenticated of necessity — it is how a phone
 * holding no token finds the server that would give it one — and which names the
 * service so that whatever else happens to answer on this port is not mistaken for it.
 */
@Singleton
class LanScanner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    http: OkHttpClient,
) {
    /** The app's client with probe-length timeouts: same pool and dispatcher, no second stack. */
    private val probe = http.newBuilder()
        .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /** Every address on this subnet that answers as a reading server. */
    suspend fun scan(port: Int = DEFAULT_PORT): List<String> = withContext(Dispatchers.IO) {
        val hosts = hostsOnThisSubnet() ?: return@withContext emptyList()
        coroutineScope {
            hosts.chunked(CONCURRENCY).flatMap { batch ->
                batch.map { host -> async { host.takeIf { answers(it, port) } } }.awaitAll()
            }
        }.filterNotNull().map { "http://$it:$port" }
    }

    /**
     * The addresses worth probing.
     *
     * Capped at a /24 even when the interface claims something wider: a /16 is sixty-five
     * thousand probes, and no home network puts the reading server outside the phone's
     * own /24 anyway.
     */
    private fun hostsOnThisSubnet(): List<String>? {
        val link = context.getSystemService(ConnectivityManager::class.java)
            ?.let { it.getLinkProperties(it.activeNetwork) }
            ?: return null
        val self = link.linkAddresses.firstOrNull { it.isUsableIpv4() } ?: return null
        val octets = self.address.address.map { it.toInt() and 0xFF }
        val prefix = "${octets[0]}.${octets[1]}.${octets[2]}"
        return (1..254).map { "$prefix.$it" }.filterNot { it == self.address.hostAddress }
    }

    private fun LinkAddress.isUsableIpv4(): Boolean =
        address is Inet4Address && !address.isLoopbackAddress && prefixLength >= 16

    private fun answers(host: String, port: Int): Boolean = runCatching {
        probe.newCall(Request.Builder().url("http://$host:$port/discover").get().build())
            .execute()
            .use { it.isSuccessful && it.body?.string()?.contains(SERVICE_NAME) == true }
    }.getOrDefault(false)

    private companion object {
        const val DEFAULT_PORT = 8090
        const val SERVICE_NAME = "readio-tts"
        const val PROBE_TIMEOUT_MS = 400L
        /** Wide enough to sweep a /24 in about a second, narrow enough not to flood. */
        const val CONCURRENCY = 32
    }
}
