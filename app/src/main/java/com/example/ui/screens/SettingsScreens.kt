package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.auth.isBiometricAvailable
import com.example.data.AccountRole
import com.example.data.CategoryStats
import com.example.data.CloudFile
import com.example.data.DEFAULT_IMAGEKIT_ACCOUNT_ID
import com.example.data.LocalSecuritySettings
import com.example.data.MAX_ACTIVE_EXTRA_ACCOUNTS
import com.example.data.ProviderStatus
import com.example.data.ProviderType
import com.example.data.ShareLink
import com.example.data.StorageProviderConfig
import com.example.data.StorageProviderRouter
import com.example.data.UiState
import com.example.data.UploadTask
import com.example.data.UploadTaskStatus
import com.example.data.UserProfile
import com.example.data.formatBytes
import com.example.ui.components.StorageDonutGauge
import com.example.ui.components.categoryVisual
import com.example.ui.theme.MintGradientEnd
import com.example.ui.theme.MintGradientStart
import java.util.Locale

@Composable
fun SettingsHubScreen(
    profileState: UiState<UserProfile?>,
    providers: List<StorageProviderConfig>,
    files: List<CloudFile>,
    shares: List<ShareLink>,
    localSecurity: LocalSecuritySettings,
    transferCount: Int,
    recentCount: Int,
    hiddenCount: Int,
    trashCount: Int,
    activeUploadCount: Int,
    isRefreshingProviders: Boolean,
    onBack: () -> Unit,
    onOpenStorageOverview: () -> Unit,
    onOpenUploadManagement: () -> Unit,
    onOpenDefaultStorage: () -> Unit,
    onOpenExtraStorage: () -> Unit,
    onOpenAccountManagement: () -> Unit,
    onOpenUploadHistory: () -> Unit,
    onOpenRecentFiles: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenHiddenGallery: () -> Unit,
    onClearUploadHistory: () -> Unit,
    onClearRecentHistory: () -> Unit,
    onSetupPin: (String) -> Unit,
    onDisablePin: () -> Unit,
    onBiometricToggle: (Boolean) -> Unit,
    onAutoLockSecondsChange: (Int) -> Unit,
    onSaveBackendUrl: (String) -> Unit,
    onUpdateTargetGb: (Long) -> Unit,
    onSyncAllAccounts: () -> Unit,
    onRevokeShare: (ShareLink) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val canBiometric = remember { isBiometricAvailable(context) }

    val profile = (profileState as? UiState.Success)?.data
    val targetBytes = profile?.targetCapacityBytes ?: 0L
    val defaultAcct = providers.firstOrNull { it.role() == AccountRole.DEFAULT || it.id == DEFAULT_IMAGEKIT_ACCOUNT_ID }
    val activeExtraCount = providers.count {
        it.type() != ProviderType.DEVICE_VAULT &&
            it.role() == AccountRole.EXTRA &&
            it.id != DEFAULT_IMAGEKIT_ACCOUNT_ID &&
            it.enabled &&
            it.providerStatus() == ProviderStatus.CONNECTED
    }
    val verifiedCloud = StorageProviderRouter.totalVerifiedCloudCapacity(providers)
    val activeUsed = files.filter { !it.trashed }.sumOf { it.sizeBytes }

    var showPinDialog by remember { mutableStateOf(false) }
    var showBackendDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showClearRecentConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Storage, uploads, accounts & security", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isRefreshingProviders) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            else IconButton(onClick = onSyncAllAccounts, modifier = Modifier.testTag("settings_sync_button")) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Sync accounts")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // A. Storage Overview
            item {
                SettingsSectionCard(title = "A. Storage Overview") {
                    SettingsMenuRow(
                        icon = Icons.Outlined.Storage,
                        title = "Storage Overview & Breakdown",
                        subtitle = if (verifiedCloud > 0L) "Used ${formatBytes(activeUsed)} of ${formatBytes(verifiedCloud)} verified cloud"
                        else "Used ${formatBytes(activeUsed)} · No verified cloud quota yet",
                        onClick = onOpenStorageOverview,
                        testTag = "settings_storage_overview",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showBackendDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("backend_url_button"),
                        ) { Text("Proxy URL", maxLines = 1) }
                        OutlinedButton(
                            onClick = { showTargetDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("target_capacity_button"),
                        ) { Text(if (targetBytes > 0L) "Goal: ${targetBytes / (1024L * 1024L * 1024L)} GB" else "Set Goal", maxLines = 1) }
                    }
                    Text(
                        text = if (localSecurity.backendBaseUrl.startsWith("https://")) "Proxy: ${localSecurity.backendBaseUrl}"
                        else "Set your HTTPS Cloud Run proxy URL to activate encrypted ImageKit storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // B. Upload Management
            item {
                SettingsSectionCard(title = "B. Upload Management") {
                    SettingsMenuRow(
                        icon = Icons.Outlined.CloudUpload,
                        title = "Upload Originals & Queue",
                        subtitle = if (activeUploadCount > 0) "$activeUploadCount active upload${if (activeUploadCount == 1) "" else "s"} · Pause, resume & retry"
                        else "Upload controls, preferences & recovery",
                        onClick = onOpenUploadManagement,
                        testTag = "settings_upload_management",
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.History,
                        title = "Upload History",
                        subtitle = "$transferCount transfer entr${if (transferCount == 1) "y" else "ies"}",
                        onClick = onOpenUploadHistory,
                        testTag = "nav_upload_history",
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.Refresh,
                        title = "Recent Files History",
                        subtitle = "$recentCount recent item${if (recentCount == 1) "" else "s"}",
                        onClick = onOpenRecentFiles,
                        testTag = "nav_recent_files",
                    )
                }
            }

            // C. Default ImageKit Storage
            item {
                SettingsSectionCard(title = "C. Default ImageKit Storage") {
                    SettingsMenuRow(
                        icon = Icons.Rounded.CloudDone,
                        title = "Default ImageKit Account",
                        subtitle = "${defaultAcct?.providerStatus()?.label ?: "Needs Setup"} · Primary destination",
                        onClick = onOpenDefaultStorage,
                        testTag = "nav_default_storage",
                    )
                }
            }

            // D. Extra Storage Expansion
            item {
                SettingsSectionCard(title = "D. Extra Storage Expansion") {
                    SettingsMenuRow(
                        icon = Icons.Rounded.AddCircleOutline,
                        title = "Extra Storage Accounts",
                        subtitle = "$activeExtraCount / $MAX_ACTIVE_EXTRA_ACCOUNTS active overflow accounts",
                        onClick = onOpenExtraStorage,
                        testTag = "nav_extra_storage",
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.Storage,
                        title = "Account Management",
                        subtitle = "Status, file counts, sync & disconnect",
                        onClick = onOpenAccountManagement,
                        testTag = "nav_account_management",
                    )
                }
            }

            // E. Privacy & Security
            item {
                SettingsSectionCard(title = "E. Privacy & Security") {
                    SettingsMenuRow(
                        icon = Icons.Outlined.DeleteOutline,
                        title = "Recently Deleted / Trash",
                        subtitle = "$trashCount item${if (trashCount == 1) "" else "s"} · Restore or permanently delete",
                        onClick = onOpenTrash,
                        testTag = "settings_open_trash",
                    )
                    SettingsMenuRow(
                        icon = Icons.Rounded.VisibilityOff,
                        title = "Hidden / Private Media",
                        subtitle = "$hiddenCount hidden item${if (hiddenCount == 1) "" else "s"}",
                        onClick = onOpenHiddenGallery,
                        testTag = "nav_hidden_gallery",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = transferCount > 0,
                            onClick = { showClearHistoryConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("settings_clear_history"),
                        ) { Text("Clear History", maxLines = 1) }
                        OutlinedButton(
                            enabled = recentCount > 0,
                            onClick = { showClearRecentConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("settings_clear_recent"),
                        ) { Text("Clear Recent", maxLines = 1) }
                    }
                    Text(
                        text = "Clearing upload history or recent activity never deletes original cloud files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("PIN App Lock", style = MaterialTheme.typography.bodyLarge)
                            Text("Require 4-digit PIN to open MyCloud", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = localSecurity.appLockEnabled,
                            onCheckedChange = { if (it) showPinDialog = true else onDisablePin() },
                            modifier = Modifier.testTag("pin_lock_switch"),
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Unlock", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (canBiometric) "Use fingerprint or face to unlock" else "No biometrics enrolled",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            enabled = localSecurity.appLockEnabled && canBiometric,
                            checked = localSecurity.biometricEnabled,
                            onCheckedChange = onBiometricToggle,
                            modifier = Modifier.testTag("biometric_switch"),
                        )
                    }

                    Text("Auto-Lock Timeout", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(0 to "Now", 30 to "30s", 60 to "1m", 300 to "5m", 900 to "15m")) { (sec, label) ->
                            FilterChip(
                                selected = localSecurity.autoLockSeconds == sec,
                                onClick = { onAutoLockSecondsChange(sec) },
                                label = { Text(label) },
                            )
                        }
                    }

                    if (shares.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Private Share Links (${shares.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        shares.forEach { share ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(share.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (share.revoked) "Revoked" else "Active read-only" + if (share.passwordProtected) " · Password" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (share.revoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (!share.revoked) {
                                        IconButton(onClick = { onRevokeShare(share) }) {
                                            Icon(Icons.Rounded.LinkOff, contentDescription = "Revoke link")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set 4-Digit PIN") },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                    label = { Text("4-digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
            },
            confirmButton = { TextButton(enabled = pin.length == 4, onClick = { onSetupPin(pin); showPinDialog = false }) { Text("Enable") } },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } },
        )
    }

    if (showBackendDialog) {
        var url by remember { mutableStateOf(localSecurity.backendBaseUrl) }
        AlertDialog(
            onDismissRequest = { showBackendDialog = false },
            title = { Text("Backend Proxy URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter your deployed Cloud Run HTTPS URL. Never enter private API keys here.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("https://...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { onSaveBackendUrl(url); showBackendDialog = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showBackendDialog = false }) { Text("Cancel") } },
        )
    }

    if (showTargetDialog) {
        var gb by remember { mutableStateOf(if (targetBytes > 0L) (targetBytes / (1024L * 1024L * 1024L)).toString() else "") }
        AlertDialog(
            onDismissRequest = { showTargetDialog = false },
            title = { Text("Personal Target Goal (GB)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Optional personal goal (enter 0 to clear). Actual cloud capacity is always shown separately from real backend data.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = gb,
                        onValueChange = { if (it.all(Char::isDigit)) gb = it },
                        label = { Text("GB") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onUpdateTargetGb(gb.toLongOrNull() ?: 0L); showTargetDialog = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showTargetDialog = false }) { Text("Cancel") } },
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("Clear Upload History?") },
            text = { Text("This clears $transferCount history entries only. Your original cloud files in ImageKit or Device Vault will NOT be deleted.") },
            confirmButton = {
                TextButton(
                    onClick = { onClearUploadHistory(); showClearHistoryConfirm = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Clear History") }
            },
            dismissButton = { TextButton(onClick = { showClearHistoryConfirm = false }) { Text("Cancel") } },
        )
    }

    if (showClearRecentConfirm) {
        AlertDialog(
            onDismissRequest = { showClearRecentConfirm = false },
            title = { Text("Clear Recent Files History?") },
            text = { Text("This clears $recentCount recent activity entries only. Your original cloud files will NOT be deleted.") },
            confirmButton = {
                TextButton(
                    onClick = { onClearRecentHistory(); showClearRecentConfirm = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Clear Recent") }
            },
            dismissButton = { TextButton(onClick = { showClearRecentConfirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun StorageOverviewScreen(
    profileState: UiState<UserProfile?>,
    providers: List<StorageProviderConfig>,
    files: List<CloudFile>,
    categoryStats: List<CategoryStats>,
    onBack: () -> Unit,
    onOpenDefaultStorage: () -> Unit,
    onOpenExtraStorage: () -> Unit,
    onUpdateTargetGb: (Long) -> Unit,
) {
    BackHandler(onBack = onBack)
    val profile = (profileState as? UiState.Success)?.data
    val activeFiles = remember(files) { files.filter { !it.trashed } }
    val totalCloudCapacity = StorageProviderRouter.totalVerifiedCloudCapacity(providers)
    val totalCloudUsed = StorageProviderRouter.totalCloudUsedBytes(providers)
    val totalCloudAvailable = StorageProviderRouter.totalCloudAvailableBytes(providers)
    val localUsed = activeFiles.sumOf { it.sizeBytes }
    val displayUsed = maxOf(totalCloudUsed, localUsed)
    val targetGoal = profile?.targetCapacityBytes ?: 0L
    val usedPct = if (totalCloudCapacity > 0L) ((displayUsed.toDouble() / totalCloudCapacity.toDouble()) * 100.0).coerceIn(0.0, 100.0) else 0.0

    val defaultAcct = providers.firstOrNull { it.role() == AccountRole.DEFAULT || it.id == DEFAULT_IMAGEKIT_ACCOUNT_ID }
    val extraAccts = providers.filter { it.type() != ProviderType.DEVICE_VAULT && it.role() == AccountRole.EXTRA && it.id != defaultAcct?.id }
        .sortedBy { it.priority }

    var showTargetDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Storage Overview", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Real-time figures from connected accounts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            StorageDonutGauge(
                                usedRatio = (usedPct / 100.0).toFloat(),
                                centerTitle = String.format(Locale.US, "%.1f%%", usedPct),
                                centerSubtitle = if (totalCloudCapacity > 0L) "Used" else "No Quota",
                                modifier = Modifier.size(124.dp),
                            )
                            Spacer(Modifier.width(18.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OverviewMetricRow("Total Storage", if (totalCloudCapacity > 0L) formatBytes(totalCloudCapacity) else "0 B (Unverified)")
                                OverviewMetricRow("Total Used", formatBytes(displayUsed))
                                OverviewMetricRow("Total Available", formatBytes(totalCloudAvailable))
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth().clickable { showTargetDialog = true },
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (targetGoal > 0L) "Target Goal: ${formatBytes(targetGoal)}" else "Target Goal: Not set (tap to configure)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // Default vs Extra breakdown
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDefaultStorage),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val defCap = defaultAcct?.verifiedCapacityBytes ?: 0L
                        val defUsed = maxOf(defaultAcct?.usedBytes ?: 0L, activeFiles.filter { it.resolvedAccountId() == DEFAULT_IMAGEKIT_ACCOUNT_ID }.sumOf { it.sizeBytes })
                        val defRatio = if (defCap > 0L) (defUsed.toFloat() / defCap.toFloat()).coerceIn(0f, 1f) else 0f
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Default ImageKit Storage", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusPill(defaultAcct?.providerStatus() ?: ProviderStatus.NEEDS_CONFIG)
                        }
                        LinearProgressIndicator(progress = { defRatio }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)))
                        Text("Used ${formatBytes(defUsed)} / ${formatBytes(defCap)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenExtraStorage),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val activeExtras = extraAccts.count { it.enabled && it.verified && it.providerStatus() == ProviderStatus.CONNECTED }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Extra Storage Expansion", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("$activeExtras / $MAX_ACTIVE_EXTRA_ACCOUNTS active", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                        if (extraAccts.isEmpty()) {
                            Text("No extra accounts added yet. Tap to configure.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            extraAccts.forEach { acct ->
                                val aUsed = maxOf(acct.usedBytes, activeFiles.filter { it.resolvedAccountId() == acct.id }.sumOf { it.sizeBytes })
                                val aRatio = if (acct.verifiedCapacityBytes > 0L) (aUsed.toFloat() / acct.verifiedCapacityBytes.toFloat()).coerceIn(0f, 1f) else 0f
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(acct.name, style = MaterialTheme.typography.labelSmall)
                                    Text("${formatBytes(aUsed)} / ${formatBytes(acct.verifiedCapacityBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                LinearProgressIndicator(progress = { aRatio }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)))
                            }
                        }
                    }
                }
            }

            // Category usage breakdown
            item {
                Text("Storage Usage Breakdown", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(categoryStats, key = { it.category.name }) { stat ->
                val visual = categoryVisual(stat.category)
                val catRatio = if (displayUsed > 0L) (stat.totalBytes.toFloat() / displayUsed.toFloat()).coerceIn(0f, 1f) else 0f
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(visual.icon, contentDescription = null, tint = visual.color, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(stat.category.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text("${stat.fileCount} files · ${formatBytes(stat.totalBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(
                            progress = { catRatio },
                            color = visual.color,
                            trackColor = visual.color.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        )
                    }
                }
            }
        }
    }

    if (showTargetDialog) {
        var gb by remember { mutableStateOf(if (targetGoal > 0L) (targetGoal / (1024L * 1024L * 1024L)).toString() else "") }
        AlertDialog(
            onDismissRequest = { showTargetDialog = false },
            title = { Text("Set Target Goal (GB)") },
            text = {
                OutlinedTextField(
                    value = gb,
                    onValueChange = { if (it.all(Char::isDigit)) gb = it },
                    label = { Text("GB (0 to clear)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            },
            confirmButton = { TextButton(onClick = { onUpdateTargetGb(gb.toLongOrNull() ?: 0L); showTargetDialog = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showTargetDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun UploadManagementScreen(
    tasks: List<UploadTask>,
    localSecurity: LocalSecuritySettings,
    transferCount: Int,
    recentCount: Int,
    onBack: () -> Unit,
    onUploadOriginals: () -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (UploadTask) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (UploadTask) -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    onOpenUploadHistory: () -> Unit,
    onOpenRecentFiles: () -> Unit,
    onAutoUploadToggle: (Boolean) -> Unit,
    onWifiOnlyToggle: (Boolean) -> Unit,
    onPreserveOriginalToggle: (Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)
    val failedCount = tasks.count { it.status == UploadTaskStatus.FAILED || it.status == UploadTaskStatus.CANCELLED }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Upload Management", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Originals, queue controls & preferences", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Primary Upload Originals CTA
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.horizontalGradient(listOf(MintGradientStart, MintGradientEnd)))
                        .clickable(onClick = onUploadOriginals)
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .testTag("settings_upload_originals_cta"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Upload Originals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("Select photos, videos or files without compression", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.88f))
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Color.White)
                    }
                }
            }

            // History shortcuts
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onOpenUploadHistory, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("History ($transferCount)", maxLines = 1)
                    }
                    OutlinedButton(onClick = onOpenRecentFiles, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Recent ($recentCount)", maxLines = 1)
                    }
                }
            }

            // Upload Preferences
            item {
                SettingsSectionCard(title = "Upload Preferences") {
                    PreferenceSwitchRow(
                        icon = Icons.Rounded.CloudQueue,
                        title = "Automatic Upload",
                        subtitle = "Queue new media when selected",
                        checked = localSecurity.autoUploadEnabled,
                        onCheckedChange = onAutoUploadToggle,
                    )
                    PreferenceSwitchRow(
                        icon = Icons.Outlined.Wifi,
                        title = "Wi-Fi Only",
                        subtitle = "Avoid using cellular data for large files",
                        checked = localSecurity.wifiOnlyUpload,
                        onCheckedChange = onWifiOnlyToggle,
                    )
                    PreferenceSwitchRow(
                        icon = Icons.Rounded.HighQuality,
                        title = "Preserve Original Quality",
                        subtitle = "Never compress photos or videos",
                        checked = localSecurity.preserveOriginalQuality,
                        onCheckedChange = onPreserveOriginalToggle,
                    )
                }
            }

            // Active Upload Queue
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Upload Queue (${tasks.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row {
                        if (failedCount > 0) {
                            TextButton(onClick = onRetryAllFailed) { Text("Retry Failed") }
                        }
                        if (tasks.isNotEmpty()) {
                            TextButton(onClick = onClearCompleted) { Text("Clear Done") }
                        }
                    }
                }
            }

            if (tasks.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("Queue is clear. All uploads complete.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${formatBytes(task.bytesTransferred)} / ${formatBytes(task.sizeBytes)} · ${task.providerLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                when (task.status) {
                                    UploadTaskStatus.UPLOADING, UploadTaskStatus.QUEUED -> {
                                        IconButton(onClick = { onPauseTask(task.id) }) { Icon(Icons.Rounded.Pause, contentDescription = "Pause upload") }
                                        IconButton(onClick = { onCancelTask(task.id) }) { Icon(Icons.Rounded.Close, contentDescription = "Cancel upload") }
                                    }
                                    UploadTaskStatus.PAUSED -> {
                                        IconButton(onClick = { onResumeTask(task) }) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume upload", tint = MaterialTheme.colorScheme.primary) }
                                        IconButton(onClick = { onCancelTask(task.id) }) { Icon(Icons.Rounded.Close, contentDescription = "Cancel upload") }
                                    }
                                    UploadTaskStatus.FAILED, UploadTaskStatus.CANCELLED -> {
                                        IconButton(onClick = { onRetryTask(task) }) { Icon(Icons.Rounded.Refresh, contentDescription = "Retry upload", tint = MaterialTheme.colorScheme.primary) }
                                    }
                                    UploadTaskStatus.COMPLETED -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
                                    UploadTaskStatus.DUPLICATE -> Icon(Icons.Rounded.ErrorOutline, contentDescription = "Duplicate", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(12.dp))
                                }
                            }
                            if (task.status == UploadTaskStatus.UPLOADING || task.status == UploadTaskStatus.PAUSED) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(progress = { task.progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)))
                            }
                            task.errorMessage?.takeIf { it.isNotBlank() }?.let { msg ->
                                Spacer(Modifier.height(4.dp))
                                Text(msg, style = MaterialTheme.typography.bodySmall, color = if (task.status == UploadTaskStatus.PAUSED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).testTag(testTag),
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun OverviewMetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}
