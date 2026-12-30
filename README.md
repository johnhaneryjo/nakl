# nakl

A Material 3 file manager for Android 11+ with Shizuku support, archive browsing, PDF conversion and a GitHub updater.

## What is inside

- **Home**: storage card (used / total from `StatFs`), a 3-per-row category grid (photos, videos, audio, documents, APKs, archives, installed apps) with counts from a cached background scan, and collapsible "sources" and "quick access" sections.
- **Browser**: breadcrumb navigation, a `..` row, per-type coloured icons, name / size / date rows, a source switcher (internal storage, SD card, USB volumes via `StorageManager`), and a `+` FAB for new folder / paste.
- **Archives**: `.zip` (java.util.zip) and `.rar` (junrar) opened as virtual folders, with extract-here, extract-all and open-single-file.
- **Actions**: copy, cut, paste, rename, delete, share, compress to zip, info.
- **Shizuku**: an AIDL user service that runs shell commands as uid 2000, so `Android/data` and `Android/obb` are reachable.
- **PDF**: images to PDF, text to PDF.
- **Updater**: reads this repo's `releases/latest` and opens the newest APK.

## Build

Requires JDK 17 and Android SDK 34.

```
gradle assembleRelease
```

Signing: `app/key.jks` (PKCS12, alias `k`, store/key password `android`) is used when present. It is gitignored and must never be committed. CI writes it from the `KEY_B64` repository secret (base64 of the keystore).

## Licences

- AndroidX and Material Components: Apache 2.0
- Shizuku API: Apache 2.0
- junrar: UnRAR License. Used for reading and extracting RAR archives only; per that licence the code is not used to build a RAR-compatible archiver.

## Credits

تطوير ꧁JØ༽HÑHÑERY꧂
