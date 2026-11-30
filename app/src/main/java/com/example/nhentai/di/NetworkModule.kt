package com.example.nhentai.di

import android.util.Log
import com.example.nhentai.BuildConfig
import com.example.nhentai.data.remote.NhentaiApi
import com.example.nhentai.data.remote.interceptor.AuthInterceptor
import com.example.nhentai.data.remote.interceptor.RateLimitInterceptor
import com.example.nhentai.data.remote.interceptor.RateLimitSnapshot
import com.example.nhentai.data.remote.interceptor.RetryBackoffInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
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
 * Interceptor order matters: authentication headers must be attached before the
 * request is logged, so the log line shows the same request the server sees.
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
    fun provideOkHttpClient(rateLimitState: AtomicReference<RateLimitSnapshot?>): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        // Whether the budgets are the authenticated ones is decided per request
        // rather than once: the key can be added or a user can log in at runtime.
        val isAuthenticated: () -> Boolean = { BuildConfig.API_KEY.isNotBlank() }

        return OkHttpClient.Builder()
            // Outermost: attach headers once, before anything can retry. A retry
            // re-runs the inner chain, so without this ordering each attempt
            // would re-derive headers and the log would show unauth'd requests.
            .addInterceptor(
                AuthInterceptor(
                    userAgent = BuildConfig.USER_AGENT,
                    apiKey = BuildConfig.API_KEY,
                ),
            )
            // Paces requests so the per-route budgets are respected before the
            // server has to reject anything. Sits outside the retry interceptor
            // so a retry re-enters this gate as well -- a burst of retries is
            // exactly the traffic that would trip the limit again.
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
}
