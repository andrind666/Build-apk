package com.fast.music.data.repository

import android.util.LruCache
import com.fast.music.data.model.AudioStreamInfo
import com.fast.music.data.model.RegionInfo
import com.fast.music.data.model.SearchFilter
import com.fast.music.data.model.Track
import com.fast.music.network.DownloaderImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Typed error reasons so the UI can display fully localized messages from strings.xml.
 */
sealed class ExtractorException(cause: Throwable? = null) : Exception(cause) {
    class NoInternet(cause: Throwable? = null) : ExtractorException(cause)
    class SearchFailed(cause: Throwable? = null) : ExtractorException(cause)
    class NoPlayableAudio : ExtractorException()
    class StreamFailed(cause: Throwable? = null) : ExtractorException(cause)
}

/**
 * Repository wrapping NewPipeExtractor for direct YouTube / YouTube Music search
 * and audio stream extraction without any backend server.
 */
class MusicExtractorRepository {

    private val streamCache = LruCache<String, CachedStream>(40)

    @Volatile
    private var initializedLocaleTag: String? = null

    private data class CachedStream(
        val info: AudioStreamInfo,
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
     * Searches YouTube Music / YouTube directly on [Dispatchers.IO].
     *
     * Supports all Unicode scripts (Latin, Japanese, Korean, Mandarin, Arabic/RTL, Cyrillic, etc.)
     * by normalizing whitespace while preserving UTF-8 characters. Note: NewPipeExtractor's
     * query handler internally encodes the raw Unicode string, while [encodeQueryUtf8] is also
     * provided for safe diagnostic/URL building without double-encoding.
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

            // Fallback to general YouTube search if music_songs filter returns empty for niche queries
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
        } catch (e: IOException) {
            Result.failure(ExtractorException.NoInternet(e))
        } catch (e: Exception) {
            Result.failure(ExtractorException.SearchFailed(e))
        }
    }

    /**
     * Extracts the best playable audio-only stream URL (preferring highest bitrate Opus / M4A)
     * asynchronously on [Dispatchers.IO].
     */
    suspend fun getAudioStreamUrl(streamPageUrl: String): Result<AudioStreamInfo> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            streamCache.get(streamPageUrl)?.let { cached ->
                if (cached.expiresAtMs > now) {
                    return@withContext Result.success(cached.info)
                } else {
                    streamCache.remove(streamPageUrl)
                }
            }

            try {
                ensureInitialized()
                val streamInfo = StreamInfo.getInfo(ServiceList.YouTube, streamPageUrl)
                val bestAudio = selectBestAudioStream(streamInfo.audioStreams)

                val resolved: AudioStreamInfo = if (bestAudio != null) {
                    val format = bestAudio.format
                    AudioStreamInfo(
                        streamUrl = bestAudio.content,
                        formatLabel = format?.suffix?.uppercase(Locale.ROOT)
                            ?: bestAudio.codec?.uppercase(Locale.ROOT)
                            ?: "AUDIO",
                        bitrateKbps = bestAudio.averageBitrate.coerceAtLeast(0),
                        mimeType = format?.mimeType
                    )
                } else {
                    // Fallback to HLS/DASH manifest URL when direct adaptive audio streams are absent
                    val hlsUrl = streamInfo.hlsUrl?.takeIf { it.isNotBlank() }
                    val dashUrl = streamInfo.dashMpdUrl?.takeIf { it.isNotBlank() }
                    when {
                        hlsUrl != null -> AudioStreamInfo(
                            streamUrl = hlsUrl,
                            formatLabel = "HLS",
                            bitrateKbps = 0,
                            mimeType = "application/x-mpegURL"
                        )
                        dashUrl != null -> AudioStreamInfo(
                            streamUrl = dashUrl,
                            formatLabel = "DASH",
                            bitrateKbps = 0,
                            mimeType = "application/dash+xml"
                        )
                        else -> return@withContext Result.failure(ExtractorException.NoPlayableAudio())
                    }
                }

                // Cache extracted URL briefly (YouTube signed URLs typically live several hours)
                streamCache.put(
                    streamPageUrl,
                    CachedStream(info = resolved, expiresAtMs = now + STREAM_CACHE_TTL_MS)
                )
                Result.success(resolved)
            } catch (e: IOException) {
                Result.failure(ExtractorException.NoInternet(e))
            } catch (e: Exception) {
                Result.failure(ExtractorException.StreamFailed(e))
            }
        }

    /**
     * Picks the highest-quality direct audio stream URL, favoring Opus (webm) and M4A (aac)
     * codecs supported natively by AndroidX ExoPlayer.
     */
    private fun selectBestAudioStream(streams: List<AudioStream>): AudioStream? {
        val directUrlStreams = streams.filter { it.isUrl && it.content.isNotBlank() }
        if (directUrlStreams.isEmpty()) return null

        return directUrlStreams.maxByOrNull { stream ->
            val mime = stream.format?.mimeType?.lowercase(Locale.ROOT).orEmpty()
            val codec = stream.codec?.lowercase(Locale.ROOT).orEmpty()
            val suffix = stream.format?.suffix?.lowercase(Locale.ROOT).orEmpty()
            val formatScore = when {
                suffix == "m4a" || mime.contains("mp4") || codec.contains("mp4a") -> 2
                suffix == "webm" || mime.contains("opus") || codec.contains("opus") -> 2
                else -> 1
            }
            // Prioritize preferred ExoPlayer-friendly formats, then highest bitrate
            formatScore * 1000 + stream.averageBitrate.coerceAtLeast(0)
        }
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

    /**
     * Explicit UTF-8 URL encoding helper supporting all Unicode scripts.
     */
    fun encodeQueryUtf8(query: String): String =
        URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())

    companion object {
        private const val STREAM_CACHE_TTL_MS = 25 * 60 * 1000L // 25 minutes
    }
}
