# TV interface language

The development TV interface is Dutch. Version 0.7.0-dev14 extends the Live TV translation to the home screen, media libraries, search, watchlist, setup wizard, service connections, requests, settings, preview messages and Android notifications. Accessibility labels, input hints, generated counts and time units use the same language.

Application controls and service data are separate. Media titles, personal library names, programme descriptions, character names and app names retain their source wording. A provider can therefore return English content inside the Dutch interface. The launcher does not change server metadata or the system language of Android, Sony or another installed app. Documentation and source comments remain English.

API field names, action identifiers and stored configuration values do not change. `text.js` maps request statuses and known credit labels only at presentation boundaries. In particular, `Requested`, `Available` and `Processing` still govern duplicate-request prevention. Android request/catalogue failures use the vetted `app-messages-nl.json` catalogue; an unknown network error receives a Dutch fallback rather than exposing raw exception details. Existing privacy-filter messages from older English builds are recognised too.

The local `dutch-ui` browser suite visits 47 screen states, scans visible controls and accessibility labels for old English UI text, checks horizontal fit and focus at 960×540, 1280×720, 1920×1080 and 3840×2160, and verifies that an already requested title cannot be submitted again. Provider title/description preservation is asserted separately. Existing browser, Java and native Android suites cover the service and playback flows. These are local fixtures, not a claim of physical playback testing on every television.

There is no language picker or complete multilingual resource system yet. A future language choice must continue to separate presentation text from protocol values and provider content. Public-source exports contain only distributable audio; the owner's personal intro sound remains a local build override.
