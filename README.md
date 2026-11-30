# NhentaiClient

An Android client for the [nhentai](https://nhentai.net) v2 REST API, built with Jetpack Compose.

## Status

Feature complete for browsing and offline reading:

- Home feed (latest / popular), tag browsing, search with the site's query syntax
- Gallery detail with tags, page previews and related galleries
- Full-screen continuous reader with pinch-to-zoom and prefetching
- Favorites, account management, sessions and API keys
- Per-page downloads with resume, local covers and an offline reader
- Remembered reading position, surfaced on the detail screen
- Theme accent, light/dark mode, storage limit and cache management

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
data/       Retrofit services, DTOs, interceptors, repository implementations,
            local storage, download engine
domain/     Models and repository interfaces, free of Android types
ui/         Compose screens, one package per feature
di/         Hilt modules
```

Single-activity Compose app. `ViewModel` + `StateFlow` per screen, Hilt for wiring,
Coil 3 for images, Retrofit + kotlinx.serialization for the API, WorkManager for
downloads.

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

## Downloads

Pages are fetched individually rather than as an archive, so a partial download is
resumable at page granularity and a saved gallery is readable with no network at all.

- **One worker per gallery**, not one per page: WorkManager schedules its own
  concurrency, and a page-per-request arrangement turns a 180-page gallery into a burst
  the CDN reads as scraping.
- **Two layers of throttling**: a semaphore bounds requests in flight, a token bucket
  bounds the rate. The semaphore alone still lets a fast connection issue ten requests a
  second.
- **Connectivity is checked explicitly** before queueing and again before fetching,
  because Android's network constraints only report that an interface is up — a device
  behind a proxy that has stopped running satisfies them while every request fails.
- **Metadata is written before any page is fetched**, so an interrupted run leaves a
  folder the downloads screen can describe, resume or delete rather than an invisible
  one.
- Container paths live under `getExternalFilesDir("manga")/{galleryId}/`; the first
  page doubles as the cover, which is what makes the screen work offline.

## Tests

`./gradlew testDebugUnitTest` — 80 tests covering DTO parsing, URL assembly, the
rate-limit registry, the retry policy and search-query parsing. The interceptor tests run
against a `MockWebServer` and assert on real behaviour (what was sent, how many times,
how long it waited) rather than on internal state.

## License

Not affiliated with nhentai. For personal use.
