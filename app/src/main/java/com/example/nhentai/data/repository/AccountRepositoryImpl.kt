package com.example.nhentai.data.repository

import com.example.nhentai.data.remote.NhentaiApi
import com.example.nhentai.data.remote.apiCall
import com.example.nhentai.domain.model.CurrentUser
import com.example.nhentai.domain.repository.AccountRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default [AccountRepository], backed by `GET /api/v2/user`.
 *
 * Nothing is persisted: when the build's API key changes, the next launch
 * re-validates and the state follows. That is enough while authentication is
 * build-time rather than user-supplied.
 */
@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val api: NhentaiApi,
) : AccountRepository {

    private val _currentUser = MutableStateFlow<CurrentUser?>(null)
    override val currentUser: StateFlow<CurrentUser?> = _currentUser.asStateFlow()

    private val _checked = MutableStateFlow(false)
    override val checked: StateFlow<Boolean> = _checked.asStateFlow()

    override suspend fun refresh(): Result<CurrentUser> =
        apiCall { api.getCurrentUser() }
            .map { dto ->
                CurrentUser(
                    id = dto.id,
                    username = dto.username,
                    slug = dto.slug,
                    avatarUrl = dto.avatarUrl,
                )
            }
            .onSuccess { user -> _currentUser.value = user }
            .onFailure { _currentUser.value = null }
            .also { _checked.value = true }
}
