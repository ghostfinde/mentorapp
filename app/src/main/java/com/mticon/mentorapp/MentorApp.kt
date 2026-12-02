package com.mticon.mentorapp

import android.app.Application
import android.util.Log
import com.mticon.mentorapp.api.ApiService
import com.mticon.mentorapp.messages.MessageCheckWorker
import com.mticon.mentorapp.messages.MessagesApi
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.ThemeHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * MentorApp host application. One APK, branded per mentor at runtime.
 */
class MentorApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        // Device id + Retrofit base for the legacy API surface.
        runCatching { ApiService.create(this) }
            .onFailure { Log.w(TAG, "ApiService init failed: ${it.message}") }
        MessagesApi.init(this)

        // Cached mentor config first, so the very first screen is branded.
        TenantRepository.current(this)
        ThemeHelper.preload(this)
        ThemeManager.register(this)

        if (TenantRepository.mentorCode(this) != null) {
            MessageCheckWorker.schedule(this)
            appScope.launch {
                TenantRepository.refresh(this@MentorApp)
                SubscriptionSync.sync(this@MentorApp)
            }
        }
    }

    companion object {
        private const val TAG = "MentorApp"
    }
}
