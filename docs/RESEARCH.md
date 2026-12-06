# Reference applications and licensing

Default-branch commits inspected on 2026-12-06 establish recent visible activity. The dates below are commit dates, and release cadence can differ.

| Repository | License | Latest inspected commit | Implementation references |
| --- | --- | --- | --- |
| [Material Files](https://github.com/zhanghai/MaterialFiles) | GPL-3.0 | [2026-10-15](https://github.com/zhanghai/MaterialFiles/commit/93c333960aa897836ba3f215a19d0cb0de494db1) | Kotlin Android views, filesystem providers, native helpers, SFTP/FTP/SMB, flow-based SMB discovery |
| [Amaze File Manager](https://github.com/TeamAmaze/AmazeFileManager) | GPL-3.0 | [2026-12-04](https://github.com/TeamAmaze/AmazeFileManager/commit/a4326abf71bd0963ff1c7f9e7405e725121b150d) | Kotlin/Java, Android view binding, Room schema setup, batch file operations, tabs and themes |
| [MyFiles+](https://github.com/Kpcodo/MyFilesplus) | MIT | [2026-03-22](https://github.com/Kpcodo/MyFilesplus/commit/d96fbe5bed204715381da853b9ed0a176d672113) | Kotlin view binding with Material Components, Coil thumbnails, JSON serialization, archive and trash workflows |
| [Amaze File Utilities](https://github.com/TeamAmaze/AmazeFileUtilities) | GPL-3.0 or later per README | [2026-01-12](https://github.com/TeamAmaze/AmazeFileUtilities/commit/272a2846c1af5314a9e75090b1a8472d6915b718) | Kotlin Android, Glide, Room and WorkManager configuration, grouped analysis and media review |
| [Fossify File Manager](https://github.com/FossifyOrg/File-Manager) | GPL-3.0 | [2026-12-04](https://github.com/FossifyOrg/File-Manager/commit/6051c2866c57d6a9cc36a8dffcd3f3b02f8b1e76) | Kotlin Android, centralized version catalog, offline navigation, favorite folders and storage analysis |

The project independently implements file operations, indexed search and its visual design. No code or assets were imported from these five applications. Preserve the notices and distribution terms of any future dependency or imported component.

Public UX references: [Solid Explorer](https://play.google.com/store/apps/details?id=pl.solidexplorer2) for dual-pane and storage connections, [Files by Google](https://support.google.com/files/answer/9764075) for duplicate review, [Cx File Explorer](https://play.google.com/store/apps/details?id=com.cxinventor.file.explorer) for storage and network entry points, [Samsung My Files](https://www.samsung.com/us/support/answer/ANS10001342/) for media and storage categories, and [Windows File Explorer](https://support.microsoft.com/en-gb/windows/experience/fileexplorer/file-explorer-in-windows) for pinned folders and drive-oriented navigation.

Additional source inspection covered Material Files' filesystem-provider registry and SMB provider, Amaze File Manager's file-operations module and storage access modes, MyFiles+'s TrashManager, Amaze File Utilities' file hashing helpers, and Fossify's ItemsFragment and shared directory model.
