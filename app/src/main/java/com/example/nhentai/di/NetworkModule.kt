package com.example.nhentai.di

import android.util.Log
import com.example.nhentai.BuildConfig
import com.example.nhentai.data.local.TokenProvider
import com.example.nhentai.data.remote.NhentaiApi
import com.example.nhentai.data.remote.UpdateApi
import com.example.nhentai.data.remote.interceptor.AuthInterceptor
import com.example.nhentai.data.remote.interceptor.RateLimitInterceptor
import com.example.nhentai.data.remote.interceptor.RateLimitSnapshot
import com.example.nhentai.data.remote.interceptor.RetryBackoffInterceptor
import com.example.nhentai.data.remote.interceptor.TokenRefreshInterceptor
import com.example.nhentai.data.repository.AuthRepositoryImpl
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Named
import javax.inject.Singleton

/**
 * Network layer wiring.
 *
 * Interceptor order matters and is not arbitrary -- see the comments on each
 * `addInterceptor` call.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val TIMEOUT_SECONDS = 30L

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        isLenient = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    @Named("baseUrl")
    fun provideBaseUrl(): String = BuildConfig.BASE_URL

    /** Latest rate-limit state observed from any response; read by the UI layer. */
    @Provides
    @Singleton
    fun provideRateLimitState(): AtomicReference<RateLimitSnapshot?> = AtomicReference(null)

    @Provides
    @Singleton
    fun provideOkHttpClient(
        rateLimitState: AtomicReference<RateLimitSnapshot?>,
        tokenProvider: TokenProvider,
        // Lazy, not direct: the repository needs this client to make its own
        // requests, so injecting it eagerly would form a cycle. Nothing touches
        // the repository until a 401 actually asks for a refresh.
        authRepository: Lazy<AuthRepositoryImpl>,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        // Whether the budgets are the authenticated ones is decided per request
        // rather than once: a user can sign in or out while the app is running.
        val isAuthenticated: () -> Boolean = { tokenProvider.hasToken() }

        return OkHttpClient.Builder()
            // Outermost: attach headers once, before anything can retry. A retry
            // re-runs the inner chain, so without this ordering each attempt would
            // re-derive headers and the retried request would look unauthenticated.
            .addInterceptor(
                AuthInterceptor(
                    userAgent = BuildConfig.USER_AGENT,
                    accessToken = { tokenProvider.current() },
                ),
            )
            // Inside the header interceptor so a retried request still gets its
            // headers.
            //
            // Note this sits *outside* the rate limiter, so its retry does pass
            // through `RateLimitInterceptor` a second time and does spend a second
            // slot. That is deliberate: the two attempts are two requests leaving
            // the device, and pacing them as one would let a token refresh double
            // the rate the server sees. The comment here previously claimed the
            // opposite.
            .addInterceptor(
                TokenRefreshInterceptor(
                    hasUserToken = { tokenProvider.hasToken() },
                    refresh = {
                        // Blocking deliberately: interceptors run off the main
                        // thread and the request cannot proceed until the new
                        // token exists.
                        runBlocking {
                            authRepository.get().refreshTokens().getOrNull()?.accessToken
                        }
                    },
                ),
            )
            // Paces requests so the per-route budgets are respected before the
            // server has to reject anything.
            .addInterceptor(
                RateLimitInterceptor(
                    isAuthenticated = isAuthenticated,
                    onThrottled = { path, waitedMs ->
                        Log.d("RateLimit", "throttled $path for ${waitedMs}ms")
                    },
                    onObserved = { snapshot -> rateLimitState.set(snapshot) },
                ),
            )
            // Innermost of the three: retries the actual network call with
            // backoff, including honouring `Retry-After` on 429.
            .addInterceptor(RetryBackoffInterceptor { request, attempt, delayMs, reason ->
                Log.d(
                    "RetryBackoff",
                    "retry $attempt ${request.method} ${request.url.encodedPath} " +
                        "in ${delayMs}ms ($reason)",
                )
            })
            .addInterceptor(logging)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        client: OkHttpClient,
        json: Json,
        @Named("baseUrl") baseUrl: String,
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideNhentaiApi(retrofit: Retrofit): NhentaiApi = retrofit.create(NhentaiApi::class.java)

    /**
     * Retrofit for GitHub, kept separate from the nhentai one.
     *
     * A second instance rather than a second base URL on the first, because
     * these are two unrelated services: the interceptors that make sense for
     * nhentai (per-endpoint rate budgets, token refresh, the `User`
     * authorization prefix) are all wrong for `api.github.com`, and the shared
     * client's `RateLimitRegistry` would be pacing routes on a host it knows
     * nothing about.
     *
     * The OkHttp client is shared, deliberately: it carries the proxy settings,
     * and without them neither the API call nor the APK download would work on a
     * device that reaches the internet through one.
     */
    @Provides
    @Singleton
    @Named("updateRetrofit")
    fun provideUpdateRetrofit(
        client: OkHttpClient,
        json: Json,
    ): Retrofit = Retrofit.Builder()
        .baseUrl(UpdateApi.BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    fun provideUpdateApi(@Named("updateRetrofit") retrofit: Retrofit): UpdateApi =
        retrofit.create(UpdateApi::class.java)
}
