package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

const val DEFAULT_TARGET_CAPACITY_BYTES = 0L // 0 = unset until user configures their own goal
const val MAX_ACTIVE_EXTRA_ACCOUNTS = 2
const val DEFAULT_IMAGEKIT_ACCOUNT_ID = "default_imagekit"
const val DEVICE_VAULT_ACCOUNT_ID = "device_vault"
const val ROOT_FOLDER_ID = "root"

enum class AccountRole(val label: String) {
    DEFAULT("Default"),
    EXTRA("Extra"),
    DEVICE("Device");

    companion object {
        fun fromRaw(raw: String?): AccountRole =
            entries.firstOrNull { it.name == raw } ?: EXTRA
    }
}

enum class FileCategory(val label: String) {
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    DOCUMENTS("Documents"),
    APK("APK"),
    MOVIES("Movies"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): FileCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class ProviderType(val label: String) {
    IMAGEKIT("ImageKit.io"),
    CLOUD_S3("S3 Compatible"),
    GOOGLE_DRIVE("Google Drive"),
    CUSTOM_PROXY("Custom Proxy"),
    DEVICE_VAULT("Device Vault");

    companion object {
        fun fromRaw(raw: String?): ProviderType =
            entries.firstOrNull { it.name == raw } ?: CUSTOM_PROXY
    }
}

enum class ProviderStatus(val label: String) {
    CONNECTED("Connected"),
    NEEDS_CONFIG("Needs Setup"),
    EXHAUSTED("Full"),
    UNAVAILABLE("Unavailable"),
    DISCONNECTED("Disconnected");

    companion object {
        fun fromRaw(raw: String?): ProviderStatus =
            entries.firstOrNull { it.name == raw } ?: NEEDS_CONFIG
    }
}

enum class TransferDirection { UPLOAD, DOWNLOAD }

enum class TransferStatus(val label: String) {
    COMPLETED("Completed"),
    FAILED("Failed"),
    PENDING("Pending"),
    IN_PROGRESS("In Progress"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): TransferStatus =
            entries.firstOrNull { it.name == raw } ?: COMPLETED
    }
}

enum class RecentActivityType(val label: String) {
    OPENED("Opened"),
    UPLOADED("Uploaded"),
    DOWNLOADED("Downloaded");

    companion object {
        fun fromRaw(raw: String?): RecentActivityType =
            entries.firstOrNull { it.name == raw } ?: OPENED
    }
}

enum class SortField(val label: String) { NAME("Name"), SIZE("Size"), DATE("Date"), TYPE("Type") }
enum class SortOrder { ASC, DESC }

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val targetCapacityBytes: Long = DEFAULT_TARGET_CAPACITY_BYTES,
    val darkThemeMode: String = "DARK",
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val autoLockSeconds: Long = 60L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudFolder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val parentFolderId: String = ROOT_FOLDER_ID,
    val path: String = "/",
    val favorite: Boolean = false,
    val trashed: Boolean = false,
    val privateFolder: Boolean = false,
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val trashedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudFile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val folderId: String = ROOT_FOLDER_ID,
    val category: String = FileCategory.OTHER.name,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val sha256Hash: String = "",
    val providerId: String = DEVICE_VAULT_ACCOUNT_ID,
    val storageProvider: String = ProviderType.DEVICE_VAULT.name,
    val storageAccountId: String = DEVICE_VAULT_ACCOUNT_ID,
    val providerFileId: String = "",
    val providerFilePath: String = "",
    val remoteUrl: String = "",
    val thumbnailUrl: String = "",
    val localCachePath: String = "",
    val width: Long = 0L,
    val height: Long = 0L,
    val durationMs: Long = 0L,
    val storageVerified: Boolean = false,
    val originalUncompressed: Boolean = true,
    val favorite: Boolean = false,
    val trashed: Boolean = false,
    val hidden: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val lastOpenedAt: Timestamp? = null,
    val trashedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun fileCategory(): FileCategory = FileCategory.fromRaw(category)
    fun resolvedAccountId(): String = storageAccountId.ifBlank { providerId }
}

