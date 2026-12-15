package com.lokeachess.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface ReleaseClient {
    suspend fun latestRelease(): Result<GitHubRelease>
}

class GitHubReleaseClient(
    private val endpoint: String = "https://api.github.com/repos/Senior-Toasty/lokeachess/releases/latest",
) : ReleaseClient {
    override suspend fun latestRelease(): Result<GitHubRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Lokeachess-Android")
            }
            try {
                val code = connection.responseCode
                if (code == 403 || code == 429) {
                    throw IOException("GitHub rate limit reached")
                }
                if (code !in 200..299) {
                    throw IOException("GitHub returned HTTP $code")
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseRelease(body)
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        fun parseRelease(json: String): GitHubRelease {
            val root = JSONObject(json)
            val assets = root.optJSONArray("assets")
            val parsedAssets = buildList {
                if (assets != null) {
                    for (index in 0 until assets.length()) {
                        val asset = assets.optJSONObject(index) ?: continue
                        val name = asset.optString("name")
                        val url = asset.optString("browser_download_url")
                        if (name.isBlank() || url.isBlank()) continue
                        add(
                            UpdateAsset(
                                name = name,
                                downloadUrl = url,
                                sizeBytes = asset.optLong("size").takeIf { it > 0 },
                            ),
                        )
                    }
                }
            }
            return GitHubRelease(
                tagName = root.optString("tag_name"),
                name = root.optString("name"),
                notes = root.optString("body"),
                htmlUrl = root.optString("html_url"),
                isDraft = root.optBoolean("draft", false),
                isPrerelease = root.optBoolean("prerelease", false),
                assets = parsedAssets,
            )
        }
    }
}
