package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.CloudFile
import com.example.data.FileCategory
import com.example.data.UploadTask
import com.example.data.UploadTaskStatus
import com.example.data.VaultFileHelper
import com.example.data.formatBytes
import com.example.media.AudioPlaybackState
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatDocsColor
import com.example.ui.theme.CatMoviesColor
import com.example.ui.theme.CatMusicColor
import com.example.ui.theme.CatOtherColor
import com.example.ui.theme.CatPhotosColor
import com.example.ui.theme.CatVideosColor
import java.io.File

data class CategoryVisual(val icon: ImageVector, val color: Color)

fun categoryVisual(category: FileCategory): CategoryVisual = when (category) {
    FileCategory.PHOTOS -> CategoryVisual(Icons.Rounded.Image, CatPhotosColor)
    FileCategory.VIDEOS -> CategoryVisual(Icons.Rounded.VideoFile, CatVideosColor)
    FileCategory.MUSIC -> CategoryVisual(Icons.Rounded.MusicNote, CatMusicColor)
    FileCategory.DOCUMENTS -> CategoryVisual(Icons.Rounded.Description, CatDocsColor)
    FileCategory.APK -> CategoryVisual(Icons.Rounded.Android, CatApkColor)
    FileCategory.MOVIES -> CategoryVisual(Icons.Rounded.Movie, CatMoviesColor)
    FileCategory.OTHER -> CategoryVisual(Icons.Rounded.FolderZip, CatOtherColor)
}

@Composable
fun FileThumbnail(
    file: CloudFile,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val context = LocalContext.current
    val cat = file.fileCategory()
    val visual = categoryVisual(cat)
    val localExists = remember(file.localCachePath) {
        file.localCachePath.isNotBlank() && File(file.localCachePath).exists()
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(visual.color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            cat == FileCategory.PHOTOS && (localExists || file.thumbnailUrl.startsWith("https://") || file.remoteUrl.startsWith("https://")) -> {
                val modelData: Any = if (localExists) File(file.localCachePath)
                else file.thumbnailUrl.ifBlank { file.remoteUrl }
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(modelData)
                        .crossfade(true)
                        .build(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            (cat == FileCategory.VIDEOS || cat == FileCategory.MOVIES) && localExists -> {
                var thumb by remember(file.localCachePath) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(file.localCachePath) {
                    thumb = VaultFileHelper(context).extractVideoThumbnail(file.localCachePath)
                }
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Icon(visual.icon, contentDescription = file.name, tint = visual.color, modifier = Modifier.size(26.dp))
                }
            }
            cat == FileCategory.MUSIC -> {
                Icon(Icons.Rounded.AudioFile, contentDescription = file.name, tint = visual.color, modifier = Modifier.size(26.dp))
            }
            else -> {
                Icon(visual.icon, contentDescription = file.name, tint = visual.color, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
fun StorageDonutGauge(
    usedRatio: Float,
    centerTitle: String,
    centerSubtitle: String,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
    startColor: Color = MaterialTheme.colorScheme.primary,
    endColor: Color = MaterialTheme.colorScheme.secondary,
) {
    val animatedSweep by animateFloatAsState(
        targetValue = (usedRatio.coerceIn(0f, 1f)) * 270f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "storage_sweep",
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = size.minDimension * 0.11f
            val inset = strokeWidth / 2f + 4f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            if (animatedSweep > 0.5f) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(startColor, endColor, startColor)),
                    startAngle = 135f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = centerSubtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyVaultState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_vault_1798001835418),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(28.dp)),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onAction, modifier = Modifier.testTag("empty_state_action")) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun SkeletonLoadingList(rows: Int = 5) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.55f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.32f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
            }
        }
    }
}

@Composable
fun MiniAudioPlayerBar(
    playbackState: AudioPlaybackState,
    onOpenFull: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playbackState.currentTrack ?: return
    val progress = if (playbackState.durationMs > 0L) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenFull)
            .testTag("mini_audio_bar"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CatMusicColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = CatMusicColor, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (playbackState.buffering) "Buffering…" else if (playbackState.playing) "Playing in background" else "Paused",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onTogglePlay) {
                    Icon(
                        imageVector = if (playbackState.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playbackState.playing) "Pause" else "Play",
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Stop audio")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = CatMusicColor,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadQueueSheet(
    tasks: List<UploadTask>,
    onPause: (String) -> Unit,
    onResume: (UploadTask) -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (UploadTask) -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val failedCount = tasks.count { it.status == UploadTaskStatus.FAILED || it.status == UploadTaskStatus.CANCELLED }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Upload Queue", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Original quality preserved (no compression)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (failedCount > 0) {
                    TextButton(onClick = onRetryAllFailed) { Text("Retry Failed") }
                }
                TextButton(onClick = onClearCompleted) {
                    Text("Clear Done")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (tasks.isEmpty()) {
                Text(
                    "No active or recent uploads.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(tasks, key = { it.id }) { task ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = task.fileName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${formatBytes(task.bytesTransferred)} / ${formatBytes(task.sizeBytes)} · ${task.providerLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    when (task.status) {
                                        UploadTaskStatus.UPLOADING, UploadTaskStatus.QUEUED -> {
                                            IconButton(onClick = { onPause(task.id) }) {
                                                Icon(Icons.Rounded.Pause, contentDescription = "Pause upload")
                                            }
                                            IconButton(onClick = { onCancel(task.id) }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Cancel upload")
                                            }
                                        }
                                        UploadTaskStatus.PAUSED -> {
                                            IconButton(onClick = { onResume(task) }) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume upload", tint = MaterialTheme.colorScheme.primary)
                                            }
                                            IconButton(onClick = { onCancel(task.id) }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Cancel upload")
                                            }
                                        }
                                        UploadTaskStatus.FAILED, UploadTaskStatus.CANCELLED -> {
                                            IconButton(onClick = { onRetry(task) }) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = "Retry upload", tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        UploadTaskStatus.COMPLETED -> {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = "Completed",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(12.dp),
                                            )
                                        }
                                        UploadTaskStatus.DUPLICATE -> {
                                            Icon(
                                                Icons.Rounded.ErrorOutline,
                                                contentDescription = "Duplicate skipped",
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.padding(12.dp),
                                            )
                                        }
                                    }
                                }
                                if (task.status == UploadTaskStatus.UPLOADING || task.status == UploadTaskStatus.PAUSED) {
                                    Spacer(Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { task.progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                    )
                                }
                                task.errorMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when (task.status) {
                                            UploadTaskStatus.PAUSED -> MaterialTheme.colorScheme.primary
                                            UploadTaskStatus.DUPLICATE -> MaterialTheme.colorScheme.tertiary
                                            else -> MaterialTheme.colorScheme.error
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
