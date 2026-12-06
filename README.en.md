# NhentaiClient 🍧

**English** · [中文](README.md)

> [!WARNING]
> **Unofficial software.** This project has no affiliation with, and no authorization
> from, [nhentai](https://nhentai.net). It is a personal hobby project, written and used
> by one person together with an AI. Every "why it is done this way" explanation in the
> code came from the same place — from trying it, not from designing it.
> Remixing is welcome ✨

An Android client for the [nhentai](https://nhentai.net) v2 REST API, built with
Jetpack Compose. Browsing, favourites and downloads — nothing else.

---

## What it does 🎈

- **Home feed** — newest first, explicitly paginated, filterable by language, page
  count, upload age and sort order; the filter survives a restart. All four reach the
  request, including the sort on an unfiltered feed — see [Feed filtering](#feed-filtering).
- **Search** — the site's own query syntax, parsed and colour-coded locally so a
  malformed term is pointed at rather than silently returning nothing. Typing never
  spends a request; a query runs when the keyboard's search key is pressed. A search
  **inherits the feed's filter** — see [The search screen inherits the feed's
  filter](#the-search-screen-inherits-the-feeds-filter). Typing a word offers
  [tag suggestions](#tag-suggestions-under-the-query-box), and a running search shows
  its terms as [removable capsules](#the-running-query-as-capsules).
- **Gallery detail** — tags grouped by kind, page thumbnails, related galleries, and a
  [shared cover transition](#shared-cover-transition) from and back to list cards. The
  title can be long-pressed to copy it; a long press on a tag starts a
  [multi-tag selection](#multi-tag-search-from-the-detail-screen) that searches several
  tags at once.
- **Reader** — continuous scroll, pinch-to-zoom, [prefetching](#prefetching) (0–3 pages
  ahead), remembered position, and a tap-to-toggle **immersive mode** that hides the
  system bars and the status-bar scrim.
- **Downloads** — per-page, resumable, readable with no network at all.
- **Favourites, sessions and API keys** on a signed-in account. Signing another device
  out asks for confirmation, spins on that row while it runs, and reports the result.
- **Settings** — a list of sections, each on its own screen: accent colour, light/dark,
  storage limit, cache management, a **UI language switch** between English and Chinese,
  and a manually triggered **update check**.
- **In-app notifications** — transient messages from every screen, downloads included,
  are announced by the same capsule banner dropping in from the top.
- **Loading states** — the gallery grid and the detail screen fill with placeholders
  rather than a spinner, and only if the data takes longer than 200 ms. See
  [Loading states](#loading-states-are-skeletons-and-they-are-late-on-purpose).

Bottom bar order is Home → Favourites → Downloads → Settings.

---

## Requirements 📦

- Android Studio (AGP 9.x), JDK 17
- Android SDK 37 / min SDK 26
- A device or emulator running Android 8.0+

---

## Configuration 🔧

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

### Credentials are excluded from backup

`res/xml/data_extraction_rules.xml` (API 31+) and `res/xml/backup_rules.xml` (API 26–30)
exclude **one file** from cloud backup and device transfer:
`files/datastore/auth_tokens.preferences_pb`. Both rule files are needed: the platform
only reads `dataExtractionRules` from Android 12, and this app supports Android 8.

The tokens are stored unencrypted — see `AuthTokenStore` for that trade-off — so
anything that can read the app's files can read the account. Backup is one of the things
that can, and restoring a session onto a new phone is not a feature worth having: it
hands the app a credential that may already have been revoked, and it then renders a
signed-in state it cannot substantiate.

**One file, not the directory.** Every setting lives in the same `datastore/` folder —
theme, language, feed filter, storage limit, reader preferences, reading progress — so
excluding the folder to protect the tokens also excluded everything worth carrying to a
new device. The exclusion therefore names the file, and that makes the string
load-bearing across a boundary the compiler cannot see: rename the DataStore and the
path silently stops matching. `AUTH_TOKEN_STORE_NAME` in `AuthTokenStore` is the single
source of the name, and `BackupRulesTest` asserts both XML files exclude it — so a
rename fails a test instead of uploading a refresh token. Run that test with
`--rerun-tasks` after touching only the XML; Gradle otherwise leaves the task up to date.

---

## Build 🛠️

```bash
./gradlew assembleDebug          # debug build
./gradlew assembleRelease        # signed release build
./gradlew testDebugUnitTest      # 213 unit tests
```

---

## Architecture 🏗️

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

**There is no database.** Persistent state is either files on disk (the downloads) or a
Preferences DataStore (settings, reading progress, tokens), and the only queries ever
made are single-key lookups — a table with a schema to migrate would earn nothing.
Lists are paged explicitly rather than through Paging 3, because the API is offset-paged
and an endless scroll would shift the window between requests and repeat entries.

### Loading states are skeletons, and they are late on purpose

The gallery grid and the gallery detail screen both answer a pending request with
placeholder shapes rather than a centred spinner. A spinner sits in the middle of
nothing, says "working" without saying *what* is coming, and then has the real content
lay itself out around it — which is a visible reflow at the moment it disappears.
Placeholders that already sit where the content will go make that arrival a replacement.

**They appear only after 200 ms.** A skeleton drawn immediately is visible on every
fast load and gone a frame later, which is a flash of grey more distracting than the
emptiness it covered. `SKELETON_DELAY_MS` therefore keeps it out of the way whenever the
data beats it, so a fast load behaves exactly as it did before skeletons existed.

**No shimmer.** A light sweeping across the blocks is continuous motion competing with
whatever is actually animating (on the detail screen, the cover growing out of the
tapped card), and on a load that takes several seconds it becomes the thing the eye
settles on.

#### The skeleton shares the grid, rather than replacing it

The first version drew its own `LazyVerticalGrid` and the screens selected between it
and the real grid with a `when` branch. Those are two different grid instances, so the
swap destroyed one and built the other — and a freshly built lazy grid measures at
nothing for its first frame. The whole page slid upward and dropped back into place at
the exact moment the data arrived, which is the jump the skeleton existed to prevent.

`gallerySkeletonItems()` is therefore a `LazyGridScope` extension, contributed to the
*same* grid the cards go in. Only the cells change, so the scroll position, the
measurements and the padding all survive the swap untouched.

#### Both a first load and a page jump

A page jump used to keep the previous page's grid on screen while the request was in
flight, on the grounds that collapsing to a spinner threw the layout away. That
reasoning did not survive contact with what it actually looked like: the old cards
stayed interactive, so a tap during the wait opened a gallery from a page the pager had
already left, and nothing on screen said a new page was coming.

`isPageLoading` and `isLoading` now drive the same skeleton. The list itself is still
replaced only when the new page arrives — clearing it would empty the grid for the
duration and leave nothing for the scroll container to measure against.

#### The branch has to come before the empty state

The skeleton lives in a `when` whose other branches are the error view and the two
empty views. `(isLoading && galleries.isEmpty()) || isPageLoading` therefore has to be
the *first* branch: a request in flight has no galleries, so it matched
`galleries.isEmpty()` and the screen showed "No galleries — refresh" over a request
that was still running. That message is advice, and "widen the filter" is a lie while
the answer is on its way.

A filter change is the same shape from the other end. `applyFilter` clears the list and
then reloads page 1, so `loadPage` reads it as a first load rather than a page jump: a
block grid, not a spinner in the pager over an empty screen. The clearing is not what
makes blocks possible — `galleries.isEmpty()` is true either way, so the branch above
matches whether or not anything was cleared. Clearing decides the failure path instead:
the screen's error branch is gated on `galleries.isEmpty()`, so with the old cards kept,
a failed reload collapses into a banner over a grid answering a filter the user has
already replaced.

### Shared cover transition

Navigation Compose exposes no cross-destination `SharedTransitionLayout` bridge, and the
detail screen renders its cover from two places in succession (a loading skeleton while
the payload is in flight, then the real detail content). Both covers therefore observe a
single `Animatable` held outside `NavHost` in `SharedGalleryTransition`.

- **Expand.** Tapping a grid card records its root bounds (`originBounds`), cover source
  and title before navigating, and starts a 320 ms expand (`SharedMotion.EXPAND`).
  `HeroCover` interpolates from `originBounds` to the detail cover box, eases its corner
  radius from `12.dp` to `0.dp`, and fades in over the first `0f -> 0.2f` of `progress`
  (`EXPAND_FADE_END`) so lift-off from the card has no abrupt frame-0 pop.
- **Return.** `DetailRoute` intercepts system back via `BackHandler` whenever a matching
  cover is visible on screen, starts `startCollapse()` (`SharedMotion.COLLAPSE`, 280 ms)
  and pops the back stack. `DetailTransitions.sharedPopExit()` fades the rest of the
  detail screen out over 220 ms so the grid underneath is visible before the cover lands.
- **Root overlay and page-bar occlusion.** The return animation runs in
  `SharedGalleryReturnOverlay` above `NavHost` rather than inside `DetailRoute` —
  otherwise the shrinking cover would fade out with the exiting screen and be clipped by
  the detail scroll container. It starts from `targetBounds` (the cover's live on-screen
  bounds, preserving scroll offset) and fades out over the final `0.2f -> 0f`
  (`COLLAPSE_FADE_START`) as it settles onto the card and its page-count badge. The
  overlay clips out `PageBar`'s capsule (`pageBarBounds`, `PathOperation.Difference`), so
  cards sitting behind the floating page bar return underneath it without flashing.
- **Fallback.** Deep links, related-gallery navigation, error states without a cover, and
  detail screens scrolled completely past the cover fall back to the plain fade.

### Release builds are minified

`release` runs R8 with resource shrinking: the APK is ~2 MB against ~22 MB unshrunk.
That matters for more than size — it is what lets a removed dependency actually leave
the package. `proguard-rules.pro` carries the keeps the reflective paths need
(Retrofit's interfaces, `@Serializable` companions, WorkManager's workers, and the
`@JavascriptInterface` methods the Turnstile bridge exposes to the page).

`testOptions.unitTests.isReturnDefaultValues` is on so a unit test touching a class
that logs does not fail on an unmocked `android.util.Log`.

---

## Localisation 🌏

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

All 324 user-facing strings live in `values/strings.xml` with a full translation in
`values-zh/strings.xml` — 324 in each, so the two files carry identical key sets.
(Lint enforces this: a key added to one and not the other is a build error, which is how
the count stayed honest enough to check.)

---

## Feed filtering 🎛️

Four groups, each optional, composed into a single `/search` query:

| Group | Query term | Notes |
| --- | --- | --- |
| Language | `language:chinese` | One language or none |
| Pages | `pages:>10`, `pages:20`, `pages:>=20 pages:<=50` | The range is two terms, since the syntax has no range form |
| Upload age | `uploaded:<3d` | See the caveat below |
| Sort | *(separate `sort` parameter)* | Newest / Today / This week / This month / All time |

#### The sort is a search, too

`GET /api/v2/galleries` **ignores `sort` entirely.** Sending `?sort=popular-today` gets
back the same id-descending list as sending nothing at all — verified against the live
API, and against `/search`, which ranks the identical values by favourites. A feed whose
only filter was "popular today" therefore came back newest-first, which is a control that
does nothing.

So the funnel's terms decide the endpoint. `/galleries` accepts `page` and `per_page` and
nothing else — no `query`, and the `sort` it takes is ignored — so it is asked only when
**nothing at all** is set. Anything else goes through `/search`, the only endpoint that
takes terms and an order together and honours both. `/search` rejects a blank `query`
with a 400, so a filter that is only a sort sends a term that excludes a language which
cannot exist — `-language:"zz-no-such-language"` — and matches everything.

#### The branch used to follow the sort, and dropped the filter

It read `if (sort == date) → /galleries`, which looked free because that endpoint *is*
newest-first. It is not free: the listing has nowhere to put a query, so *Chinese, 10+
pages, past 3 days, newest first* left the device as a bare `/galleries?page=1` and three
of the four funnel rows did nothing. The popular orders were unaffected — they already
went through `/search` — which is exactly how the bug was reported: 最新 ignored the
filter, 今日/本周/本月/全部时间 did not. Branching on `filter.isDefault` instead is the whole
fix; `FeedEndpointRoutingTest` pins it.

#### The two endpoints do not page the same

`/galleries` serves up to 100 items per request and the feed asks for 60; `/search`
**ignores `per_page`** and answers 25 whatever is asked for (verified live: `per_page=60`
comes back with 25 results). A filtered feed therefore has more pages of fewer items than
an unfiltered one. The page bar reads `num_pages` from whichever response arrived, so the
two never disagree with each other — only in density.

### The search screen inherits the feed's filter

Searching does not start from nothing: the search screen reads the filter Home is saved
with and applies it to what you type. One panel, one `FeedFilter`, two screens.

**Why inherited rather than a second filter.** A feed narrowed to Chinese, and a search
from it that quietly widened to every language, is the same screen contradicting itself —
the user set that filter a moment ago and would read the mixed results as a broken search.
The funnel on the search screen is the *same* `FeedFilterSheet` Home defines, showing the
same four groups, so the two cannot drift apart in wording or behaviour.
`FeedFilterPreferences` is the single owner; the search screen subscribes rather than
keeping a copy of its own.

**Typed text wins.** The panel's terms are ANDed onto whatever is in the box, but a field
the user typed by hand is never also contributed by the panel. `language:english` typed
into the box plus "Chinese" chosen in the panel would otherwise be sent as
`language:chinese language:english`, which the server reads as an AND of two mutually
exclusive facts — an empty result, with nothing on screen to explain it. `QueryComposer`
drops the panel's **whole group** instead, not the individual token: a page range compiles
to two terms (`pages:>=20 pages:<=50`) that are meant to coexist, and dropping one of the
pair would silently turn a range into a one-sided bound. A negated term does not count as
claiming its field either — `-language:english` excludes a language rather than choosing
one, so "Chinese, and not English" stays expressible.

**Editing here does not change Home.** The panel is inherited, not owned. A search for one
narrow thing is not a request to narrow the whole feed from now on, so `applyFilter` on
this screen updates the search in progress and never writes to `FeedFilterPreferences`.
Leaving the screen discards the edit with the view model.

**Sort follows the same rule.** With the funnel on, its panel *is* the sort control and the
row of sort chips is not rendered — five options in the panel and five chips beside the
field would be two controls on one value, disagreeing the moment either was touched.
Turning the setting off brings the chips back and stops the inherited terms from being
applied at all.

### The `uploaded:` parameter is unreliable, and the options reflect that

The API documentation advertises `uploaded:<7d` and `uploaded:>1m`, but the server
mishandles an amount of `1`: `uploaded:<1d`, `<1w` and `<1m` all return an empty result
even when the site clearly has galleries from the past day, while `<2d`, `<3d`, `<2m` and
`<3m` return data. Verified against the live API both signed in and anonymously — the
empty answers were identical either way, so it is the parameter being mishandled rather
than a permission difference.

An option that always yields "no matches" is worse than not offering it, so the `1`-valued
rungs were dropped rather than shipped broken. The three offered are:

```
Past 3 days    uploaded:<3d
Past 3 months  uploaded:<3m
Past 6 months  uploaded:<6m
```

"Any time" is the absence of a filter, not a fourth option.

---

## API constraints this client respects ⏱️

The v2 API meters each endpoint separately, and the anonymous budgets are small enough
that an ordinary screen can exhaust one without noticing. Two behaviours are
load-bearing:

- **Per-endpoint budgets** (`RateLimitRegistry`). A table of per-route allowances —
  `/search` is 10/min anonymously, `/galleries/popular` is 8/min, registration is
  3/hour. Budgets roughly double once a user token is present.
- **Retry with backoff** (`RetryBackoffInterceptor`). `429`s are retried after the delay
  the server asked for via `Retry-After`; `5xx` and dropped connections back off
  exponentially with jitter. Only idempotent methods are retried — replaying a `POST`
  could post a comment twice.

### The client does not sit on an exhausted budget

`RateLimitInterceptor` waits for a slot only when the wait fits inside its eight-second
ceiling. A budget that has run dry reports a slot close to a whole window away — tens of
seconds — so in practice the request is released at once and the server decides.

That is deliberate, and it is the opposite of what "rate limiting" usually implies. Most
traffic here goes through a proxy, and a proxy that drops mid-session is the ordinary
failure. Holding a request for eight seconds to buy a slightly slower burst is a bad
bargain when the more likely outcome is that the connection fails anyway: the user waits
*and* gets an error. Sending immediately surfaces the real result sooner, and
`RetryBackoffInterceptor` handles whatever comes back.

The interceptor still smooths the cases it can absorb entirely — a burst of taps against a
budget with room left never reaches the server as a burst — and it is what feeds the
`RateLimitSnapshot` the UI reads. It simply declines to make a user wait for a wait it
cannot see through.

Other invariants:

- Image and thumbnail hosts are read from `GET /api/v2/config` at runtime
  (`ImageUrlBuilder`); no CDN hostname is hard-coded.
- A descriptive `User-Agent` is sent on every request, as the API asks.
- Gallery list items carry only `tag_ids` in general, but the *detail* payload returns
  full tag objects — which is why the detail screen needs no second request.

---

## Downloads 📥

Pages are fetched individually rather than as an archive, so a partial download resumes
at page granularity and a saved gallery is readable with no network at all.

- **One worker per gallery**, not one per page. WorkManager schedules its own concurrency,
  and a page-per-request arrangement turns a 180-page gallery into a burst the CDN reads
  as scraping.
- **Two layers of throttling**: a semaphore bounds requests in flight, a token bucket
  bounds the rate. The semaphore alone still lets a fast connection issue ten requests a
  second.
- **Connectivity is checked explicitly** before queueing and again before fetching,
  because Android's network constraints only report that an interface is up — a device
  behind a proxy that has stopped running satisfies them while every request fails.
- **The worker writes metadata before it fetches any page**, so a run interrupted
  mid-transfer leaves a folder the downloads screen can describe, resume or delete rather
  than an invisible one.

  The writer is the worker, not the call that queues it, and that gap is worth being
  precise about because it is the one place this ordering does not protect anything.
  `download()` only probes, checks the quota and enqueues; nothing touches the disk. The
  folder is born inside `writeMeta`, several awaits into `doWork`. So between the tap and
  that write there is no folder, no metadata, and no pages:

  | Stage | Disk | Why it can take time |
  | --- | --- | --- |
  | Queued, constraint unmet | empty | WorkManager waits for a system broadcast; **no upper bound** |
  | Worker running, probing | empty | short timeout, seconds at most |
  | Worker running, fetching the detail | empty | the shared client allows 30s per attempt |
  | `writeMeta` runs | folder appears | — |

  The first row is the long one. A download queued in a tunnel, on a plane, or with Wi-Fi
  off sits in `ENQUEUED` until the platform says the network is back — minutes or hours,
  and nothing here can shorten it. The third row is bounded but still seconds, and only
  reachable when the route *works*: an unreachable server fails the probe first and takes
  the `ensureDescribable` path instead.

  Nothing is lost in that window. The card is drawn from WorkManager, not from the
  folders — a queued coordinator is found by its per-gallery tag before it has published
  any progress — so the tap is acknowledged immediately with an indeterminate ring and a
  `Gallery {id}` placeholder title. The empty folder, when there is one, is skipped by the
  snapshot rather than drawn as a ghost entry, and the queued work survives the process
  being killed, so the card comes back on the next launch.

  What the gap does cost is feedback during it. `Started` is raised at the tap and the
  outcome may not arrive for hours, so a download queued behind an unmet constraint is
  announced once and then silent until it either begins or gives up.
- **Progress is published by the worker**, not measured by the UI. The downloads screen
  used to walk the gallery folder twice a second per running download to count pages; the
  worker already knows that number and now reports it through `setProgress`.
- **Resuming replaces the request.** A download that stopped may still be registered with
  WorkManager in a state that will never run again; tapping play on such a card passes
  `restart = true`, which cancels the stale request before queueing a new one. Without it,
  `ExistingWorkPolicy.KEEP` silently ignores the tap.

Storage layout is `getExternalFilesDir("manga")/{galleryId}/`, and the first page doubles
as the cover — which is what makes the downloads screen work with the radio off.

### Refresh

Home, Favourites and Downloads all take a pull-to-refresh, through one shared
`PullToRefresh` wrapper rather than three call sites that could drift apart.

It wraps the skeleton as well as the grid. The skeleton's `LazyVerticalGrid` stays
scrollable — sixty cells is a full page, so there is genuinely something to scroll to —
and the drag bubbles to the wrapper once the list is at the top, which is what keeps a
load that looks stuck recoverable without waiting it out.

#### The wrapper clips, and has to

`PullToRefreshBox` parks its indicator by translating it a full container height
*upwards* — `distanceFraction` is 0 until a drag starts, so
`translationY = -containerHeight` — and relies on its own bounds to cut it off. A plain
`Box` does not clip. Every list here reserves a couple of hundred pixels of
`contentPadding.top` for the floating buttons, so that "outside the box" is visible space:
a stray spinner ring hung in the gap above the first card, on Home and on Favourites.
`clipToBounds()` is what makes the parking position actually hidden, and it changes
nothing once a drag begins — the indicator then moves down into the box.

On Downloads it is the *only* way to re-read the folders on demand. The saved list used to
keep a 30-second grace period, which meant leaving the tab and coming back minutes later
paid for a full rescan — listing every directory, counting every page file, parsing every
`.meta.json`. It is now held for the lifetime of the view model, and nothing rescans it on
return, on a timer, or because the tab was re-selected. Everything this app writes to
those folders still announces itself through the repository's change signal, so the only
case left for a manual pull is a folder touched by something outside the app.

---

## Reading progress 🔖

Which page each gallery was left on, in Preferences DataStore — one key per gallery,
because the only query ever made is "the progress for *this* gallery". Capped at 100
entries, oldest evicted first.

**Written once, when the reader closes**, not on every scroll. A write per page would mean
a disk write every few hundred milliseconds for a value only read the next time the
gallery is opened. `onCleared` runs after `viewModelScope` is cancelled, so the write is
handed to the store's own process-wide scope — launching it in the view model's would drop
it.

The rule deciding *what* is worth storing lives in a pure function, `pageToStore`:

| Case | Stored |
| --- | --- |
| Gallery of 3 pages or fewer | the last page — opening it counts as finishing it |
| Longer gallery, left on page 1–3 | nothing; an existing entry is left alone |
| Longer gallery, page 4 onward | the actual page |

The second row is the point: opening a gallery and backing out is not reading it, and
recording it would put an entry in the list — and in the storage count — for a gallery
nobody has started. Falling back to page 1 is not a reason to forget where the reader had
previously got to, so the old value survives.

A gallery remembered as *finished* reopens at page 1. Its stored page is the last one, and
honouring that literally would drop the reader at the end of a book it has already read
with no way back but scrolling.

---

## Prefetching 🔮

The reader warms the disk cache for a few pages ahead so scrolling does not wait on the
network. The page itself still loads through the image loader; what this moves off the
critical path is the download, not the decode.

**The target is disk, not memory.** The memory cache is capped at roughly 12 MB and one
decoded page is about 8 MB, so a prefetch that wrote there would evict the page being read.
The disk cache holds the compressed image instead — around 150 KB a page — and reads back
in tens of milliseconds. The request therefore carries `memoryCachePolicy(DISABLED)` and
its result is never observed: only the disk write matters.

**Count, not a switch.** Settings offers `Off`, `1`, `2` or `3` pages ahead, stored as
`prefetchPageCount` with `0` meaning off. There is no separate "Wi-Fi only" option: an
earlier build had one, and with it enabled the reader would warm nothing on mobile data
while the chips still read `3` — one setting describing a count and another silently
overriding it. A reader who wants to spend no traffic on prefetching picks `Off`.

**Only once scrolling has settled.** The index is a `snapshotFlow` debounced by 150 ms, so
a fast drag crosses pages without starting and cancelling a batch per page. `collectLatest`
then disposes the previous batch before starting the next, which is what keeps the queue
from growing mid-scroll.

The index reaches that flow through `rememberUpdatedState`. Reading the `Int` parameter
directly records no snapshot read — the parameter is read at the call site, in the parent —
so the flow emitted its initial value once and never again, and only the pages ahead of
wherever the reader opened were ever warmed. The `LaunchedEffect` is deliberately *not*
keyed on the index: restarting it per page change would defeat the debounce.

Downloaded pages are skipped. Reading them from disk is already faster than any fetch, and
enqueueing one would only write a second copy of a file that is right there.

---

## Search 🔍

`/search` allows ten requests a minute anonymously, which an impatient typist would
exhaust before finishing a word. So typing never sends anything: the field parses on every
keystroke — highlighting and the inline error have to track what is in the box — but a
request only happens when the keyboard's search action fires.

That has a consequence worth stating: the text in the field and the results below it are
allowed to disagree. Everything the screen displays is decided from `activeQuery` (the
query the visible results belong to), not from `query`, which is why the block under the
field does not vanish from under the user's eyes while they are halfway through writing
their first query.

`activeQuery` is the query that was *sent*, with the inherited filter already folded in,
so a second field holds the text as typed: `activeTypedQuery`. The two differ whenever the
funnel contributes a term, and every comparison against the box — "is this still being
edited", "is this the same query as last time" — has to use the typed one. Comparing
against the merged string reports "still editing" forever and re-spends a request on every
submit.

The submit itself is signalled by a counter in the UI state rather than a boolean. A flag
would have to be reset, and resetting it from the UI is the kind of two-way write that goes
wrong the moment two submits land close together. A counter only ever moves forward, so "a
search happened" arrives as an event.

### Where the query is typed

The header's query control is a round button that opens a dialog, not a permanent text
field. Collapsed it matches the round buttons on Home; open it offers the full field with
token colouring and suggestions. Sharing a phone width between five sort chips and a text
field gives neither enough room — an earlier version squeezed the chips to 27dp with their
labels clipped.

Everything typed in the dialog stays local to it. Nothing reaches the view model until it
is confirmed, so the header behind it cannot flip into its full-width editing layout
halfway through a word.

### A route that carries a query is not an empty screen

Tapping a tag, or confirming the dialog on Home, pushes this destination with the query
already in hand. The screen used to compose its default state for that — empty field,
`hasSearched = false` — and only read the route inside the `init` coroutine, behind two
DataStore suspensions. Two frames were therefore composed and drawn as *"nothing typed
yet"*: a full-width empty field, the syntax help where results were about to be, and a
header that had to shrink back a moment later. Pushed with a 220ms horizontal slide, that
empty frame was the most conspicuous thing in the transition.

Three changes remove it:

- `SavedStateHandle` is read in the **constructor**, so the query is in the state before
  the first composition. Nothing else had to move — the value was already there, just read
  too late.
- `SearchUiState.seededFrom` puts the text in all three slots at once (`query`,
  `activeTypedQuery`, `activeQuery`) and sets `isLoading`, so the first frame is the grid
  skeleton and the header is already the collapsed form. A blank route still returns the
  plain defaults.
- `boxOpen` is seeded from `activeQuery.isEmpty()`, and the focus effect skips a route that
  carries a query — the search has been asked for, so the keyboard does not need to rise
  over the answer.

The transition itself is a 180ms fade rather than the horizontal push the other pushed
screens use: this is a result set arriving over the feed, not a form sliding in.

### Tag suggestions under the query box

`POST /api/v2/tags/search` — a `POST` for a read, because the request carries a body.
`{query, type?, limit?}` against a 30/min budget, which is three times what `/search`
allows and is the only reason a panel can exist at all. Matching is by **prefix**, not
substring (`ack` finds nothing where `jack` finds the artist), ranked by usage.

It is drawn **in the hint block**, as the same chips the syntax examples use: a monospace
term on the first line, the kind and gallery count under it. The block's heading and shape
never change — only what it holds, and the examples that need no server step aside rather
than disappearing. Three things keep it to that budget:

- a two-character minimum, decided before a request is built;
- a 300ms debounce, cancelled and restarted on each keystroke;
- a 32-entry in-memory cache, so backspacing through a word is free.

While a request is in flight the panel draws **placeholder chips** after the shared
`SKELETON_DELAY_MS`, so a suggestion that arrives quickly shows none at all. Failures are
silent: a suggestion panel is ambient, and a banner about a rate limit is the app
interrupting a search to talk about itself.

`pages:`, `favorites:` and `uploaded:` claim no suggestions — they take numbers. The two
title fields get chips of their own instead, because a field with nothing to complete is
still what someone may be reaching for. Picking one **carries the typed word into the
quotes** (`foot` → `title:"foot"`), dropping the namespace it was under and leaving the
caret inside the closing quote.

Nothing inserts a query the parser rejects: `SuggestionQuery` reads the term at the caret
from the parsed token list, so a value with a space is replaced whole.

### The running query as capsules

Once the field has collapsed, the query lives in the dialog, one tap away — so the header
shows it instead: one capsule per term, sharing the row with the funnel and the search
button, each capsule's X deleting that term and re-running the page from 1.

The capsules are built to the buttons' measurements — `CircleShape` for the ends,
`RoundActionDefaults.ButtonSize` for the height, `bodyMedium` for the text — because a
26dp chip beside a 48dp circle reads as a badge that fell off something.

Two placement rules:

- **Alongside, never under.** A second row would cost the height this exists to avoid, so
  the row scrolls horizontally rather than wrapping.
- **From `activeTypedQuery`, not `query`.** The capsules describe the search that produced
  what is on screen, and the field is allowed to hold something else.
- **Removal cuts by token range, not by whitespace.** `tag:"big breasts"` contains a
  space, so splitting there leaves `breasts"` behind. `QueryTerms.without` rebuilds from
  the two halves and rejoins with one space.

An emptied query goes back to the syntax help rather than sending a blank one —
`/search` answers a blank query with a 400.

---

## One grid geometry for every screen 🎯

The feed, search, favourites and downloads all draw the same two-column grid.
`GalleryGridDefaults` owns its four numbers so they cannot drift, and the drift was not
hypothetical: the search grid's cards came out at a different height from the feed's.

Two causes, both the same mistake made twice:

- A card sized its box from `Gallery.heightToWidthRatio`, so a **landscape** thumbnail —
  `250x188`, which `/search` returns routinely — collapsed its cell to just over half the
  height of its neighbour. The feed only looked tidy because the newest-first listing
  happened to be all portrait that day.
- The skeleton carried its own `1.4` literal, so a placeholder was a different size from
  the card that replaced it whenever the data disagreed with the guess.

`COVER_RATIO` is now one constant, read by the card, the skeleton and every grid.
`ContentScale.Crop` already knew how to centre a cover of any shape inside a box; the box
is now the same one every time.

#### The status bar was counted twice, not the cards

Fixing the card ratio was not enough on its own: the search screen's first row still
started 156px lower than the feed's. That screen reserves `statusBarInset + headerHeight`
as its top inset, while `headerHeight` was measured off a `Column` that applies
`windowInsetsPadding(statusBars)` itself — so the inset was in the measurement *and* in the
sum. The column's bottom `padding(vertical = 8.dp)` compounded it, being reserved a second
time by the grid below.

`headerHeight` is now measured minus the inset, and the column carries `top = 8.dp` only. A
row of cards starts where the header ends, on both screens.

### The bottom bar's selected state 🎨

The bar has no text labels, and all four glyphs are the same size on the same surface, so
a colour change alone is easy to miss — the eye reads it as a rendering quirk before it
reads it as a position. So the shape changes too: the selected destination swaps its
outlined glyph for the filled variant, filled with `colorScheme.primary`; the others stay
outlined on `onSurfaceVariant`.

What is filled is the **glyph's own interior**, not a disc behind it. A disc is a
container, and a container says "this item is highlighted"; what is wanted is that the
*icon itself* turns into the theme colour, which is what the filled variant is for. It also
means the bar needs no extra geometry: the four items are one size whether selected or
not, so nothing shifts when the selection moves.

`animateColorAsState` rather than a snap: the bar itself slides and fades over 280ms
(`ChromeVisibility`), and a fill that appeared in one frame inside a bar that is moving
would read as two systems. The glyph swap is not animated — the two variants share a
viewport and a silhouette, so a cross-fade between them would only add mush.

---

## The detail screen 🖼️

A cover, the title, a metadata row, the tags grouped by kind, a page preview strip and a
strip of related galleries — with the actions that are about *this* gallery stacked as
round buttons in the corner.

### Copying the title

A long press on the title puts it on the clipboard, and a banner says so. What is copied
is what is **on screen**: the title drawn depends on the language toggle, and a copy that
handed back the other one would be a copy of something the user is not looking at.

Not a `SelectionContainer`: the title sits on a scrim over artwork, and selection handles
plus a floating toolbar over the cover every time it is touched would be chrome for the
one operation anyone performs on it.

### Multi-tag search from the detail screen

A long press on any tag starts a selection; further long presses add or remove tags.
Selected chips keep their kind's tint — that tint is what says *what kind of tag* it is —
and gain a ring in the theme accent, so a selected chip is still readable as the tag it
was. Clicking a tag still runs a single-tag search, so the long press is what
distinguishes the two.

The search button appears above the stack for as long as anything is selected, and back
collapses it: `selectedTagIds` being non-empty *is* the mode, so "a tag is chosen" and "the
screen is picking tags" cannot disagree. Back is handled after the shared-element handler,
so the gesture leaves the mode before it leaves the screen.

Searching joins the picked tags with spaces, which the server reads as an AND, ordered by
kind so the query reads the way the tag list does. That is why picking a category together
with a second category finds nothing — an AND of two exclusive facts is empty, the same
reason [the filter composition](#the-search-screen-inherits-the-feeds-filter) is careful
about not double-adding a field.

The query is a string on the destination, so the search screen needs no notion of "a set of
tags" at all: the stack above the field already accepts any query.

### The action stack

Top to bottom: the multi-tag search (when picking), Read, Favourite, Download — the more
often a control is reached for, the lower it sits. Each enters by popping out of its own
centre, 60 ms after the one above it, so the stack assembles instead of arriving as a
block.

Two things about that are load-bearing and were both wrong at first.

**The column must not be wrapped in `if (detail != null)`.** `AnimatedVisibility` runs its
entrance when `visible` goes false → true, but a child that is *first composed* already
visible is simply there. Wrapping the column in the same condition that decides whether
its buttons are visible meant the whole stack appeared in one frame, at the moment the
payload landed, and none of the pops ran.

**`AnimatedContent` inside a FAB has to have its size animation switched off.** It defaults
to a non-null `SizeTransform`, so it animates its *measured* size towards the incoming
content — and a `FloatingActionButton` is laid out from that size. Swapping a book glyph
for a two-digit page number resized the button mid-transition, which shifted the whole
stack sideways for the length of the animation, and shrank the visual scale change to the
few pixels between two similar boxes so that the pop looked like it was not happening at
all. The content is now measured in a fixed 56 dp slot and the `SizeTransform` is dropped
(`clip = false`), so the box is constant and the scale is all that moves.

---

## Favourites 💖

Built from the same parts as Home — two-column grid, explicit paging, a page bar that
rides with the bottom navigation — because it is the same kind of screen. The differences
are the endpoint it reads, the two empty states, and the absence of the Latest/Popular
switch.

### The search button and the query capsules share a row

The round button in the top-right corner carries a **solid heart with a magnifier cut out
of it** (`HeartSearchIcon`). Material's icon set has a heart and a magnifier and no way to
combine them, and both obvious substitutes read wrong here: a plain magnifier is what every
other screen uses for "search", so it says nothing about *what* is being searched, and a
plain heart is the favourites tab's own glyph, so the button looks like a smaller copy of
the thing that opened the screen. Here the heart is the subject and the lens is the verb,
so both belong in one glyph.

The heart is filled, then the lens and its handle are erased with `BlendMode.Clear` —
erasing rather than painting. That only affects the composable's own layer, so
`CompositingStrategy.Offscreen` is what keeps the erasing from punching through the
button's surface and the grid behind it. The alternative — drawing the heart as an outline
and the lens on top — gives a hollow heart whose interior is the button surface, which is
the look this exists to avoid: the heart has to read as a solid object with a hole in it,
not as a stroke around a hole.

With a query present, the capsule row and the button **share one row**: capsules on the
left, button on the right, however long the query is.

- **With no query the capsule row does not render at all** — no border, no reserved gap, no
  empty band. That is load-bearing in the implementation: `QueryTermsRow` only takes a
  weighted slot when it has tokens. An empty `@Composable` that returns early produces no
  nodes, but **the weighted slot is still allocated**, so the empty slot eats the row's
  whole width and pushes the button to the row's *start* (measured on device: x=28 instead
  of x=1006). Hence the `if` around the weighted branch, with a flexible spacer in the
  empty case.
- **The capsule row and the search button share one slide.** Scrolling down sends both up
  and out together; scrolling up brings both back down. Driven by
  `ChromeVisibility.fraction`, the same fraction the bottom bar uses. The transform sits on
  the **whole row** (`graphicsLayer { translationY; alpha }`), and `RoundActionButton` is
  given `visibility = 1f` — doing both would compose the two transforms and send the button
  twice as far as the capsules.
- **Deleting a capsule is a query edit, not a change to Home's filter.** Exactly like
  confirming the dialog: it narrows this list only. Cut by token range rather than by
  whitespace, so the space inside `tag:"big breasts"` does not leave `breasts"` behind.
  Deleting the last one returns to the unfiltered list.

---

## Settings ⚙️

The Settings tab lists sections and nothing else. Each row pushes its own screen, which
keeps the top level short enough to read at a glance; the alternative was one long scroll
where the thing being looked for was always somewhere off the bottom.

All four sections are one composable switched on a `SettingsSectionKey`, not four files:
they share the entire frame — heading, scroll behaviour, notices — and only the body
differs.

The list row for storage reads the **cap**, not the current usage. Usage belongs on the
storage screen, next to the things that would free it. It also means the list costs one
preference read to display: `StorageViewModel` reads only the limit in `init`, because
walking the download tree and opening the progress store for numbers the list never shows
would be work nobody asked for, every time the tab is opened.

Deleting downloads clears the progress for each gallery it removes — the folder is gone,
and an entry pointing at it would reopen a gallery the user never read on a page they
never reached. Clearing progress on its own is a separate action that leaves every file in
place, so the two are not duplicates of one another.

Personalization also carries **Filter in search** — whether a search inherits the feed's
filter. It sits last in that section because it is the only row about a screen other than
the reader, and it is what decides whether the funnel or the sort chips appear on the
search screen.

---

## Updating 🔄

The About section carries the running version and a check for a newer release. Nothing
happens until the check is tapped: opening Settings costs no request and no GitHub quota,
and declining the offered update starts no download.

The check also waits on a permission. On a device that has not yet allowed this app to
install packages, tapping it opens the system's "install unknown apps" page first and sends
nothing until the user comes back having switched it on.

### Where the version comes from

`GET https://api.github.com/repos/Teacherhand123/nhentaiApp/releases/latest`.

A second Retrofit instance on its own base URL rather than another method on `NhentaiApi`:
these are two unrelated services, and the interceptors that make the nhentai client work —
per-endpoint rate budgets, token refresh, the `User` authorization prefix — are all wrong
for `api.github.com`. The OkHttp client *is* shared, deliberately, because it carries the
proxy configuration and the APK is served from a third host
(`objects.githubusercontent.com`) that nothing else reaches.

### Comparing versions

`tag_name` against `BuildConfig.VERSION_NAME`, both parsed into a `major.minor.patch`
triple. Not the strings — `"1.10.0" < "1.9.0"` is true lexicographically and false
semantically. Not `versionCode` either: that is a monotonic build counter (1, 2, 3) with no
arithmetic relationship to `1.1.0`.

Equal versions are not an update, so a release already published for the running build is
not offered forever. A tag that cannot be parsed is never offered.

### The permission is asked for before the check, not after the download

"Allow installs from this app" is a prerequisite of the check, not of the install.

Asking at the point of installing meant the user found out late and expensively: tap check,
wait for GitHub, accept the offer, watch several megabytes arrive, and only then be told to
go and flip a system switch — with the download sitting on disk for a retry that might never
come. Checking `canRequestPackageInstalls()` first makes the toggle the price of *knowing* a
release exists, and the request is never sent on a device that would refuse the result.

**There is no system dialog to pop.** `ACTION_MANAGE_UNKNOWN_APP_SOURCES` opens a page in
Settings with a per-app switch; nothing can present a modal "allow this?" prompt. So the
flow is: the tap opens that page, the row reports `AwaitingInstallPermission` while the user
is away, and coming back is what resumes the check.

That last step is the part worth being precise about. The resume effect fires on *every*
return to the screen — a tab switch, waking the device — so the view model only acts on
`AwaitingInstallPermission`. Backing out of Settings without granting drops to idle and
reports it: a tap that opened a page and then silently did nothing would be worse than the
check it declined to run.

`UpdateState.NeedsInstallPermission` still exists for the late path. A permission revoked
between the check and the install, or a ROM that hides the toggle from the first check while
the installer still refuses, ends there — with the file already downloaded, the only useful
action is opening the same page again.

### Installing

Android forbids silent installs, so the app downloads the APK and then hands it to the
system installer through `ACTION_VIEW` on a `content://` URI. The user completes the install
themselves; nothing can bypass that.

- The package is written to `files/updates/` under a `.part` name and renamed only when
  complete, so a file that exists is a file that is whole.
- A `FileProvider` exposes exactly that one directory. The installer runs in another process
  and could not otherwise read a file this app owns, and the read grant travels with the
  intent.
- `REQUEST_INSTALL_PACKAGES` is still declared in the manifest, and
  `canRequestPackageInstalls()` is checked again immediately before launching: the permission
  can be revoked between the check and the install, and since Android 8 the installer refuses
  silently when it is missing — offering the user nothing to act on.

### Cleaning up

The installer package is deleted on the *next* launch, not when the install finishes.
Neither outcome is observable at that moment: a successful install replaces this package and
kills the process, and whether the user cancelled is not reported reliably — most ROMs return
`RESULT_CANCELED` regardless. `AppStartup` clears the directory on every start, which covers
both.

---

## Notices 📣

There is one place a transient message can appear, and it is the top of the screen.

### Why a banner and not a snackbar

A snackbar sits at the bottom, where this app puts the page bar, the bottom navigation, and —
on a detail screen — the floating buttons. It was landing on controls the user was about to
press. It also meant each screen assembled its own: a notice slid down from the top as a
capsule while a sign-out confirmation slid up from the bottom as a rounded rectangle, and
nothing but coincidence kept them alike.

So `TopBannerHost` is now the only host, mounted once above the navigation graph in
`NhentaiApp`. Every message — an expired session, favourites, settings, the reader — goes
through it.

### Downloads announce their whole life cycle

`Started`, `Completed`, `Failed` and `Cancelled` each raise a banner. A download outlives the
screen it was started from, so a card turning green in a tab the user is not looking at is
not feedback.

This was removed once and has now been restored, and both halves of that history matter.

**Why it was removed.** A version announced all four and the result was unusable: a batch of
five taps produced a stream of notices that could not be dismissed faster than they arrived.
`DownloadEvents` was reduced to a bare `Unit` — no message, no event type — purely to make
the stream stop.

**Why that diagnosis was wrong.** The flood was not caused by announcing four stages. It was
caused by the queue identifying messages by their *content*: `BannerMessage` is a data class,
so two identical notices collided on the same key in the `Map<BannerMessage, Deferred>` that
tracked completion, and one `show()` call would wait forever on a handle the other had
overwritten. Separately, the host deduplicated arrivals on `(text, tone)` and never cleared
that record, so a genuinely new message with the same wording was never shown at all. Both
are recorded in `TopBannerHost`.

The symptom looked like "too many notices"; the cause was one notice re-arming itself.
Silence was applied to a queue defect.

**Why it is safe now.** `BannerMessage` carries an `id` declared in the class body, so it is
excluded from `equals` and unique per instance. The queue holds `Entry` objects rather than a
map keyed by message, and the host keys its effect on that id. Two identical banners are two
independent entries that each display once and each complete.

A failure is announced only when it is final: a `Result.retry()` will run again, and
reporting it would describe a decision nobody has made. Cancelling is announced with the
`Info` tone rather than `Error` — nothing went wrong, the user asked for it.

---

## Tests ✅

`./gradlew testDebugUnitTest` — 213 tests.

Two things to know before trusting a green run:

- **Pass `--rerun-tasks` when you changed only a resource.** The `BackupRulesTest` cases read
  `res/xml/*.xml` off disk; Gradle considers the test task up to date when no Kotlin changed,
  so an edited XML alone does not re-run them. That was verified by breaking the rule
  deliberately and watching the suite pass, then fail only under `--rerun-tasks`.
- The count is asserted by nobody, so treat it as documentation rather than a guarantee -- it
  has drifted before.

| Area | What is pinned |
| --- | --- |
| DTOs, URLs, serialisation | field mapping, CDN host resolution, the doubled-extension workaround |
| Search syntax | the whole grammar, including quoted values and malformed terms |
| Filter composition | that a typed field beats the panel's, per group; that a negated term claims nothing; that a page range survives whole |
| Rate limiting | which waits are served and which are released, per-route budgets |
| Token refresh | that a failed refresh does **not** replay the request |
| Proof of work | leading-zero-bit boundaries, and a solved nonce re-verifying |
| Reading progress | what counts as a position worth remembering |
| Progress write cancellation | a launch cancelled before it is scheduled is lost; a write already inside `edit` commits after its scope is cancelled; a running transform is interrupted |
| Downloads | local paging arithmetic, resumable vs complete |
| Detail screen | the sign-in state follows the repository as it changes |
| Feed routing | that every funnel group reaches the request, under any order, and that only an empty filter takes the listing |
| Suggestions | prefix resolution per namespace, that a typed value beats nothing, and that every insertion parses cleanly |
| Suggestion requests | one per word after the debounce, cached across backspaces, and a failure is never cached as an empty answer |
| Term removal | that a quoted value is cut whole rather than at its internal space |

The HTTP tests run against a `MockWebServer` and assert on real behaviour — what was sent,
how many times, how long it waited — rather than on internal state. The view model tests use
`kotlinx-coroutines-test` with a `StandardTestDispatcher`, chosen over an unconfined one
precisely because the behaviours worth pinning are about ordering and cancellation, which an
eager dispatcher hides.

---

## License 📄

Not affiliated with nhentai. For personal use. See the notice at the top.
