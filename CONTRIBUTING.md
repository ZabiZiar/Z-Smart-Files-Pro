# Contributing to Z Smart Files Pro

Thanks for helping make the app easier to use. You can contribute through testing, translations, documentation, or code.

## Test on Android

Use the [testing guide](docs/TESTING.md) and create disposable sample files before trying file operations. Record the app version, Android version, device model, storage type, and what you saw. Submit a [device test report](https://github.com/ZabiZiar/Z-Smart-Files-Pro/issues/new?template=device-test.yml).

## Translate

Check English, Pashto, or Dari in the app and [user guides](docs/). For Pashto and Dari, also check RTL navigation and mixed-script file names. When suggesting a correction, include the screen, current wording, proposed wording, and enough context to understand the change.

## Send a change

1. Search [open issues](https://github.com/ZabiZiar/Z-Smart-Files-Pro/issues) for related work. Discuss substantial changes before implementing them.
2. Fork the repository, make a focused branch, and keep app behavior and documentation in sync.
3. Run the checks below with JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. If the change touches storage or UI, include the device checks you ran.
4. Open a pull request. Describe the reason for the change, how you verified it, and link any related issue.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Repository issue forms ask for test-file details only. Before uploading an image or log, remove personal names, file paths, and other private information. For security and privacy issues, use the [security policy](SECURITY.md).
