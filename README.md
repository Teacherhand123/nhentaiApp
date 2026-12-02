# NhentaiClient

An Android client for the [nhentai](https://nhentai.net) v2 REST API, built with
Jetpack Compose.

---

## Status

Browsing, filtering and offline reading are complete:

- **Home feed** — newest-first, paginated, with a filter that narrows by language,
  page count, upload age and sort order. The filter persists between launches.
- **Search** — the site's own query syntax, parsed and colour-coded locally so a
  malformed term is pointed at rather than silently returning nothing. Typing never
  spends a request; a query runs when the keyboard's search key is pressed.
- **Gallery detail** — tags grouped by kind, page thumbnails, related galleries.
- **Reader** — continuous scroll, pinch-to-zoom, prefetching, remembered position.
- **Downloads** — per-page, resumable, readable with no network at all.
- **Favourites, sessions and API keys** on a signed-in account.
- **Settings** — a list of sections, each on its own screen: accent colour, light/dark,
  storage limit, cache management, and a **UI language switch** between English and
  Chinese.
- **In-app notifications** — a download starting, finishing, failing or being
  cancelled is announced by a banner that drops in from the top of the screen.

Bottom bar order is Home → Favourites → Downloads → Settings.

---

## Requirements

- Android Studio (AGP 9.x), JDK 17
- Android SDK 37 / min SDK 26
- A device or emulator running Android 8.0+

---

## Configuration

Everything secret lives in `local.properties`, which is git-ignored:

```properties
sdk.dir=/path/to/Android/Sdk
NHENTAI_BASE_URL=https://nhentai.net/
```

`NHENTAI_BASE_URL` can be pointed at a mock server without touching source.

### There is deliberately no bundled API key

An earlier build compiled a `NHENTAI_API_KEY` into the APK. That has been removed: a
key shipped inside an application package is readable by anyone who unzips it, and it
would spend *its owner's* rate-limit budget on a stranger's traffic. Every
authenticated feature goes through the signed-in user's own token instead, and
everything else works anonymously. See `AuthInterceptor` for the full reasoning.

### Release signing

The release build signs with a keystore read from `local.properties`:

```properties
RELEASE_STORE_FILE=release.keystore
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

Both the keystore and the passwords are git-ignored, and for good reason: an installed
APK stays signed by the same key for its whole life, so losing the file means no future
build can upgrade an installed copy, and committing it would let anyone else sign as
this app. Without these properties `assembleRelease` still succeeds — it just produces
an unsigned APK.

---

## Build

```bash
./gradlew assembleDebug          # debug build
./gradlew assembleRelease        # signed release build
./gradlew testDebugUnitTest      # 89 unit tests
```

---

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
downloads, Preferences DataStore for anything that has to survive a restart.

---

## Localisation

The interface is translated into English and Chinese, switchable inside Settings →
Personalization → Language. It does not follow the system locale: this is a content
browsing app whose users routinely read in a language other than the one their phone is
set to, and having the app change under them after a system update would be worse than
one extra toggle.

**API content is never translated.** A gallery's title, its tags and its comments are
shown exactly as the uploader wrote them — a machine translation of an untranslated
doujinshi title would be actively misleading.

The implementation overrides two composition locals:

- `LocalConfiguration`, so `Locale`-aware code sees the chosen language.
- `LocalResources`, which is what `stringResource()` actually reads in current Compose
  versions.

`LocalContext` is deliberately **not** overridden. Swapping in a
`createConfigurationContext()` result does fix the strings, but that context has no
`Activity` behind it, and every `hiltViewModel()` in the app then throws
`Expected an activity context for creating a HiltViewModelFactory`. The activity context
stays, and only the resources are swapped.

All 291 user-facing strings live in `values/strings.xml` with a full translation in
`values-zh/strings.xml`.

---

## Feed filtering

Four groups, each optional, composed into a single `/search` query:

| Group | Query term | Notes |
| --- | --- | --- |
| Language | `language:chinese` | One language or none |
| Pages | `pages:>10`, `pages:20`, `pages:>=20 pages:<=50` | The range is two terms, since the syntax has no range form |
| Upload age | `uploaded:<3d` | See the caveat below |
| Sort | *(separate `sort` parameter)* | Newest / Today / This week / This month / All time |

With no terms set the app asks `/galleries` instead, which is the plain listing.

### The `uploaded:` parameter is unreliable, and the options reflect that

The API documentation advertises `uploaded:<7d` and `uploaded:>1m`, but the server
mishandles an amount of `1`: `uploaded:<1d`, `<1w` and `<1m` all return an empty result
even when the site clearly has galleries from the past day, while `<2d`, `<3d`, `<2m`
and `<3m` return data. Verified against the live API both signed in and anonymously —
the empty answers were identical either way, so it is the parameter being mishandled
rather than a permission difference.

An option that always yields "no matches" is worse than not offering it, so the
`1`-valued rungs were dropped rather than shipped broken. The three offered are:

```
Past 3 days    uploaded:<3d
Past 3 months  uploaded:<3m
Past 6 months  uploaded:<6m
```

"Any time" is the absence of a filter, not a fourth option.

---

## API constraints this client respects

The v2 API meters each endpoint separately, and the anonymous budgets are small enough
that an ordinary screen can exhaust one without noticing. Two behaviours are
load-bearing:

- **Per-endpoint rate limiting** (`RateLimitInterceptor` + `RateLimitRegistry`).
  Requests are paced client-side against a table of per-route budgets, so a burst of
  taps never turns into a `429` the user cannot explain. Budgets roughly double once a
  user token is present.
- **Retry with backoff** (`RetryBackoffInterceptor`). `429`s are retried after the delay
  the server asked for via `Retry-After`; `5xx` and dropped connections back off
  exponentially with jitter. Only idempotent methods are retried — replaying a `POST`
  could post a comment twice.

Other invariants:

- Image and thumbnail hosts are read from `GET /api/v2/config` at runtime
  (`ImageUrlBuilder`); no CDN hostname is hard-coded.
- A descriptive `User-Agent` is sent on every request, as the API asks.
- Gallery list items carry only `tag_ids` in general, but the *detail* payload returns
  full tag objects — which is why the detail screen needs no second request.

---

## Downloads

Pages are fetched individually rather than as an archive, so a partial download resumes
at page granularity and a saved gallery is readable with no network at all.

- **One worker per gallery**, not one per page. WorkManager schedules its own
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
- **Progress is published by the worker**, not measured by the UI. The downloads screen
  used to walk the gallery folder twice a second per running download to count pages;
  the worker already knows that number and now reports it through `setProgress`.
- **Resuming replaces the request.** A download that stopped may still be registered
  with WorkManager in a state that will never run again; tapping play on such a card
  passes `restart = true`, which cancels the stale request before queueing a new one.
  Without it, `ExistingWorkPolicy.KEEP` silently ignores the tap.

Storage layout is `getExternalFilesDir("manga")/{galleryId}/`, and the first page
doubles as the cover — which is what makes the downloads screen work with the radio off.

---

## Reading progress

Which page each gallery was left on, in Preferences DataStore — one key per gallery,
because the only query ever made is "the progress for *this* gallery". Capped at 100
entries, oldest evicted first.

**Written once, when the reader closes**, not on every scroll. A write per page would
mean a disk write every few hundred milliseconds for a value only read the next time
the gallery is opened. `onCleared` runs after `viewModelScope` is cancelled, so the
write is handed to the store's own process-wide scope — launching it in the view
model's would drop it.

The rule deciding *what* is worth storing lives in a pure function, `pageToStore`:

| Case | Stored |
| --- | --- |
| Gallery of 3 pages or fewer | the last page — opening it counts as finishing it |
| Longer gallery, left on page 1–3 | nothing; an existing entry is left alone |
| Longer gallery, page 4 onward | the actual page |

The second row is the point: opening a gallery and backing out is not reading it, and
recording it would put an entry in the list — and in the storage count — for a gallery
nobody has started. Falling back to page 1 is not a reason to forget where the reader
had previously got to, so the old value survives.

A gallery remembered as *finished* reopens at page 1. Its stored page is the last one,
and honouring that literally would drop the reader at the end of a book it has already
read with no way back but scrolling.

---

## Search

`/search` allows ten requests a minute anonymously, which an impatient typist would
exhaust before finishing a word. So typing never sends anything: the field parses on
every keystroke — highlighting and the inline error have to track what is in the box —
but a request only happens when the keyboard's search action fires.

That has a consequence worth stating: the text in the field and the results below it
are allowed to disagree. Everything the screen displays is decided from `activeQuery`
(the query the visible results belong to), not from `query`, which is why the syntax
hints do not vanish from under the user's eyes while they are halfway through writing
their first query.

The submit itself is signalled by a counter in the UI state rather than a boolean. A
flag would have to be reset, and resetting it from the UI is the kind of two-way write
that goes wrong the moment two submits land close together. A counter only ever moves
forward, so "a search happened" arrives as an event.

### Where the query is typed

The header's query control is a round button that opens a dialog, not a permanent text
field. Collapsed it matches the round buttons on Home; open it offers the full field
with token colouring and the syntax help. Sharing a phone width between five sort chips
and a text field gives neither enough room — an earlier version squeezed the chips to
27dp with their labels clipped.

Everything typed in the dialog stays local to it. Nothing reaches the view model until
it is confirmed, so the header behind it cannot flip into its full-width editing layout
halfway through a word.

---

## Settings

The Settings tab lists sections and nothing else. Each row pushes its own screen, which
keeps the top level short enough to read at a glance; the alternative was one long
scroll where the thing being looked for was always somewhere off the bottom.

All four sections are one composable switched on a `SettingsSectionKey`, not four
files: they share the entire frame — heading, scroll behaviour, snackbar — and only the
body differs.

The list row for storage reads the **cap**, not the current usage. Usage belongs on the
storage screen, next to the things that would free it. It also means the list costs one
preference read to display: `StorageViewModel` reads only the limit in `init`, because
walking the download tree and opening the progress store for numbers the list never
shows would be work nobody asked for, every time the tab is opened. The storage section
calls `measure()` itself.

Deleting downloads clears the progress for each gallery it removes — the folder is
gone, and an entry pointing at it would reopen a gallery the user never read on a page
they never reached. Clearing progress on its own is a separate action that leaves every
file in place, so the two are not duplicates of one another.

---

## Tests

`./gradlew testDebugUnitTest` — 89 tests covering DTO parsing, URL assembly, the
rate-limit registry, the retry policy, search-query parsing and the reading-progress
rule. The interceptor tests run against a `MockWebServer` and assert on real behaviour
— what was sent, how many times, how long it waited — rather than on internal state.

---

## License

Not affiliated with nhentai. For personal use.
