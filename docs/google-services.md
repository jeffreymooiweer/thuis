# Optional Google-services controls

Home Desktop has a separate **Clean up → Manage Google services** flow. It offers explicit, reversible, per-user disabling of a documented set of Google packages. The normal cleanup presets keep their existing protections and do not select these services automatically.

This is not a replacement operating system or a guarantee that a TV contains no Google code. Google WebView (used by Home), input methods, system updates, accessibility, remote input and DRM components remain outside this flow. Disabling services can affect third-party app sign-in, availability and playback; preserving DRM packages does not guarantee that every streaming app keeps working or retains its playback quality.

## User flow

1. Read the installed services. Scan and selection are read-only.
2. Choose services individually, or select all **listed and enabled** services. Nothing is preselected. Services already disabled are shown separately and remain untouched.
3. Review the selected names and effects. Core-service and Setup consequences appear before the list, with the confirmation button always visible.
4. Confirm **Disable selected services**. Android may refuse individual changes; the operation then attempts to roll back this session.
5. Test affected apps and restart manually when convenient. The installer does not reboot, clear app data or uninstall packages.
6. Use **Restore Google services**, available in this flow and on the Restore page, to restore this session's original enabled states. Restore core Google services before restoring the original Google launcher.

A single active session is maintained per TV/Android user on this computer. Restore it before changing the selection. Recovery records and ADB keys must remain available on this computer. If a connection is lost, reconnect before restoring; on supported devices USB ADB is an alternative. Not every TV exposes USB debugging through a physical data port.

## Package scope

The exact allowlist lives in `desktop/src/google-service-catalog.cjs`. It currently covers 17 package IDs across setup, Play services/framework, Play Store, Cast, Assistant/speech recognition, Google ambient/photo screensavers, Google media apps, feedback/error reporting and calendar sync. Only installed exact matches are shown. No package is admitted merely because its name starts with `com.google`.

This is package-based support across Android TV/Google TV brands, not a claim that all firmware from Sony, TCL, Xiaomi, Philips, Sharp or other manufacturers has been tested. OEM package names, dependencies, permissions and startup behavior differ. Additional packages need explicit documentation and testing before joining the allowlist.

## Startup and network checks

Before disabling Setup, Google Services Framework or Google Play services, Home must already be installed, own the HOME role, and have a protocol-2 startup helper. The supported stock Google launchers must already be disabled through the separate launcher flow. The operation verifies that Home actually opens, preserves unrelated accessibility services and keeps its own startup helper available.

After disabling Setup, the real Android HOME resolver must resolve to Home. Opening Home through a remapped remote button alone does not pass. Verification opens Settings first and checks the subsequent Home action. This checks the current route, not a completed physical reboot on every device.

The Setup check reads Wi-Fi owner markers before review and again immediately before disabling. A detected Setup-owned saved network blocks the change with instructions to forget and rejoin it through TV Settings. Unknown or unreadable owner information is identified as unverified in the review, not treated as proof that the connection will survive. Raw Wi-Fi diagnostics, SSIDs and network addresses are not saved in the recovery record.

When Setup is re-enabled, it may reclaim HOME. The helper is enabled and checked before restoration, and remains enabled when needed to keep Home reachable. Restoring packages does not re-enable the stock launcher implicitly.

## Transaction and recovery behavior

- Preview tokens expire after 15 minutes, are single-use and are bound to one device and the observed Android user, firmware, package versions, UIDs, states, HOME role and own helper setting.
- An atomic, owner-readable recovery record is written before changes. Every package is recorded as running before sending its disable command. After a timeout, recovery reads the actual package state instead of assuming the command failed.
- Recovery checks device identity, firmware, installed package UID and enabled state. Application updates can be kept while restoring the original enabled state; no old APK is installed as part of this flow.
- Core Android UIDs are rejected. A shared **application** UID is permitted only for the exact Google packages in this disable-only route. No shared-user data, process groups or permissions are changed. Ordinary cleanup retains its stricter shared-UID protection.
- Partial failures attempt reverse-order restoration, including the package whose command may have timed out after succeeding. Setup is restored last, after selected framework/Play services packages.
- A disconnect or unverified recovery stays marked as needing review. A later desktop process can reconcile and restore from the saved record. A full disk triggers best-effort rollback; durable status still reports failure if the record cannot be updated.

The recovery file cannot bring back connectivity by itself or protect against all firmware defects. Do not describe this feature as a universal or risk-free de-Google operation.

## Evidence

Reviewed 2026-10-31. Sources describe dependency risks, not universal results on all TVs:

- [Google Play services documentation](https://support.google.com/googleplay/answer/9037938?hl=en) explains that Play services connects apps to services such as Google sign-in and is distinct from the Play Store.
- [Firsthand Chromecast report: Setup disabling breaks casting](https://github.com/Gathin23/cleanyourtv/issues/361) documents the receiver's dependency on Setup credentials on the reported firmware.
- [CleanYourTV project troubleshooting](https://github.com/Gathin23/cleanyourtv/blob/main/docs/TROUBLESHOOTING.md) documents Setup claiming HOME, Setup-owned saved Wi-Fi networks and firmware-specific behavior.
- [Firsthand Strong LEAP-S3 report](https://github.com/Gathin23/cleanyourtv/blob/main/docs/devices/strong-leap-s3.md) includes both a successful recovery/setup sequence and an unexplained failure. It is a reason to retain explicit review and device-specific verification, not evidence for a universal workaround.

The desktop text is reviewed in English and Dutch. New strings use documented English fallbacks in the other language packs until reviewed translations are available. Existing localized UI and app names remain localized.

## Local validation

`desktop/tests/google-services.test.cjs` exercises package selection, shared application UIDs, protected core UIDs, user separation, immutable previews, refused commands, partial timeouts, loss of connection, process restarts, restoration, Wi-Fi ownership, journal failures and startup verification using simulated devices. `desktop/tests/google-services-ui.cjs` exercises review/apply/restore, keyboard cancellation, empty selections, errors and small-window layouts in all supported languages. These tests do not contact a television.
