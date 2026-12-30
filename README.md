# Rakumi for Windows and Android

The apps for [Rakumi](https://rakumi.net): watch anime, read manga, and track it all.

| | Download | Needs |
|---|---|---|
| **Windows** | **[Rakumi-Windows.zip](https://github.com/Ravediff/rakumi-app/releases/download/win-2.0.1/Rakumi-Windows.zip)** | 64-bit Windows 10 or 11 |
| **Android and Android TV** | **[Rakumi.apk](https://github.com/Ravediff/rakumi-app/releases/latest/download/Rakumi.apk)** | Android 7.0 or newer |

[Download page](https://rakumi.net/app/) · [All releases](../../releases) · [Android patch notes](CHANGELOG.md)

## Windows

<img src="docs/shots/win-home.jpg" width="820" alt="Home in the Windows app">
<p>
<img src="docs/shots/win-anime.jpg" width="270" alt="An anime page">
<img src="docs/shots/win-manga.jpg" width="270" alt="Manga on Home">
<img src="docs/shots/win-theme.jpg" width="270" alt="The theme studio">
</p>

A native Windows program written in Rust, with its own screens:

- Anime, manga, light novels, music, forum, schedule, friends, watch together, Rakumi Live, Rewind and the theme studio
- No ads
- Shows what you are watching, reading or listening to on Discord (can be turned off)
- The same account, lists and theme as the website; it also works without an account
- Portable: nothing to install, your data stays in the app's folder
- Updates itself from this page

**Install:** unzip the folder and open `Rakumi.exe`. Windows may show "Windows protected your PC", because the app is new and not signed. If you downloaded it from here, choose **More info**, then **Run anyway**.

The source code in this repository is the Android app's.

## Android

<p>
<img src="docs/shots/home.jpg" width="200" alt="Home">
<img src="docs/shots/details.jpg" width="200" alt="Anime page">
<img src="docs/shots/library.jpg" width="200" alt="Library">
</p>
<img src="docs/shots/landscape-home.jpg" width="620" alt="Landscape">

A native Android app (plain Java, no libraries, under 150 KB) for Rakumi:

- Home, search, library, favourites and anime/manga pages built with native Android views
- A native manga reader (long strip or page by page, right-to-left too) that ticks a chapter only when you reach its end
- An episode player with language choice and automatic switching between players (the video itself comes from embed servers, in a WebView)
- Image caching in memory and on disk
- Android TV / Google TV: home-screen banner and full remote-control navigation
- Portrait and landscape layouts (side menu and two-pane pages when wide), edge-to-edge on full-screen phones
- Updates itself from GitHub Releases (Android asks you to confirm each update)
- Rakumi links opening in the app

Android 7.0 or newer.

### Install on Android
1. Download `Rakumi.apk` from [Releases](../../releases/latest).
2. Open it and allow installs from that app if Android asks.
3. On a TV, copy the APK with a USB stick or a "send files to TV" app, then open it with a file manager.

### Build the Android app yourself
Needs JDK 17 and the Android SDK (platform 35, build-tools 35).

```
echo sdk.dir=C:/path/to/Android/sdk > local.properties
gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. Release builds are signed with your local debug key, which is fine for installing yourself. To publish on the Play Store, set up your own signing key in `app/build.gradle`.

The website and data proxy addresses are in `app/build.gradle` (`SITE`, `PROXY`).
