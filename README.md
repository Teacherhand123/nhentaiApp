# NhentaiClient

An Android client for the [nhentai](https://nhentai.net) v2 REST API, built with Jetpack Compose.

## Status

Browsing and reading work end to end: home feed, popular, tag browsing, gallery detail
and a full-screen continuous reader with pinch-to-zoom. Search, favorites, comments,
account management and downloads are defined in the API layer but not yet wired to UI.

## Requirements

- Android Studio (AGP 9.x), JDK 17
- Android SDK 37 / min SDK 26
- A device or emulator running Android 8.0+

## Configuration

The API key is never committed. Put it in `local.properties`, which is git-ignored:

```properties
sdk.dir=/path/to/Android/Sdk
NHENTAI_API_KEY=your_api_key_here
```

Generate a key at <https://nhentai.net/user/settings#apikeys>. It is exposed to the app
through `BuildConfig.API_KEY`.

`NHENTAI_BASE_URL` is also read from there and defaults to `https://nhentai.net/`; it can
be pointed at a mock server without touching source.

## Build

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

## Architecture

```
data/       Retrofit services, DTOs, interceptors, repository implementations
domain/     Models and repository interfaces, free of Android types
ui/         Compose screens, one package per feature
di/         Hilt modules
```

Single-activity Compose app. `ViewModel` + `StateFlow` per screen, Hilt for wiring,
Coil 3 for images, Retrofit + kotlinx.serialization for the API.

## API constraints this client respects

The v2 API meters each endpoint separately and the anonymous budgets are small enough
that a normal screen can exhaust one without noticing. Two behaviours are load-bearing:

- **Per-endpoint rate limiting** (`RateLimitInterceptor` + `RateLimitRegistry`). Requests
  are paced client-side against a table of per-route budgets, so a burst of taps never
  turns into a `429` the user cannot explain. Budgets roughly double once an API key or
  user token is present.
- **Retry with backoff** (`RetryBackoffInterceptor`). `429`s are retried after the delay
  the server asked for via `Retry-After`; `5xx` and dropped connections back off
  exponentially with jitter. Only idempotent methods are retried — replaying a `POST`
  could post a comment twice.

Other invariants:

- Image and thumbnail hosts are read from `GET /api/v2/config` at runtime
  (`ImageUrlBuilder`); no CDN hostname is hard-coded.
- A descriptive `User-Agent` is sent on every request, as the API asks.
- Gallery list items carry only `tag_ids`; names are resolved in batches through
  `GET /api/v2/tags/ids` (at most 100 per call).

## Tests

`./gradlew testDebugUnitTest` — 43 tests covering DTO parsing, URL assembly, the
rate-limit registry and the retry policy. The interceptor tests run against a
`MockWebServer` and assert on real behaviour (what was sent, how many times, how long
it waited) rather than on internal state.

## License

Not affiliated with nhentai. For personal use.
