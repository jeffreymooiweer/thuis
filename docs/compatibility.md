# Device compatibility and manufacturer research

Reviewed 2026-10-29. This matrix is research context, not a list of certified or physically validated devices. It covers device families rather than every model/region/firmware combination.

The installer checks Android TV/Leanback features, Android API level, current WebView, installed launcher, active Android user and device identity. The minimum is API 26 and WebView 108. Missing WebView evidence produces an explicit warning; it is not recorded as validation. OEM launcher/tuner permissions and hardware decoding still need testing on the exact device.

Google TV uses Android TV OS underneath; [TCL's explanation](https://support.tcl.com/en_US/what-is-the-difference-between-android-tv-and-google-tv) distinguishes the two interfaces. The [Android TV](https://www.android.com/tv/) and [Google TV partner directories](https://tv.google/partners/) identify families to investigate, not compatibility with this app.

| Family | Devices considered | Constraints and evidence |
| --- | --- | --- |
| Sony BRAVIA | television | Android TV and Google TV generations coexist with older non-Android BRAVIA models. Home routing and tuner access vary by firmware. Only the development A95K has device evidence; this is not a brand-wide test. [Source](https://www.sony.de/electronics/support/articles/00200248) |
| TCL / iFFALCON | television | Use the detected operating system. TCL also sells models with other platforms. Google TV runs on Android TV OS. [Source](https://support.tcl.com/en_US/what-is-the-difference-between-android-tv-and-google-tv) |
| Xiaomi / Mi TV | television, box, stick | TVs, boxes and sticks differ in RAM, Android version and video decoder support. Older Mi Box releases may be below the app's Android 8 minimum until updated. [Source](https://www.mi.com/global/product/xiaomi-tv-box-s-3rd-gen/specs/) |
| Sharp AQUOS | television | Sharp lists Android TV, Google TV, Roku, TiVo and Titan OS models. Only a detected Android TV OS model is in scope. [Source](https://www.sharpconsumer.com/electronics/tv/) |
| THOMSON | television, box, stick | Android/Google TV models and streaming devices are in scope; Fire TV and TiVo variants are not. Streaming boxes have no built-in broadcast tuner. [Source](https://tv.mythomson.com/collections/google-tvs) |
| Philips / TP Vision | television | Google TV and Android TV models coexist with Titan OS and region-specific platforms. Preserve Ambilight, remote, tuner and picture-processing services. [Source](https://www.philips.co.uk/c-m-so/tv/oled-tvs) |
| Google streaming devices | box, dongle | Google TV Streamer and Chromecast with Google TV are candidates. Cast-only Chromecasts cannot install this APK. No integrated broadcast tuner. [Source](https://tv.google/) |
| NVIDIA SHIELD TV | box | Check OS, WebView, decoder and storage capabilities on the actual generation. A network tuner or IPTV source is needed for broadcast-style Live TV. [Source](https://www.nvidia.com/en-us/shield/) |
| Hisense | television | Google TV models are in scope. VIDAA, Roku and Fire TV models are separate platforms, regardless of the same brand name. [Source](https://tv.google/partners/) |
| Skyworth / coocaa / CHiQ | television, box | Select by measured Android TV features and firmware. Region and OEM variants prevent blanket package-removal rules. [Source](https://tv.google/partners/) |
| onn. streaming devices | box, stick | Google TV/Android TV streaming products only. The onn. label also appears on other device categories. [Source](https://tv.google/partners/) |
| Nokia streaming devices | box | Verify device brand as well as OEM manufacturer. Do not infer tuner availability from a product family name. [Source](https://tv.google/partners/) |
| Homatics / RockTek | box, dongle | Storage, Dolby Vision profiles and hardware decoders vary. Use runtime capability detection. [Source](https://tv.google/partners/) |
| MECOOL | box, stick | Verify the actual Android TV OS build. A brand or Play Store package alone does not prove device certification. [Source](https://tv.google/partners/) |
| STRONG | television, box, stick | Google TV/Android TV models only; detect capability and firmware before enabling device management. [Source](https://tv.google/partners/) |
| Regional/OEM Android TV devices | television, box | These brands can use different operating systems by region or licensee. No OEM-specific debloat permission is inferred from this family. [Source](https://www.android.com/tv/) |
| Android TV / Google TV projectors | projector | Confirm Android TV OS on the actual unit or attached dongle. Preserve focus, keystone, cooling and projector-control components. [Source](https://tv.google/partners/) |

## The six initial manufacturers

- **Sony:** Android TV and Google TV BRAVIA models are candidates. Development testing exists for a single XR-55A95K; this does not validate the rest of the range. OEM tuner/remote/picture components must be preserved.
- **TCL:** detect the operating system and actual launcher. A TCL model sold with another OS does not become compatible because other TCL models use Google TV.
- **Xiaomi:** budget sticks, older Mi Boxes and newer boxes have different limits. The official TV Box S (3rd Gen) specification lists Google TV, 2 GB RAM and 32 GB storage; its 4K output does not establish native 4K UI rendering.
- **Sharp:** the official catalogue offers Android TV and Google TV alongside Roku, TiVo and Titan OS. Check the exact model/region.
- **THOMSON:** include Android/Google TV televisions and streaming devices; verify the model's OS, memory and tuner availability.
- **Philips / TP Vision:** preserve Ambilight and picture/remote/tuner services. The [2025 range announcement](https://www.tpvision.com/blog/new-2025-philips-ambilight-tv-range/) explicitly includes Titan OS models, which cannot install this APK.

## Device validation protocol

Only run hardware testing with the owner's agreement and while the television is free. Test initial install, D-pad navigation, app launch, Home/Back, sleep/wake, offline servers, screensaver, casting, supported preview codecs and tuner access. Test restore before experimenting with optional package disabling. Record exact firmware and outcomes, including failures.

The project never forces global display modes or uses a hidden display helper. The normal Android window remains in control of the firmware; native HDR video is independent of the launcher's UI resolution. Region, DRM, subscriptions, tuners and media-client versions can limit features even when the launcher itself runs.

Unknown manufacturers can still pass the runtime launcher requirements. Their unknown system packages remain protected and their device-tested status remains false.

## Philips Oreo device evidence — 2026-11-03

The owner-identified 55PUS7303/12 reports Philips TPM171E, Android 8.0.0/API 26,
firmware `Philips/PH7M_EU_5596/PH7M_EU_5596:8.0.0/OC/4718:user/release-keys`.
Thuis dev37 starts with Google WebView 138.0.7204.181. Original launcher recovery
and replacement were verified, including Home from the Philips Settings app.
Older vendor SettingsCmd rejects `--user` with `delete`; bridge cleanup writes
an empty accessibility list for the selected user instead. Other services are kept.

Retail demo version 5 shares `ord.droidtv.eum` with the electronic manual and
sticker package. A firmware-scoped exception permits per-user **disable only**,
checks a non-system UID and the exact three-package membership before applying,
and retains the usual recovery journal. Shared system UID packages remain blocked.
Philips Settings, Help and Home were opened successfully after disabling the demo;
this is not evidence for different firmware or for removing shared packages.

On this firmware, a user app removed with data retention can remain
`installed=true` in the dumpsys package record although its APK is absent.
Cleanup cross-checks the per-user installed-app list and APK path; contradictory
readings stop the operation. A user app was removed and restored from its APK
backup on the TV. System-app removal stays unavailable without a verified
install-existing capability; reversible disabling remains available.

Streaming playback, physical coax reception, casting, voice input, standby and
long-term stability require separate owner testing. Retained package states
alone do not verify these functions.
