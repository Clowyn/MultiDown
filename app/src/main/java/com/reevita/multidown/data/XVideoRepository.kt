package com.reevita.multidown.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class XVideoRepository(
    private val client: OkHttpClient = defaultHttpClient()
) {
    suspend fun resolveTweet(rawInput: String): Result<ResolvedMediaResult> = withContext(Dispatchers.IO) {
        val statusId = when (val parsed = TweetUrlParser.parse(rawInput)) {
            is ParsedUrlInput.Invalid -> {
                return@withContext Result.failure(
                    IllegalArgumentException("Geçerli bir X (Twitter) gönderi bağlantısı girin.")
                )
            }
            is ParsedUrlInput.ShortLink -> {
                val expanded = expandShortLink(parsed.url)
                    ?: return@withContext Result.failure(
                        IOException("Kısa bağlantı açılamadı. İnternet bağlantınızı kontrol edip tekrar deneyin.")
                    )
                when (val reparsed = TweetUrlParser.parse(expanded)) {
                    is ParsedUrlInput.StatusId -> reparsed.id
                    else -> {
                        return@withContext Result.failure(
                            IllegalArgumentException("Bu kısa bağlantı bir X gönderisine yönlendirmiyor.")
                        )
                    }
                }
            }
            is ParsedUrlInput.StatusId -> parsed.id
        }

        var foundWithoutVideo = false
        var sawNotFound = false
        var sawProtected = false
        var sawNetworkError = false

        when (val fxOutcome = fetchJson("https://api.fxtwitter.com/status/$statusId")) {
            is FetchOutcome.Success -> {
                val parsed = TweetResponseParser.parseFxTwitter(fxOutcome.body, statusId)
                if (parsed != null) {
                    if (parsed.items.isNotEmpty()) {
                        return@withContext Result.success(parsed)
                    }
                    foundWithoutVideo = true
                }
            }
            is FetchOutcome.HttpError -> {
                when (fxOutcome.code) {
                    404 -> sawNotFound = true
                    401, 403 -> sawProtected = true
                }
            }
            is FetchOutcome.NetworkError -> sawNetworkError = true
        }

        when (val vxOutcome = fetchJson("https://api.vxtwitter.com/Twitter/status/$statusId")) {
            is FetchOutcome.Success -> {
                val parsed = TweetResponseParser.parseVxTwitter(vxOutcome.body, statusId)
                if (parsed != null) {
                    if (parsed.items.isNotEmpty()) {
                        return@withContext Result.success(parsed)
                    }
                    foundWithoutVideo = true
                }
            }
            is FetchOutcome.HttpError -> {
                when (vxOutcome.code) {
                    404 -> sawNotFound = true
                    401, 403 -> sawProtected = true
                }
            }
            is FetchOutcome.NetworkError -> sawNetworkError = true
        }

        val errorMessage = when {
            foundWithoutVideo -> "Bu gönderide indirilebilir video veya GIF bulunamadı."
            sawProtected -> "Bu gönderi korumalı/gizli olduğu için erişilemiyor."
            sawNotFound -> "Gönderi bulunamadı. Silinmiş veya gizli bir hesaba ait olabilir."
            sawNetworkError -> "Bağlantı hatası. İnternet bağlantınızı kontrol edip tekrar deneyin."
            else -> "Video bilgileri alınamadı. Lütfen daha sonra tekrar deneyin."
        }
        Result.failure(IOException(errorMessage))
    }

    private fun expandShortLink(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                response.request.url.toString()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchJson(url: String): FetchOutcome {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful && body.isNotBlank()) {
                    FetchOutcome.Success(body)
                } else {
                    FetchOutcome.HttpError(response.code)
                }
            }
        } catch (e: IOException) {
            FetchOutcome.NetworkError(e)
        } catch (e: Exception) {
            FetchOutcome.NetworkError(e)
        }
    }

    private sealed class FetchOutcome {
        data class Success(val body: String) : FetchOutcome()
        data class HttpError(val code: Int) : FetchOutcome()
        data class NetworkError(val throwable: Throwable) : FetchOutcome()
    }

    companion object {
        const val USER_AGENT = "MultiDownAndroid/2.1"

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }
}
