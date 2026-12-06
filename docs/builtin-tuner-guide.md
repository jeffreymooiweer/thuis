# Built-in broadcast guide

Home reads the television's shared `TvContract` channels and programmes for a built-in digital tuner. Coax playback and EPG access are separate capabilities. A working digital channel does not prove that the manufacturer publishes its broadcast EPG to third-party applications.

## Use it on your TV

In dev46, select your digital cable input in the Thuis guide and open the details of a later programme. **Guide from MediaTek DVB-C** means the Sony tuner supplied that listing directly. Thuis checks while you browse. Device support is being tested. [Direct cable guide in dev46](sony-programme-guide.md#testing-the-direct-cable-guide-in-dev46)

To compare a listing on a compatible BRAVIA, choose **Sony · TV guide**. This opens Sony's full schedule.

1. Open **Live TV settings** and choose your digital input, for example **Digital**. Allow access to the channel list if the TV asks. Open **Programme guide**.
2. Start with **Digital TV only**. When the input shares titles and times, they appear in the guide automatically. The provider may share only the current and next programmes.
3. If some times are empty, choose **Additional guide** and select an IPTV account or a playlist with an XMLTV guide that you have connected. An Xtream account can offer its provider's XMLTV feed. The provider must actually serve an accessible XMLTV schedule for the channels you need. A feed with a different station name can be linked under **Match channels**.
4. Open an upcoming programme to see its time. Details identify a linked guide by name. Choosing **Watch now** still opens the digital channel. **Digital TV only** turns the link off.

When the digital guide is empty you can also reach **Additional guide** directly from the guide. On a compatible Sony input, **Open TV guide** opens the installed Sony Programme Guide. Other inputs offer the existing TV app where available.

## What the television receives

DVB cable, terrestrial and satellite services can carry an Event Information Table (EIT) alongside the picture and sound. A service can signal present/following listings and a longer schedule separately. The broadcaster and operator determine the information available for each service. [ETSI EN 300 468, sections 5.2.3 and 5.2.4](https://www.etsi.org/deliver/etsi_en/300400_300499/300468/01.20.01_60/en_300468v012001p.pdf#page=33)

The TV input decodes the signal. Thuis reads the channels and programmes that Android exposes to its app. A cable box connected over HDMI handles its own tuning and programme guide. Thuis can use programme data if the box or service also offers a supported network source. [Android TV Input Framework](https://source.android.com/docs/devices/tv)

Sony documents a broadcaster guide and, on supported models, an online guide with Gracenote information. A title visible inside Sony's app does not identify which source supplied it. The owner's Android 9 Sony shared digital channels while the tested rows had no programme titles accessible to Thuis. [Sony guide options](https://www.sony.de/electronics/support/articles/00086718) · [Device observations](sony-programme-guide.md)

## How linked channels work

Thuis checks broadcast listings first. A linked programme appears only in a time slot with no conflicting broadcast programme. The grid, Home feed, native player and recording lookup use the same tuner channel and start time. A guide lookup requests metadata without opening an IPTV stream. The linked feed uses the existing encrypted XMLTV cache and its size and refresh limits.

Automatic matching compares unique station names, ignoring case, spacing and a trailing picture-quality label such as HD. Region and time-shift names stay distinct. Ambiguous names need a manual choice. Thuis saves that choice per input using the broadcast network, transport stream and service identifiers when available. With a provider that omits those identifiers, a rescan may require matching the channel again. Changing the linked source starts a fresh set of matches.

## Reading and refresh

- `READ_TV_LISTINGS` remains a user-approved runtime permission. No new privileged permissions, root commands or provider writes are used.
- The lightweight channel-index request does not query programme data. Programme queries stay scoped to the visible channel IDs and requested time window.
- Optional programme columns are read by name. A provider rejecting optional columns is retried with the standard title/start/end projection.
- An empty time-window query is retried using the public URI for that same channel, with local overlap filtering. Each cursor is limited to 1,024 inspected rows; each batch reads at most 48 channels. This helps providers whose time-window URI is incomplete without reading unrelated channels or private authorities.
- The guide and native player share the reader. Empty data, a denied query, a provider error and partial results are distinguished. Programme metadata from successful channels remains available.
- While the launcher is in the foreground, a debounced `ContentObserver` watches public programme/channel changes. Returning to the launcher also invalidates the tuner EPG check. This avoids retaining an empty result for five minutes after broadcast listings arrive. Pausing or destroying the activity unregisters the observer and cancels pending work.
- A tuner warning is displayed directly in the guide, with refresh and a shortcut to the manufacturer's TV app. An empty query cannot establish whether the OEM database is empty or whether rows were filtered by the platform; the message deliberately says that the TV has not shared data.

## Platform limits

The [Android TV Input Framework](https://source.android.com/docs/devices/tv) describes the TV Provider channel/programme tables and their access boundaries. The [provider manifest](https://android.googlesource.com/platform/packages/providers/TvProvider/+/refs/heads/main/AndroidManifest.xml) distinguishes the runtime listing permission from the privileged all-EPG permission. The [provider query implementation](https://android.googlesource.com/platform/packages/providers/TvProvider/+/refs/heads/main/src/com/android/providers/tv/TvProvider.java) filters reads by package ownership or searchable rows. Home cannot turn private OEM listings into shared rows through a normal application permission.

## Original dev36 validation

Robolectric tests cover broadcast metadata, optional-column rejection, empty time-window fallback, cursor ordering, partial permission failures, null cursors, bounded scans, channel-index laziness and the real `LiveTvClient` guide/player paths. Activity tests cover debounced notifications and teardown. Browser tests cover Dutch warnings, immediate EPG updates, focus preservation, no full channel reload and the TV-app shortcut; the existing continuous-guide suite also passes.

These are local compatibility tests, not confirmation on the newly reported Sony television. Its model/firmware and exact launcher-rights error have not yet been supplied. Default-home/launcher-replacement permission handling was not changed in this release.
