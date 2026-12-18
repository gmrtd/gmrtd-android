# Security Policy

`gmrtd-android` reads and verifies electronic travel documents (ePassports and eID cards), so a vulnerability here can have real privacy and security impact for the people whose documents are read. Please report vulnerabilities responsibly.

## Reporting a vulnerability

Use GitHub's private reporting for this repository: **Security → Report a vulnerability**. This opens a private advisory that only maintainers can see until a fix is ready. Please don't open a public issue for a suspected vulnerability.

Include, as applicable:

- A description of the issue and its potential impact (e.g. data exposure, authentication bypass, relay-attack exposure)
- Steps to reproduce, or a minimal proof of concept
- The library version (`GmrtdVersionInfo.library`) and embedded gmrtd version (`GmrtdVersionInfo.core`) you tested
- Whether the issue is in this library or in the [gmrtd](https://github.com/gmrtd/gmrtd) Go library it embeds. If you're not sure, report it here and we'll route it.

## Scope

This repository covers the Android integration: NFC reader mode and the `IsoDep` link, the `MrtdReader` and `DocumentJsonRegenerator` APIs, MRZ locating and validation, and how this library drives the embedded gmrtd. Issues in the protocols and cryptography themselves (PACE, BAC, Chip, Passive and Active Authentication, ASN.1 or CBOR parsing, CSCA trust chains) may belong to [gmrtd](https://github.com/gmrtd/gmrtd). You can report those there directly, or here if you'd rather we triage and forward them.

A document lacking a security feature (e.g. no Active or Chip Authentication) is the issuer's choice, not a vulnerability in this library.

## Note on Active Authentication challenges

If you're reporting a relay-attack issue, please check first whether it concerns a caller-supplied `aaChallenge` (`MrtdReadOptions.aaChallenge`, `DocumentJsonRegenerator.regenerate(aaChallenge = …)`) or the challenge generated on the device when none is supplied. The README's Security notes document the latter as giving no protection against replay to an independent verifier, by design.

## Supported versions

This library tracks a single `main` branch with automated releases. Security fixes are released in the latest version, not backported to older ones, so please upgrade to the latest release before reporting, if you can.
