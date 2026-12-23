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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CloudFile
import com.example.data.CloudFolder
import com.example.data.FileCategory
import com.example.data.PinSecurityHelper
import com.example.data.ProviderStatus
import com.example.data.ProviderType
import com.example.data.ROOT_FOLDER_ID
import com.example.data.ShareLink
import com.example.data.SortField
import com.example.data.SortOrder
import com.example.data.StorageProviderConfig
import com.example.data.UiState
import com.example.data.formatBytes
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.FileThumbnail
import com.example.ui.components.SkeletonLoadingList
import com.example.viewmodel.FileBrowserFilter

@Composable
fun FilesScreen(
    foldersState: UiState<List<CloudFolder>>,
    filesState: UiState<List<CloudFile>>,
    providers: List<StorageProviderConfig>,
    currentFolderId: String,
    browserFilter: FileBrowserFilter,
    activeCategoryFilter: FileCategory?,
    searchQuery: String,
    sortField: SortField,
    sortOrder: SortOrder,
    gridView: Boolean,
    selectedFileIds: Set<String>,
    breadcrumbs: List<CloudFolder>,
    onNavigateFolder: (String) -> Unit,
    onFilterChange: (FileBrowserFilter) -> Unit,
    onClearCategory: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortField, SortOrder) -> Unit,
    onToggleGridView: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onClearSelection: () -> Unit,
    onOpenFile: (CloudFile) -> Unit,
    onUploadFiles: () -> Unit,
    onUploadFolder: () -> Unit,
    onCreateFolder: (String, String?) -> Unit,
    onSetFolderLock: (CloudFolder, String?) -> Unit,
    onRenameFolder: (CloudFolder, String) -> Unit,
    onToggleFolderFavorite: (CloudFolder) -> Unit,
    onTrashFolder: (CloudFolder) -> Unit,
    onRestoreFolder: (CloudFolder) -> Unit,
    onDeleteFolderForever: (CloudFolder) -> Unit,
    onRenameFile: (CloudFile, String) -> Unit,
    onMoveFiles: (Collection<String>, String) -> Unit,
    onCopyFile: (CloudFile, String, String?) -> Unit,
    onToggleFavorite: (CloudFile) -> Unit,
    onSetFileHidden: (CloudFile, Boolean) -> Unit,
    onDeleteLocalCopyOnly: (CloudFile) -> Unit,
    onTrashFiles: (List<CloudFile>) -> Unit,
    onRestoreFiles: (List<CloudFile>) -> Unit,
    onDeleteFilesForever: (List<CloudFile>) -> Unit,
    onSaveToDevice: (CloudFile) -> Unit,
    onShareOriginal: (CloudFile) -> Unit,
    onCreateShareLink: (CloudFile, String?, Int?, (ShareLink) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val allFolders = (foldersState as? UiState.Success)?.data.orEmpty()
    val allFiles = (filesState as? UiState.Success)?.data.orEmpty()
    val providerNames = remember(providers) { providers.associate { it.id to it.name } }

    var showSortMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTargetFile by remember { mutableStateOf<CloudFile?>(null) }
    var renameTargetFolder by remember { mutableStateOf<CloudFolder?>(null) }
    var lockTargetFolder by remember { mutableStateOf<CloudFolder?>(null) }
    var unlockPromptFolder by remember { mutableStateOf<CloudFolder?>(null) }
    var moveTargetIds by remember { mutableStateOf<List<String>?>(null) }
    var copyTargetFile by remember { mutableStateOf<CloudFile?>(null) }
    var shareTargetFile by remember { mutableStateOf<CloudFile?>(null) }
    var createdShareLink by remember { mutableStateOf<ShareLink?>(null) }
    var infoFile by remember { mutableStateOf<CloudFile?>(null) }
    var confirmPermanentDeleteFiles by remember { mutableStateOf<List<CloudFile>?>(null) }

    BackHandler(enabled = selectedFileIds.isNotEmpty() || currentFolderId != ROOT_FOLDER_ID || activeCategoryFilter != null) {
        when {
            selectedFileIds.isNotEmpty() -> onClearSelection()
            activeCategoryFilter != null -> onClearCategory()
            currentFolderId != ROOT_FOLDER_ID -> {
                val parent = breadcrumbs.dropLast(1).lastOrNull()?.id ?: ROOT_FOLDER_ID
                onNavigateFolder(parent)
            }
        }
    }

    val q = searchQuery.trim().lowercase()
    val visibleFolders = remember(allFolders, currentFolderId, browserFilter, activeCategoryFilter, q) {
        if (activeCategoryFilter != null) emptyList()
        else allFolders.filter { folder ->
            val matchesTrash = if (browserFilter == FileBrowserFilter.TRASH) folder.trashed else !folder.trashed
            val matchesSearch = q.isEmpty() || folder.name.lowercase().contains(q)
            val matchesScope = when {
                q.isNotEmpty() -> true
                browserFilter == FileBrowserFilter.TRASH -> true
                browserFilter == FileBrowserFilter.FAVORITES -> folder.favorite
                browserFilter == FileBrowserFilter.RECENT -> true
                else -> folder.parentFolderId == currentFolderId
            }
            matchesTrash && matchesSearch && matchesScope
        }.sortedBy { it.name.lowercase() }
    }

    val visibleFiles = remember(allFiles, currentFolderId, browserFilter, activeCategoryFilter, q, sortField, sortOrder) {
        val filtered = allFiles.filter { file ->
            val matchesTrash = if (browserFilter == FileBrowserFilter.TRASH) file.trashed else !file.trashed
            val matchesSearch = q.isEmpty() || file.name.lowercase().contains(q)
            val matchesCat = activeCategoryFilter == null || file.fileCategory() == activeCategoryFilter
            val matchesScope = when {
                activeCategoryFilter != null -> true
                q.isNotEmpty() -> true
                browserFilter == FileBrowserFilter.TRASH -> true
                browserFilter == FileBrowserFilter.FAVORITES -> file.favorite
                browserFilter == FileBrowserFilter.RECENT -> true
                else -> file.folderId == currentFolderId
            }
            matchesTrash && matchesSearch && matchesCat && matchesScope
        }
        val sorted = when (sortField) {
            SortField.NAME -> filtered.sortedBy { it.name.lowercase() }
            SortField.SIZE -> filtered.sortedBy { it.sizeBytes }
            SortField.DATE -> filtered.sortedBy { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
            SortField.TYPE -> filtered.sortedBy { it.category }
        }
        if (sortOrder == SortOrder.DESC) sorted.reversed() else sorted
    }

    val selectedFiles = allFiles.filter { it.id in selectedFileIds }

    fun handleOpenFolder(folder: CloudFolder) {
        if (folder.trashed) return
        if (folder.privateFolder && folder.passwordHash.isNotBlank()) {
            unlockPromptFolder = folder
        } else {
            onNavigateFolder(folder.id)
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (selectedFileIds.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClearSelection) { Icon(Icons.Rounded.Close, contentDescription = "Clear selection") }
                        Text("${selectedFileIds.size} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onSelectAll(visibleFiles.map { it.id }) }) { Icon(Icons.Rounded.SelectAll, contentDescription = "Select all") }
                        if (browserFilter == FileBrowserFilter.TRASH) {
                            IconButton(onClick = { onRestoreFiles(selectedFiles) }) { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore selected") }
                            IconButton(onClick = { confirmPermanentDeleteFiles = selectedFiles }) { Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete selected permanently") }
                        } else {
                            IconButton(onClick = { moveTargetIds = selectedFileIds.toList() }) { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move selected") }
                            IconButton(onClick = { onTrashFiles(selectedFiles) }) { Icon(Icons.Rounded.Delete, contentDescription = "Move selected to trash") }
                        }
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (currentFolderId != ROOT_FOLDER_ID || activeCategoryFilter != null) {
                        IconButton(onClick = {
                            if (activeCategoryFilter != null) onClearCategory()
                            else onNavigateFolder(breadcrumbs.dropLast(1).lastOrNull()?.id ?: ROOT_FOLDER_ID)
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Text(
                        text = activeCategoryFilter?.label ?: breadcrumbs.lastOrNull()?.name ?: "Files",
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("files_sort_button")) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort files")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortField.entries.forEach { field ->
                                DropdownMenuItem(
                                    text = { Text("Sort by ${field.label}" + if (field == sortField) " (${sortOrder.name})" else "") },
                                    onClick = {
                                        val nextOrder = if (field == sortField && sortOrder == SortOrder.ASC) SortOrder.DESC else SortOrder.ASC
                                        onSortChange(field, nextOrder)
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = onToggleGridView, modifier = Modifier.testTag("files_layout_toggle")) {
                        Icon(if (gridView) Icons.Rounded.ViewList else Icons.Rounded.GridView, contentDescription = "Toggle grid/list")
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search files & folders") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("files_search_input"),
            )

            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FileBrowserFilter.entries) { filter ->
                    FilterChip(
                        selected = activeCategoryFilter == null && browserFilter == filter,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("files_filter_${filter.name.lowercase()}"),
                    )
                }
                if (activeCategoryFilter != null) {
                    item {
                        FilterChip(
                            selected = true,
                            onClick = onClearCategory,
                            label = { Text(activeCategoryFilter.label) },
                            trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Clear category", modifier = Modifier.size(16.dp)) },
                        )
                    }
                }
            }

            if (browserFilter == FileBrowserFilter.ALL && activeCategoryFilter == null && breadcrumbs.isNotEmpty()) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        Text("MyCloud", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { onNavigateFolder(ROOT_FOLDER_ID) }.padding(vertical = 4.dp))
                    }
                    items(breadcrumbs, key = { it.id }) { crumb ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(" / ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = crumb.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (crumb.id == currentFolderId) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onNavigateFolder(crumb.id) }.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            if (filesState is UiState.Loading) {
                SkeletonLoadingList(rows = 5)
            } else if (visibleFolders.isEmpty() && visibleFiles.isEmpty()) {
                EmptyVaultState(
                    title = if (browserFilter == FileBrowserFilter.TRASH) "Trash is empty" else "No files here yet",
                    subtitle = if (browserFilter == FileBrowserFilter.TRASH) "Deleted items stay here so you can restore them anytime."
                    else "Tap the + button to upload original files, pick a folder, or create a nested/private folder.",
                    actionLabel = if (browserFilter == FileBrowserFilter.ALL) "Upload Files" else null,
                    onAction = if (browserFilter == FileBrowserFilter.ALL) onUploadFiles else null,
                )
            } else if (gridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visibleFolders, key = { "f_${it.id}" }) { folder ->
                        FolderGridCard(
                            folder = folder,
                            inTrash = browserFilter == FileBrowserFilter.TRASH,
                            onOpen = { handleOpenFolder(folder) },
                            onRename = { renameTargetFolder = folder },
                            onLock = { lockTargetFolder = folder },
                            onFavorite = { onToggleFolderFavorite(folder) },
                            onTrash = { onTrashFolder(folder) },
                            onRestore = { onRestoreFolder(folder) },
                            onDeleteForever = { onDeleteFolderForever(folder) },
                        )
                    }
                    items(visibleFiles, key = { it.id }) { file ->
                        FileGridCard(
                            file = file,
                            accountLabel = providerNames[file.resolvedAccountId()] ?: file.resolvedAccountId(),
                            selected = file.id in selectedFileIds,
                            inTrash = browserFilter == FileBrowserFilter.TRASH,
                            onClick = { if (selectedFileIds.isNotEmpty()) onToggleSelect(file.id) else onOpenFile(file) },
                            onLongClick = { onToggleSelect(file.id) },
                            onRename = { renameTargetFile = file },
                            onMove = { moveTargetIds = listOf(file.id) },
                            onCopy = { copyTargetFile = file },
                            onFavorite = { onToggleFavorite(file) },
                            onToggleHide = { onSetFileHidden(file, !file.hidden) },
                            onDeleteLocalCopy = { onDeleteLocalCopyOnly(file) },
                            onSave = { onSaveToDevice(file) },
                            onShareOriginal = { onShareOriginal(file) },
                            onCreateLink = { shareTargetFile = file },
                            onInfo = { infoFile = file },
                            onTrash = { onTrashFiles(listOf(file)) },
                            onRestore = { onRestoreFiles(listOf(file)) },
                            onDeleteForever = { confirmPermanentDeleteFiles = listOf(file) },
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(visibleFolders, key = { "f_${it.id}" }) { folder ->
                        FolderListRow(
                            folder = folder,
                            inTrash = browserFilter == FileBrowserFilter.TRASH,
                            onOpen = { handleOpenFolder(folder) },
                            onRename = { renameTargetFolder = folder },
                            onLock = { lockTargetFolder = folder },
                            onFavorite = { onToggleFolderFavorite(folder) },
                            onTrash = { onTrashFolder(folder) },
                            onRestore = { onRestoreFolder(folder) },
                            onDeleteForever = { onDeleteFolderForever(folder) },
                        )
                    }
                    items(visibleFiles, key = { it.id }) { file ->
                        FileListRow(
                            file = file,
                            accountLabel = providerNames[file.resolvedAccountId()] ?: file.resolvedAccountId(),
                            selected = file.id in selectedFileIds,
                            inTrash = browserFilter == FileBrowserFilter.TRASH,
                            onClick = { if (selectedFileIds.isNotEmpty()) onToggleSelect(file.id) else onOpenFile(file) },
                            onLongClick = { onToggleSelect(file.id) },
                            onRename = { renameTargetFile = file },
                            onMove = { moveTargetIds = listOf(file.id) },
                            onCopy = { copyTargetFile = file },
                            onFavorite = { onToggleFavorite(file) },
                            onToggleHide = { onSetFileHidden(file, !file.hidden) },
                            onDeleteLocalCopy = { onDeleteLocalCopyOnly(file) },
                            onSave = { onSaveToDevice(file) },
                            onShareOriginal = { onShareOriginal(file) },
                            onCreateLink = { shareTargetFile = file },
                            onInfo = { infoFile = file },
                            onTrash = { onTrashFiles(listOf(file)) },
                            onRestore = { onRestoreFiles(listOf(file)) },
                            onDeleteForever = { confirmPermanentDeleteFiles = listOf(file) },
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 18.dp)) {
            FloatingActionButton(
                onClick = { showFabMenu = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("files_fab"),
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = "Upload or create folder")
            }
            DropdownMenu(expanded = showFabMenu, onDismissRequest = { showFabMenu = false }) {
                DropdownMenuItem(text = { Text("Upload Original Files") }, leadingIcon = { Icon(Icons.Rounded.UploadFile, null) }, onClick = { showFabMenu = false; onUploadFiles() })
                DropdownMenuItem(text = { Text("Upload Folder") }, leadingIcon = { Icon(Icons.Rounded.Folder, null) }, onClick = { showFabMenu = false; onUploadFolder() })
                DropdownMenuItem(text = { Text("New Folder / Private") }, leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) }, onClick = { showFabMenu = false; showNewFolderDialog = true })
            }
        }
    }

    if (showNewFolderDialog) {
        NewFolderDialog(
            onDismiss = { showNewFolderDialog = false },
            onCreate = { name, pwd -> onCreateFolder(name, pwd); showNewFolderDialog = false },
        )
    }

    lockTargetFolder?.let { folder ->
        FolderLockDialog(
            folder = folder,
            onDismiss = { lockTargetFolder = null },
            onConfirm = { pwd -> onSetFolderLock(folder, pwd); lockTargetFolder = null },
        )
    }

    unlockPromptFolder?.let { folder ->
        UnlockFolderDialog(
            folder = folder,
            onDismiss = { unlockPromptFolder = null },
            onUnlocked = { unlockPromptFolder = null; onNavigateFolder(folder.id) },
        )
    }

    renameTargetFolder?.let { folder ->
        TextPromptDialog("Rename Folder", "Folder name", folder.name, "Rename", { renameTargetFolder = null }) {
            onRenameFolder(folder, it); renameTargetFolder = null
        }
    }

    renameTargetFile?.let { file ->
        TextPromptDialog("Rename File", "File name", file.name, "Rename", { renameTargetFile = null }) {
            onRenameFile(file, it); renameTargetFile = null
        }
    }

    moveTargetIds?.let { ids ->
        FolderPickerDialog("Move ${ids.size} item${if (ids.size == 1) "" else "s"} to…", allFolders.filter { !it.trashed }, { moveTargetIds = null }) { targetId ->
            onMoveFiles(ids, targetId); moveTargetIds = null
        }
    }

    copyTargetFile?.let { file ->
        CopyFileDialog(
            file = file,
            folders = allFolders.filter { !it.trashed },
            accounts = providers.filter { it.type() != ProviderType.DEVICE_VAULT && it.providerStatus() == ProviderStatus.CONNECTED },
            onDismiss = { copyTargetFile = null },
            onCopy = { folderId, acctId -> onCopyFile(file, folderId, acctId); copyTargetFile = null },
        )
    }

    shareTargetFile?.let { file ->
        CreateShareLinkDialog(file = file, onDismiss = { shareTargetFile = null }) { pwd, days ->
            onCreateShareLink(file, pwd, days) { link -> shareTargetFile = null; createdShareLink = link }
        }
    }

    createdShareLink?.let { link ->
        AlertDialog(
            onDismissRequest = { createdShareLink = null },
            title = { Text("Private Share Link Ready") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(link.shareUrl.ifBlank { "Token: ${link.shareToken}" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(if (link.shareUrl.isNotBlank()) "Read-only private link created." else "Link metadata saved in Firestore. Configure your HTTPS proxy URL to serve external links.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { clipboard.setText(AnnotatedString(link.shareUrl.ifBlank { link.shareToken })); createdShareLink = null }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { createdShareLink = null }) { Text("Close") } },
        )
    }

    confirmPermanentDeleteFiles?.let { filesToDelete ->
        AlertDialog(
            onDismissRequest = { confirmPermanentDeleteFiles = null },
            title = { Text("Permanently Delete ${filesToDelete.size} Cloud File${if (filesToDelete.size == 1) "" else "s"}?") },
            text = {
                Text("This permanently deletes the file${if (filesToDelete.size == 1) "" else "s"} from ImageKit cloud storage AND removes all local cached copies. This action cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = { onDeleteFilesForever(filesToDelete); confirmPermanentDeleteFiles = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete Permanently") }
            },
            dismissButton = { TextButton(onClick = { confirmPermanentDeleteFiles = null }) { Text("Cancel") } },
        )
    }

    infoFile?.let { FileInfoDialog(file = it, onDismiss = { infoFile = null }) }
}

@Composable
private fun FolderGridCard(
    folder: CloudFolder,
    inTrash: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onLock: () -> Unit,
    onFavorite: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Folder, contentDescription = "Folder", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                if (folder.privateFolder) Icon(Icons.Rounded.Lock, contentDescription = "Private folder", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.weight(1f))
                if (folder.favorite) Icon(Icons.Rounded.Favorite, contentDescription = "Favorite", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Folder options") }
                    FolderMenu(menu, inTrash, folder.favorite, folder.privateFolder, { menu = false }, onRename, onLock, onFavorite, onTrash, onRestore, onDeleteForever)
                }
            }
            Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (folder.privateFolder) "Password Protected" else folder.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FolderListRow(
    folder: CloudFolder,
    inTrash: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onLock: () -> Unit,
    onFavorite: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Folder, contentDescription = "Folder", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (folder.privateFolder) "Locked · ${folder.path}" else folder.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (folder.privateFolder) Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Folder options") }
                FolderMenu(menu, inTrash, folder.favorite, folder.privateFolder, { menu = false }, onRename, onLock, onFavorite, onTrash, onRestore, onDeleteForever)
            }
        }
    }
}

@Composable
private fun FolderMenu(
    expanded: Boolean,
    inTrash: Boolean,
    favorite: Boolean,
    isPrivate: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onLock: () -> Unit,
    onFavorite: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (inTrash) {
            DropdownMenuItem(text = { Text("Restore") }, leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, null) }, onClick = { onDismiss(); onRestore() })
            DropdownMenuItem(text = { Text("Delete Forever") }, leadingIcon = { Icon(Icons.Rounded.DeleteForever, null) }, onClick = { onDismiss(); onDeleteForever() })
        } else {
            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) }, onClick = { onDismiss(); onRename() })
            DropdownMenuItem(text = { Text(if (isPrivate) "Change/Remove Lock" else "Lock Folder") }, leadingIcon = { Icon(Icons.Rounded.Lock, null) }, onClick = { onDismiss(); onLock() })
            DropdownMenuItem(text = { Text(if (favorite) "Unfavorite" else "Favorite") }, leadingIcon = { Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) }, onClick = { onDismiss(); onFavorite() })
            DropdownMenuItem(text = { Text("Move to Trash") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { onDismiss(); onTrash() })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    file: CloudFile,
    accountLabel: String,
    selected: Boolean,
    inTrash: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onFavorite: () -> Unit,
    onToggleHide: () -> Unit,
    onDeleteLocalCopy: () -> Unit,
    onSave: () -> Unit,
    onShareOriginal: () -> Unit,
    onCreateLink: () -> Unit,
    onInfo: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val borderMod = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = borderMod.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box {
                FileThumbnail(file = file, modifier = Modifier.fillMaxWidth().height(104.dp))
                if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                if (file.hidden) Icon(Icons.Rounded.VisibilityOff, contentDescription = "Hidden", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(16.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatBytes(file.sizeBytes)} · $accountLabel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "File options") }
                    FileActionsMenu(menu, inTrash, file.favorite, file.hidden, file.providerFileId.isNotBlank(), { menu = false }, onRename, onMove, onCopy, onFavorite, onToggleHide, onDeleteLocalCopy, onSave, onShareOriginal, onCreateLink, onInfo, onTrash, onRestore, onDeleteForever)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    file: CloudFile,
    accountLabel: String,
    selected: Boolean,
    inTrash: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onFavorite: () -> Unit,
    onToggleHide: () -> Unit,
    onDeleteLocalCopy: () -> Unit,
    onSave: () -> Unit,
    onShareOriginal: () -> Unit,
    onCreateLink: () -> Unit,
    onInfo: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val borderMod = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)) else Modifier
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = borderMod.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FileThumbnail(file = file, modifier = Modifier.size(48.dp), cornerRadius = 10.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${file.fileCategory().label} · ${formatBytes(file.sizeBytes)} · $accountLabel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (file.hidden) Icon(Icons.Rounded.VisibilityOff, contentDescription = "Hidden", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
            if (file.favorite) Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "File options") }
                FileActionsMenu(menu, inTrash, file.favorite, file.hidden, file.providerFileId.isNotBlank(), { menu = false }, onRename, onMove, onCopy, onFavorite, onToggleHide, onDeleteLocalCopy, onSave, onShareOriginal, onCreateLink, onInfo, onTrash, onRestore, onDeleteForever)
            }
        }
    }
}

