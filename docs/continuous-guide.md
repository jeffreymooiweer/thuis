# Continuous guide and sports

Open **Live TV → Guide** for a continuous channel list. The former Previous/Next channel pages and per-source Load more buttons are removed. Remote up/down continues across loaded batches, retaining the selected channel when programme metadata arrives. Earlier / Now / Later still select the three-hour time window; available dates depend on the provider's schedule.

## Loading and navigation

Channel names load on demand in batches of 48. Opening the ordinary guide does not crawl the entire index: another batch is requested near the end of the visible rows. Explicit search, group/favourite filters and the Sports view can continue indexing to discover matches outside the loaded part. Only rows near the visible viewport are rendered, plus the selected row when needed. This keeps a large channel list from creating thousands of buttons or loading all channel logos at once. The selected country's enabled categories, regional order, hidden channels, pins and favourites still apply.

Programme requests prioritise visible channels, at most 12 channel IDs per request. The guide uses one channel-index request and one programme request at a time. Searching programmes or opening Sports progressively loads relevant schedule metadata beyond the viewport. Channel-name search covers the loaded index immediately; programme search cannot find information the provider has not supplied or which has not arrived yet. Empty EPG is never treated as evidence that a channel is offline.

Xtream accounts fetch at most one provider category per index step, prioritising general categories before large sports/event collections. Available channels are returned before the other categories are requested. Country order and quality variants are reconciled through incremental updates and stable IDs. Reopening the guide reuses the in-memory index; playback can extend the same country list as the viewer reaches its end. A failed category preserves the available channels and can be retried with Refresh.

Xtream, Plex, Emby, Jellyfin and Android TV listing integrations distinguish index-only requests from selected-channel programme requests. The 48-row presentation batch is not a promise of server-side pagination: M3U and HDHomeRun return whole list documents, and an Xtream category is itself an atomic provider response. Those integrations still need to fetch that document/category before its first rows can appear. XMLTV is a bounded source document: it is fetched and cached by the native source integration, rather than downloaded separately for every visible row. TVHeadend likewise retains its bounded native EPG cache. Backend permissions and channel availability remain authoritative.

The browser programme cache retains up to 12,000 entries per source. Channel-index loading stops with an explicit warning at the 20,000-per-source or 50,000-combined guard; choose a smaller country/source selection for larger accounts. Existing provider limits still apply. Interrupted requests retain already loaded channels and offer Refresh/Retry. Leaving Live TV stops new batches; obsolete replies cannot replace the current country or source selection.

Channel lists and displayed logos also survive app restarts through a bounded disk cache for standalone TV sources. See [cache lifetime, privacy and supported sources](live-tv-cache.md). Programme schedules continue to refresh separately.

## Compact sport bundles

**Sport bundles** is on by default, with one toggle under **More → Settings → Channels and zapping**. Recognised temporary/event channels are grouped by source, country and network. Expand a bundle to browse its channels. The Sport view collects scheduled events across the selected sources and countries. Bundling changes presentation only; it does not merge stream identities or remove channels.

Recognition combines explicit Extra/Event/PPV/feed labels with dense numbered families. Initial network patterns cover Viaplay, ESPN, DAZN, Sky Sports, beIN Sports, TNT Sports, Ziggo Sport, SuperSport, TSN, Sportsnet, Eurosport, Discovery+, Optus Sport and Sport TV. Protected main-channel patterns keep familiar permanent channels such as ESPN 1–4, Viaplay TV/TV+ and named Sky Sports channels outside automatic bundles. Small ambiguous families remain regular channels. Favourite and pinned channels stay outside collapsed guide bundles.

Provider naming varies, so classification is deliberately reversible. Open any channel and choose **Channel options → Sports channel presentation → Automatic / Keep as a regular channel / Place in an event bundle**. The override is local and persists in launcher configuration. Turning bundles off restores the flat guide. This is an initial heuristic, not a complete worldwide broadcaster catalogue.

## Sports view

The **Sports** tab offers current programmes, upcoming programmes and channels whose programme is unknown. The channel selector holds source, country and favourite choices shared with the guide. Its **Choose sport** action opens time/status, sport, competition and network filters. Unknown channels collapse into expandable network groups in the All events view and can be shown individually through the Programme unknown filter.

Status comes from EPG timestamps, not a stream probe or a guarantee that the event is actually live. An overrun, a replay or a provider error can make schedule information inaccurate. Unknown information remains reachable and nothing stops playback when the scheduled end time passes.

An explicit event identifier, or a strongly matching fixture title with the same country, sport, competition and exact start/end times, can produce one card with several viewing options. Generic titles such as Live football are not sufficient. Replays/highlights and differing times stay separate. Each option still opens its original channel; audio language, camera feed and existing stream-quality choices are retained. Provider data may not identify a language or camera, so Thuis displays the supplied channel name rather than inventing one.

## Zapping

Compact sport controls how networks appear in the browser and zap order. A separate schedule filter defaults to **All channels**. **Skip upcoming extra events** omits only recognised event channels with a positively known future programme when starting playback. Unknown channels, permanent channels, favourites, pins and the currently playing channel remain accessible.

This preference takes a schedule snapshot when Watch now opens the player. It does not change the source lineup, stop an overrun, or periodically switch the current stream. Reopen playback from the guide to refresh that snapshot. The native player now shares the compact-sport policy. Its channel browser shows one row per event network; OK opens the individual feeds, and Back/Left returns to the bundle. Main channels, favourites, pins, source/country boundaries and manual corrections are preserved. Channel-up/down uses one representative per bundle outside the bundle, and visits individual feeds while the bundle is open. Turning compact sport off restores the flat list. No stream is stopped based on a schedule timestamp.

Playback controls use smaller title text and icons without per-button captions. One context hint names the focused action in Dutch. Accessible button names remain available to screen readers. The bottom gradient is limited to the lower portion of the picture; video surfaces and display modes are unchanged.

## Validation and limits

Local acceptance covers a 2,400-channel browser fixture, remote movement across former page boundaries, limited DOM/EPG work, full-index search, combined provider identities, failed-page recovery, alternate event feeds and unknown programmes. Layout screenshots are checked at 540p, 1080p and 2160p browser viewport sizes; these tests do not change Android display modes.

Pure model tests exercise 20,000 channel records, grouping boundaries, country/source separation, persistent manual corrections and zap exclusions. Android integration tests verify that a 600-channel Xtream index makes no per-channel EPG calls, a selected two-channel request fetches only those two guides, and playback keeps the full country lineup. Host Android tests and lint do not certify every physical TV or IPTV provider. The dev12 follow-up tests first-category delivery, no idle index crawl, incremental ordering/deduplication, failure recovery and native bundle navigation. The dev11 follow-up fixes Android bridge admission for the new guide requests. Guide loading has been checked on the owner's Sony TV; see [validation](validation.md) for the boundary missed by the initial dev10 tests.

The underlying broadcaster distinction is documented by [ESPN Extra](https://espnnl.zendesk.com/hc/nl-nl/articles/360020515540-Waar-vind-ik-de-uitzendingen-van-ESPN-Extra) and [Viaplay TV/TV+](https://help.viaplay.com/nl/viaplay-tv-viaplay-tv/). These references explain product types; they are not used as a live channel database.

The navigation labels above are explained in English; the current Live TV interface uses Dutch copy. See [Live TV UX](live-tv-ux.md) for the exact routes.
