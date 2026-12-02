package com.mticon.mentorapp.api

import com.google.gson.annotations.SerializedName

/**
 * Response model for app version check
 */
data class VersionResponse(
    @SerializedName("success") val success: Boolean,
    @SerializedName("update_available") val updateAvailable: Boolean = false,
    @SerializedName("latest_version") val latestVersion: String? = null,
    @SerializedName("latest_version_code") val latestVersionCode: Long? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
    @SerializedName("play_store_url") val playStoreUrl: String? = null,
    @SerializedName("release_notes") val releaseNotes: String? = null,
    @SerializedName("is_force_update") val isForceUpdate: Boolean? = false,
    @SerializedName("minimum_version_code") val minimumVersionCode: Long? = null,
    @SerializedName("error") val error: String? = null
)