package com.example.nhentai.ui.feature.detail

import androidx.lifecycle.SavedStateHandle
import com.example.nhentai.data.local.download.DownloadMetaStore
import com.example.nhentai.data.local.download.DownloadPaths
import com.example.nhentai.data.preferences.ReadingProgressStore
import com.example.nhentai.domain.model.AuthSession
import com.example.nhentai.domain.model.AuthState
import com.example.nhentai.domain.model.ApiKeyInfo
import com.example.nhentai.domain.model.CurrentUser
import com.example.nhentai.domain.model.NewApiKey
import com.example.nhentai.domain.repository.AuthRepository
import com.example.nhentai.testutil.FailingDownloadRepository
import com.example.nhentai.testutil.FailingGalleryRepository
import com.example.nhentai.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The sign-in state the detail screen acts on.
 *
 * # Why this exists
 *
 * The screen used to read its sign-in state from a second repository
 * (`AccountRepository`) that was populated once at startup and never updated
 * afterwards. That produced two answers to one question: the user had signed in,
 * the settings screen agreed, and this screen still refused the favourite button
 * with "please sign in".
 *
 * So these tests assert the property that was actually broken -- the state follows
 * every transition, not only the one that was true when the screen opened.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModelSignInTest {

    @get:Rule
    val dispatcherRule = MainDispatcherRule()

    /** Only [authState] is meaningful; the rest of the interface is never called. */
    private class FakeAuthRepository(initial: AuthState) : AuthRepository {
        private val state = MutableStateFlow(initial)
        override val authState: StateFlow<AuthState> = state

        fun emit(newState: AuthState) {
            state.value = newState
        }

        private fun notStubbed(): Nothing = throw NotImplementedError("not stubbed")

        override suspend fun restoreSession(): Result<Unit> = Result.success(Unit)
        override suspend fun getCaptchaSiteKey(): Result<String> = notStubbed()
        override suspend fun signIn(username: String, password: String, captchaToken: String): Result<CurrentUser> =
            notStubbed()

        override suspend fun register(
            username: String,
            email: String,
            password: String,
            captchaToken: String,
        ): Result<CurrentUser> = notStubbed()

        override suspend fun signOut(): Result<Unit> = Result.success(Unit)
        override suspend fun signOutEverywhere(): Result<Unit> = Result.success(Unit)
        override suspend fun getSessions(): Result<List<AuthSession>> = notStubbed()
        override suspend fun revokeSession(sessionId: String): Result<Unit> = Result.success(Unit)
        override suspend fun getApiKeys(): Result<List<ApiKeyInfo>> = notStubbed()
        override suspend fun createApiKey(name: String): Result<NewApiKey> = notStubbed()
        override suspend fun revokeApiKey(keyId: String): Result<Unit> = Result.success(Unit)
    }

    private fun viewModel(authState: AuthState): Pair<DetailViewModel, FakeAuthRepository> {
        val auth = FakeAuthRepository(authState)

        // The three concrete collaborators are only reachable from the offline
        // branch of `load()`, which this screen does not take. They are mocked
        // rather than constructed because each needs a real `Context`.
        val metaStore = mockk<DownloadMetaStore>().apply {
            coEvery { read(any()) } returns null
        }
        val paths = mockk<DownloadPaths>(relaxed = true)
        val progress = mockk<ReadingProgressStore>().apply {
            every { all } returns flowOf(emptyMap())
        }

        val viewModel = DetailViewModel(
            galleryRepository = FailingGalleryRepository(),
            authRepository = auth,
            downloadRepository = FailingDownloadRepository(),
            downloadMetaStore = metaStore,
            downloadPaths = paths,
            readingProgress = progress,
            savedStateHandle = SavedStateHandle(
                mapOf(DetailViewModel.ARG_GALLERY_ID to GALLERY_ID),
            ),
        )
        return viewModel to auth
    }

    @Test
    fun `signed in at construction is reported as signed in`() = runTest {
        val (viewModel, _) = viewModel(AuthState.SignedIn(USER))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSignedIn)
    }

    @Test
    fun `signed out at construction is reported as signed out`() = runTest {
        val (viewModel, _) = viewModel(AuthState.SignedOut)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSignedIn)
    }

    @Test
    fun `signing in while the screen is open is picked up`() = runTest {
        // The case the old implementation got wrong: the screen opened before the
        // sign-in and never re-read the answer.
        val (viewModel, auth) = viewModel(AuthState.SignedOut)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSignedIn)

        auth.emit(AuthState.SignedIn(USER))
        advanceUntilIdle()

        assertTrue(
            "the favourite button would still have demanded a sign-in",
            viewModel.uiState.value.isSignedIn,
        )
    }

    @Test
    fun `signing out while the screen is open is picked up`() = runTest {
        val (viewModel, auth) = viewModel(AuthState.SignedIn(USER))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSignedIn)

        auth.emit(AuthState.SignedOut)
        advanceUntilIdle()

        assertFalse(
            "a dead credential was still being offered to the button",
            viewModel.uiState.value.isSignedIn,
        )
    }

    @Test
    fun `a session expiring while the screen is open is picked up`() = runTest {
        // `Expired` is distinct from `SignedOut` so the UI can say "your session
        // ended", but both mean write actions cannot be attempted.
        val (viewModel, auth) = viewModel(AuthState.SignedIn(USER))
        advanceUntilIdle()

        auth.emit(AuthState.Expired)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSignedIn)
    }

    @Test
    fun `the unknown startup state is not treated as signed in`() = runTest {
        // `Unknown` lasts only until the stored token has been read. Treating it as
        // signed in would offer actions that fail a moment later; treating it as
        // signed out may prompt for a sign-in that is not needed. False is the safe
        // half of that pair, and this test pins the choice so it cannot drift.
        val (viewModel, _) = viewModel(AuthState.Unknown)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSignedIn)
    }

    private companion object {
        const val GALLERY_ID = 1L

        val USER = CurrentUser(
            id = 1L,
            username = "reader",
            slug = "reader",
            avatarUrl = "",
        )
    }
}
