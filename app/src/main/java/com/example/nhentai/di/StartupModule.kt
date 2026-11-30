package com.example.nhentai.di

import com.example.nhentai.domain.repository.AccountRepository
import com.example.nhentai.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-time work that must run once per process.
 *
 * Two independent things happen here:
 *
 * 1. Restore the signed-in user, if a token was stored. This runs first because
 *    everything else that talks to the API behaves differently once a user is
 *    present: the interceptor picks their token over the build's API key, and the
 *    rate limiter grants the higher authenticated budgets.
 *
 * 2. Validate the build's API key, for builds that ship one. Failure is
 *    non-fatal — browsing works anonymously, so a bad key only removes write
 *    actions.
 *
 * Both are fire-and-forget on a background scope: the UI observes the resulting
 * `AuthState` and renders a placeholder until it settles, rather than blocking
 * startup on the network.
 */
@Singleton
class AppStartup @Inject constructor(
    private val accountRepository: AccountRepository,
    private val authRepository: AuthRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun initialize() {
        scope.launch {
            // Restoring first matters: without it the API key path would run with
            // an empty token and briefly report the wrong identity.
            authRepository.restoreSession()

            if (!accountRepository.checked.value) {
                accountRepository.refresh()
            }
        }
    }
}
