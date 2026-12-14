package com.movexa.app.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.movexa.app.data.NetworkClient
import com.movexa.app.data.Store
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.material.icons.filled.VolumeUp
import com.movexa.app.data.MediaItem
import com.movexa.app.data.StreamOption
import kotlinx.coroutines.delay
import java.io.File

/** Lets MainActivity auto-enter PiP when the user leaves while playing. */
object PlayerSession {
    var isPlaying: Boolean = false
    var activity: Activity? = null
    fun enterPip() {
        val act = activity ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                act.enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .build()
                )
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}


@OptIn(UnstableApi::class)
private object PlayerCacheHolder {
    private var cache: SimpleCache? = null

    @Synchronized
    fun get(context: android.content.Context): SimpleCache {
        cache?.let { return it }
        val dir = File(context.cacheDir, "media3_cache").apply { mkdirs() }
        val evictor = LeastRecentlyUsedCacheEvictor(100L * 1024L * 1024L)
        return SimpleCache(dir, evictor, StandaloneDatabaseProvider(context.applicationContext)).also {
            cache = it
        }
    }
}

private enum class PlayerDialog { NONE, SOURCES, SPEED, SUBTITLES, AUDIO, ASPECT }

@Composable
fun PlayerScreen(
    item: MediaItem,
    streams: List<StreamOption>,
    initialStreamIndex: Int,
    startPositionMs: Long,
    autoplay: Boolean,
    onClose: () -> Unit,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val accent = LocalAccent.current

    var streamIndex by remember { mutableIntStateOf(initialStreamIndex.coerceIn(0, streams.lastIndex)) }
    val stream = streams[streamIndex]
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(autoplay) }
    var isBuffering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(startPositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var isFullscreen by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(PlayerDialog.NONE) }
    var subtitleTracks by remember { mutableStateOf<List<String>>(emptyList()) }
    var subtitlesEnabled by remember { mutableStateOf(true) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    val player = remember {
        val renderersFactory = DefaultRenderersFactory(context).apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(
                if (Store.settings().preferSoftwareDecoder) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                }
            )
        }
        ExoPlayer.Builder(context, renderersFactory).build().apply {
            playWhenReady = autoplay
        }
    }

    fun loadStream(option: StreamOption, resumeAt: Long) {
        val uri = if (option.url.startsWith("/")) Uri.fromFile(File(option.url))
        else Uri.parse(option.url)
        val builder = ExoMediaItem.Builder().setUri(uri)
        when (option.type?.lowercase()) {
            "hls", "m3u8" -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            "dash", "mpd" -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
            "mp4" -> builder.setMimeType(MimeTypes.VIDEO_MP4)
        }
        val subtitleOptions = option.subtitles.ifEmpty {
            option.subtitleUrl?.let { listOf(com.movexa.app.data.SubtitleOption(it)) }.orEmpty()
        }
        if (subtitleOptions.isNotEmpty()) {
            builder.setSubtitleConfigurations(subtitleOptions.map { sub ->
                ExoMediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(sub.mimeType ?: MimeTypes.APPLICATION_SUBRIP)
                    .setLanguage(sub.language ?: "und")
                    .setLabel(sub.label)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            })
        }
        option.drm?.let { drm ->
            val schemeUuid = when (drm.scheme.lowercase()) {
                "playready" -> C.PLAYREADY_UUID
                "clearkey" -> C.CLEARKEY_UUID
                else -> C.WIDEVINE_UUID
            }
            builder.setDrmConfiguration(
                ExoMediaItem.DrmConfiguration.Builder(schemeUuid)
                    .setLicenseUri(drm.licenseUrl)
                    .setLicenseRequestHeaders(drm.licenseHeaders)
                    .build()
            )
        }
        val okHttpClient = NetworkClient.client(option.ignoreSsl || Store.settings().ignoreSsl)
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setDefaultRequestProperties(option.headers)
        val upstreamFactory = DefaultDataSource.Factory(context, httpFactory)
        val dataSourceFactory = if (!option.isLive && !option.url.startsWith("/")) {
            CacheDataSource.Factory()
                .setCache(PlayerCacheHolder.get(context))
                .setUpstreamDataSourceFactory(upstreamFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            upstreamFactory
        }
        val mediaSource = DefaultMediaSourceFactory(dataSourceFactory)
            .createMediaSource(builder.build())
        player.setMediaSource(mediaSource, resumeAt)
        player.prepare()
        errorMessage = null
        isBuffering = true
    }

    DisposableEffect(player) {
        val previousOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                PlayerSession.isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    val dur = player.duration.coerceAtLeast(0)
                    durationMs = dur
                    val active = streams.getOrNull(streamIndex)
                    val isInvalidShort = active != null && !active.isLive && !active.url.startsWith("/") && dur in 1L..19_999L
                    if (isInvalidShort) {
                        errorMessage = "Invalid or placeholder stream (<20s). Try another source."
                    } else {
                        errorMessage = null
                    }
                }
                if (state == Player.STATE_ENDED) {
                    onProgress(player.duration.coerceAtLeast(0), player.duration.coerceAtLeast(0))
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                errorMessage = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network error. Check your connection and try again."
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "This source is unavailable right now (server error)."
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                        "This format is not supported on your device. Try another source."
                    else -> error.message ?: "Playback failed."
                }
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val labels = mutableListOf<String>()
                tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.forEach { group ->
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        labels.add(format.label ?: format.language ?: "Subtitle ${labels.size + 1}")
                    }
                }
                subtitleTracks = labels
            }
        }
        player.addListener(listener)
        PlayerSession.activity = activity
        loadStream(streams[streamIndex], startPositionMs)
        onDispose {
            onProgress(player.currentPosition, player.duration.coerceAtLeast(0))
            PlayerSession.isPlaying = false
            player.removeListener(listener)
            player.release()
            activity?.requestedOrientation = previousOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Position ticker + periodic progress save + auto-hide controls.
    LaunchedEffect(player) {
        var ticks = 0
        while (true) {
            delay(500)
            if (!scrubbing) {
                positionMs = player.currentPosition
                if (player.duration > 0) durationMs = player.duration
            }
            ticks++
            if (ticks % 10 == 0 && player.isPlaying) {
                onProgress(player.currentPosition, player.duration.coerceAtLeast(0))
            }
        }
    }
    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(4000)
            controlsVisible = false
        }
    }

    BackHandler { onClose() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    keepScreenOn = true
                    this.resizeMode = resizeMode
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { it.resizeMode = resizeMode },
        )

        // Gesture layer: tap toggles controls, double-tap sides seek.
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        if (stream.isLive) return@detectTapGestures
                        val delta = if (offset.x < size.width / 2) -10_000L else 10_000L
                        player.seekTo((player.currentPosition + delta).coerceAtLeast(0))
                        controlsVisible = true
                    },
                )
            }
        )

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = accent.primary,
                modifier = Modifier.align(Alignment.Center).size(56.dp),
            )
        }

        if (errorMessage != null) {
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Filled.ErrorOutline, contentDescription = null,
                    tint = Color.White, modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Playback failed",
                    style = MaterialTheme.typography.titleLarge, color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    errorMessage ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.75f),
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { loadStream(stream, positionMs) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent.primary),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Retry", color = Color.White) }
                    if (streams.size > 1) {
                        Button(
                            onClick = { dialog = PlayerDialog.SOURCES },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.18f)
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("Change source", color = Color.White) }
                    }
                }
            }
        }

        if (controlsVisible && errorMessage == null) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
                        tint = Color.White,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${item.providerName} · ${stream.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    IconButton(onClick = { PlayerSession.enterPip() }) {
                        Icon(
                            Icons.Filled.PictureInPictureAlt,
                            contentDescription = "Picture in picture",
                            tint = Color.White,
                        )
                    }
                }
            }

            // Center controls
            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                if (!stream.isLive) {
                    IconButton(
                        onClick = {
                            player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                        },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(
                            Icons.Filled.Replay10, contentDescription = "Back 10 seconds",
                            tint = Color.White, modifier = Modifier.size(36.dp),
                        )
                    }
                }
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(accent.primary)
                        .clickable {
                            if (player.isPlaying) player.pause() else player.play()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
                if (!stream.isLive) {
                    IconButton(
                        onClick = { player.seekTo(player.currentPosition + 10_000) },
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(
                            Icons.Filled.Forward10, contentDescription = "Forward 10 seconds",
                            tint = Color.White, modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }

            // Bottom controls
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (stream.isLive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(9.dp).clip(CircleShape)
                                .background(Color(0xFFE53935))
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "LIVE",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    val progress = if (durationMs > 0) {
                        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    } else 0f
                    Slider(
                        value = if (scrubbing) scrubValue else progress,
                        onValueChange = {
                            scrubbing = true
                            scrubValue = it
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0) {
                                player.seekTo((scrubValue * durationMs).toLong())
                            }
                            scrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = accent.primary,
                            activeTrackColor = accent.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                        modifier = Modifier.fillMaxWidth().height(28.dp),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            formatTime(
                                if (scrubbing) (scrubValue * durationMs).toLong() else positionMs
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "-${formatTime((durationMs - positionMs).coerceAtLeast(0))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { dialog = PlayerDialog.SOURCES }) {
                            Icon(
                                Icons.Filled.Settings, contentDescription = "Source and quality",
                                tint = Color.White,
                            )
                        }
                        Text(
                            stream.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { dialog = PlayerDialog.SUBTITLES }) {
                            Icon(
                                Icons.Filled.Subtitles, contentDescription = "Subtitles",
                                tint = if (subtitleTracks.isNotEmpty() && subtitlesEnabled) {
                                    accent.secondary
                                } else Color.White,
                            )
                        }
                        IconButton(onClick = { dialog = PlayerDialog.AUDIO }) {
                            Icon(
                                Icons.Filled.VolumeUp, contentDescription = "Audio track",
                                tint = Color.White,
                            )
                        }
                        IconButton(onClick = { dialog = PlayerDialog.SPEED }) {
                            Icon(
                                Icons.Filled.Speed, contentDescription = "Playback speed",
                                tint = Color.White,
                            )
                        }
                        Text(
                            if (speed == 1f) "1x" else "${speed}x",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        IconButton(onClick = {
                            isFullscreen = !isFullscreen
                            activity?.window?.let { window ->
                                val controller =
                                    WindowCompat.getInsetsController(window, window.decorView)
                                if (isFullscreen) {
                                    controller.systemBarsBehavior =
                                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                    controller.hide(WindowInsetsCompat.Type.systemBars())
                                } else {
                                    controller.show(WindowInsetsCompat.Type.systemBars())
                                }
                            }
                        }) {
                            Icon(
                                if (isFullscreen) Icons.Filled.FullscreenExit
                                else Icons.Filled.Fullscreen,
                                contentDescription = "Fullscreen",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }

    when (dialog) {
        PlayerDialog.SOURCES -> {
            AlertDialog(
                onDismissRequest = { dialog = PlayerDialog.NONE },
                containerColor = NovaColors.SurfaceElevated,
                title = { Text("Source & quality", color = NovaColors.TextPrimary) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        streams.forEachIndexed { index, option ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (index != streamIndex) {
                                            val resumeAt = player.currentPosition
                                            streamIndex = index
                                            loadStream(option, resumeAt)
                                        }
                                        dialog = PlayerDialog.NONE
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        option.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = NovaColors.TextPrimary,
                                    )
                                    option.sizeLabel?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = NovaColors.TextSecondary,
                                        )
                                    }
                                }
                                if (index == streamIndex) {
                                    Icon(
                                        Icons.Filled.Check, contentDescription = "Selected",
                                        tint = accent.primary,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Row {
                        TextButton(onClick = { dialog = PlayerDialog.ASPECT }) { Text("Aspect ratio") }
                        TextButton(onClick = { dialog = PlayerDialog.NONE }) { Text("Close") }
                    }
                },
            )
        }
        PlayerDialog.AUDIO -> {
            val audioGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            AlertDialog(
                onDismissRequest = { dialog = PlayerDialog.NONE },
                containerColor = NovaColors.SurfaceElevated,
                title = { Text("Audio track", color = NovaColors.TextPrimary) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                        .build()
                                    dialog = PlayerDialog.NONE
                                }.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Auto", color = NovaColors.TextPrimary)
                        }
                        var trackNumber = 0
                        audioGroups.forEach { group ->
                            for (trackIndex in 0 until group.length) {
                                val format = group.getTrackFormat(trackIndex)
                                val label = format.label?.takeIf { it.isNotBlank() }
                                    ?: format.language?.takeIf { it.isNotBlank() }
                                    ?: "Audio ${trackNumber + 1}"
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                                                .build()
                                            dialog = PlayerDialog.NONE
                                        }.padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        listOfNotNull(label, format.language?.takeIf { it != label }, format.channelCount.takeIf { it > 0 }?.let { "$it ch" }).joinToString(" · "),
                                        color = NovaColors.TextPrimary,
                                    )
                                }
                                trackNumber++
                            }
                        }
                        if (audioGroups.isEmpty()) {
                            Text("No alternate audio tracks are available.", color = NovaColors.TextSecondary)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = PlayerDialog.NONE }) { Text("Close") } },
            )
        }
        PlayerDialog.ASPECT -> {
            val modes = listOf(
                "Fit" to AspectRatioFrameLayout.RESIZE_MODE_FIT,
                "Fill" to AspectRatioFrameLayout.RESIZE_MODE_FILL,
                "Zoom" to AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            )
            AlertDialog(
                onDismissRequest = { dialog = PlayerDialog.NONE },
                containerColor = NovaColors.SurfaceElevated,
                title = { Text("Aspect ratio", color = NovaColors.TextPrimary) },
                text = {
                    Column {
                        modes.forEach { (label, mode) ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .clickable { resizeMode = mode; dialog = PlayerDialog.NONE }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(label, color = NovaColors.TextPrimary, modifier = Modifier.weight(1f))
                                if (resizeMode == mode) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = accent.primary)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = PlayerDialog.NONE }) { Text("Close") } },
            )
        }
        PlayerDialog.SPEED -> {
            AlertDialog(
                onDismissRequest = { dialog = PlayerDialog.NONE },
                containerColor = NovaColors.SurfaceElevated,
                title = { Text("Playback speed", color = NovaColors.TextPrimary) },
                text = {
                    Column {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        speed = value
                                        player.setPlaybackSpeed(value)
                                        dialog = PlayerDialog.NONE
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (value == 1f) "Normal (1x)" else "${value}x",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = NovaColors.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (speed == value) {
                                    Icon(
                                        Icons.Filled.Check, contentDescription = "Selected",
                                        tint = accent.primary,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dialog = PlayerDialog.NONE }) { Text("Close") }
                },
            )
        }
        PlayerDialog.SUBTITLES -> {
            AlertDialog(
                onDismissRequest = { dialog = PlayerDialog.NONE },
                containerColor = NovaColors.SurfaceElevated,
                title = { Text("Subtitles", color = NovaColors.TextPrimary) },
                text = {
                    Column {
                        if (subtitleTracks.isEmpty()) {
                            Text(
                                "No subtitle tracks are available for this stream.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NovaColors.TextSecondary,
                            )
                        } else {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        subtitlesEnabled = false
                                        player.trackSelectionParameters =
                                            player.trackSelectionParameters.buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                        dialog = PlayerDialog.NONE
                                    }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Off",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = NovaColors.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!subtitlesEnabled) {
                                    Icon(
                                        Icons.Filled.Check, contentDescription = "Selected",
                                        tint = accent.primary,
                                    )
                                }
                            }
                            subtitleTracks.forEachIndexed { index, label ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            subtitlesEnabled = true
                                            val groups = player.currentTracks.groups
                                                .filter { it.type == C.TRACK_TYPE_TEXT }
                                            var remaining = index
                                            var override: TrackSelectionOverride? = null
                                            for (group in groups) {
                                                if (remaining < group.length) {
                                                    override = TrackSelectionOverride(
                                                        group.mediaTrackGroup, remaining
                                                    )
                                                    break
                                                }
                                                remaining -= group.length
                                            }
                                            val builder = player.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            override?.let { builder.setOverrideForType(it) }
                                            player.trackSelectionParameters = builder.build()
                                            dialog = PlayerDialog.NONE
                                        }
                                        .padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = NovaColors.TextPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (subtitlesEnabled && index == 0) {
                                        Icon(
                                            Icons.Filled.Check, contentDescription = "Selected",
                                            tint = accent.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { dialog = PlayerDialog.NONE }) { Text("Close") }
                },
            )
        }
        PlayerDialog.NONE -> Unit
    }
}
