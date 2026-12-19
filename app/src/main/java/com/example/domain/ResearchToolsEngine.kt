package com.example.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * CR v4 Tier 1 Research Depth Tools:
 * - D-1: fetch_url(url) with strict SSRF protection (loopback, RFC1918, link-local,
 *   IPv6 ULA, and CGNAT/Tailscale 100.64.0.0/10), content-type filtering, HTML-to-markdown
 *   cleaning, and 8000-char cap.
 * - D-2: web_search(query) querying DuckDuckGo HTML endpoint with lightweight HTML parsing
 *   (no new dependencies), top-5 capping, and sliding-window rate limiting.
 */
object ResearchToolsEngine {

    const val RESEARCH_USER_AGENT = "ComfyChair/1.0 (research tool)"
    const val MAX_REDIRECTS = 3
    const val FETCH_TIMEOUT_SECONDS = 10L
    const val MAX_CONTENT_CHARS = 8_000
    const val MAX_RAW_READ_BYTES = 512 * 1024 // 512KB safety cap on raw HTTP body
    const val MAX_SEARCH_RESULTS = 5
    const val DEFAULT_DDG_HTML_BASE_URL = "https://html.duckduckgo.com/html/"

    private const val RATE_LIMIT_WINDOW_MS = 3_000L
    private const val RATE_LIMIT_BURST_MAX = 3

    private val ALLOWED_CONTENT_TYPES = setOf(
        "text/html",
        "text/plain",
        "application/json",
        "text/markdown"
    )

    private val searchTimestamps = ArrayDeque<Long>()
    private val rateLimitLock = Any()

    private fun buildClient(timeoutSeconds: Long = FETCH_TIMEOUT_SECONDS): OkHttpClient {
        return OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .build()
    }

    internal fun resetSearchRateLimiterForTest() {
        synchronized(rateLimitLock) {
            searchTimestamps.clear()
        }
    }

    /**
     * Enforces rate-limiting on web_search: allows up to 3 calls per 3s window
     * so rapid back-to-back bursts trigger rate_limited on the 4th+ call within 3s.
     */
    internal fun tryAcquireSearchSlot(nowMs: Long = System.currentTimeMillis()): Boolean {
        synchronized(rateLimitLock) {
            while (searchTimestamps.isNotEmpty() && nowMs - searchTimestamps.first() >= RATE_LIMIT_WINDOW_MS) {
                searchTimestamps.removeFirst()
            }
            if (searchTimestamps.size >= RATE_LIMIT_BURST_MAX) {
                return false
            }
            searchTimestamps.addLast(nowMs)
            return true
        }
    }

