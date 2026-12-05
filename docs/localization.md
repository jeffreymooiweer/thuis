# Language support

Thuis and the desktop companion include 46 offline language options. On first launch they follow a supported system language, or use English. The TV wizard and **Settings → Language** offer an explicit choice. The desktop language selector is in the sidebar. Each application remembers its own preference.

Changing the application language preserves service connections, channel choices, app order and other settings. It does not change Android's system language. Android settings screens, the existing screensaver, other installed apps and service-provided titles/descriptions keep their own language. The system keyboard remains available for search in other writing systems.

## Intro

The introductory word “thuis” is translated according to the selected language. The animation, dot cue at two seconds and selected audio are unchanged. Longer words scale to fit. Arabic, Persian and connected Indic/Thai scripts animate as a complete word to preserve letter shaping. Grapheme segmentation is used where available; older supported WebViews have a combining-mark fallback. The same localized name now appears throughout the launcher and desktop app: wordmarks, setup, settings, messages and window titles. For example, English uses **home** in the wordmark and **Home** in prose; German uses **zuhause / Zuhause**. Android app and service labels use localized resources and follow the TV system language when shown by another app or system settings; in-app text follows the app language choice.

## Review status

Dutch TV copy is the existing source wording. The English catalogue has been edited in context. Other catalogues, including new Dutch desktop copy, are machine-assisted drafts with separately edited navigation, controls, settings headings, language choice and time units. They are not certified native-speaker translations. Long technical explanations and idiomatic wording still need review before a broad public release.

Invalid or unreliable entries fall back to English. The initial catalogue has **no missing messages or active English fallback entries** after corrections. The generated report separates these from missing keys and invalid placeholders; the latter must be zero for a release candidate. Structural validation is not a claim of linguistic accuracy. Traditional Chinese drafts are converted to traditional characters, with core controls edited separately.

Only English and the selected pack load into the TV or desktop renderer. Android's message cache retains at most three packs. No translation service, account, model, internet connection or telemetry is needed at runtime. The model used to draft the catalogues is not distributed or required to build the project.

## Supported choices

| Code | Language | Intro |
| --- | --- | --- |
| en | English | home |
| nl | Nederlands | thuis |
| de | Deutsch | zuhause |
| fr | Français | maison |
| es | Español | casa |
| it | Italiano | casa |
| pt | Português | lar |
| pt-BR | Português (Brasil) | lar |
| da | Dansk | hjem |
| sv | Svenska | hemma |
| nb | Norsk bokmål | hjem |
| fi | Suomi | koti |
| is | Íslenska | heim |
| pl | Polski | dom |
| cs | Čeština | domov |
| sk | Slovenčina | dom |
| hu | Magyar | otthon |
| ro | Română | acasă |
| bg | Български | дом |
| hr | Hrvatski | dom |
| sl | Slovenščina | domov |
| sr | Српски | дом |
| el | Ελληνικά | σπίτι |
| tr | Türkçe | ev |
| ru | Русский | дом |
| uk | Українська | дім |
| ar | العربية | البيت |
| he | עברית | בית |
| fa | فارسی | خانه |
| hi | हिन्दी | घर |
| bn | বাংলা | বাড়ি |
| ta | தமிழ் | இல்லம் |
| id | Bahasa Indonesia | rumah |
| ms | Bahasa Melayu | rumah |
| th | ไทย | บ้าน |
| vi | Tiếng Việt | nhà |
| ja | 日本語 | ホーム |
| ko | 한국어 | 홈 |
| zh-Hans | 简体中文 | 家 |
| zh-Hant | 繁體中文 | 家 |
| et | Eesti | kodu |
| lv | Latviešu | mājas |
| lt | Lietuvių | namai |
| ca | Català | llar |
| af | Afrikaans | tuis |
| sw | Kiswahili | nyumbani |

Arabic, Hebrew and Persian use right-to-left layouts. Navigation edges, app reordering, scroll positions, sheets and native playback controls follow the reading direction. Video itself is not mirrored. Seeking remains physical: right moves forward, left moves backward. Regional number/date formats are retained when the system region matches the selected language.

## Editing translations

- `i18n/messages.json`: authored source messages and references. Keys are stable source wording; provider content and protocol identifiers must never become keys.
- `i18n/locales/<code>.json`: complete baseline catalogues.
- `i18n/overrides/<code>.json`: context-specific corrections, applied after the baseline.
- `i18n/fallbacks.json`: explicitly documented English fallback entries.
- `i18n/languages.json`: supported choices, direction, intro word and review status.
- `i18n/android-strings.xml`: native source resource names. Generated Android resources must not be edited by hand.

Preserve every `{0}`, `{1}`, `%1$s`, `%1$d` and `$1` argument exactly, including repeated arguments. Preserve `{appName}` in authored Home messages: the builder expands it using the selected language’s intro word with an initial capital. Keep the stable source message keys unchanged. Preserve other brands and technical identifiers. Use complete message templates instead of joining translated sentence fragments. Keep labels concise without losing a warning or negation. Dates and numbers use the selected locale; never translate passwords, URLs, package names, request statuses used as protocol values, titles, cast names or EPG data.

```sh
python3 tools/build-locales.py
python3 tools/check-locales.py
python3 tests/run-browser.py i18n
./gradlew --no-daemon :app:testDebugUnitTest
xvfb-run -a node tests/desktop-i18n.cjs
```

The builder writes matching packs into `app/src/main/assets/i18n` and `desktop/src/ui/i18n`, and creates native Android string resources. `build.py` runs the builder automatically. Both the source catalogues and generated assets are included in the public source export. Additional languages also need to be added to the allowlists in `LauncherConfig.java` and `config.js`.

The browser tests exercise all language choices, mirrored remote navigation, persistence, missing-pack fallback, settings scrolling, translated intro layout and provider-title isolation. Existing Dutch and English regression fixtures select their language explicitly. Android tests exercise locale wrapping, resources, settings preservation and native RTL controls. The Electron integration test uses a fake ADB executable and verifies language changes, persistence and operation locking. These local tests do not certify every manufacturer's fonts, firmware or physical remote.

## Implementation references

- [Android application language support](https://developer.android.com/guide/topics/resources/app-languages) and [language resources](https://developer.android.com/training/basics/supporting-devices/languages).
- [Electron system language APIs](https://www.electronjs.org/docs/latest/api/app).
- [Unicode grapheme segmentation in JavaScript](https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Intl/Segmenter).
- Draft text was generated locally with [M2M100](https://huggingface.co/facebook/m2m100_418M), then validated and edited. The [CTranslate2 conversion](https://huggingface.co/gn64/M2M100_418M_CTranslate2) was pinned to revision `18e406c615ef2991fa74d53734bf66b0a6b10cb4`; model SHA-256 `a1826980fc5c037e69c7ac94fcb56c03001a66f380eb71863cc0a3879e71421b`. Neither model weights nor translation tooling enter the application or public export.
