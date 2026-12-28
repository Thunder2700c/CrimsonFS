<p align="center">
  <img src="design/crimsonfs_logo.png" alt="CrimsonFS Logo" width="128" />
</p>

<h1 align="center">CrimsonFS</h1>

<p align="center">
  Fast, 100% open-source Android file manager, multi-gigabyte streaming archiver, and modding toolbox.<br />
  Powered by a <strong>Blood</strong> orchestrator engine (<code>crimson-core</code>), <strong>libarchive 3.8.12</strong> C FFI streaming, and a <strong>Jetpack Compose Material 3</strong> UI.
</p>

<p align="center">
  <a href="https://github.com/Thunder2700c/CrimsonFS/releases/latest"><strong>Download Latest APK (arm64-v8a)</strong></a> ·
  <a href="https://github.com/Thunder2700c/CrimsonFS/releases">All Releases</a> ·
  <a href="https://github.com/Thunder2700c/CrimsonFS/actions">CI Builds</a> ·
  <a href="THIRD_PARTY_LICENSES.md">Licenses</a>
</p>

---

## Install & Updates

1. Download `app-release.apk` from [**GitHub Releases**](https://github.com/Thunder2700c/CrimsonFS/releases/latest) (`arm64-v8a`, Android 8.0+ / API 26–36, ~`6.3 MiB` R8-minified).
2. Install the APK. If you previously installed an older unsigned/debug test build (or `dev.crimsonfs.debug`), uninstall it **once**.
3. Every future release preserves `applicationId = dev.crimsonfs`, a strictly increasing `versionCode` (`100 + CI run number`), and the **same permanent signing certificate**, so Android updates cleanly in place while keeping your themes, settings, and bookmarks.

### Permanent Signing Certificate Fingerprint
- **Package ID:** `dev.crimsonfs`
- **Certificate DN:** `CN=CrimsonFS`
- **SHA-256 Digest:** `C6:FD:62:75:9F:D3:F8:F6:EE:CF:32:DA:77:E4:B9:27:CF:8C:4F:18:15:43:EA:D4:CE:E8:BD:7E:18:27:3E:59`

---

## Key Features

### First-Run Onboarding (4-Step Setup Wizard)
- Switch-emulator-style setup flow: **Getting Started → Theme Selector (live preview) → Terms & Conditions → Permissions**.
- Auto-rechecks permissions on resume: **Skip stays locked** until Storage Access is granted; enabling optional Notifications swaps **Skip → Continue**.

### File Manager & Navigation
- **ZArchiver-grade Back stack:** Closes drawer, menus/dialogs, multi-select, and search first → steps up archive subfolders → steps up parent folders (`Download` → `Internal Storage`) → returns to `Files` tab → double-tap Back to exit.
- **Fast browsing:** Cached folder snapshots + per-folder/view-mode scroll-position restoration, `..` parent folder row, clean breadcrumbs (`Internal Storage › Download`), and root-only storage bar.
- **Density & sorting:** Persisted `Compact` (default), `List`, and bounded 2-column `Bento` view modes; Sort by `Name`, `Size`, `Date`, or `Type` (Asc/Desc); `Show hidden files` toggle; collapsible search bar; manual Refresh.
- **Full file actions:** Multi-select (tap left badge or long-press; `Select All`, `Invert`, `None`), `Copy`, `Cut (Move)`, `Rename` (stem-only), `Delete` (or move to Recycle Bin when enabled), `Compress`, `Share` (`FileProvider` `content://`), `Open with…`, `Properties`, `+` FAB (`New folder`, `New empty file`, `Create archive`), persistent clipboard with sticky Paste bar, and conflict dialog (`Overwrite` / `Skip` / `Rename` / `Abort` + `Apply to all`).
- **Any-extension text editor:** Async UTF-8 content-sniffed viewer/editor (up to 2 MiB) with atomic `.crimson.tmp` saves.

### Multi-GB Archive Engine (`crimson-core` + `libarchive 3.8.12` + `zip4j 2.12.0`)
- **Flat-memory 64-bit streaming:** `uint64_t` / `la_int64_t` offsets/sizes and fixed **256 KiB** disk-to-disk chunks (`CRIMSON_CHUNK_BYTES`). No Blood `pkg/zip` 256 MiB / 16,384-entry cap.
- **Security patched:** `libarchive 3.8.12` includes the upstream fix for **`CVE-2026-14164`** (PR #3071, RAR5 `filtered_buf` double-free), verified automatically in CI before building.
- **Paginated archive browser & Test archive:** Streams bounded `2,000`-entry pages (`2 MiB` JNI JSON cap with **Load next 2000 entries** button) — zero OOM risk on huge archives, while **Extract here** extracts every entry with no entry cap. One-tap **Test archive** verifies integrity & path safety without writing to disk.
- **Single-pass large compressed streams:** Sequential compressed archives `> 512 MiB` (`.tar.gz`, `.tar.xz`, `.tar.zst`, `.tar.lz4`, etc.) skip double pre-scan, polling `StatFs` dynamically with a **`64 MiB` low-space safety abort** and honest elapsed-time + MB/s progress.
- **AES-256 Encrypted ZIP, Split ZIP & In-Place Editing (`zip4j`):** Create AES-256 encrypted ZIPs (never ZipCrypto), split archives (`100 MB`, `500 MB`, `1 GB`, `4 GB - 1` FAT32-safe), wrong-password errors, zip-slip blocking, and atomic sibling-temp add/edit/delete inside non-split `.zip`, `.mcpack`, and `.mcaddon`.

### Built-In Toolbox Hub (Lazy-Loaded `dev.crimsonfs.addons.*`)
- **Bedrock Pack Studio:** Validates `manifest.json` (format, version, duplicate UUIDs, missing scripts/textures, dependencies), regenerates fresh UUIDv4s + rewires internal dependencies + bumps patch version, and repacks atomically.
- **Game Save & Mod Snapshot Vault:** Built-in SQLite + timestamped `tar.zst` snapshots with SHA-256 verification and confirmed rollback.
- **Dev & DB Inspectors:** Streamed **Checksums** (`CRC32`, `MD5`, `SHA-1`, `SHA-256`), **APK / XAPK Inspector**, read-only **SQLite Viewer** (safe cache copy), and **Hex Viewer** (`4–16 KiB` `RandomAccessFile` windows).
- **Media & Game Textures:** **Audio Tag Editor** (`jaudiotagger 2.3.13`, LGPL-2.1+) for `.mp3`/`.flac`/`.ogg`/`.m4a` + cover art, and pure-Kotlin **Texture Previewer** for `TGA` (uncompressed/RLE) & `DDS` (RGBA, BC1/DXT1, BC2/DXT3, BC3/DXT5) with PNG export.
- **Storage, Security & LAN:** **Storage Analyzer**, **Exact Duplicate Finder** (size-first + SHA-256 collision check, keeps 1 copy safe), optional **Recycle Bin** (`.crimsonfs_trash`, OFF by default), **Biometric / PIN Folder Lock** (`androidx.biometric 1.4.0`, gates access inside CrimsonFS only), **Local Wi-Fi HTTP Server** (explicit LAN-only start/stop, optional 6-digit PIN, Stop notification, no boot receiver), and **About & Open-Source Licenses**.

### Gaming, Storage & Themes
- **Strict `.zip` vs. Minecraft rule:** Any file ending in `.zip` (including `addon.mcpack.zip`) **always** opens as a standard ZIP archive. Only explicit final `.mcpack`, `.mcaddon`, `.mcworld`, and `.mctemplate` files launch `com.mojang.minecraftpe` via `FileProvider` (`application/octet-stream`), with a secondary **Browse as archive** action.
- **APK / Split APK / XAPK / APKM Installer:** Validates matching package name, version code, signing certs, unique split names, and base APK before committing via `PackageInstaller`.
- **Android 11–16 storage backends:** `StandardStorageProvider`, `SafStorageProvider` (persisted URI permissions), and optional `ShizukuStorageProvider` (binder/permission checks; `UserService` AIDL deferred).
- **10 Built-in Themes + System Follow** with custom image background dim/blur overlay controls.
- **100% FOSS:** Zero Google Play Services, Firebase, AdMob, analytics, or proprietary `unrar`.

---

## Archive Capability Matrix (`libarchive 3.8.12` + `zip4j 2.12.0`)

| Format | Read / Browse / Test / Extract | Create (Android APK) | Notes |
|---|---|---|---|
| `ZIP` / `ZIP64` | Yes (streaming) | Yes (ZIP64) | AES-256 & Split ZIP via `zip4j` |
| `TAR` | Yes (streaming) | Yes (PAX) | Handles >8 GiB files |
| `TAR.GZ` | Yes (streaming) | Yes (PAX + gzip) | Single-pass >512 MiB |
| `TAR.XZ` | Yes (streaming) | Yes (PAX + xz) | Single-pass >512 MiB |
| `TAR.ZST` | Yes (streaming) | Yes (PAX + zstd) | Static `libzstd 1.5.7` linked in Android |
| `TAR.LZ4` | Yes (streaming) | Yes (PAX + lz4) | Static `liblz4 1.10.0` linked in Android |
| `7z` / `ISO9660` | Read / extract | — | Via `libarchive` |
| `RAR4` / `RAR5` | Read / extract only | — | `CVE-2026-14164` patched; no proprietary `unrar` |
| `CAB` / `LHA` / `LZH` | Read / extract | — | Via `libarchive` |

---

## Architecture & Why GitHub Doesn't Show "Blood" in the Language Bar

GitHub's language bar uses **Linguist**, which does not recognize `.blood` yet — so it skips all 7 Blood source files in [`crimson-core/`](crimson-core/). Blood is actively compiled into `libcrimson_core.so` for `android-arm64` in CI:

- **`crimson-core/` (Blood `0.0.25`):** `archive_driver.blood`, `cabi.blood`, `classifier.blood`, `safety.blood`, `search.blood`, `package.blood`, `crimson_core_tests.blood`
- **`crimson-core/c_src/` (C):** `crimson_archive.{c,h}` (`libarchive` FFI fixed 256 KiB streaming wrapper)
- **`android-app/app/src/main/cpp/` (C / CMake):** `crimson_jni.c` (JNI bridge linking `libcrimson_core.so`)
- **`android-app/` (Kotlin + Jetpack Compose):** UI, storage providers, Foreground Service, and lazy `dev.crimsonfs.addons.*` Toolbox (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, `arm64-v8a`, AGP `8.9.1`, Gradle `8.11.1`)
- **`design/` & `tools/`:** `crimsonfs_logo.png`, `tokens.json`, `preview.html` (mockup only, not in APK), `generate_icons.py`

---

## Minecraft Bedrock Device Verification Matrix

> **Status:** Pending manual verification on a physical Android device with Minecraft Bedrock installed.

| Test Case | Expected Result | Status |
|---|---|---|
| `.mcpack` | Launches Minecraft & triggers import | Pending device test |
| `.mcaddon` | Launches Minecraft & triggers import | Pending device test |
| `.mcworld` | Launches Minecraft & triggers import | Pending device test |
| `.mctemplate` | Launches Minecraft & triggers import | Pending device test |
| `.mcpack.zip` | Opens strictly as a ZIP archive (never Minecraft) | Pending device test |
| Minecraft not installed | Shows friendly UI error (no crash) | Pending device test |

---

## How to Test Multi-GB Streaming & Zip-Slip Protection

Create a real **5 GiB zero-filled ZIP64** archive (~5 MB on disk) in Termux:

```bash
python3 - <<'PY'
import zipfile
out = "/sdcard/Download/test_5gb_zip64.zip"
chunk = b"\x00" * (1024 * 1024)
with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED, allowZip64=True) as zf:
    with zf.open("five_gb_zeros.bin", "w", force_zip64=True) as f:
        for _ in range(5120):
            f.write(chunk)
print("Created", out)
PY
```

Open it in CrimsonFS, run **Test archive** (streams all 5 GiB with zero bytes written to disk), or test **Extract here** (only with >5 GiB free) + mid-transfer **Cancel** cleanup.

Create a **zip-slip test archive**:

```bash
python3 - <<'PY'
import zipfile
with zipfile.ZipFile("/sdcard/Download/test_zipslip.zip", "w") as zf:
    zf.writestr("../escape.txt", "blocked")
print("Created /sdcard/Download/test_zipslip.zip")
PY
```

Both **Test archive** and **Extract here** must reject it as unsafe and never create `escape.txt` outside the destination directory.

---

## Cloud-Only Build & Release (GitHub Actions)

All `arm64-v8a` builds run in [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):
1. Host Blood `0.0.25` checks (`blood test`, `blood check`, `blood lint`, host `cdylib`).
2. Cross-compile static `libzstd 1.5.7`, static `liblz4 1.10.0`, `libarchive 3.8.12` (verified `CVE-2026-14164` patch), and Blood `crimson-core` for `android-arm64`.
3. FOSS dependency audit (fails on Play Services / Firebase / AdMob).
4. Decode permanent PKCS12 keystore from GitHub secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), run JVM unit tests, and build signed R8-minified `app-release.apk` (`versionCode = 100 + run_number`).
5. Verify signing cert (`apksigner verify --print-certs`), `aapt2 dump badging`, APK size (warning-only above `22/28 MiB`), and `16 KiB` ELF alignment (`>= 0x4000`) on **every** `.so`.
6. Attach signed APK to GitHub Releases on `v*` tags and delete decoded keystore in `if: always()`.

```bash
git tag v0.2.1 && git push origin v0.2.1
```

## Licenses & Distribution
- **CrimsonFS:** MIT — see [LICENSE](LICENSE).
- **Third-Party:** BSD-2/3 (`libarchive`, `lz4`, `zstd`), Apache-2.0 (`zip4j`, `androidx.biometric`, Compose/AndroidX, `Shizuku`), LGPL-2.1+ (`jaudiotagger 2.3.13`) — see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
- **IzzyOnDroid / F-Droid:** Ready for IzzyOnDroid tracking signed GitHub Releases (`~6.3 MiB` < `30 MB` cap). Upstream F-Droid source-build recipe requires building pinned Blood `0.0.25`, `libzstd`, `liblz4`, and `libarchive 3.8.12` from source before `./gradlew assembleRelease`.
