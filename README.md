<p align="center">
  <img src="docs/media/project-banner.svg" alt="Z Smart Files Pro — Android file manager" width="900">
</p>

<h1 align="center">Z Smart Files Pro</h1>

<p align="center"><strong>Find, organize, and review the files on your Android device.</strong></p>

<p align="center">Android 8.0+ · Offline · English / پښتو / دری · 0.2.1 Preview</p>

<p align="center">
  <a href="https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions">Try a preview build</a> ·
  <a href="docs/USER_GUIDE.md">User guide</a> ·
  <a href="docs/USER_GUIDE.ps.md">د کارولو پښتو لارښود</a> ·
  <a href="#contribute">Contribute</a>
</p>

## What you can do

| Browse | Find and organize | Review storage |
| --- | --- | --- |
| Open shared internal storage or a mounted SD card. Use the Android folder picker to grant access to selected folders. | Browse categories, search indexed files, and review suggestions before moving files. | Review exact duplicates on demand, see storage use by category, and restore supported files from Trash. |
| Preview photos and videos and play local audio in the app. | Keep a local catalog between launches. Version 0.2.1 refreshes indexed metadata and inventories newly granted roots. | Switch between English, Pashto and Dari. Pashto and Dari use right-to-left layouts. |

## Try the Android preview

1. Open [Android CI](https://github.com/ZabiZiar/Z-Smart-Files-Pro/actions) and select a successful run.
2. Sign in to GitHub if prompted, then download `Z-Smart-Files-Pro-debug` if the run still has its artifact.
3. Extract the ZIP and open `app-debug.apk` on Android 8.0 or later. Follow the device prompts for installation and folder access.

The CI build is a debug preview. See the [project status](PROJECT_STATUS.md) for release and physical-device testing progress.

## Contribute

| I want to… | Start here |
| --- | --- |
| Report a bug | [Open the bug report form](https://github.com/ZabiZiar/Z-Smart-Files-Pro/issues/new?template=bug-report.yml) |
| Suggest a feature | [Open the feature request form](https://github.com/ZabiZiar/Z-Smart-Files-Pro/issues/new?template=feature-request.yml) |
| Test Android, SD cards, or RTL layouts | [Open the device test form](https://github.com/ZabiZiar/Z-Smart-Files-Pro/issues/new?template=device-test.yml) and use the [testing guide](docs/TESTING.md) |
| Improve Pashto, Dari, or English | [Read the translation guidance](CONTRIBUTING.md#translate) |
| Send a code or documentation change | [Read the contribution guide](CONTRIBUTING.md) |
| Report a security or privacy problem privately | [Read the security policy](SECURITY.md) |

## Build from source

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

[Architecture](docs/ARCHITECTURE.md) · [Privacy](docs/PRIVACY.md) · [File safety](docs/SECURITY.md) · [Release instructions](docs/RELEASE.md) · [Upstream research](docs/RESEARCH.md) · [Apache 2.0](LICENSE)
