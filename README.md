# Rakumi for Android

The Android, Android TV and Google TV app for [Rakumi](https://rakumi.kalpafernando342.workers.dev): watch anime, read manga, and track it all.

**[Download the latest APK](https://github.com/Ravediff/rakumi-app/releases/latest/download/Rakumi.apk)** · [Download page](https://kalpafernando.com/rakumi-app/) · [Patch notes](CHANGELOG.md)

## What it is
A native Android app (plain Java, no libraries, about 75 KB) for Rakumi:

- Home, search, library, favourites and anime/manga pages built with native Android views
- A native manga reader (long strip or page by page, right-to-left too) that ticks a chapter only when you reach its end
- An episode player with server choice and automatic switching (the video itself comes from embed servers, in a WebView)
- Image caching in memory and on disk
- Android TV / Google TV: home-screen banner and full remote-control navigation
- Rakumi links opening in the app

Android 7.0 or newer.

## Install
1. Download `Rakumi.apk` from [Releases](../../releases/latest).
2. Open it and allow installs from that app if Android asks.
3. On a TV, copy the APK with a USB stick or a "send files to TV" app, then open it with a file manager.

## Build it yourself
Needs JDK 17 and the Android SDK (platform 35, build-tools 35).

```
echo sdk.dir=C:/path/to/Android/sdk > local.properties
gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. Release builds are signed with your local debug key, which is fine for installing yourself. To publish on the Play Store, set up your own signing key in `app/build.gradle`.

The website and data proxy addresses are in `app/build.gradle` (`SITE`, `PROXY`).
