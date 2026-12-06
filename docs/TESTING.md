# Verification

The JVM test suite exercises extension and multilingual classification, custom rules, false positives, safe names, bounded text extraction and transfer hashing. CI runs this suite, Android Lint and APK signature verification. See PROJECT_STATUS.md for the latest observed results.

On an Android 14 device with a removable SD card, create synthetic test documents and known SHA-256 duplicates. Test permission grant/revocation, read-only providers, creating files and folders, renaming, copying in both directions, collision handling, move and undo, Trash and restore, cancellation, and large files. Repeat after ejecting and reinserting the SD card. Check RTL navigation, dark/high-contrast layouts and scrolling under memory pressure. Record the Android version, device, provider, expected result and actual result.

CI's JVM and lint results do not constitute a physical device or emulator test.

## 0.2 storage and media checks

The access boundary tests cover shared media, private Android folders, traversal, volume-prefix collisions, and hidden names. A device smoke test should first open a clean installation with no grants, enable All files access, and return to confirm automatic images, videos, files and audio categorization. Test duplicate fixtures on internal storage and removable storage, and confirm opening photo, video and audio in the app. Check both canonical and Preview package variants, persisted settings, permission revocation and the per-folder fallback.

## 0.2.1 catalog regression checks

Check that a v1 populated cache marks its existing roots as initialized, a new SD card schedules just the new root, metadata changes update the existing catalog, and a folder deletion does not remove catalog entries from another root. On a device, close and reopen after initial inventory, return after adding a photo and a document, browse while a new volume is being cataloged, and run the duplicate tool explicitly.
