package com.mticon.mentorapp.tenant

import android.content.Context
import android.util.Log
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.api.ApiConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Loads the mentor's config, caches it, and serves it offline.
 *
 * The cached JSON is the source of truth between launches: the app always
 * starts from it instantly and refreshes in the background. A failed refresh
 * keeps the cache, so a student on a train still gets their mentor's app.
 */
object TenantRepository {

    private const val TAG = "TenantRepository"
    private const val PREFS = "mentorapp_tenant"
    private const val KEY_CODE = "mentor_code"
    private const val KEY_JSON = "config_json"
    private const val KEY_FETCHED_AT = "fetched_at"

    /** How old the cache may get before a launch refreshes it. */
    private const val REFRESH_AFTER_MS = 30L * 60 * 1000

    private val _config = MutableStateFlow<TenantConfig?>(null)
    val config: StateFlow<TenantConfig?> = _config.asStateFlow()

    @Volatile
    private var loaded = false

    sealed class Result {
        data class Success(val config: TenantConfig) : Result()
        data class InvalidCode(val message: String) : Result()
        data class Offline(val message: String) : Result()
        data class Failure(val message: String) : Result()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The mentor code the student joined with, or null before onboarding. */
    fun mentorCode(context: Context): String? =
        prefs(context).getString(KEY_CODE, null)?.takeIf { it.isNotBlank() }

    fun hasMentor(context: Context): Boolean = mentorCode(context) != null && current(context) != null

    /** The cached config (parsed once, then served from memory). */
    fun current(context: Context): TenantConfig? {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val json = prefs(context).getString(KEY_JSON, null)
                    _config.value = json?.let {
                        runCatching { TenantConfig.fromJson(JSONObject(it)) }
                            .onFailure { e -> Log.w(TAG, "Cached config unreadable: ${e.message}") }
                            .getOrNull()
                    }
                    loaded = true
                }
            }
        }
        return _config.value
    }

    /** Fetches config for [code]. On success it becomes the active mentor. */
    suspend fun join(context: Context, code: String): Result {
        val clean = normalise(code)
        if (clean.length < 3) return Result.InvalidCode("Enter the code your mentor gave you.")
        return try {
            val json = ApiClient.get(context, ApiConfig.TENANT_CONFIG, mapOf("code" to clean))
            val cfg = TenantConfig.fromJson(json)
            save(context, clean, json)
            Result.Success(cfg)
        } catch (e: ApiClient.ApiException) {
            if (e.code == "INVALID_CODE" || e.code == "MENTOR_INACTIVE" || e.httpStatus == 404) {
                Result.InvalidCode(e.message ?: "That mentor code was not found.")
            } else {
                Result.Failure(e.message ?: "Could not load your mentor's app.")
            }
        } catch (e: ApiClient.UnreachableException) {
            Result.Offline(e.message ?: "You're offline.")
        }
    }

    /**
     * Refreshes the current mentor's config if the cache is stale (or [force]).
     * Never clears the cache on failure.
     */
    suspend fun refresh(context: Context, force: Boolean = false): TenantConfig? {
        val code = mentorCode(context) ?: return null
        val age = System.currentTimeMillis() - prefs(context).getLong(KEY_FETCHED_AT, 0L)
        if (!force && age < REFRESH_AFTER_MS && current(context) != null) return current(context)
        return try {
            val json = ApiClient.get(context, ApiConfig.TENANT_CONFIG, mapOf("code" to code))
            save(context, code, json)
            _config.value
        } catch (e: ApiClient.ApiException) {
            Log.w(TAG, "Refresh rejected: ${e.code} ${e.message}")
            if (e.code == "INVALID_CODE" || e.code == "MENTOR_INACTIVE") {
                // The mentor was removed or deactivated: keep the cache so the
                // app still opens, but the next launch will ask for a new code.
                prefs(context).edit().putBoolean("mentor_revoked", true).apply()
            }
            current(context)
        } catch (e: Exception) {
            Log.w(TAG, "Refresh failed, using cache: ${e.message}")
            current(context)
        }
    }

    fun isRevoked(context: Context): Boolean = prefs(context).getBoolean("mentor_revoked", false)

    /** "Change mentor": forget the mentor so the next launch asks for a code. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        _config.value = null
        loaded = true
        ThemeManager.invalidate()
    }

    private fun save(context: Context, code: String, json: JSONObject) {
        val cfg = TenantConfig.fromJson(json)
        prefs(context).edit()
            .putString(KEY_CODE, code)
            .putString(KEY_JSON, json.toString())
            .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
            .putBoolean("mentor_revoked", false)
            .apply()
        _config.value = cfg
        loaded = true
        ThemeManager.invalidate()
    }

    /** Codes arrive pasted from WhatsApp: strip spaces and dashes, uppercase. */
    fun normalise(code: String): String = code.uppercase().filter { it.isLetterOrDigit() }
}
