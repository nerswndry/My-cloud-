package com.example.data

import com.google.firebase.auth.FirebaseAuth
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

const val STORAGE_FULL_MESSAGE = "Storage Full – Please connect additional storage or free up space."

@JsonClass(generateAdapter = true)
data class RemoteUploadResponse(
    val providerId: String = DEFAULT_IMAGEKIT_ACCOUNT_ID,
    val storageAccountId: String = DEFAULT_IMAGEKIT_ACCOUNT_ID,
    val storageProvider: String = ProviderType.IMAGEKIT.name,
    val providerFileId: String = "",
    val providerFilePath: String = "",
    val remoteUrl: String = "",
    val thumbnailUrl: String = "",
    val sizeBytes: Long = 0L,
)

@JsonClass(generateAdapter = true)
data class ProviderHealthResponse(
    val providerId: String = "",
    val status: String = ProviderStatus.UNAVAILABLE.name,
    val verified: Boolean = false,
    val verifiedCapacityBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val fileCount: Long = 0L,
    val message: String = "",
)

data class AccountVerifyResult(
    val accountId: String,
    val status: String,
    val verified: Boolean,
    val verifiedCapacityBytes: Long,
    val usedBytes: Long,
    val fileCount: Long,
    val message: String,
)

data class RemoteFileEntry(
    val providerFileId: String,
    val providerFilePath: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
)

sealed interface UploadRouteResult {
    data class SelectedAccount(val provider: StorageProviderConfig, val isFallbackExtra: Boolean) : UploadRouteResult
    data class StorageFull(val message: String = STORAGE_FULL_MESSAGE) : UploadRouteResult
    data object DeviceVaultOnly : UploadRouteResult
}

/**
 * Multi-account Storage Provider Manager implementing Option A automatic expansion routing:
 *  1) Always routes new uploads to Default ImageKit Storage first if connected & has sufficient space.
 *  2) If Default lacks capacity, checks connected Extra ImageKit accounts in priority order.
 *  3) Never uploads to an account that cannot accommodate the file.
 *  4) If all configured cloud accounts are full/unavailable, returns explicit StorageFull error.
 *  5) Automatically returns to Default Storage once capacity becomes available again.
 *  6) Only falls back to DeviceVaultOnly when NO cloud backend proxy is configured yet.
 */
object StorageProviderRouter {

    fun resolveUploadDestination(
        providers: List<StorageProviderConfig>,
        fileSizeBytes: Long,
        backendConfigured: Boolean,
    ): UploadRouteResult {
        val cloudAccounts = providers.filter { it.type() != ProviderType.DEVICE_VAULT }
        val configuredCloud = cloudAccounts.filter {
            it.enabled && it.verified &&
                (it.providerStatus() == ProviderStatus.CONNECTED || it.providerStatus() == ProviderStatus.EXHAUSTED)
        }

        if (!backendConfigured || configuredCloud.isEmpty()) {
            return UploadRouteResult.DeviceVaultOnly
        }

        // 1. Always try Default ImageKit first
        val defaultAccount = configuredCloud.firstOrNull {
            it.role() == AccountRole.DEFAULT || it.id == DEFAULT_IMAGEKIT_ACCOUNT_ID
        }
        if (defaultAccount != null && canAccommodate(defaultAccount, fileSizeBytes)) {
            return UploadRouteResult.SelectedAccount(defaultAccount, isFallbackExtra = false)
        }

        // 2. Fall over to eligible Extra Storage accounts ordered by priority (max 2 active)
        val eligibleExtra = configuredCloud
            .filter { it.role() == AccountRole.EXTRA && it.id != defaultAccount?.id }
            .sortedBy { it.priority }
            .take(MAX_ACTIVE_EXTRA_ACCOUNTS)
            .firstOrNull { canAccommodate(it, fileSizeBytes) }

        return if (eligibleExtra != null) {
            UploadRouteResult.SelectedAccount(eligibleExtra, isFallbackExtra = true)
        } else {
            UploadRouteResult.StorageFull(STORAGE_FULL_MESSAGE)
        }
    }

