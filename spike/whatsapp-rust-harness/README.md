# whatsapp-rust harness spike

Spike only. This folder is **not** part of the ClariStatus app: no app code
changes, nothing here is wired into `main`, and nothing in this branch should
merge as-is. It exists so Sophi can integrate against the actual Kotlin
surface and Jarvis can review the diff.

## What this is

A minimal JNI harness around [oxidezap/whatsapp-rust](https://github.com/oxidezap/whatsapp-rust)
(v0.8.0, `cb80dfc`) proving the on-phone route: pair by 8-digit code, persist
the session in SQLite, and post a 1152x1920 video Status via `send_raw` with
width/height set on the VideoMessage proto. Build/link is proven for Android
arm64 (13.6 MiB `.so` with the size profile); see `SPIKE-REPORT.md` for the
licence audit, sizes, and quality-verification runbook, and `HARNESS-V2.md`
for the v2 surface and phone-test evidence table.

Contents:

- `harness/src/lib.rs` — Rust JNI cdylib (7 exported symbols)
- `harness/kotlin/WaSpike.kt` — Kotlin surface Sophi integrates against
- `harness/Cargo.toml`, `harness/Cargo.lock` — pinned dependency graph
- `HARNESS-V2.md` — audience/nativeState/thumbnail design + evidence table
- `SPIKE-REPORT.md` — spike verdict, licence audit, quality runbook

## Guards

- **No real-number pairing by anyone but Bani, on his phone.** No pairing,
  no real status post, and no credentials have been used to produce this spike.
- Counts-only audience/contact-sync observation, fail-closed: no JIDs cross
  the JNI boundary, and posting refuses when the audience is unobserved.
- The 512 KiB thumbnail cap is a spike guard only; actual thumb sizes are
  logged in the phone test so the real cap is set from data.

## Unproven until Bani's phone test

- Contact-sync completeness on a freshly paired companion (does full-sync +
  status privacy arrive, and how complete is `contacts_seen`?)
- Session restart survival
- Quality: no claim without received-file numbers (dimensions, bitrate,
  duration, hash vs the pre-upload converted file)

## How Sophi integrates

Build the harness crate for `aarch64-linux-android` (NDK r27c, API 26,
size profile: opt-s + LTO + strip) via Gradle/cargo-ndk, package the `.so`,
and call the `WaSpike` Kotlin surface: `nativeStart(dbPath, phone)` (session
DB in app-private storage, backup/transfer excluded), poll
`nativePairCode()` / `nativeState()`, check `nativeAudienceCounts()` before
posting, validate the thumbnail with `nativeThumbnailInfo()`, then
`nativePostVideoStatus(...)`. Android integration, Gradle wiring, and the
minSdk vs API 26 call are Sophi's slice, for Jarvis's review. No feature
building beyond harness wiring until the phone test lands.

— Friday
