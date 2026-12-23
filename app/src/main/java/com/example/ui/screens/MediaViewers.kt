package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.CloudFile
import com.example.data.formatBytes
import com.example.data.formatDuration
import com.example.media.AudioPlaybackState
import com.example.ui.theme.CatMusicColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun PhotoViewerOverlay(
    photos: List<CloudFile>,
    initialIndex: Int,
    onClose: () -> Unit,
    onToggleFavorite: (CloudFile) -> Unit,
    onToggleHide: (CloudFile) -> Unit,
    onSaveToGallery: (CloudFile) -> Unit,
    onShare: (CloudFile) -> Unit,
    onDeletePermanently: (CloudFile) -> Unit,
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeInitial = initialIndex.coerceIn(0, photos.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { photos.size })
    val filmstripState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)

    var showChrome by remember { mutableStateOf(true) }
    var isCurrentZoomed by remember { mutableStateOf(false) }
    var dismissOffsetY by remember { mutableFloatStateOf(0f) }
    var showDetails by remember { mutableStateOf(false) }
    var confirmDeleteFile by remember { mutableStateOf<CloudFile?>(null) }

    val currentPhoto = photos[pagerState.currentPage.coerceIn(0, photos.lastIndex)]

    // Sync filmstrip + preload adjacent photos for instant swiping
    LaunchedEffect(pagerState.currentPage) {
        isCurrentZoomed = false
        filmstripState.animateScrollToItem(pagerState.currentPage)
        val loader = ImageLoader(context)
        listOf(pagerState.currentPage - 1, pagerState.currentPage + 1)
            .filter { it in photos.indices }
            .forEach { adj ->
                val f = photos[adj]
                val local = File(f.localCachePath)
                val model: Any = if (f.localCachePath.isNotBlank() && local.exists()) local else f.remoteUrl
                if (model is File || (model is String && model.startsWith("https://"))) {
                    loader.enqueue(ImageRequest.Builder(context).data(model).build())
                }
            }
    }

    val bgAlpha = (1f - (dismissOffsetY.coerceAtLeast(0f) / 600f)).coerceIn(0.3f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = bgAlpha)),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentZoomed,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dismissOffsetY.roundToInt()) }
                .pointerInput(isCurrentZoomed) {
                    if (!isCurrentZoomed) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dismissOffsetY > 180f) onClose() else dismissOffsetY = 0f
                            },
                            onDragCancel = { dismissOffsetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                val next = dismissOffsetY + dragAmount
                                if (next >= 0f) dismissOffsetY = next
                            },
                        )
                    }
                },
        ) { page ->
            val file = photos[page]
            ZoomablePhotoPage(
                file = file,
                isActive = page == pagerState.currentPage,
                onSingleTap = { showChrome = !showChrome },
                onZoomChanged = { zoomed ->
                    if (page == pagerState.currentPage) isCurrentZoomed = zoomed
                },
            )
        }

        if (showChrome) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentPhoto.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val res = if (currentPhoto.width > 0 && currentPhoto.height > 0) "${currentPhoto.width}×${currentPhoto.height} · " else ""
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photos.size} · $res${formatBytes(currentPhoto.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
                IconButton(onClick = { showDetails = true }) {
                    Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White)
                }
            }

            // Bottom filmstrip & actions
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.68f))
                    .navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 6.dp),
            ) {
                if (photos.size > 1) {
                    LazyRow(
                        state = filmstripState,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    ) {
                        itemsIndexed(photos, key = { _, p -> p.id }) { idx, item ->
                            val selected = idx == pagerState.currentPage
                            val local = File(item.localCachePath)
                            val model: Any = if (item.localCachePath.isNotBlank() && local.exists()) local else item.thumbnailUrl.ifBlank { item.remoteUrl }
                            AsyncImage(
                                model = model,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(if (selected) 52.dp else 44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp))
                                        else Modifier
                                    )
                                    .clickable { scope.launch { pagerState.animateScrollToPage(idx) } },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    IconButton(onClick = { onToggleFavorite(currentPhoto) }) {
                        Icon(
                            if (currentPhoto.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (currentPhoto.favorite) Color.Red else Color.White,
                        )
                    }
                    IconButton(onClick = { onShare(currentPhoto) }) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                    }
                    IconButton(onClick = { onSaveToGallery(currentPhoto) }) {
                        Icon(Icons.Rounded.Download, contentDescription = "Download original", tint = Color.White)
                    }
                    IconButton(onClick = { onToggleHide(currentPhoto) }) {
                        Icon(
                            if (currentPhoto.hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = if (currentPhoto.hidden) "Unhide" else "Hide",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = { confirmDeleteFile = currentPhoto }) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showDetails) {
        FileInfoDialog(file = currentPhoto, onDismiss = { showDetails = false })
    }

    confirmDeleteFile?.let { file ->
        AlertDialog(
            onDismissRequest = { confirmDeleteFile = null },
            title = { Text("Permanently Delete \"${file.name}\"?") },
            text = { Text("This permanently deletes the photo from cloud storage and local cache. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePermanently(file)
                        confirmDeleteFile = null
                        if (photos.size <= 1) onClose()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete Permanently") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteFile = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ZoomablePhotoPage(
    file: CloudFile,
    isActive: Boolean,
    onSingleTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(isActive) {
        if (!isActive) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    val model: Any = remember(file) {
        val local = File(file.localCachePath)
        if (file.localCachePath.isNotBlank() && local.exists()) local else file.remoteUrl
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(file.id) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            scale = 2.6f
                            onZoomChanged(true)
                        }
                    },
                )
            }
            .pointerInput(file.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    if (nextScale > 1.05f || zoom != 1f) {
                        scale = nextScale
                        offset = if (nextScale > 1.05f) offset + pan else Offset.Zero
                        onZoomChanged(nextScale > 1.05f)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = model,
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

@Composable
fun VideoPlayerOverlay(
    videos: List<CloudFile>,
    initialIndex: Int,
    onClose: () -> Unit,
    onSavePosition: (String, Long) -> Unit,
    onSaveToDevice: (CloudFile) -> Unit,
    onShare: (CloudFile) -> Unit,
) {
    if (videos.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    BackHandler(onBack = onClose)

    val safeInitial = initialIndex.coerceIn(0, videos.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { videos.size })
    var showSpeedMenu by remember { mutableStateOf(false) }
    var speedValue by remember { mutableFloatStateOf(1.0f) }
    var volume by remember { mutableFloatStateOf(1.0f) }
    var muted by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    val currentVideo = videos[pagerState.currentPage.coerceIn(0, videos.lastIndex)]

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val file = videos[page]
            val isSettledActive = page == pagerState.currentPage
            if (isSettledActive) {
                ActiveVideoPage(
                    file = file,
                    speed = speedValue,
                    volume = if (muted) 0f else volume,
                    onSavePosition = { pos -> onSavePosition(file.id, pos) },
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Text(file.name, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        // Top controls bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color.Black.copy(alpha = 0.58f))
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(currentVideo.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${pagerState.currentPage + 1} / ${videos.size} · ${formatBytes(currentVideo.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
            }
            IconButton(onClick = { muted = !muted }) {
                Icon(
                    if (muted || volume == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (muted) "Unmute" else "Mute",
                    tint = Color.White,
                )
            }
            Box {
                IconButton(onClick = { showSpeedMenu = true }) {
                    Icon(Icons.Rounded.Speed, contentDescription = "Playback speed", tint = Color.White)
                }
                DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                    listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        DropdownMenuItem(text = { Text("${spd}x") }, onClick = { speedValue = spd; showSpeedMenu = false })
                    }
                }
            }
            IconButton(onClick = { showInfo = true }) { Icon(Icons.Rounded.Info, contentDescription = "Video info", tint = Color.White) }
            IconButton(onClick = { onSaveToDevice(currentVideo) }) { Icon(Icons.Rounded.Download, contentDescription = "Save original video", tint = Color.White) }
            IconButton(onClick = { onShare(currentVideo) }) { Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White) }
        }

        // Subtle volume control strip above bottom player bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 68.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Slider(
                value = if (muted) 0f else volume,
                onValueChange = { volume = it; muted = it == 0f },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showInfo) FileInfoDialog(file = currentVideo, onDismiss = { showInfo = false })
}

@Composable
private fun ActiveVideoPage(
    file: CloudFile,
    speed: Float,
    volume: Float,
    onSavePosition: (Long) -> Unit,
) {
    val context = LocalContext.current
    val sourceUri = remember(file) {
        val local = File(file.localCachePath)
        when {
            file.localCachePath.isNotBlank() && local.exists() -> android.net.Uri.fromFile(local)
            file.remoteUrl.startsWith("https://") -> android.net.Uri.parse(file.remoteUrl)
            else -> null
        }
    }

    val exoPlayer = remember(sourceUri) {
        ExoPlayer.Builder(context).build().apply {
            if (sourceUri != null) {
                setMediaItem(MediaItem.fromUri(sourceUri))
                prepare()
                if (file.playbackPositionMs > 2000L) seekTo(file.playbackPositionMs)
                playWhenReady = true
            }
        }
    }

    LaunchedEffect(speed, exoPlayer) { exoPlayer.playbackParameters = PlaybackParameters(speed) }
    LaunchedEffect(volume, exoPlayer) { exoPlayer.volume = volume }

    DisposableEffect(exoPlayer) {
        onDispose {
            onSavePosition(exoPlayer.currentPosition.coerceAtLeast(0L))
            exoPlayer.release()
        }
    }

    if (sourceUri != null) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        )
    } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Video source is not available on this device.", color = Color.White)
        }
    }
}

@Composable
fun PdfViewerOverlay(
    file: CloudFile,
    onClose: () -> Unit,
    onSaveToDevice: () -> Unit,
    onShare: () -> Unit,
) {
    BackHandler(onBack = onClose)
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showInfo by remember { mutableStateOf(false) }

    LaunchedEffect(file.localCachePath, pageIndex) {
        withContext(Dispatchers.IO) {
            runCatching {
                val f = File(file.localCachePath)
                if (!f.exists()) error("PDF file is not cached locally yet.")
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount
                        if (renderer.pageCount > 0) {
                            val idx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(idx).use { page ->
                                val rendered = Bitmap.createBitmap(
                                    (page.width * 2).coerceAtMost(2000),
                                    (page.height * 2).coerceAtMost(2800),
                                    Bitmap.Config.ARGB_8888,
                                )
                                rendered.eraseColor(android.graphics.Color.WHITE)
                                page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmap = rendered
                            }
                        }
                    }
                }
            }.onFailure { errorMsg = it.localizedMessage ?: "Could not preview PDF" }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close PDF") }
            Column(modifier = Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pageCount > 0) Text("Page ${pageIndex + 1} of $pageCount", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { showInfo = true }) { Icon(Icons.Rounded.Info, contentDescription = "Document details") }
            IconButton(onClick = onSaveToDevice) { Icon(Icons.Rounded.Download, contentDescription = "Download") }
            IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, contentDescription = "Share") }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            when {
                bitmap != null -> Image(bitmap = bitmap!!.asImageBitmap(), contentDescription = "PDF page ${pageIndex + 1}", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                errorMsg != null -> Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Text("Rendering PDF…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pageCount > 1) {
            Row(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = pageIndex > 0, onClick = { pageIndex-- }) { Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous page") }
                Text("Page ${pageIndex + 1} / $pageCount", style = MaterialTheme.typography.labelSmall)
                IconButton(enabled = pageIndex < pageCount - 1, onClick = { pageIndex++ }) { Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next page") }
            }
        }
    }
    if (showInfo) FileInfoDialog(file = file, onDismiss = { showInfo = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullAudioPlayerSheet(
    state: AudioPlaybackState,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val track = state.currentTrack ?: return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(160.dp).clip(RoundedCornerShape(28.dp)).background(CatMusicColor.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = CatMusicColor, modifier = Modifier.size(64.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(track.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatBytes(track.sizeBytes) + " · Original quality", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.error?.let { Spacer(Modifier.height(6.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(16.dp))
            val duration = state.durationMs.coerceAtLeast(1L)
            Slider(value = (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f), onValueChange = { onSeek((it * duration).toLong()) })
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(state.positionMs), style = MaterialTheme.typography.labelSmall)
                Text(formatDuration(state.durationMs), style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrev, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp)) }
                Surface(onClick = onTogglePlay, shape = CircleShape, color = CatMusicColor, modifier = Modifier.size(68.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (state.playing) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp)) }
            }
        }
    }
}

@Composable
fun FileInfoDialog(file: CloudFile, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File Details", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoRow("Name", file.name)
                InfoRow("Category", file.fileCategory().label)
                InfoRow("MIME Type", file.mimeType)
                InfoRow("Exact Size", "${formatBytes(file.sizeBytes)} (${file.sizeBytes} bytes)")
                if (file.width > 0 && file.height > 0) InfoRow("Resolution", "${file.width} × ${file.height}")
                if (file.durationMs > 0) InfoRow("Duration", formatDuration(file.durationMs))
                InfoRow("Storage Provider", file.storageProvider)
                InfoRow("Storage Account ID", file.resolvedAccountId())
                if (file.providerFilePath.isNotBlank()) InfoRow("Cloud Path", file.providerFilePath)
                InfoRow("Quality", if (file.originalUncompressed) "Original (Uncompressed)" else "Standard")
                if (file.sha256Hash.isNotBlank()) InfoRow("SHA-256", file.sha256Hash.take(20) + "…")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
