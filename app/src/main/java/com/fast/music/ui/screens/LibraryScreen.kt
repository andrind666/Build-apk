package com.fast.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.fast.music.data.model.LibraryTab
import com.fast.music.data.model.Track
import com.fast.music.ui.components.EmptyStateView
import com.fast.music.ui.components.TrackRowItem

/**
 * Local Library screen backed by Room Database showing saved Favorites and Recently Played tracks.
 */
@Composable
fun LibraryScreen(
    activeTab: LibraryTab,
    favorites: List<Track>,
    recentTracks: List<Track>,
    favoriteIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    bottomContentPadding: Dp,
    onSelectTab: (LibraryTab) -> Unit,
    onTrackClick: (Track, List<Track>) -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeList = when (activeTab) {
        LibraryTab.FAVORITES -> favorites
        LibraryTab.RECENT -> recentTracks
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            val countText = when (activeTab) {
                LibraryTab.FAVORITES -> stringResource(R.string.favorites_count, favorites.size)
                LibraryTab.RECENT -> stringResource(R.string.recent_count, recentTracks.size)
            }
            Text(
                text = countText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        // Sub-tabs
        PrimaryTabRow(
            selectedTabIndex = activeTab.ordinal,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = activeTab == LibraryTab.FAVORITES,
                onClick = { onSelectTab(LibraryTab.FAVORITES) },
                text = { Text(text = stringResource(R.string.library_tab_favorites)) },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("library_tab_favorites")
            )
            Tab(
                selected = activeTab == LibraryTab.RECENT,
                onClick = { onSelectTab(LibraryTab.RECENT) },
                text = { Text(text = stringResource(R.string.library_tab_recent)) },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("library_tab_recent")
            )
        }

        if (activeList.isEmpty()) {
            EmptyStateView(
                title = stringResource(
                    if (activeTab == LibraryTab.FAVORITES) {
                        R.string.favorites_empty_title
                    } else {
                        R.string.recent_empty_title
                    }
                ),
                subtitle = stringResource(
                    if (activeTab == LibraryTab.FAVORITES) {
                        R.string.favorites_empty_subtitle
                    } else {
                        R.string.recent_empty_subtitle
                    }
                ),
                modifier = Modifier.padding(top = 24.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding + 16.dp)
            ) {
                item(key = "play_all_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Button(
                            onClick = { onPlayAll(activeList) },
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("play_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.play_all))
                        }
                    }
                }

                items(
                    items = activeList,
                    key = { "${activeTab.name}_${it.id}" }
                ) { track ->
                    TrackRowItem(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        isFavorite = track.id in favoriteIds,
                        onClick = { onTrackClick(track, activeList) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
