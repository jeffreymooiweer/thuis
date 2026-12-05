# APKMirror app store

The launcher includes an **App store** destination that presents public APKMirror listings in Home's own interface. This is an independent HTML adapter, not an official APKMirror API or partnership. It requires no Google account.

## Browsing and navigation

- The landing page shows recent TV-compatible releases and APKMirror's named **Popular In Last 7 Days** list. Popular covers all Android apps, as stated beside that shelf; it is not a TV-only ranking.
- TV filtering uses APKMirror's `leanback` capability filter for new releases and search. Users can include all Android apps and prerelease versions with themed switches. These filters do not guarantee that an app works on every TV or with a remote.
- Search submits explicitly, with a remote keyboard or an ordinary text field. Additional results load on request. Duplicate releases of the same app are collapsed into one card in the current result set.
- Details show the publisher, source description, screenshots, installed version when available, and Android/CPU variant compatibility. Descriptions and screenshots retain their publisher's language.
- Back restores the previous card and horizontal position. D-pad rows stop at their horizontal edges. Dutch and English store copy is authored; other language packs use their available translations or the explicit English fallback. RTL navigation and four viewport sizes have local coverage.

## Loading and caching

The app fetches HTML natively and extracts a small structured response with jsoup. Remote HTML, JavaScript, advertisements and tracking scripts are not loaded into the launcher WebView. APKMirror and its image/download hosts still receive the network requests required to use their service.

Previously fetched listings appear from the device cache immediately. Listings refresh after six hours and details after 24 hours; stale data remains visible if a refresh fails. Metadata and resized artwork share a bounded 32 MiB private cache, with a 14-day retention limit. Images have at most two concurrent fetches. HTML requests are serialised with at least three seconds between requests. There is no search request per keystroke, catalogue-wide crawling or APK prefetch.

HTTP 403/429 and recognised challenge pages stop the request and trigger a ten-minute backoff. Home offers the original page when it cannot interpret or retrieve a page. It does not bypass challenges. The adapter must be maintained if APKMirror changes its public markup or download hosts.

## Downloads and installation

1. Home selects only a returned variant that matches the TV's Android version and CPU architecture. Unknown compatibility is not treated as supported.
2. The user chooses **Install**, reviews the app and source, and confirms **Download and install**. Home retrieves the real download page and file SHA-256, then follows only approved HTTPS routes. A changed or unknown route fails visibly.
3. The download is streamed into private cache, limited to 256 MiB, checked against the source's file hash, and inspected as an Android APK or an APKM containing `base.apk`. A matching hash verifies transfer consistency with the source; it is not a malware assessment.
4. The built-in installer stages every APKM part into one Android `PackageInstaller` session, preserving the APK bytes and signatures. It checks archive paths, duplicate entries, CRCs, expanded size, available storage, the base package identity and Android version. Android performs final package/signature validation and chooses the appropriate native code/resources.
5. If necessary, Android asks the user to allow Home to install apps. Returning after granting permission continues the explicitly requested installation. Android then shows its normal install confirmation. Progress distinguishes downloading, preparing, permission, confirmation, cancellation, failure and confirmed completion. **Open app** appears only after Android reports success.

The integrated workflow was adapted from the owner's locally installed **APK Installer 1.0.1** (`nl.jeffrey.apkinstaller`) at the owner's request. That application has no external APKM file-opening intent, so merely sending it a file would not work. Its archive/session approach is implemented inside Home, with Home-specific validation, status persistence and UI. The separate installed app is retained; neither it nor APKMirror Installer is required by the store.

Downloaded files and staging files stay private. No external FileProvider or file handoff is needed. Android installation callbacks use a private receiver and a session-specific token. Partial staging is cleaned up after failures, and interrupted sessions produce a retry message. Download cache pruning retains at most the newest old file plus the active download and removes old files after 24 hours when pruning runs. Cancelling or closing an active transfer deletes its incomplete file.

