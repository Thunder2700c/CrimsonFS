# CrimsonFS

Fast, 100% open-source Android file manager and streaming multi-gigabyte archiver powered by a **Blood** orchestrator engine (`crimson-core`), **libarchive** C FFI streaming, and a **Jetpack Compose Material 3** UI.

## Architecture

- **`crimson-core/` (Blood `0.0.25` + `libarchive` C FFI):**
  - Strict extension classifier (`.zip` is **always** a normal ZIP archive, even `addon.mcpack.zip` or ZIPs containing `manifest.json`; explicit `.mcpack`, `.mcaddon`, `.mcworld`, `.mctemplate` only when not ending in `.zip`).
  - Streaming disk-to-disk reader & writer in fixed **256 KiB** chunks (`CRIMSON_CHUNK_BYTES`).
  - Zip-slip (`../`), absolute path, drive prefix, NUL byte, and escaping symlink rejection before touching disk.
  - Linear atomic file writes (`std.sys.AtomicFile`) with guaranteed `.crimson.tmp` cleanup on error or cancel.
  - Conflict policies: `Overwrite`, `Skip`, `Rename`, `Abort`.
  - Cross-thread atomic cancel handle + thread-safe progress snapshot polled by Android's Foreground Service.
  - Live (unindexed) glob/substring filesystem search (`search.blood`).
- **`android-app/` (Kotlin + Jetpack Compose, 100% FOSS):**
  - `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, `arm64-v8a`.
  - Clean 3-tab UI (`Files`, `Transfers`, `Themes`) with **List** and bounded **2-column Bento** modes.
  - **10 built-in themes + System Follow** persisted in DataStore, plus custom background dim/blur overlay sliders.
  - Storage providers: `StandardStorageProvider`, `SafStorageProvider` (persisted URI permissions), and optional `ShizukuStorageProvider`.
  - `ArchiveTransferService` (`FOREGROUND_SERVICE_DATA_SYNC`) with live notification progress, MB/s speed, and Cancel action.
  - `StorageGuards`: `StatFs` free-space pre-flight check + FAT32 `> 4 GiB` single-file warning.
  - `MinecraftImporter`: serves exact `.mc*` filenames via `FileProvider` (`application/octet-stream`) to `com.mojang.minecraftpe`.
  - `PackageInstallerManager`: validates matching package name, version code, signing certificates, unique split names, and base APK before session commit; reports success only on explicit `STATUS_SUCCESS`.
- **`design/` & `tools/`:**
  - `design/tokens.json` — W3C Design Tokens / Figma Tokens Studio import file for all 10 themes.
  - `design/preview.html` — offline interactive UI prototype (with Bento grid & real transparent logo).
  - `design/crimsonfs_logo.png` — cropped transparent 1024×1024 master logo.
  - `tools/generate_icons.py` — generates legacy, round, adaptive foreground/background/monochrome, and Android 12+ splash icons.

## Archive Capability Matrix (`libarchive` via Blood FFI)

| Format | Read / Browse / Extract | Create | Notes |
|---|---|---|---|
| `ZIP` / `ZIP64` | Yes (streaming) | Yes (ZIP64 enabled) | No 256 MiB / 16,384-entry `pkg/zip` cap |
| `TAR` | Yes (streaming) | Yes (PAX) | Handles >8 GiB files |
| `TAR.GZ` | Yes (streaming) | Yes (PAX + gzip) | Tested round-trip |
| `TAR.ZST` | Yes (streaming) | Yes (PAX + zstd) | Tested on host; enable `libzstd` in CI CMake step if desired |
| `TAR.XZ` | Yes (streaming) | Yes (PAX + xz) | Verified via `libarchive` |
| `TAR.LZ4` | Yes (streaming) | Yes (PAX + lz4) | Enable `liblz4` in CI CMake step if desired |
| `7z` / `ISO` | Read/extract via `libarchive` | — | No proprietary `unrar` bundled |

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

## Cloud-Only Build & Release (GitHub Actions)

CrimsonFS does **not** require installing Android SDK/NDK/JDK on a phone. All `arm64-v8a` cross-compilation, 16 KiB ELF alignment checks (`llvm-readelf -l`), FOSS license audits, and APK packaging run in `.github/workflows/build-apk.yml` on `push`, `workflow_dispatch`, and `v*` tags.

### Release Signing Secrets
Configure these GitHub repository secrets to sign `v*` tag release APKs:
- `CRIMSONFS_KEYSTORE_PATH`
- `CRIMSONFS_KEYSTORE_PASSWORD`
- `CRIMSONFS_KEY_ALIAS`
- `CRIMSONFS_KEY_PASSWORD`

## F-Droid vs. IzzyOnDroid Distribution Notes
- **IzzyOnDroid:** Can track signed GitHub Releases APKs directly (fast, zero proprietary SDKs, reproducible build friendly).
- **F-Droid upstream source-build recipe:** F-Droid builds everything from source inside a Debian container without prebuilt binaries. The recipe will need to either build the pinned Blood `0.0.25` compiler (or use an approved reproducible Blood compiler package), build `libarchive` `3.8.5` from source with minimal FOSS codecs, run `blood build --emit cdylib --target android-arm64`, and invoke `./gradlew assembleRelease`.

## License
MIT — see [LICENSE](LICENSE).
