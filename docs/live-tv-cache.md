# Persistent channel and logo cache

From dev17, Xtream category responses and M3U, HDHomeRun and TVHeadend channel lists use an app-private disk cache. A subsequent visit can load saved channel names, numbers, groups and logo references after an app or TV restart. This does not eagerly fetch every category or image: only requested categories/documents and displayed channel logos are saved. M3U and tuner APIs that return a whole document retain that provider limitation.

## Freshness and refresh

Channel documents are fresh for one hour. Older documents, up to seven days old, are returned immediately while a background request refreshes them. Refreshed Xtream data becomes visible on the next index traversal, keeping an active scroll cursor stable. The short in-memory index cache also expires, even with frequent visits. The existing Refresh action bypasses saved channel documents, one demanded category at a time. Programme schedules remain on their separate, shorter-lived EPG path; caching a channel list does not freeze programme information.

The guide and native player share the logo cache. Images are fresh for seven days, can remain visible during background refresh for up to thirty days, and are keyed by account and image URL. A changed URL cannot reuse the old logo. Repeated requests share one in-flight download; failed requests have a one-minute retry delay. A failed or invalid refresh does not replace a usable saved entry. Playback still requires a working stream and a valid provider subscription.

## Limits and privacy

Storage is bounded to 32 MiB / 256 channel documents and 16 MiB / 512 logos, evicting least-recently-used files. Encoded logos additionally have a 2 MiB / 48-entry memory ceiling; decoded player thumbnails keep their existing bounded memory cache. Logos must be recognised raster images, at most 250 KB and 2048 × 2048 pixels. Channel documents retain their existing response-size limits.

Channel documents can contain private stream URLs, so they are encrypted with AES-GCM using the device's Android Keystore key. Hashed filenames contain neither URLs nor credentials. If encryption or storage fails, the current network response is still usable, but no plaintext channel file is written. Disconnecting a source removes its channel and logo cache, and pending refreshes cannot recreate it. Cache storage is excluded from Android backup and can be reclaimed by Android or cleared with the system's Clear cache action. Normal launcher settings and connections are separate.

## Scope and validation

This cache covers the standalone TV-source integrations above. Plex, Emby and Jellyfin retain their separate media artwork caches; their channel-list APIs are not changed by this feature. Built-in Android TV tuner listings continue to use the local Android TV provider.

Local cache tests cover cold-process reuse, offline/stale reads, single-flight downloads, refresh, invalid responses, credential/account isolation, changed logo URLs, source removal during refresh, eviction and incremental guide/player integration. These are fixture tests, not measured startup timings on every television.
