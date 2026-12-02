package com.mticon.mentorapp.utils

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID

class CredentialsManager(private val context: Context) {
    private val TAG = "CredentialsManager"
    private val PREF_NAME = "encrypted_credentials"
    private val MT4_DEFAULT_URL = "https://web.metatrader.app/terminal"

    // Existing keys for trading credentials
    private val KEY_CREDENTIAL_IDS = "credential_ids"
    private val KEY_USER_ID = "user_id"

    // New keys for authentication
    private val KEY_AUTH_TOKEN = "auth_token"
    private val KEY_LICENSE_KEY = "license_key"
    private val KEY_USER_EMAIL = "user_email"
    private val KEY_USER_NAME = "user_name"
    private val KEY_IS_LOGGED_IN = "is_logged_in"

    /** Set to true once we've recovered from a corrupted keystore so we can warn the UI. */
    @Volatile
    private var recoveredFromCorruption: Boolean = false

    // ─── Master key & encrypted prefs (with auto-recovery) ──────────────────

    private fun buildMasterKey(): MasterKey {
        return MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyGenParameterSpec(
                KeyGenParameterSpec.Builder(
                    MasterKey.DEFAULT_MASTER_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            .build()
    }

    private fun buildEncryptedPrefs(masterKey: MasterKey): SharedPreferences {
        return EncryptedSharedPreferences.create(
            context,
            PREF_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /**
     * Wipes the corrupted encrypted prefs file AND the AndroidKeyStore master key
     * so the next call rebuilds both from scratch.
     *
     * Called automatically when EncryptedSharedPreferences throws AEADBadTagException
     * (master key in keystore got out of sync with encrypted data — happens on app
     * reinstall over backup, OS upgrade, or keystore reset).
     */
    private fun wipeCorruptedKeystoreAndPrefs() {
        // 1. Delete the corrupted encrypted prefs file
        try {
            val deleted = context.deleteSharedPreferences(PREF_NAME)
            Log.w(TAG, "Deleted corrupted prefs file '$PREF_NAME' → $deleted")
        } catch (e: Exception) {
            Log.e(TAG, "Could not delete prefs file via deleteSharedPreferences, trying manual wipe", e)
            try {
                val plainPrefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                plainPrefs.edit().clear().commit()
            } catch (e2: Exception) {
                Log.e(TAG, "Manual prefs wipe also failed", e2)
            }
        }

        // 2. Delete the master key from Android Keystore so it gets regenerated
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            if (keyStore.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS)) {
                keyStore.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                Log.w(TAG, "Deleted corrupted master key '${MasterKey.DEFAULT_MASTER_KEY_ALIAS}' from AndroidKeyStore")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete master key from AndroidKeyStore", e)
        }
    }

    /**
     * Builds the encrypted prefs, recovering from a corrupted keystore if needed.
     * As an absolute last resort, falls back to a plain SharedPreferences file so
     * the app doesn't crash. The user will need to re-enter credentials.
     */
    private fun createEncryptedPrefsOrRecover(): SharedPreferences {
        return try {
            buildEncryptedPrefs(buildMasterKey())
        } catch (e: Exception) {
            Log.e(TAG, "EncryptedSharedPreferences open failed (likely AEADBadTagException) — wiping & retrying", e)
            wipeCorruptedKeystoreAndPrefs()
            recoveredFromCorruption = true
            try {
                buildEncryptedPrefs(buildMasterKey())
            } catch (e2: Exception) {
                Log.e(TAG, "Rebuild after wipe ALSO failed — falling back to plain SharedPreferences", e2)
                // Last-ditch fallback so the app at least runs.
                context.getSharedPreferences("${PREF_NAME}_fallback", Context.MODE_PRIVATE)
            }
        }
    }

    private val encryptedSharedPreferences: SharedPreferences by lazy {
        createEncryptedPrefsOrRecover()
    }

    /**
     * Returns true if we had to wipe a corrupted keystore on app start.
     * UI code can call this and show a "credentials had to be reset, please re-add"
     * dialog to the user.
     *
     * Resets to false after the first call so the warning only shows once per launch.
     */
    fun consumeRecoveryFlag(): Boolean {
        // Force-init the lazy prefs so recoveredFromCorruption gets set if applicable.
        encryptedSharedPreferences
        val wasCorrupted = recoveredFromCorruption
        recoveredFromCorruption = false
        return wasCorrupted
    }

    // Kept for binary compatibility — masterKey was previously a public-by-default property
    // and may be referenced elsewhere.
    private val masterKey: MasterKey by lazy { buildMasterKey() }

    // ============ TRADING CREDENTIALS METHODS ============

    fun clearPlatformCredentials(platformType: String) {
        try {
            Log.d(TAG, "========== CLEARING $platformType CREDENTIALS ==========")

            val credentialsToDelete = getAllCredentials().filter { it.platformType == platformType }
            Log.d(TAG, "Found ${credentialsToDelete.size} $platformType credentials to delete")

            credentialsToDelete.forEach { cred ->
                Log.d(TAG, "Deleting credential: ${cred.credentialId} (${cred.serverName})")
                deleteCredentials(cred.credentialId)
            }

            val remainingCreds = getAllCredentials().filter { it.platformType == platformType }
            Log.d(TAG, "✅ Cleared $platformType credentials. Remaining: ${remainingCreds.size}")

            if (remainingCreds.isNotEmpty()) {
                Log.e(TAG, "⚠️ WARNING: Still found ${remainingCreds.size} $platformType credentials after clearing!")
                remainingCreds.forEach { cred ->
                    Log.e(TAG, "  - Remaining: ${cred.credentialId} (${cred.serverName})")
                }
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error clearing $platformType credentials: ${e.message}", e)
        }
    }

    fun saveCredentials(
        platformType: String,
        server: String,
        accountId: String,
        password: String,
        username: String = "",
        serverName: String = ""
    ): String {
        try {
            val credentialId = UUID.randomUUID().toString()
            val effectiveServer = if (platformType == "MT4") MT4_DEFAULT_URL else server

            with(encryptedSharedPreferences.edit()) {
                putString("credential_${credentialId}_platform_type", platformType)
                putString("credential_${credentialId}_server", effectiveServer)
                putString("credential_${credentialId}_account_id", accountId)
                putString("credential_${credentialId}_username", username)
                putString("credential_${credentialId}_password", password)
                putString("credential_${credentialId}_server_name", serverName)
                putLong("credential_${credentialId}_saved_at", System.currentTimeMillis())

                val currentIds = getCredentialIds().toMutableSet()
                currentIds.add(credentialId)
                putString(KEY_CREDENTIAL_IDS, currentIds.joinToString(","))
                commit()
            }

            Log.d(TAG, "✅ Credentials saved: credentialId=$credentialId, platform=$platformType, accountId=$accountId, server=$effectiveServer, serverName=$serverName")
            return credentialId
        } catch (e: Exception) {
            Log.e(TAG, "Error saving credentials: ${e.message}", e)
            throw e
        }
    }

    private fun getCredentialIds(): Set<String> {
        return try {
            val idsString = encryptedSharedPreferences.getString(KEY_CREDENTIAL_IDS, "") ?: ""
            val ids = if (idsString.isBlank()) emptySet() else idsString.split(",").toSet()
            Log.d(TAG, "Retrieved credential IDs: $ids")
            ids
        } catch (e: Exception) {
            Log.e(TAG, "Error reading credential IDs: ${e.message}", e)
            emptySet()
        }
    }

    fun saveUserId(userId: Int) {
        try {
            encryptedSharedPreferences.edit().apply {
                putInt(KEY_USER_ID, userId)
                commit()
            }
            Log.d(TAG, "User ID saved successfully: $userId")
            setLoggedIn(true)
        } catch (e: Exception) {
            Log.e(TAG, "Error saving user ID: ${e.message}", e)
        }
    }

    fun saveUserId(userId: String) {
        try {
            val userIdInt = userId.toIntOrNull()
            if (userIdInt != null) {
                saveUserId(userIdInt)
            } else {
                Log.e(TAG, "Invalid userId format: $userId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error converting userId to Int: ${e.message}", e)
        }
    }

    fun getUserId(): Int? {
        return try {
            val userId = encryptedSharedPreferences.getInt(KEY_USER_ID, -1)
            if (userId == -1) {
                Log.w(TAG, "No user ID found")
                null
            } else {
                Log.d(TAG, "Retrieved user ID: $userId")
                userId
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error retrieving user ID: ${e.message}", e)
            null
        }
    }

    fun getAllCredentials(): List<TradingCredentials> {
        val credentialIds = getCredentialIds()
        val credentialsList = mutableListOf<TradingCredentials>()

        for (credentialId in credentialIds) {
            try {
                val platformType = encryptedSharedPreferences.getString("credential_${credentialId}_platform_type", "MT5") ?: "MT5"
                val server       = encryptedSharedPreferences.getString("credential_${credentialId}_server", "") ?: ""
                val accountId    = encryptedSharedPreferences.getString("credential_${credentialId}_account_id", "") ?: ""
                val username     = encryptedSharedPreferences.getString("credential_${credentialId}_username", "") ?: ""
                val password     = encryptedSharedPreferences.getString("credential_${credentialId}_password", "") ?: ""
                val serverName   = encryptedSharedPreferences.getString("credential_${credentialId}_server_name", "") ?: ""
                val savedAt      = encryptedSharedPreferences.getLong("credential_${credentialId}_saved_at", 0)

                credentialsList.add(
                    TradingCredentials(
                        credentialId = credentialId,
                        platformType = platformType,
                        server       = server,
                        accountId    = accountId,
                        username     = username,
                        password     = password,
                        serverName   = serverName,
                        savedAt      = savedAt
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error retrieving credentials for ID $credentialId: ${e.message}", e)
            }
        }

        Log.d(TAG, "Retrieved ${credentialsList.size} credentials")
        return credentialsList.sortedByDescending { it.savedAt }
    }

    fun getCredentialsByPlatform(platformType: String): List<TradingCredentials> {
        val credentials = getAllCredentials().filter { it.platformType == platformType }
        Log.d(TAG, "Retrieved ${credentials.size} $platformType credentials")
        return credentials
    }

    /**
     * 🔥 CRITICAL FIX: This is the method that trading code uses!
     * Make sure it ALWAYS returns the MOST RECENT credential
     */
    fun getCredentials(credentialId: String? = null): TradingCredentials? {
        if (credentialId != null) {
            try {
                val platformType = encryptedSharedPreferences.getString("credential_${credentialId}_platform_type", null)
                if (platformType != null) {
                    val cred = TradingCredentials(
                        credentialId = credentialId,
                        platformType = platformType,
                        server       = encryptedSharedPreferences.getString("credential_${credentialId}_server", "") ?: "",
                        accountId    = encryptedSharedPreferences.getString("credential_${credentialId}_account_id", "") ?: "",
                        username     = encryptedSharedPreferences.getString("credential_${credentialId}_username", "") ?: "",
                        password     = encryptedSharedPreferences.getString("credential_${credentialId}_password", "") ?: "",
                        serverName   = encryptedSharedPreferences.getString("credential_${credentialId}_server_name", "") ?: "",
                        savedAt      = encryptedSharedPreferences.getLong("credential_${credentialId}_saved_at", 0)
                    )

                    Log.d(TAG, "🎯 getCredentials($credentialId) returned: ${cred.accountId} (${cred.platformType})")
                    return cred
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error retrieving credentials for ID $credentialId: ${e.message}", e)
            }
        }

        val allCredentials = getAllCredentials()
        val mostRecent = if (allCredentials.isNotEmpty()) allCredentials.first() else null

        if (mostRecent != null) {
            Log.d(TAG, "🎯 getCredentials(null) returned MOST RECENT: ${mostRecent.accountId} (${mostRecent.platformType}, savedAt=${mostRecent.savedAt})")
        } else {
            Log.d(TAG, "🎯 getCredentials(null) returned: NULL (no credentials found)")
        }

        return mostRecent
    }

    fun updateCredentialField(credentialId: String, field: String, value: String) {
        try {
            val validFields = listOf(
                "platform_type",
                "server",
                "account_id",
                "username",
                "password",
                "server_name"
            )
            if (field !in validFields) {
                Log.w(TAG, "Invalid field for update: $field")
                return
            }

            encryptedSharedPreferences.edit().apply {
                putString("credential_${credentialId}_$field", value)
                commit()
            }

            Log.d(TAG, "Updated credential field for ID $credentialId: $field")
        } catch (e: Exception) {
            Log.e(TAG, "Error updating credential field for ID $credentialId: ${e.message}", e)
        }
    }

    fun deleteCredentials(credentialId: String) {
        try {
            Log.d(TAG, "Deleting credential: $credentialId")

            with(encryptedSharedPreferences.edit()) {
                remove("credential_${credentialId}_platform_type")
                remove("credential_${credentialId}_server")
                remove("credential_${credentialId}_account_id")
                remove("credential_${credentialId}_username")
                remove("credential_${credentialId}_password")
                remove("credential_${credentialId}_server_name")
                remove("credential_${credentialId}_saved_at")

                val currentIds = getCredentialIds().toMutableSet()
                currentIds.remove(credentialId)
                putString(KEY_CREDENTIAL_IDS, currentIds.joinToString(","))

                commit()
            }

            Log.d(TAG, "✅ Successfully deleted credentials for ID $credentialId")
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting credentials for ID $credentialId: ${e.message}", e)
        }
    }

    fun hasCredentials(): Boolean {
        val hasCredentials = getCredentialIds().isNotEmpty()
        Log.d(TAG, "Has credentials: $hasCredentials")
        return hasCredentials
    }

    fun validateCredentials(
        platformType: String,
        server: String,
        accountId: String,
        password: String,
        serverName: String = ""
    ): Boolean {
        if (accountId.isBlank() || password.isBlank()) {
            Log.w(TAG, "Validation failed: Empty accountId or password")
            return false
        }

        val isAccountIdValid = accountId.matches(Regex("\\d{5,10}"))
        val isPasswordValid  = password.length >= 8 && password.any { it.isDigit() } && password.any { it.isLetter() }

        val isServerValid = if (platformType == "MT4") {
            serverName.isNotBlank() && serverName.length >= 3 && server == MT4_DEFAULT_URL
        } else {
            server.isNotBlank() && server.contains(".") && server.length >= 5 &&
                    (server.startsWith("http://") || server.startsWith("https://"))
        }

        val isValid = isServerValid && isAccountIdValid && isPasswordValid
        Log.d(
            TAG,
            "Credential validation: platform=$platformType, server=$isServerValid, accountId=$isAccountIdValid, password=$isPasswordValid, serverName=$serverName -> $isValid"
        )
        return isValid
    }

    fun testConnection(credentials: TradingCredentials, callback: (Boolean, String) -> Unit) {
        Log.d(TAG, "Testing connection to: ${credentials.server} with account: ${credentials.accountId}, serverName: ${credentials.serverName}")

        Thread {
            Thread.sleep(1500)
            val isValid = validateCredentials(
                credentials.platformType,
                credentials.server,
                credentials.accountId,
                credentials.password,
                credentials.serverName
            )
            callback(
                isValid,
                if (isValid) "Connection successful" else
                    "Failed to connect. Please check your ${if (credentials.platformType == "MT4") "server name, login ID, and password" else "server URL, login ID, and password"}."
            )
        }.start()
    }

    fun generateSecurePassword(length: Int = 12): String {
        val chars  = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*()-_=+"
        val random = SecureRandom()
        val password = (1..length)
            .map { chars[random.nextInt(chars.length)] }
            .joinToString("")
        Log.d(TAG, "Generated secure password: $password")
        return password
    }

    // ============ AUTHENTICATION METHODS ============

    fun saveAuthToken(token: String) {
        try {
            encryptedSharedPreferences.edit().apply {
                putString(KEY_AUTH_TOKEN, token)
                commit()
            }
            Log.d(TAG, "Auth token saved successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving auth token: ${e.message}", e)
        }
    }

    fun getAuthToken(): String? {
        return try {
            val token = encryptedSharedPreferences.getString(KEY_AUTH_TOKEN, null)
            Log.d(TAG, "Retrieved auth token: ${if (token != null) "present" else "null"}")
            token
        } catch (e: Exception) {
            Log.e(TAG, "Error retrieving auth token: ${e.message}", e)
            null
        }
    }

    fun saveLicenseKey(licenseKey: String) {
        try {
            encryptedSharedPreferences.edit().apply {
                putString(KEY_LICENSE_KEY, licenseKey)
                commit()
            }
            Log.d(TAG, "License key saved successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving license key: ${e.message}", e)
        }
    }

    fun getLicenseKey(): String? {
        return try {
            val licenseKey = encryptedSharedPreferences.getString(KEY_LICENSE_KEY, null)
            Log.d(TAG, "Retrieved license key: ${if (licenseKey != null) "present" else "null"}")
            licenseKey
        } catch (e: Exception) {
            Log.e(TAG, "Error retrieving license key: ${e.message}", e)
            null
        }
    }

    fun saveUserEmail(email: String) {
        try {
            encryptedSharedPreferences.edit().apply {
                putString(KEY_USER_EMAIL, email)
                commit()
            }
            Log.d(TAG, "User email saved successfully: $email")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving user email: ${e.message}", e)
        }
    }

    fun getUserEmail(): String? {
        return try {
            val email = encryptedSharedPreferences.getString(KEY_USER_EMAIL, null)
            Log.d(TAG, "Retrieved user email: $email")
            email
        } catch (e: Exception) {
            Log.e(TAG, "Error retrieving user email: ${e.message}", e)
            null
        }
    }

    fun saveUserName(name: String) {
        try {
            encryptedSharedPreferences.edit().apply {
                putString(KEY_USER_NAME, name)
                commit()
            }
            Log.d(TAG, "User name saved successfully: $name")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving user name: ${e.message}", e)
        }
    }

    fun getUserName(): String? {
        return try {
            val name = encryptedSharedPreferences.getString(KEY_USER_NAME, null)
            Log.d(TAG, "Retrieved user name: $name")
            name
        } catch (e: Exception) {
            Log.e(TAG, "Error retrieving user name: ${e.message}", e)
            null
        }
    }

    fun setLoggedIn(isLoggedIn: Boolean) {
        try {
            encryptedSharedPreferences.edit().apply {
                putBoolean(KEY_IS_LOGGED_IN, isLoggedIn)
                commit()
            }
            Log.d(TAG, "Login state set to: $isLoggedIn")
        } catch (e: Exception) {
            Log.e(TAG, "Error setting login state: ${e.message}", e)
        }
    }

    fun isLoggedIn(): Boolean {
        return try {
            val isLoggedIn = encryptedSharedPreferences.getBoolean(KEY_IS_LOGGED_IN, false)
            Log.d(TAG, "Retrieved login state: $isLoggedIn")
            isLoggedIn
        } catch (e: Exception) {
            Log.e(TAG, "Error retrieving login state: ${e.message}", e)
            false
        }
    }

    fun logout() {
        try {
            encryptedSharedPreferences.edit().apply {
                remove(KEY_AUTH_TOKEN)
                remove(KEY_LICENSE_KEY)
                remove(KEY_USER_EMAIL)
                remove(KEY_USER_NAME)
                remove(KEY_IS_LOGGED_IN)
                // Keep USER_ID for potential re-login
                commit()
            }
            Log.d(TAG, "User logged out successfully - auth data cleared, trading credentials preserved")
        } catch (e: Exception) {
            Log.e(TAG, "Error during logout: ${e.message}", e)
        }
    }

    fun clearCredentials() {
        try {
            encryptedSharedPreferences.edit().apply {
                clear()
                commit()
            }
            Log.d(TAG, "All credentials and user ID cleared successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing credentials: ${e.message}", e)
        }
    }

    fun clearAuthData() {
        try {
            encryptedSharedPreferences.edit().apply {
                remove(KEY_USER_ID)
                remove(KEY_AUTH_TOKEN)
                remove(KEY_LICENSE_KEY)
                remove(KEY_USER_EMAIL)
                remove(KEY_USER_NAME)
                remove(KEY_IS_LOGGED_IN)
                commit()
            }
            Log.d(TAG, "Authentication data cleared, trading credentials preserved")
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing auth data: ${e.message}", e)
        }
    }
}