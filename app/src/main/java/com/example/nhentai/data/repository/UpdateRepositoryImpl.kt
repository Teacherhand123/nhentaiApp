package com.example.nhentai.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.nhentai.BuildConfig
import com.example.nhentai.data.local.update.UpdatePackageStore
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.data.remote.UpdateApi
import com.example.nhentai.data.remote.apiCall
import com.example.nhentai.domain.model.UpdateInfo
import com.example.nhentai.domain.model.isUpdateAvailable
import com.example.nhentai.domain.repository.InstallProgress
import com.example.nhentai.domain.repository.UpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default [UpdateRepository].
 *
 * Reads the latest release from GitHub and installs its APK through the system
 * installer. Nothing here runs unprompted -- the check happens on a tap, the
 * download on a second one.
 */
@Singleton
class UpdateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: UpdateApi,
    private val packageStore: UpdatePackageStore,
    /**
     * The app's own client, so the download inherits the proxy configuration.
     *
     * This matters more than it looks: release assets are served from
     * `objects.githubusercontent.com`, a different host from both the API and the
     * image CDN. On a device that reaches the internet through a proxy, a client
     * built without those settings times out on the download while the API call
     * succeeds.
     */
    private val httpClient: OkHttpClient,
) : UpdateRepository {

    override val currentVersionName: String = BuildConfig.VERSION_NAME

    override suspend fun checkForUpdate(): Result<UpdateInfo?> = apiCall {
        api.getLatestRelease(
            owner = UpdateApi.REPO_OWNER,
            repo = UpdateApi.REPO_NAME,
        )
    }.mapCatching { release ->
        // A draft or a prerelease is not something to push at users: the first is
        // unpublished by definition, the second is the publisher saying "not
        // ready". GitHub's `/latest` already excludes both, but the flag is
        // checked so a future endpoint change cannot silently start offering them.
        if (release.draft || release.prerelease) return@mapCatching null

        val tag = release.tagName
        if (!isUpdateAvailable(current = currentVersionName, remote = tag)) {
            return@mapCatching null
        }

        val apk = release.assets.firstOrNull { asset ->
            asset.name.endsWith(".apk", ignoreCase = true)
        } ?: run {
            // A release announcing a new version but attaching nothing to install.
            // Treated as "no update" rather than as an error: there is genuinely
            // nothing the user could do about it.
            Log.w(TAG, "release $tag has no apk asset; ignoring")
            return@mapCatching null
        }

        UpdateInfo(
            versionName = tag.trim().removePrefix("v").removePrefix("V"),
            downloadUrl = apk.browserDownloadUrl,
            sizeBytes = apk.size,
            notes = release.body.orEmpty(),
        )
    }

    override fun downloadAndInstall(update: UpdateInfo): Flow<InstallProgress> = flow {
        val target = packageStore.packageFile(update.versionName)
        val partial = packageStore.partialFile(update.versionName)
        packageStore.ensureDirectory()

        try {
            download(update, partial) { fraction -> emit(InstallProgress.Downloading(fraction)) }

            // Renamed only once complete, so a package that exists is a package
            // that is whole. The installer reads this file; a truncated one would
            // fail with a parse error rather than something the user can act on.
            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }

            emit(install(target))
        } catch (e: Throwable) {
            // Includes cancellation. Either way the partial file is useless.
            runCatching { partial.delete() }
            throw e
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Streams [update] to [destination], reporting progress.
     *
     * Progress comes from the `Content-Length` the response carries, which GitHub
     * sets for release assets. When it is absent -- a chunked response -- nothing
     * is emitted and the screen shows an indeterminate spinner instead of a bar
     * that never moves.
     */
    private suspend fun download(
        update: UpdateInfo,
        destination: File,
        onProgress: suspend (Float) -> Unit,
    ) {
        val request = Request.Builder().url(update.downloadUrl).build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ApiException.Server(response.code, "APK download failed (${response.code})")
            }

            val body = response.body
            val total = body.contentLength().takeIf { it > 0 } ?: update.sizeBytes
            val buffer = ByteArray(BUFFER_BYTES)

            body.byteStream().use { input ->
                destination.outputStream().use { output ->
                    var copied = 0L
                    var lastReported = -1f

                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read

                        if (total > 0) {
                            val fraction = (copied.toFloat() / total).coerceIn(0f, 1f)
                            // Reported in whole percent so a fast download does
                            // not emit hundreds of states the UI cannot draw.
                            if (fraction - lastReported >= PROGRESS_STEP || fraction >= 1f) {
                                lastReported = fraction
                                onProgress(fraction)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Starts the system installer for [apk].
     *
     * # Why the permission is checked first
     *
     * Since Android 8 an app cannot install a package without the user granting
     * "install unknown apps" to it. `ACTION_VIEW` with an APK URI fails silently
     * in that state -- no dialog, no error -- so the check happens here and the
     * caller is told to prompt for it.
     */
    private suspend fun install(apk: File): InstallProgress = withContext(Dispatchers.Main) {
        if (!canInstallPackages()) return@withContext InstallProgress.NeedsInstallPermission

        val uri: Uri = packageStore.contentUriFor(apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            // The installer runs in another process and could not otherwise read a
            // file this app owns.
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        runCatching { context.startActivity(intent) }.fold(
            onSuccess = { InstallProgress.InstallerLaunched },
            onFailure = { error ->
                // No installer on the device, or the URI was rejected. Reporting
                // the permission case is the only actionable answer, and the file
                // is already on disk so retrying costs nothing.
                Log.w(TAG, "could not launch installer", error)
                InstallProgress.NeedsInstallPermission
            },
        )
    }

    /**
     * True when this app is allowed to hand a package to the installer.
     *
     * No version guard: the per-source toggle arrived in Android 8, which is this
     * app's `minSdk`, so the check is always meaningful.
     */
    private fun canInstallPackages(): Boolean =
        context.packageManager.canRequestPackageInstalls()

    override suspend fun clearDownloadedInstaller() = packageStore.clear()

    private companion object {
        const val TAG = "UpdateRepository"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        /** 64 KiB: large enough that the progress callback is not the bottleneck. */
        const val BUFFER_BYTES = 64 * 1024

        /** Smallest change in fraction worth emitting, i.e. one percent. */
        const val PROGRESS_STEP = 0.01f
    }
}
