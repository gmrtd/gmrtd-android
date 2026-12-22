# Contributing

Thanks for your interest in improving `gmrtd-android`.

## Getting set up

- Android Studio, or JDK 17 or later with the Android SDK.
- A phone with NFC to try real reads. The emulator has no NFC, but everything else, including the tests that run gmrtd, works on it.

```sh
git clone https://github.com/gmrtd/gmrtd-android.git
cd gmrtd-android
./gradlew build                              # compile, Android Lint, JVM unit tests
./gradlew :gmrtd:connectedDebugAndroidTest   # needs a running emulator or a connected device
```

CI runs the same two commands (`.github/workflows/ci.yml`).

To try a change in an app before it's released, publish it to your local Maven repository with `./gradlew :gmrtd:publishToMavenLocal`, and add `mavenLocal()` to the app's repositories. Releases are published to Maven Central by `release-please.yml` when a release PR is merged.

## Making changes

- Keep this library a thin, well-documented wrapper around gmrtd. Logic that belongs in reading or verifying documents goes in [gmrtd](https://github.com/gmrtd/gmrtd) itself.
- Every call into gmrtd's binding (`io.github.gmrtd.mobile`) must go through `GmrtdRuntime.serialized`; see its doc comment.
- Keep a read's state in its `ChipRead`, never on `MrtdReader`, so a cancelled read can't reach a later one.
- Add or update tests for any behaviour change. Pure Kotlin logic is tested on the JVM (`src/test`). Anything that calls gmrtd only runs on Android, so test it in `src/androidTest`, using `ScriptedChip` to stand in for a document.
- Don't edit `gmrtdCoreVersion`, `gmrtdCoreSha256` or `VERSION_NAME` in `gradle.properties` by hand: the gmrtd-release-tracking workflow and release-please bump them.

## Commits and pull requests

- PR titles must follow [Conventional Commits](https://www.conventionalcommits.org/) (e.g. `fix: ...`, `feat: ...`). CI checks this, and release-please uses it for versions and release notes.
- Keep PRs focused, and make sure both test commands above pass.

## Reporting bugs

Open a GitHub issue, without personal data: include the document type and year, the phone model and Android version, and anonymised logs. For anything that looks like a security vulnerability, follow [SECURITY.md](SECURITY.md) instead.
