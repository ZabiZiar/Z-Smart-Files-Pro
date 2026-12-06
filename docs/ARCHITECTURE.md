# Architecture

- Jetpack Compose renders the dashboard, browser, index and settings. Localization uses the platform fonts and Compose RTL layouts.
- Android All files access permits shared-storage roots, while SAF tree grants provide an independent per-folder option. File operations use a unified entry model. A non-exported read-only provider issues per-file shares for direct storage, bounds paths to mounted shared volumes, and rejects restricted app data and symlinks. Exact duplicate hashing runs separately from interactive file operations. Android device totals come from StatFs, while indexed usage counts only the granted folders read during a scan.
- SQLite FTS4 indexes filename, source path and optional bounded UTF-8/Office document text. A scan replaces its prior index within a database transaction. Correction rules take priority over filename, text and ancestor hints. Confidence values are deterministic heuristic scores.
- Duplicate analysis groups by reported size, then hashes a small leading slice before full SHA-256 verification.
- The transfer engine streams data with small buffers. Cross-folder moves create and verify the destination before recording history and deleting the source. Undo copies back, verifies and then removes the moved file.
- Trash uses app-private storage, atomic metadata and a verified payload. Conflict checks prevent app-issued overwrites of existing names. The provider controls the underlying naming and deletion semantics.
- Virtual drives store optional SAF folder mappings or category queries. Both use the same browser and local index.

Follow-up implementation order: device-level SAF reliability, persistent recovery of partial external copies, low-memory index pagination, MediaStore and preview coverage, archive extraction, vetted network providers and authenticated transfer, then the hardware-backed vault.

The 0.2.1 catalog migrates existing rows in place, tracks initialized roots, and consumes MediaStore version and generation changes. The metadata pass updates changed entries without crawling files or re-reading document content. A new root is inventoried once in a separate coroutine. File operations and directory navigation enqueue targeted updates. The Files browser fetches the active directory directly and can reveal files not present in the Android index.
