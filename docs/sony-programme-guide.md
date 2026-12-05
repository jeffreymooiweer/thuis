# Sony digital programme guide investigation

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
