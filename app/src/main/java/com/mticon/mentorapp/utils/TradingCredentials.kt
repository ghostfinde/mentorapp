package com.mticon.mentorapp.utils

/**
 * Data class to hold trading credentials for MT4 and MT5 platforms
 */
data class TradingCredentials(
    val credentialId: String,   // Unique identifier for this credential set
    val platformType: String,   // "MT4" or "MT5"
    val server: String,         // URL (fixed for MT4, user-specified for MT5)
    val accountId: String,      // Account/Login ID
    val password: String,       // Account password
    val username: String = "",  // Optional for MT5, empty for MT4
    val serverName: String = "", // Server name for MT4 (e.g., "MetaQuotes-Demo"), empty for MT5
    val savedAt: Long = System.currentTimeMillis()
) {
    /**
     * Returns a display name for the credential
     */
    fun getDisplayName(): String {
        return if (platformType == "MT4" && serverName.isNotBlank()) {
            "$platformType - $serverName (${accountId})"
        } else {
            "$platformType - ${server} (${accountId})"
        }
    }

    /**
     * Returns true if this is an MT4 credential
     */
    fun isMT4(): Boolean = platformType == "MT4"

    /**
     * Returns true if this is an MT5 credential
     */
    fun isMT5(): Boolean = platformType == "MT5"

    /**
     * Returns the effective server URL to use for connections
     */
    fun getEffectiveServer(): String {
        return if (isMT4()) {
            "https://metatraderweb.app/trade" // MT4 default URL
        } else {
            server
        }
    }

    /**
     * Returns a masked password for display purposes
     */
    fun getMaskedPassword(): String {
        return if (password.length <= 4) {
            "*".repeat(password.length)
        } else {
            password.take(2) + "*".repeat(password.length - 4) + password.takeLast(2)
        }
    }

    /**
     * Returns a masked account ID for display purposes (shows first 2 and last 2 digits)
     */
    fun getMaskedAccountId(): String {
        return if (accountId.length <= 4) {
            "*".repeat(accountId.length)
        } else {
            accountId.take(2) + "*".repeat(accountId.length - 4) + accountId.takeLast(2)
        }
    }

    /**
     * Validates if the credentials have all required fields
     */
    fun isValid(): Boolean {
        return when {
            credentialId.isBlank() -> false
            platformType.isBlank() -> false
            accountId.isBlank() -> false
            password.isBlank() -> false
            isMT4() && serverName.isBlank() -> false
            isMT5() && server.isBlank() -> false
            else -> true
        }
    }

    /**
     * Returns a summary string for logging purposes (without sensitive data)
     */
    fun getLogSummary(): String {
        return "TradingCredentials(id=${credentialId}, platform=${platformType}, " +
                "accountId=${getMaskedAccountId()}, " +
                "${if (isMT4()) "serverName=${serverName}" else "server=${server}"}, " +
                "savedAt=${savedAt})"
    }

    /**
     * Creates a copy with updated password
     */
    fun withPassword(newPassword: String): TradingCredentials {
        return copy(password = newPassword)
    }

    /**
     * Creates a copy with updated server (for MT5)
     */
    fun withServer(newServer: String): TradingCredentials {
        return copy(server = newServer)
    }

    /**
     * Creates a copy with updated server name (for MT4)
     */
    fun withServerName(newServerName: String): TradingCredentials {
        return copy(serverName = newServerName)
    }

    /**
     * Returns the primary identifier for the server (serverName for MT4, server for MT5)
     */
    fun getPrimaryServerIdentifier(): String {
        return if (isMT4()) serverName else server
    }

    companion object {
        const val PLATFORM_MT4 = "MT4"
        const val PLATFORM_MT5 = "MT5"
        const val MT4_DEFAULT_URL = "https://metatraderweb.app/trade"

        /**
         * Creates a new MT4 credential
         */
        fun createMT4(
            credentialId: String,
            serverName: String,
            accountId: String,
            password: String
        ): TradingCredentials {
            return TradingCredentials(
                credentialId = credentialId,
                platformType = PLATFORM_MT4,
                server = MT4_DEFAULT_URL,
                accountId = accountId,
                password = password,
                serverName = serverName
            )
        }

        /**
         * Creates a new MT5 credential
         */
        fun createMT5(
            credentialId: String,
            server: String,
            accountId: String,
            password: String,
            username: String = ""
        ): TradingCredentials {
            return TradingCredentials(
                credentialId = credentialId,
                platformType = PLATFORM_MT5,
                server = server,
                accountId = accountId,
                password = password,
                username = username
            )
        }
    }
}