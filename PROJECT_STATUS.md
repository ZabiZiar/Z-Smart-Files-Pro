# Project status

## 0.2.1 · Responsive file catalog

- Persist the existing catalog and migrate its populated roots without rebuilding them.
- Refresh shared categories from Android’s indexed file metadata on changes, and update only the touched folder after app operations. A newly granted root gets a single initial file inventory for entries Android hasn’t indexed.
- Run the catalog independently of file actions and keep automatic progress off the Dashboard. Duplicate verification and full catalog rebuilds are on demand.
- Preserve the canonical Android package. The separate 0.2.1 Preview can coexist with earlier debug builds and has independent app data.
- Local assembly, ten JVM tests, Android Lint and both APK-signature checks passed. Synthetic SQLite checks confirmed that migration preserves existing volumes and subtree removal remains scoped to its root. [GitHub Actions run 7](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions/runs/47691191647) published the [0.2.1 debug APK](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions/runs/47691191647/artifacts/16005087321). End-to-end timing on the Galaxy A13 remains unmeasured.

## 0.2.0 · Shared storage and media refresh

- First-launch permission explanation, Android All files access settings, individual folder access fallback, and shared internal/SD roots.
- Automatic indexing, live category counts, visible recent files, redesigned dashboard and expanded Settings.
- Photo and video galleries with thumbnails, embedded picture and video viewers, and a local audio queue with a mini player.
- Exact duplicate detection requested automatically after the scan by default. Results are for review and the app does not remove matches automatically.
- [GitHub Actions run 5](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions/runs/47687179857) finished successfully and published the [0.2.0 debug APK](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions/runs/47687179857/artifacts/16003004250).
- Local Gradle assembly, nine JVM tests and Android Lint passed. APK signatures verified for `dev.ziar.zsmart` and the separately installable `dev.ziar.zsmart.preview`.
- The Android 14 software emulator reached ADB boot completion, but its package service returned a broken pipe during installation. Galaxy A13 and removable SD smoke testing remain open.
- Network transfer, PDF text extraction, and the encrypted private vault remain open.

## Previous baseline

**0.1.0 · Android file manager and offline organization foundation**

The official private repository `ZabiZiar/Z-Smart-Files-Pro` was empty before initialization. The project uses original Kotlin and Compose code, persistable Android SAF grants, SQLite FTS4, and a shaded Material 3 dashboard. The public app name is Z Smart Files Pro.

| Area | Current implementation | Verification scope |
| --- | --- | --- |
| Browse and file actions | Folder grants, browsing, tabs, list/grid, create, rename, selection, batch rename, share, file copy/move, file properties, image and text previews, bounded ZIP browse/extraction | Device and SD card matrices pending |
| Search and organizer | FTS4, name/extension/category/date/size/location filters, textual rules, manual correction; opt-in TXT, DOCX, PPTX, XLSX and ODT input | JVM classification and extraction fixtures |
| Analysis | Device volumes, indexed usage, file/folder rankings, chart category drill-down, scan snapshots, duplicates and cleanup candidates | Device verification pending |
| Virtual drives | Folder mappings and logical categories, safe removal, accent color at creation | Device verification pending |
| File safety | App-managed file Trash, restore, permanent erase confirmation, source rechecks, move history and undo | Hash fixtures; crash and real provider tests pending |
| Language and design | English, Pashto, Dari, RTL, light/dark/AMOLED themes, accent colors, original icon | Visual and accessibility review pending |
| Build and distribution | Gradle wrapper, Android CI, debug APK and conditional signed release artifact | Check Actions run results and the current commit |

## Remaining requirements

- Physical Galaxy A13/Android 14/SD tests, screenshots, large-file and low-memory profiling; paginate index views.
- Complete folder copy/move/trash, resumable operations, safe provider-independent recovery, configurable trash retention, persistent scan scheduling, detailed progress.
- Add PDF text parsing and rendering, dedicated media playback/metadata/APK inspectors, multi-item ZIP extraction, and RAR/TAR/7z browsing and extraction.
- Add network protocols, authenticated local transfer and discovery, encrypted Keystore-backed vault.
- Extend category and drive customization, per-storage analytics, user tags and edit rules. Verify more Pashto/Dari samples.
- Test and configure production signing, release distribution, and record stable artifacts.

## Known limits

Android grants depend on the document provider. Interrupted writes can leave a partial file in a provider that cannot delete or rename it. Rescan after mutations to refresh the derived index. Storage history refers to accessible indexed files and excludes scans with unreadable items. No digital storage partitions are changed.

## Observed verification

- Local Gradle debug assembly, seven JVM tests and Android Lint passed. Android apksigner verified the debug signature.
- CI run 1 failed while a setup action attempted to install the discontinued Android SDK `tools` package. The workflow now uses the runner's installed SDK command-line tools.
- No production signing credentials are configured in this work session.
- GitHub Actions [run 3](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions/runs/47682142602) passed dependency resolution, JVM tests, lint, assembly and APK signature verification. The [debug APK artifact](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions/runs/47682142602/artifacts/16001331991) was published for commit `d24acad`.
- The Android 14 emulator lacked hardware acceleration. The software emulator started but no completed application smoke test or screenshots were available when these results were recorded. Galaxy A13 and removable SD card verification are pending.
