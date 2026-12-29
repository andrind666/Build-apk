package com.fast.music.data.repository

import android.util.Log
import android.util.LruCache
import androidx.media3.common.MimeTypes
import com.fast.music.data.model.AudioStreamInfo
import com.fast.music.data.model.RegionInfo
import com.fast.music.data.model.SearchFilter
import com.fast.music.data.model.Track
import com.fast.music.network.DownloaderImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Typed error reasons so the UI can display clear, localized diagnostics from strings.xml.
 */
sealed class ExtractorException(cause: Throwable? = null) : Exception(cause) {
    class NoInternet(cause: Throwable? = null) : ExtractorException(cause)
    class ReCaptcha(cause: Throwable? = null) : ExtractorException(cause)
    class ContentUnavailable(cause: Throwable? = null) : ExtractorException(cause)
    class SearchFailed(cause: Throwable? = null) : ExtractorException(cause)
    class NoPlayableAudio : ExtractorException()
    class StreamFailed(cause: Throwable? = null) : ExtractorException(cause)
}

/**
 * Repository wrapping NewPipeExtractor for direct YouTube / YouTube Music search
 * and audio stream extraction with ranked fallback candidates.
 */
class MusicExtractorRepository {

    private val streamCache = LruCache<String, CachedCandidates>(40)

    @Volatile
    private var initializedLocaleTag: String? = null

    private data class CachedCandidates(
        val candidates: List<AudioStreamInfo>,
        val expiresAtMs: Long
    )

    /**
     * Ensures NewPipe is initialized (and refreshed if the user changes system language/region)
     * using [Locale.getDefault] rather than hardcoded country or language codes.
     */
    fun ensureInitialized() {
        val deviceLocale = Locale.getDefault()
        val tag = deviceLocale.toLanguageTag()
        if (initializedLocaleTag == tag) return

        synchronized(this) {
            if (initializedLocaleTag == tag) return
            val localization = Localization.fromLocale(deviceLocale)
            val countryCode = deviceLocale.country.takeIf { it.length == 2 } ?: "US"
            val contentCountry = ContentCountry(countryCode)
            NewPipe.init(DownloaderImpl.getInstance(), localization, contentCountry)
            initializedLocaleTag = tag
        }
    }

    /**
     * Returns the current device locale info being used for NewPipeExtractor requests.
     */
    fun getActiveRegionInfo(): RegionInfo {
        val locale = Locale.getDefault()
        val countryCode = locale.country.takeIf { it.length == 2 } ?: "US"
        val countryDisplay = Locale.Builder().setRegion(countryCode).build().getDisplayCountry(locale)
            .ifBlank { countryCode }
        val languageDisplay = locale.getDisplayLanguage(locale).ifBlank { locale.language }
        return RegionInfo(
            languageTag = locale.toLanguageTag(),
            languageDisplay = languageDisplay,
            countryCode = countryCode,
            countryDisplay = countryDisplay
        )
    }

    /**
     * Searches YouTube Music / YouTube directly on [Dispatchers.IO] with full Unicode support.
     */
    suspend fun searchTracks(
        rawQuery: String,
        filter: SearchFilter = SearchFilter.SONGS
    ): Result<List<Track>> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext Result.success(emptyList())

