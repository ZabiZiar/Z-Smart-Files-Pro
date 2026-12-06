# File and data safety

Android grants broad shared-storage access through a separate system settings screen, or a per-folder grant through its picker. The app does not request Internet access. Direct paths are bounded to mounted shared volumes, excluded from protected Android data and OBB directories, and exposed to recipients through a read-only content provider only when the user shares a file. The file browser honors read-only storage.

Copy and Trash compare SHA-256 digests before source removal. A move also rechecks the source against the destination. A provider can still change files between separate operations and providers have no shared transaction. Treat the original and destination as possible valid copies after an interruption.

Trash only accepts files. Permanent deletion and empty-folder cleanup require confirmation. The app explicitly delegates document/media opening or sharing to a user-selected external app with temporary read access.

ZIP extraction validates member paths, refuses ambiguous entries, writes a single chosen file by its validated leaf name, and enforces compressed and expanded size limits.

The optional content index and Trash payloads use app-private storage and are excluded from app backup. They are not an encrypted vault. Report security problems privately to the repository owner.
