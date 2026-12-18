package com.lokeachess.updater

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What GitHub said about the latest release.
 *
 * A repository with no published release answers HTTP 404, which is a normal state and not
 * a failure: the card says "no release yet" instead of showing an error the user cannot act on.
 */
sealed interface ReleaseLookup {
    data class Found(val release: GitHubRelease) : ReleaseLookup

    data class NoRelease(val message: String) : ReleaseLookup

    data class Failed(val message: String, val fingerprint: String = "github_failed") : ReleaseLookup
}

interface ReleaseClient {
    suspend fun latestRelease(): ReleaseLookup
}

/**
 * Reads `GET /repos/{owner}/{repo}/releases/latest` from the public GitHub API without a token.
 * Rate limits, offline devices, HTTP errors and unreadable bodies each produce a typed
 * [ReleaseLookup.Failed] with a message meant for the card, so the repository never has to
 * interpret an exception.
 */
class GitHubReleaseClient(
    private val config: UpdaterConfig,
    private val opener: (String) -> HttpURLConnection = { url ->
        URL(url).openConnection() as HttpURLConnection
    },
    private val clock: () -> Long = System::currentTimeMillis,
) : ReleaseClient {

    override suspend fun latestRelease(): ReleaseLookup = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = opener(config.latestReleaseApiUrl).apply {
                requestMethod = "GET"
                connectTimeout = config.connectTimeoutMillis
                readTimeout = config.readTimeoutMillis
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", config.userAgent)
            }
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    ReleaseLookup.Found(parseRelease(body))
                }

                HttpURLConnection.HTTP_NOT_FOUND -> ReleaseLookup.NoRelease(
                    message = "No release has been published on GitHub yet.",
                )

                HttpURLConnection.HTTP_FORBIDDEN, HTTP_TOO_MANY_REQUESTS -> ReleaseLookup.Failed(
                    message = rateLimitMessage(resetAtMillis(connection)),
                    fingerprint = "github_rate_limit",
                )

                else -> ReleaseLookup.Failed(
                    message = "GitHub returned HTTP $code. Please try again later.",
                    fingerprint = "github_http_$code",
                )
            }
        } catch (error: IOException) {
            ReleaseLookup.Failed(
                message = "Could not reach GitHub. Check the connection and try again.",
                fingerprint = "github_offline",
            )
        } catch (error: Exception) {
            ReleaseLookup.Failed(
                message = "GitHub sent a response the updater could not read.",
                fingerprint = "github_unreadable",
            )
        } finally {
            connection?.let { open -> runCatching { open.disconnect() } }
        }
    }

    private fun resetAtMillis(connection: HttpURLConnection): Long? {
        connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()?.let { seconds ->
            return seconds * 1000L
        }
        connection.getHeaderField("Retry-After")?.toLongOrNull()?.let { seconds ->
            return clock() + seconds * 1000L
        }
        return null
    }

    companion object {
        private const val HTTP_TOO_MANY_REQUESTS = 429

        fun rateLimitMessage(resetAtMillis: Long?): String {
            val retry = resetAtMillis?.let { millis ->
                " Try again after ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))}."
            } ?: " Try again later."
            return "GitHub is limiting update checks.$retry"
        }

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
