# TV cleanup catalogue and manual selection

Catalogue revision `2026.10.31.2` describes 214 exact package identities. The catalogue is part of the desktop app and works offline. Scanning reads installed package state; neither a scan nor choosing a preset changes the TV.

## Presets

- **Light:** documented manufacturer promotions and retail demonstrations.
- **Balanced:** Light plus selected analytics, content-recognition and feedback components.
- **Extended:** Balanced plus selected optional help and extras, such as printing and Play Games. Check whether you use these functions before applying.
- **Custom:** no automatic selection. Choose individual apps and review each effect. A separate, initially unchecked option permits unreviewed system packages to be selected for **disable only**, within the remaining core/component protections.

Presets are suggestions, not quotas. A package must be installed, enabled, eligible for the level, and unprotected to be proposed. Already-disabled packages are counted and visible in their own filter. An empty preset explains these exclusions and offers **All apps**. Streaming services, purchased-content apps, optional casting receivers, voice assistants and uncertain mixed-purpose services are not automatically selected.

Each documented entry has a readable name, purpose, consequence, category, source, review date and evidence type. “Optional” means a feature the user may want; it does not mean spyware or bloatware. Analytics and consent screens are distinguished from content-recognition services. Disabling a consent screen alone does not establish that recognition has stopped.

## Package-level coverage

The exact identities cover common Google/Android apps and components found on Sony, TCL, Xiaomi, Philips/TP Vision, Sharp, Thomson/Expressluck, Hisense **Android TV**, NVIDIA SHIELD and Panasonic/Skyworth Android TVs. This does not cover VIDAA-only sets, Tizen, webOS, or every firmware sold under those brands. Retail brand and Android manufacturer can differ; exact known package identities are more useful than rejecting every package on an unfamiliar ODM name.

Source groups include original device reports for:

- [Sony BRAVIA VH21 EU](https://github.com/Gathin23/cleanyourtv/blob/main/examples/sony-bravia-4k-vh21-eu/debloat.txt) and [Sony UK catch-up integration](https://github.com/Gathin23/cleanyourtv/blob/main/docs/devices/sony-youview-uk-catchup.md).
- [TCL 55C815](https://github.com/Gathin23/cleanyourtv/blob/main/examples/tcl-55c815/debloat.txt) and [55C745](https://github.com/Gathin23/cleanyourtv/blob/main/examples/tcl-55c745/debloat.txt).
- [Philips 65OLED907](https://github.com/Gathin23/cleanyourtv/blob/main/examples/philips-65oled907/debloat.txt) and [55OLED708](https://github.com/Gathin23/cleanyourtv/blob/main/examples/philips-55oled708/debloat.txt).
- [Xiaomi Mi Box S second generation](https://github.com/Gathin23/cleanyourtv/blob/main/examples/xiaomi-mi-box-s-2nd-gen/debloat.txt).
- [Sharp 32FI4EA](https://github.com/Gathin23/cleanyourtv/blob/main/docs/devices/sharp-32fi4ea.md) and [Thomson 40FG2S14W](https://github.com/Gathin23/cleanyourtv/blob/main/docs/devices/thomson-40fg2s14w.md).
- [Hisense A4 Android 11](https://github.com/Gathin23/cleanyourtv/blob/main/examples/hisense-hismarttv-a4-android11/debloat.txt), [SHIELD Pro 2019](https://github.com/Gathin23/cleanyourtv/blob/main/examples/nvidia-shield-tv-pro-2019/debloat.txt), and [Panasonic TH-40HS550K](https://github.com/Gathin23/cleanyourtv/blob/main/examples/panasonic-th-40hs550k/debloat.txt).
- [UAD-NG](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation), Android architecture documentation and individual Play Store listings for app identity/function.

Runtime links are pinned to a source revision where available. Descriptions and policy are authored for this project; upstream descriptions and blanket uninstall lists are not redistributed. Reports on another owner's hardware are evidence to review, **not certification on all TVs**. The catalogue deliberately declines some upstream removal suggestions: firmware updating, setup/recovery, shared TCL services, Philips source controls, and SHIELD's recommendation/phone-remote integration remain protected.

## Protections and recovery

Retained functions are mapped to actual dependencies. A Sony `.dtv` namespace alone is not evidence that an app provides broadcast TV. Likewise a Google app can be optional without disabling Google Play services. Known catch-up shortcut packages are not mistaken for the actual Home launcher.

Hard protections include recognised essential packages, currently registered Home handlers, enabled accessibility services, and unreviewed system names indicating control/framework duties. The original supported launcher is handled by the separate launcher replacement workflow. Unreviewed system components are never preset recommendations. Their manual option does not bypass these protections, allow uninstall, or imply that the package is safe.

Preview re-reads the inventory and selected package state, refuses shared/privileged UIDs, binds to the current device/user/firmware, and records consequences. Apply checks current Home/accessibility protection again as well as package state, writes the recovery journal before changes, and stops on disagreement. Undo restores the recorded state rather than enabling everything indiscriminately. Existing limits of Android permissions, firmware changes and recovery still apply.

## Validation scope

Development used simulated device inventories and a previously saved Sony inventory; **no TV was modified** for this revision. Brand coverage is catalogue/fixture coverage, not a physical test on every brand. The saved Sony inventory contained 271 packages, including 21 already disabled; its catalogue matches and suggestions can differ from the current TV state.

English and Dutch wording is authored and reviewed here. Additional language drafts use local machine translation and placeholder checks; they still need native-language review, particularly technical consequences. Models and translation runtimes are development tools only and are not bundled. The installed application sends no package inventory to a translation service.

### Desktop dev23 presentation and privacy classification

Revision `2026.10.31.3` retains the same 214 package rules and preset eligibility. It adds an explicit consent/service distinction for documented recognition components and state-aware privacy guidance. Compact rows and a separate consequence sheet replace per-row disclosure sections; the list remains searchable by the full package ID. See [TV privacy research](tv-privacy-research.md) for sources, platform limits and the meaning of enabled-package counts.
