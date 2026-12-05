# Desktop setup and cleanup UX

The desktop app has one navigation with four destinations: **Your TV**, **Clean up**, **Settings and photos**, and **Restore**. It keeps the existing ADB, device identity, reviewed-plan and recovery safeguards.

## Getting started

The TV page introduces connection, installation and optional launcher replacement in that order. Available actions depend on the inspected TV. A successful connection inspects the requested device without installing anything. A TV authorization request is shown as the next task; there is no automatic retry loop or automatic installation.

The connection form collapses once the TV is inspected. Platform Tools setup expands when ADB is missing and stays compact once ready. Android/API, WebView and recovery details are under **More information**. With the original launcher kept enabled, Home-button integration remains an explicit advanced opt-in. Replacement can instead include the automatic startup helper, disclosed in its own confirmation. The original home-screen recovery action lives in Restore, rather than beside installation and activation.

Changing the device, losing the inspected device during refresh, or an inspection failure clears the old cleanup plan and results. A different TV also resets retained-feature defaults, photo inclusion and the launcher choice and Home-button opt-in. Per-device verification still runs in the backend before any change.

## Optional original launcher replacement

The TV page offers two explicit choices: **Keep original launcher** (the default) and **Disable original launcher**. The latter exposes **Replace original launcher**, which opens the existing review. The review names the original launcher; if more than one eligible launcher is installed and no prior default is known, the user chooses one. Cancel and Escape discard the plan. Only the final confirmation disables the original launcher. Presets and general cleanup never enable this option.

The optional Home-button integration is only visible under **Keep original launcher**. Switching to replacement clears any previous integration opt-in; switching back does not restore that consent. Switching choices does not enable or disable anything on the TV.

Known dedicated launchers remain protected in the general cleanup list. Their explanation now says they are managed separately from cleanup presets, with a **Replace original launcher** link. This opens the TV page and selects the replacement route; it does not create or execute a plan. If Home is not installed yet, it points to installation first. Unknown OEM launchers and essential system packages remain protected without implying that automatic replacement is supported.

This path currently recognises dedicated Google TV, Android TV Home and Leanback launcher packages that the inspected TV advertises as home activities. An unknown OEM package, shared system UID or launcher with an active accessibility service is not guessed or disabled. Recognition does not guarantee that every manufacturer's firmware permits replacement.

Before a change, the installer saves a local recovery journal with device identity, Android user, firmware, launcher state, the actual previous home role and Home's own accessibility state. It verifies Home can open and rechecks the reviewed state. For Google TV with an enabled setup package, it requires the updated Home startup helper (protocol 2), enables it and verifies that it is connected and holds the Home role before disabling the reviewed original launcher. Otherwise it removes its own compatibility bridge and uses native Home selection. Verification opens TV Settings and presses Home so an already-open Home screen cannot cause a false success.

Replacement verification checks Android's actual HOME intent resolution before and after the remote-key test. Native replacement requires Home itself to resolve. Assisted replacement permits only Home or the exact Google setup RecoveryActivity, and also requires the opted-in, connected protocol-2 helper with the Home role. A saved role or independent key mapper alone cannot pass. An older active journal can recognise a subsequently repaired helper without changing the recorded original state.

The helper handles service binding and the boot broadcast in either order. It confirms actual Home visibility and records the handled boot so a late broadcast, service rebind or subsequent wake cannot take over another app. It neither wakes a sleeping TV nor changes packages. Exact Home/recovery windows and the Home key can reopen Home; other apps and keys are ignored. Removing the helper or selecting another Home app stops this route.

Verification reports the current route, not universal cold-boot compatibility. Actual full reboot tests passed on the owner's Sony BRAVIA Android 12 firmware; other models and future firmware need their own checks. Setup packages and their components are never implicitly disabled. Cast, Netflix and Widevine are not tested merely by verifying package state.

A failed change attempts to restore the previous enabled state, home role and Home integration while preserving other accessibility services. An interrupted change remains recoverable after restarting the desktop app and reconnecting the same TV. A later app update does not block re-enabling the same dedicated launcher; firmware or device identity changes require review. Recovery data must be kept on the computer used for replacement. No original APK or app data is deleted.

Successful replacement offers **Clean up** and **Restore**. Restore re-enables the original launcher and makes it the home screen again. The choice returns to **Keep original launcher** after restoration. General debloat still protects all launchers; launcher replacement has its own explicit choice and review.

## Animated setup guide

The offline guide is available from the connection page and the sidebar. Users choose the menu family they see on their own TV: Google TV, Android TV, or the Mi TV/Mi Box menu described by Xiaomi. This is a menu-family choice, not a brand compatibility guarantee.

The five steps cover Settings, unlocking developer options with seven OK presses, enabling debugging, connecting, and approving the computer. Connection variants cover network/ADB, wireless pairing codes, and USB. Pairing and connection ports are shown separately; sample addresses use the documentation-only 192.0.2.0/24 range.