    fun canAccommodate(provider: StorageProviderConfig, fileSizeBytes: Long): Boolean {
        if (!provider.enabled || !provider.verified) return false
        if (provider.providerStatus() != ProviderStatus.CONNECTED) return false
        // Must have verified positive quota that can fit fileSizeBytes
        if (provider.verifiedCapacityBytes <= 0L) return false
        return (provider.verifiedCapacityBytes - provider.usedBytes) >= fileSizeBytes
    }

    fun totalVerifiedCloudCapacity(providers: List<StorageProviderConfig>): Long =
        providers
            .filter {
                it.type() != ProviderType.DEVICE_VAULT &&
                    it.verified &&
                    it.enabled &&
                    it.providerStatus() != ProviderStatus.DISCONNECTED &&
                    it.providerStatus() != ProviderStatus.UNAVAILABLE
            }
            .sumOf { it.verifiedCapacityBytes }

    fun totalCloudUsedBytes(providers: List<StorageProviderConfig>): Long =
        providers
            .filter { it.type() != ProviderType.DEVICE_VAULT }
            .sumOf { it.usedBytes }

    fun totalCloudAvailableBytes(providers: List<StorageProviderConfig>): Long =
        providers
            .filter {
                it.type() != ProviderType.DEVICE_VAULT &&
                    it.verified &&
                    it.enabled &&
                    it.providerStatus() == ProviderStatus.CONNECTED
            }
            .sumOf { it.availableBytes() }
}

/**
 * HTTPS backend proxy client.
 * Private ImageKit API keys are transmitted strictly over HTTPS to the backend server
 * (which encrypts them at rest using AES-256-GCM) and are NEVER persisted on the Android device.
 */
