package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountRole
import com.example.data.BackendProxyClient
import com.example.data.CategoryStats
import com.example.data.CloudFile
import com.example.data.CloudFolder
import com.example.data.DEFAULT_IMAGEKIT_ACCOUNT_ID
import com.example.data.DEVICE_VAULT_ACCOUNT_ID
import com.example.data.FileCategory
import com.example.data.MAX_ACTIVE_EXTRA_ACCOUNTS
import com.example.data.LocalSecuritySettings
import com.example.data.MyCloudRepository
import com.example.data.ProviderStatus
import com.example.data.ProviderType
import com.example.data.ROOT_FOLDER_ID
import com.example.data.RecentActivity
import com.example.data.RecentActivityType
import com.example.data.STORAGE_FULL_MESSAGE
import com.example.data.SecurityPreferences
import com.example.data.ShareLink
import com.example.data.SortField
import com.example.data.SortOrder
import com.example.data.StorageProviderConfig
import com.example.data.StorageProviderRouter
import com.example.data.TransferDirection
import com.example.data.TransferLog
import com.example.data.TransferStatus
import com.example.data.UiState
import com.example.data.UploadRouteResult
import com.example.data.UploadTask
import com.example.data.UploadTaskStatus
import com.example.data.UserProfile
import com.example.data.VaultFileHelper
import com.example.data.classifyFileCategory
import com.example.data.formatBytes
import com.example.data.friendlyFirestoreMessage
import com.example.ui.theme.ThemeMode
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class FileBrowserFilter(val label: String) {
    ALL("All Files"),
    RECENT("Recent"),
    FAVORITES("Favorites"),
    TRASH("Trash"),
}

