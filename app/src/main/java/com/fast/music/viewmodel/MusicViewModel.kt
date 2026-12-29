package com.fast.music.viewmodel

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.R
import com.fast.music.MusicFastApp
import com.fast.music.data.model.AppTab
import com.fast.music.data.model.AudioStreamInfo
import com.fast.music.data.model.LibraryTab
import com.fast.music.data.model.PlaybackRepeatMode
import com.fast.music.data.model.RegionInfo
import com.fast.music.data.model.SearchFilter
import com.fast.music.data.model.Track
import com.fast.music.data.repository.ExtractorException
import com.fast.music.service.MusicService
import com.fast.music.util.NetworkUtils
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

/**
 * UI state for Search results section using explicit sealed states.
 */
sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Loading : SearchUiState
    data class Success(val tracks: List<Track>, val query: String) : SearchUiState
    data class Error(@param:StringRes val messageRes: Int, val query: String) : SearchUiState
}

/**
 * Snapshot of current player + queue state rendered by MiniPlayer and FullPlayer.
 */
data class PlayerUiState(
    val currentTrack: Track? = null,
    val currentStreamInfo: AudioStreamInfo? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isExtractingStream: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: PlaybackRepeatMode = PlaybackRepeatMode.OFF,
    @param:StringRes val playbackErrorRes: Int? = null
)

/**
 * Root UI state container for MusicFast.
 */
data class MusicUiState(
    val activeTab: AppTab = AppTab.SEARCH,
    val activeLibraryTab: LibraryTab = LibraryTab.FAVORITES,
    val searchQuery: String = "",
    val searchFilter: SearchFilter = SearchFilter.SONGS,
    val searchState: SearchUiState = SearchUiState.Idle,
    val playerState: PlayerUiState = PlayerUiState(),
    val isFullPlayerVisible: Boolean = false,
    val isQueueSheetVisible: Boolean = false,
    val isRegionDialogVisible: Boolean = false,
    val regionInfo: RegionInfo
)

/**
 * One-shot snackbar/toast events emitted by the ViewModel.
 */
data class SnackbarMessage(@param:StringRes val messageRes: Int)

/**
 * Coordinates YouTube Music extraction (via NewPipeExtractor), local Room persistence,
 * and Media3 background playback with automatic fallback across stream candidates.
 */