There is no silent installation, automatic update, paid-app unlocking, signature spoofing or Play Integrity bypass. Android can reject a conflicting signature or downgrade. Apps may still require a service account, subscription, regional availability or Google services. Opening a confirmation screen is not reported as an installation success.

## Validation for 0.7.0-dev34

- **32 Android host tests** passed: six archive checks, seven session/result checks, four store permission checks, eleven parser/cache checks and four existing bridge checks. Cases include traversal, invalid/duplicate/missing base APKs, size limits, byte preservation across all ABI/language parts, cancellation, permission denial, interrupted preparation, confirmation and rejection of unrelated result callbacks.
- The store browser suite passed after the final UI changes. Store, navigation and i18n suites also passed together. Dutch, English and Arabic journeys cover the integrated APKM install path and confirmed-result handling. All 46 language packs pass their key/placeholder/source checks.
- The signed launcher build uses locked dependencies and preserves both existing startup WAV files byte for byte. The catalogue cache version changes so previously cached numbered prereleases, such as ALPHA1, are re-evaluated against the corrected stable-release filter.
- On the Sony BRAVIA, Ziggo GO TV 5.30.15210 was downloaded and installed through the complete store flow, including Android permission/confirmation. Android reports all 28 APK parts and Home as the installer. The Open app action reached Ziggo's login screen. No Ziggo account login or stream was tested. APKMirror Installer is absent and the owner's standalone installer is unchanged.
- These checks do not prove that every APKM is usable on every device. Detailed hardware results are recorded in [development validation](validation.md) and `test-results/store-ziggo/release.json`.

## Validation for 0.7.0-dev33

- Nineteen targeted Android host tests passed: ten parser/cache tests, five store/install-handoff tests and four existing bridge tests. These include real public-page fixtures, file-hash versus certificate-fingerprint parsing, strict URL validation, stale-cache behaviour, missing bundle helper and FileProvider isolation.
- Nine store browser journeys passed in Dutch, English and Arabic. The main/detail screenshots were visually reviewed, including real artwork. Search, lazy pages, focus restoration, themed filters, download confirmation, progress, permission handoff and late-response handling were covered. Existing navigation, Home controls, browse, toggle and language browser suites passed.
- Real public catalog/search/detail/image requests succeeded. A normal GET downloaded a 32,794,131-byte SWEET.TV APKM; its SHA-256 matched the source and its ZIP contained `base.apk`. The test file was deleted without installation. This network probe is separate from the Android host tests and does not prove installation on a TV.
- The signed launcher APK was built with locked dependencies and strict SHA-256 dependency verification. The existing startup reveal/click audio is unchanged.
- After the separate explicit installation request, dev33 was installed on the Sony BRAVIA and its APK hash was read back and verified. The real catalogue, app icons and detail screenshots rendered on the TV. Third-party APK/APKM installation and a complete search journey on the TV remain unverified. The update retained app data, service settings, home routing and display configuration; the desktop installer bundle and publication were unchanged.

Evidence is under `test-results/store/`; reproducible fixtures and browser checks are under `tests/fixtures/apkmirror/` and `tests/store.test.cjs`. Dev33 metadata is in `test-results/store/release.json`; the integrated installer and dev34 evidence are in `test-results/store-ziggo/`.

## Source references

- [APKMirror FAQ](https://www.apkmirror.com/faq/): package formats, APKMirror Installer, signatures and app restrictions.
- [APKMirror public crawling guidance](https://www.apkmirror.com/robots.txt): paced access to public listings; file downloads are only initiated by the user.
- [APKMirror TV-filtered releases](https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=&filter=true&cap%5B%5D=leanback).
- [Android PackageInstaller sessions and results](https://developer.android.com/reference/android/content/pm/PackageInstaller).
- [Android session commit and confirmation](https://developer.android.com/reference/android/content/pm/PackageInstaller.Session#commit(android.content.IntentSender)).
- [jsoup download and Android requirements](https://jsoup.org/download): pinned to 1.23.2 for this build.
