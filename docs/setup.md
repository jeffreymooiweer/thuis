# Setup and integrations

## Desktop installation

Install the official [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) and make `adb` available on PATH, or choose its executable in the installer. Enable developer options and debugging on the TV using its manufacturer's instructions. Use USB or a trusted local network. Approve your computer on the TV. Android wireless pairing, when offered, uses a pairing address/code followed by the separate connection address.

1. Connect and inspect the device in Thuis Installer. Review the OS, WebView, original Home application and available route.
2. Install and open Thuis. The bundled APK checksum is checked before installation.
3. Complete or skip the wizard. All settings can be revisited.
4. Choose **Keep original launcher** (the default) or **Disable original launcher**. The second choice shows **Replace original launcher**, which opens a review before any change. Confirm the named launcher to proceed. The installer opens Home first, saves recovery information and disables only the reviewed launcher for the current TV user. Keeping the original launcher uses native Home selection or the separate, optional Google TV Home-button integration. When replacing Google TV on firmware with an enabled Google setup package, the review explains that Home's automatic startup helper is required. The installer enables and verifies this helper before disabling Google TV. It leaves the Google setup package enabled; no additional Home-button checkbox is required.
5. Open **Clean up** to choose a preset or select apps manually, review the proposed changes and apply them. Presets never enable **Disable original launcher**.
6. Use **Restore → Restore original home screen** to re-enable the replaced launcher and make it the home screen again. Home and its media connections remain installed. Recovery is tied to the device, Android user and saved state.

The desktop companion does not bundle an ADB binary and does not download one automatically. Turn off debugging when you no longer need management access.

### Zorin OS / Ubuntu desktop package

