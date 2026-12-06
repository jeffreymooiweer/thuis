# Third-party notices

The MIT license covers original home-atv/Thuis code and original project assets. It does not relicense third-party components, artwork or trademarks.

## Programme metadata

Optional programme enrichment uses the user's connected TMDB-based catalogue and the [TVmaze API](https://www.tvmaze.com/api). TVmaze data is provided under [CC BY-SA](https://creativecommons.org/licenses/by-sa/4.0/); programme details link to the contributing show's TVmaze page. Its data and cached images are not relicensed under MIT or bundled as a project-owned database. TMDB's own attribution and API terms apply separately. EPG titles, descriptions and images remain data supplied by the selected TV provider. See [metadata sources and matching](docs/home-tv-recording.md).

## Artwork and branding

`app/src/main/assets/art/CREDITS.txt` lists the source and attribution for each bundled demo film image and provider icon.

- Blender Open Movie demo imagery: Blender Studio / Blender Foundation, Creative Commons Attribution 4.0 unless stated otherwise on the original film page. Images are cropped and shaded only for display. Their [CC BY 4.0 license](https://creativecommons.org/licenses/by/4.0/) and attribution apply independently of MIT.
- Plex and Emby branding: the respective owners' trademarks, used to identify integration with their products. No ownership, endorsement or general redistribution license is claimed. See the links in CREDITS and review the owners' guidelines when redistributing modified assets.
- Jellyfin icon: the [Jellyfin branding guidelines](https://jellyfin.org/docs/general/contributing/branding/) and the upstream [jellyfin-ux repository](https://github.com/jellyfin/jellyfin-ux) apply.
- Installed application icons and connected-library artwork are supplied at runtime by the user's installed apps/media servers; they are not part of the source license.
- TMDB metadata, images and logo remain subject to [TMDB's terms and attribution requirements](https://developer.themoviedb.org/docs/faq). This product uses the TMDB API but is not endorsed or certified by TMDB. The bundled TMDB mark identifies the metadata source; catalogue film and person images are fetched at runtime, not relicensed under MIT.
- The opening chord is original Thuis synthesis under MIT. The click that plays when the dot appears comes from the supplied “Nintendo Switch Snap Sound Effect” recording. Rights in that recording remain with its respective owner.

## Dependencies and tooling

AndroidX Media3 and other AndroidX components are Apache License 2.0 projects. The pinned dependencies are in `app/gradle.lockfile` and their integrity metadata in `gradle/verification-metadata.xml`. Android platform APIs are provided by the device. The APK includes the full Apache 2.0 license and a runtime-component inventory in `app/src/main/assets/licenses/`.

The desktop installer uses Tauri (MIT or Apache-2.0), the operating system webview and a bundled Node.js runtime. Node.js and third-party runtime licenses are included with the distributions. The optional Electron development shell and its Chromium runtime retain their upstream licenses. Exact dependency versions appear in the Cargo and pnpm lockfiles.

The Gradle wrapper is from Gradle (Apache License 2.0). JSON-java is used for host tests under its upstream license and is downloaded separately, not copied from private tool caches into this repository. Android SDK Platform Tools are obtained separately from Google and are not bundled by this project.

The debloat catalogue cites UAD-NG, original cleanyourtv device reports, Android documentation and application listings as evidence. It contains independently written summaries and does not bundle the upstream catalogue. Do not treat this project's MIT license as permission to copy a third-party database wholesale.

## Channel ordering data

The curated main-network order and region/language choices are original project data. Referenced broadcaster, regulator and provider lists supply factual channel names and selected relative positions, not artwork or programme guides. Country profiles are not a claim of universal official channel numbering.

Exact regional feed names and network affiliations are selected from [iptv-org/database](https://github.com/iptv-org/database), released under the Unlicense (public-domain dedication). The full license is bundled in `app/src/main/assets/licenses/iptv-org.txt`. Source URLs, review date and snapshot hashes are in `data/channel-order-profiles.json`. No upstream playlist, stream URL, account information, logo or EPG is bundled. `tools/import-channel-feeds.py` imports only reviewed local metadata and omits ambiguous bare station call signs.

New cleanup-language drafts were produced locally using Meta M2M100 (MIT) and CTranslate2 (MIT), with authored English/Dutch wording and structural checks. These development models/runtimes are not shipped in the application. Native-language review is still required.
