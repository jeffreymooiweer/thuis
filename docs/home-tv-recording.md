# Television on Home and programme recording

Development build: **0.7.0-dev29**, 1 November 2026. Installed in place on the owner's Sony after explicit permission, including the previously local dev28 changes. Publication remains paused.

## Home experience

- **Now / Nu** contains up to ten current broadcasts. Favourites have priority. Focusing a tile shows its channel, programme, times, description and available artwork in the hero. After the normal focus delay, a supported IPTV/network stream plays in the native video surface. Enter passes the same player and connection to the full-screen Live TV activity. A transfer that is not claimed expires after five seconds.
- **Today / Vandaag** selects up to twelve upcoming programmes on the current local calendar day, then displays only candidates with a verified landscape image. The selection prioritises favourites, evening broadcasts and film/drama/documentary/sport categories, with title deduplication and at most two programmes per channel. This is a transparent local ranking, not a national editorial recommendations service. The row is not a full schedule; it stays hidden if no candidate has suitable artwork.
- Opening a future programme offers **Watch channel**, **Record programme**, and a trailer when one can be matched. Watching the channel opens what is currently airing; it does not claim to play a future broadcast.
- The programme sheet in the existing TV guide uses the same recording action and confirmation flow.
- Live TV settings contain **Television on Home** and **Recordings**. The Home rows and external metadata lookup can be switched off independently. Select a source there; its existing country selection and lineup are used.

The current Home feed uses one selected standalone source: Xtream, M3U/XMLTV, HDHomeRun, TVHeadend or a shared Android tuner. A connected Plex/Emby/Jellyfin guide that hands playback to its own app is not yet a Home feed source. Merely installing NLZIET or another TV app does not expose that app's private streams or guide.

The feed checks up to 24 visible channels from the first 48 indexed channels, prioritising favourites and saved ordering within that set. On a cold Xtream source, it warms at most two categories, without consuming the guide's scrolling cursor. This bounds startup work; it intentionally does not crawl every channel in a large subscription. The row refreshes approximately every three minutes. Provider EPG gaps can result in fewer cards or no row. International behaviour follows the selected lineup, Unicode titles and the device's local time zone; it does not promise complete programme metadata for every country.

## Metadata research and implementation

The provider's EPG remains the authority for channel identity, broadcast time, episode information and broadcast-specific descriptions. The parser now retains XMLTV landscape images, language and zero-based `xmltv_ns` episode numbers, plus Xtream backdrop/image/cover fields, year, season, episode and subtitle. Programme images are proxied through native image handling. Stream addresses and credentials stay outside the WebView. See the [XMLTV format](https://github.com/XMLTV/xmltv/blob/master/xmltv.dtd).

Missing artwork and descriptions, and trailers for Today, are looked up through the existing connected discovery catalogue: Overseerr, a user-configured TMDB token or Ombi. Search tries the broadcast language, app language and English within a bounded request budget. Matching recognises explicit edition/episode suffixes, supplied subtitles, aliases, original/local titles, country and network. A film's supplied year distinguishes remakes; an episode's year no longer has to equal the series premiere year. Unresolved identity conflicts remain unresolved. A matching title in the linked media library can supply an in-hero trailer; a catalogue YouTube trailer opens through YouTube. Metadata lookup never submits a media request.