class BackendProxyClient(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private suspend fun requireIdToken(): String {
        val user = auth.currentUser ?: throw IllegalStateException("Not authenticated")
        return user.getIdToken(false).await().token
            ?: throw IllegalStateException("Unable to acquire Firebase ID token")
    }

    private fun validateHttpsUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        require(trimmed.startsWith("https://")) { "Backend proxy URL must use HTTPS." }
        return trimmed
    }

    suspend fun saveAccountCredentialsToBackend(
        baseUrl: String,
        accountId: String,
        accountRole: AccountRole,
        name: String,
        urlEndpoint: String,
        publicKey: String,
        privateKey: String,
        verifiedCapacityBytes: Long,
    ): Result<AccountVerifyResult> = withContext(Dispatchers.IO) {
        runCatching {
            val url = validateHttpsUrl(baseUrl)
            val token = requireIdToken()
            val payload = JSONObject()
                .put("accountId", accountId)
                .put("accountRole", accountRole.name)
                .put("name", name)
                .put("urlEndpoint", urlEndpoint.trim())
                .put("publicKey", publicKey.trim())
                .put("privateKey", privateKey.trim())
                .put("verifiedCapacityBytes", verifiedCapacityBytes.coerceAtLeast(0L))
                .toString()
                .toRequestBody("application/json".toMediaTypeOrNull())
            val req = Request.Builder()
                .url("$url/api/accounts")
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()
            okHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(body, resp.code))
                val obj = JSONObject(body)
                AccountVerifyResult(
                    accountId = obj.optString("accountId", accountId),
                    status = obj.optString("status", "CONNECTED"),
                    verified = obj.optBoolean("verified", true),
                    verifiedCapacityBytes = obj.optLong("verifiedCapacityBytes", verifiedCapacityBytes),
                    usedBytes = obj.optLong("usedBytes", 0L),
                    fileCount = obj.optLong("fileCount", 0L),
                    message = "Account verified & encrypted on backend",
                )
            }
        }
    }

    suspend fun verifyAccount(
        baseUrl: String,
        accountId: String,
        urlEndpoint: String = "",
        publicKey: String = "",
        privateKey: String = "",
        verifiedCapacityBytes: Long = 0L,
    ): Result<AccountVerifyResult> = withContext(Dispatchers.IO) {
        runCatching {
            val url = validateHttpsUrl(baseUrl)
            val token = requireIdToken()
            val json = JSONObject().put("accountId", accountId).put("verifiedCapacityBytes", verifiedCapacityBytes)
            if (urlEndpoint.isNotBlank() && publicKey.isNotBlank() && privateKey.isNotBlank()) {
                json.put("urlEndpoint", urlEndpoint.trim())
                    .put("publicKey", publicKey.trim())
                    .put("privateKey", privateKey.trim())
            }
            val req = Request.Builder()
                .url("$url/api/accounts/verify")
                .header("Authorization", "Bearer $token")
                .post(json.toString().toRequestBody("application/json".toMediaTypeOrNull()))
                .build()
            okHttp.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(body, resp.code))
                val obj = JSONObject(body)
                AccountVerifyResult(
                    accountId = obj.optString("accountId", accountId),
                    status = obj.optString("status", "CONNECTED"),
                    verified = obj.optBoolean("verified", true),
                    verifiedCapacityBytes = obj.optLong("verifiedCapacityBytes", verifiedCapacityBytes),
                    usedBytes = obj.optLong("usedBytes", 0L),
                    fileCount = obj.optLong("fileCount", 0L),
                    message = obj.optString("message", "Verified"),
                )
            }
        }
    }

    suspend fun removeAccountCredentials(baseUrl: String, accountId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = validateHttpsUrl(baseUrl)
                val token = requireIdToken()
                val req = Request.Builder()
                    .url("$url/api/accounts/$accountId")
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
                okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error(parseError(resp.body?.string().orEmpty(), resp.code))
                }
            }
        }

    suspend fun checkProviderStatus(baseUrl: String): Result<List<ProviderHealthResponse>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = validateHttpsUrl(baseUrl)
                val token = requireIdToken()
                val req = Request.Builder()
                    .url("$url/api/providers/status")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                okHttp.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(parseError(bodyStr, resp.code))
                    val arr = JSONObject(bodyStr).optJSONArray("providers") ?: return@use emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            add(
                                ProviderHealthResponse(
                                    providerId = obj.optString("providerId"),
                                    status = obj.optString("status", "UNAVAILABLE"),
                                    verified = obj.optBoolean("verified", false),
                                    verifiedCapacityBytes = obj.optLong("verifiedCapacityBytes", 0L),
                                    usedBytes = obj.optLong("usedBytes", 0L),
                                    fileCount = obj.optLong("fileCount", 0L),
                                    message = obj.optString("message"),
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun listAccountFiles(baseUrl: String, accountId: String): Result<List<RemoteFileEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = validateHttpsUrl(baseUrl)
                val token = requireIdToken()
                val req = Request.Builder()
                    .url("$url/api/accounts/$accountId/files")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                okHttp.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(parseError(body, resp.code))
                    val arr = JSONObject(body).optJSONArray("files") ?: return@use emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            add(
                                RemoteFileEntry(
                                    providerFileId = o.optString("providerFileId"),
                                    providerFilePath = o.optString("providerFilePath"),
                                    name = o.optString("name"),
                                    mimeType = o.optString("mimeType", "application/octet-stream"),
                                    sizeBytes = o.optLong("sizeBytes", 0L),
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun uploadOriginalFile(
        baseUrl: String,
        file: File,
        fileName: String,
        mimeType: String,
        folderPath: String,
        accountId: String,
        onProgress: (Long) -> Unit,
    ): Result<RemoteUploadResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val url = validateHttpsUrl(baseUrl)
            val token = requireIdToken()
            val progressBody = object : RequestBody() {
                override fun contentType() = mimeType.toMediaTypeOrNull()
                override fun contentLength() = file.length()
                override fun writeTo(sink: BufferedSink) {
                    val buffer = ByteArray(64 * 1024)
                    var totalSent = 0L
                    FileInputStream(file).use { input ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            sink.write(buffer, 0, read)
                            totalSent += read
                            onProgress(totalSent)
                        }
                    }
                }
            }
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, progressBody)
                .addFormDataPart("fileName", fileName)
                .addFormDataPart("folder", folderPath)
                .addFormDataPart("accountId", accountId)
                .build()
            val req = Request.Builder()
                .url("$url/api/files/upload")
                .header("Authorization", "Bearer $token")
                .post(multipart)
                .build()
            okHttp.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(bodyStr, resp.code))
                val adapter = moshi.adapter(RemoteUploadResponse::class.java)
                adapter.fromJson(bodyStr) ?: error("Invalid upload response from backend")
            }
        }
    }

    suspend fun copyFileAcrossAccounts(
        baseUrl: String,
        sourceAccountId: String,
        targetAccountId: String,
        sourceFileId: String,
        fileName: String,
        folderPath: String,
    ): Result<RemoteUploadResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val url = validateHttpsUrl(baseUrl)
            val token = requireIdToken()
            val payload = JSONObject()
                .put("sourceAccountId", sourceAccountId)
                .put("targetAccountId", targetAccountId)
                .put("sourceFileId", sourceFileId)
                .put("fileName", fileName)
                .put("folder", folderPath)
                .toString()
                .toRequestBody("application/json".toMediaTypeOrNull())
            val req = Request.Builder()
                .url("$url/api/files/copy")
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()
            okHttp.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(bodyStr, resp.code))
                val adapter = moshi.adapter(RemoteUploadResponse::class.java)
                adapter.fromJson(bodyStr) ?: error("Invalid copy response")
            }
        }
    }

    suspend fun deleteRemoteFile(baseUrl: String, accountId: String, providerFileId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = validateHttpsUrl(baseUrl)
                val token = requireIdToken()
                val req = Request.Builder()
                    .url("$url/api/files/$providerFileId?accountId=$accountId")
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
                okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error(parseError(resp.body?.string().orEmpty(), resp.code))
                }
            }
        }

    suspend fun renameRemoteFile(baseUrl: String, accountId: String, providerFileId: String, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = validateHttpsUrl(baseUrl)
                val token = requireIdToken()
                val payload = JSONObject().put("name", newName).put("accountId", accountId).toString()
                    .toRequestBody("application/json".toMediaTypeOrNull())
                val req = Request.Builder()
                    .url("$url/api/files/$providerFileId")
                    .header("Authorization", "Bearer $token")
                    .patch(payload)
                    .build()
                okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error(parseError(resp.body?.string().orEmpty(), resp.code))
                }
            }
        }

    suspend fun getSignedDownloadUrl(baseUrl: String, accountId: String, providerFileId: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = validateHttpsUrl(baseUrl)
                val token = requireIdToken()
                val payload = JSONObject().put("accountId", accountId).put("expiresInSeconds", 300).toString()
                    .toRequestBody("application/json".toMediaTypeOrNull())
                val req = Request.Builder()
                    .url("$url/api/files/$providerFileId/signed-url")
                    .header("Authorization", "Bearer $token")
                    .post(payload)
                    .build()
                okHttp.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error(parseError(bodyStr, resp.code))
                    JSONObject(bodyStr).optString("signedUrl").ifBlank { error("Missing signedUrl") }
                }
            }
        }

    private fun parseError(body: String, code: Int): String {
        val msg = runCatching { JSONObject(body).optString("error") }.getOrNull()
        return msg?.takeIf { it.isNotBlank() } ?: "Backend returned HTTP $code"
    }
}
