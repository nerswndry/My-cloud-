package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.CloudFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class AudioPlaybackState(
    val queue: List<CloudFile> = emptyList(),
    val currentIndex: Int = -1,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
) {
    val currentTrack: CloudFile? get() = queue.getOrNull(currentIndex)
}

object AudioPlayerController {
    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    internal fun updateState(transform: (AudioPlaybackState) -> AudioPlaybackState) {
        _state.update(transform)
    }

    fun playQueue(context: Context, tracks: List<CloudFile>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        _state.value = AudioPlaybackState(
            queue = tracks,
            currentIndex = idx,
            playing = false,
            buffering = true,
        )
        sendAction(context, AudioPlaybackService.ACTION_PLAY_CURRENT)
    }

    fun togglePlayPause(context: Context) {
        sendAction(context, AudioPlaybackService.ACTION_TOGGLE)
    }

    fun next(context: Context) {
        sendAction(context, AudioPlaybackService.ACTION_NEXT)
    }

    fun previous(context: Context) {
        sendAction(context, AudioPlaybackService.ACTION_PREV)
    }

    fun seekTo(context: Context, positionMs: Long) {
        val intent = Intent(context, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_SEEK
            putExtra(AudioPlaybackService.EXTRA_POSITION_MS, positionMs)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        val intent = Intent(context, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_STOP
        }
        context.startService(intent)
    }

    private fun sendAction(context: Context, action: String) {
        val intent = Intent(context, AudioPlaybackService::class.java).apply { this.action = action }
        ContextCompat.startForegroundService(context, intent)
    }
}

class AudioPlaybackService : Service() {

    private var player: MediaPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var progressJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_CURRENT -> startCurrentTrack()
            ACTION_TOGGLE -> togglePlayback()
            ACTION_NEXT -> skipBy(1)
            ACTION_PREV -> skipBy(-1)
            ACTION_SEEK -> {
                val pos = intent.getLongExtra(EXTRA_POSITION_MS, 0L).toInt()
                runCatching { player?.seekTo(pos) }
                AudioPlayerController.updateState { it.copy(positionMs = pos.toLong()) }
            }
            ACTION_STOP -> stopAndRelease()
        }
        return START_NOT_STICKY
    }

    private fun startCurrentTrack() {
        val track = AudioPlayerController.state.value.currentTrack ?: run {
            stopAndRelease()
            return
        }
        val source = when {
            track.localCachePath.isNotBlank() && File(track.localCachePath).exists() -> track.localCachePath
            track.remoteUrl.startsWith("https://") -> track.remoteUrl
            else -> {
                AudioPlayerController.updateState {
                    it.copy(buffering = false, playing = false, error = "Audio source unavailable on device.")
                }
                return
            }
        }

        startForeground(NOTIFICATION_ID, buildNotification(track.name, false))
        releasePlayer()

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(source)
                setOnPreparedListener { ready ->
                    ready.start()
                    AudioPlayerController.updateState {
                        it.copy(
                            playing = true,
                            buffering = false,
                            durationMs = ready.duration.toLong().coerceAtLeast(0L),
                            positionMs = 0L,
                            error = null,
                        )
                    }
                    startProgressTicker()
                    updateNotification(track.name, true)
                }
                setOnCompletionListener {
                    skipBy(1)
                }
                setOnErrorListener { _, _, _ ->
                    AudioPlayerController.updateState {
                        it.copy(playing = false, buffering = false, error = "Could not play audio file.")
                    }
                    true
                }
                prepareAsync()
            }
            player = mp
        } catch (e: Exception) {
            AudioPlayerController.updateState {
                it.copy(playing = false, buffering = false, error = e.localizedMessage ?: "Playback failed")
            }
        }
    }

    private fun togglePlayback() {
        val mp = player ?: run {
            startCurrentTrack()
            return
        }
        val trackName = AudioPlayerController.state.value.currentTrack?.name ?: "MyCloud Audio"
        if (mp.isPlaying) {
            mp.pause()
            AudioPlayerController.updateState { it.copy(playing = false) }
            updateNotification(trackName, false)
        } else {
            mp.start()
            AudioPlayerController.updateState { it.copy(playing = true) }
            startProgressTicker()
            updateNotification(trackName, true)
        }
    }

    private fun skipBy(delta: Int) {
        val st = AudioPlayerController.state.value
        if (st.queue.isEmpty()) return
        val nextIdx = (st.currentIndex + delta + st.queue.size) % st.queue.size
        AudioPlayerController.updateState {
            it.copy(currentIndex = nextIdx, buffering = true, playing = false, error = null)
        }
        startCurrentTrack()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = serviceScope.launch {
            while (isActive) {
                val mp = player
                if (mp != null && mp.isPlaying) {
                    AudioPlayerController.updateState {
                        it.copy(positionMs = mp.currentPosition.toLong().coerceAtLeast(0L))
                    }
                }
                delay(400L)
            }
        }
    }

    private fun stopAndRelease() {
        progressJob?.cancel()
        releasePlayer()
        AudioPlayerController.updateState { AudioPlaybackState() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlayer() {
        progressJob?.cancel()
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MyCloud Audio Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Controls for background cloud music playback"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(title: String, playing: Boolean) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr?.notify(NOTIFICATION_ID, buildNotification(title, playing))
    }

    private fun buildNotification(title: String, playing: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun actionPending(code: Int, action: String) = PendingIntent.getService(
            this,
            code,
            Intent(this, AudioPlaybackService::class.java).apply { this.action = action },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(if (playing) "Playing in background" else "Paused")
            .setContentIntent(openIntent)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_previous, "Prev", actionPending(1, ACTION_PREV))
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                actionPending(2, ACTION_TOGGLE),
            )
            .addAction(android.R.drawable.ic_media_next, "Next", actionPending(3, ACTION_NEXT))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", actionPending(4, ACTION_STOP))
            .build()
    }

    companion object {
        const val CHANNEL_ID = "mycloud_audio_playback"
        const val NOTIFICATION_ID = 4102
        const val ACTION_PLAY_CURRENT = "com.example.action.AUDIO_PLAY_CURRENT"
        const val ACTION_TOGGLE = "com.example.action.AUDIO_TOGGLE"
        const val ACTION_NEXT = "com.example.action.AUDIO_NEXT"
        const val ACTION_PREV = "com.example.action.AUDIO_PREV"
        const val ACTION_SEEK = "com.example.action.AUDIO_SEEK"
        const val ACTION_STOP = "com.example.action.AUDIO_STOP"
        const val EXTRA_POSITION_MS = "extra_position_ms"
    }
}
