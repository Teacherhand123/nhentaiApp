package com.example.nhentai.di

import com.example.nhentai.domain.repository.AccountRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-time work that must run once per process.
 *
 * Currently: validate the build's API key via `GET /user` so the detail screen
 * knows whether favorite actions are usable. Failure is non-fatal — browsing
 * works anonymously, so a bad key only removes write actions.
 */
@Singleton
class AppStartup @Inject constructor(
    private val accountRepository: AccountRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun initialize() {
        scope.launch {
            if (!accountRepository.checked.value) {
                accountRepository.refresh()
            }
        }
    }
}