For a 64-bit Intel/AMD Zorin OS computer, use the `.deb` desktop package. Open it in the Software app, choose **Install**, then start **Home Desktop** from the application menu (**Thuis Desktop** when the desktop language is Dutch). The menu entry follows the system language; the language inside the app can still be selected independently. Zorin documents this flow in its [app installation guide](https://help.zorin.com/docs/apps-games/install-apps/).

The package installs the desktop companion and includes the launcher APK. It does not connect to or change a TV during installation. Android Platform Tools are still selected in the app if a working `adb` is not already available. Follow the connection guide, install or update Home on the TV, then explicitly choose launcher replacement and any cleanup changes.

Build native Linux packages with `node node_modules/electron-builder/cli.js --config electron-builder.linux.cjs --linux --x64 --publish never` from `desktop/`. The extra configuration keeps stable application/storage IDs, adds translated menu names and uses the packager's Linux sandbox/AppArmor integration. The `.tar.gz` archive is also available for manual extraction. These are private development packages until publication is approved.

## First-run TV setup

On a clean installation the wizard opens automatically after the intro. If a system dialog or another screen delays it, it waits until Home is available. An interrupted wizard resumes after relaunch; completed or deferred setup does not automatically restart after an update. Open **Settings → Help → Setup wizard** to revisit it.

The seven steps cover language, Plex/Emby/Jellyfin, television sources and recording options, Overseerr/Ombi and catalogue search, the app store and app visibility, Home rows and previews, and completion with desktop guidance. Skip any connection you do not use. All choices remain available in Settings. Digital TV via coax is under **Antenna, cable or satellite**; shared inputs and guide access vary by television. The wizard does not replace the launcher or apply debloat changes; those choices remain in the desktop application.

## Media libraries

Plex uses its normal link-code sign-in. Select the libraries you want. Emby and Jellyfin accept a server URL and user account; Jellyfin also offers Quick Connect when enabled by the server. HTTPS is recommended; local HTTP servers are accepted. Credentials and sessions stay in native encrypted storage on the TV, not in portable configuration backups.

Choose Settings → Home screen and apps to enable the hero, then Featured on Home to choose its sources. Sources alternate rather than giving one provider all the slots. Recent and continue-watching rows can remain visible with the hero disabled. Source permissions, server settings and media metadata determine what is available.

Previews use a bounded recap or a server-provided trailer. Missing trailers leave the artwork visible. Thuis does not scrape YouTube or bypass service restrictions. Emby may require Premiere/server capabilities for transcoding; unsupported media can be opened in the provider's app. Jellyfin client handoff opens the item's details; Emby's main Android client accepts an item URI. Older clients can fall back to opening the app. Match the selected client server/account to the connection used in Thuis.

## Live TV

The Live TV interface is currently Dutch. This guide uses English descriptions; [the UX guide](live-tv-ux.md) lists the exact interface labels.

Add sources in Settings → Services and libraries → Live TV:

- **IPTV account (Xtream):** your provider server URL, username and password. Choose whole countries or **All**, with a separate advanced view for individual provider categories. A partly selected country is marked accordingly. Change the enabled countries later in the source settings; the guide's channel selector chooses which country to browse. Each provider category loads on demand, and visible programme information is fetched in bounded batches. The time horizon depends on the provider. Thuis does not download a full M3U/XMLTV for this connection.
- **M3U playlist:** your M3U playlist and optional XMLTV guide. Optional authentication and stream format are under **Extra connection options**. Use sources you are entitled to access. Credentials and stream URLs are kept out of browser configuration and exports.
- **HDHomeRun:** the tuner address, reachable on your network. Channel availability and protected channels depend on the tuner/subscription.
- **TVHeadend:** the server address and an account with the required channel/stream permissions.
- **Android TV tuner/input:** uses Android's shared TV input and channel framework. Some manufacturers reserve tuner access for their own TV app. If access is unavailable, Thuis offers the existing TV app instead.
- **Media-service guide:** Plex, Emby or Jellyfin live listings where the connected service offers them. Playback may hand off to that service's app.
- **TV apps:** select installed apps for the Live TV section. Installing an app does not make its private channel guide accessible to Thuis.

All sources combines the selected country lineups or categories from enabled sources. Channel names load automatically into one continuous guide; programmes load near the visible rows. Search covers channel names, groups and progressively loaded programme information. Hidden channels, favourites and custom ordering apply across guide views. Channel identities retain their source, so duplicate numbers from different providers do not open the wrong channel. Reset channel layout in Live TV settings restores hidden channels and custom ordering. The Sports tab, expandable sport bundles and zap preferences are explained in [continuous guide and sports](continuous-guide.md).

### While watching in the native player

- **OK** reveals the controls. A second OK activates the focused action; the first press never pauses the broadcast accidentally.
- **Up/Down** from the unobstructed video opens the channel browser. Browse vertically without interrupting playback, then press **OK** to tune. The selected channel shows its current programme, progress and next programme when the guide provides them. Missing artwork uses the channel name.
- **Right** in the channel browser opens programme information. **Info** opens information directly; **Back** returns to the previous view. Long descriptions scroll with Up/Down.
- **Channel +/−**, number keys and Last Channel still tune directly. The native browser respects hidden channels and the custom channel order.
- The bottom controls offer information, live edge, subtitles, audio, channels, play/pause and return to the guide. The controls fade after six seconds of inactivity while playing. The channel browser, information card, paused controls and errors remain available until dismissed.
- A plain live stream shows **Programme progress**, with no seek handle. When the stream exposes a seekable window, Up focuses its playback bar and Left/Right seeks ten seconds within that window. **Go live** is enabled for seekable live streams. Thuis does not create a continuous timeshift buffer. Programme recording is available separately from Today or the TV guide.
- Unsupported controls are dimmed. Audio/subtitle choices and pause availability depend on the source; built-in TV inputs may require the manufacturer's TV app for those functions.

The overlay uses the source's logos and guide data. It does not replace the interface inside a separate provider app such as NLZIET, Netflix or Plex when playback is handed off there. Animation follows the existing appearance and memory-saving settings.

DRM-protected channels need a supported playback path; Thuis does not bypass DRM. Subtitles and audio track choices are available for supported native streams. Development build dev26 adds local scheduled recording for unencrypted TS/HLS and compatible shared tuners. Configure storage under **Live TV settings → Recordings → Recording settings**. See [recording, standby limitations and supported sources](home-tv-recording.md); server-side DVR delegation and a continuous timeshift buffer are not implemented.

## IPTV channel variants

Xtream and M3U sources group matching stream variants by default. Open **Live TV → More → Settings → your source → Channel grouping** to turn this off or choose a preferred stream quality. Quality choices apply to live streams, not the launcher display mode. Auto uses provider quality labels and the TV's advertised decoder support; labels can be missing or inaccurate. HEVC/AVC are codecs, not resolution levels.

Open a channel or programme in the guide and choose **Channel options → Playback quality**. Pick Auto or an original provider stream name. During native playback, the **Stream** control offers the same saved choice. A per-channel choice takes priority over the source preference. If that stream is removed, automatic selection resumes. Choices are stored with the encrypted source configuration and survive restarts and category refreshes.

Recognition is scoped to a provider. It compares normalised names, country/language information where supplied, and EPG identifiers. Quality suffixes are separated from the channel name. Extra channels, regional names, language differences, +1 services and conflicting EPG identifiers remain separate. Missing metadata and unfamiliar naming conventions may leave additional entries visible. Grouping can be corrected with **Combine with another channel** or **Show variants separately**. Manual combination searches the current Xtream category or M3U playlist; it does not scan every provider category or combine different providers. **Restore automatic grouping** clears manual corrections and per-channel stream choices.

Original streams are retained. An M3U channel can retain multiple category memberships while appearing once in a combined list. Existing favourites and layout references are recognised through the group's original channel IDs. Stream URLs and account credentials never enter the browser interface.

## Search and discovery

Search combines the selected Plex, Emby and Jellyfin libraries with a wider film, series and person catalogue. Choose **People** to find actors and directors. Open a person to explore their filmography; open a title for its synopsis, artwork, cast and crew. Back returns to the previous person/title and preserves loaded filmography pages and focus.

Configure **Search outside your libraries** through Settings → Services and libraries or Search options. Automatic uses a connected Overseerr service first, then your own TMDB token, then Ombi. Choose **My libraries only** to disable wider discovery. **Extra search settings** holds explicit source choices and direct TMDB setup. A connected Overseerr/Ombi service supplies catalogue access without another TMDB credential. Direct TMDB access uses your account's **API Read Access Token**, not a bundled shared key. Connecting that token selects TMDB as the source.

Library copies are matched by media type and external identifiers, rather than title alone. **Open in Plex/Emby/Jellyfin** appears for confirmed matches. A bounded lookup can miss alternate/localised titles or items without usable metadata; “No matching copy found” is not proof that a server has no copy. An unreachable library is reported separately. Search covers the connected catalogue's metadata, not every streaming provider's private inventory or every work ever released.

Overseerr and direct TMDB provide biographies and paged search. Ombi provides people and movie/TV credits, but does not expose a biography endpoint or paged multi-search in this integration. Refine an Ombi query if needed. Missing series-credit names are resolved in bounded batches; unavailable names retain their poster and a details link. Filmography prioritises acting/creative roles before self appearances, then popularity. Cast/crew and credits include available records, with response limits for older devices.

## Requests

Settings → Services and libraries → Films and series requests connects Overseerr or Ombi. Prefer an account restricted to requests. Overseerr local-account login uses email/password; Ombi uses username/password. Account sign-in is shown first. **Sign in with an API key** reveals the optional alternative; a key can carry administrator permissions. Switching modes clears the hidden credential.

Open a catalogue title from Search and choose **Request via Overseerr** or **Request via Ombi** when a copy has not been found. Both choices appear when both services are connected. Series also offer the request flow for missing seasons. Choose a season if applicable, then **Review request**. Only **Send request** submits it; opening a result never does. Back or Cancel returns to the title. The service controls approval and may start a download if automatic approval is enabled. Thuis checks status again before submission and does not automatically retry an uncertain submission. Use Request status or the server's UI before trying again after a network error. Request-service settings show connection management and **My requests**. The search action opens the same main Search view instead of a second request-only search interface.

Overseerr status entries not seen in the current search session can display their TMDB identifier instead of a title. Refreshing status does not fetch a separate metadata request for every row. Requests are for standard server-managed media, not a separate 4K request policy in this version. If a series already has a pending or processing request, manage additional seasons in the request service itself.

## Screensaver and performance

The existing system screensaver remains available, including Google Photos if supported by the device's Google TV integration. Thuis does not add Google-account/profile management. Optional Thuis photo screensaver features are separate.

On slower devices, enable memory saving or disable animation in **Motion and sound**. Preview video/audio controls are beside the hero under **Featured on Home**. These controls affect Thuis. They do not change screen modes, boost CPU clocks or make claims about whole-device RAM savings.
