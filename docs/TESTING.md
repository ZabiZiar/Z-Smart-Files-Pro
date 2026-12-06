# Verification

The JVM test suite exercises extension and multilingual classification, custom rules, false positives, safe names, bounded text extraction and transfer hashing. CI runs this suite, Android Lint and APK signature verification. See PROJECT_STATUS.md for the latest observed results.

On an Android 14 device with a removable SD card, create synthetic test documents and known SHA-256 duplicates. Test permission grant/revocation, read-only providers, creating files and folders, renaming, copying in both directions, collision handling, move and undo, Trash and restore, cancellation, and large files. Repeat after ejecting and reinserting the SD card. Check RTL navigation, dark/high-contrast layouts and scrolling under memory pressure. Record the Android version, device, provider, expected result and actual result.

CI's JVM and lint results do not constitute a physical device or emulator test.
