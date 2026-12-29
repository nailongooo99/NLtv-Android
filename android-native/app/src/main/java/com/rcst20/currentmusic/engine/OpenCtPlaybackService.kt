@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.app.PendingIntent
import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.*
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONObject

open class OpenCtPlaybackService : MediaSessionService() {
    protected open val privateSpace: Boolean = false
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var tv: OpenCtViewModel
    private var lastItem: MediaItem? = null
    private var lastPosition = 0L
    private var lastDuration = 0L
    private var savedCheckpoint: String? = null
    private var privateSessionId: Long = -1L

    override fun onCreate() {
        super.onCreate()
        // The music service keeps Media3's default notification; video must have its own ID.
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID + if (privateSpace) 2 else 1)
            .setChannelId("openct_playback")
            .setChannelName(R.string.openct_playback_channel)
            .build())
        val app = application as EngineApplication
        tv = engineModel(app, privateSpace)
        privateSessionId = CtPrivacySession.sessionId
        val http = DefaultHttpDataSource.Factory().setUserAgent("OpenCT/1 Android")
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(25_000).setAllowCrossProtocolRedirects(false)
        val biliMediaHttp = DefaultHttpDataSource.Factory().setUserAgent(CT_BILI_WEB_UA)
            .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/", "Origin" to "https://www.bilibili.com"))
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(25_000).setAllowCrossProtocolRedirects(false)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, CtBiliDataSource.Factory(http, biliMediaHttp, tv))))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build()
        fun reloadBili(quality: String? = null) {
            val index = player.currentMediaItemIndex
            if (index < 0 || player.currentMediaItem?.mediaMetadata?.extras?.getLong("biliEpId", 0) == 0L) return
            checkpoint()
            val position = player.currentPosition.coerceAtLeast(0)
            val wantsPlay = player.playWhenReady
            val speed = player.playbackParameters
            val items = (0 until player.mediaItemCount).map { i ->
                val item = player.getMediaItemAt(i)
                if (quality == null || item.mediaMetadata.extras?.getLong("biliEpId", 0) == 0L) item else {
                    val uri = item.localConfiguration?.uri ?: return@map item
                    item.buildUpon().setUri(uri.buildUpon().clearQuery()
                        .appendQueryParameter("owner", tv.state.value.owner.toString())
                        .appendQueryParameter("quality", quality).build()).build()
                }
            }
            player.setMediaItems(items, index, position)
            player.playbackParameters = speed
            player.prepare(); player.playWhenReady = wantsPlay
        }
        tv.videoQuality = { value -> reloadBili(value) }
        player.setPauseAtEndOfMediaItems(!tv.setting("autoplayNext", true))
        tv.videoAutoplay = { enabled -> player.setPauseAtEndOfMediaItems(!enabled) }
        tv.videoPause = { checkpoint(); player.pause() }
        tv.videoStop = { checkpoint(); player.stop(); player.clearMediaItems() }
        val launchIntent = Intent(this, OpenCtPlayerActivity::class.java).putExtra("owner", tv.state.value.owner)
        val launch = PendingIntent.getActivity(this, if (privateSpace) 32 else 31, launchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setId(if (privateSpace) "openct.private.video" else "openct.video").setSessionActivity(launch).build()
        scope.launch {
            app.versionUpdate.gate.collect { gate ->
                if (gate !is CtVersionGate.Current) {
                    checkpoint(); player.stop(); player.clearMediaItems(); stopSelf()
                }
            }
        }
        if (privateSpace) scope.launch {
            CtPrivacySession.state.collect { grant ->
                if (!grant.open) {
                    checkpoint()
                    player.stop(); player.clearMediaItems()
                    stopSelf()
                }
            }
        }
        player.addListener(object : Player.Listener {
            private var renewAt = 0L
            override fun onPlayerError(error: PlaybackException) {
                val ep = player.currentMediaItem?.mediaMetadata?.extras?.getLong("biliEpId", 0) ?: 0
                if (ep <= 0) return
                var cause: Throwable? = error
                var expired = false
                val isDirect = tv.biliPlayback.value[ep]?.transport == "direct"
                while (cause != null) {
                    if (cause is HttpDataSource.InvalidResponseCodeException &&
                        (cause.responseCode == 410 || (cause.responseCode == 403 && isDirect))) expired = true
                    cause = cause.cause
                }
                val decoding = error.errorCode in setOf(PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)
                val now = android.os.SystemClock.elapsedRealtime()
                if ((expired && now - renewAt > 5000) || (decoding && tv.failBiliQuality(ep))) {
                    renewAt = now
                    scope.launch { reloadBili() }
                }
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                saveLast()
                lastItem = mediaItem; lastPosition = player.currentPosition; lastDuration = player.duration
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId) {
                    lastItem = oldPosition.mediaItem; lastPosition = oldPosition.contentPositionMs
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) lastDuration = lastPosition
                    saveLast()
                    lastItem = newPosition.mediaItem; lastPosition = newPosition.contentPositionMs; lastDuration = player.duration
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) checkpoint() }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) checkpoint()
            }
        })
        scope.launch { while (isActive) { delay(5000); if (session?.player?.isPlaying == true) checkpoint() } }
    }
    private fun checkpoint() {
        val player = session?.player ?: return
        if (player.currentMediaItem?.mediaId == lastItem?.mediaId) {
            lastPosition = player.currentPosition; lastDuration = player.duration
        }
        saveLast()
    }
    private fun saveLast() {
        if (privateSpace && !CtReleaseRules.privateCheckpointAllowed(tv.setting("clearWatchOnExit", false),
            CtPrivacySession.state.value.open, privateSessionId, CtPrivacySession.sessionId)) return
        val extras = lastItem?.mediaMetadata?.extras ?: return
        if (extras.getLong("owner") != tv.state.value.owner) return
        val video = runCatching { CtVideo.parse(JSONObject(extras.getString("video").orEmpty())) }.getOrNull() ?: return
        val checkpoint = "${lastItem?.mediaId}|${extras.getLong("owner")}|${lastPosition / 1000}|${lastDuration.coerceAtLeast(0) / 1000}"
        // A paused player must not recreate a history item the user has just deleted.
        if (lastPosition > 0 && checkpoint != savedCheckpoint) {
            tv.record(video, extras.getInt("index"), lastPosition, lastDuration)
            savedCheckpoint = checkpoint
        }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        session.takeIf {
            if (!(application as EngineApplication).versionUpdate.allowed) false
            else if (privateSpace) CtPrivacySession.state.value.open && controllerInfo.uid == android.os.Process.myUid()
            else controllerInfo.uid == android.os.Process.myUid() || controllerInfo.isTrusted
        }
    override fun onTaskRemoved(rootIntent: Intent?) {
        checkpoint()
        if (session?.player?.playWhenReady != true) stopSelf()
    }
    override fun onDestroy() {
        checkpoint(); scope.cancel(); tv.videoPause = null; tv.videoStop = null; tv.videoAutoplay = null; tv.videoQuality = null
        session?.let { it.player.release(); it.release() }; session = null
        super.onDestroy()
    }
}

/** An independent Media3 session keeps private progress and notification metadata isolated. */
class OpenCtPrivatePlaybackService : OpenCtPlaybackService() {
    override val privateSpace = true
}
