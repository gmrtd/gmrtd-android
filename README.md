# gmrtd-android

[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/gmrtd/gmrtd-android/badge)](https://scorecard.dev/viewer/?uri=github.com/gmrtd/gmrtd-android)

Android library for [gmrtd](https://github.com/gmrtd/gmrtd): it reads and verifies ICAO 9303 electronic travel documents (ePassports and eID cards) over NFC. It drives Android's NFC reader mode through the whole read: PACE or BAC access control, data group reading, and Active, Chip and Passive Authentication. The work itself is done by gmrtd's Go library, embedded from its release AAR. This is the Android counterpart of [GmrtdKit](https://github.com/gmrtd/gmrtd-ios) for iOS.

> **Pre-release.** The API may still change before 1.0.

## Requirements

- Android 8.0 (API 26) or later, on a device with NFC. The emulator has no NFC, so reads need a real phone.
- Kotlin coroutines: reads are `suspend` functions.
- To build: JDK 17 or later and the Android SDK.

## Installation

It's published to Maven Central:

<!-- x-release-please-start-version -->
```kotlin
dependencies { implementation("io.github.gmrtd:gmrtd-android:0.3.0") }
```
<!-- x-release-please-end -->

The library's manifest adds the `android.permission.NFC` permission. If your app can't work without NFC, also declare `<uses-feature android:name="android.hardware.nfc" android:required="true" />`, so Google Play only offers it to devices with NFC.

## Quick start

```kotlin
val reader = MrtdReader()

lifecycleScope.launch {
    try {
        val result = reader.read(
            activity = this@MainActivity,
            credential = MrtdCredential.Mrz(mrz),
            // or MrtdCredential.Can("123456") for eID cards,
            // or MrtdCredential.Mrzi(documentNumber, dateOfBirth, dateOfExpiry) with YYMMDD dates
            onChipConnected = { /* e.g. haptic feedback */ },
            onStatus = { status -> statusView.text = status.displayMessage(this@MainActivity) },
        )
        // result.summary, result.cbor
    } catch (e: MrtdReadException) {
        // NfcNotSupported, NfcDisabled, InvalidCredential, InvalidAAChallenge, UnsupportedTag,
        // Interrupted (connection lost: retry), AccessDenied (wrong MRZ or CAN),
        // CredentialNotUsable (e.g. a CAN without PACE), NotAuthentic, ReadFailed,
        // SummaryDecodingFailed
        statusView.text = e.displayMessage(this@MainActivity)
    }
}
```

`read(activity, …)` turns on NFC reader mode for the activity, waits for a document, reads it, and turns reader mode off again. Android has no system NFC sheet, so show your own prompt (e.g. "Hold your document against the back of the phone") while it waits. Status updates are delivered in the calling coroutine's context.

To stop, cancel the coroutine, for example from a Cancel button or when the user leaves the screen. `read` returns at once, and the read stops at its next exchange with the chip, so a cancelled read can never reach a later one. Each `MrtdReader` runs one read at a time.

If your app discovers the chip itself, through its own reader mode callback, pass the `IsoDep` instead: `reader.read(isoDep, credential)`.

`MrtdReadOptions` can:
- skip PACE, or the image data groups;
- fall back to BAC if PACE is attempted and fails;
- allow extended-length APDUs on phones that support them;
- require an authentic document;
- supply an Active Authentication challenge (see [Security notes](#security-notes)).

Access control always fails closed.
- If PACE or BAC is refused (usually a wrong MRZ or CAN), the read fails with `AccessDenied`.
- If no access control can run with the credential, it fails with `CredentialNotUsable` before anything is read. BAC needs the MRZ, so a CAN only works with PACE. With `skipPace`, on a chip without usable PACE, or when PACE fails under `allowBacFallbackOnPaceError`, use the MRZ instead.

Set `requireAuthenticDocument` to fail the read with `NotAuthentic` unless the document is verifiably authentic. Passive Authentication must succeed. If Active Authentication, Chip Authentication or PACE-CAM was attempted, at least one must have verifiably succeeded. A document offering none of them passes when its data is trusted. The exception carries the rejected document's summary, so you can show why it was rejected:

```kotlin
catch (e: MrtdReadException.NotAuthentic) {
    // NOT authentic: present it as rejected, never as an accepted document
    showRejected(e.summary?.passiveAuth)
}
```

### Messages and localization

`MrtdReadStatus.displayMessage(context)` and `MrtdReadException.displayMessage(context)` return built-in English text from the library's `gmrtd_status_*` and `gmrtd_error_*` string resources. To change or translate the text, define strings with the same names in your app's resources (e.g. `res/values-de/strings.xml`). For a UI of your own, switch on the status or exception type instead.

### Showing the trust chain

`summary.passiveAuth` describes the Passive Authentication result for display.
- `status`: `Verified`, `Failed` or `NotPerformed`.
- `error`: why it failed, if it did.
- `chain`: for EF.SOD and EF.CardSecurity, the certificate chain. Each certificate has its role, subject, issuer, validity, key type, signature algorithm, serial number, SKI/AKI and SHA-256 fingerprint.

```kotlin
summary.passiveAuth?.sod?.chain?.forEach { certificate ->
    println("${certificate.role}: ${certificate.subject} (until ${certificate.notAfter})")
}
```

When `sod.verified` is false, `chain` only holds the document signer certificate embedded in the document. It's chip-supplied and **unverified**: show it as "claims to be signed by", never as trusted. `expired` is informational: verification is at the time of signing, so expired certificates are normal for older documents.

### Compromised signing keys

gmrtd knows of document signer keys that have been compromised, so that anyone can sign with them. By default Passive Authentication fails for a document signed with one. `summary.passiveAuth.compromisedKeyCheck` says so: its `status` is `Compromised`, `PossibleMatch` (only the country and serial number match) or `NotListed` (which doesn't mean that a certificate hasn't been revoked), and each of its `matches` has the reason, the source and how gmrtd verified it.

A flagged document is not necessarily forged. Its holder may have a genuine one and should be offered another form of verification.

```kotlin
catch (e: MrtdReadException.NotAuthentic) {
    if (e.summary?.passiveAuth?.compromisedKeyCheck?.status == CompromisedKeyStatus.Compromised) offerManualCheck()
}
```

To accept these documents, set `allowCompromisedKeys` in `MrtdReadOptions`, and pass it to `DocumentJsonRegenerator.regenerate` too. **Then check `compromisedKeyCheck` yourself**: `dataTrusted` can be true for a document that anyone could have made. See [gmrtd's README](https://github.com/gmrtd/gmrtd#compromised-signing-keys) for how the check works.

### Locating and validating an MRZ (e.g. from OCR)

```kotlin
val mrz = locateMrz(ocrLines).mrz // tries TD3, then TD1, then TD2
isValidMrz(candidate)             // characters and check digits; no chip access
```

Like every call into gmrtd, these block, so call them off the main thread.

### Re-verifying a previously read document

`MrtdReadResult.cbor` is a self-contained, verifiable snapshot of the read. Store it, and later rebuild the summary and technical JSON without reading the chip again:

```kotlin
val document = DocumentJsonRegenerator.regenerate(savedCbor) // throws DocumentJsonRegenerationException
document.summary
document.technicalJson
```

By default, re-verification treats the CBOR as coming from an **untrusted** source. `summary.chipAuthenticity` then only reports Active Authentication bound to the `aaChallenge` you pass back, because replayed Chip Authentication and PACE-CAM evidence can't prove the chip was present. When redisplaying a scan this app captured itself and stored securely, pass `trustedSource = true` to count that evidence as it was at read time:

```kotlin
DocumentJsonRegenerator.regenerate(savedCbor, aaChallenge = savedChallenge, trustedSource = true)
```

### Preloading the CSCA trust anchors

Verifying document signatures needs the CSCA certificate pool, which takes a few seconds to load. The first read or verification loads it if needed. To keep that cost out of the first read, preload it once at app start, off the main thread:

```kotlin
appScope.launch(Dispatchers.Default) { runCatching { CscaCertPool.preload() } }
```

## Security notes

`MrtdReadOptions.aaChallenge` and `DocumentJsonRegenerator.regenerate(aaChallenge = …)` bind a read to an Active Authentication challenge (RND.IFD). **For real relay-attack protection, the challenge must be issued by whoever will verify the evidence**: typically your backend, freshly generated for each verification. If you leave `aaChallenge` unset, the library generates a random challenge on the device. That binds a read to its own later re-verification on the device, but it proves nothing to an independent verifier: nothing stops the same app from choosing a challenge to match evidence it already captured.

Chip Authentication and PACE-CAM only prove the chip to the reader that ran the session: anyone holding that reader's ephemeral keys can reproduce the captured evidence. So when CBOR is verified elsewhere (on your backend with gmrtd's `verifier`, or with `regenerate` without `trustedSource`), only Active Authentication bound to a verifier-issued challenge establishes that the chip is authentic. Use `trustedSource = true` only for evidence from a reader you trust, never for CBOR received from elsewhere.

`MrtdCredential` never includes the MRZ or CAN in `toString()`, so it can't leak into logs. The summary does contain personal data: keep it out of logs and crash reports.

## Android specifics

- **JPEG 2000 photos.** Many passports store the face image as JPEG 2000 (`ImageFormat.Jpeg2000`), which Android can't decode natively. Displaying one needs a decoder library, such as one based on OpenJPEG.
- **App size.** The embedded gmrtd library is about 10 MB per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`). With an Android App Bundle, each phone only downloads its own ABI.
- **16 KB page sizes.** The 64-bit libraries are 16 KB-aligned, as Google Play requires; the build checks this whenever it unpacks gmrtd.
- **R8.** The keep rules gmrtd's Java binding needs are included as consumer rules.
- **One gomobile library per app.** gomobile libraries each bundle their own `go.*` classes and `libgojni.so`, so this library can't be combined with another gomobile-built AAR in the same app.

## Differences from GmrtdKit (iOS)

- There's no system NFC sheet, so there's no `alertMessageProvider`: the app shows its own prompt, and texts come from overridable string resources.
- There's no `includePaceInPolling` option: Android doesn't need PACE-specific polling.
- Reads are `suspend` functions, cancelled by cancelling the coroutine, instead of a completion handler and `cancel()`.
- Errors:
  - `NfcNotSupported`, `NfcDisabled` and `InvalidCredential` are reported before NFC starts.
  - `Interrupted` means the connection to the chip failed. It takes precedence over what gmrtd made of that failure, such as a failed PACE.
  - Other failures where the chip did answer are `ReadFailed`.
- `extendedLength` is ignored on phones that don't support extended-length APDUs.

## Development

```sh
./gradlew build                              # library and sample app, Android Lint, JVM unit tests
./gradlew :gmrtd:connectedDebugAndroidTest   # tests that run gmrtd, on an emulator or device
./gradlew :sample:installDebug               # sample app, for reading a real document
```

The embedded gmrtd release is pinned by `gmrtdCoreVersion` and `gmrtdCoreSha256` in `gradle.properties`. The build downloads that release's `gmrtd.aar` from GitHub and fails if its SHA-256 doesn't match. The `gmrtd-release-tracking` workflow bumps both and opens a PR; it needs a `RELEASE_TRACKING_PAT` secret, and runs when gmrtd's release workflow dispatches a `gmrtd-release` event, or by hand.

See [CONTRIBUTING.md](CONTRIBUTING.md), and [SECURITY.md](SECURITY.md) to report a vulnerability.

## License

MIT. See [LICENSE](LICENSE).
