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

The GitHub checks also run the host Java tests and audio checks. The release check compares both sounds in the signed APK with the bundled WAV files. Keep device backups, service accounts, signing credentials and personal test captures local.

## Branches and releases

Use **dev** for development and as the base for pull requests. Publish a stable release on **main** only when the maintainer explicitly requests it.

1. Choose a version for the release, for example `0.7.1-dev48` on dev or `0.7.1` on main. Increase the Android version code above all previous releases on both channels. Update the Android manifest, desktop package, Tauri configuration and Cargo package and lockfile. Set the same version and the release branch in `updates/channel.json`. Keep that file pointing at the last release between publications.
2. Build the APK with the existing publisher key using `python3 build.py --public-audio`. Verify it using `python3 tools/check-release-apk.py build/Thuis-VERSION.apk`, substituting the version. Commit the release on its branch, push it, and push the matching tag, such as `v0.7.1-dev48`.
3. Create a draft GitHub Release for that tag and attach the verified APK. Set its target explicitly to **dev** and mark it as a pre-release for an experimental build. For an approved stable build, target **main** and create a regular release.
4. In **Actions → Build installers and publish a release**, choose the matching branch and enter the tag. GitHub verifies the channel and signature, builds the desktop installers around the same APK, and publishes them together.

The launcher reads the selected branch’s channel file and checks the corresponding published release and APK digest. An update must have a newer version and match the package name and signing certificate. Changing channels keeps the installed version until a newer release is available there.
