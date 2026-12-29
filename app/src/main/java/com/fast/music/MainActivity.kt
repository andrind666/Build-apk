package com.fast.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.fast.music.data.model.AppTab
import com.fast.music.ui.components.MiniPlayer
import com.fast.music.ui.screens.FullPlayerScreen
import com.fast.music.ui.screens.LibraryScreen
import com.fast.music.ui.screens.SearchScreen
import com.fast.music.ui.theme.MusicFastTheme
import com.fast.music.viewmodel.MusicViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MusicFastTheme {
                MusicFastRootApp()
            }
        }
    }
}

@Composable
private fun MusicFastRootApp(
    viewModel: MusicViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val favoriteIds = remember(favorites) { favorites.map { it.id }.toSet() }
    val currentTrack = uiState.playerState.currentTrack
    val isCurrentFavorite = currentTrack != null && currentTrack.id in favoriteIds

    // Runtime notification permission check (Android 13+ / API 33+)
    var hasNotificationPermission by rememberSaveable {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var dismissNotifBanner by rememberSaveable { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        dismissNotifBanner = true
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            snackbarHostState.showSnackbar(context.getString(event.messageRes))
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideLayout = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = if (currentTrack != null) 72.dp else 8.dp)
                )
            },
            bottomBar = {
                if (!isWideLayout) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        MiniPlayer(
                            playerState = uiState.playerState,
                            isFavorite = isCurrentFavorite,
                            onOpenFullPlayer = { viewModel.setFullPlayerVisible(true) },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                            onToggleFavorite = { currentTrack?.let(viewModel::toggleFavorite) }
                        )
                        MusicFastBottomBar(
                            activeTab = uiState.activeTab,
                            onSelectTab = viewModel::selectTab
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideLayout) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        Spacer(modifier = Modifier.weight(0.2f))
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.SEARCH,
                            onClick = { viewModel.selectTab(AppTab.SEARCH) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.SEARCH) {
                                        Icons.Rounded.Search
                                    } else {
                                        Icons.Outlined.Search
                                    },
                                    contentDescription = stringResource(R.string.nav_discover)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_discover)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.LIBRARY,
                            onClick = { viewModel.selectTab(AppTab.LIBRARY) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.LIBRARY) {
                                        Icons.Rounded.LibraryMusic
                                    } else {
                                        Icons.Outlined.LibraryMusic
                                    },
                                    contentDescription = stringResource(R.string.nav_library)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_library)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                            .align(Alignment.TopCenter)
                    ) {
                        // Optional non-intrusive banner requesting POST_NOTIFICATIONS on Android 13+
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !hasNotificationPermission &&
                            !dismissNotifBanner
                        ) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.notif_permission_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        Text(
                                            text = stringResource(R.string.notif_permission_desc),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        },
                                        modifier = Modifier.testTag("allow_notifications_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.notif_permission_action),
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }

                        when (uiState.activeTab) {
                            AppTab.SEARCH -> SearchScreen(
                                searchQuery = uiState.searchQuery,
                                searchFilter = uiState.searchFilter,
                                searchState = uiState.searchState,
                                regionInfo = uiState.regionInfo,
                                searchHistory = searchHistory,
                                favoriteIds = favoriteIds,
                                currentTrackId = currentTrack?.id,
                                isPlaying = uiState.playerState.isPlaying,
                                bottomContentPadding = if (isWideLayout && currentTrack != null) 88.dp else 0.dp,
                                onQueryChange = viewModel::onSearchQueryChanged,
                                onSearchSubmit = viewModel::performSearch,
                                onFilterChange = viewModel::selectSearchFilter,
                                onClearHistory = viewModel::clearSearchHistory,
                                onOpenRegionInfo = { viewModel.setRegionDialogVisible(true) },
                                onTrackClick = viewModel::playTrackFromList,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddToQueue = viewModel::addToQueue,
                                modifier = Modifier.weight(1f)
                            )

                            AppTab.LIBRARY -> LibraryScreen(
                                activeTab = uiState.activeLibraryTab,
                                favorites = favorites,
                                recentTracks = recentTracks,
                                favoriteIds = favoriteIds,
                                currentTrackId = currentTrack?.id,
                                isPlaying = uiState.playerState.isPlaying,
                                bottomContentPadding = if (isWideLayout && currentTrack != null) 88.dp else 0.dp,
                                onSelectTab = viewModel::selectLibraryTab,
                                onTrackClick = viewModel::playTrackFromList,
                                onPlayAll = { list ->
                                    list.firstOrNull()?.let { viewModel.playTrackFromList(it, list) }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddToQueue = viewModel::addToQueue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Docked floating mini player on wide/tablet layouts
                    if (isWideLayout) {
                        MiniPlayer(
                            playerState = uiState.playerState,
                            isFavorite = isCurrentFavorite,
                            onOpenFullPlayer = { viewModel.setFullPlayerVisible(true) },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                            onToggleFavorite = { currentTrack?.let(viewModel::toggleFavorite) },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .widthIn(max = 640.dp)
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(bottom = 8.dp)
                        )
                    }
                }
            }
        }

        // Animated Full Player overlay
        AnimatedVisibility(
            visible = uiState.isFullPlayerVisible && currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            FullPlayerScreen(
                playerState = uiState.playerState,
                isFavorite = isCurrentFavorite,
                favoriteIds = favoriteIds,
                isQueueSheetVisible = uiState.isQueueSheetVisible,
                onClose = { viewModel.setFullPlayerVisible(false) },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onSeekPreview = viewModel::onSeekPreview,
                onSeekCommit = viewModel::onSeekCommit,
                onToggleFavorite = viewModel::toggleFavorite,
                onRetryTrack = viewModel::retryCurrentTrack,
                onQueueSheetVisibleChange = viewModel::setQueueSheetVisible,
                onQueueItemClick = viewModel::playQueueItemAt
            )
        }

        // Dynamic locale / Unicode extraction info dialog
        if (uiState.isRegionDialogVisible) {
            AlertDialog(
                onDismissRequest = { viewModel.setRegionDialogVisible(false) },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(
                        text = stringResource(R.string.region_info_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Text(
                        text = stringResource(
                            R.string.region_info_message,
                            uiState.regionInfo.languageDisplay,
                            uiState.regionInfo.countryDisplay
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.setRegionDialogVisible(false) }) {
                        Text(
                            text = stringResource(R.string.ok),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun MusicFastBottomBar(
    activeTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        windowInsets = WindowInsets.navigationBars,
        tonalElevation = 0.dp
    ) {
        NavigationBarItem(
            selected = activeTab == AppTab.SEARCH,
            onClick = { onSelectTab(AppTab.SEARCH) },
            icon = {
                Icon(
                    imageVector = if (activeTab == AppTab.SEARCH) {
                        Icons.Rounded.Search
                    } else {
                        Icons.Outlined.Search
                    },
                    contentDescription = stringResource(R.string.nav_discover)
                )
            },
            label = { Text(text = stringResource(R.string.nav_discover)) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                indicatorColor = MaterialTheme.colorScheme.primaryContainer
            ),
            modifier = Modifier.testTag("nav_search")
        )
        NavigationBarItem(
            selected = activeTab == AppTab.LIBRARY,
            onClick = { onSelectTab(AppTab.LIBRARY) },
            icon = {
                Icon(
                    imageVector = if (activeTab == AppTab.LIBRARY) {
                        Icons.Rounded.LibraryMusic
                    } else {
                        Icons.Outlined.LibraryMusic
                    },
                    contentDescription = stringResource(R.string.nav_library)
                )
            },
            label = { Text(text = stringResource(R.string.nav_library)) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                indicatorColor = MaterialTheme.colorScheme.primaryContainer
            ),
            modifier = Modifier.testTag("nav_library")
        )
    }
}
