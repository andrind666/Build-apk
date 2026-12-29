package com.fast.music.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.fast.music.data.model.Track

@Entity(tableName = "favorite_tracks")
data class FavoriteTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val streamPageUrl: String,
    val isLive: Boolean,
    val savedAtMs: Long = System.currentTimeMillis()
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        durationSec = durationSec,
        thumbnailUrl = thumbnailUrl,
        streamPageUrl = streamPageUrl,
        isLive = isLive
    )

    companion object {
        fun fromTrack(track: Track): FavoriteTrackEntity = FavoriteTrackEntity(
            id = track.id,
            title = track.title,
            artist = track.artist,
            durationSec = track.durationSec,
            thumbnailUrl = track.thumbnailUrl,
            streamPageUrl = track.streamPageUrl,
            isLive = track.isLive,
            savedAtMs = System.currentTimeMillis()
        )
    }
}

@Entity(tableName = "recent_tracks")
data class RecentTrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
    val streamPageUrl: String,
    val isLive: Boolean,
    val playedAtMs: Long = System.currentTimeMillis()
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        durationSec = durationSec,
        thumbnailUrl = thumbnailUrl,
        streamPageUrl = streamPageUrl,
        isLive = isLive
    )

    companion object {
        fun fromTrack(track: Track): RecentTrackEntity = RecentTrackEntity(
            id = track.id,
            title = track.title,
            artist = track.artist,
            durationSec = track.durationSec,
            thumbnailUrl = track.thumbnailUrl,
            streamPageUrl = track.streamPageUrl,
            isLive = track.isLive,
            playedAtMs = System.currentTimeMillis()
        )
    }
}

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAtMs: Long = System.currentTimeMillis()
)
