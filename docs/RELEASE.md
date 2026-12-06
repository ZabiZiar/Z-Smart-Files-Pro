# Release

Pushes to main and pull requests run unit tests and Android Lint, resolve the dependency graph and upload an installable debug APK after signature verification. The debug key is intended for testing. Different runner-generated keys can require uninstalling a previous debug build; restore any Trash files first.

For a production release, set repository secrets ZSMART_KEYSTORE_BASE64, ZSMART_STORE_PASSWORD, ZSMART_KEY_ALIAS and ZSMART_KEY_PASSWORD. Protect and back up the keystore outside the repository. Increment versionCode and versionName in app/build.gradle.kts. Pushing a tag matching versionName, prefixed with v, generates the signed release artifact when the secrets are configured. After verification, publish the APK from GitHub Releases if distribution is authorized.
