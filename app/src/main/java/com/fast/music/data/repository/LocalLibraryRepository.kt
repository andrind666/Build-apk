package com.fast.music.data.repository

import com.fast.music.data.local.FavoriteTrackEntity
import com.fast.music.data.local.MusicDao
import com.fast.music.data.local.RecentTrackEntity
import com.fast.music.data.local.SearchHistoryEntity
import com.fast.music.data.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Abstraction for local Favorites, Recent Plays, and Search History.
 * Designed so custom Playlists can be plugged in easily in future iterations.
 */
interface LibraryRepository {
    val favorites: Flow<List<Track>>
    val recentTracks: Flow<List<Track>>
    val searchHistory: Flow<List<String>>

    suspend fun toggleFavorite(track: Track, currentlyFavorite: Boolean): Boolean
    suspend fun recordPlay(track: Track)
    suspend fun recordSearchQuery(query: String)
    suspend fun clearSearchHistory()
}

class LocalLibraryRepository(
    private val dao: MusicDao
) : LibraryRepository {

    override val favorites: Flow<List<Track>> =
        dao.observeFavorites().map { list -> list.map { it.toTrack() } }

    override val recentTracks: Flow<List<Track>> =
        dao.observeRecentTracks().map { list -> list.map { it.toTrack() } }

    override val searchHistory: Flow<List<String>> =
        dao.observeSearchHistory().map { list -> list.map { it.query } }

    override suspend fun toggleFavorite(track: Track, currentlyFavorite: Boolean): Boolean {
        return if (currentlyFavorite) {
            dao.deleteFavorite(track.id)
            false
        } else {
            dao.insertFavorite(FavoriteTrackEntity.fromTrack(track))
            true
        }
    }

    override suspend fun recordPlay(track: Track) {
        dao.upsertRecentTrack(RecentTrackEntity.fromTrack(track))
    }

    override suspend fun recordSearchQuery(query: String) {
        val cleaned = query.trim()
        if (cleaned.isNotEmpty()) {
            dao.upsertSearchQuery(SearchHistoryEntity(query = cleaned))
        }
    }

    override suspend fun clearSearchHistory() {
        dao.clearSearchHistory()
    }
}
