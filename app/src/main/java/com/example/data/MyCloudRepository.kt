package com.example.data

import android.content.Context
import com.example.BuildConfig
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

class MyCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing MyCloud.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun foldersCol(uid: String) = userDoc(uid).collection("folders")
    private fun filesCol(uid: String) = userDoc(uid).collection("files")
    private fun providersCol(uid: String) = userDoc(uid).collection("providers")
    private fun sharesCol(uid: String) = userDoc(uid).collection("shares")
    private fun transfersCol(uid: String) = userDoc(uid).collection("transfers")
    private fun recentCol(uid: String) = userDoc(uid).collection("recent")

    private fun <T> Flow<T>.logFirestoreErrors(uid: String, op: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val toLog = firestoreError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(toLog, op, path)
            }
            throw error
        }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        emitAll(
            userDoc(userId).snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.GET, "users/$userId")
        )
    }

    fun observeFolders(userId: String): Flow<List<CloudFolder>> = flow {
        emitAll(
            foldersCol(userId).snapshots()
                .map { it.toObjects(CloudFolder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, "users/$userId/folders")
        )
    }

    fun observeFiles(userId: String): Flow<List<CloudFile>> = flow {
        emitAll(
            filesCol(userId).snapshots()
                .map { it.toObjects(CloudFile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, "users/$userId/files")
        )
    }

    fun observeProviders(userId: String): Flow<List<StorageProviderConfig>> = flow {
        emitAll(
            providersCol(userId).snapshots()
                .map { it.toObjects(StorageProviderConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, "users/$userId/providers")
        )
    }

    fun observeShares(userId: String): Flow<List<ShareLink>> = flow {
        emitAll(
            sharesCol(userId).snapshots()
                .map { it.toObjects(ShareLink::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, "users/$userId/shares")
        )
    }

    fun observeTransfers(userId: String): Flow<List<TransferLog>> = flow {
        emitAll(
            transfersCol(userId).snapshots()
                .map { it.toObjects(TransferLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, "users/$userId/transfers")
        )
    }

    fun observeRecent(userId: String): Flow<List<RecentActivity>> = flow {
        emitAll(
            recentCol(userId).snapshots()
                .map { it.toObjects(RecentActivity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, "users/$userId/recent")
        )
    }

    suspend fun ensureUserAndDefaultProviders(user: FirebaseUser, deviceTotalBytes: Long): Result<Unit> {
        val uid = user.uid
        return try {
            val profileRef = userDoc(uid)
            if (!profileRef.get().await().exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "MyCloud User").take(100),
                    "email" to user.email.orEmpty().take(160),
                    "targetCapacityBytes" to DEFAULT_TARGET_CAPACITY_BYTES,
                    "darkThemeMode" to "LIGHT",
                    "appLockEnabled" to false,
                    "biometricEnabled" to false,
                    "autoLockSeconds" to 60L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                user.photoUrl?.toString()?.take(500)?.takeIf { it.isNotBlank() }?.let {
                    payload["photoUrl"] = it
                }
                profileRef.set(payload).await()
            }

            val defaultRef = providersCol(uid).document(DEFAULT_IMAGEKIT_ACCOUNT_ID)
            if (!defaultRef.get().await().exists()) {
                defaultRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to "Default ImageKit",
                        "accountRole" to AccountRole.DEFAULT.name,
                        "providerType" to ProviderType.IMAGEKIT.name,
                        "endpointUrl" to BuildConfig.IMAGEKIT_URL_ENDPOINT.take(500),
                        "publicKey" to BuildConfig.IMAGEKIT_PUBLIC_KEY.take(200),
                        "hasPrivateKey" to false,
                        "verifiedCapacityBytes" to 0L,
                        "usedBytes" to 0L,
                        "fileCount" to 0L,
                        "enabled" to false,
                        "verified" to false,
                        "status" to ProviderStatus.NEEDS_CONFIG.name,
                        "priority" to 0L,
                        "lastError" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            val vaultRef = providersCol(uid).document(DEVICE_VAULT_ACCOUNT_ID)
            if (!vaultRef.get().await().exists()) {
                vaultRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to "Private Device Vault",
                        "accountRole" to AccountRole.DEVICE.name,
                        "providerType" to ProviderType.DEVICE_VAULT.name,
                        "endpointUrl" to "",
                        "publicKey" to "",
                        "hasPrivateKey" to false,
                        "verifiedCapacityBytes" to deviceTotalBytes.coerceAtLeast(0L),
                        "usedBytes" to 0L,
                        "fileCount" to 0L,
                        "enabled" to true,
                        "verified" to true,
                        "status" to ProviderStatus.CONNECTED.name,
                        "priority" to 100L,
                        "lastError" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        userId: String,
        targetCapacityBytes: Long? = null,
        darkThemeMode: String? = null,
        appLockEnabled: Boolean? = null,
        biometricEnabled: Boolean? = null,
        autoLockSeconds: Long? = null,
    ): Result<Unit> = safeUpdate("users/$userId") {
        val uid = requireUserId()
        check(uid == userId)
        val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        targetCapacityBytes?.let { updates["targetCapacityBytes"] = it.coerceIn(0L, 10_995_116_277_760L) }
        darkThemeMode?.let { updates["darkThemeMode"] = it }
        appLockEnabled?.let { updates["appLockEnabled"] = it }
        biometricEnabled?.let { updates["biometricEnabled"] = it }
        autoLockSeconds?.let { updates["autoLockSeconds"] = it.coerceIn(0L, 86400L) }
        userDoc(uid).update(updates).await()
    }

    suspend fun createFolder(
        name: String,
        parentFolderId: String,
        parentPath: String,
        privatePassword: String? = null,
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanName = name.trim().take(120)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Folder name cannot be empty"))
        val docRef = foldersCol(uid).document()
        val computedPath = (if (parentPath == "/") "/$cleanName" else "$parentPath/$cleanName").take(500)
        val isPriv = !privatePassword.isNullOrBlank()
        val salt = if (isPriv) PinSecurityHelper.generateSalt() else ""
        val hash = if (isPriv) PinSecurityHelper.hashSecret(privatePassword!!, salt) else ""
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "parentFolderId" to parentFolderId.ifBlank { ROOT_FOLDER_ID },
                    "path" to computedPath,
                    "favorite" to false,
                    "trashed" to false,
                    "privateFolder" to isPriv,
                    "passwordHash" to hash,
                    "passwordSalt" to salt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun setFolderLock(folderId: String, password: String?): Result<Unit> =
        safeUpdate("folders/$folderId") {
            val uid = requireUserId()
            val lock = !password.isNullOrBlank()
            val salt = if (lock) PinSecurityHelper.generateSalt() else ""
            val hash = if (lock) PinSecurityHelper.hashSecret(password!!, salt) else ""
            foldersCol(uid).document(folderId).update(
                mapOf(
                    "privateFolder" to lock,
                    "passwordHash" to hash,
                    "passwordSalt" to salt,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun renameFolder(folderId: String, newName: String, newPath: String): Result<Unit> =
        safeUpdate("folders/$folderId") {
            val uid = requireUserId()
            val cleanName = newName.trim().take(120)
            require(cleanName.isNotBlank()) { "Name cannot be empty" }
            foldersCol(uid).document(folderId).update(
                mapOf("name" to cleanName, "path" to newPath.take(500), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun toggleFolderFavorite(folderId: String, favorite: Boolean): Result<Unit> =
        safeUpdate("folders/$folderId") {
            val uid = requireUserId()
            foldersCol(uid).document(folderId).update(
                mapOf("favorite" to favorite, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun setFolderTrashed(folderId: String, trashed: Boolean): Result<Unit> =
        safeUpdate("folders/$folderId") {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>("trashed" to trashed, "updatedAt" to FieldValue.serverTimestamp())
            if (trashed) updates["trashedAt"] = FieldValue.serverTimestamp()
            foldersCol(uid).document(folderId).update(updates).await()
        }

    suspend fun deleteFolderPermanently(folderId: String): Result<Unit> =
        safeUpdate("folders/$folderId") {
            val uid = requireUserId()
            foldersCol(uid).document(folderId).delete().await()
        }

    fun newFileId(userId: String): String = filesCol(userId).document().id

    suspend fun createFileRecord(fileId: String, file: CloudFile): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val docRef = filesCol(uid).document(fileId)
        val accountId = file.resolvedAccountId().ifBlank { DEVICE_VAULT_ACCOUNT_ID }.take(128)
        val payload = mapOf(
            "userId" to uid,
            "name" to file.name.trim().ifBlank { "untitled" }.take(200),
            "folderId" to file.folderId.ifBlank { ROOT_FOLDER_ID }.take(128),
            "category" to FileCategory.fromRaw(file.category).name,
            "mimeType" to file.mimeType.ifBlank { "application/octet-stream" }.take(120),
            "sizeBytes" to file.sizeBytes.coerceAtLeast(0L),
            "sha256Hash" to file.sha256Hash.take(64),
            "providerId" to accountId,
            "storageAccountId" to accountId,
            "storageProvider" to ProviderType.fromRaw(file.storageProvider).name,
            "providerFileId" to file.providerFileId.take(256),
            "providerFilePath" to file.providerFilePath.take(500),
            "remoteUrl" to file.remoteUrl.take(1000),
            "thumbnailUrl" to file.thumbnailUrl.take(1000),
            "localCachePath" to file.localCachePath.take(1000),
            "width" to file.width.coerceAtLeast(0L),
            "height" to file.height.coerceAtLeast(0L),
            "durationMs" to file.durationMs.coerceAtLeast(0L),
            "storageVerified" to file.storageVerified,
            "originalUncompressed" to file.originalUncompressed,
            "favorite" to file.favorite,
            "trashed" to false,
            "hidden" to file.hidden,
            "playbackPositionMs" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        return try {
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun renameFile(fileId: String, newName: String): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            val clean = newName.trim().take(200)
            require(clean.isNotBlank()) { "File name cannot be empty" }
            filesCol(uid).document(fileId).update(
                mapOf("name" to clean, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun moveFile(fileId: String, targetFolderId: String): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            filesCol(uid).document(fileId).update(
                mapOf("folderId" to targetFolderId.ifBlank { ROOT_FOLDER_ID }, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun toggleFileFavorite(fileId: String, favorite: Boolean): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            filesCol(uid).document(fileId).update(
                mapOf("favorite" to favorite, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun setFileHidden(fileId: String, hidden: Boolean): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            filesCol(uid).document(fileId).update(
                mapOf("hidden" to hidden, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun setFileTrashed(fileId: String, trashed: Boolean): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            val updates = mutableMapOf<String, Any>("trashed" to trashed, "updatedAt" to FieldValue.serverTimestamp())
            if (trashed) updates["trashedAt"] = FieldValue.serverTimestamp()
            filesCol(uid).document(fileId).update(updates).await()
        }

    suspend fun deleteFilePermanently(fileId: String): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            filesCol(uid).document(fileId).delete().await()
        }

    suspend fun updatePlaybackPosition(fileId: String, positionMs: Long): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            filesCol(uid).document(fileId).update(
                mapOf(
                    "playbackPositionMs" to positionMs.coerceAtLeast(0L),
                    "lastOpenedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun markFileOpened(fileId: String): Result<Unit> =
        safeUpdate("files/$fileId") {
            val uid = requireUserId()
            filesCol(uid).document(fileId).update(
                mapOf("lastOpenedAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun saveProvider(providerId: String, provider: StorageProviderConfig, isCreate: Boolean): Result<Unit> =
        safeUpdate("providers/$providerId") {
            val uid = requireUserId()
            val ref = providersCol(uid).document(providerId)
            if (isCreate) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "name" to provider.name.trim().ifBlank { "Storage Account" }.take(80),
                        "accountRole" to AccountRole.fromRaw(provider.accountRole).name,
                        "providerType" to ProviderType.fromRaw(provider.providerType).name,
                        "endpointUrl" to provider.endpointUrl.trim().take(500),
                        "publicKey" to provider.publicKey.trim().take(200),
                        "hasPrivateKey" to provider.hasPrivateKey,
                        "verifiedCapacityBytes" to provider.verifiedCapacityBytes.coerceAtLeast(0L),
                        "usedBytes" to provider.usedBytes.coerceAtLeast(0L),
                        "fileCount" to provider.fileCount.coerceAtLeast(0L),
                        "enabled" to provider.enabled,
                        "verified" to provider.verified,
                        "status" to ProviderStatus.fromRaw(provider.status).name,
                        "priority" to provider.priority.coerceIn(0L, 100L),
                        "lastError" to provider.lastError.take(400),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "name" to provider.name.trim().ifBlank { "Storage Account" }.take(80),
                    "accountRole" to AccountRole.fromRaw(provider.accountRole).name,
                    "endpointUrl" to provider.endpointUrl.trim().take(500),
                    "publicKey" to provider.publicKey.trim().take(200),
                    "hasPrivateKey" to provider.hasPrivateKey,
                    "verifiedCapacityBytes" to provider.verifiedCapacityBytes.coerceAtLeast(0L),
                    "usedBytes" to provider.usedBytes.coerceAtLeast(0L),
                    "fileCount" to provider.fileCount.coerceAtLeast(0L),
                    "enabled" to provider.enabled,
                    "verified" to provider.verified,
                    "status" to ProviderStatus.fromRaw(provider.status).name,
                    "priority" to provider.priority.coerceIn(0L, 100L),
                    "lastError" to provider.lastError.take(400),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (provider.verified && provider.providerStatus() == ProviderStatus.CONNECTED) {
                    updates["lastSyncedAt"] = FieldValue.serverTimestamp()
                }
                ref.update(updates).await()
            }
        }

    suspend fun removeProvider(providerId: String): Result<Unit> =
        safeUpdate("providers/$providerId") {
            val uid = requireUserId()
            providersCol(uid).document(providerId).delete().await()
        }

    suspend fun recalculateProviderUsage(providerId: String, usedBytes: Long, fileCount: Long): Result<Unit> =
        safeUpdate("providers/$providerId") {
            val uid = requireUserId()
            providersCol(uid).document(providerId).update(
                mapOf(
                    "usedBytes" to usedBytes.coerceAtLeast(0L),
                    "fileCount" to fileCount.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun createShareLink(
        file: CloudFile,
        password: String?,
        expiresInDays: Int?,
        backendBaseUrl: String,
    ): Result<ShareLink> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val docRef = sharesCol(uid).document()
        val tokenBytes = ByteArray(18)
        SecureRandom().nextBytes(tokenBytes)
        val token = "mc_" + tokenBytes.joinToString("") { "%02x".format(it) }
        val hasPwd = !password.isNullOrBlank()
        val pwdHash = if (hasPwd) PinSecurityHelper.sha256Hex("$token:$password") else ""
        val shareUrl = if (backendBaseUrl.startsWith("https://")) "${backendBaseUrl.trimEnd('/')}/s/$token" else ""
        val expiresAt = expiresInDays?.takeIf { it > 0 }?.let {
            Timestamp(java.util.Date(System.currentTimeMillis() + it * 86_400_000L))
        }
        val payload = mutableMapOf<String, Any>(
            "userId" to uid,
            "fileId" to file.id.ifBlank { "local" }.take(128),
            "fileName" to file.name.take(200),
            "shareToken" to token,
            "shareUrl" to shareUrl.take(1000),
            "passwordProtected" to hasPwd,
            "passwordHash" to pwdHash,
            "readOnly" to true,
            "revoked" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (expiresAt != null) payload["expiresAt"] = expiresAt
        return try {
            docRef.set(payload).await()
            Result.success(
                ShareLink(
                    id = docRef.id,
                    userId = uid,
                    fileId = file.id,
                    fileName = file.name,
                    shareToken = token,
                    shareUrl = shareUrl,
                    passwordProtected = hasPwd,
                    readOnly = true,
                    revoked = false,
                    expiresAt = expiresAt,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun revokeShareLink(shareId: String): Result<Unit> =
        safeUpdate("shares/$shareId") {
            val uid = requireUserId()
            sharesCol(uid).document(shareId).update(
                mapOf("revoked" to true, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    // Upload History (deleting NEVER touches actual cloud files)
    suspend fun createTransferLog(log: TransferLog): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val ref = transfersCol(uid).document()
        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "fileId" to log.fileId.take(128),
                    "fileName" to log.fileName.ifBlank { "file" }.take(200),
                    "mimeType" to log.mimeType.take(120),
                    "thumbnailUrl" to log.thumbnailUrl.take(1000),
                    "localCachePath" to log.localCachePath.take(1000),
                    "sourceUriString" to log.sourceUriString.take(1000),
                    "targetFolderId" to log.targetFolderId.take(128),
                    "direction" to log.direction,
                    "providerId" to log.providerId.take(128),
                    "accountName" to log.accountName.take(80),
                    "sizeBytes" to log.sizeBytes.coerceAtLeast(0L),
                    "status" to log.status,
                    "errorMessage" to log.errorMessage.take(300),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun updateTransferStatus(
        transferId: String,
        status: TransferStatus,
        errorMessage: String = "",
        fileId: String? = null,
        providerId: String? = null,
        accountName: String? = null,
        localCachePath: String? = null,
    ): Result<Unit> = safeUpdate("transfers/$transferId") {
        val uid = requireUserId()
        val updates = mutableMapOf<String, Any>(
            "status" to status.name,
            "errorMessage" to errorMessage.take(300),
        )
        fileId?.let { updates["fileId"] = it.take(128) }
        providerId?.let { updates["providerId"] = it.take(128) }
        accountName?.let { updates["accountName"] = it.take(80) }
        localCachePath?.let { updates["localCachePath"] = it.take(1000) }
        transfersCol(uid).document(transferId).update(updates).await()
    }

    suspend fun deleteTransferHistoryOnly(transferIds: Collection<String>): Result<Unit> =
        safeUpdate("transfers/delete") {
            val uid = requireUserId()
            transferIds.forEach { id -> transfersCol(uid).document(id).delete().await() }
        }

    // Recent Files Activity (deleting NEVER touches actual cloud files)
    suspend fun logRecentActivity(file: CloudFile, activityType: RecentActivityType): Result<Unit> =
        safeUpdate("recent") {
            val uid = requireUserId()
            val ref = recentCol(uid).document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "fileId" to file.id.ifBlank { "unknown" }.take(128),
                    "fileName" to file.name.take(200),
                    "category" to file.category,
                    "mimeType" to file.mimeType.take(120),
                    "sizeBytes" to file.sizeBytes.coerceAtLeast(0L),
                    "activityType" to activityType.name,
                    "storageAccountId" to file.resolvedAccountId().take(128),
                    "localCachePath" to file.localCachePath.take(1000),
                    "thumbnailUrl" to file.thumbnailUrl.take(1000),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun deleteRecentActivityOnly(recentIds: Collection<String>): Result<Unit> =
        safeUpdate("recent/delete") {
            val uid = requireUserId()
            recentIds.forEach { id -> recentCol(uid).document(id).delete().await() }
        }

    private suspend fun safeUpdate(path: String, block: suspend () -> Unit): Result<Unit> {
        return try {
            block()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
