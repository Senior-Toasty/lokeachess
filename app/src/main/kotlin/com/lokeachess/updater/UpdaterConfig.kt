package com.lokeachess.updater

/**
 * The one place that names the public repository and the release assets the updater may
 * install. Checks and downloads are unauthenticated: no token, no secret, no account.
 *
 * The APK asset name is part of the security boundary, not just a label. Only the asset
 * named here is offered, and only a file whose SHA-256 matches that asset's `.sha256`
 * sibling, whose package name is this application and whose signing certificate matches
 * the installed one is ever handed to Android's installer.
 */
data class UpdaterConfig(
    val repoOwner: String,
    val repoName: String,
    val apkAssetName: String = DEFAULT_APK_ASSET,
    val sha256AssetName: String = "$apkAssetName.sha256",
    val fileProviderAuthority: String,
    val userAgent: String = DEFAULT_USER_AGENT,
    val connectTimeoutMillis: Int = 10_000,
    val readTimeoutMillis: Int = 15_000,
) {
    init {
        require(repoOwner.isNotBlank()) { "repoOwner must not be blank" }
        require(repoName.isNotBlank()) { "repoName must not be blank" }
        require(apkAssetName.isNotBlank()) { "apkAssetName must not be blank" }
        require(sha256AssetName.isNotBlank()) { "sha256AssetName must not be blank" }
        require(fileProviderAuthority.isNotBlank()) { "fileProviderAuthority must not be blank" }
    }

    val latestReleaseApiUrl: String
        get() = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"

    val releasesPageUrl: String
        get() = "https://github.com/$repoOwner/$repoName/releases"

    companion object {
        const val APPLICATION_ID = "com.lokeachess.app"
        const val REPO_OWNER = "Senior-Toasty"
        const val REPO_NAME = "lokeachess"
        const val DEFAULT_APK_ASSET = "lokeachess-release.apk"
        const val DEFAULT_USER_AGENT = "Lokeachess-Android"

        /** The configuration this application ships with; tests and pure code use it directly. */
        val Default: UpdaterConfig by lazy { forApplication(APPLICATION_ID) }

        /** The Lokeachess configuration for an installed application id. */
        fun forApplication(applicationId: String): UpdaterConfig = UpdaterConfig(
            repoOwner = REPO_OWNER,
            repoName = REPO_NAME,
            apkAssetName = DEFAULT_APK_ASSET,
            fileProviderAuthority = "$applicationId.fileprovider",
        )
    }
}