@Composable
private fun FileActionsMenu(
    expanded: Boolean,
    inTrash: Boolean,
    favorite: Boolean,
    hidden: Boolean,
    hasCloudBackup: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onFavorite: () -> Unit,
    onToggleHide: () -> Unit,
    onDeleteLocalCopy: () -> Unit,
    onSave: () -> Unit,
    onShareOriginal: () -> Unit,
    onCreateLink: () -> Unit,
    onInfo: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (inTrash) {
            DropdownMenuItem(text = { Text("Restore") }, leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, null) }, onClick = { onDismiss(); onRestore() })
            DropdownMenuItem(text = { Text("Delete Permanently") }, leadingIcon = { Icon(Icons.Rounded.DeleteForever, null) }, onClick = { onDismiss(); onDeleteForever() })
        } else {
            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) }, onClick = { onDismiss(); onRename() })
            DropdownMenuItem(text = { Text("Move") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) }, onClick = { onDismiss(); onMove() })
            DropdownMenuItem(text = { Text("Copy (incl. Cross-Account)") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { onDismiss(); onCopy() })
            DropdownMenuItem(text = { Text(if (favorite) "Unfavorite" else "Favorite") }, leadingIcon = { Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) }, onClick = { onDismiss(); onFavorite() })
            DropdownMenuItem(text = { Text(if (hidden) "Unhide from Gallery" else "Hide from Gallery") }, leadingIcon = { Icon(if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, null) }, onClick = { onDismiss(); onToggleHide() })
            DropdownMenuItem(text = { Text("Save to Device") }, leadingIcon = { Icon(Icons.Rounded.Download, null) }, onClick = { onDismiss(); onSave() })
            if (hasCloudBackup) {
                DropdownMenuItem(text = { Text("Remove Local Copy Only") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { onDismiss(); onDeleteLocalCopy() })
            }
            DropdownMenuItem(text = { Text("Share Original") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { onDismiss(); onShareOriginal() })
            DropdownMenuItem(text = { Text("Private Share Link") }, leadingIcon = { Icon(Icons.Rounded.Link, null) }, onClick = { onDismiss(); onCreateLink() })
            DropdownMenuItem(text = { Text("Details") }, leadingIcon = { Icon(Icons.Rounded.Info, null) }, onClick = { onDismiss(); onInfo() })
            DropdownMenuItem(text = { Text("Move to Trash") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { onDismiss(); onTrash() })
        }
    }
}

