# Built-in broadcast guide

Home reads the television's shared `TvContract` channels and programmes for a built-in digital tuner. Coax playback and EPG access are separate capabilities. A working digital channel does not prove that the manufacturer publishes its broadcast EPG to third-party applications.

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

## dev36 validation

Robolectric tests cover broadcast metadata, optional-column rejection, empty time-window fallback, cursor ordering, partial permission failures, null cursors, bounded scans, channel-index laziness and the real `LiveTvClient` guide/player paths. Activity tests cover debounced notifications and teardown. Browser tests cover Dutch warnings, immediate EPG updates, focus preservation, no full channel reload and the TV-app shortcut; the existing continuous-guide suite also passes.

These are local compatibility tests, not confirmation on the newly reported Sony television. Its model/firmware and exact launcher-rights error have not yet been supplied. Default-home/launcher-replacement permission handling was not changed in this release.
