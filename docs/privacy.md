# Privacy and debloating

Debloating is optional and belongs in the desktop companion, where the exact changes and recovery state can be reviewed. Installing the launcher does not debloat the device.

## Presets and protection

The catalogue describes 214 exact package identities across common Android/Google TV platforms. Light selects promotions and store demos; Balanced adds selected diagnostics; Extended adds selected optional help and extras. Custom starts empty. See [catalogue coverage and evidence](debloat-catalogue.md) for sources and limits.

Retained casting, voice, Google and broadcast functions use specific dependencies rather than a broad manufacturer namespace. Known optional packages can be selected individually. The custom-only option for unreviewed system apps allows disabling, never uninstalling; these apps are never automatic recommendations. Core functions, current Home/accessibility handlers, unreviewed control/framework components and the user's retained functions remain protected. The app explains why a package is locked and links to the retained-function choices where relevant.

An app is not classified as spyware merely because it is preinstalled or sends data. Manufacturer feedback, analytics, promotions, content-recognition services and consent screens have separate descriptions. Disabling is preferred for reversible system changes; user-app removal keeps app data and saves available base/split APKs first.

A recovery journal records the device identity, current Android user, original component state and each completed operation. An interrupted operation is reconciled on reconnect rather than blindly replayed. Undo refuses to overwrite a state changed elsewhere since the operation. Android permissions, firmware updates and app changes can still restrict recovery; a package backup is not a full data backup.

## Measurements

The companion shows observed storage and RAM before/after changes, with six RAM samples over approximately 30 seconds. Unknown measurements remain unknown. They are not theoretical sums of APK sizes or guarantees of lasting savings. Disabling a system APK does not reclaim the read-only system partition. Android may reuse freed RAM for caches, and other apps/background activity can change the readings.

## What privacy evidence means

Automatic content recognition (ACR), advertising IDs, optional diagnostics and actual malware are different issues. Package presence or high network traffic alone does not prove spying.

- [Sony describes Samba Interactive TV and its viewing-data setting](https://www.sony.com.au/electronics/support/televisions-projectors-lcd-tvs-android-/kd-43x8000g/articles/00203482). Review the service's own opt-in/privacy settings before inferring that a component is active.
- [TCL explains Google TV advertising settings](https://support.tcl.com/can-i-change-the-ad-settings-on-my-tcl-google-tv?kb_language=en_US), and provides a [privacy control centre](https://www.tcl.com/global/en/tcl-privacy/privacy-control).
- [Google explains advertising identifiers](https://policies.google.com/technologies/ads?hl=en-GB). Resetting or deleting an advertising ID is not the same as removing ads.
- BADBOX reports concern compromised devices and supply chains. They do not establish that every certified Android TV from a listed manufacturer is infected. A launcher or package disable list cannot repair firmware-level compromise.

The package catalogue includes source links, review dates and explicit limits. Its recommendations are independent summaries; no universal debloat list is applied wholesale. The optional local DNS privacy feature has allow/block controls but cannot distinguish unwanted tracking from required traffic when services share domains, and does not remove in-app YouTube/Netflix advertisements.

## Data handling

Service credentials use Android Keystore-backed encrypted storage. The WebView communicates with a restricted native bridge; sensitive media URLs are resolved natively. Portable backups exclude service sessions and passwords. Desktop management runs through a temporary local ADB forward with RSA/AES-GCM envelopes and a pinned management key. Re-pairing reviews the old/new fingerprints and verifies possession before replacing a pin.

Catalogue search sends your query and selected title/person identifiers to the chosen Overseerr, Ombi or TMDB service. These services may use TMDB upstream. Catalogue images are fetched directly from TMDB's image CDN and cached on the device, so the CDN sees your network address and image requests. The optional TMDB read token is encrypted natively and excluded from portable backups. No shared developer key is bundled. Search history stays in local app storage. Select **My libraries only** to stop catalogue lookups from Search; standalone request-service actions still contact that service when opened. Browsing details or preparing a confirmation does not submit a media request.

Only connect to media and request servers you trust. Do not publish diagnostic captures, exported channel credentials, account tokens, private viewing histories or the APK signing key in GitHub issues.

### Package states and recent TV tracking research

The desktop dev23 privacy review separates viewing recognition, reporting/ads, voice permissions and firmware integrity. Its four topics use exact package matches plus model/brand-scoped documentation. Consent screens are not counted as enabled recognition services, and missing packages never imply absence of tracking. The scan cannot observe consent, microphone activity, network payloads or firmware integrity. The latest [research notes](tv-privacy-research.md) explain the LG/Gamers Nexus discussion and its limits for Android TV, alongside Samba, Anoki, TCL, voice controls and BADBOX evidence. Settings guides are manual; no privacy topic applies changes automatically.
