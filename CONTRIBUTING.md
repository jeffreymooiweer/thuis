# Contributing to Thuis

Thuis is in development. The Android package name is `nl.thuis.launcher`. Keep navigation usable with a remote, preserve saved settings on upgrade and test new features with the memory-saving option enabled.

## Run locally

Use JDK 17, Android SDK Platform 36 with Build Tools 35.0.0, Node.js 24, pnpm 11.25.0, Python 3.11 or newer and Rust stable. Set `JAVA_HOME` and `ANDROID_HOME` for your installation. Run these commands from the repository root on Linux or macOS.

```sh
(cd desktop && pnpm install --frozen-lockfile)
python3 build.py --public-audio
python3 tools/stage-desktop.py
(cd desktop && pnpm exec tauri dev)
```

On Windows use PowerShell in each named directory, the `python` command and `gradlew.bat`. On Linux install the Tauri GTK and WebKit development packages. The desktop app uses the system webview and bundles a Node worker for device management. The Linux packaging helper also builds a Debian package locally.

The first local Android build generates a developer key in `.signing/`. Keep the same key for your own installations. Only builds signed by the project publisher can update the public app. Signing material stays with its owner.

## Check a change

```sh
python3 tools/check-locales.py
(cd desktop && pnpm test)
(cd desktop && pnpm exec playwright install chromium)
python3 tests/run-browser.py
./gradlew --no-daemon :app:testDebugUnitTest
```

The GitHub checks also run the host Java tests and audio checks. Public source includes redistributable startup audio. Keep device backups, service accounts, signing credentials and personal test captures local.

## Publish a development preview

1. Change the version in the Android manifest, desktop package, Tauri configuration and Cargo package and lockfile. Increase the Android version code. Use a version such as `0.7.0-dev41`. Commit, push, then create and push its matching tag, such as `v0.7.0-dev41`.
2. Build the public APK locally with the existing publisher key. Run `python3 build.py --public-audio` and `python3 tools/check-release-apk.py build/Thuis-0.7.0-dev41.apk` using your version.
3. Create a draft GitHub Release for that tag and attach the verified APK. Mark a development version as a pre-release.
4. In **Actions → Build installers and publish a release**, choose **Run workflow** and enter the tag. GitHub builds the Windows, Mac and Linux installers around that exact signed APK. It publishes the draft once the packages succeed. A failed build leaves the draft available for a retry.

The launcher reads published GitHub Releases. Each update must include its versioned APK and the SHA-256 digest that GitHub adds to uploaded assets. Android also checks the package name, higher version code and signing certificate. Private repository assets require authentication and cannot be distributed to a TV by this public update feed.