@Keep
@IgnoreExtraProperties
data class StorageProviderConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val accountRole: String = AccountRole.EXTRA.name,
    val providerType: String = ProviderType.IMAGEKIT.name,
    val endpointUrl: String = "",
    val publicKey: String = "",
    val hasPrivateKey: Boolean = false,
    val verifiedCapacityBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val fileCount: Long = 0L,
    val enabled: Boolean = false,
    val verified: Boolean = false,
    val status: String = ProviderStatus.NEEDS_CONFIG.name,
    val priority: Long = 10L,
    val lastSyncedAt: Timestamp? = null,
    val lastError: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun type(): ProviderType = ProviderType.fromRaw(providerType)
    fun role(): AccountRole = AccountRole.fromRaw(accountRole)
    fun providerStatus(): ProviderStatus = ProviderStatus.fromRaw(status)
    fun availableBytes(): Long = (verifiedCapacityBytes - usedBytes).coerceAtLeast(0L)
}

@Keep
@IgnoreExtraProperties
data class ShareLink(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileId: String = "",
    val fileName: String = "",
    val shareToken: String = "",
    val shareUrl: String = "",
    val passwordProtected: Boolean = false,
    val passwordHash: String = "",
    val readOnly: Boolean = true,
    val revoked: Boolean = false,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class TransferLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileId: String = "",
    val fileName: String = "",
    val mimeType: String = "application/octet-stream",
    val thumbnailUrl: String = "",
    val localCachePath: String = "",
    val sourceUriString: String = "",
    val targetFolderId: String = ROOT_FOLDER_ID,
    val direction: String = TransferDirection.UPLOAD.name,
    val providerId: String = "",
    val accountName: String = "",
    val sizeBytes: Long = 0L,
    val status: String = TransferStatus.COMPLETED.name,
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun transferStatus(): TransferStatus = TransferStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class RecentActivity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileId: String = "",
    val fileName: String = "",
    val category: String = FileCategory.OTHER.name,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val activityType: String = RecentActivityType.OPENED.name,
    val storageAccountId: String = "",
    val localCachePath: String = "",
    val thumbnailUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun fileCategory(): FileCategory = FileCategory.fromRaw(category)
    fun type(): RecentActivityType = RecentActivityType.fromRaw(activityType)
}

data class CategoryStats(
    val category: FileCategory,
    val fileCount: Int,
    val totalBytes: Long,
)

data class UploadTask(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val bytesTransferred: Long = 0L,
    val progress: Float = 0f,
    val status: UploadTaskStatus = UploadTaskStatus.UPLOADING,
    val errorMessage: String? = null,
    val sourceUriString: String = "",
    val mimeType: String = "application/octet-stream",
    val targetFolderId: String = ROOT_FOLDER_ID,
    val providerLabel: String = "Device Vault",
)

enum class UploadTaskStatus { QUEUED, UPLOADING, PAUSED, COMPLETED, FAILED, CANCELLED, DUPLICATE }

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
    val value = bytes / 1024.0.pow(exp.toDouble())
    return if (exp == 0) "$bytes B" else String.format(Locale.US, "%.2f %s", value, units[exp])
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun classifyFileCategory(name: String, mimeType: String, sizeBytes: Long = 0L): FileCategory {
    val lowerName = name.lowercase(Locale.US)
    val lowerMime = mimeType.lowercase(Locale.US)
    return when {
        lowerName.endsWith(".apk") || lowerMime.contains("android.package-archive") -> FileCategory.APK
        lowerMime.startsWith("image/") || lowerName.matches(Regex(".*\\.(jpg|jpeg|png|webp|gif|heic|heif|dng|raw)$")) -> FileCategory.PHOTOS
        lowerMime.startsWith("audio/") || lowerName.matches(Regex(".*\\.(mp3|wav|flac|aac|ogg|m4a|opus)$")) -> FileCategory.MUSIC
        lowerMime.startsWith("video/") || lowerName.matches(Regex(".*\\.(mp4|mkv|mov|avi|webm|3gp)$")) -> {
            if (sizeBytes >= 250L * 1024L * 1024L || lowerName.contains("movie") || lowerName.endsWith(".mkv")) {
                FileCategory.MOVIES
            } else {
                FileCategory.VIDEOS
            }
        }
        lowerMime == "application/pdf" ||
            lowerMime.startsWith("text/") ||
            lowerMime.contains("document") ||
            lowerMime.contains("spreadsheet") ||
            lowerMime.contains("presentation") ||
            lowerName.matches(Regex(".*\\.(pdf|doc|docx|xls|xlsx|ppt|pptx|txt|md|csv|rtf)$")) -> FileCategory.DOCUMENTS
        else -> FileCategory.OTHER
    }
}
