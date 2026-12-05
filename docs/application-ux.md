# Application experience

The dev44 review covers the Android TV launcher, digital guides and the desktop installer. [Latest UX findings and local tests](ux-review-dev44.md)

Version 0.7.0-dev15 applies the task-oriented Live TV approach to the rest of Thuis. The TV interface is Dutch; this document describes the routes in English. Existing connections, app order, hidden Home apps, selected libraries and privacy preferences are retained.

## Findings and resulting structure

The previous settings screen exposed eighteen entries at once. Services, request services and catalogue setup appeared in several places. The wizard introduced preservation and debloat settings before the user could use the home screen. Some secondary settings closed all the way to Home, while others returned to a parent. Library selection showed every switch off when the stored empty selection actually meant all libraries. Hidden Home icons also vanished from the app drawer, making them hard to recover.

Settings now has seven destinations:

| Destination | Contents |
| --- | --- |
| Home screen and apps | Featured hero, continue/recent rows, Home app visibility, rearrangement and optional app recommendations |
| Services and libraries | Plex, Emby, Jellyfin, Live TV, requests and wider search |
| Motion and sound | Memory saving, animations, intro sound and intro preview |
| Screensaver | One entry to the system chooser, plus separate Thuis screensaver preferences |
| TV settings | The television's existing picture, sound and network settings |
| Advanced | Home routing, desktop cleanup preferences, retained functions, optional privacy filter and original launcher recovery |
| Help | Remote-control tips, the setup wizard and application information |

The app drawer shows every installed TV app. Hiding an icon affects Home; it does not remove the app from the drawer. **Customise apps** provides a visible entry to visibility and ordering, while the existing long-press rearrangement remains available. If every Home app is hidden, a recovery action opens app selection.

The hero's own preferences live together: source selection, source order, content choice, automatic rotation and video/audio previews. Disabled hero settings do not clutter the main Home preferences. The existing title-art slider and preview presentation are retained. Memory saving still suppresses previews; the dependent controls explain their disabled state.

## First use

Version 0.7.0-dev37 introduces a seven-step setup flow: welcome/language, media libraries, Live TV, search and requests, apps, Home layout and completion. Every connection is optional. The left rail shows progress; the right pane contains the choices for the current step. Continue, Previous and Finish setup later remain visible while longer content scrolls. The same controls support remote input and reduced-motion preferences.

Live TV distinguishes an IPTV account or M3U playlist, an antenna/cable/satellite input (including digital coax TV), and HDHomeRun/TVHeadend. Shared built-in inputs are discovered from the device rather than inferred from its brand. Access permission is requested only when selected. Recording setup exposes storage and stream-connection limits; tuner EPG and recording availability depend on the TV's input service. No stream or recording is started just by visiting setup.

The next steps expose Overseerr/Ombi and wider catalogue search, APKMirror browsing and Home app visibility, row ordering, featured titles, recap/trailer preferences, motion/sound and the screensaver. Store navigation includes an explicit return to setup. Back from a source form returns to its setup category, and successful connection returns to the Live TV step. Requests and installation keep their existing explicit review flows.

The final step explains the separate desktop workflow for setting the default launcher, optionally disabling the original launcher, applying cleanup choices and recovery. Completing the wizard does not apply those actions or guarantee permissions on a particular TV.

First run waits for native preferences, the end of the intro, a visible app and an available Home screen. A temporary modal or background launch postpones the offer instead of consuming it. A Plex-generated device identifier alone is no longer treated as evidence of an existing installation. The initial configuration is persisted before service clients are created. Wizard revision 2 migrates older step numbers once, preserves existing layouts and respects completed/deferred setups. An unfinished wizard resumes at its saved step; it can also be reopened from Settings → Help → Setup wizard.

## Browsing and search

The main navigation has one Library destination. Its source picker lists the connected libraries instead of repeating them all in the side rail. The library has two primary views: All titles and Collections. Genre/year/unwatched filters remain together; folders and refresh are under More. Empty states distinguish an empty library from a filtered selection and offer an appropriate recovery action.

Search keeps its remote keyboard and content-type filters. Catalogue setup is under Search options, rather than appearing as a content tab. Active type/source filters are shown beside results and can be cleared without deleting the query. A provider-only search does not mix in app results. Automatic wider discovery is the normal choice; manual sources and TMDB tokens are under Extra search settings.

Requests use this same Search view. Connected Overseerr/Ombi settings offer request status and connection management. Account sign-in is shown first; API-key sign-in is an explicit alternative. Series seasons use Thuis's remote-operated choice sheet instead of Android's default select control. Opening or reviewing a request does not submit it. The native one-use ticket and explicit final confirmation remain unchanged.

## Back, focus and feedback

Settings retain render routes and focus identities, not cloned forms or credential values. Back returns to the previous level and restores the selected control and scroll position. Optional service setup opened from a catalogue title can return to that title. Asynchronous responses do not replace a screen that has been left.

The all-libraries option explicitly indicates that all current and future libraries are included. Individual library switches reflect the effective selection. The last selected library cannot be disabled accidentally into an empty value that would re-enable all libraries; the interface explains how to disconnect a service instead.

The normal system screensaver has one chooser entry. Library-art, photos, clock and interval settings sit under Thuis-specific screensaver preferences. Google Photos continues to use the device's existing screensaver integration.

## Validation scope

Browser acceptance tests exercise complete remote-control journeys, stored settings, library selection, deferred setup, disabled dependent controls, explicit request submission, late responses and Back/focus restoration. Screenshots are rendered from application code at 960×540, 1280×720, 1920×1080 and 3840×2160. Existing intro, preview, title-art, search, request and Live TV suites remain part of regression coverage.

This iteration is developed and tested locally. It does not claim installation or physical-TV playback validation. It adds no display-mode or HDR override, changes no source credentials, submits no real media requests and performs no debloating or publication.
