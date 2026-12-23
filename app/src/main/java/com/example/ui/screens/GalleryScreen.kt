package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CloudFile
import com.example.data.FileCategory
import com.example.data.UiState
import com.example.data.formatBytes
import com.example.data.formatDuration
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.FileThumbnail
import com.example.ui.theme.CatDocsColor
import com.example.ui.theme.CatMusicColor
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun groupHeaderForTimestamp(seconds: Long?): String {
    if (seconds == null || seconds <= 0L) return "Undated"
    val cal = Calendar.getInstance().apply { timeInMillis = seconds * 1000L }
    val today = Calendar.getInstance()
    val isSameDay = cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    if (isSameDay) return "Today"
    today.add(Calendar.DAY_OF_YEAR, -1)
    val isYesterday = cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "Yesterday"
    return SimpleDateFormat("MMMM yyyy", Locale.US).format(Date(seconds * 1000L))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    filesState: UiState<List<CloudFile>>,
    onOpenPhotoPager: (List<CloudFile>, Int) -> Unit,
    onOpenVideoPager: (List<CloudFile>, Int) -> Unit,
    onPlayMusicQueue: (List<CloudFile>, Int) -> Unit,
    onOpenDocument: (CloudFile) -> Unit,
    onOpenHiddenGallery: () -> Unit,
    onToggleFavorite: (CloudFile) -> Unit,
    onTrashFiles: (List<CloudFile>) -> Unit,
    onSaveToDevice: (CloudFile) -> Unit,
    onShareOriginal: (CloudFile) -> Unit,
    onUploadClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmTrashSelected by remember { mutableStateOf(false) }

    val tabs = listOf("Photos", "Videos", "Favorites", "Music", "Documents")
    val files = (filesState as? UiState.Success)?.data.orEmpty()
        .filter { !it.trashed && !it.hidden }
        .sortedByDescending { it.createdAt?.seconds ?: it.updatedAt?.seconds ?: 0L }

    val photos = remember(files) { files.filter { it.fileCategory() == FileCategory.PHOTOS } }
    val videos = remember(files) { files.filter { it.fileCategory() == FileCategory.VIDEOS || it.fileCategory() == FileCategory.MOVIES } }
    val favorites = remember(files) { files.filter { it.favorite } }
    val music = remember(files) { files.filter { it.fileCategory() == FileCategory.MUSIC } }
    val docs = remember(files) { files.filter { it.fileCategory() == FileCategory.DOCUMENTS } }

    val activeSelectable = when (selectedTab) {
        0 -> photos
        1 -> videos
        2 -> favorites
        else -> emptyList()
    }
    val selectedFiles = remember(files, selectedIds) { files.filter { it.id in selectedIds } }

    BackHandler(enabled = selectedIds.isNotEmpty()) {
        selectedIds = emptySet()
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Contextual Multi-Select Bar or Title Bar
        if (selectedIds.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { selectedIds = emptySet() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                    }
                    Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { selectedIds = activeSelectable.map { it.id }.toSet() }) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                    }
                    IconButton(onClick = {
                        selectedFiles.forEach(onToggleFavorite)
                        selectedIds = emptySet()
                    }) { Icon(Icons.Rounded.Favorite, contentDescription = "Toggle favorite") }
                    IconButton(onClick = {
                        selectedFiles.firstOrNull()?.let(onShareOriginal)
                        selectedIds = emptySet()
                    }) { Icon(Icons.Rounded.Share, contentDescription = "Share") }
                    IconButton(onClick = {
                        selectedFiles.forEach(onSaveToDevice)
                        selectedIds = emptySet()
                    }) { Icon(Icons.Rounded.Download, contentDescription = "Download") }
                    IconButton(onClick = { confirmTrashSelected = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Move to Trash")
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Gallery", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onOpenHiddenGallery, modifier = Modifier.testTag("open_hidden_gallery_button")) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Hidden & Private Media")
                }
            }
        }

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx; selectedIds = emptySet() },
                    text = { Text(label, fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Medium) },
                    modifier = Modifier.testTag("gallery_tab_${label.lowercase()}"),
                )
            }
        }

        when (selectedTab) {
            0 -> if (photos.isEmpty()) {
                EmptyVaultState("No photos yet", "Upload original-resolution photos with zero compression.", "Upload Photos", onUploadClick)
            } else {
                DateGroupedMediaGrid(
                    media = photos,
                    columns = 3,
                    selectedIds = selectedIds,
                    onToggleSelect = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
                    onTapItem = { idx ->
                        val item = photos[idx]
                        if (selectedIds.isNotEmpty()) selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
                        else onOpenPhotoPager(photos, idx)
                    },
                )
            }

            1 -> if (videos.isEmpty()) {
                EmptyVaultState("No videos yet", "Stream or play videos offline with seek and resume support.", "Upload Videos", onUploadClick)
            } else {
                DateGroupedMediaGrid(
                    media = videos,
                    columns = 2,
                    selectedIds = selectedIds,
                    onToggleSelect = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
                    onTapItem = { idx ->
                        val item = videos[idx]
                        if (selectedIds.isNotEmpty()) selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
                        else onOpenVideoPager(videos, idx)
                    },
                )
            }

            2 -> if (favorites.isEmpty()) {
                EmptyVaultState("No favorites yet", "Mark photos, videos, or files with a heart to build your favorite album.")
            } else {
                val favPhotos = remember(favorites) { favorites.filter { it.fileCategory() == FileCategory.PHOTOS } }
                val favVideos = remember(favorites) { favorites.filter { it.fileCategory() == FileCategory.VIDEOS || it.fileCategory() == FileCategory.MOVIES } }
                DateGroupedMediaGrid(
                    media = favorites,
                    columns = 3,
                    selectedIds = selectedIds,
                    onToggleSelect = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
                    onTapItem = { idx ->
                        val item = favorites[idx]
                        if (selectedIds.isNotEmpty()) {
                            selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
                        } else {
                            when (item.fileCategory()) {
                                FileCategory.PHOTOS -> onOpenPhotoPager(favPhotos, favPhotos.indexOfFirst { it.id == item.id }.coerceAtLeast(0))
                                FileCategory.VIDEOS, FileCategory.MOVIES -> onOpenVideoPager(favVideos, favVideos.indexOfFirst { it.id == item.id }.coerceAtLeast(0))
                                else -> onOpenDocument(item)
                            }
                        }
                    },
                )
            }

            3 -> if (music.isEmpty()) {
                EmptyVaultState("No music yet", "Play tracks in the background with lock-screen controls.", "Upload Audio", onUploadClick)
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(music, key = { _, t -> t.id }) { idx, track ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().clickable { onPlayMusicQueue(music, idx) }.testTag("gallery_track_${track.id}"),
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(CatMusicColor.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = CatMusicColor)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${formatDuration(track.durationMs)} · ${formatBytes(track.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onPlayMusicQueue(music, idx) }) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${track.name}", tint = CatMusicColor) }
                            }
                        }
                    }
                }
            }

            4 -> if (docs.isEmpty()) {
                EmptyVaultState("No documents yet", "Preview PDFs directly inside MyCloud and share originals securely.", "Upload Documents", onUploadClick)
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    items(docs, key = { it.id }) { doc ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().clickable { onOpenDocument(doc) }.testTag("gallery_doc_${doc.id}"),
                        ) {
                            Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(CatDocsColor.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Description, contentDescription = null, tint = CatDocsColor)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(doc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatBytes(doc.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onSaveToDevice(doc) }) { Icon(Icons.Rounded.Download, contentDescription = "Save document") }
                                IconButton(onClick = { onShareOriginal(doc) }) { Icon(Icons.Rounded.Share, contentDescription = "Share document") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmTrashSelected) {
        AlertDialog(
            onDismissRequest = { confirmTrashSelected = false },
            title = { Text("Move ${selectedIds.size} item${if (selectedIds.size == 1) "" else "s"} to Trash?") },
            text = { Text("You can restore them anytime from Settings → Privacy & Security → Recently Deleted / Trash.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onTrashFiles(selectedFiles)
                        selectedIds = emptySet()
                        confirmTrashSelected = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Move to Trash") }
            },
            dismissButton = { TextButton(onClick = { confirmTrashSelected = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DateGroupedMediaGrid(
    media: List<CloudFile>,
    columns: Int,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onTapItem: (Int) -> Unit,
) {
    val grouped = remember(media) {
        media.mapIndexed { idx, file -> idx to file }
            .groupBy { (_, f) -> groupHeaderForTimestamp(f.createdAt?.seconds ?: f.updatedAt?.seconds) }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        grouped.forEach { (dateLabel, entries) ->
            item(key = "hdr_$dateLabel") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(dateLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    Text("${entries.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(entries.chunked(columns)) { rowEntries ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowEntries.forEach { (globalIdx, file) ->
                        val isSelected = file.id in selectedIds
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(if (columns == 2) 1.25f else 1f)
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .combinedClickable(
                                    onClick = { onTapItem(globalIdx) },
                                    onLongClick = { onToggleSelect(file.id) },
                                )
                                .testTag("gallery_media_${file.id}"),
                        ) {
                            FileThumbnail(file = file, cornerRadius = 12.dp, modifier = Modifier.fillMaxSize())
                            if (file.durationMs > 0L) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                                ) {
                                    Text(formatDuration(file.durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                }
                            }
                            if (file.favorite) {
                                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color.Red, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(16.dp))
                            }
                            if (isSelected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp))
                            }
                        }
                    }
                    repeat(columns - rowEntries.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun HiddenMediaScreen(
    hiddenFiles: List<CloudFile>,
    onBack: () -> Unit,
    onOpenPhotoPager: (List<CloudFile>, Int) -> Unit,
    onOpenVideoPager: (List<CloudFile>, Int) -> Unit,
    onUnhide: (CloudFile) -> Unit,
) {
    BackHandler(onBack = onBack)
    val photos = remember(hiddenFiles) { hiddenFiles.filter { it.fileCategory() == FileCategory.PHOTOS } }
    val videos = remember(hiddenFiles) { hiddenFiles.filter { it.fileCategory() == FileCategory.VIDEOS || it.fileCategory() == FileCategory.MOVIES } }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Hidden / Private Media", style = MaterialTheme.typography.titleLarge)
                Text("${hiddenFiles.size} hidden item${if (hiddenFiles.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (hiddenFiles.isEmpty()) {
            EmptyVaultState("Nothing hidden", "Use 'Hide from Gallery' in the file menu to keep private photos or videos here.")
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(hiddenFiles, key = { it.id }) { file ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth().clickable {
                            when (file.fileCategory()) {
                                FileCategory.PHOTOS -> onOpenPhotoPager(photos, photos.indexOfFirst { it.id == file.id }.coerceAtLeast(0))
                                FileCategory.VIDEOS, FileCategory.MOVIES -> onOpenVideoPager(videos, videos.indexOfFirst { it.id == file.id }.coerceAtLeast(0))
                                else -> {}
                            }
                        },
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            FileThumbnail(file = file, modifier = Modifier.size(48.dp), cornerRadius = 10.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatBytes(file.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onUnhide(file) }) {
                                Icon(Icons.Rounded.Visibility, contentDescription = "Restore to Gallery")
                            }
                        }
                    }
                }
            }
        }
    }
}
