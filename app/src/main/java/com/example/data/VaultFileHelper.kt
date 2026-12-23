package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class CopiedOriginalFile(
    val localFile: File,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256Hex: String,
    val width: Long,
    val height: Long,
    val durationMs: Long,
)

class VaultFileHelper(private val context: Context) {
    private val appContext = context.applicationContext

    fun getUserVaultDir(userId: String): File {
        val dir = File(appContext.filesDir, "vault/$userId")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getDeviceVaultCapacityBytes(): Long {
        return runCatching {
            val stat = StatFs(appContext.filesDir.absolutePath)
            stat.totalBytes
        }.getOrDefault(0L)
    }

    fun getDeviceVaultAvailableBytes(): Long {
        return runCatching {
            val stat = StatFs(appContext.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
    }

    fun resolveDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = "file_${System.currentTimeMillis()}"
        var size = 0L
        runCatching {
            appContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        val candidate = cursor.getString(nameIdx)
                        if (!candidate.isNullOrBlank()) name = candidate
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        return name to size
    }

    /**
     * Copies exact original uncompressed bytes to app-private vault while hashing SHA-256.
     * Cleans up partial file immediately if cancelled or interrupted.
     */
    suspend fun copyOriginalToVault(
        userId: String,
        fileId: String,
        sourceUri: Uri,
        onProgress: (Long) -> Unit,
    ): Result<CopiedOriginalFile> = withContext(Dispatchers.IO) {
        val (displayName, _) = resolveDisplayNameAndSize(sourceUri)
        val mimeType = appContext.contentResolver.getType(sourceUri) ?: "application/octet-stream"
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(80)
        val targetFile = File(getUserVaultDir(userId), "${fileId}_$safeName")

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            val buffer = ByteArray(64 * 1024)

            val inputStream = appContext.contentResolver.openInputStream(sourceUri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file"))

            inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        coroutineContext.ensureActive()
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        totalBytes += read
                        onProgress(totalBytes)
                    }
                    output.flush()
                }
            }

            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
            val (width, height, durationMs) = inspectMetadata(targetFile, mimeType)

            Result.success(
                CopiedOriginalFile(
                    localFile = targetFile,
                    displayName = displayName,
                    mimeType = mimeType,
                    sizeBytes = totalBytes,
                    sha256Hex = sha256Hex,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                )
            )
        } catch (e: CancellationException) {
            targetFile.delete()
            throw e
        } catch (e: Exception) {
            targetFile.delete()
            Result.failure(e)
        }
    }

    private fun inspectMetadata(file: File, mimeType: String): Triple<Long, Long, Long> {
        var width = 0L
        var height = 0L
        var durationMs = 0L
        if (mimeType.startsWith("image/")) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                width = opts.outWidth.coerceAtLeast(0).toLong()
                height = opts.outHeight.coerceAtLeast(0).toLong()
            }
        } else if (mimeType.startsWith("video/") || mimeType.startsWith("audio/")) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(file.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toLongOrNull() ?: 0L
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toLongOrNull() ?: 0L
            }
            runCatching { retriever.release() }
        }
        return Triple(width, height, durationMs)
    }

    suspend fun extractVideoThumbnail(filePath: String): Bitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            if (filePath.startsWith("http://") || filePath.startsWith("https://")) {
                retriever.setDataSource(filePath, emptyMap())
            } else {
                val f = File(filePath)
                if (!f.exists()) return@withContext null
                retriever.setDataSource(f.absolutePath)
            }
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun saveToDeviceGalleryOrDownloads(cloudFile: CloudFile, signedUrlOverride: String? = null): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val localSource = cloudFile.localCachePath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
                val sourceUrl = signedUrlOverride?.takeIf { it.startsWith("https://") }
                    ?: cloudFile.remoteUrl.takeIf { it.startsWith("https://") }

                val category = cloudFile.fileCategory()
                val collectionUri: Uri
                val relativePath: String
                when (category) {
                    FileCategory.PHOTOS -> {
                        collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        } else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        relativePath = "${Environment.DIRECTORY_PICTURES}/MyCloud"
                    }
                    FileCategory.VIDEOS, FileCategory.MOVIES -> {
                        collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        } else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        relativePath = "${Environment.DIRECTORY_MOVIES}/MyCloud"
                    }
                    FileCategory.MUSIC -> {
                        collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        } else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                        relativePath = "${Environment.DIRECTORY_MUSIC}/MyCloud"
                    }
                    else -> {
                        collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        } else MediaStore.Files.getContentUri("external")
                        relativePath = "${Environment.DIRECTORY_DOWNLOADS}/MyCloud"
                    }
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, cloudFile.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, cloudFile.mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }

                val destUri = appContext.contentResolver.insert(collectionUri, values)
                    ?: error("Could not create destination in device storage")

                try {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        when {
                            localSource != null -> FileInputStream(localSource).use { it.copyTo(out, 64 * 1024) }
                            sourceUrl != null -> {
                                val conn = (URL(sourceUrl).openConnection() as HttpURLConnection).apply {
                                    connectTimeout = 20_000
                                    readTimeout = 60_000
                                }
                                conn.inputStream.use { it.copyTo(out, 64 * 1024) }
                                conn.disconnect()
                            }
                            else -> error("Original file source is not available on this device yet.")
                        }
                    } ?: error("Failed to open output stream")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        appContext.contentResolver.update(destUri, done, null, null)
                    }
                } catch (e: Exception) {
                    appContext.contentResolver.delete(destUri, null, null)
                    throw e
                }
                "Saved to $relativePath"
            }
        }

    fun buildShareFileIntent(cloudFile: CloudFile): Intent? {
        val f = cloudFile.localCachePath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() } ?: return null
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", f)
        return Intent(Intent.ACTION_SEND).apply {
            type = cloudFile.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, cloudFile.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun deleteLocalVaultFile(path: String) {
        if (path.isBlank()) return
        runCatching {
            val file = File(path)
            val vaultRoot = File(appContext.filesDir, "vault").canonicalPath
            if (file.canonicalPath.startsWith(vaultRoot) && file.exists()) {
                file.delete()
            }
        }
    }

    fun copyLocalVaultFile(userId: String, newFileId: String, sourcePath: String): String? {
        if (sourcePath.isBlank()) return null
        val src = File(sourcePath)
        if (!src.exists()) return null
        return runCatching {
            val dst = File(getUserVaultDir(userId), "${newFileId}_${src.name.substringAfter('_')}")
            src.copyTo(dst, overwrite = true)
            dst.absolutePath
        }.getOrNull()
    }
}
