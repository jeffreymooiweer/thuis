# Build, test and release

## Toolchain

Use Python 3.11+, JDK 17, Android SDK platform 36 / build-tools 35.0.0, Node.js 22+ and the pinned pnpm version in `desktop/package.json`. Gradle, Android dependencies and desktop dependencies are pinned by their wrappers/lockfiles. No SDK, node_modules, signing key, private device evidence or compiled APK belongs in source control.

Set `JAVA_HOME` (or `THUIS_JAVA_HOME`) and `ANDROID_HOME` (or `THUIS_ANDROID_SDK`). On the original development workspace the build script also recognises a sibling `.local-tools` directory; new contributors should use the environment variables.

```sh
python3 build.py --public-audio
python3 prepare-release.py
cd desktop
pnpm install --frozen-lockfile
pnpm test
pnpm package
```

`build.py` builds and signs `build/Thuis-<version>.apk`. On a new checkout it generates a private development key in `.signing/`. Keep that directory private and backed up: Android requires a matching signer to update an installed package. A newly generated key cannot update an APK signed elsewhere. `prepare-release.py` stages only the current verified APK in `desktop/payload` and exports an allowlisted source tree/ZIP.

The intro uses the original dot click in `app/src/main/res/raw/startup_dot.wav`. Release APKs and desktop installers include this recording. `tools/generate-startup-audio.py` regenerates the opening chord. GitHub checks both sounds in the signed APK before packaging the installers.

To try a different click locally, run `python3 tools/prepare-startup-snap.py path/to/click.wav`. It trims and normalizes the supplied PCM16 recording and stores it in the ignored `.local-audio/` directory. Ordinary `python3 build.py`, Gradle builds and the browser preview pick up this override. Use `--public-audio` to build with the bundled recordings for distribution. `python3 prepare-release.py --source-only` exports just the source.

The default installer targets are Windows x64 portable EXE, macOS x64/arm64 ZIP and Linux x64 tar.gz. For the Linux `.deb` installer (Zorin OS, Ubuntu and Debian-based distributions) and the portable archive, run `pnpm exec electron-builder --linux --x64 --config electron-builder.linux.cjs --publish never` from `desktop/`. This configuration also provides readable installed resources, translated application-menu names and AppArmor integration. Desktop packages are not code-signed/notarised unless the maintainer configures the relevant platform signing. Build/CI success does not imply physical testing of those operating systems or television models.

## Language assets

The shared catalogue lives in `i18n/`. Run `python3 tools/build-locales.py` after editing translations; it generates both application packs and Android string resources. `build.py` runs this step automatically. `python3 tools/check-locales.py` validates placeholder integrity and authored UI coverage. The translation model is not a build or runtime dependency.

## Local checks

Install the desktop dependencies first. For pure Java tests obtain `org.json:json:20240303` from Maven Central, verify SHA-256 `3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed`, and set `THUIS_JSON_JAR` to its path.

```sh
node --test desktop/tests/*.test.cjs tests/core.test.cjs tests/config.test.cjs tests/guide.test.cjs tests/sports.test.cjs tests/search-model.test.cjs
python3 tests/run-java.py
./gradlew --no-daemon :app:testDebugUnitTest
python3 tests/startup-audio.test.py
python3 tests/run-browser.py
xvfb-run -a node tests/desktop-i18n.cjs
```

The local Android view tests use [Robolectric](https://robolectric.org/getting-started/) with native graphics. They exercise the real playback overlay, remote-key handling and Activity/player wiring, and render PNGs into `test-results/live-player-redesign`. The Activity tests use a fake player: they do not verify video decoding, HDR, DRM or a real tuner. First use downloads the pinned test runtime; no ADB connection is made.

The browser runner starts and stops its own loopback preview server. Install Playwright Chromium, or set `THUIS_CHROMIUM` to an installed Chromium/Chrome executable. `THUIS_NODE` can select the Node binary. `THUIS_PREVIEW_URL` optionally targets an already running local preview. Browser fixtures implement the native bridge in memory and never run ADB.

For a packaged Linux smoke test, build the Linux package and run `xvfb-run -a node tests/desktop-smoke.cjs`. This injects a fake ADB executable and cannot operate a television.

Manual browser preview:

```sh
python3 preview.py --port 8765
```

Open `http://127.0.0.1:8765`. Demo artwork is from Blender Open Movies with attribution. The browser preview cannot validate Android decoders, DRM, tuner permissions, Home routing or device sleep/wake.

For opt-in service testing, see [the isolated lab](../tools/lab/README.md). Keep production requests and downloads separate. A test should not wake or interrupt a real television without the owner's agreement.

## Continuous integration

The build workflow runs unit/JVM/browser checks and Android lint, assembles a development APK and packages each desktop target. Pull requests use an ephemeral development signer. For a tagged official release, supply the persistent `THUIS_KEYSTORE_BASE64` and `THUIS_KEYSTORE_PASSWORD` repository secrets; the workflow requires them for tags and removes the temporary key directory afterwards. Never put their values in source, logs, issue comments or release notes.

Version names in `app/src/main/AndroidManifest.xml` and `desktop/package.json` must match, and Android versionCode must increase for updates. Tags use `v<version>`. CI uploads build artifacts; it does not automatically publish a GitHub Release. Review the artifacts and signer before publishing a release.

## Public source export

`prepare-release.py` uses an explicit allowlist. It rejects private workspace paths, private keys and common credential patterns. Source excludes `test-results`, `.signing`, local caches, generated builds, device dumps, old research helpers, server credentials and private reference files. The archive includes the two bundled sounds, the opening chord generator and the audio credits.

Review the generated `build/public-source/home-atv` tree before the initial push. Run checks from that tree too; a clean export must build without relying on hidden workspace files. Keep personal development notes outside the public export.
