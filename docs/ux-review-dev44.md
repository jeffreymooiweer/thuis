# Thuis UX review · dev44

The review covers the Android TV launcher and the desktop installer. The existing Home layout, remote navigation and artwork set are the reference design. Tests use synthetic channels, programmes, accounts and devices.

## Findings and changes

| Area | Finding | Change in this build |
| --- | --- | --- |
| Digital TV | A digital channel could play while the TV shared no schedule. On the previously tested Sony, the owner's own Programme Guide did have titles. | Broadcast listings take priority. **Additional guide** can fill empty time slots from a connected XMLTV feed. **Match channels** handles different names. A supported Sony input can open its installed Programme Guide directly. |
| Programme changes | A cancelled or moved broadcast could leave its old title in the grid. Removed channels could remain after a rescan. The guide still prompted users to scroll for more channels at the end of the list. | Refresh replaces the queried tuner window after a successful read. Channel changes reconcile the loaded portion of that input and the footer shows when the list is complete. Other sources and the selected channel keep their place. Foreground Home can refresh its digital listings when Android reports new data. |
| Large lineups | Channel IDs were converted to text one byte at a time with a formatting engine. Opening neighbouring guide pages repeatedly read the entire tuner channel list. IPTV quality grouping also repeated country detection and quality parsing for the same items. | The same IDs now use direct hexadecimal encoding. A short-lived, per-input channel snapshot is invalidated on a channel change or return to the launcher. IPTV grouping reuses the country and channel identities already computed for that list. The guide reuses its clock and date formatters. |
| Search and forms | “No results” could appear between a keypress and the start of a search. Hiding an app from Home could also hide it from an explicit search. Delayed focus restoration could interrupt typing in a newly opened form. | Search indicates pending work while a query settles. The Apps filter searches installed apps locally, including apps hidden from Home. Empty searches still respect Home visibility. Focus callbacks check that the original screen or control still exists and respect active text entry. The handoff to a secondary screen puts focus back into the page when an older WebView initially selects the side menu. |
| Desktop connection | An offline or missing TV could trigger the message to authorise on the television. After pairing, the app tried to focus an input while it was disabled. | Connection feedback distinguishes authorisation, offline/inaccessible devices and missing devices. A successful pairing moves focus to the connection address. A failed pairing clears the code and returns focus to the code field. |

## Feature coverage

| Feature family | What was reviewed or exercised locally |
| --- | --- |
| First use, language and accessibility | Seven-step onboarding, skipping and revisiting setup, the system language, direction of travel with a remote, focus restoration, switches and reduced motion. The new guide labels have Dutch and English copy. Other languages use the English fallback for new guide labels. |
| Home, Apps and Settings | Native Home and app rows, hiding and rearranging icons, navigating sizeable lists, the first Settings menu, return from a submenu and opening Android settings. Browser fixtures also cover intro phases, audio cues, artwork, hero and preview cancellation. |
| Libraries, search and watchlist | Plex, Emby and Jellyfin response contracts, library selection, on-screen keyboard, app-only search, late responses, result filters, details, collections, resume and watchlist navigation. |
| Discovery and requests | Library and catalogue matches, multiple copies, availability, person and title details, request-service configuration, errors and retry flows. Tests use fixtures in place of personal media accounts. |
| Live sources and sports | Digital tuner, Xtream account setup and country selection, M3U/XMLTV, network tuner parsing, favourites, channel quality variants, continuous guide and sports navigation. |
| Player, recording and storage | Native player controls, channel switching, now/next, guide-only lookups, recording scheduling, stream/storage errors and recovery. Tuner recording depends on the input's advertised capabilities. |
| Store, updates and advanced settings | Store browsing and pagination, APK package validation, update notification and installer states, display/motion, screensaver settings, DNS/privacy and launcher recovery. Updates and package operations use test responses. |
| Desktop setup and management | Connecting, pairing, inspecting, installing, choosing the Home app, backup/restore, optional cleanup review, protected packages and recovery. Desktop UI fixtures exercise the shared controls. The packaged application is tested on Linux. |

## How to verify digital TV

Open **Live TV settings → your digital input → Programme guide**. Start with **Digital TV only**. If the TV shares an incomplete schedule, select a provider in **Additional guide**. Open **Match channels** to match any missing or ambiguous station. The details of a supplemented programme show which guide provided it. Opening the channel continues to use the tuner. [Digital guide setup and signal research](builtin-tuner-guide.md)

The local provider test supplies a broadcast bulletin and a second guide with a conflicting bulletin and a later film. The broadcast bulletin wins, the later film appears under the tuner channel, and the same listing is available to the player and recording lookup. The test reassigns the Android row ID during a simulated rescan and checks the station mapping against the broadcaster's service identifiers. A separate case restricts access to the programme table while continuing to expose channels. Regional and time-shifted station names and overlapping schedules have dedicated checks.

## Local verification

A small test TV input service on the official Android TV 9 emulator published one digital channel and three scheduled programmes into the system TV Provider. The signed launcher showed all three titles and their half-hour time slots. No RF tuner or subscription was involved. Browser tests also cover an empty guide, a restricted programme table, an incoming listing change, a removed channel and manual channel matching.

The local suites covered 193 Android test cases, 26 Java suites, 158 JavaScript tests and the 27 standard browser suites. Further checks exercised Home performance, programme metadata, recording controls, switches, source settings and the native Linux installer. The ID-formatting comparison used 5,000 channel identifiers over seven runs on the development computer. All identifiers matched the previous implementation. Median time for this operation went from 262 ms to 5 ms. A complete screen also performs other work, including querying the provider and drawing its contents.

On the Android TV 9 emulator, Search, Live TV, Store and Watchlist each returned to Home with one Back press and the same launcher process. Three quiet runs timed the handoff from the Home action to Android's visible Search frame. After a launcher process restart, the median was 365 ms (337–421 ms). Reopening Search in the same process took 31 ms (30–34 ms). The first WebView after installing the APK took 11 seconds in a separate run while the development computer was also building packages. The native Settings menu does not start that WebView. These measurements describe the emulator and exclude the physical remote and TV display.

Real signal coverage depends on the antenna or cable service. Hardware playback, audio, HDMI integration and standby recording depend on the receiver and its firmware. The Android 9 emulator exercises remote navigation without a radio-frequency tuner. Linux is the native desktop test platform for this build. Windows and macOS share the renderer and connection code.