        try {
            ensureInitialized()
            val youtube = ServiceList.YouTube
            val contentFilters = when (filter) {
                SearchFilter.SONGS -> listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
                SearchFilter.ALL -> listOf(YoutubeSearchQueryHandlerFactory.ALL)
            }

            val queryHandler = youtube.searchQHFactory.fromQuery(
                query,
                contentFilters,
                ""
            )

            val searchInfo = SearchInfo.getInfo(youtube, queryHandler)
            val tracks = searchInfo.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { item -> item.toTrackOrNull() }

            if (tracks.isEmpty() && filter == SearchFilter.SONGS) {
                val fallbackHandler = youtube.searchQHFactory.fromQuery(
                    query,
                    listOf(YoutubeSearchQueryHandlerFactory.ALL),
                    ""
                )
                val fallbackInfo = SearchInfo.getInfo(youtube, fallbackHandler)
                val fallbackTracks = fallbackInfo.relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .mapNotNull { item -> item.toTrackOrNull() }
                return@withContext Result.success(fallbackTracks)
            }

            Result.success(tracks)
        } catch (e: ReCaptchaException) {
            Log.e(TAG, "Search ReCaptcha for '$query'", e)
            Result.failure(ExtractorException.ReCaptcha(e))
        } catch (e: IOException) {
            Log.e(TAG, "Search network error for '$query'", e)
            Result.failure(ExtractorException.NoInternet(e))
        } catch (e: Exception) {
            Log.e(TAG, "Search failed for '$query'", e)
            Result.failure(ExtractorException.SearchFailed(e))
        }
    }

    /**
     * Extracts a ranked list of playable audio stream candidates (progressive M4A/Opus first,
     * followed by HLS/DASH manifests and muxed streams as last-resort fallbacks) so ExoPlayer
     * can seamlessly fall back if a single format returns HTTP 403 or fails to decode.
     */
    suspend fun getAudioStreamCandidates(
        streamPageUrl: String,
        forceRefresh: Boolean = false
    ): Result<List<AudioStreamInfo>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            streamCache.get(streamPageUrl)?.let { cached ->
                if (cached.expiresAtMs > now && cached.candidates.isNotEmpty()) {
                    return@withContext Result.success(cached.candidates)
                } else {
                    streamCache.remove(streamPageUrl)
                }
            }
        } else {
            streamCache.remove(streamPageUrl)
        }

        try {
            ensureInitialized()
            val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, streamPageUrl)
            val candidates = buildCandidateList(streamInfo)

            if (candidates.isEmpty()) {
                Log.w(TAG, "No playable streams found for $streamPageUrl")
                return@withContext Result.failure(ExtractorException.NoPlayableAudio())
            }

            Log.d(
                TAG,
                "Extracted ${candidates.size} candidates for $streamPageUrl: " +
                    candidates.joinToString { "${it.formatLabel}:${it.bitrateKbps}" }
            )

            streamCache.put(
                streamPageUrl,
                CachedCandidates(candidates = candidates, expiresAtMs = now + STREAM_CACHE_TTL_MS)
            )
            Result.success(candidates)
        } catch (e: ReCaptchaException) {
            Log.e(TAG, "Stream ReCaptcha for $streamPageUrl", e)
            Result.failure(ExtractorException.ReCaptcha(e))
        } catch (e: ContentNotAvailableException) {
            Log.e(TAG, "Stream unavailable for $streamPageUrl", e)
            Result.failure(ExtractorException.ContentUnavailable(e))
        } catch (e: IOException) {
            Log.e(TAG, "Stream IO error for $streamPageUrl", e)
            Result.failure(ExtractorException.NoInternet(e))
        } catch (e: Exception) {
            Log.e(TAG, "Stream extraction failed for $streamPageUrl", e)
            Result.failure(ExtractorException.StreamFailed(e))
        }
    }

    /**
     * Convenience wrapper returning the top-ranked stream candidate.
     */
    suspend fun getAudioStreamUrl(streamPageUrl: String): Result<AudioStreamInfo> =
        getAudioStreamCandidates(streamPageUrl).map { it.first() }

    private fun buildCandidateList(streamInfo: StreamInfo): List<AudioStreamInfo> {
        val seenUrls = mutableSetOf<String>()
        val result = mutableListOf<AudioStreamInfo>()

        fun addUnique(info: AudioStreamInfo) {
            if (info.streamUrl.isNotBlank() && seenUrls.add(info.streamUrl)) {
                result.add(info)
            }
        }

        // 1. Direct progressive audio-only streams (prefer M4A/AAC & WebM/Opus, highest bitrate first)
        val rankedAudio = streamInfo.audioStreams
            .filter { it.isUrl && it.content.isNotBlank() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedByDescending { streamScore(it) }

        // Keep top distinct formats (e.g. best M4A + best Opus + lower fallback) to reduce pointless retries
        rankedAudio.take(4).forEach { stream ->
            val format = stream.format
            addUnique(
                AudioStreamInfo(
                    streamUrl = stream.content,
                    formatLabel = format?.suffix?.uppercase(Locale.ROOT)
                        ?: stream.codec?.uppercase(Locale.ROOT)
                        ?: "AUDIO",
                    bitrateKbps = stream.averageBitrate.coerceAtLeast(0),
                    // Let ExoPlayer sniff progressive containers automatically to prevent mismatch errors
                    mimeType = null
                )
            )
        }

        // 2. Fallback to any remaining URL-backed audio streams regardless of DeliveryMethod
        streamInfo.audioStreams
            .filter { it.isUrl && it.content.isNotBlank() }
            .sortedByDescending { streamScore(it) }
            .forEach { stream ->
                val format = stream.format
                val explicitMime = when (stream.deliveryMethod) {
                    DeliveryMethod.HLS -> MimeTypes.APPLICATION_M3U8
                    DeliveryMethod.DASH -> MimeTypes.APPLICATION_MPD
                    else -> null
                }
                addUnique(
                    AudioStreamInfo(
                        streamUrl = stream.content,
                        formatLabel = format?.suffix?.uppercase(Locale.ROOT) ?: stream.deliveryMethod.name,
                        bitrateKbps = stream.averageBitrate.coerceAtLeast(0),
                        mimeType = explicitMime
                    )
                )
            }

        // 3. HLS manifest fallback (crucial for live streams & some YouTube music tracks)
        streamInfo.hlsUrl?.takeIf { it.isNotBlank() }?.let { hlsUrl ->
            addUnique(
                AudioStreamInfo(
                    streamUrl = hlsUrl,
                    formatLabel = "HLS",
                    bitrateKbps = 0,
                    mimeType = MimeTypes.APPLICATION_M3U8
                )
            )
        }

        // 4. DASH manifest fallback
        streamInfo.dashMpdUrl?.takeIf { it.isNotBlank() }?.let { dashUrl ->
            addUnique(
                AudioStreamInfo(
                    streamUrl = dashUrl,
                    formatLabel = "DASH",
                    bitrateKbps = 0,
                    mimeType = MimeTypes.APPLICATION_MPD
                )
            )
        }

        // 5. Last resort: muxed video+audio progressive stream (ExoPlayer plays its audio track cleanly)
        streamInfo.videoStreams
            .filter { it.isUrl && it.content.isNotBlank() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedBy { it.height } // Pick lightest video resolution to save bandwidth for audio playback
            .firstOrNull()
            ?.let { video ->
                addUnique(
                    AudioStreamInfo(
                        streamUrl = video.content,
                        formatLabel = "MP4",
                        bitrateKbps = 0,
                        mimeType = null
                    )
                )
            }

        return result
    }

    private fun streamScore(stream: AudioStream): Int {
        val mime = stream.format?.mimeType?.lowercase(Locale.ROOT).orEmpty()
        val codec = stream.codec?.lowercase(Locale.ROOT).orEmpty()
        val suffix = stream.format?.suffix?.lowercase(Locale.ROOT).orEmpty()
        // Slightly prefer M4A/AAC (itag 140) for universal Android hardware decoding, then Opus/WebM
        val formatScore = when {
            suffix == "m4a" || mime.contains("mp4") || codec.contains("mp4a") -> 3
            suffix == "webm" || mime.contains("opus") || codec.contains("opus") -> 2
            else -> 1
        }
        return formatScore * 1000 + stream.averageBitrate.coerceAtLeast(0)
    }

    private fun StreamInfoItem.toTrackOrNull(): Track? {
        val pageUrl = url?.takeIf { it.isNotBlank() } ?: return null
        val trackTitle = name?.takeIf { it.isNotBlank() } ?: return null
        val bestThumb = thumbnails
            .filter { it.url.isNotBlank() }
            .maxByOrNull { it.height * it.width }
            ?.url
            ?: thumbnails.firstOrNull()?.url

        val stableId = extractVideoId(pageUrl) ?: pageUrl
        return Track(
            id = stableId,
            title = trackTitle,
            artist = uploaderName.orEmpty(),
            durationSec = duration.coerceAtLeast(0L),
            thumbnailUrl = bestThumb,
            streamPageUrl = pageUrl,
            isLive = streamType == StreamType.LIVE_STREAM
        )
    }

    private fun extractVideoId(url: String): String? {
        val regex = Regex("""(?:v=|youtu\.be/|shorts/)([A-Za-z0-9_-]{11})""")
        return regex.find(url)?.groupValues?.getOrNull(1)
    }

    fun encodeQueryUtf8(query: String): String =
        URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())

    companion object {
        private const val TAG = "MusicExtractor"
        private const val STREAM_CACHE_TTL_MS = 15 * 60 * 1000L // 15 minutes
    }
}
