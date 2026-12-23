package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CloudFile
import com.example.data.RecentActivity
import com.example.data.RecentActivityType
import com.example.data.TransferDirection
import com.example.data.TransferLog
import com.example.data.TransferStatus
import com.example.data.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatDateTime(seconds: Long?): String {
    if (seconds == null || seconds <= 0L) return "Just now"
    return SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US).format(Date(seconds * 1000L))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UploadHistoryScreen(
    transfers: List<TransferLog>,
    onBack: () -> Unit,
    onRetryFailed: (TransferLog) -> Unit,
    onDeleteHistoryIds: (Collection<String>) -> Unit,
    onClearAllHistory: () -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<TransferStatus?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }

    BackHandler {
        if (selectedIds.isNotEmpty()) selectedIds = emptySet() else onBack()
    }

    val filtered = remember(transfers, search, statusFilter) {
        val q = search.trim().lowercase(Locale.US)
        transfers
            .filter { log ->
                (statusFilter == null || log.transferStatus() == statusFilter) &&
                    (q.isEmpty() || log.fileName.lowercase(Locale.US).contains(q) || log.accountName.lowercase(Locale.US).contains(q))
            }
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (selectedIds.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedIds = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = "Clear selection") }
                    Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { selectedIds = filtered.map { it.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, contentDescription = "Select all") }
                    IconButton(onClick = { showDeleteSelectedConfirm = true }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete selected history") }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Upload History", style = MaterialTheme.typography.titleLarge)
                    Text("Removing entries never deletes cloud files", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (transfers.isNotEmpty()) {
                    IconButton(onClick = { showClearAllConfirm = true }, modifier = Modifier.testTag("clear_all_history_button")) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear all history")
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search transfer history") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(selected = statusFilter == null, onClick = { statusFilter = null }, label = { Text("All") })
            }
            items(listOf(TransferStatus.COMPLETED, TransferStatus.FAILED, TransferStatus.PENDING, TransferStatus.IN_PROGRESS)) { st ->
                FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st.label) })
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No transfer history matches your filter.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { log ->
                    val isSelected = log.id in selectedIds
                    val statusColor = when (log.transferStatus()) {
                        TransferStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
                        TransferStatus.FAILED, TransferStatus.CANCELLED -> MaterialTheme.colorScheme.error
                        TransferStatus.IN_PROGRESS, TransferStatus.PENDING -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = (if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { if (selectedIds.isNotEmpty()) selectedIds = if (isSelected) selectedIds - log.id else selectedIds + log.id },
                                onLongClick = { selectedIds = if (isSelected) selectedIds - log.id else selectedIds + log.id },
                            ),
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle
                                else if (log.direction == TransferDirection.UPLOAD.name) Icons.Rounded.Upload else Icons.Rounded.Download,
                                contentDescription = log.direction,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else statusColor,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(log.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${formatBytes(log.sizeBytes)} · ${log.accountName.ifBlank { log.providerId.ifBlank { "MyCloud" } }} · ${formatDateTime(log.createdAt?.seconds)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(log.transferStatus().label, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.SemiBold)
                                if (log.errorMessage.isNotBlank()) {
                                    Text(log.errorMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (log.transferStatus() == TransferStatus.FAILED && log.sourceUriString.isNotBlank()) {
                                IconButton(onClick = { onRetryFailed(log) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Retry upload")
                                }
                            }
                            IconButton(onClick = { onDeleteHistoryIds(listOf(log.id)) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete history entry")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text("Clear All Upload History?") },
            text = { Text("This only clears the history log (${transfers.size} entries). Your actual cloud files in ImageKit or Device Vault will NOT be deleted.") },
            confirmButton = {
                TextButton(
                    onClick = { onClearAllHistory(); selectedIds = emptySet(); showClearAllConfirm = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Clear History") }
            },
            dismissButton = { TextButton(onClick = { showClearAllConfirm = false }) { Text("Cancel") } },
        )
    }

    if (showDeleteSelectedConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedConfirm = false },
            title = { Text("Delete ${selectedIds.size} History Entries?") },
            text = { Text("Actual cloud files will NOT be deleted.") },
            confirmButton = {
                TextButton(
                    onClick = { onDeleteHistoryIds(selectedIds); selectedIds = emptySet(); showDeleteSelectedConfirm = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteSelectedConfirm = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentFilesScreen(
    recent: List<RecentActivity>,
    allFiles: List<CloudFile>,
    onBack: () -> Unit,
    onOpenFile: (CloudFile) -> Unit,
    onRemoveRecentIds: (Collection<String>) -> Unit,
    onClearAllRecent: () -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var sortByNewest by remember { mutableStateOf(true) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    BackHandler {
        if (selectedIds.isNotEmpty()) selectedIds = emptySet() else onBack()
    }

    val filtered = remember(recent, search, sortByNewest) {
        val q = search.trim().lowercase(Locale.US)
        val base = recent.filter { q.isEmpty() || it.fileName.lowercase(Locale.US).contains(q) }
        if (sortByNewest) base.sortedByDescending { it.createdAt?.seconds ?: 0L }
        else base.sortedBy { it.fileName.lowercase(Locale.US) }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (selectedIds.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedIds = emptySet() }) { Icon(Icons.Rounded.Close, contentDescription = "Clear selection") }
                    Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { selectedIds = filtered.map { it.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, contentDescription = "Select all") }
                    IconButton(onClick = { onRemoveRecentIds(selectedIds); selectedIds = emptySet() }) { Icon(Icons.Rounded.Delete, contentDescription = "Remove from Recent") }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Recent Files", style = MaterialTheme.typography.titleLarge)
                    Text("Removing from Recent never deletes cloud files", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (recent.isNotEmpty()) {
                    IconButton(onClick = { showClearAllConfirm = true }, modifier = Modifier.testTag("clear_all_recent_button")) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear all recent")
                    }
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search recent files") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = sortByNewest, onClick = { sortByNewest = true }, label = { Text("Newest") })
            FilterChip(selected = !sortByNewest, onClick = { sortByNewest = false }, label = { Text("Name") })
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No recent activity yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    val matchFile = allFiles.firstOrNull { !it.trashed && it.id == item.fileId }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = (if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (selectedIds.isNotEmpty()) selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                    else if (matchFile != null) onOpenFile(matchFile)
                                },
                                onLongClick = { selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id },
                            ),
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            ) {
                                Text(
                                    text = when (item.type()) {
                                        RecentActivityType.OPENED -> "Opened"
                                        RecentActivityType.UPLOADED -> "Uploaded"
                                        RecentActivityType.DOWNLOADED -> "Saved"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${formatBytes(item.sizeBytes)} · ${formatDateTime(item.createdAt?.seconds)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onRemoveRecentIds(listOf(item.id)) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove from Recent")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text("Clear All Recent Activity?") },
            text = { Text("This only clears your Recent Files list. Actual cloud files will NOT be deleted.") },
            confirmButton = {
                TextButton(
                    onClick = { onClearAllRecent(); selectedIds = emptySet(); showClearAllConfirm = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Clear Recent") }
            },
            dismissButton = { TextButton(onClick = { showClearAllConfirm = false }) { Text("Cancel") } },
        )
    }
}
