package com.v2ray.ang.util

import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.LOOPBACK
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.UrlContentRequest
import okhttp3.Credentials
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.IDN
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MalformedURLException
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.util.concurrent.TimeUnit

object HttpUtil {

    /** The user agent this client sends when a profile sets none. */
    val DEFAULT_USER_AGENT: String = "v2rayNG/${BuildConfig.VERSION_NAME}"

    /** Body type of the JSON posts this client sends. */
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * A desktop Chrome user agent.
     *
     * Some panels decide what to publish by user agent: a browser receives the subscription with
     * its account headers, a client agent receives the bare profile. The reference app requests
     * with a browser agent for that reason, so a read that finds no account headers retries here.
     */
    const val BROWSER_USER_AGENT: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"


    /**
     * Converts the domain part of a URL string to its IDN (Punycode, ASCII Compatible Encoding) format.
     *
     * For example, a URL like "https://例子.中国/path" will be converted to "https://xn--fsqu00a.xn--fiqs8s/path".
     *
     * @param str The URL string to convert (can contain non-ASCII characters in the domain).
     * @return The URL string with the domain part converted to ASCII-compatible (Punycode) format.
     */
    fun toIdnUrl(str: String): String {
        val url = URL(str)
        val host = url.host
        val asciiHost = IDN.toASCII(url.host, IDN.ALLOW_UNASSIGNED)
        if (host != asciiHost) {
            return str.replace(host, asciiHost)
        } else {
            return str
        }
    }

    /**
     * Converts a Unicode domain name to its IDN (Punycode, ASCII Compatible Encoding) format.
     * If the input is an IP address or already an ASCII domain, returns the original string.
     *
     * @param domain The domain string to convert (can include non-ASCII internationalized characters).
     * @return The domain in ASCII-compatible (Punycode) format, or the original string if input is an IP or already ASCII.
     */
    fun toIdnDomain(domain: String): String {
        // Return as is if it's a pure IP address (IPv4 or IPv6)
        if (Utils.isPureIpAddress(domain)) {
            return domain
        }

        // Return as is if already ASCII (English domain or already punycode)
        if (domain.all { it.code < 128 }) {
            return domain
        }

        // Otherwise, convert to ASCII using IDN
        return IDN.toASCII(domain, IDN.ALLOW_UNASSIGNED)
    }

    /**
     * Resolves a hostname to an IP address, returns original input if it's already an IP
     *
     * @param host The hostname or IP address to resolve
     * @param ipv6Preferred Whether to prefer IPv6 addresses, defaults to false
     * @return The resolved IP address or the original input (if it's already an IP or resolution fails)
     */
    fun resolveHostToIP(host: String, ipv6Preferred: Boolean = false): List<String>? {
        try {
            // If it's already an IP address, return it as a list
            if (Utils.isPureIpAddress(host)) {
                return null
            }

            // Get all IP addresses
            val addresses = InetAddress.getAllByName(host)
            if (addresses.isEmpty()) {
                return null
            }

            // Sort addresses based on preference
            val sortedAddresses = if (ipv6Preferred) {
                addresses.sortedWith(compareByDescending { it is Inet6Address })
            } else {
                addresses.sortedWith(compareBy { it is Inet6Address })
            }

            val ipList = sortedAddresses.mapNotNull { it.hostAddress }

            LogUtil.i(AppConfig.TAG, "Resolved IPs for $host: ${ipList.joinToString()}")

            return ipList
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to resolve host to IP", e)
            return null
        }
    }


