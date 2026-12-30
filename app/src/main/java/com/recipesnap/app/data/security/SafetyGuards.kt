package com.recipesnap.app.data.security

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.URI
import java.util.Locale

/**
 * Shared safety utilities protecting SnapRecipe users from:
 * - Cleartext HTTP / MITM downloads
 * - SSRF / local-network probing via pasted links
 * - Decompression bombs (crafted ZIP/GZIP files or QR codes)
 */
object SafetyGuards {

    const val MAX_DOCX_XML_BYTES = 16 * 1024 * 1024
    const val MAX_QR_DECOMPRESSED_BYTES = 256 * 1024
    const val MAX_BACKUP_DECOMPRESSED_BYTES = 50 * 1024 * 1024

    /**
     * Reads at most [maxBytes] from [input], throwing [IllegalArgumentException] if the stream
     * exceeds the limit (prevents OOM crashes from crafted ZIP/GZIP bombs).
     */
    fun readBoundedBytes(
        input: InputStream,
        maxBytes: Int,
        label: String = "File",
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("$label exceeds the maximum safe size limit.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Validates that [uri] uses encrypted HTTPS, has no embedded credentials, and does not
     * target localhost, private LAN ranges, or link-local metadata addresses.
     */
    fun isSafePublicHttpsUri(uri: URI): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https") return false
        if (!uri.userInfo.isNullOrBlank()) return false

        val host = uri.host?.trim()?.lowercase(Locale.ROOT)?.trim('[', ']') ?: return false
        if (host.isEmpty()) return false
        if (isDisallowedHostName(host)) return false

        // Reject raw IP literals pointing to loopback/private/link-local ranges without performing DNS.
        if (looksLikeIpLiteral(host)) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            if (isNonPublicAddress(addr)) return false
        }

        return true
    }

    /**
     * Resolves DNS right before opening a socket and ensures none of the resolved IPs point
     * to loopback, private LAN, multicast, or link-local ranges (blocks DNS rebinding / SSRF).
     */
    fun verifyResolvedHostIsPublic(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).trim('[', ']')
        if (clean.isEmpty() || isDisallowedHostName(clean)) return false
        val addresses = runCatching { InetAddress.getAllByName(clean) }.getOrNull() ?: return false
        if (addresses.isEmpty()) return false
        return addresses.none { isNonPublicAddress(it) }
    }

    private fun isDisallowedHostName(host: String): Boolean {
        return host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".lan") ||
            host.endsWith(".home.arpa") ||
            host == "0.0.0.0" ||
            host == "::" ||
            host == "::1"
    }

    private fun looksLikeIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        return parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.all { it.isDigit() } }
    }

    private fun isNonPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address
        // IPv4 carrier-grade NAT 100.64.0.0/10
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 100 && b1 in 64..127) return true
            if (b0 == 0) return true
        }
        // IPv6 unique local fc00::/7
        if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFE
            if (b0 == 0xFC) return true
        }
        return false
    }
}