@Composable
private fun NewFolderDialog(onDismiss: () -> Unit, onCreate: (String, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var protect by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { protect = !protect }) {
                    Checkbox(checked = protect, onCheckedChange = { protect = it })
                    Text("Password-protect private folder")
                }
                if (protect) {
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Folder password (min 4 chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (!protect || password.length >= 4), onClick = { onCreate(name, if (protect) password else null) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderLockDialog(folder: CloudFolder, onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (folder.privateFolder) "Update Folder Lock" else "Lock \"${folder.name}\"") },
        text = {
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("New password (min 4 chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            TextButton(enabled = password.length >= 4, onClick = { onConfirm(password) }) { Text("Set Lock") }
        },
        dismissButton = {
            Row {
                if (folder.privateFolder) {
                    TextButton(onClick = { onConfirm(null) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove Lock") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun UnlockFolderDialog(folder: CloudFolder, onDismiss: () -> Unit, onUnlocked: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Unlock \"${folder.name}\"") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it; err = null }, label = { Text("Folder password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (PinSecurityHelper.verifySecret(input, folder.passwordSalt, folder.passwordHash)) onUnlocked()
                else err = "Incorrect password"
            }) { Text("Unlock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CopyFileDialog(
    file: CloudFile,
    folders: List<CloudFolder>,
    accounts: List<StorageProviderConfig>,
    onDismiss: () -> Unit,
    onCopy: (targetFolderId: String, targetAccountId: String?) -> Unit,
) {
    var selectedFolderId by remember { mutableStateOf(file.folderId.ifBlank { ROOT_FOLDER_ID }) }
    var selectedAccountId by remember { mutableStateOf(file.resolvedAccountId()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Copy \"${file.name}\"") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (accounts.size > 1) {
                    item { Text("Target Cloud Account", style = MaterialTheme.typography.labelMedium) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(accounts, key = { it.id }) { acct ->
                                FilterChip(selected = selectedAccountId == acct.id, onClick = { selectedAccountId = acct.id }, label = { Text(acct.name) })
                            }
                        }
                    }
                }
                item { Text("Target Folder", style = MaterialTheme.typography.labelMedium) }
                item {
                    FilterChip(selected = selectedFolderId == ROOT_FOLDER_ID, onClick = { selectedFolderId = ROOT_FOLDER_ID }, label = { Text("MyCloud (Root)") })
                }
                items(folders, key = { it.id }) { f ->
                    FilterChip(selected = selectedFolderId == f.id, onClick = { selectedFolderId = f.id }, label = { Text(f.path, maxLines = 1) })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCopy(selectedFolderId, selectedAccountId) }) { Text("Copy") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun TextPromptDialog(title: String, label: String, initial: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = value.isNotBlank(), onClick = { onConfirm(value) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderPickerDialog(title: String, folders: List<CloudFolder>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item {
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(ROOT_FOLDER_ID) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text("MyCloud (Root)")
                    }
                }
                items(folders, key = { it.id }) { folder ->
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(folder.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(folder.path, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CreateShareLinkDialog(file: CloudFile, onDismiss: () -> Unit, onCreate: (password: String?, expiresInDays: Int?) -> Unit) {
    var usePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var expiryDays by remember { mutableStateOf<Int?>(7) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Private Share Link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Read-only link for \"${file.name}\". Storage credentials are never exposed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { usePassword = !usePassword }) {
                    Checkbox(checked = usePassword, onCheckedChange = { usePassword = it })
                    Text("Password protection")
                }
                if (usePassword) {
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Link password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Text("Expiration", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "1d", 7 to "7d", 30 to "30d", null to "Never").forEach { (days, lbl) ->
                        FilterChip(selected = expiryDays == days, onClick = { expiryDays = days }, label = { Text(lbl) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !usePassword || password.length >= 4, onClick = { onCreate(if (usePassword) password else null, expiryDays) }) { Text("Create Link") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
