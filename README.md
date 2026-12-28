<p align="center">
  <img src="design/crimsonfs_logo.png" alt="CrimsonFS Logo" width="128" />
</p>

<h1 align="center">CrimsonFS</h1>

<p align="center">
  Fast, 100% open-source Android file manager and multi-gigabyte streaming archiver.<br />
  Powered by a <strong>Blood</strong> orchestrator engine (<code>crimson-core</code>), <strong>libarchive</strong> C FFI streaming, and a <strong>Jetpack Compose Material 3</strong> UI.
</p>

<p align="center">
  <a href="https://github.com/Thunder2700c/CrimsonFS/releases/latest"><strong>Download Latest APK (arm64-v8a)</strong></a> ·
  <a href="https://github.com/Thunder2700c/CrimsonFS/releases">All Releases</a> ·
  <a href="https://github.com/Thunder2700c/CrimsonFS/actions">CI Builds</a> ·
  <a href="LICENSE">MIT License</a>
</p>

---

## Install & Updates

1. Download `app-release.apk` from [**GitHub Releases**](https://github.com/Thunder2700c/CrimsonFS/releases/latest) (Android 8.0+ / API 26–36, `arm64-v8a`).
2. Install the APK. If you previously installed an older unsigned/debug test build (or `dev.crimsonfs.debug`), uninstall it **once** before installing a signed release build.
3. All future releases keep `applicationId = dev.crimsonfs`, a strictly increasing `versionCode` (`100 + CI run number`), and the **same permanent signing certificate**, so Android updates cleanly in place while preserving your themes, settings, and bookmarks.

### Permanent Signing Certificate Fingerprint
- **Package ID:** `dev.crimsonfs`
- **Certificate DN:** `CN=CrimsonFS`
- **SHA-256 Digest:** `C6:FD:62:75:9F:D3:F8:F6:EE:CF:32:DA:77:E4:B9:27:CF:8C:4F:18:15:43:EA:D4:CE:E8:BD:7E:18:27:3E:59`

---

## Key Features

### File Manager & Navigation
- **ZArchiver-grade Back stack:** Back closes the drawer, menus/dialogs, multi-select, or search first, then steps up archive subfolders, then parent folders (`Download` → `Internal Storage`), returns to `Files` from `Transfers`/`Themes`, and uses double-tap Back to exit.
- **Fast browsing:** In-memory folder snapshot cache + per-folder/view-mode scroll-position restoration, `..` parent folder row, clean breadcrumbs (`Internal Storage › Download`), and root-only storage usage bar so subfolders fit more rows.
- **Density & sorting:** Persisted `Compact` (default), `List`, and bounded 2-column `Bento` view modes; Sort by `Name`, `Size`, `Date`, or `Type` (Asc/Desc); `Show hidden files` toggle; collapsible search bar; manual Refresh.
- **Full file actions:** Tap left icon badge or long-press for multi-select (`Select All`, `Invert`, `None`). Action sheet & batch bar include `Open`, `Browse as archive`, `Extract here`, `Test archive`, `Copy`, `Cut (Move)`, `Rename` (selects stem only, keeps final extension), `Delete`, `Compress`, `Share` (`FileProvider` `content://` only), `Open with…`, `Open / edit as text` (content-sniffed UTF-8 editor up to 2 MiB for any extension or extensionless file), and `Properties`.
- **Persistent Clipboard & Safe Transfers:** Copy/Cut clipboard persists across folders with a sticky Paste bar. `ArchiveTransferService` (`FOREGROUND_SERVICE_DATA_SYNC`) streams in fixed **256 KiB** chunks with atomic sibling temp writes (`.crimson.tmp`), byte-count verification, same-volume atomic rename, self-into-descendant guard, conflict dialog (`Overwrite` / `Skip` / `Rename` / `Abort` + `Apply to all`), live speed/progress notification (`POST_NOTIFICATIONS` requested on Android 13+), and cooperative Cancel.
- **Create menu (`+` FAB):** New folder, New empty file, and Create archive.

### Multi-GB Archive Engine (`crimson-core` in Blood + `libarchive`)
- **Fixed-memory streaming:** 64-bit offsets/sizes (`uint64_t` / `la_int64_t`) and fixed **256 KiB** disk-to-disk chunks (`CRIMSON_CHUNK_BYTES`). No Blood `pkg/zip` 256 MiB archive / 128 MiB inflated / 16,384-entry cap.
- **Nested archive browser & Integrity Test:** Browse inside archives one folder level at a time with breadcrumbs, `..` row, and one-tap **Test archive** (verifies stream integrity and path/symlink safety without writing files to disk).
- **Security & guards:** Rejects zip-slip (`../`), absolute paths, drive prefixes, NUL bytes, and escaping symlinks before writing to disk. `StatFs` free-space preflight check and FAT32 4 GiB − 1 B single-file guard.
- **Real limits to know:**
  - Single-file size on FAT32 SD cards is capped at `4 GiB − 1 byte` (`4,294,967,295` B); internal storage (`f2fs`/`ext4`) and `exFAT` handle >4 GiB.
  - Archive browsing serializes entry metadata to JSON capped at `32 MiB` in `crimson_jni.c`; extraction itself streams entry-by-entry without that cap.

### Gaming, Modding & Android Storage
- **Strict `.zip` vs. Minecraft rule:** Any file ending in `.zip` (including `addon.mcpack.zip` or a `.zip` containing `manifest.json`) **always** opens strictly as a normal ZIP archive. Only explicit final extensions `.mcpack`, `.mcaddon`, `.mcworld`, and `.mctemplate` (case-insensitive, no `.zip`) launch `com.mojang.minecraftpe` via `FileProvider` (`application/octet-stream`), with a secondary **Browse as archive** option.
- **APK / Split APK / XAPK / APKM Installer:** Validates matching package name, version code, signing certificates, unique split names, and base APK presence before committing via `PackageInstaller`; reports success only on explicit `STATUS_SUCCESS`.
- **Realistic Android 11–16 storage backends:** `StandardStorageProvider`, `SafStorageProvider` (persisted URI permissions), and optional `ShizukuStorageProvider` (FOSS) — clearly reports OS-restricted `/Android/data` and `/Android/obb` errors instead of silently failing.
- **10 Built-in Themes + System Follow:** Light, Dark, AMOLED, and custom themes (`Crimson`, `Hu Tao`, `Skirk Abyssal`, `Artoria Royal`, `Artoria Alter`, `Star Platinum`, `Golden Wind`) persisted in DataStore, plus custom image background dim/blur overlay controls.
- **100% FOSS:** Zero Google Play Services, Firebase, AdMob, analytics, or proprietary `unrar`.

---

## Archive Capability Matrix (`libarchive` `3.8.5` via Blood FFI)

| Format | Read / Browse / Test / Extract | Create (Android APK) | Notes |
|---|---|---|---|
| `ZIP` / `ZIP64` | Yes (streaming) | Yes (ZIP64 enabled) | No 256 MiB / 16,384-entry `pkg/zip` cap |
| `TAR` | Yes (streaming) | Yes (PAX) | Handles >8 GiB files |
| `TAR.GZ` | Yes (streaming) | Yes (PAX + gzip) | Active on Android & Linux host |
| `TAR.XZ` | Yes (streaming) | Yes (PAX + xz) | Active on Android & Linux host |
| `7z` / `ISO` | Read/extract via `libarchive` | — | Store/deflate/lzma on Android; no proprietary `unrar` |
| `TAR.ZST` | Linux host only | Linux host only | `ENABLE_ZSTD=OFF` in current Android CI CMake step |
| `TAR.LZ4` | Linux host only | Linux host only | `ENABLE_LZ4=OFF` in current Android CI CMake step |

---

## Architecture & Why GitHub Doesn't Show "Blood" in the Language Bar

GitHub's language bar uses **Linguist**, which does not yet recognize the `.blood` extension — so it skips all 7 Blood source files in [`crimson-core/`](crimson-core/) (`1,610` lines / `56.3 KB`). Blood is actively compiled into `libcrimson_core.so` for `android-arm64` in CI and is nearly 2× larger than the C FFI/JNI layer (`984` lines / `30.2 KB`):

- **`crimson-core/` (Blood `0.0.25`):** `archive_driver.blood`, `cabi.blood`, `classifier.blood`, `safety.blood`, `search.blood`, `package.blood`, `crimson_core_tests.blood`
- **`crimson-core/c_src/` (C):** `crimson_archive.{c,h}` (`libarchive` FFI fixed 256 KiB streaming wrapper)
- **`android-app/app/src/main/cpp/` (C / CMake):** `crimson_jni.c` (JNI bridge linking `libcrimson_core.so`)
- **`android-app/` (Kotlin + Jetpack Compose):** UI, storage providers, Foreground Service, `MinecraftImporter`, `PackageInstallerManager`, theme engine (`minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, `arm64-v8a`)
- **`design/` & `tools/`:** `crimsonfs_logo.png`, `tokens.json` (W3C/Figma tokens), `preview.html` (offline UI mockup, not in APK), `generate_icons.py`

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

Open it in CrimsonFS to verify the `> 4 GB` banner, run **Test archive** (streams all 5 GiB with zero bytes written to disk), or test **Extract here** (only with >5 GiB free) + mid-transfer **Cancel** cleanup.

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

All Android `arm64-v8a` builds run in [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) on `push` to `main`, `v*` tags, and manual `workflow_dispatch`:
1. Host Blood `0.0.25` checks (`blood test`, `blood check`, `blood lint`, host `cdylib`).
2. Cross-compile `libarchive` `3.8.5` (`zlib` + `lzma`) and Blood `crimson-core` for `android-arm64`.
3. FOSS dependency audit (fails on Play Services / Firebase / AdMob).
4. Decode permanent PKCS12 keystore from GitHub secrets, run JVM unit tests, and build R8-minified, non-debuggable `app-release.apk` with monotonic `versionCode = 100 + github.run_number`.
5. Verify signing certificate (`apksigner verify --print-certs`), frozen `applicationId` & non-debuggable flag (`aapt2 dump badging`), and `16 KiB` ELF `LOAD` alignment (`llvm-readelf -l`, `>= 0x4000`) on **every** `.so` inside the APK.
6. Upload artifact and attach the signed APK to GitHub Releases on `v*` tags; delete decoded keystore in `if: always()`.

### Required Repository Secrets
- `ANDROID_KEYSTORE_BASE64` — base64-encoded PKCS12/JKS keystore
- `ANDROID_KEYSTORE_PASSWORD` — keystore password
- `ANDROID_KEY_ALIAS` — key alias
- `ANDROID_KEY_PASSWORD` — key password

### Creating a New Release
```bash
git tag v0.2.0
git push origin v0.2.0
```

## F-Droid vs. IzzyOnDroid Distribution Notes
- **IzzyOnDroid:** Can track signed GitHub Releases APKs directly (zero proprietary SDKs).
- **F-Droid upstream source-build recipe:** Must build from source inside Debian without prebuilt binaries — compile pinned Blood `0.0.25` (or use an approved reproducible package), build `libarchive` `3.8.5` with minimal FOSS codecs, run `blood build --emit cdylib --target android-arm64`, and run `./gradlew assembleRelease`.

## License
MIT — see [LICENSE](LICENSE).
