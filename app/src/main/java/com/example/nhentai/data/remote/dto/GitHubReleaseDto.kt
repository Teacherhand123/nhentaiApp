package com.example.nhentai.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The subset of GitHub's `GET /repos/{owner}/{repo}/releases/latest` this app uses.
 *
 * Only the fields below are declared; `Json` is configured with
 * `ignoreUnknownKeys`, so the dozens of others the API returns are dropped.
 */
@Serializable
data class GitHubReleaseDto(
    /** Release tag, conventionally `v1.2.0`. */
    @SerialName("tag_name") val tagName: String,
    /** Release title, often the same as the tag. */
    val name: String? = null,
    /** Markdown release notes. Shown as-is; this app does not render markdown. */
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    /** Marked true by the publisher for prereleases; those are ignored. */
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList(),
)

/** One downloadable file attached to a release. */
@Serializable
data class GitHubAssetDto(
    val name: String,
    /** Direct download URL, on `objects.githubusercontent.com`. */
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    /** Size in bytes, used to show progress and to refuse an obviously wrong file. */
    val size: Long = 0,
    @SerialName("content_type") val contentType: String? = null,
)
