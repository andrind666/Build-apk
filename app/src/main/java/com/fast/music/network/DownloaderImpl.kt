package com.fast.music.network

import android.util.Log
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Custom NewPipeExtractor HTTP [Downloader] backed by OkHttp with full UTF-8 / Unicode support.
 *
 * Preserves NewPipeExtractor's per-client headers (User-Agent, Origin, Cookie, Content-Type)
 * verbatim so YouTube InnerTube player clients work without header mismatch.
 */
class DownloaderImpl private constructor(
    private val client: OkHttpClient
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody: RequestBody? = when {
            dataToSend != null -> dataToSend.toRequestBody(null, 0, dataToSend.size)
            httpMethod.equals("POST", ignoreCase = true) ||
                httpMethod.equals("PUT", ignoreCase = true) ||
                httpMethod.equals("PATCH", ignoreCase = true) -> {
                ByteArray(0).toRequestBody(null, 0, 0)
            }
            else -> null
        }

        val okRequestBuilder = okhttp3.Request.Builder()
            .method(httpMethod, requestBody)
            .url(url)

        var hasUserAgent = false
        var hasAcceptLanguage = false
        var existingCookie: String? = null

        // Forward NewPipeExtractor headers verbatim without clobbering case-insensitive keys
        headers.forEach { (headerName, headerValueList) ->
            when {
                headerName.equals("User-Agent", ignoreCase = true) -> hasUserAgent = true
                headerName.equals("Accept-Language", ignoreCase = true) -> hasAcceptLanguage = true
                headerName.equals("Cookie", ignoreCase = true) -> {
                    existingCookie = headerValueList.joinToString("; ")
                }
            }
            if (headerValueList.size > 1) {
                okRequestBuilder.removeHeader(headerName)
                headerValueList.forEach { value ->
                    okRequestBuilder.addHeader(headerName, value)
                }
            } else if (headerValueList.size == 1) {
                okRequestBuilder.header(headerName, headerValueList[0])
            }
        }

        if (!hasUserAgent) {
            okRequestBuilder.header("User-Agent", DEFAULT_USER_AGENT)
        }

        if (!hasAcceptLanguage) {
            val langTag = request.localization()?.localizationCode
                ?.takeIf { it.isNotBlank() }
                ?: Locale.getDefault().toLanguageTag()
            okRequestBuilder.header("Accept-Language", "$langTag,en;q=0.5")
        }

        okRequestBuilder.header("Accept-Charset", StandardCharsets.UTF_8.name())

        // YouTube consent cookie prevents EU consent pages from breaking extraction
        if (url.contains("youtube.com") || url.contains("youtu.be")) {
            val consentCookie = "SOCS=CAI"
            val mergedCookie = when {
                existingCookie.isNullOrBlank() -> consentCookie
                existingCookie.contains("SOCS=") -> existingCookie
                else -> "$existingCookie; $consentCookie"
            }
            okRequestBuilder.header("Cookie", mergedCookie)
        }

        client.newCall(okRequestBuilder.build()).execute().use { okResponse ->
            if (!okResponse.isSuccessful) {
                Log.w(TAG, "HTTP ${okResponse.code} for ${okResponse.request.url.host}")
            }

            if (okResponse.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }

            val bodyBytes = okResponse.body?.bytes()
            val responseBodyString = if (bodyBytes != null) {
                val charset = okResponse.body?.contentType()?.charset(StandardCharsets.UTF_8)
                    ?: StandardCharsets.UTF_8
                String(bodyBytes, charset)
            } else {
                ""
            }

            val responseHeaders: Headers = okResponse.headers
            val latestUrl = okResponse.request.url.toString()

            return Response(
                okResponse.code,
                okResponse.message,
                responseHeaders.toMultimap(),
                responseBodyString,
                latestUrl
            )
        }
    }

    companion object {
        private const val TAG = "MusicFastDownloader"
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        @Volatile
        private var instance: DownloaderImpl? = null

        fun getInstance(): DownloaderImpl {
            return instance ?: synchronized(this) {
                instance ?: DownloaderImpl(
                    OkHttpClient.Builder()
                        .connectTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(30, TimeUnit.SECONDS)
                        .writeTimeout(20, TimeUnit.SECONDS)
                        .followRedirects(true)
                        .followSslRedirects(true)
                        .retryOnConnectionFailure(true)
                        .build()
                ).also { instance = it }
            }
        }
    }
}
