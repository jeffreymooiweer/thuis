# IPTV connection and programme guide settings

Available from Live TV → More → Settings → source → Connection and guide. Setup also accepts a User-Agent before the first Xtream login. Existing accounts default to automatic guide mode with no change to credentials, selected countries, source IDs or playback format.

- The connection User-Agent applies to provider requests and live streams, including Media3 segments and recordings through the existing HTTP transport. Empty means the Home default. The optional guide User-Agent overrides only EPG requests (both Xtream and XMLTV).
- Automatic mode tries the Xtream short-guide API and falls back to the account's XMLTV endpoint on an error or an empty result. A custom XMLTV address may replace that fallback. Provider-only, XMLTV-only and disabled modes are explicit alternatives.
- XMLTV refresh intervals are 1, 3, 6, 12 or 24 hours (default 6). A signed minute offset, bounded to ±12 hours, adjusts display times without changing cached source timestamps. Refresh guide now invalidates metadata without reconnecting the account.
- Existing custom addresses stay hidden because they may include credentials. A blank input preserves the saved address; a separate switch removes it. Connection settings remain in the existing encrypted source registry. No credential-bearing URL is returned in settings responses or errors.

## Large guides and failures

The provider observed on 2026-11-02 returned HTTP 200 HTML with a database/Redis error for both EPG API actions. Changing User-Agent did not change this. Its XMLTV endpoint returned a valid approximately 79 MB schedule. This is a provider EPG backend failure, not evidence of an ISP block.

XMLTV is parsed as a stream, filtering EPG channel identifiers rather than Xtream stream identifiers. External entities and DTDs are rejected. Downloads have byte/time limits (128 MiB decompressed, 60-second processing deadline, bounded socket timeouts). Gzip is recognized by its signature. The normalized cache is not a huge in-memory XML string: compressed data is written in independently encrypted 64 KiB chunks using the device key. Completed imports replace the prior cache atomically; failed refreshes retain usable saved schedules. The cache is bounded to 20 MiB per source and 64 MiB overall, with a seven-day stale limit. Parsed schedules are bounded and populated for visible/loaded channels, without crawling additional provider categories. Concurrent requests for a source share its import. Provider EPG errors have a five-minute circuit breaker and imports have a 30-second retry interval.

The guide, Now/Today feed and live player use the same source guide settings. Programme metadata imports never open a live stream or consume a viewing connection.

## Sports UX

Sports bundles open a searchable channel picker instead of expanding an accordion. Network cards and channel rows use available cached channel logos with a text fallback. Unknown schedules are grouped by source, country and network; they are not labelled as confirmed live events. Source permission/setup controls live behind a single source-settings entry, rather than repeated tuner buttons in the guide footer. Channel indices and visible programme requests retain the existing incremental loading and remote focus model.

## Device-specific XMLTV verification

The provider sends a plain `DOCTYPE tv SYSTEM "xmltv.dtd"` declaration. Home ignores that declaration without loading the external DTD; internal subsets and entity declarations remain rejected. XMLTV processing parses timestamps only for requested channel IDs and reuses the timestamp pattern/formatter. This avoids spending the import deadline decoding hundreds of thousands of programmes for unrelated countries on slower TVs.
