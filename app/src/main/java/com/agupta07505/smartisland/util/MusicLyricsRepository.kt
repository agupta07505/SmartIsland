/*
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.agupta07505.smartisland.util

import android.util.LruCache
import com.agupta07505.smartisland.BuildConfig
import com.agupta07505.smartisland.model.LyricLine
import com.agupta07505.smartisland.model.MusicLyricsMatcher
import com.agupta07505.smartisland.model.TrackLyricsQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Fetches and caches time-synced LRC lyrics from LRCLIB for the active media track.
 */
object MusicLyricsRepository {
    private const val TAG = "MusicLyricsRepository"
    private const val BASE_URL = "https://lrclib.net/api"
    private const val TIMEOUT_MS = 5_000
    private const val CACHE_SIZE = 40
    private val USER_AGENT = "SmartIsland/${BuildConfig.VERSION_NAME} (https://github.com/agupta07505/SmartIsland)"

    private data class CacheEntry(val lines: List<LyricLine>?)

    private sealed interface FetchOutcome {
        data class Synced(val lines: List<LyricLine>) : FetchOutcome
        data object DefinitiveMiss : FetchOutcome
        data object TransientError : FetchOutcome
    }

    private val cache = LruCache<String, CacheEntry>(CACHE_SIZE)
    private val cacheLock = Any()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<List<LyricLine>?>>()

    fun cached(query: TrackLyricsQuery?): List<LyricLine>? {
        query ?: return null
        return synchronized(cacheLock) { cache.get(query.cacheKey) }?.lines
    }

    suspend fun getSyncedLyrics(query: TrackLyricsQuery?, networkAllowed: Boolean): List<LyricLine>? {
        if (query == null) return null
        synchronized(cacheLock) { cache.get(query.cacheKey) }?.let { return it.lines }
        if (!networkAllowed) return null

        val key = query.cacheKey
        val created = CompletableDeferred<List<LyricLine>?>()
        val existing = inFlight.putIfAbsent(key, created)
        if (existing != null) return existing.await()

        var resolved: List<LyricLine>? = null
        try {
            resolved = withContext(Dispatchers.IO) {
                val outcome = runSuspendCatchingLogged(TAG, "Music lyrics fetch failed") {
                    fetchFromNetwork(query)
                } ?: FetchOutcome.TransientError
                when (outcome) {
                    is FetchOutcome.Synced -> {
                        synchronized(cacheLock) { cache.put(key, CacheEntry(outcome.lines)) }
                        outcome.lines
                    }
                    FetchOutcome.DefinitiveMiss -> {
                        synchronized(cacheLock) { cache.put(key, CacheEntry(null)) }
                        null
                    }
                    FetchOutcome.TransientError -> null
                }
            }
            return resolved
        } finally {
            inFlight.remove(key, created)
            created.complete(resolved)
        }
    }

    private suspend fun fetchFromNetwork(query: TrackLyricsQuery): FetchOutcome {
        coroutineContext.ensureActive()
        val exactUrl = buildExactUrl(query)
        val exact = httpGet(exactUrl)
        if (exact is HttpResult.Success) {
            val obj = quietly { JSONObject(exact.body) }
            if (obj?.optBoolean("instrumental", false) == true) {
                return FetchOutcome.DefinitiveMiss
            }
            MusicLyricsMatcher.parseSingleResponse(exact.body)?.let { return FetchOutcome.Synced(it) }
        } else if (exact is HttpResult.Error && exact.transient) {
            return FetchOutcome.TransientError
        }

        coroutineContext.ensureActive()
        val searchUrl = buildSearchUrl(query.cleanTitle, query.primaryArtist)
        return when (val search = httpGet(searchUrl)) {
            is HttpResult.Success -> {
                val best = MusicLyricsMatcher.pickBestCandidate(search.body, query)
                if (best != null) FetchOutcome.Synced(best) else FetchOutcome.DefinitiveMiss
            }
            is HttpResult.Error -> {
                if (search.transient) FetchOutcome.TransientError else FetchOutcome.DefinitiveMiss
            }
        }
    }

    private fun buildExactUrl(query: TrackLyricsQuery): String {
        val params = buildList {
            add("track_name=${encode(query.title)}")
            add("artist_name=${encode(query.artist)}")
            query.album?.takeIf { it.isNotBlank() }?.let { add("album_name=${encode(it)}") }
            query.durationSec?.takeIf { it > 0 }?.let { add("duration=$it") }
        }
        return "$BASE_URL/get?${params.joinToString("&")}"
    }

    private fun buildSearchUrl(title: String, artist: String): String =
        "$BASE_URL/search?track_name=${encode(title)}&artist_name=${encode(artist)}"

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private sealed interface HttpResult {
        data class Success(val body: String) : HttpResult
        data class Error(val transient: Boolean) : HttpResult
    }

    private fun httpGet(address: String): HttpResult {
        val conn = (URL(address).openConnection() as? HttpURLConnection)
            ?: return HttpResult.Error(transient = true)
        return try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            when {
                code == 200 -> HttpResult.Success(conn.inputStream.bufferedReader().use { it.readText() })
                code in 400..499 && code != 408 && code != 429 -> HttpResult.Error(transient = false)
                else -> HttpResult.Error(transient = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogRecorder.w(TAG, "Lyrics lookup failed: ${e.javaClass.simpleName}")
            HttpResult.Error(transient = true)
        } finally {
            conn.disconnect()
        }
    }
}
