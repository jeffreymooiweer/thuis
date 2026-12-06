# Sony digital programme guide investigation

## Testing the direct cable guide in dev46

Open the Thuis guide, select the digital cable input and open a **later** programme. An entry labelled **Guide from MediaTek DVB-C** came from the tuner schedule. You can compare the same channel and time in Sony's own guide. This check runs as you browse. It requires the existing Android TV listings permission and does not tune a channel, open Sony's player or start a pairing session.

Sony TVX 5.A.24 looks up a cable station by its DVB original network ID, transport stream ID and service ID. The resulting MediaTek channel ID is separate from the Android channel row ID. Sony queries the cable database for that station's events over a UTC time window in seconds. We verified the method arguments, return types, programme fields and unknown-time values in the APK. The tested television's package records list the optional firmware libraries `huey` and `com.mediatek.mmp`. Android can make declared shared libraries available on an app's class path. Access on Sony's firmware still depends on what that firmware allows an ordinary installed app to read. [Android shared libraries](https://developer.android.com/guide/topics/manifest/uses-library-element)

Thuis uses these read operations to fill gaps in Android's listings for visible DVB-C stations. It only uses an exact station identity and skips events with missing titles or invalid times. Programme details show the source. When the firmware reports a denial, Thuis stops calling the interface. An empty tuner schedule leaves the other guide sources available.

Local Android 9 tests exercised current and future listings, time conversion, station matching, an absent library, a permission denial and a temporarily unavailable tuner using a simulated shared library. The signed dev46 APK also installed over dev45 and opened on the Android TV 9 emulator, which has neither optional library. Access to the cable schedule on the physical BRAVIA still needs a device test.

## What Android shared on the tested BRAVIA

On the Android 9 BRAVIA 4K GB ATV3, Android's shared listings interface returned 219 digital channels and zero programme rows. Sony's own guide showed programmes. Its remote-control service reported the current title while Sony's player was tuned to that station. The dev46 grid uses the cable schedule reader described above. The **Sony · TV guide** button opens Sony's full guide on request. [BRAVIA media API reference](https://pro-bravia.sony.net/remote-display-control/rest-api/reference/)

## Earlier investigation

Investigated on 2026-11-08 using the owner's Sony BRAVIA 4K GB ATV3, Android 9 / API 28, firmware 672201, running Home 0.7.0-dev37 (versionCode 54). This concerns the existing digital/coax source, independently of the newly configured IPTV source.

## What was verified

- The owner confirms Sony's Programme Guide shows programme titles and times for digital channels.
- Home has `android.permission.READ_TV_LISTINGS` granted. Selecting only **Digitaal** shows the shared NPO, RTL and SBS channel list, but the visible rows say no programme information. The previously populated guide belonged to the IPTV source.
- `TunerGuide.java` already queries Android's public `TvContract` programme API, including reduced-column and unwindowed per-channel fallbacks. `LiveTvClient.builtinGuide()` uses this for tuner channels. This is not a missing permission prompt or an unimplemented standard tuner guide.
- `com.sony.dtv.tvxlauncher.programguide/.MainActivity` opens Sony's `com.sony.dtv.tvx/.MainActivity`. The latter's packaged resources include Gracenote logos. This confirms Gracenote integration is present in the installed software, but does not establish the origin of each currently displayed programme.
- The installed `SonyTvProvider` manifest requires `com.sony.dtv.tvinput.provider.permission.READ_DATA` to read its provider. The device declares this permission as `signature|privileged`.
- Sony's `ProgramSearchProvider` and EPG thumbnail provider require `android.permission.GLOBAL_SEARCH`, also `signature|privileged` on this TV. These are not ordinary runtime permissions Home can request.
- Sony's guide returned an empty screenshot and no UI-automation root, while Home screenshots worked. Its populated display is therefore a user-confirmed observation, not a remotely inspected screenshot.

The evidence indicates Sony exposes channels to Home without exposing the corresponding useful programme data through Home's current public API path. Its own provider/search interfaces are restricted. Do not describe this as proof that no programme data exists anywhere in Android, or that every Sony model behaves identically. An ADB-shell content query returning no rows is not equivalent to a query from Home's UID.

## Identifying the guide in Sony's European firmware

On the tested TV, the **Programme Guide** shortcut is `com.sony.dtv.tvxlauncher.programguide` version `1.0.2-master` (build `2018022001`). It opens **Sony TVX**, `com.sony.dtv.tvx`, version `5.A.25-master-5.x.A` (build `2023022201`). The installed TVX file is `/system/priv-app/Tvx/Tvx.apk`. The [public APKMirror listing](https://www.apkmirror.com/apk/sony-corporation/tv-6/tv-6-5-a-24-master-5-x-a-release/tv-5-a-24-master-5-x-a-android-apk-download/) lists version `5.A.24-master-5.x.A` (build `2020090801`).

On 5 December 2026 we downloaded the European firmware **6.7220** and verified the ZIP size of 1,701,591,614 bytes against Sony's published size. Its SHA-256 is `5e2f4620464210b2810db30af68a41aaa4d8e2e339ad81034f7f8267cda7e95d`. Reverse Engineer Anything 7.0.0 listed one entry, `sony_dtv0FA60A0AA0AA_00004100_16072201000365.pkg`. The entry passed its ZIP CRC check. REA reported an unsupported format for the inner file, and a full-file search found no readable TVX filename, Android manifest name or APK signing-block marker. We could not recover an APK or verify its version inside the update. The installed version was established from the TV's own package records. [Sony firmware 6.7220](https://www.sony.nl/electronics/support/software/00282916)

## How TVX 5.A.24 fills the cable guide

The copy of `com.sony.dtv.tvx` from APKMirror is 28,347,392 bytes and has SHA-256 `4b007d17163bce6f66240d031ca9a88f5ef75f1bd3c24d53a1bf936298b55cf6`. Android's `apksigner` verified the v2 and v3 signatures. The signer certificate fingerprint matches the one published for Sony. The decoded manifests of 5.A.24 and the installed 5.A.25 differ only in `versionCode` and `versionName`. The method bodies examined with Reverse Engineer Anything 7.0.0 and JADX are from 5.A.24. [APKMirror release and fingerprints](https://www.apkmirror.com/apk/sony-corporation/tv-6/tv-6-5-a-24-master-5-x-a-release/tv-5-a-24-master-5-x-a-android-apk-download/)

- **Cable listings.** `ProgramFetchTask` asks `ProgramDao.getProgramList` for one channel and time range. The digital cable guide (`DTV_CAB`) uses the tuner through `ProgramCacheControl`. On the MediaTek path, `MtkProgramInterface` requests the channel's events for the whole time range. It takes the title, start time, duration and description from those events. It handles present, following and scheduled events from the DVB Event Information Table (EIT). The grid request leaves the playing channel in place. A recording of the broadcast signal would be needed to establish exactly what the operator sends at a particular time. [DVB service information, ETSI EN 300 468](https://www.etsi.org/deliver/etsi_en/300400_300499/300468/01.16.01_60/en_300468v011601p.pdf)
- **Online programme details.** `ProgramDao.isUseNetData` selects the online grid for a set-top box and for a particular terrestrial configuration. Digital cable is outside those conditions. A separate detail lookup uses an existing title, channel and times to match an online airing. The APK includes Gracenote branding. The code examined does not identify which supplier furnished a particular entry on the tested TV.
- **Access from Thuis.** The MediaTek event reader belongs to the TV software and its implementation is absent from the APK. Sony also reads Android's programme table for a current-programme lookup. With the listing permission on the tested TV, a regular app could read 219 digital channels from Android's channel table and zero listings from its programme table. Sony's own TV provider and programme search have restricted read permissions. We found no documented interface through which an ordinary Android 9 launcher could retrieve this cable schedule. [Android TV Input Framework](https://source.android.com/docs/devices/tv)

## How the sources differ

Sony documents basic guide information supplied by broadcasters for channels installed on the television. Sony also documents an Internet Gracenote guide on supported models, offering more extensive programme information. The presence of Programme Guide does not by itself identify which source supplied a particular title, time, image or description. The older Guide/Search instructions are background information, not verified menu instructions for this Android 9 model.

Sources:

- [Sony: TV Guide Data](https://helpguide.sony.net/tv/iaepm1/v1/en/2_3_2_tv_guide_data.html)
- [Sony: normal guide and Internet Gracenote guide](https://www.sony.de/electronics/support/articles/00086718)
- [Android: channel and programme data in the system database](https://developer.android.com/training/tv/tif/channel)
- [Gracenote API access FAQ](https://developer.tmsapi.com/page/Frequently_Asked_Questions)
- [Gracenote getting started and current portal notice](https://developer.tmsapi.com/Getting_Started)

Gracenote's API documentation requires application access credentials and a contract for full/production access. The television's built-in integration does not supply a reusable public API account to Home. Do not extract or reuse Sony service credentials.

## Options identified on the tested firmware

1. Keep opening the installed Sony Programme Guide from Home's apps when the original guide is wanted. This uses Sony's existing working interface; it does not embed those listings in Home.
2. Extend Home so a tuner channel can use a separate guide source. The existing IPTV/XMLTV reader can provide the basis, but current connection/guide settings apply to IPTV sources, not built-in tuner sources. A tuner guide mapping is new work, not an already available switch. A selected IPTV source or an authorized XMLTV feed could supply listings while playback continues through the original tuner. Match explicit station identities, preserve tuner playback IDs, handle regional/time-shifted variants and missing mappings, and use the same listings in the grid, player and Home feed. Metadata requests must not open an IPTV stream.
3. Integrate Gracenote directly only with suitable independently obtained API access. This requires coverage and agreement checks as well as an adapter; it cannot be enabled with a television permission.

Option 2 is the practical route for an integrated guide on this tested firmware. A separate XMLTV feed avoids coupling digital TV's guide to the IPTV account; reusing the already connected provider would avoid needing another source but depends on that account remaining available.

The original device investigation used the installed dev37 build. Home's guide selection was restored to the previously selected Netherlands IPTV source. Evidence is private under `test-results/sony-vader-2026-11-08/tuner-guide/`.

## Follow-up in dev44

The **Additional guide** option now fills gaps from the XMLTV guide of an already connected source. Digital tuning, playback and recording capability remain with the selected TV input. The separate **Open TV guide** action opens Sony Programme Guide on inputs where the installed app can be resolved. The original observation above is from the physical television. The new implementation has been exercised with local fixtures. [Set up a digital guide](builtin-tuner-guide.md)
