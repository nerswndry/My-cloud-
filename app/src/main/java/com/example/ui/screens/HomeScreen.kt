package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AccountRole
import com.example.data.CategoryStats
import com.example.data.CloudFile
import com.example.data.DEFAULT_IMAGEKIT_ACCOUNT_ID
import com.example.data.FileCategory
import com.example.data.ProviderStatus
import com.example.data.ProviderType
import com.example.data.StorageProviderConfig
import com.example.data.UiState
import com.example.data.UploadTask
import com.example.data.UploadTaskStatus
import com.example.data.formatBytes
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.FileThumbnail
import com.example.ui.components.SkeletonLoadingList
import com.example.ui.theme.CatDocsColor
import com.example.ui.theme.CatMusicColor
import com.example.ui.theme.CatPhotosColor
import com.example.ui.theme.CatVideosColor
import com.example.ui.theme.DarkMintWash
import com.example.ui.theme.DarkSkyWash
import com.example.ui.theme.QaDocsBg
import com.example.ui.theme.QaMusicBg
import com.example.ui.theme.QaPhotosBg
import com.example.ui.theme.QaVideosBg
import com.example.ui.theme.SoftMintWash
import com.example.ui.theme.SoftSkyWash
import java.util.Locale

@Composable
fun HomeScreen(
    filesState: UiState<List<CloudFile>>,
    providersState: UiState<List<StorageProviderConfig>>,
    uploadTasks: List<UploadTask>,
    userPhotoUrl: String?,
    userDisplayName: String,
    appLockConfigured: Boolean,
    onCategoryClick: (FileCategory) -> Unit,
    onFileClick: (CloudFile) -> Unit,
    onOpenNotifications: () -> Unit,
    onSecurityShortcut: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecentFiles: () -> Unit,
    onUploadClick: () -> Unit,
    categoryStatsBuilder: (List<CloudFile>) -> List<CategoryStats>,
    modifier: Modifier = Modifier,
) {
    val files = (filesState as? UiState.Success)?.data.orEmpty().filter { !it.trashed }
    val providers = (providersState as? UiState.Success)?.data.orEmpty()
    val stats = categoryStatsBuilder(files).associateBy { it.category }

    val connectedCloudCount = providers.count {
        it.type() != ProviderType.DEVICE_VAULT &&
            it.enabled && it.verified &&
            it.providerStatus() == ProviderStatus.CONNECTED
    }
    val defaultAcct = providers.firstOrNull { it.role() == AccountRole.DEFAULT || it.id == DEFAULT_IMAGEKIT_ACCOUNT_ID }
    val defaultConnected = defaultAcct?.enabled == true && defaultAcct.verified && defaultAcct.providerStatus() == ProviderStatus.CONNECTED

    val badgeCount = uploadTasks.count {
        it.status == UploadTaskStatus.UPLOADING ||
            it.status == UploadTaskStatus.QUEUED ||
            it.status == UploadTaskStatus.FAILED
    }

    val recentFiles = files
        .filter { !it.hidden }
        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
        .take(8)

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val topBgBrush = Brush.verticalGradient(
        colors = if (isDark) listOf(DarkSkyWash, DarkMintWash, MaterialTheme.colorScheme.background)
        else listOf(SoftSkyWash.copy(alpha = 0.7f), SoftMintWash.copy(alpha = 0.4f), MaterialTheme.colorScheme.background)
    )

    if (filesState is UiState.Loading && files.isEmpty()) {
        SkeletonLoadingList(rows = 4)
        return
    }

    val quickAccessItems = listOf(
        QuickAccessItem(
            category = FileCategory.PHOTOS,
            title = "Photos",
            subtitle = "View images",
            count = stats[FileCategory.PHOTOS]?.fileCount ?: 0,
            icon = Icons.Outlined.Image,
            accentColor = CatPhotosColor,
            cardBg = if (isDark) CatPhotosColor.copy(alpha = 0.14f) else QaPhotosBg,
        ),
        QuickAccessItem(
            category = FileCategory.VIDEOS,
            title = "Videos",
            subtitle = "Watch videos",
            count = (stats[FileCategory.VIDEOS]?.fileCount ?: 0) + (stats[FileCategory.MOVIES]?.fileCount ?: 0),
            icon = Icons.Outlined.PlayCircleOutline,
            accentColor = CatVideosColor,
            cardBg = if (isDark) CatVideosColor.copy(alpha = 0.14f) else QaVideosBg,
        ),
        QuickAccessItem(
            category = FileCategory.MUSIC,
            title = "Music",
            subtitle = "Listen audio",
            count = stats[FileCategory.MUSIC]?.fileCount ?: 0,
            icon = Icons.Outlined.MusicNote,
            accentColor = CatMusicColor,
            cardBg = if (isDark) CatMusicColor.copy(alpha = 0.14f) else QaMusicBg,
        ),
        QuickAccessItem(
            category = FileCategory.DOCUMENTS,
            title = "Documents",
            subtitle = "Open files",
            count = stats[FileCategory.DOCUMENTS]?.fileCount ?: 0,
            icon = Icons.Outlined.Description,
            accentColor = CatDocsColor,
            cardBg = if (isDark) CatDocsColor.copy(alpha = 0.14f) else QaDocsBg,
        ),
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(topBgBrush),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // 1. Minimal Header & Profile
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(50.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!userPhotoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = userPhotoUrl,
                                contentDescription = "Profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = userDisplayName.take(1).uppercase(Locale.US),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    // Emerald active status dot
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .align(Alignment.BottomEnd)
                            .offset(x = (-1).dp, y = (-1).dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MyCloud",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = userDisplayName.ifBlank { "Personal Vault" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Notification button with badge
                Box {
                    HeaderCircleButton(
                        icon = Icons.Outlined.Notifications,
                        contentDescription = "Uploads and notifications",
                        onClick = onOpenNotifications,
                        testTag = "home_notifications_button",
                    )
                    if (badgeCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-2).dp, y = 2.dp)
                                .size(19.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error)
                                .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (badgeCount > 9) "9+" else "$badgeCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onError,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                // Privacy / Security Lock shortcut
                HeaderCircleButton(
                    icon = if (appLockConfigured) Icons.Rounded.Lock else Icons.Outlined.Lock,
                    contentDescription = if (appLockConfigured) "Lock MyCloud" else "Privacy and security",
                    onClick = onSecurityShortcut,
                    testTag = "home_security_button",
                )
                Spacer(Modifier.width(8.dp))
                // Settings Icon
                HeaderCircleButton(
                    icon = Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    onClick = onOpenSettings,
                    testTag = "home_settings_button",
                )
            }
        }

        // 2. Quick Access Section (directly after Header)
        item {
            AnimatedVisibility(visible = true, enter = fadeIn()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Quick Access",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth >= 560.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                quickAccessItems.forEach { item ->
                                    QuickAccessCard(
                                        item = item,
                                        onClick = { onCategoryClick(item.category) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                quickAccessItems.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        pair.forEach { item ->
                                            QuickAccessCard(
                                                item = item,
                                                onClick = { onCategoryClick(item.category) },
                                                modifier = Modifier.weight(1f),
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

        // 3. Optional Recent Files Preview with View All
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Recent Files",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (recentFiles.isNotEmpty()) {
                        TextButton(onClick = onOpenRecentFiles, modifier = Modifier.testTag("home_recent_view_all")) {
                            Text("View All", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                if (recentFiles.isEmpty()) {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EmptyVaultState(
                            title = "Your cloud is ready",
                            subtitle = "Upload original photos, videos, audio, or documents anytime from Files or Settings.",
                            actionLabel = "Upload Files",
                            onAction = onUploadClick,
                        )
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recentFiles, key = { it.id }) { file ->
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .width(148.dp)
                                    .clickable { onFileClick(file) }
                                    .testTag("recent_file_${file.id}"),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    FileThumbnail(
                                        file = file,
                                        modifier = Modifier.fillMaxWidth().height(96.dp),
                                        cornerRadius = 12.dp,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatBytes(file.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Minimal Cloud Status / Safe & Secure Banner
        item {
            val statusSubtitle = when {
                connectedCloudCount > 1 -> "$connectedCloudCount cloud accounts active · Always in your control"
                defaultConnected -> "Default ImageKit connected · Always in your control"
                else -> "Private device vault active · Tap Settings to connect cloud"
            }
            val bannerBrush = Brush.horizontalGradient(
                colors = if (isDark) listOf(DarkMintWash, DarkSkyWash)
                else listOf(SoftMintWash, SoftSkyWash)
            )
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Transparent,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(bannerBrush)
                    .clickable(onClick = onOpenSettings)
                    .testTag("home_security_banner"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Your Data is Safe & Secure",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }
    }
}

private data class QuickAccessItem(
    val category: FileCategory,
    val title: String,
    val subtitle: String,
    val count: Int,
    val icon: ImageVector,
    val accentColor: Color,
    val cardBg: Color,
)

@Composable
private fun QuickAccessCard(
    item: QuickAccessItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = item.cardBg,
        shadowElevation = 2.dp,
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("quick_access_${item.category.name.lowercase()}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(item.accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.title,
                    tint = item.accentColor,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (item.count > 0) "${item.count} file${if (item.count == 1) "" else "s"}" else item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = item.accentColor,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .shadow(3.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.08f))
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(21.dp),
        )
    }
}