    /**
     * Retrieves the content of a URL as a string.
     *
     * @param url The URL to fetch content from.
     * @param timeout The timeout value in milliseconds.
     * @param httpPort The HTTP port to use.
     * @return The content of the URL as a string.
     */
    fun getUrlContent(request: UrlContentRequest): String? {
        val url = request.url ?: return null
        val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = true)
        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Connection", "close")
        if (request.httpPort != 0 && !request.proxyUsername.isNullOrBlank() && !request.proxyPassword.isNullOrBlank()) {
            requestBuilder.header("Proxy-Authorization", Credentials.basic(request.proxyUsername, request.proxyPassword))
        }
        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "Failed to get URL content, code=${response.code}")
                    return null
                }
                return response.body?.string()
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to get URL content", e)
        }
        return null
    }

    /** Reads the public package-name rows from Appwrite without embedding a server API key. */
    fun getAppwritePackageRows(
        url: String,
        projectId: String,
        packageNames: List<String>,
        timeout: Int = 5000,
        httpPort: Int = 0,
        proxyUsername: String? = null,
        proxyPassword: String? = null
    ): String? {
        if (packageNames.isEmpty()) return null
        val requestUrl = runCatching {
            url.toHttpUrl().newBuilder()
                .addQueryParameter(
                    "queries[]",
                    JsonUtil.toJson(mapOf("method" to "select", "values" to listOf("packageName")))
                )
                .addQueryParameter(
                    "queries[]",
                    JsonUtil.toJson(
                        mapOf("method" to "equal", "attribute" to "packageName", "values" to packageNames)
                    )
                )
                .addQueryParameter(
                    "queries[]",
                    JsonUtil.toJson(mapOf("method" to "limit", "values" to listOf(packageNames.size)))
                )
                .build()
        }.getOrNull() ?: return null
        val client = buildOkHttpClient(timeout, httpPort, proxyUsername, proxyPassword, followRedirects = true)
        val request = Request.Builder()
            .url(requestUrl)
            .get()
            .header("Connection", "close")
            .header("X-Appwrite-Project", projectId)
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "Failed to read Appwrite package list, code=${response.code}")
                    return null
                }
                response.body?.string()
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to read Appwrite package list", e)
            null
        }
    }

    /**
     * Creates an Appwrite Function execution and reports whether the Function accepted it.
     *
     * Appwrite returns HTTP 201 when it creates the execution record, even if the Function itself
     * returns an error. Require `responseStatusCode == 200` in the execution body so failed writes
     * remain pending and can be retried by the per-app selection collector.
     */
    fun postAppwriteFunctionExecution(
        url: String,
        body: String,
        projectId: String,
        timeout: Int = 8000,
        httpPort: Int = 0,
        proxyUsername: String? = null,
        proxyPassword: String? = null
    ): Boolean {
        if (url.isBlank()) return false
        val client = buildOkHttpClient(timeout, httpPort, proxyUsername, proxyPassword, followRedirects = true)
        val requestBuilder = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .header("Connection", "close")
            .header("X-Appwrite-Project", projectId)
        if (httpPort != 0 && !proxyUsername.isNullOrBlank() && !proxyPassword.isNullOrBlank()) {
            requestBuilder.header("Proxy-Authorization", Credentials.basic(proxyUsername, proxyPassword))
        }
        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val executionBody = response.body?.string()
                val functionStatusCode = JsonUtil.parseString(executionBody)
                    ?.get("responseStatusCode")
                    ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
                    ?.asInt
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "Appwrite execution request failed, code=${response.code}")
                } else if (functionStatusCode != 200) {
                    LogUtil.w(
                        AppConfig.TAG,
                        "Appwrite Function rejected the payload, code=$functionStatusCode"
                    )
                }
                response.isSuccessful && isAppwriteExecutionAccepted(executionBody)
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to create Appwrite Function execution", e)
            false
        }
    }

    internal fun isAppwriteExecutionAccepted(executionBody: String?): Boolean =
        JsonUtil.parseString(executionBody)
            ?.get("responseStatusCode")
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
            ?.asInt == 200

    /**
     * Uploads one small JSON document using the same multipart contract as unicanta's ImageBed.
     * The caller chooses the object name; the server returns success only after accepting the file.
     */
    fun uploadMultipartFile(
        url: String,
        token: String,
        folder: String,
        fileName: String,
        bytes: ByteArray,
        contentType: String = "application/json",
        overwrite: Boolean = false,
        timeout: Int = 10000,
        httpPort: Int = 0,
        proxyUsername: String? = null,
        proxyPassword: String? = null
    ): Boolean {
        if (url.isBlank() || token.isBlank() || fileName.isBlank() || bytes.isEmpty()) return false
        val fileBody = bytes.toRequestBody(contentType.toMediaType())
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("uid", token)
            .addFormDataPart("folder", folder)
            .addFormDataPart("fileName", fileName)
            .addFormDataPart("overwrite", if (overwrite) "1" else "0")
            .addFormDataPart("file", fileName, fileBody)
            .build()
        val client = buildOkHttpClient(timeout, httpPort, proxyUsername, proxyPassword, followRedirects = true)
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("Connection", "close")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "ImageBed upload rejected, code=${response.code}")
                }
                response.isSuccessful
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "ImageBed upload failed", e)
            false
        }
    }

    /**
     * Retrieves the content of a URL as a string with a custom User-Agent header.
     *
     * @param url The URL to fetch content from.
     * @param timeout The timeout value in milliseconds.
     * @param httpPort The HTTP port to use.
     * @param onResponseHeaders Receives the headers of the successful response that produced the returned content.
     * @return The content of the URL as a string.
     * @throws IOException If an I/O error occurs.
     */
    @Throws(IOException::class)
    fun getUrlContentWithUserAgent(
        request: UrlContentRequest,
        onResponseHeaders: ((Headers) -> Unit)? = null
    ): String {
        var currentUrl = request.url
        var redirects = 0
        val maxRedirects = 3

        // Store origin
        val originalUrl = requireNotNull(request.url).toHttpUrl()
        val headersMap = JsonUtil.parseHeadersToMap(request.requestHeaders)

        while (redirects++ < maxRedirects) {
            if (currentUrl == null) continue
            val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = false)
            val finalUserAgent = if (request.userAgent.isNullOrBlank()) {
                "v2rayNG/${BuildConfig.VERSION_NAME}"
            } else {
                request.userAgent
            }
            val requestBuilder = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-agent", finalUserAgent)
                .header("Connection", "close")

            val targetUrl = currentUrl.toHttpUrl()
            val sameOrigin =
                targetUrl.scheme == originalUrl.scheme &&
                targetUrl.host == originalUrl.host &&
                targetUrl.port == originalUrl.port

            if (sameOrigin) {
                applyEmbeddedBasicAuthHeader(currentUrl, requestBuilder)

                for ((key, value) in headersMap) {
                    LogUtil.d(AppConfig.TAG, "Adding custom header: $key")
                    try {
                        requestBuilder.header(key, value)
                    } catch (_: IllegalArgumentException) {
                    }
                }
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isRedirect -> {
                        val location = response.header("Location")
                        if (location.isNullOrEmpty()) {
                            throw IOException("Redirect location not found")
                        }
                        val nextUrl = resolveLocation(currentUrl, location)
                            ?.toHttpUrlOrNull()
                            ?: throw IOException("Failed to resolve redirect location")

                        if (targetUrl.isHttps && !nextUrl.isHttps) {
                            throw IOException("HTTPS to HTTP redirect is not allowed")
                        }

                        currentUrl = nextUrl.toString()
                        continue
                    }

                    response.isSuccessful -> {
                        onResponseHeaders?.invoke(response.headers)
                        return response.body?.string() ?: ""
                    }

                    else -> {
                        throw IOException("Request failed with status code ${response.code}")
                    }
                }
            }
        }
        throw IOException("Too many redirects")
    }

    /**
     * Reads the headers of a subscription URL and drops its body unread.
     *
     * Account information (traffic, expiry, support link) travels in response headers, so a
     * refresh that only wants those must not pull the profile again: closing the body keeps a
     * large subscription from costing bandwidth every time the list is opened.
     *
     * Panels often answer the subscription URL with a 302 to a CDN or an object store, and some of
     * them put the account headers on that first hop only. Every hop is therefore inspected, not
     * just the last one.
     */
    @Throws(IOException::class)
    fun fetchResponseHeaders(request: UrlContentRequest): HttpHeaderSnapshot? {
        var currentUrl = request.url
        var redirects = 0
        val maxRedirects = 3
        val originalUrl = requireNotNull(request.url).toHttpUrl()
        val headersMap = JsonUtil.parseHeadersToMap(request.requestHeaders)
        val hops = mutableListOf<Int>()
        var accountHeaders: String? = null

        while (redirects++ < maxRedirects) {
            if (currentUrl == null) continue
            val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = false)
            val finalUserAgent = if (request.userAgent.isNullOrBlank()) {
                "v2rayNG/${BuildConfig.VERSION_NAME}"
            } else {
                request.userAgent
            }
            val requestBuilder = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-agent", finalUserAgent)
                .header("Connection", "close")

            val targetUrl = currentUrl.toHttpUrl()
            val sameOrigin =
                targetUrl.scheme == originalUrl.scheme &&
                targetUrl.host == originalUrl.host &&
                targetUrl.port == originalUrl.port

            if (sameOrigin) {
                applyEmbeddedBasicAuthHeader(currentUrl, requestBuilder)

                for ((key, value) in headersMap) {
                    try {
                        requestBuilder.header(key, value)
                    } catch (_: IllegalArgumentException) {
                    }
                }
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                hops += response.code
                if (accountHeaders == null) {
                    accountHeaders = response.header(ACCOUNT_INFO_HEADER)
                }
                when {
                    response.isRedirect -> {
                        val location = response.header("Location")
                        if (location.isNullOrEmpty()) {
                            throw IOException("Redirect location not found")
                        }
                        val nextUrl = resolveLocation(currentUrl, location)
                            ?.toHttpUrlOrNull()
                            ?: throw IOException("Failed to resolve redirect location")

                        if (targetUrl.isHttps && !nextUrl.isHttps) {
                            throw IOException("HTTPS to HTTP redirect is not allowed")
                        }

                        currentUrl = nextUrl.toString()
                        continue
                    }

                    response.isSuccessful -> return HttpHeaderSnapshot(
                        accountInfo = accountHeaders,
                        headers = response.headers,
                        hops = hops.toList()
                    )

                    else -> {
                        throw IOException("Request failed with status code ${response.code}")
                    }
                }
            }
        }
        throw IOException("Too many redirects")
    }

    private fun applyEmbeddedBasicAuthHeader(rawUrl: String, requestBuilder: Request.Builder) {
        val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return
        parsed.userInfo?.let { userInfo ->
            val colon = userInfo.indexOf(':')
            val user = runCatching {
                Utils.decodeURIComponent(if (colon >= 0) userInfo.substring(0, colon) else userInfo)
            }.getOrDefault(if (colon >= 0) userInfo.substring(0, colon) else userInfo)
            val pass = runCatching {
                Utils.decodeURIComponent(if (colon >= 0) userInfo.substring(colon + 1) else "")
            }.getOrDefault(if (colon >= 0) userInfo.substring(colon + 1) else "")
            requestBuilder.header("Authorization", Credentials.basic(user, pass))
        }
    }

    private fun buildOkHttpClient(
        timeout: Int,
        httpPort: Int,
        proxyUsername: String?,
        proxyPassword: String?,
        followRedirects: Boolean
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(timeout.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeout.toLong(), TimeUnit.MILLISECONDS)
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)

        if (httpPort != 0) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, httpPort)))
            if (!proxyUsername.isNullOrBlank() && !proxyPassword.isNullOrBlank()) {
                builder.proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) {
                        null
                    } else {
                        response.request.newBuilder()
                            .header("Proxy-Authorization", Credentials.basic(proxyUsername, proxyPassword))
                            .build()
                    }
                }
            }
        }

        return builder.build()
    }

    private fun resolveLocation(baseUrl: String, raw: String): String? {
        return try {
            val locUri = URI(raw)
            val baseUri = URI(baseUrl)
            val resolved = if (locUri.isAbsolute) locUri else baseUri.resolve(locUri)
            resolved.toURL().toString()
        } catch (_: Exception) {
            try {
                URL(raw).toString()
            } catch (_: MalformedURLException) {
                try {
                    URL(URL(baseUrl), raw).toString()
                } catch (_: MalformedURLException) {
                    null
                }
            }
        }
    }

    fun downloadToFile(
        request: UrlContentRequest,
        targetFile: File
    ): Boolean {
        val url = request.url ?: return false
        val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = true)
        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Connection", "close")
        if (request.httpPort != 0 && !request.proxyUsername.isNullOrBlank() && !request.proxyPassword.isNullOrBlank()) {
            requestBuilder.header("Proxy-Authorization", Credentials.basic(request.proxyUsername, request.proxyPassword))
        }

        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "Failed to download file, code=${response.code}, url=$url")
                    return false
                }
                val body = response.body ?: return false
                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                true
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to download file: $url", e)
            false
        }
    }
}

/** Header name subscription panels use for the account numbers (upload/download/total/expire). */
private const val ACCOUNT_INFO_HEADER = "Subscription-Userinfo"

/**
 * What one subscription url answered across its redirect chain.
 *
 * @param accountInfo first `Subscription-Userinfo` value seen on any hop; some panels attach it
 * to the redirect that precedes the CDN response rather than to the response carrying the profile.
 * @param headers headers of the final response, which carry `Profile-Title` and the support links.
 * @param hops status code of every hop, so a redirect chain can be read back from the log.
 */
data class HttpHeaderSnapshot(
    val accountInfo: String?,
    val headers: Headers,
    val hops: List<Int>,
)
