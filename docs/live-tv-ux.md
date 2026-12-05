# Live TV experience

The dev13 redesign separates watching television from managing sources. The Live TV UI is Dutch for this iteration; this document and the repository remain English. Provider-owned channel names, programme titles, descriptions and stream names are preserved.

## Findings and resulting navigation

The former Guide, Sports, On now, Channels, Favourites and TV apps tabs presented several views of the same channels. A second source/category toolbar and repeated settings links added competing routes. Channel details mixed the primary watching action with specialist stream and grouping controls. A single long settings list also exposed disconnected services and technical preferences before the user's own sources.

The main screen now has only **Tv-gids** and **Sport**. **Zoeken** searches channel names and loaded programme information. **Zenders** holds the source, country and favourite filters shared by both views. **Meer** contains TV apps, refresh and settings. Earlier/Now/Later controls stay beside the guide's context line. Active query and filter state is visible and can be cleared directly.

| Task | Dutch interface route |
| --- | --- |
| Watch a channel | Tv-gids → programme/channel → Nu kijken |
| Open a connected media service | Tv-gids → programme/channel → Open [service] |
| Keep a favourite | Programme/channel → Bewaar favoriet |
| Show favourites | Zenders → Alleen favorieten |
| Switch country | Zenders → Land · [source] |
| Search a programme/channel | Zoeken |
| Narrow sports events | Sport → Zenders → Sport kiezen |
| Open an installed TV app | Meer → Tv-apps |
| Refresh the guide | Meer → Gids vernieuwen |
| Add a source | Meer → Instellingen → Bron toevoegen |
| Change enabled countries | Instellingen → source → Beschikbare landen beheren |
| Compact event feeds / zap preferences | Instellingen → Zenders en zappen |
| Quality, pinning, hiding or sport classification | Programme/channel → Zenderopties |
| Manually merge/split stream variants | Zenderopties → Afspeelkwaliteit → Zenders samenvoegen of splitsen |

Country setup starts with whole-country checkboxes, including a partial-selection state. Individual provider categories remain available in an explicit advanced view. This distinguishes the countries available in a source from the current country being browsed. Optional M3U authentication and stream format sit behind **Extra verbindingsopties**.

## Interaction and feedback

- Nested live settings and channel options have explicit Back routes. Custom choice sheets restore the control that opened them. Removing a focused row or empty-state action no longer sends focus to the main navigation rail.
- Future/past programme details explain that **Nu kijken** opens the channel's current live broadcast. They do not imply catch-up or future playback.
- Empty favourites/search results offer **Alle zenders tonen**, rather than asking the user to configure the source again.
- Watching retains the compact native overlay. Icons have Dutch accessible names and one context hint for the selected action. No labels are placed under every icon.
- Application-authored source failures use Dutch, actionable messages. Unknown exception details are replaced by a generic message rather than exposing a credential-bearing URL. The native player and browser share the vetted message catalogue. The guide never translates provider content.
- The header reserves space for the clock/wordmark; sheets use the same aligned full-width controls.

The earlier demand-driven channel loading, virtual rows, source identity, variant preferences and sports bundles are retained. This change does not modify display modes, video rendering or broadcaster metadata. It does not add a full-app language selector.

## Validation

`tests/live-ux.test.cjs` exercises the first-use path, reduced navigation, parent/focus restoration, advanced-option disclosure, favourites recovery, search, future-programme wording and four layout sizes. Existing live-TV, Xtream, lineup, variant, continuous-guide and combined-guide suites cover the actual revised routes. Native tests cover translated status messages, safe exception fallback, icon hints and playback controls. Screenshots are rendered from application code with deterministic test data; they are not evidence of real-provider playback on a physical TV.