class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MusicFastApp
    private val extractorRepo = app.extractorRepository
    private val libraryRepo = app.libraryRepository

    private val _uiState = MutableStateFlow(
        MusicUiState(regionInfo = extractorRepo.getActiveRegionInfo())
    )
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    val favorites: StateFlow<List<Track>> = libraryRepo.favorites.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val recentTracks: StateFlow<List<Track>> = libraryRepo.recentTracks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val searchHistory: StateFlow<List<String>> = libraryRepo.searchHistory.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _events = MutableSharedFlow<SnackbarMessage>(extraBufferCapacity = 4)
    val events: SharedFlow<SnackbarMessage> = _events.asSharedFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var searchJob: Job? = null
    private var streamExtractJob: Job? = null
    private var progressJob: Job? = null
    private var isSeekingUser = false

    // Active fallback candidates for the track currently being played
    private var currentCandidates: List<AudioStreamInfo> = emptyList()
    private var currentCandidateIndex: Int = 0
    private var hasRefreshedCandidatesForCurrentTrack: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { state ->
                state.copy(playerState = state.playerState.copy(isPlaying = isPlaying))
            }
            if (isPlaying) {
                startProgressTicker()
            } else {
                stopProgressTicker()
                syncPlaybackPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _uiState.update {
                        it.copy(playerState = it.playerState.copy(isBuffering = true))
                    }
                }
                Player.STATE_READY -> {
                    val controllerDuration = mediaController?.duration?.takeIf { it > 0L } ?: 0L
                    _uiState.update { state ->
                        val fallbackDuration = (state.playerState.currentTrack?.durationSec ?: 0L) * 1000L
                        state.copy(
                            playerState = state.playerState.copy(
                                isBuffering = false,
                                playbackErrorRes = null,
                                durationMs = if (controllerDuration > 0L) controllerDuration else fallbackDuration
                            )
                        )
                    }
                    syncPlaybackPosition()
                }
                Player.STATE_ENDED -> {
                    _uiState.update {
                        it.copy(playerState = it.playerState.copy(isBuffering = false))
                    }
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> {
                    _uiState.update {
                        it.copy(playerState = it.playerState.copy(isBuffering = false))
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val httpStatus = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            Log.e(
                TAG,
                "PlaybackException code=${error.errorCodeName} http=$httpStatus candidate=${currentCandidateIndex + 1}/${currentCandidates.size}",
                error
            )

            // 1. Try next stream candidate (e.g., M4A -> Opus -> HLS -> DASH -> MP4)
            if (currentCandidateIndex + 1 < currentCandidates.size) {
                currentCandidateIndex += 1
                val track = _uiState.value.playerState.currentTrack
                if (track != null) {
                    Log.w(TAG, "Falling back to candidate #$currentCandidateIndex: ${currentCandidates[currentCandidateIndex].formatLabel}")
                    viewModelScope.launch {
                        playCandidate(track, currentCandidates[currentCandidateIndex])
                    }
                    return
                }
            }

            // 2. If all cached candidates failed, try one fresh re-extraction from YouTube
            if (!hasRefreshedCandidatesForCurrentTrack && NetworkUtils.isNetworkAvailable(app)) {
                val state = _uiState.value.playerState
                val track = state.currentTrack
                if (track != null) {
                    hasRefreshedCandidatesForCurrentTrack = true
                    Log.w(TAG, "Refreshing stream candidates for ${track.title}")
                    startTrackPlayback(
                        queue = state.queue.ifEmpty { listOf(track) },
                        index = state.currentIndex.coerceAtLeast(0),
                        autoSkipOnFail = false,
                        forceRefresh = true
                    )
                    return
                }
            }

            // 3. Report exact localized cause
            val errorRes = when {
                !NetworkUtils.isNetworkAvailable(app) -> R.string.error_no_internet
                httpStatus == 403 -> R.string.error_http_403
                httpStatus == 429 -> R.string.error_recaptcha
                else -> R.string.error_playback_failed
            }
            _uiState.update { state ->
                state.copy(
                    playerState = state.playerState.copy(
                        isPlaying = false,
                        isBuffering = false,
                        isExtractingStream = false,
                        playbackErrorRes = errorRes
                    )
                )
            }
            _events.tryEmit(SnackbarMessage(errorRes))
        }
    }

    init {
        connectToMusicService()
    }

    private fun connectToMusicService() {
        val sessionToken = SessionToken(app, ComponentName(app, MusicService::class.java))
        val future = MediaController.Builder(app, sessionToken).buildAsync()
        controllerFuture = future

        viewModelScope.launch {
            try {
                val controller = future.await()
                mediaController = controller
                controller.addListener(playerListener)
                _uiState.update { state ->
                    state.copy(
                        playerState = state.playerState.copy(
                            isPlaying = controller.isPlaying,
                            isBuffering = controller.playbackState == Player.STATE_BUFFERING
                        )
                    )
                }
                if (controller.isPlaying) {
                    startProgressTicker()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Deferred MediaController connection", e)
            }
        }
    }

    private suspend fun ensureController(): MediaController? {
        mediaController?.let { return it }
        val existingFuture = controllerFuture
        if (existingFuture != null) {
            return runCatching {
                existingFuture.await().also { ctrl ->
                    if (mediaController == null) {
                        mediaController = ctrl
                        ctrl.addListener(playerListener)
                    }
                }
            }.getOrNull()
        }
        return runCatching {
            val token = SessionToken(app, ComponentName(app, MusicService::class.java))
            val newFuture = MediaController.Builder(app, token).buildAsync()
            controllerFuture = newFuture
            newFuture.await().also { ctrl ->
                mediaController = ctrl
                ctrl.addListener(playerListener)
            }
        }.getOrNull()
    }

    // --- Navigation & UI chrome ---

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectLibraryTab(tab: LibraryTab) {
        _uiState.update { it.copy(activeLibraryTab = tab) }
    }

    fun setFullPlayerVisible(visible: Boolean) {
        _uiState.update { it.copy(isFullPlayerVisible = visible) }
    }

    fun setQueueSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(isQueueSheetVisible = visible) }
    }

    fun setRegionDialogVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                isRegionDialogVisible = visible,
                regionInfo = extractorRepo.getActiveRegionInfo()
            )
        }
    }

    // --- Search ---

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            searchJob?.cancel()
            _uiState.update { it.copy(searchState = SearchUiState.Idle) }
        }
    }

    fun selectSearchFilter(filter: SearchFilter) {
        val current = _uiState.value
        if (current.searchFilter == filter) return
        _uiState.update { it.copy(searchFilter = filter) }
        if (current.searchQuery.isNotBlank()) {
            performSearch(current.searchQuery)
        }
    }

    fun performSearch(rawQuery: String = _uiState.value.searchQuery) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            _uiState.update { it.copy(searchState = SearchUiState.Idle) }
            return
        }

        _uiState.update {
            it.copy(
                activeTab = AppTab.SEARCH,
                searchQuery = query,
                searchState = SearchUiState.Loading,
                regionInfo = extractorRepo.getActiveRegionInfo()
            )
        }

        if (!NetworkUtils.isNetworkAvailable(app)) {
            _uiState.update {
                it.copy(searchState = SearchUiState.Error(R.string.error_no_internet, query))
            }
            return
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            launch { libraryRepo.recordSearchQuery(query) }
            val result = extractorRepo.searchTracks(query, _uiState.value.searchFilter)
            result.fold(
                onSuccess = { tracks ->
                    _uiState.update {
                        it.copy(searchState = SearchUiState.Success(tracks = tracks, query = query))
                    }
                },
                onFailure = { throwable ->
                    if (throwable is CancellationException) throw throwable
                    val msgRes = mapExtractorError(throwable)
                    _uiState.update {
                        it.copy(searchState = SearchUiState.Error(msgRes, query))
                    }
                }
            )
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            libraryRepo.clearSearchHistory()
        }
    }

    // --- Playback & Queue ---

    fun playTrackFromList(track: Track, contextList: List<Track>) {
        val queue = contextList.ifEmpty { listOf(track) }
        val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        hasRefreshedCandidatesForCurrentTrack = false
        startTrackPlayback(queue = queue, index = index, autoSkipOnFail = false)
    }

    fun playQueueItemAt(index: Int) {
        val queue = _uiState.value.playerState.queue
        if (index !in queue.indices) return
        hasRefreshedCandidatesForCurrentTrack = false
        startTrackPlayback(queue = queue, index = index, autoSkipOnFail = false)
    }

    fun addToQueue(track: Track) {
        val currentQueue = _uiState.value.playerState.queue
        if (currentQueue.isEmpty()) {
            playTrackFromList(track, listOf(track))
            return
        }
        val alreadyPresent = currentQueue.any { it.id == track.id }
        if (!alreadyPresent) {
            _uiState.update { state ->
                state.copy(playerState = state.playerState.copy(queue = state.playerState.queue + track))
            }
        }
        _events.tryEmit(SnackbarMessage(R.string.added_to_queue))
    }

    private fun startTrackPlayback(
        queue: List<Track>,
        index: Int,
        autoSkipOnFail: Boolean,
        attemptsRemaining: Int = 2,
        forceRefresh: Boolean = false
    ) {
        val track = queue.getOrNull(index) ?: return
        streamExtractJob?.cancel()
        currentCandidates = emptyList()
        currentCandidateIndex = 0
        if (!forceRefresh) {
            hasRefreshedCandidatesForCurrentTrack = false
        }

        _uiState.update { state ->
            state.copy(
                playerState = state.playerState.copy(
                    currentTrack = track,
                    currentStreamInfo = null,
                    queue = queue,
                    currentIndex = index,
                    isExtractingStream = true,
                    isBuffering = true,
                    positionMs = 0L,
                    durationMs = (track.durationSec * 1000L).coerceAtLeast(0L),
                    playbackErrorRes = null
                )
            )
        }

        if (!NetworkUtils.isNetworkAvailable(app)) {
            _uiState.update { state ->
                state.copy(
                    playerState = state.playerState.copy(
                        isExtractingStream = false,
                        isBuffering = false,
                        playbackErrorRes = R.string.error_no_internet
                    )
                )
            }
            _events.tryEmit(SnackbarMessage(R.string.error_no_internet))
            return
        }

        streamExtractJob = viewModelScope.launch {
            val streamResult = extractorRepo.getAudioStreamCandidates(
                streamPageUrl = track.streamPageUrl,
                forceRefresh = forceRefresh
            )
            streamResult.fold(
                onSuccess = { candidates ->
                    currentCandidates = candidates
                    currentCandidateIndex = 0
                    playCandidate(track, candidates.first())
                    launch { libraryRepo.recordPlay(track) }
                },
                onFailure = { throwable ->
                    if (throwable is CancellationException) throw throwable
                    val msgRes = mapExtractorError(throwable)
                    if (autoSkipOnFail && attemptsRemaining > 0 && index + 1 < queue.size) {
                        _events.tryEmit(SnackbarMessage(R.string.skip_hint))
                        startTrackPlayback(
                            queue = queue,
                            index = index + 1,
                            autoSkipOnFail = true,
                            attemptsRemaining = attemptsRemaining - 1
                        )
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                playerState = state.playerState.copy(
                                    isExtractingStream = false,
                                    isBuffering = false,
                                    playbackErrorRes = msgRes
                                )
                            )
                        }
                        _events.tryEmit(SnackbarMessage(msgRes))
                    }
                }
            )
        }
    }

    private suspend fun playCandidate(track: Track, streamInfo: AudioStreamInfo) {
        val controller = ensureController()
        if (controller == null) {
            _uiState.update { state ->
                state.copy(
                    playerState = state.playerState.copy(
                        isExtractingStream = false,
                        isBuffering = false,
                        playbackErrorRes = R.string.error_player_unavailable
                    )
                )
            }
            _events.tryEmit(SnackbarMessage(R.string.error_player_unavailable))
            return
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { app.getString(R.string.unknown_artist) })
        if (!track.thumbnailUrl.isNullOrBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(track.thumbnailUrl))
        }

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(streamInfo.streamUrl)
            .setMediaMetadata(metadataBuilder.build())
            .apply {
                // Only pin MIME type for manifest streams (HLS/DASH); let ExoPlayer sniff progressive audio
                if (!streamInfo.mimeType.isNullOrBlank()) {
                    setMimeType(streamInfo.mimeType)
                }
            }
            .build()

        _uiState.update { state ->
            state.copy(
                playerState = state.playerState.copy(
                    currentStreamInfo = streamInfo,
                    isExtractingStream = false,
                    isBuffering = true,
                    playbackErrorRes = null
                )
            )
        }

        controller.setMediaItem(mediaItem)
        controller.prepare()
        controller.play()
    }

    fun togglePlayPause() {
        val playerState = _uiState.value.playerState
        val controller = mediaController
        if (controller == null || (controller.mediaItemCount == 0 && playerState.currentTrack != null)) {
            playerState.currentTrack?.let { current ->
                startTrackPlayback(
                    queue = playerState.queue.ifEmpty { listOf(current) },
                    index = playerState.currentIndex.coerceAtLeast(0),
                    autoSkipOnFail = false,
                    forceRefresh = true
                )
            }
            return
        }

        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            controller.play()
        }
    }

    fun skipNext() {
        val playerState = _uiState.value.playerState
        val queue = playerState.queue
        if (queue.isEmpty()) return

        val nextIndex = computeNextIndex(
            queueSize = queue.size,
            currentIndex = playerState.currentIndex,
            shuffle = playerState.isShuffleEnabled,
            allowWrap = true
        ) ?: return
        hasRefreshedCandidatesForCurrentTrack = false
        startTrackPlayback(queue = queue, index = nextIndex, autoSkipOnFail = true)
    }

    fun skipPrevious() {
        val controller = mediaController
        val playerState = _uiState.value.playerState
        if (controller != null && controller.currentPosition > 3_000L) {
            controller.seekTo(0L)
            _uiState.update { it.copy(playerState = it.playerState.copy(positionMs = 0L)) }
            return
        }

        val queue = playerState.queue
        if (queue.isEmpty()) return
        val prevIndex = if (playerState.currentIndex > 0) {
            playerState.currentIndex - 1
        } else {
            queue.lastIndex
        }
        hasRefreshedCandidatesForCurrentTrack = false
        startTrackPlayback(queue = queue, index = prevIndex, autoSkipOnFail = false)
    }

    private fun handleTrackEnded() {
        val playerState = _uiState.value.playerState
        val queue = playerState.queue
        when (playerState.repeatMode) {
            PlaybackRepeatMode.ONE -> {
                mediaController?.let {
                    it.seekTo(0L)
                    it.play()
                }
            }
            PlaybackRepeatMode.ALL -> {
                if (queue.isEmpty()) return
                val nextIndex = computeNextIndex(
                    queueSize = queue.size,
                    currentIndex = playerState.currentIndex,
                    shuffle = playerState.isShuffleEnabled,
                    allowWrap = true
                ) ?: return
                startTrackPlayback(queue = queue, index = nextIndex, autoSkipOnFail = true)
            }
            PlaybackRepeatMode.OFF -> {
                val nextIndex = computeNextIndex(
                    queueSize = queue.size,
                    currentIndex = playerState.currentIndex,
                    shuffle = playerState.isShuffleEnabled,
                    allowWrap = false
                )
                if (nextIndex != null) {
                    startTrackPlayback(queue = queue, index = nextIndex, autoSkipOnFail = true)
                }
            }
        }
    }

    private fun computeNextIndex(
        queueSize: Int,
        currentIndex: Int,
        shuffle: Boolean,
        allowWrap: Boolean
    ): Int? {
        if (queueSize <= 0) return null
        if (queueSize == 1) return if (allowWrap) 0 else null
        if (shuffle) {
            val candidates = (0 until queueSize).filter { it != currentIndex }
            return candidates.random()
        }
        return when {
            currentIndex + 1 < queueSize -> currentIndex + 1
            allowWrap -> 0
            else -> null
        }
    }

    fun toggleShuffle() {
        _uiState.update { state ->
            state.copy(
                playerState = state.playerState.copy(
                    isShuffleEnabled = !state.playerState.isShuffleEnabled
                )
            )
        }
    }

    fun cycleRepeatMode() {
        _uiState.update { state ->
            val nextMode = when (state.playerState.repeatMode) {
                PlaybackRepeatMode.OFF -> PlaybackRepeatMode.ALL
                PlaybackRepeatMode.ALL -> PlaybackRepeatMode.ONE
                PlaybackRepeatMode.ONE -> PlaybackRepeatMode.OFF
            }
            state.copy(playerState = state.playerState.copy(repeatMode = nextMode))
        }
    }

    fun onSeekPreview(positionMs: Long) {
        isSeekingUser = true
        _uiState.update { state ->
            state.copy(playerState = state.playerState.copy(positionMs = positionMs))
        }
    }

    fun onSeekCommit(positionMs: Long) {
        isSeekingUser = false
        mediaController?.seekTo(positionMs)
        _uiState.update { state ->
            state.copy(playerState = state.playerState.copy(positionMs = positionMs))
        }
    }

    fun retryCurrentTrack() {
        val state = _uiState.value.playerState
        val track = state.currentTrack ?: return
        hasRefreshedCandidatesForCurrentTrack = false
        startTrackPlayback(
            queue = state.queue.ifEmpty { listOf(track) },
            index = state.currentIndex.coerceAtLeast(0),
            autoSkipOnFail = false,
            forceRefresh = true
        )
    }

    fun dismissPlaybackError() {
        _uiState.update { state ->
            state.copy(playerState = state.playerState.copy(playbackErrorRes = null))
        }
    }

    // --- Favorites ---

    fun toggleFavorite(track: Track) {
        val currentlyFav = favorites.value.any { it.id == track.id }
        viewModelScope.launch {
            val saved = libraryRepo.toggleFavorite(track, currentlyFav)
            _events.tryEmit(
                SnackbarMessage(if (saved) R.string.added_to_favorites else R.string.removed_from_favorites)
            )
        }
    }

    // --- Progress polling ---

    private fun startProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = viewModelScope.launch {
            while (true) {
                if (!isSeekingUser) {
                    syncPlaybackPosition()
                }
                delay(400L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun syncPlaybackPosition() {
        val controller = mediaController ?: return
        val position = controller.currentPosition.coerceAtLeast(0L)
        val controllerDuration = controller.duration.takeIf { it > 0L }
        _uiState.update { state ->
            val fallbackDuration = (state.playerState.currentTrack?.durationSec ?: 0L) * 1000L
            state.copy(
                playerState = state.playerState.copy(
                    positionMs = position,
                    durationMs = controllerDuration ?: fallbackDuration
                )
            )
        }
    }

    @StringRes
    private fun mapExtractorError(throwable: Throwable): Int = when (throwable) {
        is ExtractorException.NoInternet -> R.string.error_no_internet
        is ExtractorException.ReCaptcha -> R.string.error_recaptcha
        is ExtractorException.ContentUnavailable -> R.string.error_content_unavailable
        is ExtractorException.NoPlayableAudio -> R.string.error_no_audio_stream
        is ExtractorException.SearchFailed -> R.string.error_search_failed
        is ExtractorException.StreamFailed -> R.string.error_stream_failed
        else -> if (!NetworkUtils.isNetworkAvailable(app)) {
            R.string.error_no_internet
        } else {
            R.string.error_generic
        }
    }

    override fun onCleared() {
        stopProgressTicker()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        controllerFuture = null
        super.onCleared()
    }

    companion object {
        private const val TAG = "MusicViewModel"
    }
}
