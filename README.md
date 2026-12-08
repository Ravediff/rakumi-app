# Rakumi for Android

The Android, Android TV and Google TV app for [Rakumi](https://rakumi.kalpafernando342.workers.dev): watch anime, read manga, and track it all.

**[Download the latest APK](https://github.com/Ravediff/rakumi-app/releases/latest/download/Rakumi.apk)** · [Download page](https://kalpafernando.com/rakumi-app/) · [Patch notes](CHANGELOG.md)

## What it is
A small, full-screen app around the Rakumi website. Everything you do on the site works the same in the app, and the app adds:

- An icon on your phone and a banner on the Android TV home screen
- TV layout with remote-control navigation, on by itself on TVs
- Full-screen video, keep-screen-on, and the Back button working as expected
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

The website address is in `app/build.gradle` (`SITE`).
