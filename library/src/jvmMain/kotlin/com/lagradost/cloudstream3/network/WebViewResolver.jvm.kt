package com.lagradost.cloudstream3.network

import com.lagradost.cloudstream3.mvvm.debugException
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.nicehttp.requestCreator
import kotlinx.coroutines.delay
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * When used as Interceptor additionalUrls cannot be returned, use WebViewResolver(...).resolveUsingWebView(...)
 * @param interceptUrl will stop the WebView when reaching this url.
 * @param additionalUrls this will make resolveUsingWebView also return all other requests matching the list of Regex.
 * @param userAgent if null then will use the default user agent
 * @param useOkhttp will try to use the okhttp client as much as possible, but this might cause some requests to fail. Disable for cloudflare.
 * @param script pass custom js to execute
 * @param scriptCallback will be called with the result from custom js
 * @param timeout close webview after timeout
 * */
actual class WebViewResolver actual constructor(
    private val interceptUrl: Regex,
    private val additionalUrls: List<Regex>,
    private val userAgent: String?,
    private val useOkhttp: Boolean,
    private val script: String?,
    private val scriptCallback: ((String) -> Unit)?,
    private val timeout: Long
) :
    Interceptor {

    /**
     * A provider that answers 403 is usually behind a challenge. The page is opened in
     * the browser once, its cookies are taken, and the request is made again with them.
     * If the browser is unavailable the original answer is returned untouched.
     */
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (response.code != 403 && response.code != 503) return response
        if (!JcefBrowserEngine.available) return response

        val session = JcefBrowserEngine.open(request.url.toString(), userAgent) ?: return response
        val deadline = System.currentTimeMillis() + minOf(timeout, 15_000L)

        try {
            while (System.currentTimeMillis() < deadline) {
                if (JcefBrowserEngine.snapshot(session).any { interceptUrl.containsMatchIn(it.url) }) break
                Thread.sleep(300)
            }
        } finally {
            val cookie = cookieHeader(JcefBrowserEngine.cookies())
            JcefBrowserEngine.close(session)
            runCatching { response.close() }

            if (cookie.isBlank()) return chain.proceed(request)

            return chain.proceed(
                request.newBuilder().header("Cookie", cookie).build()
            )
        }
    }

    actual companion object {
        actual val DEFAULT_TIMEOUT = 60_000L
        actual var webViewUserAgent: String? = null
    }

    actual suspend fun resolveUsingWebView(
        url: String,
        referer: String?,
        method: String,
        requestCallBack: (Request) -> Boolean,
    ): Pair<Request?, List<Request>> =
        resolveUsingWebView(url, referer, emptyMap(), method, requestCallBack)

    actual suspend fun resolveUsingWebView(
        url: String,
        referer: String?,
        headers: Map<String, String>,
        method: String,
        requestCallBack: (Request) -> Boolean
    ): Pair<Request?, List<Request>> {
        return try {
            resolveUsingWebView(
                requestCreator(method, url, referer = referer, headers = headers), requestCallBack
            )
        } catch (e: java.lang.IllegalArgumentException) {
            logError(e)
            debugException { "ILLEGAL URL IN resolveUsingWebView!" }
            return null to emptyList()
        }
    }

    actual suspend fun resolveUsingWebView(
        request: Request,
        requestCallBack: (Request) -> Boolean
    ): Pair<Request?, List<Request>> {
        if (!JcefBrowserEngine.available) {
            logError(IllegalStateException("No browser is available in this build."))
            return null to emptyList()
        }

        val session = JcefBrowserEngine.open(request.url.toString(), userAgent) ?: return null to emptyList()
        val extra = mutableListOf<Request>()
        var found: Request? = null

        try {
            val deadline = System.currentTimeMillis() + timeout
            var cookie = ""

            while (System.currentTimeMillis() < deadline) {
                delay(300)
                cookie = cookieHeader(JcefBrowserEngine.cookies())

                for (seen in JcefBrowserEngine.snapshot(session)) {
                    if (additionalUrls.any { it.containsMatchIn(seen.url) } &&
                        extra.none { it.url.toString() == seen.url }
                    ) {
                        extra.add(build(request, seen, cookie))
                    }

                    if (found == null && interceptUrl.containsMatchIn(seen.url)) {
                        val matched = build(request, seen, cookie)
                        found = matched
                        if (requestCallBack(matched)) break
                    }
                }

                if (found != null) break
            }
        } finally {
            JcefBrowserEngine.close(session)
        }

        return found to extra
    }

    private fun build(original: Request, seen: JcefBrowserEngine.Seen, cookie: String): Request {
        val headers = buildMap {
            put("Accept", "*/*")
            if (cookie.isNotBlank()) put("Cookie", cookie)
        }

        return runCatching {
            requestCreator(
                seen.method.ifBlank { "GET" },
                seen.url,
                referer = original.header("Referer"),
                headers = headers,
            )
        }.getOrElse {
            original.newBuilder()
                .url(seen.url)
                .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
                .build()
        }
    }

    private fun cookieHeader(jar: Map<String, String>): String =
        jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
