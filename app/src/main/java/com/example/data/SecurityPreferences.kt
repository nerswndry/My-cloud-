package com.example.data

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.myCloudDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mycloud_security_prefs"
)

data class LocalSecuritySettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val autoLockSeconds: Int = 60,
    val pinHash: String = "",
    val pinSalt: String = "",
    val backendBaseUrl: String = BuildConfig.MYCLOUD_BACKEND_URL,
    val autoUploadEnabled: Boolean = false,
    val wifiOnlyUpload: Boolean = true,
    val preserveOriginalQuality: Boolean = true,
) {
    val hasPinConfigured: Boolean get() = pinHash.isNotBlank() && pinSalt.isNotBlank()
}

object PinSecurityHelper {
    private val secureRandom = SecureRandom()

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun hashSecret(secret: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$salt:$secret".toByteArray(Charsets.UTF_8)
        var hash = digest.digest(input)
        repeat(4096) {
            digest.reset()
            hash = digest.digest(hash + input)
        }
        return hash.joinToString("") { "%02x".format(it) }
    }

    fun verifySecret(secret: String, salt: String, expectedHexHash: String): Boolean {
        if (salt.isBlank() || expectedHexHash.isBlank()) return false
        val actual = hashSecret(secret, salt).toByteArray(Charsets.UTF_8)
        val expected = expectedHexHash.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actual, expected)
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

class SecurityPreferences(context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val BACKEND_BASE_URL = stringPreferencesKey("backend_base_url")
        val AUTO_UPLOAD_ENABLED = booleanPreferencesKey("auto_upload_enabled")
        val WIFI_ONLY_UPLOAD = booleanPreferencesKey("wifi_only_upload")
        val PRESERVE_ORIGINAL_QUALITY = booleanPreferencesKey("preserve_original_quality")
    }

    val settingsFlow: Flow<LocalSecuritySettings> = appContext.myCloudDataStore.data.map { prefs ->
        val rawTheme = prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name
        val mode = ThemeMode.entries.firstOrNull { it.name == rawTheme } ?: ThemeMode.LIGHT
        LocalSecuritySettings(
            themeMode = mode,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            autoLockSeconds = prefs[Keys.AUTO_LOCK_SECONDS] ?: 60,
            pinHash = prefs[Keys.PIN_HASH].orEmpty(),
            pinSalt = prefs[Keys.PIN_SALT].orEmpty(),
            backendBaseUrl = prefs[Keys.BACKEND_BASE_URL]?.ifBlank { BuildConfig.MYCLOUD_BACKEND_URL }
                ?: BuildConfig.MYCLOUD_BACKEND_URL,
            autoUploadEnabled = prefs[Keys.AUTO_UPLOAD_ENABLED] ?: false,
            wifiOnlyUpload = prefs[Keys.WIFI_ONLY_UPLOAD] ?: true,
            preserveOriginalQuality = prefs[Keys.PRESERVE_ORIGINAL_QUALITY] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        appContext.myCloudDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun savePinAndEnableLock(pin: String) {
        val salt = PinSecurityHelper.generateSalt()
        val hash = PinSecurityHelper.hashSecret(pin, salt)
        appContext.myCloudDataStore.edit {
            it[Keys.PIN_SALT] = salt
            it[Keys.PIN_HASH] = hash
            it[Keys.APP_LOCK_ENABLED] = true
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        appContext.myCloudDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setAutoLockSeconds(seconds: Int) {
        appContext.myCloudDataStore.edit { it[Keys.AUTO_LOCK_SECONDS] = seconds.coerceIn(0, 86400) }
    }

    suspend fun setAutoUploadEnabled(enabled: Boolean) {
        appContext.myCloudDataStore.edit { it[Keys.AUTO_UPLOAD_ENABLED] = enabled }
    }

    suspend fun setWifiOnlyUpload(enabled: Boolean) {
        appContext.myCloudDataStore.edit { it[Keys.WIFI_ONLY_UPLOAD] = enabled }
    }

    suspend fun setPreserveOriginalQuality(enabled: Boolean) {
        appContext.myCloudDataStore.edit { it[Keys.PRESERVE_ORIGINAL_QUALITY] = enabled }
    }

    suspend fun clearPin() {
        appContext.myCloudDataStore.edit {
            it[Keys.PIN_SALT] = ""
            it[Keys.PIN_HASH] = ""
            it[Keys.APP_LOCK_ENABLED] = false
            it[Keys.BIOMETRIC_ENABLED] = false
        }
    }

    suspend fun setBackendBaseUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        require(clean.isEmpty() || clean.startsWith("https://")) {
            "Backend URL must use HTTPS for security."
        }
        appContext.myCloudDataStore.edit { it[Keys.BACKEND_BASE_URL] = clean }
    }
}
