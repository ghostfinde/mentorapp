package com.mticon.mentorapp.utils

import com.mticon.mentorapp.BuildConfig

object AppConfig {
    /** Tracks the build type automatically — never hand-edit this before a release. */
    val DEBUG = BuildConfig.DEBUG

    const val API_BASE_URL = com.mticon.mentorapp.api.ApiConfig.BASE_URL

    /** Offline licence bypass. Debug builds only, enforced by the build type. */
    val ALLOW_LOCAL_VALIDATION = DEBUG
}