Illustrations use HTML/CSS and a finite animation timeline. Users explicitly advance every step and can pause, resume or replay. Closing cancels the animation and returns keyboard focus. Reduced-motion mode presents the completed illustration without motion. At short window heights, the explanation scrolls independently while the navigation buttons remain visible. The guide itself never invokes ADB or changes a television setting.

Menu wording and network ADB availability vary with firmware. In particular, enabling USB debugging alone does not guarantee that the TV accepts network connections. The illustrated menu and instruction text deliberately distinguish these capabilities.

Research used:

- [Android TV: set up a physical device](https://developer.android.com/training/tv/get-started/create#run-on-a-physical-device): About/Build and developer options on Android TV.
- [Google Cast device registration](https://developers.google.com/cast/docs/registration): the Google TV Settings → System → About → Android TV OS build route.
- [Android Debug Bridge](https://developer.android.com/tools/adb): device authorization, wireless debugging and code pairing; TV wireless-debugging availability depends on the Android release and implementation.
- [Xiaomi: developer options and ADB debugging](https://www.mi.com/global/support/article/KA-06513/): the product-model unlock and Account & security menu variant. This is not presented as a route for every Xiaomi Google TV.
- [W3C: Pause, Stop, Hide](https://www.w3.org/WAI/WCAG22/Understanding/pause-stop-hide.html): independent playback controls for animated explanations.

## Cleanup and recovery

The preset selector and Scan TV button share a compact, bottom-aligned row. Feature preservation is grouped in one disclosure, with casting, Google services, voice control and broadcast TV protected by default. Users can load their TV wizard preferences if Home is installed.

After scanning, Suggested is the default view; Custom starts with an empty selection and the full app list. Filters provide suggested, selected, all, and protected apps. Search and filtering preserve selections. Each result shows a readable name and its impact; package IDs and removal options are under More information. Disable remains the default. Protected and already-disabled apps cannot be selected for another disable action.

A selection count and review action sit below the list. Review is disabled for empty selections, missing scans and selections over the backend's 50-app session limit. Changing scan options or a failed rescan invalidates previous results. Both Cancel and Escape discard the reviewed plan. Only the final Apply button executes it.

Privacy findings use the same scan and are available in a disclosure below the results. No second privacy scan or duplicate top-level privacy destination is needed. Recovery sessions, original launcher recovery and measured before/after results share the Restore destination. Measurements are not shown on unrelated pages or after restoration as if they were fresh savings.

## Languages and verification

The setup and cleanup messages are in all 46 existing offline language packs. They use the same canonical catalogue as the TV app. Translations are authored drafts, not certification by native-language reviewers. Provider/app names and protocol values remain unchanged.

Local verification uses fake ADB implementations and simulated devices only:

- All 48 existing desktop unit tests plus 14 replacement/recovery tests.
- Existing installation and management browser flows (14 scenarios).
- Six extended UX flows covering missing tools, guide controls, preserved selections, cancelled review, failed scans, busy controls, authorization and device replacement.
- Seven replacement UI flows and replacement review geometry in all 46 languages.
- Guide, cleanup and review geometry in all 46 languages at 900 × 680, including RTL.
- Real Electron language persistence and restart checks with an isolated fake ADB.
- Packaged Linux app smoke test, including preload IPC and the bundled APK checksum.

Visual references and machine-readable results are in `test-results/desktop-ux/`. Windows and macOS share the renderer and workflow code, but native execution of those platforms has not been tested on this Linux host. No TV configuration or public repository was changed for this work.

## Cleanup catalogue (desktop dev22)

Presets now distinguish optional promotions, diagnostics and help/extras. The results show inventory counts, readable package purposes, categories, effects, evidence links and model/firmware caveats. Filters include selectable, already-disabled and undocumented apps; an empty preset links to All apps. Retained-feature blocks name the feature and link back to its setting. Custom can explicitly enable unreviewed system selection for disable-only review. Essential controls and launcher replacement keep separate protections. See [catalogue policy](debloat-catalogue.md).

## Compact cleanup review (desktop dev23)

Cleanup rows show a checkbox, a category icon, the app name, one purpose line and a short state/action label. Long identifiers stay searchable and are fully available in the detail sheet. There are no per-app accordion stacks or action dropdowns in the inventory. The selected state is conveyed with text and a checkbox, not colour alone.

Selecting a name opens a modal sheet on the trailing side. It explains purpose, disabling consequences, protection reasons and source; advanced per-user removal stays here. A checkbox selects disabling, not deletion. Escape closes without editing the selection and returns focus to the originating row. The explicit selection action changes only the proposed plan. Protected-feature links return focus to the relevant keep-function checkbox. Reduced-motion preferences suppress the sheet animation.

Three count buttons provide quick filters. Four compact privacy topics replace duplicate app findings. Privacy advice shares the detail sheet, while exact app selection still goes through the same confirmation/recovery workflow. The 900px layout hides decorative category icons before reducing readable text or controls.