[TMDB supports localized metadata](https://developer.themoviedb.org/docs/languages) and [episode details](https://developer.themoviedb.org/reference/tv-episode-details). When season and episode numbers are known, Home can retrieve the matching still and description through TMDB or Overseerr's documented season endpoint. Ombi continues to supply series/movie metadata; Home does not invent an unsupported Ombi episode endpoint. These provider paths are validated against response fixtures; this change has not been tested with the owner's authenticated Overseerr connection. The existing TMDB attribution remains applicable. There is no bundled shared API key.

[TVmaze's public API](https://www.tvmaze.com/api) provides show search, alternative titles, image galleries, external-ID lookup and episode stills without a personal key. Home checks candidate identity rather than accepting its first fuzzy search result. Known wrong-country news is rejected. Dev28 no longer substitutes portrait posters into the Home TV rows. A verified original series title from TVmaze can trigger a second catalogue artwork lookup, while conflicting external IDs remain rejected. Clickable attribution remains in programme details. TVmaze data is CC BY-SA, separate from Home's MIT-licensed code. Its country schedules do not replace the user's EPG.

Programme metadata now survives process restarts: up to 256 entries/4 MiB, fresh for seven days when artwork is found and one hour for a missing result. Old results can remain visible while refreshing, up to 30 days. Keys separate language, country, channel, episode and connected-catalogue credentials (hashed locally). Temporary failures are not saved as permanent misses. Public API responses have an 8 MiB cache; downloaded TVmaze images remain limited to 20 MiB/100 entries. Disabling extra artwork also prevents error-triggered lookups.

Now and Today share two enrichment slots, prioritising the focused card. New images patch existing DOM nodes, preserving focus, horizontal scroll and live preview. A lookup stops starting extra work after 20 seconds or 18 requests; a request already in progress is governed by its transport timeout. Failed images try a saved alternative, with a bounded retry. This is background work, not a prerequisite for opening Home.

### Landscape images and local live frames (dev28)

The UI checks actual decoded image dimensions before exposing programme artwork: at least 320 × 160 pixels and an aspect ratio from 1.3 to 2.5. Three bounded image checks run concurrently. An exact episode still can retain its series backdrop as an alternative. Failed, square and portrait pictures are excluded. Today cards appear progressively without replacing focused DOM nodes; an empty Today shelf remains hidden. Now cards stay watchable even before an image is available.

For Now, `LiveFrameCapture` uses [Android PixelCopy](https://developer.android.com/reference/android/view/PixelCopy) on the already-playing Home preview SurfaceView, 700 ms after its first frame. It creates a small JPEG on a background worker. No additional channel, stream connection or decoder is opened to populate thumbnails. The cache is filled only after that programme has played in the Home preview; merely opening the Home screen does not capture every channel. Good external artwork keeps priority. Protected/invalid surfaces are not bypassed; empty or flat frames get at most two retries.

Frames are keyed by source, channel and exact programme start/end, expire when the programme ends, and are bounded to 40 files / 8 MiB. A programme boundary refresh drops obsolete cards. Channel changes, navigation and backgrounding invalidate in-flight copies; cancellation still releases queued PixelCopy bitmaps. The local frame cache also works when external metadata lookup is disabled. Native PixelCopy behaviour on the Sony decoder has **not yet been hardware-tested**.

When preview video enters its quiet state and the shelves disappear, the full description replaces the usual line clamp. Ordinary descriptions fit beside the preview; unusually long text scrolls slowly after a five-second reading pause. Navigation restores the original compact description and position. Auto-scrolling follows the existing animation preference, and the detail screen remains available for reading with animations disabled. Browser checks at 540p, 1080p and 2160p are layout checks only; no Android display mode is changed.

### Dutch artwork source investigation (1 November 2026)

Read-only requests checked public programme pages and the actual dimensions of their referenced image files. The source investigation used no TV, provider credentials, private NLZIET service or authenticated broadcast video. This demonstrates available imagery, not permission to redistribute a complete image catalogue. Dev29 adds the limited link-preview adapter described below; the official metadata API routes still require separate access.

| Public programme source | Verified example | Actual picture size | Observation |
| --- | --- | --- | --- |
| [NPO Start](https://npo.nl/start/serie/first-dates) | First Dates | 1200 × 675 | Landscape programme artwork, despite the missing TVmaze backdrop |
| [NPO Start](https://npo.nl/start/serie/nos-journaal) | NOS Journaal | 1200 × 675 | General programme image; not a frame from tonight's news |
| [NPO Start](https://npo.nl/start/serie/nos-studio-sport) | NOS Studio Sport | 1200 × 675 | General programme image |
| [KIJK](https://www.kijk.nl/programmas/urk) | Urk! | 1200 × 627 | The programme and checked episode page share the same image |
| [KIJK](https://www.kijk.nl/programmas/hart-van-nederland-vroege-editie) | Hart van Nederland — Vroege Editie | 1200 × 627 | Explicit landscape editorial image |
| [TVgids.nl](https://www.tvgids.nl/informatief/bureau-groningen) | Bureau Groningen | 615 × 400 | Wide photo on the programme listing; specific episode association must be preserved |
| [TVgids.nl](https://www.tvgids.nl/nieuws-actualiteiten/rtl-nieuws/lineair) | RTL Nieuws | 615 × 400 | Wide programme photo |
| [TVgids.nl](https://www.tvgids.nl/amusement/first-dates/lineair) | First Dates Nederland | 615 × 400 | Wide photo with broadcaster/photographer attribution |
| [TVblik](https://tvblik.nl/first-dates) | First Dates | 200 × 150 | The checked picture is too small for the current tile quality threshold |
| [BNNVARA](https://www.bnnvara.nl/firstdates) | First Dates | 1920 × 1920 | The checked social-sharing image is square, so it is not a landscape solution |

The recommended Dutch integration candidates are:

1. **NPO Metadata Hub:** official [metadata documentation](https://docs.dev.metadatahub.bijnpo.nl/introductie/welkom/) includes programmes, episodes, broadcasts and images. The [Picture Service CDN](https://docs.dev.metadatahub.bijnpo.nl/handleiding/developers/picture-service/) is public and supports bounded image variants and caching. Finding the correct picture through the metadata APIs requires an [OAuth API client from NPO](https://docs.dev.metadatahub.bijnpo.nl/handleiding/developers/authentication/). A public image URL is not anonymous access to the metadata catalogue. The CDN preserves aspect ratio, so requesting 640 × 360 does not turn a portrait into a landscape image.
2. **Talpa Video Feed:** [official partner documentation](https://partnerportal.talpanetwork.com/documentatie) exposes programme/series identity, thumbnails, broadcast dates and availability/expiry dates, with series and channel filters. An API key from Talpa's distribution team is required. This is a video catalogue, not a complete future TV guide; the EPG must remain authoritative. No API key has been requested or borrowed.
3. **TVgids.nl / Bindinc:** verified public pages show useful coverage of Dutch programmes missing from international artwork databases. [Bindinc describes its Talpa metadata workflow](https://www.bindinc.nl/cases/metadata-32-faster/?lang=en) and [metadata enrichment services](https://www.bindinc.nl/solutions/?lang=en). No documented anonymous redistribution API was established. TVgids.nl's published footer reserves text/data mining. A supported metadata/feed arrangement needs to be established before shipping a bulk scraper. The limited private-build link previews below do not claim that arrangement or an official API connection.

### Dev29: bounded Dutch programme link previews

The existing **Programme pictures and descriptions** option also enables Dutch artwork lookup. For a missing or rejected programme image, Home can read the public [Open Graph](https://ogp.me/) preview of one matching NPO Start or KIJK programme page, or a curated TVgids.nl programme path for RTL/L1. It does not crawl schedules, indexes or complete catalogues, execute scripts, collect accounts, or retrieve broadcast video. No pictures or page contents are bundled in the APK. External lookup remains optional; local-only metadata mode prevents these requests too.

Matching requires a recognised Dutch channel family, a non-conflicting country, an exact normalised programme title, a matching canonical URL and an image on the source's expected public CDN. Known news/edition variants are handled without renaming the provider's broadcast title. A general programme photo is never described as an exact episode still. Exact catalogue episode images retain priority unless the UI reports them broken. A valid Dutch photo skips unnecessary generic TVmaze image searches. The EPG remains authoritative for times and broadcast descriptions.

Each page lookup has a byte limit, timeouts and a redirect limit. Redirects cannot change programme identity; image redirects stay on the expected HTTPS CDN host. HTTP failures, consent/login pages, soft 404s, title mismatches, placeholders and portrait pictures fall back to the existing catalogue/live-frame paths. Only extracted preview fields are cached (24-hour freshness, bounded API cache); images use the existing 20 MiB/100-file local cache. Metadata results without pictures expire sooner than successful artwork results. Page layouts and URLs can change, so this is a best-effort source, not a guaranteed provider feed. Public distribution remains paused; API/feed terms and image rights need a separate review before a broad public release.

The production Java adapter was tested against **22 real Dutch programme pages**: 21 returned a verified image, and all 21 image files decoded with suitable landscape dimensions. These include First Dates, NOS Journaal, NOS Studio Sport, NOS Jeugdjournaal, Nieuwsuur, EenVandaag, BinnensteBuiten, De Slimste Mens, Urk!, Code van Coppens, Vandaag Inside, Hart van Nederland, Shownieuws, RTL Nieuws, RTL Weer, EditieNL, RTL Boulevard, Bureau Groningen, Hitster, Nederlands Domste and L1 Nieuws. BEAU's checked page returned a placeholder, correctly rejected. This is a diagnostic sample, not a coverage percentage for Dutch television. Browser screenshots use test schedules with the actual returned public pictures. Evidence: `test-results/dutch-artwork/`.

The authorised Sony check then verified the real current guide: wide images for NOS Journaal, Topdoks, RTL Nieuws, Urk! and other programmes, live playback in the hero, and a captured video frame replacing the previously blank RTL 5 programme tile. The frame was still displayed after entering the full live player and returning to Home. No recording, display-mode change, Google-service change or reboot was performed.

### Earlier dev27 public-source validation

A read-only integration probe used actual TVmaze responses for eleven titles across NL, GB, DE, FR and US. Artwork coverage rose from **2/11 to 8/11** compared with the previous literal-title matcher, without using a TMDB/Overseerr account. This is a small diagnostic sample, not a coverage claim for all broadcasts.

| Programme | Old | New |
| --- | --- | --- |
| Shownieuws — late editie | Missing | Programme image |
| Hart van Nederland — late editie | Missing | Landscape image |
| NOS Journaal 20.00 uur | Missing | Programme image |
| BBC News at Ten | Image | Landscape image |
| Tatort — Folge 3 | Missing | Landscape image |
| Koh-Lanta — Épisode 3 | Missing | Poster |
| RTL Nieuws — Laat | Missing | Missing |
| L1 Nieuws | Missing | Missing |
| NOS Studio Sport Voetbal | Missing | Missing |
| Dirty Business | Image | Landscape image |
| CSI: Crime Scene Investigation S01E03 | Missing | Exact episode still |

For example, fuzzy RTL Nieuws searches returned unrelated Irish RTÉ programmes; these were rejected. Images in public catalogues can also be old. No current source was established for every Dutch regional/news programme. Connected TMDB metadata is tried first, but its real additional coverage was not measured here. API evidence and browser captures of the actual returned artwork are in `test-results/programme-metadata/`. The browser checks use test schedules, not the owner's current channel guide.

[NLZIET's guide documentation](https://help.nlziet.nl/hc/nl/articles/19478338438033-Tv-gids) explains live/upcoming programmes, programme details and direct channel opening, and states that guide information comes from the channels. This and the user's earlier NLZIET screenshots informed the navigation. No verified public redistribution API or specific upstream artwork vendor was established. Home does not scrape the signed-in NLZIET service, copy its database, or record its protected player. The NLZIET app was not opened on the TV during this task.

## Dev30: Home rows, remote navigation and idle picture loading

**Settings → Home screen and apps → Manage Home rows** is the single list for row visibility and order. The apps row is always configurable; library rows appear when Plex, Emby or Jellyfin is connected; television rows appear when a local TV source is connected. Supported installed-app recommendation rows join the same list. Disconnected sources keep their saved preferences, and empty rows are not displayed on Home. If every row is disabled, Home offers a direct route back to this list and the apps screen.

Each row has an on/off control and one slim **⋮** handle. Press OK on the handle to pick up the entire highlighted row, move it with Up/Down, and press OK to save. Back cancels the move without closing the list. The row animates to its new place, stays in view, and cannot wrap past either end. Holding OK cannot pick up and immediately drop it. Other setting controls are unavailable only while a row is being moved. The list honours the animation and memory-saving settings, including RTL layout. Row order is stored in the existing local configuration/export format; no migration or account is required.

Home's disappearing-app animation follows the chosen row order: apps collapse only when they are above the selected media row. Held horizontal navigation stops at the first/last tile. Opening the sidebar from the leading edge requires releasing the key and pressing it again. The trailing edge never jumps to another row. Search keyboard direction follows RTL layout, and returning to a tab bar restores the previous tab.

Programme photos are fetched independently of video streams and use the existing image cache. **Live TV settings → Television on Home → Preload live pictures** additionally fills missing Now thumbnails during idle Home use. This currently supports Xtream accounts whose fresh authentication response explicitly reports zero active connections and a positive connection limit. Unknown capacity, another local stream, or a busy subscription skips the work. Provider status is a point-in-time observation; Home cannot reserve a connection atomically against other devices or apps.

Only one silent background snapshot runs at a time. It starts after an idle delay, checks programme identity/time and the persistent cache again natively, and does not wait for unrelated slow Today metadata. A low-priority decoder renders a small texture beneath an opaque cover; there is no visible preview surface, audio playback or display-mode switch. Input, navigation, a visible preview, loss of activity focus, app pause and configuration changes stop the job. Foreground watching or recording preempts the background lease before checking/claiming its own connection. Timeouts and retry cooldowns bound failures. Standby, low-RAM devices and memory-saving mode skip sampling entirely. HDR, Dolby Vision, DRM, black frames and unsuitable aspect ratios are not cached by this new background path. The existing visible-preview path remains separate.

A successful frame uses the existing programme-bound cache (40 files / 8 MiB), and the provider connection is released before compression/cache IO. Texture capture uses Android's [TextureView](https://developer.android.com/reference/android/view/TextureView); background track preferences use [Media3 track selection](https://developer.android.com/media/media3/exoplayer/track-selection). These APIs do not guarantee that every TV decoder/provider will produce a usable background image. This new decoder path is locally built and tested for scheduling, cancellation, budgeting and configuration, but has **not yet been exercised on the physical TV**. Dev29's visible PixelCopy capture remains the hardware-verified path.

## Local recording

1. Open a programme in Today or the guide and choose **Record programme**.
2. Choose **Recording settings** if storage has not been selected. Use TV storage or Android's folder picker for a writable folder/USB drive. TVs without a document picker can use internal storage.
3. For future recordings, allow exact alarms if Android requests it. Confirm the specific programme.
4. View, cancel, play or delete recordings under **Recordings**. Cancellation of an active recording retains the saved portion. A retry creates a separate job so it cannot overwrite an earlier partial recording.

Schedules persist atomically and contain channel/source IDs and broadcast times rather than playable URLs. Before scheduling, native code looks up the programme again in the source guide, checks its end time and duration, and checks overlapping jobs. The development limits are seven days ahead and twelve hours per programme; the actual schedule horizon is limited by the provider's EPG.

At start time, a foreground service resolves the channel again and claims one connection. Home's preview, live player and recorder share an account-level connection budget. Xtream recording also checks the provider's current reported connection count and limit. For sources without an account API, the user selects the subscription/tuner limit (one to eight; default one). Home cannot reliably detect streams opened by every other app or device. A busy source produces a visible failed recording; Home does not silently interrupt someone else's stream.

The recorder copies unencrypted direct MPEG-TS or muxed MPEG-TS HLS without transcoding. It currently rejects encrypted HLS, fragmented MP4, byte-range HLS, separate-track HLS and other unsupported formats. It does not bypass DRM. Internal storage has a free-space guard, each recording has a 32 GiB limit, and write errors preserve any saved portion. This is programme recording, not a continuously maintained timeshift buffer. Storage chosen for a future job is retained for that job; changing the default affects new schedules.

Folder access uses [Android's Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files) and persisted grants rather than broad filesystem permissions. Internal recordings are app data and are removed if the app's data is cleared or the app is uninstalled. USB availability and its filesystem's own size limits still apply.

For a built-in tuner, recording is attempted only when the input advertises `canRecord`. It uses `TvRecordingClient`; the manufacturer's input service owns the recording file and storage. Android documents this division in [Support content recording](https://developer.android.com/training/tv/tif/content-recording). Some OEM tuners do not expose recording or channel access to third-party apps. Their capabilities need device testing; Home does not advertise a universal tuner recorder.

## Standby findings

The default is recording while Android reports the TV as interactive. **Try recording in standby** is an explicit experimental option. Exact wakeup alarms, a foreground service and a partial CPU wake lock are used; the panel is not deliberately switched on. Schedules are restored after boot, app updates and clock/time-zone changes. Missed jobs and interrupted recordings remain visible, with recoverable files retained.

[Android alarm documentation](https://developer.android.com/develop/background-work/services/alarms) supports timed wakeup work outside an activity's lifetime and describes the permission needed for exact alarms. That is not a guarantee against OEM deep standby, loss of networking, USB power removal or a force-stopped app. [Android's Doze documentation](https://developer.android.com/training/monitoring-device-state/doze-standby) describes additional CPU/network restrictions; TV standby behaviour must be measured separately from phone Doze. A powered-off or unplugged TV cannot be relied on to record.

For recording independent of the TV's power state, a backend DVR is the stronger next step. [TVHeadend's DVR API](https://docs.tvheadend.org/documentation/development/json-api/api-description/dvr) provides event-based recording creation, job status and cancellation, with recorder permissions. A NAS/server can remain available while the TV sleeps. This backend delegation was researched but is **not implemented** in this build; TVHeadend currently uses the same local stream recorder as other network sources.

## Local validation and remaining device checks

- Browser journeys in Dutch and English cover row navigation, preview-to-live Enter, storage selection, confirmation, cancellation and recording from the guide, at 960×540, 1920×1080 and 3840×2160 browser layouts. These are layout tests, not display-mode changes.
- JVM/Android tests cover calendar dates and DST across five time zones, bounded highlights, ambiguous metadata, private artwork URLs, subscription limits, overlap conflicts, alarms, persistent storage, recovery, safe errors and retry preservation. The service lifecycle is exercised with a loopback stream, including standby refusal, a busy subscription, missed jobs and cancellation after bytes have been written.
- Native handoff tests assert player identity, one retained connection and automatic release of an abandoned transfer. They do not simulate a TV decoder or prove a visually gapless hardware surface transition.
- `tests/recording-copy.py` serves generated H.264/AAC test video over loopback, records direct TS and HLS through the production copier, compares every saved byte, and decodes 100 video frames from each output. OpenCV's decoder was used because the existing static ffmpeg 7.0.2 binary crashed while probing even the unmodified source TS. ffmpeg successfully generated the fixtures; no provider account was used.
- Existing home-cinema, preview-fade, live-TV, live-UX, continuous-guide and configuration browser suites pass. Language key/placeholder checks pass; the new copy is reviewed in Dutch and English, with explicit English fallbacks for other languages.

The authorised dev26 smoke check verified visible Home rows, live preview and the preview-to-player transition. Dev27's separately authorised installation verified the updated artwork and programme details. Frame-level picture/audio continuity, provider-specific recordings, USB permission persistence, real alarm timing through standby/reboot, OEM tuner recording and saved-file playback still require hardware verification.
