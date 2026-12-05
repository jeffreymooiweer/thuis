# Smart TV tracking and the cleanup review

Reviewed 31 October 2026. This research informs the Android TV / Google TV desktop cleanup tool. It is not a finding about the connected TV's network behaviour.

## What the recent LG debate establishes

Gamers Nexus published [216,000,000 Spy TVs | The LG Smart TV Problem](https://www.youtube.com/watch?v=6IFVTcM28KA) and [LG Says We're Fake News](https://www.youtube.com/watch?v=ToP9xfLDSME). Its allegations include privacy and security concerns; the videos should not be reduced to a claim that every television is infected. The accessible video pages did not provide a full transcript for this review, so individual exploit demonstrations have not been independently reproduced or verified here.

In its [12 September statement](https://www.lg.com/global/newsroom/news/statements/statement-understanding-privacy-on-lg-smart-tvs/), LG disputes continuous recording of conversations. LG describes local wake-word processing, opt-in voice/ACR features and separate advertising consent. This is the manufacturer's position, not an independent validation. Those reports concern LG's webOS; they do not identify Android package IDs that Home can safely disable. Home neither supports webOS cleanup nor promises to repair those reported vulnerabilities.

## Evidence relevant to Android TV

| Issue | Evidence and scope | Product response |
| --- | --- | --- |
| Viewing recognition, including external sources | [IMC 2024 researchers](https://arxiv.org/abs/2409.06203) observed ACR on HDMI on tested LG/Samsung sets; opting out stopped the observed ACR-server traffic. The study does not establish behaviour on every model or firmware. | Explain that a new launcher does not disable TV-level recognition. Keep consent review separate from package enablement. |
| Samba recognition | [Sony's product-specific description](https://www.sony.co.in/electronics/support/articles/00378260) covers viewing recognition across tuner, apps and HDMI. [Samba's opt-out instructions](https://samba.com/privacy-center/notice-of-right-to-opt-out) distinguish disabling the service from limiting personalised ads. | Match the known service and consent UI separately. Show model-dependent opt-out steps, then allow the existing reviewed service action. No claim that disabling only the UI stops recognition. |
| Anoki recognition | [Anoki's own policy](https://anoki.ai/privacy-terms/en/privacy-policy) describes viewing information, HDMI source, identifiers and advertising uses, plus Google TV and Android TV opt-out paths. | Show the guide when exact known components are present, including on ODM brands. Controller actions remain manual; consent-only presence never means recognition is running. |
| Usage reporting and ads | [TCL's privacy controls](https://www.tcl.com/global/en/tcl-privacy/privacy-control) describe consent for device/system/network/usage data and advertising preferences. | Display TCL-specific guidance only on matching brands; keep documented reporting components and retained functions individually reviewable. |
| Microphones | [Google's TV voice documentation](https://support.google.com/googletv/answer/16522213?hl=en) describes hands-free operation, possible unintended activation, microphone switches and account settings. [Sony](https://www.sony.com/electronics/support/articles/00201366) documents model-specific switches. | Guide the user through permissions and hardware controls. Do not infer recording from an installed assistant package or silently disable voice search. |
| Actual malware in firmware | [HUMAN's BADBOX 2.0 investigation](https://www.humansecurity.com/learn/blog/satori-threat-intelligence-disruption-badbox-2-0/) concerns compromised consumer devices and fraud infrastructure. | Separate malware from OEM analytics. Keep firmware updates protected. Certification and an app scan cannot establish that firmware is clean; uninstalling a few apps is not a verified remedy. |

[RTINGS' original testing](https://www.rtings.com/tv/learn/research/smart-tv-tracking) also distinguishes ACR traffic from separate app telemetry, tests several platforms, and illustrates the limits of network evidence. Declining one tracking feature does not establish that every app stops transmitting data. Endpoint contact alone is not proof of its payload or an infection.

## How the desktop app represents this

Four compact topics replace the repeated per-app privacy findings: viewing recognition; usage and advertising; microphone and permissions; firmware security. Opening a topic shows applicable guidance and relevant apps. Choosing an app opens the same consequence sheet used in cleanup; changes still require the normal final plan confirmation.

The data model distinguishes enabled service, disabled service, consent UI only, package not detected, and manual check. It never maps an absent package to “tracking stopped”, “spyware-free”, “safe” or “infected”. The visible counters count enabled packages, not running processes or transmissions. With zero known enabled services, the card asks the user to check settings instead of giving an all-clear.

Research changes do not relax existing core/shared-UID protections, add generic manufacturer-wide deletion rules, or automatically disable unfamiliar analytics-looking names. Package evidence remains independently reviewed; no LG or Samsung package guesses were added. Unknown firmware components remain outside the scope of an ADB app inventory.
