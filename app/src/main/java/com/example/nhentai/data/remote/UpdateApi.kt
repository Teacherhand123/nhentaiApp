package com.example.nhentai.data.remote

import com.example.nhentai.data.remote.dto.GitHubReleaseDto
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path

/**
 * The single GitHub endpoint that answers "is there a newer release?".
 *
 * A separate interface from [NhentaiApi] because it is a different service on a
 * different host, with its own base URL, its own rate limiting and its own auth
 * rules. Folding it into the nhentai interface would put two unrelated hosts
 * behind one Retrofit instance, and the per-route budget table in
 * `RateLimitRegistry` would then describe traffic it cannot see.
 *
 * Not rate-limited locally: the request only happens when the user taps "check
 * for updates", which is by definition a hand-driven action. GitHub allows 60
 * unauthenticated calls an hour per IP, far above what a tap can produce.
 */
interface UpdateApi {

    /**
     * The latest published release.
     *
     * `Accept` pins the API version. GitHub's default is v3 today, but they ask
     * clients to state it so a future default change cannot alter the payload
     * shape underneath a build that has already shipped.
     */
    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun getLatestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("Accept") accept: String = API_VERSION,
    ): GitHubReleaseDto

    companion object {
        const val API_VERSION = "application/vnd.github+json"

        /**
         * Base URL for this service.
         *
         * The trailing slash is required by Retrofit; the path above is relative
         * to it.
         */
        const val BASE_URL = "https://api.github.com/"

        /** Repository the update check reads from. */
        const val REPO_OWNER = "Teacherhand123"
        const val REPO_NAME = "nhentaiApp"
    }
}