class MyCloudViewModel(
    private val repository: MyCloudRepository,
    private val vaultHelper: VaultFileHelper,
    private val securityPreferences: SecurityPreferences,
    private val backendClient: BackendProxyClient,
    val currentUserId: String,
    currentUser: FirebaseUser?,
) : ViewModel() {

    private val activeUploadJobs = mutableMapOf<String, Job>()

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .toUiStateFlow("profile")

    val foldersState: StateFlow<UiState<List<CloudFolder>>> = repository.observeFolders(currentUserId)
        .toUiStateFlow("folders")

    val filesState: StateFlow<UiState<List<CloudFile>>> = repository.observeFiles(currentUserId)
        .toUiStateFlow("files")

    val providersState: StateFlow<UiState<List<StorageProviderConfig>>> = repository.observeProviders(currentUserId)
        .toUiStateFlow("providers")

    val sharesState: StateFlow<UiState<List<ShareLink>>> = repository.observeShares(currentUserId)
        .toUiStateFlow("shares")

    val transfersState: StateFlow<UiState<List<TransferLog>>> = repository.observeTransfers(currentUserId)
        .toUiStateFlow("transfers")

    val recentState: StateFlow<UiState<List<RecentActivity>>> = repository.observeRecent(currentUserId)
        .toUiStateFlow("recent")

    val localSecurity: StateFlow<LocalSecuritySettings> = securityPreferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = LocalSecuritySettings(),
        )

    private val _uploadTasks = MutableStateFlow<List<UploadTask>>(emptyList())
    val uploadTasks: StateFlow<List<UploadTask>> = _uploadTasks.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    // File Manager navigation & filter states
    private val _currentFolderId = MutableStateFlow(ROOT_FOLDER_ID)
    val currentFolderId: StateFlow<String> = _currentFolderId.asStateFlow()

    private val _browserFilter = MutableStateFlow(FileBrowserFilter.ALL)
    val browserFilter: StateFlow<FileBrowserFilter> = _browserFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortField = MutableStateFlow(SortField.DATE)
    val sortField: StateFlow<SortField> = _sortField.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.DESC)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _gridView = MutableStateFlow(true)
    val gridView: StateFlow<Boolean> = _gridView.asStateFlow()

    private val _selectedFileIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedFileIds: StateFlow<Set<String>> = _selectedFileIds.asStateFlow()

    private val _activeCategoryFilter = MutableStateFlow<FileCategory?>(null)
    val activeCategoryFilter: StateFlow<FileCategory?> = _activeCategoryFilter.asStateFlow()

    private val _isRefreshingProviders = MutableStateFlow(false)
    val isRefreshingProviders: StateFlow<Boolean> = _isRefreshingProviders.asStateFlow()

    private val _isVerifyingAccount = MutableStateFlow<String?>(null)
    val isVerifyingAccount: StateFlow<String?> = _isVerifyingAccount.asStateFlow()

    private val _verifyFeedback = MutableStateFlow<Pair<String, String>?>(null)
    val verifyFeedback: StateFlow<Pair<String, String>?> = _verifyFeedback.asStateFlow()

    val deviceTotalBytes: Long = vaultHelper.getDeviceVaultCapacityBytes()
    val deviceAvailableBytes: Long = vaultHelper.getDeviceVaultAvailableBytes()

    init {
        if (currentUser != null) {
            viewModelScope.launch {
                repository.ensureUserAndDefaultProviders(currentUser, deviceTotalBytes)
                    .onFailure { err -> emitMessage(friendlyFirestoreMessage(err)) }
            }
        }
    }

    private fun <T> Flow<T>.toUiStateFlow(tag: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing $tag", root)
                emit(UiState.Error(friendlyFirestoreMessage(root)))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    fun consumeMessage() {
        _snackbarMessage.value = null
    }

    fun clearVerifyFeedback() {
        _verifyFeedback.value = null
    }

    private fun emitMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun setCurrentFolder(folderId: String) {
        _currentFolderId.value = folderId
        _activeCategoryFilter.value = null
        _browserFilter.value = FileBrowserFilter.ALL
        clearSelection()
    }

    fun setBrowserFilter(filter: FileBrowserFilter) {
        _browserFilter.value = filter
        if (filter != FileBrowserFilter.ALL) {
            _activeCategoryFilter.value = null
        }
        clearSelection()
    }

    fun setCategoryFilter(category: FileCategory?) {
        _activeCategoryFilter.value = category
        if (category != null) {
            _browserFilter.value = FileBrowserFilter.ALL
        }
        clearSelection()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSort(field: SortField, order: SortOrder) {
        _sortField.value = field
        _sortOrder.value = order
    }

    fun toggleGridView() {
        _gridView.value = !_gridView.value
    }

    fun toggleSelection(fileId: String) {
        _selectedFileIds.update { current ->
            if (fileId in current) current - fileId else current + fileId
        }
    }

    fun selectAll(fileIds: List<String>) {
        _selectedFileIds.value = fileIds.toSet()
    }

    fun clearSelection() {
        _selectedFileIds.value = emptySet()
    }

    fun computeCategoryStats(files: List<CloudFile>): List<CategoryStats> {
        val active = files.filter { !it.trashed }
        return FileCategory.entries.map { cat ->
            val matching = active.filter { it.fileCategory() == cat }
            CategoryStats(cat, matching.size, matching.sumOf { it.sizeBytes })
        }
    }

    fun folderBreadcrumb(folders: List<CloudFolder>, folderId: String): List<CloudFolder> {
        val map = folders.associateBy { it.id }
        val chain = mutableListOf<CloudFolder>()
        var cursor: String? = folderId
        val visited = mutableSetOf<String>()
        while (cursor != null && cursor != ROOT_FOLDER_ID && cursor !in visited) {
            visited += cursor
            val node = map[cursor] ?: break
            chain += node
            cursor = node.parentFolderId
        }
        return chain.reversed()
    }

    fun createFolder(
        name: String,
        parentFolderId: String = _currentFolderId.value,
        privatePassword: String? = null,
    ) {
        val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
        val parentPath = if (parentFolderId == ROOT_FOLDER_ID) "/"
        else folders.firstOrNull { it.id == parentFolderId }?.path ?: "/"
        viewModelScope.launch {
            repository.createFolder(name, parentFolderId, parentPath, privatePassword)
                .onSuccess {
                    val label = if (!privatePassword.isNullOrBlank()) "Private folder" else "Folder"
                    emitMessage("$label \"$name\" created")
                }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun setFolderLock(folder: CloudFolder, password: String?) {
        viewModelScope.launch {
            repository.setFolderLock(folder.id, password)
                .onSuccess {
                    emitMessage(
                        if (!password.isNullOrBlank()) "\"${folder.name}\" locked with password"
                        else "Password lock removed from \"${folder.name}\""
                    )
                }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun renameFolder(folder: CloudFolder, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        val parentPath = folder.path.substringBeforeLast('/', "").ifBlank { "" }
        val newPath = "$parentPath/$clean"
        viewModelScope.launch {
            repository.renameFolder(folder.id, clean, newPath)
                .onSuccess { emitMessage("Folder renamed") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleFolderFavorite(folder: CloudFolder) {
        viewModelScope.launch {
            repository.toggleFolderFavorite(folder.id, !folder.favorite)
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun trashFolder(folder: CloudFolder) {
        viewModelScope.launch {
            repository.setFolderTrashed(folder.id, true)
                .onSuccess { emitMessage("Moved \"${folder.name}\" to Trash") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun restoreFolder(folder: CloudFolder) {
        viewModelScope.launch {
            repository.setFolderTrashed(folder.id, false)
                .onSuccess { emitMessage("Restored \"${folder.name}\"") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun deleteFolderPermanently(folder: CloudFolder) {
        viewModelScope.launch {
            repository.deleteFolderPermanently(folder.id)
                .onSuccess { emitMessage("Deleted \"${folder.name}\" permanently") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun uploadUris(uris: List<Uri>, targetFolderId: String = _currentFolderId.value) {
        if (uris.isEmpty()) return
        uris.forEach { uri -> enqueueUpload(uri, targetFolderId) }
    }

    private fun enqueueUpload(
        uri: Uri,
        targetFolderId: String,
        retryTaskId: String? = null,
        existingTransferLogId: String? = null,
    ) {
        val (displayName, approxSize) = vaultHelper.resolveDisplayNameAndSize(uri)
        val taskId = retryTaskId ?: UUID.randomUUID().toString()
        val backendUrl = localSecurity.value.backendBaseUrl
        val backendConfigured = backendUrl.startsWith("https://")
        val providers = (providersState.value as? UiState.Success)?.data.orEmpty()

        // Option A routing check BEFORE starting any upload
        val route = StorageProviderRouter.resolveUploadDestination(
            providers = providers,
            fileSizeBytes = approxSize,
            backendConfigured = backendConfigured,
        )

        if (route is UploadRouteResult.StorageFull) {
            val failedTask = UploadTask(
                id = taskId,
                fileName = displayName,
                sizeBytes = approxSize,
                status = UploadTaskStatus.FAILED,
                errorMessage = route.message,
                sourceUriString = uri.toString(),
                targetFolderId = targetFolderId,
                providerLabel = "No Space",
            )
            _uploadTasks.update { current -> listOf(failedTask) + current.filterNot { it.id == taskId } }
            emitMessage(route.message)
            viewModelScope.launch {
                if (existingTransferLogId != null) {
                    repository.updateTransferStatus(existingTransferLogId, TransferStatus.FAILED, route.message)
                } else {
                    repository.createTransferLog(
                        TransferLog(
                            fileName = displayName,
                            sourceUriString = uri.toString(),
                            targetFolderId = targetFolderId,
                            direction = TransferDirection.UPLOAD.name,
                            providerId = "",
                            accountName = "None Available",
                            sizeBytes = approxSize,
                            status = TransferStatus.FAILED.name,
                            errorMessage = route.message,
                        )
                    )
                }
            }
            return
        }

        val initialTarget: StorageProviderConfig? = (route as? UploadRouteResult.SelectedAccount)?.provider
        val isFallbackExtra = (route as? UploadRouteResult.SelectedAccount)?.isFallbackExtra == true
        val initialLabel = initialTarget?.name ?: "Private Device Vault"

        if (isFallbackExtra && initialTarget != null) {
            emitMessage("Default storage full — routing \"$displayName\" to ${initialTarget.name}")
        }

        val task = UploadTask(
            id = taskId,
            fileName = displayName,
            sizeBytes = approxSize,
            status = UploadTaskStatus.UPLOADING,
            sourceUriString = uri.toString(),
            targetFolderId = targetFolderId,
            providerLabel = initialLabel,
        )
        _uploadTasks.update { current -> listOf(task) + current.filterNot { it.id == taskId } }

        val job = viewModelScope.launch {
            val transferId = existingTransferLogId ?: repository.createTransferLog(
                TransferLog(
                    fileName = displayName,
                    sourceUriString = uri.toString(),
                    targetFolderId = targetFolderId,
                    direction = TransferDirection.UPLOAD.name,
                    providerId = initialTarget?.id ?: DEVICE_VAULT_ACCOUNT_ID,
                    accountName = initialLabel,
                    sizeBytes = approxSize,
                    status = TransferStatus.IN_PROGRESS.name,
                )
            ).getOrNull()

            if (existingTransferLogId != null) {
                repository.updateTransferStatus(
                    transferId = existingTransferLogId,
                    status = TransferStatus.IN_PROGRESS,
                    providerId = initialTarget?.id ?: DEVICE_VAULT_ACCOUNT_ID,
                    accountName = initialLabel,
                )
            }

            val newFileId = repository.newFileId(currentUserId)
            val copyResult = vaultHelper.copyOriginalToVault(
                userId = currentUserId,
                fileId = newFileId,
                sourceUri = uri,
                onProgress = { copiedBytes ->
                    val fraction = if (approxSize > 0L) (copiedBytes.toFloat() / approxSize.toFloat()).coerceIn(0f, 0.85f) else 0.45f
                    updateTask(taskId) {
                        it.copy(
                            bytesTransferred = copiedBytes,
                            sizeBytes = maxOf(it.sizeBytes, copiedBytes),
                            progress = fraction,
                        )
                    }
                },
            )

            val copied = copyResult.getOrElse { err ->
                if (err is CancellationException) {
                    updateTask(taskId) { it.copy(status = UploadTaskStatus.CANCELLED, errorMessage = "Cancelled") }
                    transferId?.let { repository.updateTransferStatus(it, TransferStatus.CANCELLED, "Cancelled by user") }
                    throw err
                }
                val msg = err.localizedMessage ?: "Failed to read file"
                updateTask(taskId) { it.copy(status = UploadTaskStatus.FAILED, errorMessage = msg) }
                transferId?.let { repository.updateTransferStatus(it, TransferStatus.FAILED, msg) }
                return@launch
            }

            // Re-check Option A quota with EXACT byte size before starting network upload
            val exactRoute = StorageProviderRouter.resolveUploadDestination(
                providers = (providersState.value as? UiState.Success)?.data.orEmpty(),
                fileSizeBytes = copied.sizeBytes,
                backendConfigured = backendConfigured,
            )
            if (exactRoute is UploadRouteResult.StorageFull) {
                vaultHelper.deleteLocalVaultFile(copied.localFile.absolutePath)
                updateTask(taskId) {
                    it.copy(status = UploadTaskStatus.FAILED, sizeBytes = copied.sizeBytes, errorMessage = exactRoute.message)
                }
                transferId?.let { repository.updateTransferStatus(it, TransferStatus.FAILED, exactRoute.message) }
                emitMessage(exactRoute.message)
                return@launch
            }

            val selectedProvider = (exactRoute as? UploadRouteResult.SelectedAccount)?.provider

            // Duplicate SHA-256 detection against active files
            val existingFiles = (filesState.value as? UiState.Success)?.data.orEmpty()
            val duplicate = existingFiles.firstOrNull { !it.trashed && it.sha256Hash == copied.sha256Hex }
            if (duplicate != null) {
                vaultHelper.deleteLocalVaultFile(copied.localFile.absolutePath)
                val msg = "Duplicate of \"${duplicate.name}\""
                updateTask(taskId) {
                    it.copy(
                        sizeBytes = copied.sizeBytes,
                        bytesTransferred = copied.sizeBytes,
                        progress = 1f,
                        status = UploadTaskStatus.DUPLICATE,
                        errorMessage = msg,
                    )
                }
                transferId?.let { repository.updateTransferStatus(it, TransferStatus.FAILED, msg) }
                emitMessage("Skipped duplicate file \"${copied.displayName}\" (already stored)")
                return@launch
            }

            var finalAccountId = DEVICE_VAULT_ACCOUNT_ID
            var finalStorageProvider = ProviderType.DEVICE_VAULT.name
            var finalAccountName = "Private Device Vault"
            var providerFileId = ""
            var providerFilePath = ""
            var remoteUrl = ""
            var thumbnailUrl = ""
            val keepLocalCache = copied.localFile.absolutePath

            if (selectedProvider != null && selectedProvider.type() != ProviderType.DEVICE_VAULT && backendConfigured) {
                val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
                val folderPath = if (targetFolderId == ROOT_FOLDER_ID) "/mycloud/$currentUserId"
                else "/mycloud/$currentUserId" + (folders.firstOrNull { it.id == targetFolderId }?.path ?: "")

                updateTask(taskId) { it.copy(providerLabel = selectedProvider.name) }

                val remoteRes = backendClient.uploadOriginalFile(
                    baseUrl = backendUrl,
                    file = copied.localFile,
                    fileName = copied.displayName,
                    mimeType = copied.mimeType,
                    folderPath = folderPath,
                    accountId = selectedProvider.id,
                    onProgress = { sent ->
                        val ratio = if (copied.sizeBytes > 0L) (sent.toFloat() / copied.sizeBytes.toFloat()).coerceIn(0f, 1f) else 0.9f
                        updateTask(taskId) { it.copy(bytesTransferred = sent, progress = ratio) }
                    },
                )
                val remote = remoteRes.getOrElse { err ->
                    val errMsg = err.localizedMessage ?: "Cloud upload failed"
                    updateTask(taskId) {
                        it.copy(status = UploadTaskStatus.FAILED, sizeBytes = copied.sizeBytes, errorMessage = errMsg)
                    }
                    transferId?.let {
                        repository.updateTransferStatus(
                            it,
                            TransferStatus.FAILED,
                            errMsg,
                            providerId = selectedProvider.id,
                            accountName = selectedProvider.name,
                        )
                    }
                    emitMessage("Upload to ${selectedProvider.name} failed: $errMsg")
                    return@launch
                }

                finalAccountId = remote.storageAccountId.ifBlank { selectedProvider.id }
                finalStorageProvider = remote.storageProvider.ifBlank { selectedProvider.providerType }
                finalAccountName = selectedProvider.name
                providerFileId = remote.providerFileId
                providerFilePath = remote.providerFilePath
                remoteUrl = remote.remoteUrl
                thumbnailUrl = remote.thumbnailUrl
            }

            val category = classifyFileCategory(copied.displayName, copied.mimeType, copied.sizeBytes)
            val record = CloudFile(
                userId = currentUserId,
                name = copied.displayName,
                folderId = targetFolderId,
                category = category.name,
                mimeType = copied.mimeType,
                sizeBytes = copied.sizeBytes,
                sha256Hash = copied.sha256Hex,
                providerId = finalAccountId,
                storageAccountId = finalAccountId,
                storageProvider = finalStorageProvider,
                providerFileId = providerFileId,
                providerFilePath = providerFilePath,
                remoteUrl = remoteUrl,
                thumbnailUrl = thumbnailUrl,
                localCachePath = keepLocalCache,
                width = copied.width,
                height = copied.height,
                durationMs = copied.durationMs,
                storageVerified = true,
                originalUncompressed = true,
                favorite = false,
                trashed = false,
                hidden = false,
            )

            repository.createFileRecord(newFileId, record)
                .onSuccess {
                    val savedFile = record.copy(id = newFileId)
                    updateTask(taskId) {
                        it.copy(
                            sizeBytes = copied.sizeBytes,
                            bytesTransferred = copied.sizeBytes,
                            progress = 1f,
                            status = UploadTaskStatus.COMPLETED,
                            providerLabel = finalAccountName,
                        )
                    }
                    transferId?.let {
                        repository.updateTransferStatus(
                            transferId = it,
                            status = TransferStatus.COMPLETED,
                            fileId = newFileId,
                            providerId = finalAccountId,
                            accountName = finalAccountName,
                            localCachePath = keepLocalCache,
                        )
                    }
                    repository.logRecentActivity(savedFile, RecentActivityType.UPLOADED)
                    recalculateUsage()
                }
                .onFailure { err ->
                    vaultHelper.deleteLocalVaultFile(keepLocalCache)
                    val msg = friendlyFirestoreMessage(err)
                    updateTask(taskId) { it.copy(status = UploadTaskStatus.FAILED, errorMessage = msg) }
                    transferId?.let { repository.updateTransferStatus(it, TransferStatus.FAILED, msg) }
                }
        }
        activeUploadJobs[taskId] = job
    }

    fun pauseUpload(taskId: String) {
        activeUploadJobs.remove(taskId)?.cancel()
        updateTask(taskId) { it.copy(status = UploadTaskStatus.PAUSED, errorMessage = "Paused — tap Resume to continue") }
    }

    fun resumeUpload(task: UploadTask) {
        if (task.sourceUriString.isBlank()) return
        enqueueUpload(task.sourceUriString.toUri(), task.targetFolderId, retryTaskId = task.id)
    }

    fun cancelUpload(taskId: String) {
        activeUploadJobs.remove(taskId)?.cancel()
        updateTask(taskId) { it.copy(status = UploadTaskStatus.CANCELLED, errorMessage = "Cancelled by user") }
    }

    fun retryUpload(task: UploadTask) {
        if (task.sourceUriString.isBlank()) return
        enqueueUpload(task.sourceUriString.toUri(), task.targetFolderId, retryTaskId = task.id)
    }

    fun retryAllFailedUploads() {
        val failed = _uploadTasks.value.filter { it.status == UploadTaskStatus.FAILED || it.status == UploadTaskStatus.CANCELLED }
        if (failed.isEmpty()) {
            emitMessage("No failed uploads to retry")
            return
        }
        failed.forEach { retryUpload(it) }
    }

    fun retryFailedTransfer(log: TransferLog) {
        if (log.sourceUriString.isBlank()) {
            emitMessage("Original source URI is no longer available to retry.")
            return
        }
        enqueueUpload(
            uri = log.sourceUriString.toUri(),
            targetFolderId = log.targetFolderId.ifBlank { ROOT_FOLDER_ID },
            existingTransferLogId = log.id,
        )
    }

    fun clearCompletedUploads() {
        _uploadTasks.update { list -> list.filter { it.status == UploadTaskStatus.UPLOADING || it.status == UploadTaskStatus.QUEUED } }
    }

    private fun updateTask(taskId: String, transform: (UploadTask) -> UploadTask) {
        _uploadTasks.update { list -> list.map { if (it.id == taskId) transform(it) else it } }
    }

    // Upload History deletion ONLY — NEVER deletes actual cloud files
    fun deleteTransferHistory(ids: Collection<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.deleteTransferHistoryOnly(ids)
                .onSuccess { emitMessage("Removed ${ids.size} history entr${if (ids.size == 1) "y" else "ies"} (cloud files untouched)") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun clearAllTransferHistory() {
        val ids = (transfersState.value as? UiState.Success)?.data.orEmpty().map { it.id }
        deleteTransferHistory(ids)
    }

    // Recent Files removal ONLY — NEVER deletes actual cloud files
    fun removeRecentItems(ids: Collection<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repository.deleteRecentActivityOnly(ids)
                .onSuccess { emitMessage("Removed ${ids.size} item${if (ids.size == 1) "" else "s"} from Recent (cloud files untouched)") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun clearAllRecent() {
        val ids = (recentState.value as? UiState.Success)?.data.orEmpty().map { it.id }
        removeRecentItems(ids)
    }

    fun renameFile(file: CloudFile, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val backendUrl = localSecurity.value.backendBaseUrl
            if (file.providerFileId.isNotBlank() && backendUrl.startsWith("https://")) {
                backendClient.renameRemoteFile(backendUrl, file.resolvedAccountId(), file.providerFileId, clean)
            }
            repository.renameFile(file.id, clean)
                .onSuccess { emitMessage("Renamed to \"$clean\"") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun moveFiles(fileIds: Collection<String>, targetFolderId: String) {
        viewModelScope.launch {
            var count = 0
            fileIds.forEach { id ->
                repository.moveFile(id, targetFolderId).onSuccess { count++ }
            }
            clearSelection()
            emitMessage("Moved $count file${if (count == 1) "" else "s"}")
        }
    }

    fun copyFile(file: CloudFile, targetFolderId: String, targetAccountId: String? = null) {
        viewModelScope.launch {
            val newId = repository.newFileId(currentUserId)
            val copyName = "Copy of ${file.name}".take(200)
            val destAccountId = targetAccountId?.takeIf { it.isNotBlank() } ?: file.resolvedAccountId()
            val backendUrl = localSecurity.value.backendBaseUrl
            val switchingCloudAccount = destAccountId != file.resolvedAccountId() &&
                destAccountId != DEVICE_VAULT_ACCOUNT_ID &&
                file.providerFileId.isNotBlank() &&
                backendUrl.startsWith("https://")

            val providers = (providersState.value as? UiState.Success)?.data.orEmpty()
            var finalProviderFileId = file.providerFileId
            var finalProviderFilePath = file.providerFilePath
            var finalRemoteUrl = file.remoteUrl
            var finalThumbnailUrl = file.thumbnailUrl
            var finalStorageProvider = file.storageProvider

            if (switchingCloudAccount) {
                val targetCfg = providers.firstOrNull { it.id == destAccountId }
                if (targetCfg == null || !StorageProviderRouter.canAccommodate(targetCfg, file.sizeBytes)) {
                    emitMessage("Selected storage account cannot accommodate \"${file.name}\".")
                    return@launch
                }
                val folders = (foldersState.value as? UiState.Success)?.data.orEmpty()
                val folderPath = if (targetFolderId == ROOT_FOLDER_ID) "/mycloud/$currentUserId"
                else "/mycloud/$currentUserId" + (folders.firstOrNull { it.id == targetFolderId }?.path ?: "")
                val copiedRemote = backendClient.copyFileAcrossAccounts(
                    baseUrl = backendUrl,
                    sourceAccountId = file.resolvedAccountId(),
                    targetAccountId = destAccountId,
                    sourceFileId = file.providerFileId,
                    fileName = copyName,
                    folderPath = folderPath,
                ).getOrElse { err ->
                    emitMessage("Cross-account copy failed: ${err.localizedMessage}")
                    return@launch
                }
                finalProviderFileId = copiedRemote.providerFileId
                finalProviderFilePath = copiedRemote.providerFilePath
                finalRemoteUrl = copiedRemote.remoteUrl
                finalThumbnailUrl = copiedRemote.thumbnailUrl
                finalStorageProvider = copiedRemote.storageProvider
            }

            val copiedLocal = vaultHelper.copyLocalVaultFile(currentUserId, newId, file.localCachePath).orEmpty()
            repository.createFileRecord(
                newId,
                file.copy(
                    id = "",
                    name = copyName,
                    folderId = targetFolderId,
                    providerId = destAccountId,
                    storageAccountId = destAccountId,
                    storageProvider = finalStorageProvider,
                    providerFileId = finalProviderFileId,
                    providerFilePath = finalProviderFilePath,
                    remoteUrl = finalRemoteUrl,
                    thumbnailUrl = finalThumbnailUrl,
                    localCachePath = copiedLocal,
                    favorite = false,
                    trashed = false,
                    playbackPositionMs = 0L,
                )
            ).onSuccess {
                recalculateUsage()
                emitMessage("Created \"$copyName\"")
            }.onFailure {
                vaultHelper.deleteLocalVaultFile(copiedLocal)
                emitMessage(friendlyFirestoreMessage(it))
            }
        }
    }

    fun toggleFavorite(file: CloudFile) {
        viewModelScope.launch {
            repository.toggleFileFavorite(file.id, !file.favorite)
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun setFileHidden(file: CloudFile, hidden: Boolean) {
        viewModelScope.launch {
            repository.setFileHidden(file.id, hidden)
                .onSuccess {
                    emitMessage(
                        if (hidden) "\"${file.name}\" hidden from Gallery"
                        else "\"${file.name}\" restored to Gallery"
                    )
                }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun deleteLocalCopyOnly(file: CloudFile) {
        if (file.providerFileId.isBlank()) {
            emitMessage("Cannot remove local copy: no verified cloud backup exists yet.")
            return
        }
        viewModelScope.launch {
            vaultHelper.deleteLocalVaultFile(file.localCachePath)
            emitMessage("Local cached copy removed (cloud file in ${file.resolvedAccountId()} is safe)")
        }
    }

    fun trashFiles(files: List<CloudFile>) {
        viewModelScope.launch {
            files.forEach { repository.setFileTrashed(it.id, true) }
            clearSelection()
            recalculateUsage()
            emitMessage("Moved ${files.size} item${if (files.size == 1) "" else "s"} to Trash")
        }
    }

    fun restoreFiles(files: List<CloudFile>) {
        viewModelScope.launch {
            files.forEach { repository.setFileTrashed(it.id, false) }
            clearSelection()
            recalculateUsage()
            emitMessage("Restored ${files.size} item${if (files.size == 1) "" else "s"}")
        }
    }

    fun deleteFilesPermanently(files: List<CloudFile>) {
        viewModelScope.launch {
            val backendUrl = localSecurity.value.backendBaseUrl
            files.forEach { file ->
                if (file.providerFileId.isNotBlank() && backendUrl.startsWith("https://")) {
                    backendClient.deleteRemoteFile(backendUrl, file.resolvedAccountId(), file.providerFileId)
                }
                vaultHelper.deleteLocalVaultFile(file.localCachePath)
                repository.deleteFilePermanently(file.id)
            }
            clearSelection()
            recalculateUsage()
            emitMessage("Permanently deleted ${files.size} item${if (files.size == 1) "" else "s"}")
        }
    }

    fun saveToDevice(file: CloudFile) {
        viewModelScope.launch {
            val backendUrl = localSecurity.value.backendBaseUrl
            val signedUrl = if (file.providerFileId.isNotBlank() && backendUrl.startsWith("https://")) {
                backendClient.getSignedDownloadUrl(backendUrl, file.resolvedAccountId(), file.providerFileId).getOrNull()
            } else null

            vaultHelper.saveToDeviceGalleryOrDownloads(file, signedUrl)
                .onSuccess { dest ->
                    repository.createTransferLog(
                        TransferLog(
                            fileId = file.id,
                            fileName = file.name,
                            mimeType = file.mimeType,
                            thumbnailUrl = file.thumbnailUrl,
                            localCachePath = file.localCachePath,
                            direction = TransferDirection.DOWNLOAD.name,
                            providerId = file.resolvedAccountId(),
                            accountName = file.resolvedAccountId(),
                            sizeBytes = file.sizeBytes,
                            status = TransferStatus.COMPLETED.name,
                        )
                    )
                    repository.logRecentActivity(file, RecentActivityType.DOWNLOADED)
                    emitMessage(dest)
                }
                .onFailure { err ->
                    repository.createTransferLog(
                        TransferLog(
                            fileId = file.id,
                            fileName = file.name,
                            direction = TransferDirection.DOWNLOAD.name,
                            providerId = file.resolvedAccountId(),
                            sizeBytes = file.sizeBytes,
                            status = TransferStatus.FAILED.name,
                            errorMessage = err.localizedMessage.orEmpty(),
                        )
                    )
                    emitMessage(err.localizedMessage ?: "Download failed")
                }
        }
    }

    fun shareOriginalFile(context: Context, file: CloudFile) {
        val intent = vaultHelper.buildShareFileIntent(file)
        if (intent != null) {
            context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
        } else if (file.remoteUrl.startsWith("https://")) {
            val textIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, file.remoteUrl)
            }
            context.startActivity(Intent.createChooser(textIntent, "Share link"))
        } else {
            emitMessage("Original file isn't downloaded to this device yet.")
        }
    }

    fun createShareLink(file: CloudFile, password: String?, expiresInDays: Int?, onCreated: (ShareLink) -> Unit) {
        viewModelScope.launch {
            repository.createShareLink(file, password, expiresInDays, localSecurity.value.backendBaseUrl)
                .onSuccess { link ->
                    emitMessage("Private read-only share link created")
                    onCreated(link)
                }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun revokeShareLink(share: ShareLink) {
        viewModelScope.launch {
            repository.revokeShareLink(share.id)
                .onSuccess { emitMessage("Share link revoked") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun updatePlaybackPosition(fileId: String, positionMs: Long) {
        viewModelScope.launch {
            repository.updatePlaybackPosition(fileId, positionMs)
        }
    }

    fun markFileOpened(file: CloudFile) {
        viewModelScope.launch {
            repository.markFileOpened(file.id)
            repository.logRecentActivity(file, RecentActivityType.OPENED)
        }
    }

    fun recalculateUsage() {
        viewModelScope.launch {
            val files = (filesState.value as? UiState.Success)?.data.orEmpty().filter { !it.trashed }
            val providers = (providersState.value as? UiState.Success)?.data.orEmpty()
            providers.forEach { p ->
                val matching = files.filter { it.resolvedAccountId() == p.id }
                val used = matching.sumOf { it.sizeBytes }
                val count = matching.size.toLong()
                if (used != p.usedBytes || count != p.fileCount) {
                    repository.recalculateProviderUsage(p.id, used, count)
                }
            }
        }
    }

    // ---- Default & Extra ImageKit Multi-Account Management ----

    fun saveImageKitAccount(
        accountId: String?,
        role: AccountRole,
        name: String,
        urlEndpoint: String,
        publicKey: String,
        privateKey: String,
        capacityGb: Long,
        priority: Int,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val id = when {
            role == AccountRole.DEFAULT -> DEFAULT_IMAGEKIT_ACCOUNT_ID
            !accountId.isNullOrBlank() -> accountId
            else -> "extra_ik_${UUID.randomUUID().toString().take(8)}"
        }
        val allProviders = (providersState.value as? UiState.Success)?.data.orEmpty()
        val existing = allProviders.firstOrNull { it.id == id }
        val isCreate = existing == null

        // Enforce maximum 2 active extra storage accounts
        if (role == AccountRole.EXTRA) {
            val activeOtherExtras = allProviders.count {
                it.role() == AccountRole.EXTRA &&
                    it.id != id &&
                    it.id != DEFAULT_IMAGEKIT_ACCOUNT_ID &&
                    it.enabled &&
                    it.providerStatus() == ProviderStatus.CONNECTED
            }
            if (isCreate && activeOtherExtras >= MAX_ACTIVE_EXTRA_ACCOUNTS && privateKey.isNotBlank()) {
                val msg = "Maximum $MAX_ACTIVE_EXTRA_ACCOUNTS active extra storage accounts allowed. Disable one first."
                _verifyFeedback.value = id to msg
                emitMessage(msg)
                onComplete(false)
                return
            }
        }
        val capBytes = capacityGb.coerceAtLeast(0L) * 1024L * 1024L * 1024L
        val backendUrl = localSecurity.value.backendBaseUrl

        viewModelScope.launch {
            _isVerifyingAccount.value = id
            var verified = existing?.verified ?: false
            var status = existing?.status ?: ProviderStatus.NEEDS_CONFIG.name
            var hasPriv = existing?.hasPrivateKey ?: false
            var usedBytes = existing?.usedBytes ?: 0L
            var fileCount = existing?.fileCount ?: 0L
            var lastError = ""

            if (privateKey.isNotBlank() && backendUrl.startsWith("https://")) {
                val res = backendClient.saveAccountCredentialsToBackend(
                    baseUrl = backendUrl,
                    accountId = id,
                    accountRole = role,
                    name = name.trim(),
                    urlEndpoint = urlEndpoint.trim(),
                    publicKey = publicKey.trim(),
                    privateKey = privateKey.trim(),
                    verifiedCapacityBytes = capBytes,
                )
                res.onSuccess { vr ->
                    verified = vr.verified
                    status = vr.status
                    hasPriv = true
                    usedBytes = vr.usedBytes
                    fileCount = vr.fileCount
                    lastError = ""
                    _verifyFeedback.value = id to "Verified & encrypted on backend"
                }.onFailure { err ->
                    lastError = err.localizedMessage ?: "Backend verification failed"
                    status = ProviderStatus.UNAVAILABLE.name
                    verified = false
                    _verifyFeedback.value = id to "Save failed: $lastError"
                }
            } else if (privateKey.isNotBlank()) {
                lastError = "Configure your HTTPS Backend Proxy URL first before saving a private API key."
                _verifyFeedback.value = id to lastError
                emitMessage(lastError)
                _isVerifyingAccount.value = null
                onComplete(false)
                return@launch
            } else if (existing?.hasPrivateKey == true) {
                hasPriv = true
            }

            val cfg = StorageProviderConfig(
                id = id,
                userId = currentUserId,
                name = name.trim().ifBlank { if (role == AccountRole.DEFAULT) "Default ImageKit" else "Extra ImageKit" },
                accountRole = role.name,
                providerType = ProviderType.IMAGEKIT.name,
                endpointUrl = urlEndpoint.trim(),
                publicKey = publicKey.trim(),
                hasPrivateKey = hasPriv,
                verifiedCapacityBytes = if (capBytes > 0L) capBytes else (existing?.verifiedCapacityBytes ?: 0L),
                usedBytes = usedBytes,
                fileCount = fileCount,
                enabled = verified && status == ProviderStatus.CONNECTED.name,
                verified = verified,
                status = status,
                priority = if (role == AccountRole.DEFAULT) 0L else priority.toLong().coerceIn(1L, 99L),
                lastError = lastError,
            )

            repository.saveProvider(id, cfg, isCreate)
                .onSuccess {
                    emitMessage(if (verified) "${cfg.name} connected & verified" else "${cfg.name} saved")
                    onComplete(true)
                }
                .onFailure {
                    emitMessage(friendlyFirestoreMessage(it))
                    onComplete(false)
                }
            _isVerifyingAccount.value = null
        }
    }

    fun verifyImageKitAccount(
        accountId: String,
        urlEndpoint: String = "",
        publicKey: String = "",
        privateKey: String = "",
        capacityGb: Long = 0L,
    ) {
        val backendUrl = localSecurity.value.backendBaseUrl
        if (!backendUrl.startsWith("https://")) {
            val msg = "Set your HTTPS Backend Proxy URL in Settings first."
            _verifyFeedback.value = accountId to msg
            emitMessage(msg)
            return
        }
        viewModelScope.launch {
            _isVerifyingAccount.value = accountId
            val capBytes = capacityGb.coerceAtLeast(0L) * 1024L * 1024L * 1024L
            backendClient.verifyAccount(backendUrl, accountId, urlEndpoint, publicKey, privateKey, capBytes)
                .onSuccess { vr ->
                    _verifyFeedback.value = accountId to "Connection OK · ${vr.fileCount} remote files (${formatBytes(vr.usedBytes)})"
                    val existing = (providersState.value as? UiState.Success)?.data.orEmpty().firstOrNull { it.id == accountId }
                    if (existing != null && vr.verified) {
                        repository.saveProvider(
                            existing.id,
                            existing.copy(
                                verified = true,
                                status = vr.status,
                                usedBytes = vr.usedBytes,
                                fileCount = vr.fileCount,
                                verifiedCapacityBytes = if (vr.verifiedCapacityBytes > 0L) vr.verifiedCapacityBytes else existing.verifiedCapacityBytes,
                                lastError = "",
                            ),
                            isCreate = false,
                        )
                    }
                    emitMessage("Connection verified")
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Connection failed"
                    _verifyFeedback.value = accountId to "Error: $msg"
                    emitMessage("Verify failed: $msg")
                }
            _isVerifyingAccount.value = null
        }
    }

    fun disconnectAccount(account: StorageProviderConfig) {
        viewModelScope.launch {
            repository.saveProvider(
                account.id,
                account.copy(enabled = false, status = ProviderStatus.DISCONNECTED.name),
                isCreate = false,
            ).onSuccess {
                emitMessage("${account.name} disconnected (existing cloud files are preserved)")
            }.onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun reconnectAccount(account: StorageProviderConfig) {
        if (!account.hasPrivateKey) {
            emitMessage("Enter and verify credentials for ${account.name} first.")
            return
        }
        if (account.role() == AccountRole.EXTRA) {
            val allProviders = (providersState.value as? UiState.Success)?.data.orEmpty()
            val activeOtherExtras = allProviders.count {
                it.role() == AccountRole.EXTRA &&
                    it.id != account.id &&
                    it.id != DEFAULT_IMAGEKIT_ACCOUNT_ID &&
                    it.enabled &&
                    it.providerStatus() == ProviderStatus.CONNECTED
            }
            if (activeOtherExtras >= MAX_ACTIVE_EXTRA_ACCOUNTS) {
                emitMessage("Maximum $MAX_ACTIVE_EXTRA_ACCOUNTS active extra storage accounts allowed. Disable one first.")
                return
            }
        }
        viewModelScope.launch {
            repository.saveProvider(
                account.id,
                account.copy(enabled = true, status = if (account.verified) ProviderStatus.CONNECTED.name else ProviderStatus.NEEDS_CONFIG.name),
                isCreate = false,
            ).onSuccess {
                verifyImageKitAccount(account.id)
            }
        }
    }

    fun removeAccount(account: StorageProviderConfig) {
        if (account.role() == AccountRole.DEFAULT || account.id == DEFAULT_IMAGEKIT_ACCOUNT_ID) {
            emitMessage("Disconnect Default Storage instead of removing it.")
            return
        }
        viewModelScope.launch {
            val backendUrl = localSecurity.value.backendBaseUrl
            if (backendUrl.startsWith("https://")) {
                backendClient.removeAccountCredentials(backendUrl, account.id)
            }
            repository.removeProvider(account.id)
                .onSuccess {
                    emitMessage("Removed \"${account.name}\" from settings. Cloud files were NOT deleted.")
                }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun syncAllAccounts() {
        val backendUrl = localSecurity.value.backendBaseUrl
        if (!backendUrl.startsWith("https://")) {
            emitMessage("Set your HTTPS Backend Proxy URL to sync ImageKit accounts.")
            return
        }
        viewModelScope.launch {
            _isRefreshingProviders.value = true
            backendClient.checkProviderStatus(backendUrl)
                .onSuccess { statuses ->
                    val existing = (providersState.value as? UiState.Success)?.data.orEmpty()
                    val files = (filesState.value as? UiState.Success)?.data.orEmpty().filter { !it.trashed }
                    statuses.forEach { h ->
                        val match = existing.firstOrNull { it.id == h.providerId }
                        if (match != null) {
                            val localCount = files.count { it.resolvedAccountId() == match.id }.toLong()
                            val localUsed = files.filter { it.resolvedAccountId() == match.id }.sumOf { it.sizeBytes }
                            repository.saveProvider(
                                match.id,
                                match.copy(
                                    verified = h.verified,
                                    verifiedCapacityBytes = if (h.verifiedCapacityBytes > 0L) h.verifiedCapacityBytes else match.verifiedCapacityBytes,
                                    usedBytes = maxOf(h.usedBytes, localUsed),
                                    fileCount = maxOf(h.fileCount, localCount),
                                    status = if (match.providerStatus() == ProviderStatus.DISCONNECTED) ProviderStatus.DISCONNECTED.name else h.status,
                                    enabled = match.providerStatus() != ProviderStatus.DISCONNECTED && h.verified && h.status == ProviderStatus.CONNECTED.name,
                                    lastError = if (h.status == ProviderStatus.CONNECTED.name) "" else h.message,
                                ),
                                isCreate = false,
                            )
                            // Paginated metadata check (preserves local metadata safely on error)
                            if (h.verified && h.status == ProviderStatus.CONNECTED.name) {
                                backendClient.listAccountFiles(backendUrl, match.id)
                            }
                        }
                    }
                    emitMessage("Synced ${statuses.size} storage account${if (statuses.size == 1) "" else "s"}")
                }
                .onFailure { err ->
                    emitMessage(err.localizedMessage ?: "Unable to reach backend proxy")
                }
            _isRefreshingProviders.value = false
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            securityPreferences.setThemeMode(mode)
            repository.updateProfilePreferences(currentUserId, darkThemeMode = mode.name)
        }
    }

    fun setTargetCapacityGb(gb: Long) {
        val bytes = gb.coerceIn(1L, 10_000L) * 1024L * 1024L * 1024L
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, targetCapacityBytes = bytes)
                .onSuccess { emitMessage("Target capacity updated to ${formatBytes(bytes)}") }
                .onFailure { emitMessage(friendlyFirestoreMessage(it)) }
        }
    }

    fun saveBackendBaseUrl(url: String) {
        viewModelScope.launch {
            runCatching { securityPreferences.setBackendBaseUrl(url) }
                .onSuccess { emitMessage(if (url.isBlank()) "Backend URL cleared" else "Backend proxy URL saved") }
                .onFailure { emitMessage(it.localizedMessage ?: "URL must use https://") }
        }
    }

    fun setupPinLock(pin: String) {
        viewModelScope.launch {
            securityPreferences.savePinAndEnableLock(pin)
            repository.updateProfilePreferences(currentUserId, appLockEnabled = true)
            emitMessage("PIN App Lock enabled")
        }
    }

    fun disablePinLock() {
        viewModelScope.launch {
            securityPreferences.clearPin()
            repository.updateProfilePreferences(currentUserId, appLockEnabled = false, biometricEnabled = false)
            emitMessage("App Lock disabled")
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setBiometricEnabled(enabled)
            repository.updateProfilePreferences(currentUserId, biometricEnabled = enabled)
        }
    }

    fun setAutoLockSeconds(seconds: Int) {
        viewModelScope.launch {
            securityPreferences.setAutoLockSeconds(seconds)
            repository.updateProfilePreferences(currentUserId, autoLockSeconds = seconds.toLong())
            emitMessage("Auto-lock timeout updated")
        }
    }

    fun setAutoUploadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setAutoUploadEnabled(enabled)
            emitMessage(if (enabled) "Automatic upload preference enabled" else "Automatic upload disabled")
        }
    }

    fun setWifiOnlyUpload(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setWifiOnlyUpload(enabled)
        }
    }

    fun setPreserveOriginalQuality(enabled: Boolean) {
        viewModelScope.launch {
            securityPreferences.setPreserveOriginalQuality(enabled)
        }
    }

    private companion object {
        const val TAG = "MyCloudVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
