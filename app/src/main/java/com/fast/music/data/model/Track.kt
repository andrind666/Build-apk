package com.fast.music.data.model

/**
 * Represents a playable audio track returned from YouTube / YouTube Music search
 * or loaded from the local Room database (Favorites / Recent Plays).
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val streamPageUrl: String,
    val isLive: Boolean = false
)

/**
 * Represents an extracted direct audio stream ready for ExoPlayer playback.
 */
data class AudioStreamInfo(
    val streamUrl: String,
    val formatLabel: String,
    val bitrateKbps: Int,
    val mimeType: String?
)

/**
 * Search scope filter for NewPipeExtractor YouTube / YouTube Music queries.
 */
enum class SearchFilter {
    SONGS,
    ALL
}

/**
 * Repeat modes mirrored to Media3 Player repeat constants.
 */
enum class PlaybackRepeatMode {
    OFF,
    ALL,
    ONE
}

/**
 * Bottom navigation destinations in MusicFast.
 */
enum class AppTab {
    SEARCH,
    LIBRARY
}

/**
 * Sub-tabs inside the local Library screen.
 */
enum class LibraryTab {
    FAVORITES,
    RECENT
}

/**
 * Active device locale info applied dynamically to NewPipeExtractor.
 */
data class RegionInfo(
    val languageTag: String,
    val languageDisplay: String,
    val countryCode: String,
    val countryDisplay: String
)
