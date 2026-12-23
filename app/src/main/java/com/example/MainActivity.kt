package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.AccountRole
import com.example.data.BackendProxyClient
import com.example.data.CloudFile
import com.example.data.DEFAULT_IMAGEKIT_ACCOUNT_ID
import com.example.data.FileCategory
import com.example.data.MyCloudRepository
import com.example.data.ProviderType
import com.example.data.SecurityPreferences
import com.example.data.UiState
import com.example.data.UploadTaskStatus
import com.example.data.VaultFileHelper
import com.example.viewmodel.FileBrowserFilter
import com.example.media.AudioPlayerController
import com.example.ui.components.MiniAudioPlayerBar
import com.example.ui.components.UploadQueueSheet
import com.example.ui.screens.AccountManagementScreen
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DefaultStorageScreen
import com.example.ui.screens.ExtraStorageScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.FullAudioPlayerSheet
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.HiddenMediaScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PdfViewerOverlay
import com.example.ui.screens.PhotoViewerOverlay
import com.example.ui.screens.ProfileAndProvidersScreen
import com.example.ui.screens.RecentFilesScreen
import com.example.ui.screens.SettingsHubScreen
import com.example.ui.screens.StorageOverviewScreen
import com.example.ui.screens.UploadHistoryScreen
import com.example.ui.screens.UploadManagementScreen
import com.example.ui.screens.VideoPlayerOverlay
import com.example.ui.theme.MyCloudTheme
import com.example.viewmodel.MyCloudViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class MyCloudTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME("Home", Icons.Rounded.Home, Icons.Outlined.Home),
    FILES("Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
    GALLERY("Gallery", Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    PROFILE("Profile", Icons.Rounded.Person, Icons.Outlined.Person),
}

private enum class MyCloudSubScreen {
    NONE,
    SETTINGS,
    STORAGE_OVERVIEW,
    UPLOAD_MANAGEMENT,
    DEFAULT_STORAGE,
    EXTRA_STORAGE,
    ACCOUNT_MANAGEMENT,
    UPLOAD_HISTORY,
    RECENT_FILES,
    HIDDEN_GALLERY,
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val prefs = remember { SecurityPreferences(context) }
            val localSecurity by prefs.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.LocalSecuritySettings()
            )
            MyCloudTheme(themeMode = localSecurity.themeMode) {
                MyCloudRoot(securityPreferences = prefs)
            }
        }
    }
}

@Composable
private fun MyCloudRoot(securityPreferences: SecurityPreferences) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            val vm: MyCloudViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        MyCloudViewModel(
                            repository = MyCloudRepository(db),
                            vaultHelper = VaultFileHelper(app),
                            securityPreferences = securityPreferences,
                            backendClient = BackendProxyClient(),
                            currentUserId = user.uid,
                            currentUser = user,
                        )
                    }
                },
            )
            MyCloudAuthenticatedApp(user = user, viewModel = vm)
        }
    }
}

