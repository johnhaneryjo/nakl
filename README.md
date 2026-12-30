# nakl

A small Android file manager (Android 11+) with Shizuku support for `/sdcard/Android/data` and `/sdcard/Android/obb`, image/text to PDF conversion, and an in-app updater that reads this repo's latest GitHub release.

## Build

Requires JDK 17 and Android SDK 34.

```
./gradlew assembleRelease     # or: gradle assembleRelease
```

Signing: a `key.jks` (PKCS12, alias `k`, store/key password `android`) is read from `app/key.jks` when present. It is gitignored and must never be committed. CI writes it from the `KEY_B64` repository secret (base64 of the keystore).

## Shizuku

Tap **Shizuku** in the toolbar to bind the user service, which runs shell commands (`ls`, `cp`, `mv`, `rm`) as uid 2000 so `Android/data` and `Android/obb` are reachable. Without Shizuku the app falls back to `ProcessBuilder` with the app's own uid.

## Updates

The update button fetches `https://api.github.com/repos/<owner>/<repo>/releases/latest` and opens the first asset when the tag is newer than the installed version code.
