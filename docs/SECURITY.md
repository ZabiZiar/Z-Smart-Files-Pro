# File and data safety

Folder access is granted by Android through the system picker. The app has no broad storage or Internet permission. Some providers grant read-only access and Android protects app data, some storage roots and other system locations.

Copy and Trash compare SHA-256 digests before source removal. A move also rechecks the source against the destination. A provider can still change files between separate operations and providers have no shared transaction. Treat the original and destination as possible valid copies after an interruption.

Trash only accepts files. Permanent deletion and empty-folder cleanup require confirmation. The app explicitly delegates document/media opening or sharing to a user-selected external app with temporary read access.

ZIP extraction validates member paths, refuses ambiguous entries, writes a single chosen file by its validated leaf name, and enforces compressed and expanded size limits.

The optional content index and Trash payloads use app-private storage and are excluded from app backup. They are not an encrypted vault. Report security problems privately to the repository owner.