    /**
     * Checks whether an [InetAddress] falls within any blocked internal/private/CGNAT range:
     * - Loopback: 127.0.0.0/8, ::1
     * - RFC1918: 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16
     * - Link-local: 169.254.0.0/16, fe80::/10
     * - IPv6 ULA: fc00::/7
     * - CGNAT / Tailscale: 100.64.0.0/10 (100.64.0.0 - 100.127.255.255)
     * - Unspecified / multicast / IPv4-mapped IPv6 equivalents
     */
    fun isBlockedPrivateAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress ||
            address.isSiteLocalAddress ||
            address.isLinkLocalAddress ||
            address.isAnyLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }

        val bytes = address.address
        if (address is Inet4Address && bytes.size == 4) {
            return isBlockedIpv4Bytes(
                bytes[0].toInt() and 0xFF,
                bytes[1].toInt() and 0xFF,
                bytes[2].toInt() and 0xFF,
                bytes[3].toInt() and 0xFF
            )
        }

        if (address is Inet6Address && bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF

            // ::1 loopback or :: unspecified
            val allZeroPrefix = (0..14).all { bytes[it].toInt() == 0 }
            if (allZeroPrefix && (bytes[15].toInt() == 0 || bytes[15].toInt() == 1)) {
                return true
            }
            // IPv6 ULA: fc00::/7 (0xFC or 0xFD)
            if ((b0 and 0xFE) == 0xFC) {
                return true
            }
            // IPv6 link-local: fe80::/10 (0xFE, 0x80..0xBF)
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) {
                return true
            }
            // IPv4-mapped IPv6 (::ffff:a.b.c.d)
            val isV4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                return isBlockedIpv4Bytes(
                    bytes[12].toInt() and 0xFF,
                    bytes[13].toInt() and 0xFF,
                    bytes[14].toInt() and 0xFF,
                    bytes[15].toInt() and 0xFF
                )
            }
        }

        return false
    }

    private fun isBlockedIpv4Bytes(b0: Int, b1: Int, b2: Int, b3: Int): Boolean {
        // 0.0.0.0/8 (this network)
        if (b0 == 0) return true
        // 10.0.0.0/8 (RFC1918)
        if (b0 == 10) return true
        // 100.64.0.0/10 (CGNAT / Tailscale 100.64.0.0 - 100.127.255.255)
        if (b0 == 100 && b1 in 64..127) return true
        // 127.0.0.0/8 (Loopback)
        if (b0 == 127) return true
        // 169.254.0.0/16 (Link-local / cloud metadata)
        if (b0 == 169 && b1 == 254) return true
        // 172.16.0.0/12 (RFC1918)
        if (b0 == 172 && b1 in 16..31) return true
        // 192.168.0.0/16 (RFC1918)
        if (b0 == 192 && b1 == 168) return true
        // 224.0.0.0/4 multicast + 240.0.0.0/4 reserved
        if (b0 >= 224) return true
        // 192.0.0.0/24 IETF protocol assignments & 192.0.2.0/24
        if (b0 == 192 && b1 == 0 && b2 == 0) return true
        // 255.255.255.255 broadcast
        if (b0 == 255 && b1 == 255 && b2 == 255 && b3 == 255) return true
        return false
    }

    /**
     * Validates URL scheme and resolves host DNS to block private/loopback/CGNAT ranges.
     * Returns null if safe, or a JSON error string if rejected.
     */
    fun validatePublicUrl(
        rawUrl: String,
        resolver: (String) -> Array<InetAddress> = { host -> InetAddress.getAllByName(host) },
        allowLoopbackForTest: Boolean = false
    ): Pair<URI?, String?> {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return null to JSONObject().put("error", "invalid_url").put("message", "url is required").toString()
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return null to JSONObject().put("error", "invalid_url").put("message", "Malformed URL").toString()

        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "http" && scheme != "https") {
            return null to JSONObject()
                .put("error", "invalid_scheme")
                .put("scheme", scheme)
                .put("message", "Only http and https URLs are allowed")
                .toString()
        }

        val host = uri.host?.trim()?.trim('[', ']').orEmpty()
        if (host.isBlank()) {
            return null to JSONObject().put("error", "invalid_url").put("message", "Missing hostname").toString()
        }

        val lowerHost = host.lowercase(Locale.US)
        if (!allowLoopbackForTest && (lowerHost == "localhost" || lowerHost.endsWith(".localhost") || lowerHost.endsWith(".local"))) {
            return null to JSONObject()
                .put("error", "private_range_blocked")
                .put("host", host)
                .toString()
        }

        val addresses = try {
            resolver(host)
        } catch (_: UnknownHostException) {
            return null to JSONObject()
                .put("error", "unresolvable_host")
                .put("host", host)
                .toString()
        } catch (_: Exception) {
            return null to JSONObject()
                .put("error", "unresolvable_host")
                .put("host", host)
                .toString()
        }

        if (addresses.isEmpty()) {
            return null to JSONObject()
                .put("error", "unresolvable_host")
                .put("host", host)
                .toString()
        }

        for (addr in addresses) {
            if (allowLoopbackForTest && addr.isLoopbackAddress) continue
            if (isBlockedPrivateAddress(addr)) {
                return null to JSONObject()
                    .put("error", "private_range_blocked")
                    .put("host", host)
                    .toString()
            }
        }

        return uri to null
    }

    /**
     * Executes D-1 `fetch_url(url)` against the public internet.
     */
    suspend fun fetchUrl(
        rawUrl: String,
        resolver: (String) -> Array<InetAddress> = { host -> InetAddress.getAllByName(host) },
        allowLoopbackForTest: Boolean = false,
        timeoutSeconds: Long = FETCH_TIMEOUT_SECONDS
    ): String = withContext(Dispatchers.IO) {
        val client = buildClient(timeoutSeconds)
        var currentUrl = rawUrl.trim()
        var redirectsFollowed = 0

        while (redirectsFollowed <= MAX_REDIRECTS) {
            val (validatedUri, validationError) = validatePublicUrl(
                rawUrl = currentUrl,
                resolver = resolver,
                allowLoopbackForTest = allowLoopbackForTest
            )
            if (validationError != null || validatedUri == null) {
                return@withContext validationError
                    ?: JSONObject().put("error", "invalid_url").toString()
            }

            val request = Request.Builder()
                .url(validatedUri.toASCIIString())
                .get()
                .header("User-Agent", RESEARCH_USER_AGENT)
                .header("Accept", "text/html, text/markdown, text/plain, application/json;q=0.9, */*;q=0.1")
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code in setOf(301, 302, 303, 307, 308)) {
                        val location = response.header("Location")?.trim().orEmpty()
                        if (location.isBlank()) {
                            return@withContext JSONObject()
                                .put("error", "invalid_redirect")
                                .put("status", code)
                                .toString()
                        }
                        if (redirectsFollowed >= MAX_REDIRECTS) {
                            return@withContext JSONObject()
                                .put("error", "too_many_redirects")
                                .put("max_redirects", MAX_REDIRECTS)
                                .toString()
                        }
                        val resolvedNext = runCatching { validatedUri.resolve(location).toASCIIString() }.getOrNull()
                            ?: return@withContext JSONObject()
                                .put("error", "invalid_redirect")
                                .put("location", location)
                                .toString()
                        currentUrl = resolvedNext
                        redirectsFollowed++
                        return@use
                    }

                    val rawContentType = response.header("Content-Type").orEmpty()
                    val mimeType = rawContentType
                        .substringBefore(';')
                        .trim()
                        .lowercase(Locale.US)
                    if (mimeType !in ALLOWED_CONTENT_TYPES) {
                        // Do NOT read body for unsupported content types
                        return@withContext JSONObject()
                            .put("error", "unsupported_content_type")
                            .put("content_type", rawContentType.ifBlank { "unknown" })
                            .put("status", code)
                            .toString()
                    }

                    val rawText = readBoundedBody(response.body)
                    val processed = if (mimeType == "text/html") {
                        extractReadableTextFromHtml(rawText, validatedUri)
                    } else {
                        rawText.trim()
                    }

                    val totalChars = processed.length
                    val truncated = totalChars > MAX_CONTENT_CHARS
                    val finalContent = if (truncated) processed.take(MAX_CONTENT_CHARS) else processed

                    return@withContext JSONObject().apply {
                        put("ok", code in 200..299)
                        put("status", code)
                        put("url", validatedUri.toASCIIString())
                        put("content_type", mimeType)
                        put("content", finalContent)
                        put("truncated", truncated)
                        put("total_chars", totalChars)
                    }.toString()
                }
            } catch (_: SocketTimeoutException) {
                return@withContext JSONObject()
                    .put("error", "timeout")
                    .put("timeout_seconds", timeoutSeconds)
                    .toString()
            } catch (e: InterruptedIOException) {
                return@withContext JSONObject()
                    .put("error", "timeout")
                    .put("detail", e.message ?: "Request timed out")
                    .toString()
            } catch (e: UnknownHostException) {
                return@withContext JSONObject()
                    .put("error", "unresolvable_host")
                    .put("detail", e.message ?: "Unknown host")
                    .toString()
            } catch (e: Exception) {
                return@withContext JSONObject()
                    .put("error", "fetch_failed")
                    .put("detail", e.message ?: e::class.java.simpleName)
                    .toString()
            }
        }
        JSONObject()
            .put("error", "too_many_redirects")
            .put("max_redirects", MAX_REDIRECTS)
            .toString()
    }

    /**
     * Executes D-2 `web_search(query)` against DuckDuckGo HTML search endpoint.
     */
    suspend fun webSearch(
        query: String,
        baseUrl: String = DEFAULT_DDG_HTML_BASE_URL,
        nowMs: Long = System.currentTimeMillis(),
        allowLoopbackForTest: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val cleanedQuery = query.trim()
        if (cleanedQuery.isBlank()) {
            return@withContext JSONObject()
                .put("error", "invalid_query")
                .put("message", "query is required")
                .toString()
        }

        if (!tryAcquireSearchSlot(nowMs)) {
            return@withContext JSONObject()
                .put("error", "rate_limited")
                .put("query", cleanedQuery)
                .put("retry_after_seconds", 3)
                .toString()
        }

        val encoded = URLEncoder.encode(cleanedQuery, "UTF-8")
        val separator = if (baseUrl.contains("?")) "&" else "?"
        val targetUrl = "${baseUrl}${separator}q=$encoded"

        val (_, validationError) = validatePublicUrl(
            rawUrl = targetUrl,
            allowLoopbackForTest = allowLoopbackForTest
        )
        if (validationError != null) {
            return@withContext validationError
        }

        val client = buildClient(FETCH_TIMEOUT_SECONDS)
        val request = Request.Builder()
            .url(targetUrl)
            .get()
            .header("User-Agent", RESEARCH_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (response.code == 429 || response.code == 403 || response.code == 202) {
                    return@withContext JSONObject()
                        .put("error", "rate_limited")
                        .put("status", response.code)
                        .put("query", cleanedQuery)
                        .toString()
                }
                if (!response.isSuccessful) {
                    return@withContext JSONObject()
                        .put("error", "search_http_error")
                        .put("status", response.code)
                        .put("query", cleanedQuery)
                        .toString()
                }

                val html = readBoundedBody(response.body)
                val parsedResults = parseDuckDuckGoHtml(html).take(MAX_SEARCH_RESULTS)
                val resultsArray = JSONArray()
                parsedResults.forEach { item ->
                    resultsArray.put(
                        JSONObject().apply {
                            put("title", item.title)
                            put("url", item.url)
                            put("snippet", item.snippet)
                        }
                    )
                }

                return@withContext JSONObject().apply {
                    put("found", parsedResults.isNotEmpty())
                    put("query", cleanedQuery)
                    put("results", resultsArray)
                }.toString()
            }
        } catch (_: SocketTimeoutException) {
            return@withContext JSONObject()
                .put("error", "timeout")
                .put("query", cleanedQuery)
                .toString()
        } catch (_: InterruptedIOException) {
            return@withContext JSONObject()
                .put("error", "timeout")
                .put("query", cleanedQuery)
                .toString()
        } catch (e: Exception) {
            return@withContext JSONObject()
                .put("error", "search_failed")
                .put("query", cleanedQuery)
                .put("detail", e.message ?: e::class.java.simpleName)
                .toString()
        }
    }

    data class SearchResultItem(
        val title: String,
        val url: String,
        val snippet: String
    )

    /**
     * Lightweight HTML parser for DuckDuckGo's HTML endpoint (`html.duckduckgo.com/html/`).
     * Handles both standard `result__a` / `result__snippet` and Lite `result-link` / `result-snippet` markup.
     */
    fun parseDuckDuckGoHtml(html: String): List<SearchResultItem> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<SearchResultItem>()

        // Match primary DuckDuckGo HTML links (<a ... class="...result__a..." href="...">Title</a>)
        val anchorRegex = Regex(
            """<a\b[^>]*class\s*=\s*["'][^"']*\b(?:result__a|result-link)\b[^"']*["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val hrefRegex = Regex(
            """\bhref\s*=\s*(?:"([^"]*)"|'([^']*)')""",
            RegexOption.IGNORE_CASE
        )
        val snippetRegex = Regex(
            """<(?:a|div|span|td)\b[^>]*class\s*=\s*["'][^"']*\b(?:result__snippet|result-snippet)\b[^"']*["'][^>]*>(.*?)</(?:a|div|span|td)>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        val anchorMatches = anchorRegex.findAll(html).toList()
        for (i in anchorMatches.indices) {
            if (results.size >= MAX_SEARCH_RESULTS) break
            val match = anchorMatches[i]
            val fullTag = match.value
            val hrefMatch = hrefRegex.find(fullTag)
            val rawHref = hrefMatch?.groups?.get(1)?.value
                ?: hrefMatch?.groups?.get(2)?.value
                ?: ""
            val resolvedUrl = unwrapDuckDuckGoUrl(decodeHtmlEntities(rawHref).trim())
            if (resolvedUrl.isBlank() || resolvedUrl.startsWith("javascript:", ignoreCase = true)) {
                continue
            }

            val title = collapseWhitespace(decodeHtmlEntities(stripAllTags(match.groupValues[1])))
            if (title.isBlank()) continue

            // Search for snippet between this anchor and the next anchor (bounded slice)
            val sliceStart = match.range.last + 1
            val sliceEnd = if (i + 1 < anchorMatches.size) {
                anchorMatches[i + 1].range.first
            } else {
                minOf(html.length, sliceStart + 2500)
            }
            val window = if (sliceStart < sliceEnd) html.substring(sliceStart, sliceEnd) else ""
            val snippetMatch = snippetRegex.find(window)
            val snippet = snippetMatch?.let {
                collapseWhitespace(decodeHtmlEntities(stripAllTags(it.groupValues[1])))
            }.orEmpty()

            results.add(SearchResultItem(title = title, url = resolvedUrl, snippet = snippet))
        }

        return results
    }

    internal fun unwrapDuckDuckGoUrl(rawHref: String): String {
        if (rawHref.isBlank()) return ""
        val normalized = if (rawHref.startsWith("//")) "https:$rawHref" else rawHref
        val uddgIndex = normalized.indexOf("uddg=")
        if (uddgIndex >= 0) {
            val after = normalized.substring(uddgIndex + 5).substringBefore('&')
            return runCatching { URLDecoder.decode(after, "UTF-8") }.getOrDefault(normalized)
        }
        return normalized
    }

    /**
     * Strips boilerplate HTML tags (script, style, nav, header, footer, aside, svg),
     * preserves inline anchor links as `[text](url)`, decodes entities, and collapses whitespace.
     */
    fun extractReadableTextFromHtml(html: String, baseUri: URI? = null): String {
        if (html.isBlank()) return ""
        var text = html

        // Remove HTML comments
        text = text.replace(Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL)), " ")

        // Strip non-content container elements completely
        val stripTags = listOf("script", "style", "noscript", "nav", "header", "footer", "aside", "svg")
        for (tag in stripTags) {
            text = text.replace(
                Regex("<$tag\\b[^>]*>.*?</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                "\n"
            )
            // Self-closing svg/script remnants
            text = text.replace(
                Regex("<$tag\\b[^>]*/\\s*>", setOf(RegexOption.IGNORE_CASE)),
                " "
            )
        }

        // Convert <a href="...">label</a> to [label](url)
        val anchorPattern = Regex(
            """<a\b([^>]*)>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val hrefPattern = Regex("""\bhref\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        text = anchorPattern.replace(text) { m ->
            val attrs = m.groupValues[1]
            val innerText = collapseWhitespace(decodeHtmlEntities(stripAllTags(m.groupValues[2])))
            val hrefMatch = hrefPattern.find(attrs)
            val rawHref = (hrefMatch?.groups?.get(1)?.value ?: hrefMatch?.groups?.get(2)?.value ?: "").trim()
            if (innerText.isBlank()) {
                ""
            } else if (rawHref.isBlank() || rawHref.startsWith("#") || rawHref.startsWith("javascript:", ignoreCase = true)) {
                innerText
            } else {
                val resolvedHref = if (baseUri != null) {
                    runCatching { baseUri.resolve(decodeHtmlEntities(rawHref)).toASCIIString() }
                        .getOrDefault(rawHref)
                } else {
                    decodeHtmlEntities(rawHref)
                }
                "[$innerText]($resolvedHref)"
            }
        }

        // Preserve logical line breaks for block-level tags
        text = text.replace(
            Regex("""</?(?:p|div|br|li|ul|ol|h[1-6]|tr|section|article|main|blockquote|pre)\b[^>]*>""", RegexOption.IGNORE_CASE),
            "\n"
        )

        // Strip remaining HTML tags
        text = stripAllTags(text)
        text = decodeHtmlEntities(text)

        // Collapse whitespace while keeping clean paragraph breaks
        val cleanedLines = text.lines()
            .map { it.replace(Regex("[\\t\\x0B\\f\\r ]+"), " ").trim() }
        val sb = StringBuilder()
        var previousBlank = true
        for (line in cleanedLines) {
            if (line.isBlank()) {
                if (!previousBlank) {
                    sb.append("\n")
                    previousBlank = true
                }
            } else {
                if (sb.isNotEmpty() && !sb.endsWith("\n")) {
                    sb.append("\n")
                }
                sb.append(line)
                previousBlank = false
            }
        }
        return sb.toString().trim()
    }

    private fun stripAllTags(input: String): String {
        return input.replace(Regex("<[^>]+>", RegexOption.DOT_MATCHES_ALL), " ")
    }

    private fun collapseWhitespace(input: String): String {
        return input.replace(Regex("\\s+"), " ").trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        var decoded = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")

        decoded = Regex("&#(\\d+);").replace(decoded) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 32..0x10FFFF) {
                runCatching { String(Character.toChars(code)) }.getOrDefault(m.value)
            } else {
                " "
            }
        }
        decoded = Regex("&#x([0-9a-fA-F]+);").replace(decoded) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 32..0x10FFFF) {
                runCatching { String(Character.toChars(code)) }.getOrDefault(m.value)
            } else {
                " "
            }
        }
        return decoded
    }

    private fun readBoundedBody(body: okhttp3.ResponseBody?): String {
        if (body == null) return ""
        val source = body.source()
        source.request(MAX_RAW_READ_BYTES.toLong())
        val buffer = source.buffer.clone()
        val byteCount = minOf(buffer.size, MAX_RAW_READ_BYTES.toLong())
        val bytes = buffer.readByteArray(byteCount)
        return bytes.toString(Charsets.UTF_8)
    }
}
