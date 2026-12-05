# Country lineups and channel order

Thuis combines **enabled categories** for a country into one lineup for both the guide and native player. Channel-up/down, the on-screen channel browser, number keys and stream choices keep this lineup context. Individual categories remain available through search or **Individual categories**. The selected lineup is saved with the encrypted source configuration.

For Xtream accounts, only the selected country's enabled categories are fetched. Thuis never downloads the entire worldwide playlist to open one country. Metadata retrieval uses at most three concurrent requests, a 45-second batch deadline and a five-minute cache. A missing category produces a visible partial-load warning. Refresh retries it. Limits are explicit: 128 categories or 20,000 stream records per lineup; exceeding a limit produces an instruction to reduce the selection, without silently dropping channels. These requests retrieve metadata, not video streams.

M3U sources use `tvg-country`, channel prefixes and group names. Their country picker also offers **All countries**. Unrecognised groups remain available. Users can assign a provider category/group to a country or mark it unassigned through **Live TV → More → Settings → [source] → Channel lineup → Assign categories to countries**. An assignment is local to that source.

Duplicate stream IDs are collapsed across categories before variant grouping. Quality/codec variants keep their original streams, EPG IDs and category memberships. Existing favourite and layout aliases are retained. Regional, language, Extra and time-shift channels are not automatically treated as identical broadcasts.

## Divider filtering

**Hide category dividers** is enabled by default and can be switched off. It hides decorative headings such as `✦●✦ NL REGIONALE ✦●✦` and punctuation-only separators. A heading needs both a decorated envelope and a recognised category term; an actual EPG mapping protects the entry. Missing EPG, a country flag or a plus sign alone never makes a channel a divider. This is a conservative heuristic, not a universal provider standard. Streams are not deleted or probed to classify them.

## Ordering

**Country order** now uses an offline catalogue covering **50 countries and 78 country, region or language profiles**. The full inventory, provenance and example opening channels are in [the catalogue reference](channel-order-catalog.md). Main networks come first, followed by themes and natural name order (for example ESPN 2 before ESPN 10). Other countries retain thematic sorting and explicitly show that they do not yet have a curated main-network profile.

Open **Live TV → More → Settings → [source] → Channel lineup → Country and region order**. Only countries present in the enabled source categories or loaded playlist are shown. Choose a regional/language profile, the default, or **Themes and names only**. A short preview shows the first six priorities, not a promise that the provider carries them. The choice is saved separately per source and country. It changes priorities, not which countries or channels are enabled. Country preferences remain saved when switching to Provider order.

Regional choices include Flanders and Wallonia, German/French/Italian Switzerland, Scotland/Wales/Northern Ireland, four German regions, four Spanish regions, English/French Canada, Sao Paulo/Rio, and eight Indian language groups in addition to the national/Hindi baseline. Defaults do not guess the viewer's language, city or location. This is channel presentation support. The Live TV interface and country/profile labels are now Dutch; a full-app language selector remains future work.

Some profiles follow a documented terrestrial or provider sequence; others are **Thuis editorial main-network baselines**. The catalogue labels these separately. In particular, the US has no single national local-affiliate number sequence. Its profile uses recognised networks and exact local station call signs; it cannot infer a viewer's local market from an IPTV subscription. Users can still pin their preferred local channels.

Names are matched exactly after conservative spacing, case and accent normalisation, within the selected country. Known spellings such as ČT1 / CT1 and local-script names are included. The catalogue also contains exact regional names for selected UK/German networks and unique US/Canadian call signs. These are **sort aliases only**: they never change stream IDs, EPG IDs, grouping, favourites, language feeds, time-shifts or stream quality. An explicit regional priority wins over a generic network alias. No fuzzy prefix matching is used; ABC News Live, ABC +1 and an unknown ABC regional label do not become the national ABC channel.

Theme recognition includes French, German, Spanish, Portuguese, Italian, Nordic, Central/Eastern European, Turkish, Greek, Arabic and selected Asian category terms. This remains a heuristic over provider labels, not an authoritative genre database. Native country-name spellings are also recognised. Language words alone do not assign a country: for example `Suisse | Français` stays Switzerland. Unrecognised provider labels can always be assigned manually.

**Provider order** preserves the order returned by the provider and the enabled category sequence. In either mode the displayed lineup gets continuous, unique numbers; the provider's original number remains retained as metadata. Pinned channels take precedence in the guide and player. Changing the order never changes TV output resolution.

All matching is offline. The APK does not fetch a worldwide channel list, scrape reference websites or contact iptv-org. Only enabled provider categories are loaded as described above. Catalogue maintenance and data licensing are documented in the reference.

## Menus and future languages

Live TV country, quality, format and ordering selectors use Thuis choice sheets with OK, arrows, cancellation and focus restoration. Native stream/audio/subtitle choices use a matching sheet instead of Android's default radio-list dialog. System permission prompts remain system-owned.

Whole-app multilingual support is a future milestone. The new browser menu labels are grouped in a text dictionary and the new native choice labels use Android string resources. This release remains English. A future locale catalogue must also cover the existing home, setup, guide, player messages, installer, date/time formatting and country names; no incomplete language setting is exposed yet.

## Continuous guide and sports

The guide loads channel names automatically and virtualises visible rows, removing channel-page controls. Long temporary sport lists can collapse into source/country/network bundles without changing their stream identity. See [continuous guide and sports](continuous-guide.md) for recognition, programme loading, event filters, correction controls and zap preferences.
