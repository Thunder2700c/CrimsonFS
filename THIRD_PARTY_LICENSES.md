# Third-Party Open-Source Notices

CrimsonFS itself is licensed under the **MIT License** (see [LICENSE](LICENSE)).

## Native / C / Blood Core Dependencies
- **libarchive `3.8.12`** — BSD-2-Clause (`https://github.com/libarchive/libarchive`)
  - Includes upstream fix for `CVE-2026-14164` (PR #3071, RAR5 `filtered_buf` NULL reset).
  - Enabled codecs include ZIP/ZIP64, TAR, GZIP, XZ, ZSTD, LZ4, 7z, RAR4/RAR5 (read-only), CAB, LHA/LZH, and ISO9660. No proprietary `unrar` is bundled.
- **zstd `1.5.7`** — BSD-3-Clause (`https://github.com/facebook/zstd`)
- **lz4 `1.10.0`** — BSD-2-Clause (`https://github.com/lz4/lz4`)
- **Blood `0.0.25`** — compiler/runtime (`https://github.com/anomalyco/blood`)

## Android / JVM Dependencies
- **zip4j `2.12.0`** — Apache-2.0 (`https://github.com/srikanth-lingala/zip4j`)
- **androidx.biometric & biometric-compose `1.4.0`** — Apache-2.0 (`https://developer.android.com/jetpack/androidx/releases/biometric`)
- **Jetpack Compose, AndroidX Core/Activity/Lifecycle/DataStore/DocumentFile/ProfileInstaller/SplashScreen** — Apache-2.0 (`https://source.android.com`)
- **Kotlin & kotlinx.coroutines** — Apache-2.0 (`https://github.com/Kotlin`)
- **Shizuku API / Provider `13.1.5`** — Apache-2.0 (`https://github.com/RikkaApps/Shizuku-API`)
- **jaudiotagger `2.3.13`** (`com.github.Adonai:jaudiotagger` via JitPack) — **LGPL-2.1+** (`https://github.com/Adonai/jaudiotagger`)
  - Used for reading and editing audio tags/cover art (`.mp3`, `.flac`, `.ogg`, `.m4a`).
  - Under LGPL-2.1+, the full CrimsonFS source code and build workflow are published openly so any user may modify or relink `jaudiotagger`.
