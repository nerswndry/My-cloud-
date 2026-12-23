package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountRole
import com.example.data.CloudFile
import com.example.data.DEFAULT_IMAGEKIT_ACCOUNT_ID
import com.example.data.ProviderStatus
import com.example.data.ProviderType
import com.example.data.StorageProviderConfig
import com.example.data.TransferLog
import com.example.data.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatSyncTimestamp(seconds: Long?): String {
    if (seconds == null || seconds <= 0L) return "Never synced"
    return SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(seconds * 1000L))
}

@Composable
private fun SubScreenTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("subscreen_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
fun DefaultStorageScreen(
    defaultAccount: StorageProviderConfig?,
    files: List<CloudFile>,
    transfers: List<TransferLog>,
    backendUrl: String,
    isVerifying: Boolean,
    verifyFeedback: String?,
    onBack: () -> Unit,
    onVerify: (urlEndpoint: String, publicKey: String, privateKey: String, capacityGb: Long) -> Unit,
    onSave: (name: String, urlEndpoint: String, publicKey: String, privateKey: String, capacityGb: Long) -> Unit,
    onDisconnect: (StorageProviderConfig) -> Unit,
    onReconnect: (StorageProviderConfig) -> Unit,
) {
    BackHandler(onBack = onBack)

    var name by remember(defaultAccount?.name) { mutableStateOf(defaultAccount?.name ?: "Default ImageKit") }
    var endpoint by remember(defaultAccount?.endpointUrl) { mutableStateOf(defaultAccount?.endpointUrl.orEmpty()) }
    var publicKey by remember(defaultAccount?.publicKey) { mutableStateOf(defaultAccount?.publicKey.orEmpty()) }
    var privateKey by remember { mutableStateOf("") } // transient HTTPS input only, never persisted on device
    var capacityGb by remember(defaultAccount?.verifiedCapacityBytes) {
        val gb = (defaultAccount?.verifiedCapacityBytes ?: 0L) / (1024L * 1024L * 1024L)
        mutableStateOf(if (gb > 0L) gb.toString() else "20")
    }

    val acctFiles = remember(files) { files.filter { !it.trashed && it.resolvedAccountId() == DEFAULT_IMAGEKIT_ACCOUNT_ID } }
    val acctUploads = remember(transfers) { transfers.filter { it.providerId == DEFAULT_IMAGEKIT_ACCOUNT_ID }.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(6) }
    val capBytes = defaultAccount?.verifiedCapacityBytes ?: 0L
    val usedBytes = maxOf(defaultAccount?.usedBytes ?: 0L, acctFiles.sumOf { it.sizeBytes })
    val availBytes = (capBytes - usedBytes).coerceAtLeast(0L)
    val ratio = if (capBytes > 0L) (usedBytes.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val status = defaultAccount?.providerStatus() ?: ProviderStatus.NEEDS_CONFIG

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Default ImageKit Storage",
            subtitle = "Primary account — all uploads route here first",
            onBack = onBack,
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Status & Capacity Summary
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(status)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "${acctFiles.size} files · ${formatSyncTimestamp(defaultAccount?.lastSyncedAt?.seconds)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SmallStat("Total", formatBytes(capBytes))
                            SmallStat("Used", formatBytes(usedBytes))
                            SmallStat("Available", formatBytes(availBytes))
                        }
                        if (!defaultAccount?.lastError.isNullOrBlank()) {
                            Text(
                                text = "Last error: ${defaultAccount?.lastError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            // Configuration Form
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Primary Credentials", style = MaterialTheme.typography.titleMedium)
                        if (!backendUrl.startsWith("https://")) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Set your HTTPS Backend Proxy URL in Settings before verifying or saving private keys.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Account Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("ImageKit URL Endpoint (https://ik.imagekit.io/...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = publicKey, onValueChange = { publicKey = it }, label = { Text("Public API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            value = privateKey,
                            onValueChange = { privateKey = it },
                            label = { Text(if (defaultAccount?.hasPrivateKey == true) "New Private API Key (encrypted on server)" else "Private API Key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = capacityGb,
                            onValueChange = { if (it.all(Char::isDigit)) capacityGb = it },
                            label = { Text("Verified Plan Capacity (GB)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Private keys are sent once over HTTPS, encrypted server-side (AES-256-GCM), and never stored on this device.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (!verifyFeedback.isNullOrBlank()) {
                            Text(verifyFeedback, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = !isVerifying,
                                onClick = {
                                    onVerify(endpoint, publicKey, privateKey, capacityGb.toLongOrNull() ?: 20L)
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("default_verify_button"),
                            ) {
                                if (isVerifying) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text("Test Connection")
                            }
                            Button(
                                enabled = !isVerifying && name.isNotBlank(),
                                onClick = {
                                    onSave(name, endpoint, publicKey, privateKey, capacityGb.toLongOrNull() ?: 20L)
                                    privateKey = ""
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("default_save_button"),
                            ) {
                                Text("Save Config")
                            }
                        }

                        if (defaultAccount != null) {
                            if (status == ProviderStatus.DISCONNECTED) {
                                OutlinedButton(
                                    onClick = { onReconnect(defaultAccount) },
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reconnect Default Storage")
                                }
                            } else if (defaultAccount.hasPrivateKey || defaultAccount.verified) {
                                OutlinedButton(
                                    onClick = { onDisconnect(defaultAccount) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Disconnect (Files Stay Safe)")
                                }
                            }
                        }
                    }
                }
            }

            // Recent Upload Activity for Default Storage
            item {
                Text("Default Storage Upload Activity", style = MaterialTheme.typography.titleMedium)
            }
            if (acctUploads.isEmpty()) {
                item {
                    Text("No uploads routed to Default ImageKit yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(acctUploads, key = { it.id }) { log ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(log.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatBytes(log.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(log.status, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExtraStorageScreen(
    extraAccounts: List<StorageProviderConfig>,
    files: List<CloudFile>,
    backendUrl: String,
    isVerifyingAccountId: String?,
    verifyFeedback: Pair<String, String>?,
    onBack: () -> Unit,
    onSaveExtraAccount: (
        accountId: String?,
        name: String,
        urlEndpoint: String,
        publicKey: String,
        privateKey: String,
        capacityGb: Long,
        priority: Int,
    ) -> Unit,
    onVerifyAccount: (String, String, String, String, Long) -> Unit,
    onDisconnectAccount: (StorageProviderConfig) -> Unit,
    onReconnectAccount: (StorageProviderConfig) -> Unit,
    onRemoveAccount: (StorageProviderConfig) -> Unit,
) {
    BackHandler(onBack = onBack)

    var editingAccount by remember { mutableStateOf<StorageProviderConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<StorageProviderConfig?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Extra Storage",
            subtitle = "Max 2 active overflow ImageKit accounts (Option A)",
            onBack = onBack,
            trailing = {
                IconButton(onClick = { editingAccount = null; showAddDialog = true }, modifier = Modifier.testTag("add_extra_storage_button")) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Extra Storage")
                }
            },
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                val activeExtras = extraAccounts.count { it.enabled && it.verified && it.providerStatus() == ProviderStatus.CONNECTED }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "$activeExtras / 2 active extra storage accounts. Uploads always use Default ImageKit first; when Default is full, MyCloud checks up to 2 active Extra accounts by priority.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            item {
                Button(
                    onClick = { editingAccount = null; showAddDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_extra_storage_cta"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add Extra Storage Account")
                }
            }

            if (extraAccounts.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("No Extra Storage accounts yet", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Add independent ImageKit accounts to expand your total cloud capacity seamlessly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(extraAccounts.sortedBy { it.priority }, key = { it.id }) { acct ->
                    val count = files.count { !it.trashed && it.resolvedAccountId() == acct.id }
                    val used = maxOf(acct.usedBytes, files.filter { !it.trashed && it.resolvedAccountId() == acct.id }.sumOf { it.sizeBytes })
                    val avail = (acct.verifiedCapacityBytes - used).coerceAtLeast(0L)
                    val ratio = if (acct.verifiedCapacityBytes > 0L) (used.toFloat() / acct.verifiedCapacityBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    val feedback = if (verifyFeedback?.first == acct.id) verifyFeedback.second else null

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(acct.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("P${acct.priority}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(
                                        acct.endpointUrl.ifBlank { "Endpoint not configured" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                StatusPill(acct.providerStatus())
                            }
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                SmallStat("Used", formatBytes(used))
                                SmallStat("Available", formatBytes(avail))
                                SmallStat("Files", "$count")
                            }
                            if (!feedback.isNullOrBlank()) {
                                Text(feedback, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (!acct.lastError.isNullOrBlank()) {
                                Text("Error: ${acct.lastError}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = { onVerifyAccount(acct.id, "", "", "", 0L) },
                                    enabled = isVerifyingAccountId != acct.id,
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    if (isVerifyingAccountId == acct.id) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    else Text("Verify", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { editingAccount = acct; showAddDialog = true },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit account", modifier = Modifier.size(18.dp))
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (acct.providerStatus() == ProviderStatus.DISCONNECTED) onReconnectAccount(acct)
                                        else onDisconnectAccount(acct)
                                    },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(
                                        if (acct.providerStatus() == ProviderStatus.DISCONNECTED) Icons.Rounded.CloudDone else Icons.Rounded.LinkOff,
                                        contentDescription = if (acct.providerStatus() == ProviderStatus.DISCONNECTED) "Reconnect" else "Disconnect",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                OutlinedButton(
                                    onClick = { confirmRemove = acct },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove account", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        ExtraAccountDialog(
            existing = editingAccount,
            nextPriority = (extraAccounts.maxOfOrNull { it.priority.toInt() } ?: 0) + 1,
            backendReady = backendUrl.startsWith("https://"),
            onDismiss = { showAddDialog = false },
            onSave = { name, endpoint, pub, priv, capGb, prio ->
                onSaveExtraAccount(editingAccount?.id, name, endpoint, pub, priv, capGb, prio)
                showAddDialog = false
            },
        )
    }

    confirmRemove?.let { acct ->
        val fileCount = files.count { !it.trashed && it.resolvedAccountId() == acct.id }
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove \"${acct.name}\"?") },
            text = {
                Text(
                    if (fileCount > 0) {
                        "Warning: This account still maps $fileCount file${if (fileCount == 1) "" else "s"} in MyCloud. Removing this account will disconnect its credentials from MyCloud, and files stored on it will become inaccessible until reconnected. Existing cloud files are NEVER automatically deleted."
                    } else {
                        "This removes the account configuration and encrypted server credentials. No cloud files will be deleted."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveAccount(acct)
                        confirmRemove = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Remove Account") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ExtraAccountDialog(
    existing: StorageProviderConfig?,
    nextPriority: Int,
    backendReady: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, endpoint: String, pubKey: String, privKey: String, capGb: Long, prio: Int) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var endpoint by remember { mutableStateOf(existing?.endpointUrl.orEmpty()) }
    var publicKey by remember { mutableStateOf(existing?.publicKey.orEmpty()) }
    var privateKey by remember { mutableStateOf("") }
    var capGb by remember {
        val gb = (existing?.verifiedCapacityBytes ?: 0L) / (1024L * 1024L * 1024L)
        mutableStateOf(if (gb > 0L) gb.toString() else "20")
    }
    var priority by remember { mutableStateOf((existing?.priority?.toInt() ?: nextPriority).coerceIn(1, 99).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Extra ImageKit Account" else "Edit Extra Account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!backendReady) {
                    Text(
                        "Set your HTTPS Backend Proxy URL first to verify and store private keys safely.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Custom Account Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("ImageKit URL Endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = publicKey, onValueChange = { publicKey = it }, label = { Text("Public API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = privateKey,
                    onValueChange = { privateKey = it },
                    label = { Text(if (existing?.hasPrivateKey == true) "New Private API Key (optional)" else "Private API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = capGb,
                        onValueChange = { if (it.all(Char::isDigit)) capGb = it },
                        label = { Text("Capacity GB") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = priority,
                        onValueChange = { if (it.all(Char::isDigit)) priority = it },
                        label = { Text("Priority") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && endpoint.isNotBlank(),
                onClick = {
                    val priv = privateKey
                    privateKey = ""
                    onSave(name, endpoint, publicKey, priv, capGb.toLongOrNull() ?: 20L, priority.toIntOrNull()?.coerceIn(1, 99) ?: nextPriority)
                },
            ) { Text("Save Account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AccountManagementScreen(
    providers: List<StorageProviderConfig>,
    files: List<CloudFile>,
    isSyncing: Boolean,
    onBack: () -> Unit,
    onSyncAll: () -> Unit,
    onOpenDefault: () -> Unit,
    onOpenExtra: () -> Unit,
    onDisconnect: (StorageProviderConfig) -> Unit,
    onReconnect: (StorageProviderConfig) -> Unit,
) {
    BackHandler(onBack = onBack)
    val cloudAccounts = remember(providers) {
        providers.filter { it.type() != ProviderType.DEVICE_VAULT }.sortedWith(compareBy({ if (it.role() == AccountRole.DEFAULT) 0 else 1 }, { it.priority }))
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SubScreenTopBar(
            title = "Account Management",
            subtitle = "${cloudAccounts.size} cloud account${if (cloudAccounts.size == 1) "" else "s"} registered",
            onBack = onBack,
            trailing = {
                if (isSyncing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                else IconButton(onClick = onSyncAll, modifier = Modifier.testTag("sync_all_accounts_button")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Sync all accounts")
                }
            },
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onOpenDefault, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Default Settings")
                    }
                    OutlinedButton(onClick = onOpenExtra, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Manage Extra")
                    }
                }
            }

            items(cloudAccounts, key = { it.id }) { acct ->
                val count = files.count { !it.trashed && it.resolvedAccountId() == acct.id }
                val used = maxOf(acct.usedBytes, files.filter { !it.trashed && it.resolvedAccountId() == acct.id }.sumOf { it.sizeBytes })
                val avail = (acct.verifiedCapacityBytes - used).coerceAtLeast(0L)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (acct.role() == AccountRole.DEFAULT) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    acct.role().label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(acct.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            StatusPill(acct.providerStatus())
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SmallStat("Used", formatBytes(used))
                            SmallStat("Available", formatBytes(avail))
                            SmallStat("Files", "$count")
                        }
                        Text(
                            "Last sync: ${formatSyncTimestamp(acct.lastSyncedAt?.seconds)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!acct.lastError.isNullOrBlank()) {
                            Text("Last error: ${acct.lastError}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (acct.providerStatus() == ProviderStatus.DISCONNECTED) {
                                OutlinedButton(onClick = { onReconnect(acct) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Reconnect")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onDisconnect(acct) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Text("Disconnect")
                                }
                            }
                            OutlinedButton(
                                onClick = if (acct.role() == AccountRole.DEFAULT) onOpenDefault else onOpenExtra,
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text("Configure")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(status: ProviderStatus) {
    val color = when (status) {
        ProviderStatus.CONNECTED -> MaterialTheme.colorScheme.secondary
        ProviderStatus.NEEDS_CONFIG -> MaterialTheme.colorScheme.tertiary
        ProviderStatus.DISCONNECTED -> MaterialTheme.colorScheme.outline
        ProviderStatus.EXHAUSTED, ProviderStatus.UNAVAILABLE -> MaterialTheme.colorScheme.error
    }
    Surface(shape = RoundedCornerShape(100.dp), color = color.copy(alpha = 0.16f)) {
        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (status == ProviderStatus.CONNECTED) {
                Icon(Icons.Rounded.Verified, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(status.label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SmallStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}
