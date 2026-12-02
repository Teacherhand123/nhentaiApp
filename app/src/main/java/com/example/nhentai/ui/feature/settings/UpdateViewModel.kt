package com.example.nhentai.ui.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.qualifiers.ApplicationContext
import com.example.nhentai.data.remote.ApiException
import com.example.nhentai.domain.model.UpdateInfo
import com.example.nhentai.domain.repository.InstallProgress
import com.example.nhentai.domain.repository.UpdateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the update row is currently doing. */
sealed interface UpdateState {

    /**
     * Nothing has been checked yet.
     *
     * The initial state, and the one that matters for the requirement that
     * nothing happens until the user asks: no request is made from here.
     */
    data object Idle : UpdateState

    /** A check is in flight. */
    data object Checking : UpdateState

    /** The running build is current. */
    data object UpToDate : UpdateState

    /** A newer release exists and is being offered. */
    data class Available(val update: UpdateInfo) : UpdateState

    /** The offered release is being downloaded. [fraction] is 0f..1f, or null when unknown. */
    data class Downloading(val update: UpdateInfo, val fraction: Float?) : UpdateState

    /**
     * The installer was launched; this app can no longer tell what happened.
     *
     * Terminal until the user checks again: whether they installed or cancelled
     * is not observable, so claiming either would be a guess.
     */
    data object InstallerLaunched : UpdateState

    /**
     * The download completed but the system refuses to install.
     *
     * The user has to grant "install unknown apps" to this app. The state is kept
     * so the screen can offer the settings shortcut and a retry.
     */
    data class NeedsInstallPermission(val update: UpdateInfo) : UpdateState

    /** The check or the download failed. */
    data class Failed(val error: UpdateError) : UpdateState
}

/** Failures, named rather than phrased. */
sealed interface UpdateError {
    data object Network : UpdateError
    data class RateLimited(val retryAfterSeconds: Long?) : UpdateError
    data object Server : UpdateError
    data object Generic : UpdateError
}

/** One-shot outcomes reported as a banner. */
enum class UpdateMessage {
    AlreadyUpToDate,
    DownloadFailed,
    InstallBlocked,
}

/**
 * Backs the update row in the About section.
 *
 * # Why the check is manual
 *
 * Nothing here runs in `init`. The requirement is that a check happens only when
 * the user taps the button, so this view model is inert until [checkForUpdate] is
 * called -- opening Settings costs no network traffic and no GitHub quota.
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updateRepository: UpdateRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val uiState: StateFlow<UpdateState> = _uiState.asStateFlow()

    private val _effects = Channel<UpdateMessage>(Channel.BUFFERED)
    val effects: Flow<UpdateMessage> = _effects.receiveAsFlow()

    /** The version the comparison runs against, shown next to the button. */
    val currentVersion: String = updateRepository.currentVersionName

    /** The running check or download, cancelled when a new one starts. */
    private var job: Job? = null

    /**
     * Asks GitHub for the latest release.
     *
     * Safe to call repeatedly: a new call cancels whatever was in flight, so
     * tapping the button while a download runs replaces it rather than stacking
     * two downloads.
     */
    fun checkForUpdate() {
        job?.cancel()
        _uiState.value = UpdateState.Checking

        job = viewModelScope.launch {
            updateRepository.checkForUpdate().fold(
                onSuccess = { update ->
                    if (update == null) {
                        _uiState.value = UpdateState.UpToDate
                        _effects.send(UpdateMessage.AlreadyUpToDate)
                    } else {
                        _uiState.value = UpdateState.Available(update)
                    }
                },
                onFailure = { error ->
                    _uiState.value = UpdateState.Failed(error.toUpdateError())
                },
            )
        }
    }

    /**
     * Downloads the offered release and starts the installer.
     *
     * The dialog that offers the update is dismissed by the screen before this is
     * called; declining simply does not call it, which is the whole of "don't
     * download if the user says no".
     */
    fun downloadAndInstall() {
        val update = (_uiState.value as? UpdateState.Available)?.update
            ?: (_uiState.value as? UpdateState.NeedsInstallPermission)?.update
            ?: return

        job?.cancel()
        _uiState.value = UpdateState.Downloading(update, fraction = null)

        job = viewModelScope.launch {
            runCatching {
                updateRepository.downloadAndInstall(update).collect { progress ->
                    when (progress) {
                        is InstallProgress.Downloading -> _uiState.value =
                            UpdateState.Downloading(update, progress.fraction)

                        InstallProgress.InstallerLaunched ->
                            _uiState.value = UpdateState.InstallerLaunched

                        InstallProgress.NeedsInstallPermission -> {
                            _uiState.value = UpdateState.NeedsInstallPermission(update)
                            _effects.send(UpdateMessage.InstallBlocked)
                        }
                    }
                }
            }.onFailure { error ->
                // Cancellation is not a failure: it means the user backed out, and
                // the repository has already removed the partial file.
                if (error is CancellationException) throw error

                _uiState.value = UpdateState.Failed(error.toUpdateError())
                _effects.send(UpdateMessage.DownloadFailed)
            }
        }
    }

    /** Abandons a download in progress, leaving the offered update on screen. */
    fun cancelDownload() {
        val update = (_uiState.value as? UpdateState.Downloading)?.update ?: return
        job?.cancel()
        _uiState.value = UpdateState.Available(update)
    }

    /** Dismisses a terminal state back to idle, so the row can be used again. */
    fun reset() {
        job?.cancel()
        _uiState.value = UpdateState.Idle
    }

    /**
     * Opens the per-app "install unknown apps" page.
     *
     * Lives here rather than in the repository because it is a UI action, not a
     * fact about updates: nothing is being fetched or installed, a settings
     * screen is simply being opened.
     *
     * The intent carries this app's package so the page lands on its own toggle
     * rather than on the full list.
     */
    fun openInstallPermissionSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun Throwable.toUpdateError(): UpdateError = when (val e = this) {
        is ApiException.RateLimited -> UpdateError.RateLimited(e.retryAfterSeconds)
        is ApiException.Network -> UpdateError.Network
        is ApiException.Server -> UpdateError.Server
        // GitHub answers 404 when the repository has no published release. That
        // is not something the user can act on, so it reads as generic.
        else -> UpdateError.Generic
    }
}
