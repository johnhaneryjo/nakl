# nakl

A Material 3 file manager for Android 11+ with Shizuku support, archive browsing, thumbnails, PDF conversion, device transfer and a GitHub updater.

## What is inside

- **Home**: storage card with used / total and a segmented multi-colour usage bar, a three-column grid of top-level folders with item counts, a three-column category grid (photos, videos, audio, documents, APKs, archives, installed apps) with counts from a cached background scan, and collapsible sources and quick-access sections. First scan shows a ring with a live count-up and a skip button.
- **Browser**: three-column grid with real image and video thumbnails (memory-cached), folder tiles with item counts, a breadcrumb, an item count and a sort control (date / name / size), a `..` tile, a source switcher (internal storage, SD card, USB volumes) and a `+` FAB for new folder / paste.
- **Multi-select**: long-press to start, tap to add; copy, cut, delete, share, compress and info act on the whole selection.
- **Archives**: `.zip` (java.util.zip) and `.rar` (junrar) open as folders with extract-here, extract-all and open-single-file.
- **Shizuku**: AIDL user service running shell commands as uid 2000 so `Android/data` and `Android/obb` are reachable; files the app cannot read itself are copied out through the shell before opening.
- **Transfer**: Wi-Fi transfer serves the current folder over HTTP with a 4-digit pairing code (phone to PC in a browser), and "link a device" pulls files from another nakl on the same network (phone to phone).
- **Tools**: image to PDF, text to PDF, junk cleaner (thumbnail caches, empty folders, zero-byte and stale files), accent colour picker, hidden-file toggle, GitHub updater.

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
