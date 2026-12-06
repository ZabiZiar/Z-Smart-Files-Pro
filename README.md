# Z Smart Files Pro

**Your Digital World, Organized.**

Z Smart Files Pro is an offline-first Android file manager for shared files on internal storage and mounted SD cards. On first launch, use Android’s All files access or choose individual folders with the system picker. The interface supports English, Pashto and Dari, with right-to-left layouts for Pashto and Dari.

## Build and install

Open a successful **Android CI** run under **Actions**, then download and extract **Z-Smart-Files-Pro-debug**. Open `app-debug.apk` on your Android 8.0+ device. If Android asks, allow installs from the app you used to open the APK. The CI download on the private repository requires a GitHub account with access.

Version 0.2 adds an automatic catalog, an exact duplicate review, photo/video viewers, an in-app audio queue, and expanded settings.

For development, use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## Start using the app

1. On first launch, open **All files access**, enable the Android permission, and return to the app. Individual folders are also available through **Files**.
2. Browse the automatically indexed categories or use **Smart tools → Scan granted folders** to refresh. Enable text indexing to include supported documents.
3. Review file suggestions and choose a destination in **Files** before confirming a move.
4. To recover files moved to Trash, open **Menu → Trash**. Store a backup outside the app before uninstalling it.

See the [user guide](docs/USER_GUIDE.md), [project status](PROJECT_STATUS.md), [architecture](docs/ARCHITECTURE.md), [upstream research](docs/RESEARCH.md), [security](docs/SECURITY.md), [privacy](docs/PRIVACY.md), [testing](docs/TESTING.md) and [release instructions](docs/RELEASE.md).
[د کارولو پښتو لارښود](docs/USER_GUIDE.ps.md)
