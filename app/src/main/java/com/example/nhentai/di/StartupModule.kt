package com.example.nhentai.di

import com.example.nhentai.data.repository.AuthRepositoryImpl
import com.example.nhentai.domain.repository.AccountRepository
import com.example.nhentai.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Work that runs once per process, in the background.
 *
 * Nothing here blocks the first frame. The account is restored from storage
 * synchronously-once by [AuthRepository.restoreSession], and everything after
 * that is a background refresh whose result only matters if it contradicts what
 * storage said.
 */
@Singleton
class AppStartup @Inject constructor(
    private val accountRepository: AccountRepository,
    private val authRepository: AuthRepository,
    private val authRepositoryImpl: AuthRepositoryImpl,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun initialize() {
        scope.launch {
            // 1. Render the cached account immediately. No network involved.
            authRepository.restoreSession()

            // 2. Confirm it in the background, without blocking anything.
            //
            //    A 401 here means the stored credential is dead and moves the state
            //    to Expired; a network failure is ignored, because being offline is
            //    not evidence of anything and must not sign the user out.
            authRepositoryImpl.refreshUser()

            // 3. Validate the build's API key, for builds that ship one.
            //    Failure is non-fatal -- browsing works anonymously, so a bad key
            //    only removes write actions.
            if (!accountRepository.checked.value) {
                accountRepository.refresh()
            }
        }
    }
}
