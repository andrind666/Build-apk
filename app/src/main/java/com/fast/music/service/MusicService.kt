package com.fast.music.service

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.fast.music.MainActivity
import com.fast.music.network.DownloaderImpl
import java.util.Locale

/**
 * Foreground-capable Media3 [MediaSessionService] hosting [ExoPlayer] and [MediaSession].
 *
 * Uses [ResolvingDataSource] to attach matching YouTube client headers (Origin/Referer/User-Agent)
 * on `googlevideo.com` requests to minimize HTTP 403 rejections during progressive, HLS, or DASH streaming.
 */
class MusicService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val baseHttpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(DownloaderImpl.DEFAULT_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)

        // Attach appropriate Origin/Referer headers for web-client YouTube stream URLs
        val youtubeHeaderFactory = ResolvingDataSource.Factory(baseHttpFactory) { dataSpec ->
            val uri = dataSpec.uri
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
            if (host.contains("googlevideo.com")) {
                val clientParam = uri.getQueryParameter("c")?.uppercase(Locale.ROOT).orEmpty()
                val headers = mutableMapOf<String, String>()
                when {
                    clientParam == "WEB_REMIX" -> {
                        headers["Origin"] = "https://music.youtube.com"
                        headers["Referer"] = "https://music.youtube.com/"
                    }
                    clientParam.startsWith("WEB") || clientParam == "MWEB" || clientParam.startsWith("TV") -> {
                        headers["Origin"] = "https://www.youtube.com"
                        headers["Referer"] = "https://www.youtube.com/"
                    }
                }
                if (headers.isNotEmpty()) {
                    dataSpec.buildUpon()
                        .setHttpRequestHeaders(dataSpec.httpRequestHeaders + headers)
                        .build()
                } else {
                    dataSpec
                }
            } else {
                dataSpec
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(youtubeHeaderFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val sessionActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionActivityIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