@Composable
private fun MyCloudAuthenticatedApp(
    user: FirebaseUser,
    viewModel: MyCloudViewModel,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val foldersState by viewModel.foldersState.collectAsStateWithLifecycle()
    val filesState by viewModel.filesState.collectAsStateWithLifecycle()
    val providersState by viewModel.providersState.collectAsStateWithLifecycle()
    val sharesState by viewModel.sharesState.collectAsStateWithLifecycle()
    val transfersState by viewModel.transfersState.collectAsStateWithLifecycle()
    val recentState by viewModel.recentState.collectAsStateWithLifecycle()
    val localSecurity by viewModel.localSecurity.collectAsStateWithLifecycle()
    val uploadTasks by viewModel.uploadTasks.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val audioState by AudioPlayerController.state.collectAsStateWithLifecycle()

    val currentFolderId by viewModel.currentFolderId.collectAsStateWithLifecycle()
    val browserFilter by viewModel.browserFilter.collectAsStateWithLifecycle()
    val activeCategory by viewModel.activeCategoryFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortField by viewModel.sortField.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val gridView by viewModel.gridView.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedFileIds.collectAsStateWithLifecycle()
    val refreshingProviders by viewModel.isRefreshingProviders.collectAsStateWithLifecycle()
    val verifyingAccountId by viewModel.isVerifyingAccount.collectAsStateWithLifecycle()
    val verifyFeedback by viewModel.verifyFeedback.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MyCloudTab.HOME) }
    var subScreen by rememberSaveable { mutableStateOf(MyCloudSubScreen.NONE) }
    var subScreenReturnTarget by rememberSaveable { mutableStateOf(MyCloudSubScreen.NONE) }
    var isUnlocked by rememberSaveable { mutableStateOf(false) }
    var lastStoppedAtMs by rememberSaveable { mutableLongStateOf(0L) }
    var pendingHiddenUnlock by remember { mutableStateOf(false) }

    var showUploadQueue by remember { mutableStateOf(false) }
    var showFullAudio by remember { mutableStateOf(false) }
    var photoPagerState by remember { mutableStateOf<Pair<List<CloudFile>, Int>?>(null) }
    var videoPagerState by remember { mutableStateOf<Pair<List<CloudFile>, Int>?>(null) }
    var openPdfFile by remember { mutableStateOf<CloudFile?>(null) }

    // Background auto-lock observer using user's configured timeout
    DisposableEffect(lifecycleOwner, localSecurity.appLockEnabled, localSecurity.autoLockSeconds, localSecurity.hasPinConfigured) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> lastStoppedAtMs = System.currentTimeMillis()
                Lifecycle.Event.ON_START -> {
                    if (localSecurity.appLockEnabled && localSecurity.hasPinConfigured && lastStoppedAtMs > 0L) {
                        val elapsedSec = (System.currentTimeMillis() - lastStoppedAtMs) / 1000L
                        if (elapsedSec >= localSecurity.autoLockSeconds) {
                            isUnlocked = false
                        }
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val multiFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            viewModel.uploadUris(uris)
            showUploadQueue = true
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val childUris = collectDocumentTreeUris(context, treeUri)
            if (childUris.isNotEmpty()) {
                viewModel.uploadUris(childUris)
                showUploadQueue = true
            }
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeMessage()
    }

    if (localSecurity.appLockEnabled && localSecurity.hasPinConfigured && (!isUnlocked || pendingHiddenUnlock)) {
        AppLockScreen(
            expectedHash = localSecurity.pinHash,
            salt = localSecurity.pinSalt,
            biometricEnabled = localSecurity.biometricEnabled,
            onUnlocked = {
                isUnlocked = true
                if (pendingHiddenUnlock) {
                    pendingHiddenUnlock = false
                    subScreen = MyCloudSubScreen.HIDDEN_GALLERY
                }
            },
        )
        return
    }

    val allFiles = (filesState as? UiState.Success)?.data.orEmpty()
    val allFolders = (foldersState as? UiState.Success)?.data.orEmpty()
    val providers = (providersState as? UiState.Success)?.data.orEmpty()
    val transfers = (transfersState as? UiState.Success)?.data.orEmpty()
    val recent = (recentState as? UiState.Success)?.data.orEmpty()
    val defaultAcct = providers.firstOrNull { it.role() == AccountRole.DEFAULT || it.id == DEFAULT_IMAGEKIT_ACCOUNT_ID }
    val extraAccts = providers.filter { it.type() != ProviderType.DEVICE_VAULT && it.role() == AccountRole.EXTRA && it.id != defaultAcct?.id }
    val shares = (sharesState as? UiState.Success)?.data.orEmpty()
    val trashedCount = remember(allFiles) { allFiles.count { it.trashed } }
    val activeUploadCount = remember(uploadTasks) { uploadTasks.count { it.status == UploadTaskStatus.UPLOADING || it.status == UploadTaskStatus.QUEUED } }
    val hiddenFiles = remember(allFiles) { allFiles.filter { !it.trashed && it.hidden } }
    val breadcrumbs = remember(allFolders, currentFolderId) { viewModel.folderBreadcrumb(allFolders, currentFolderId) }

    fun openSubScreen(target: MyCloudSubScreen, returnTo: MyCloudSubScreen = MyCloudSubScreen.NONE) {
        subScreenReturnTarget = returnTo
        subScreen = target
    }

    fun popSubScreen(fallback: MyCloudSubScreen = subScreenReturnTarget) {
        subScreen = fallback
        subScreenReturnTarget = if (fallback == MyCloudSubScreen.SETTINGS) MyCloudSubScreen.NONE else subScreenReturnTarget
    }

    fun openHiddenGalleryGated(returnTo: MyCloudSubScreen = subScreen) {
        subScreenReturnTarget = returnTo
        if (localSecurity.appLockEnabled && localSecurity.hasPinConfigured) {
            pendingHiddenUnlock = true
        } else {
            subScreen = MyCloudSubScreen.HIDDEN_GALLERY
        }
    }

    fun openFileSmart(file: CloudFile) {
        viewModel.markFileOpened(file)
        when (file.fileCategory()) {
            FileCategory.PHOTOS -> {
                val list = allFiles.filter { !it.trashed && it.hidden == file.hidden && it.fileCategory() == FileCategory.PHOTOS }
                val idx = list.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
                photoPagerState = (list.ifEmpty { listOf(file) }) to idx
            }
            FileCategory.VIDEOS, FileCategory.MOVIES -> {
                val list = allFiles.filter { !it.trashed && it.hidden == file.hidden && (it.fileCategory() == FileCategory.VIDEOS || it.fileCategory() == FileCategory.MOVIES) }
                val idx = list.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
                videoPagerState = (list.ifEmpty { listOf(file) }) to idx
            }
            FileCategory.MUSIC -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val musicList = allFiles.filter { !it.trashed && it.fileCategory() == FileCategory.MUSIC }
                val idx = musicList.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
                AudioPlayerController.playQueue(context, musicList.ifEmpty { listOf(file) }, idx)
                showFullAudio = true
            }
            FileCategory.DOCUMENTS -> {
                if (file.mimeType == "application/pdf" || file.name.lowercase().endsWith(".pdf")) openPdfFile = file
                else viewModel.shareOriginalFile(context, file)
            }
            else -> viewModel.shareOriginalFile(context, file)
        }
    }

    if (subScreen == MyCloudSubScreen.NONE && currentTab != MyCloudTab.HOME && photoPagerState == null && videoPagerState == null && openPdfFile == null) {
        BackHandler { currentTab = MyCloudTab.HOME }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && subScreen == MyCloudSubScreen.NONE) {
                    Column {
                        if (audioState.currentTrack != null) {
                            MiniAudioPlayerBar(
                                playbackState = audioState,
                                onOpenFull = { showFullAudio = true },
                                onTogglePlay = { AudioPlayerController.togglePlayPause(context) },
                                onNext = { AudioPlayerController.next(context) },
                                onClose = { AudioPlayerController.stop(context) },
                            )
                        }
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            modifier = Modifier.shadow(elevation = 10.dp),
                        ) {
                            val navColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MyCloudTab.entries.forEach { tab ->
                                val selected = tab == currentTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab; subScreen = MyCloudSubScreen.NONE; subScreenReturnTarget = MyCloudSubScreen.NONE },
                                    icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    colors = navColors,
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useRail && subScreen == MyCloudSubScreen.NONE) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets(0, 0, 0, 0)),
                    ) {
                        val railColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MyCloudTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab; subScreen = MyCloudSubScreen.NONE; subScreenReturnTarget = MyCloudSubScreen.NONE },
                                icon = { Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = railColors,
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (subScreen) {
                        MyCloudSubScreen.SETTINGS -> SettingsHubScreen(
                            profileState = profileState,
                            providers = providers,
                            files = allFiles,
                            shares = shares,
                            localSecurity = localSecurity,
                            transferCount = transfers.size,
                            recentCount = recent.size,
                            hiddenCount = hiddenFiles.size,
                            trashCount = trashedCount,
                            activeUploadCount = activeUploadCount,
                            isRefreshingProviders = refreshingProviders,
                            onBack = { subScreen = MyCloudSubScreen.NONE; subScreenReturnTarget = MyCloudSubScreen.NONE },
                            onOpenStorageOverview = { openSubScreen(MyCloudSubScreen.STORAGE_OVERVIEW, MyCloudSubScreen.SETTINGS) },
                            onOpenUploadManagement = { openSubScreen(MyCloudSubScreen.UPLOAD_MANAGEMENT, MyCloudSubScreen.SETTINGS) },
                            onOpenDefaultStorage = { openSubScreen(MyCloudSubScreen.DEFAULT_STORAGE, MyCloudSubScreen.SETTINGS) },
                            onOpenExtraStorage = { openSubScreen(MyCloudSubScreen.EXTRA_STORAGE, MyCloudSubScreen.SETTINGS) },
                            onOpenAccountManagement = { openSubScreen(MyCloudSubScreen.ACCOUNT_MANAGEMENT, MyCloudSubScreen.SETTINGS) },
                            onOpenUploadHistory = { openSubScreen(MyCloudSubScreen.UPLOAD_HISTORY, MyCloudSubScreen.SETTINGS) },
                            onOpenRecentFiles = { openSubScreen(MyCloudSubScreen.RECENT_FILES, MyCloudSubScreen.SETTINGS) },
                            onOpenTrash = {
                                viewModel.setBrowserFilter(FileBrowserFilter.TRASH)
                                subScreen = MyCloudSubScreen.NONE
                                subScreenReturnTarget = MyCloudSubScreen.NONE
                                currentTab = MyCloudTab.FILES
                            },
                            onOpenHiddenGallery = { openHiddenGalleryGated(MyCloudSubScreen.SETTINGS) },
                            onClearUploadHistory = viewModel::clearAllTransferHistory,
                            onClearRecentHistory = viewModel::clearAllRecent,
                            onSetupPin = { pin -> viewModel.setupPinLock(pin); isUnlocked = true },
                            onDisablePin = { viewModel.disablePinLock(); isUnlocked = true },
                            onBiometricToggle = viewModel::setBiometricEnabled,
                            onAutoLockSecondsChange = viewModel::setAutoLockSeconds,
                            onSaveBackendUrl = viewModel::saveBackendBaseUrl,
                            onUpdateTargetGb = viewModel::setTargetCapacityGb,
                            onSyncAllAccounts = viewModel::syncAllAccounts,
                            onRevokeShare = viewModel::revokeShareLink,
                        )

                        MyCloudSubScreen.STORAGE_OVERVIEW -> StorageOverviewScreen(
                            profileState = profileState,
                            providers = providers,
                            files = allFiles,
                            categoryStats = viewModel.computeCategoryStats(allFiles.filter { !it.trashed }),
                            onBack = { popSubScreen() },
                            onOpenDefaultStorage = { openSubScreen(MyCloudSubScreen.DEFAULT_STORAGE, MyCloudSubScreen.STORAGE_OVERVIEW) },
                            onOpenExtraStorage = { openSubScreen(MyCloudSubScreen.EXTRA_STORAGE, MyCloudSubScreen.STORAGE_OVERVIEW) },
                            onUpdateTargetGb = viewModel::setTargetCapacityGb,
                        )

                        MyCloudSubScreen.UPLOAD_MANAGEMENT -> UploadManagementScreen(
                            tasks = uploadTasks,
                            localSecurity = localSecurity,
                            transferCount = transfers.size,
                            recentCount = recent.size,
                            onBack = { popSubScreen() },
                            onUploadOriginals = { multiFilePicker.launch(arrayOf("*/*")) },
                            onPauseTask = viewModel::pauseUpload,
                            onResumeTask = viewModel::resumeUpload,
                            onCancelTask = viewModel::cancelUpload,
                            onRetryTask = viewModel::retryUpload,
                            onRetryAllFailed = viewModel::retryAllFailedUploads,
                            onClearCompleted = viewModel::clearCompletedUploads,
                            onOpenUploadHistory = { openSubScreen(MyCloudSubScreen.UPLOAD_HISTORY, MyCloudSubScreen.UPLOAD_MANAGEMENT) },
                            onOpenRecentFiles = { openSubScreen(MyCloudSubScreen.RECENT_FILES, MyCloudSubScreen.UPLOAD_MANAGEMENT) },
                            onAutoUploadToggle = viewModel::setAutoUploadEnabled,
                            onWifiOnlyToggle = viewModel::setWifiOnlyUpload,
                            onPreserveOriginalToggle = viewModel::setPreserveOriginalQuality,
                        )

                        MyCloudSubScreen.DEFAULT_STORAGE -> DefaultStorageScreen(
                            defaultAccount = defaultAcct,
                            files = allFiles,
                            transfers = transfers,
                            backendUrl = localSecurity.backendBaseUrl,
                            isVerifying = verifyingAccountId == DEFAULT_IMAGEKIT_ACCOUNT_ID,
                            verifyFeedback = if (verifyFeedback?.first == DEFAULT_IMAGEKIT_ACCOUNT_ID) verifyFeedback?.second else null,
                            onBack = { viewModel.clearVerifyFeedback(); popSubScreen() },
                            onVerify = { ep, pub, priv, cap ->
                                viewModel.verifyImageKitAccount(DEFAULT_IMAGEKIT_ACCOUNT_ID, ep, pub, priv, cap)
                            },
                            onSave = { name, ep, pub, priv, cap ->
                                viewModel.saveImageKitAccount(DEFAULT_IMAGEKIT_ACCOUNT_ID, AccountRole.DEFAULT, name, ep, pub, priv, cap, 0)
                            },
                            onDisconnect = viewModel::disconnectAccount,
                            onReconnect = viewModel::reconnectAccount,
                        )

                        MyCloudSubScreen.EXTRA_STORAGE -> ExtraStorageScreen(
                            extraAccounts = extraAccts,
                            files = allFiles,
                            backendUrl = localSecurity.backendBaseUrl,
                            isVerifyingAccountId = verifyingAccountId,
                            verifyFeedback = verifyFeedback,
                            onBack = { viewModel.clearVerifyFeedback(); popSubScreen() },
                            onSaveExtraAccount = { id, name, ep, pub, priv, cap, prio ->
                                viewModel.saveImageKitAccount(id, AccountRole.EXTRA, name, ep, pub, priv, cap, prio)
                            },
                            onVerifyAccount = viewModel::verifyImageKitAccount,
                            onDisconnectAccount = viewModel::disconnectAccount,
                            onReconnectAccount = viewModel::reconnectAccount,
                            onRemoveAccount = viewModel::removeAccount,
                        )

                        MyCloudSubScreen.ACCOUNT_MANAGEMENT -> AccountManagementScreen(
                            providers = providers,
                            files = allFiles,
                            isSyncing = refreshingProviders,
                            onBack = { popSubScreen() },
                            onSyncAll = viewModel::syncAllAccounts,
                            onOpenDefault = { openSubScreen(MyCloudSubScreen.DEFAULT_STORAGE, MyCloudSubScreen.ACCOUNT_MANAGEMENT) },
                            onOpenExtra = { openSubScreen(MyCloudSubScreen.EXTRA_STORAGE, MyCloudSubScreen.ACCOUNT_MANAGEMENT) },
                            onDisconnect = viewModel::disconnectAccount,
                            onReconnect = viewModel::reconnectAccount,
                        )

                        MyCloudSubScreen.UPLOAD_HISTORY -> UploadHistoryScreen(
                            transfers = transfers,
                            onBack = { popSubScreen() },
                            onRetryFailed = viewModel::retryFailedTransfer,
                            onDeleteHistoryIds = viewModel::deleteTransferHistory,
                            onClearAllHistory = viewModel::clearAllTransferHistory,
                        )

                        MyCloudSubScreen.RECENT_FILES -> RecentFilesScreen(
                            recent = recent,
                            allFiles = allFiles,
                            onBack = { popSubScreen() },
                            onOpenFile = ::openFileSmart,
                            onRemoveRecentIds = viewModel::removeRecentItems,
                            onClearAllRecent = viewModel::clearAllRecent,
                        )

                        MyCloudSubScreen.HIDDEN_GALLERY -> HiddenMediaScreen(
                            hiddenFiles = hiddenFiles,
                            onBack = { popSubScreen() },
                            onOpenPhotoPager = { list, idx -> photoPagerState = list to idx },
                            onOpenVideoPager = { list, idx -> videoPagerState = list to idx },
                            onUnhide = { file -> viewModel.setFileHidden(file, false) },
                        )

                        MyCloudSubScreen.NONE -> when (currentTab) {
                            MyCloudTab.HOME -> HomeScreen(
                                filesState = filesState,
                                providersState = providersState,
                                uploadTasks = uploadTasks,
                                userPhotoUrl = user.photoUrl?.toString(),
                                userDisplayName = user.displayName ?: "MyCloud User",
                                appLockConfigured = localSecurity.appLockEnabled && localSecurity.hasPinConfigured,
                                onCategoryClick = { cat -> viewModel.setCategoryFilter(cat); currentTab = MyCloudTab.FILES },
                                onFileClick = ::openFileSmart,
                                onOpenNotifications = { showUploadQueue = true },
                                onSecurityShortcut = {
                                    if (localSecurity.appLockEnabled && localSecurity.hasPinConfigured) {
                                        isUnlocked = false
                                    } else {
                                        openSubScreen(MyCloudSubScreen.SETTINGS)
                                    }
                                },
                                onOpenSettings = { openSubScreen(MyCloudSubScreen.SETTINGS) },
                                onOpenRecentFiles = { openSubScreen(MyCloudSubScreen.RECENT_FILES, MyCloudSubScreen.NONE) },
                                onUploadClick = { multiFilePicker.launch(arrayOf("*/*")) },
                                categoryStatsBuilder = viewModel::computeCategoryStats,
                            )

                            MyCloudTab.FILES -> FilesScreen(
                                foldersState = foldersState,
                                filesState = filesState,
                                providers = providers,
                                currentFolderId = currentFolderId,
                                browserFilter = browserFilter,
                                activeCategoryFilter = activeCategory,
                                searchQuery = searchQuery,
                                sortField = sortField,
                                sortOrder = sortOrder,
                                gridView = gridView,
                                selectedFileIds = selectedIds,
                                breadcrumbs = breadcrumbs,
                                onNavigateFolder = viewModel::setCurrentFolder,
                                onFilterChange = viewModel::setBrowserFilter,
                                onClearCategory = { viewModel.setCategoryFilter(null) },
                                onSearchChange = viewModel::setSearchQuery,
                                onSortChange = viewModel::setSort,
                                onToggleGridView = viewModel::toggleGridView,
                                onToggleSelect = viewModel::toggleSelection,
                                onSelectAll = viewModel::selectAll,
                                onClearSelection = viewModel::clearSelection,
                                onOpenFile = ::openFileSmart,
                                onUploadFiles = { multiFilePicker.launch(arrayOf("*/*")) },
                                onUploadFolder = { folderPicker.launch(null) },
                                onCreateFolder = { name, pwd -> viewModel.createFolder(name, currentFolderId, pwd) },
                                onSetFolderLock = viewModel::setFolderLock,
                                onRenameFolder = viewModel::renameFolder,
                                onToggleFolderFavorite = viewModel::toggleFolderFavorite,
                                onTrashFolder = viewModel::trashFolder,
                                onRestoreFolder = viewModel::restoreFolder,
                                onDeleteFolderForever = viewModel::deleteFolderPermanently,
                                onRenameFile = viewModel::renameFile,
                                onMoveFiles = viewModel::moveFiles,
                                onCopyFile = viewModel::copyFile,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onSetFileHidden = viewModel::setFileHidden,
                                onDeleteLocalCopyOnly = viewModel::deleteLocalCopyOnly,
                                onTrashFiles = viewModel::trashFiles,
                                onRestoreFiles = viewModel::restoreFiles,
                                onDeleteFilesForever = viewModel::deleteFilesPermanently,
                                onSaveToDevice = viewModel::saveToDevice,
                                onShareOriginal = { viewModel.shareOriginalFile(context, it) },
                                onCreateShareLink = viewModel::createShareLink,
                            )

                            MyCloudTab.GALLERY -> GalleryScreen(
                                filesState = filesState,
                                onOpenPhotoPager = { list, idx ->
                                    list.getOrNull(idx)?.let(viewModel::markFileOpened)
                                    photoPagerState = list to idx
                                },
                                onOpenVideoPager = { list, idx ->
                                    list.getOrNull(idx)?.let(viewModel::markFileOpened)
                                    videoPagerState = list to idx
                                },
                                onPlayMusicQueue = { queue, idx ->
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    AudioPlayerController.playQueue(context, queue, idx)
                                    showFullAudio = true
                                },
                                onOpenDocument = ::openFileSmart,
                                onOpenHiddenGallery = { openHiddenGalleryGated(MyCloudSubScreen.NONE) },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onTrashFiles = viewModel::trashFiles,
                                onSaveToDevice = viewModel::saveToDevice,
                                onShareOriginal = { viewModel.shareOriginalFile(context, it) },
                                onUploadClick = { multiFilePicker.launch(arrayOf("*/*")) },
                            )

                            MyCloudTab.PROFILE -> ProfileAndProvidersScreen(
                                providers = providers,
                                files = allFiles,
                                localSecurity = localSecurity,
                                userDisplayName = user.displayName ?: "MyCloud User",
                                userEmail = user.email.orEmpty(),
                                userPhotoUrl = user.photoUrl?.toString(),
                                onOpenSettings = { openSubScreen(MyCloudSubScreen.SETTINGS) },
                                onOpenStorageOverview = { openSubScreen(MyCloudSubScreen.STORAGE_OVERVIEW) },
                                onThemeChange = viewModel::setThemeMode,
                                onSignOut = { AudioPlayerController.stop(context); signOut(credentialManager, scope) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUploadQueue) {
        UploadQueueSheet(
            tasks = uploadTasks,
            onPause = viewModel::pauseUpload,
            onResume = viewModel::resumeUpload,
            onCancel = viewModel::cancelUpload,
            onRetry = viewModel::retryUpload,
            onRetryAllFailed = viewModel::retryAllFailedUploads,
            onClearCompleted = viewModel::clearCompletedUploads,
            onDismiss = { showUploadQueue = false },
        )
    }

    if (showFullAudio && audioState.currentTrack != null) {
        FullAudioPlayerSheet(
            state = audioState,
            onTogglePlay = { AudioPlayerController.togglePlayPause(context) },
            onNext = { AudioPlayerController.next(context) },
            onPrev = { AudioPlayerController.previous(context) },
            onSeek = { AudioPlayerController.seekTo(context, it) },
            onDismiss = { showFullAudio = false },
        )
    }

    photoPagerState?.let { (list, idx) ->
        PhotoViewerOverlay(
            photos = list,
            initialIndex = idx,
            onClose = { photoPagerState = null },
            onToggleFavorite = viewModel::toggleFavorite,
            onToggleHide = { file -> viewModel.setFileHidden(file, !file.hidden) },
            onSaveToGallery = viewModel::saveToDevice,
            onShare = { viewModel.shareOriginalFile(context, it) },
            onDeletePermanently = { file -> viewModel.deleteFilesPermanently(listOf(file)) },
        )
    }

    videoPagerState?.let { (list, idx) ->
        VideoPlayerOverlay(
            videos = list,
            initialIndex = idx,
            onClose = { videoPagerState = null },
            onSavePosition = viewModel::updatePlaybackPosition,
            onSaveToDevice = viewModel::saveToDevice,
            onShare = { viewModel.shareOriginalFile(context, it) },
        )
    }

    openPdfFile?.let { file ->
        PdfViewerOverlay(
            file = file,
            onClose = { openPdfFile = null },
            onSaveToDevice = { viewModel.saveToDevice(file) },
            onShare = { viewModel.shareOriginalFile(context, file) },
        )
    }
}

private fun collectDocumentTreeUris(context: android.content.Context, treeUri: Uri): List<Uri> {
    val results = mutableListOf<Uri>()
    runCatching {
        val docId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val mime = cursor.getString(1)
                if (mime != android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                    results += android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                }
            }
        }
    }
    return results
}
