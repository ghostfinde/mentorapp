package com.mticon.mentorapp.store

import android.content.Context
import com.mticon.mentorapp.api.ApiClient
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.utils.CredentialsManager
import com.mticon.mentorapp.utils.LicenseValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Loads an approved one-time licence on its purchase device through the existing validator. */
internal object PurchasedLicenceActivation {
    private val mutex = Mutex()

    suspend fun restore(context: Context, purchaseReference: String? = null): Boolean = mutex.withLock {
        val credentials = CredentialsManager(context)
        val token = credentials.getAuthToken() ?: return@withLock false
        val mentor = TenantRepository.mentorCode(context) ?: return@withLock false
        try {
            val response = ApiClient.get(context, MentorCheckoutActivity.ENDPOINT, mapOf(
                "action" to "licence_activation", "reference" to purchaseReference
            ))
            val activation = response.optJSONObject("activation") ?: return@withLock false
            val key = activation.optString("license_key").takeIf { it.isNotBlank() } ?: return@withLock false
            if (TenantRepository.mentorCode(context) != mentor || credentials.getAuthToken() != token) return@withLock false
            val validator = LicenseValidator(context)
            if (validator.getActiveLicenseKey() == key) return@withLock purchaseReference != null
            // Background refresh should not switch away from a licence the student selected later.
            if (purchaseReference == null && key in validator.getAllLicenses()) return@withLock false
            withContext(Dispatchers.IO) {
                if (!validator.validateLicense(key)) {
                    false
                } else {
                    validator.saveLicense(key)
                    true
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}
