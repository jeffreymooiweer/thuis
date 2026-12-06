# Thuis

Thuis is a personal home screen for your TV. It brings your apps, films and live channels together in a layout you can use with a remote. You can also use it just for your apps.

The TV app runs on Android TV and Google TV starting with Android 8. The desktop installer is for Windows, macOS and Linux. Samsung TVs running Tizen and LG TVs running webOS are planned for the future.

## Put Thuis on your TV

1. Open **Downloads** and choose the file for your computer from the table below. Open the downloaded installer. [Downloads and release notes](https://github.com/jeffreymooiweer/thuis/releases)
2. Open **Thuis Installer**. Choose **Prepare your TV** and follow the pictures to turn on debugging. This lets your computer install the app. Connect the computer and TV to the same home network, or use a supported USB connection.
3. Select your TV in the installer. Approve the connection on the TV if Android asks. Choose **Install**, then **Open on TV**.
4. Try Thuis with your remote. When you are ready, choose **Make Thuis the home screen** in the desktop app. The installer also has a **Restore** option.

| Your computer | File to choose under Assets |
| --- | --- |
| Windows 10 or 11, 64-bit Intel or AMD | `Windows-x64.exe` |
| Mac with an Apple M-series chip | `macOS-Apple-Silicon.dmg` |
| Mac with an Intel processor | `macOS-Intel.dmg` |
| Ubuntu, Debian, Mint or Zorin | `Linux-x64.deb` or `Linux-arm64.deb`, matching the computer |
| Other desktop Linux distributions | The `.AppImage` for your computer. Allow it to run as a program and open it. |

The full file names start with **Thuis-Installer** and include the version. If your installer asks for Android Platform Tools, use its download button, unzip Google's download and select **adb** (Windows calls it **adb.exe**). On Ubuntu, Debian and Zorin the package manager can install ADB with the desktop app. If you already install Android apps yourself, the **Thuis-….apk** file goes directly on the TV.

## Update the TV app

By default, Thuis checks GitHub for new releases once an hour while the launcher is open. Time spent in another app or with the TV off counts toward that hour. If a check is due, Thuis runs it shortly after you return. If a check fails, Thuis tries again after 30 minutes. A reminder appears in the upper-right corner of the home screen when an update is available. Choose **View update** to see the details, then **Install update** when you are ready. Android asks you to confirm.

To change this, open **Settings → Help and guidance → Launcher updates**. Turn **Check for updates automatically** on or off. With it off, choose **Check now** whenever you want to look for an update.

**Experimental updates** is on by default. With it on, Thuis offers development releases from **dev**. Turn it off to receive stable releases from **main**. Both settings are saved on your TV. When you change channels, your installed version stays in place until the selected channel offers a newer one. After you confirm an update, Thuis reopens on supported TVs. If Android asks for permission, allow Thuis to install updates and return to the launcher. Choosing **Later** on a reminder hides it for that version.

If you have dev39 or earlier, use **Update** in the desktop installer once. If dev40 shows an update but cannot install it on your TV, use the same desktop option to install dev41. After that, you can update from the TV.

## What you can use today

- Pin and rearrange apps with the remote.
- Browse your own Plex, Emby or Jellyfin libraries, with artwork and optional previews.
- Watch live TV from a compatible tuner or your own IPTV source. If digital channels play with gaps in the guide, open **Live TV settings → your digital input → Programme guide** to use an additional guide. [Digital TV guide](docs/builtin-tuner-guide.md)
- Use the memory-saving option on older TVs. Open **Settings → Motion and sound** to change animations, previews and intro sound.

TV channels, subscriptions and media libraries are supplied by you. Support for the Home button, built-in tuner and recording varies by TV model.

## Help and development

If something fails, include your TV model, Android version, Thuis version and what happened. [Report a problem](https://github.com/jeffreymooiweer/thuis/issues)

For development, tests, release signing and desktop packaging, read the [contributor guide](CONTRIBUTING.md). Third-party media and software are credited in the [notices](THIRD_PARTY_NOTICES.md).
