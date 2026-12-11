# whatsapp-rust on-phone spike — report

Date: 2026-12-11. Boss confirmed directly: "Yes, proceed with the whatsapp-rust spike build".
Spike only: no ClariStatus main changes, no push/PR/Discord post by this run,
**no real pairing, no real number, no real status posted.**

## Verdict

**Viable with blockers.** The full companion profile cross-compiles for
Android arm64 and links as a JNI cdylib with only system libraries needed.
Remaining blockers are runtime, not build: (1) .so size (26.6 MB default stripped, 14.3 MB with size profile), (2) pairing/session/status behaviour is
unproven until Bani tests on his phone, (3) quality (no re-encode) is
unproven until a received file is inspected. Hosted route stays fallback.

## 1. Toolchain (all under ~/workspace/whatsapp-rust-spike/toolchain/)

- rustc 1.100.1 (20ddd0171 2026-11-25), cargo 1.100.1 — satisfies rust-version 1.95.
  Target aarch64-linux-android installed. Note: the clone's rust-toolchain.toml
  pins 1.100.0; builds here used stable 1.100.1 via the harness crate (no pin).
  One attempt to fetch 1.100.0 inside the clone failed on a network tunnel
  error; RUSTUP_TOOLCHAIN=stable was used for in-clone cargo tree.
- Android NDK r27c (27.2.12479018), official dl.google.com zip,
  sha256 59c2f6dc96743b5daf5d1626684640b20a6bd2b1d85b13156b90333741bad5cc,
  zip integrity verified (unzip -t). No Google-published checksum was
  compared; hash recorded in evidence/ndk.sha256.
- Clone verified: cb80dfcd8b8c7694850c0b2e4998b89697a47378 (v0.8.0), clean tree.
- Env: env.sh (API 26 clang linker/CC/AR). Evidence: evidence/toolchain-install.log.

## 2. Licence / dependency audit (exact graphs, cargo tree --target aarch64-linux-android)

Two profiles audited (evidence/licences-*.txt):

A. Shipping companion profile actually built (harness): whatsapp-rust
   default-features=false + sqlite-storage, sqlite-storage-bundled,
   tokio-transport, tokio-runtime, ureq-client, ring; plus jni 0.21, tokio.
   176 unique packages (normal+build, Android target).
B. mobile-transport-native profile: mobile-core + mobile-transport-native +
   sqlite-storage(-bundled) + ureq-client + ring + tokio-runtime,
   no-default-features, clone's Cargo.lock. 163 unique packages.

Both graphs: **all permissive, no copyleft.** Licence expressions present:
MIT, MIT OR Apache-2.0, Apache-2.0, Apache-2.0 OR MIT, MIT/Apache-2.0,
BSD-3-Clause, ISC, Zlib, Unlicense/MIT, Unlicense OR MIT, MIT-0,
Unicode-3.0, (MIT OR Apache-2.0) AND Unicode-3.0, CDLA-Permissive-2.0
(webpki-roots data), Apache-2.0 AND ISC (ring), Apache-2.0 OR ISC OR MIT
(rustls), MIT AND BSD-3-Clause (wacore-libsignal), MIT AND Apache-2.0 (waproto).
Nothing GPL/LGPL/AGPL/MPL/EPL in either Android-target graph. (The full
resolve also contains platform-only crates like wasi/r-efi with an
LGPL-2.1-or-later *alternative* in an OR expression; they are not in the
Android target graph.)

Bundled SQLite: libsqlite3-sys 0.40.0 (MIT wrapper) compiles SQLite 3.54.1
amalgamation in-tree; SQLite itself is public domain (blessing header in
sqlite3.c). Diesel 2.4.x MIT OR Apache-2.0. ring 0.17.14 Apache-2.0 AND ISC.

Obligations: retain copyright/permission notices (MIT/BSD/ISC/Zlib),
Apache-2.0 NOTICE/patent terms where that licence is chosen, CDLA-Permissive
for webpki-roots data. Ship a third-party notices file in the APK.
cargo-deny was not run (not installed; installing it is a build of its own);
the audit above is from cargo tree licence metadata for the exact feature
sets, which is the same input deny would check. Caveat: harness Cargo.lock
resolved slightly newer patch versions than the clone lock (e.g. diesel
2.4.1 vs 2.4.0); pin the harness lock to the clone lock before shipping.

Important scope note: `mobile-core` is the *primary-device* registration/
login profile (agent_docs/support.md), not the companion profile ClariStatus
needs. Companion pairing (pair_with_code) + status live in the default SDK
profile. Profile A is the right shipping shape; B was audited as assigned
and is also clean, but should not be enabled without a reason — it also
changes session-role validation (primary session cannot request companion
login, per pair_code.rs PairError::PrimarySession).

## 3. Android arm64 cross-compile

SUCCESS. `cargo build --release --target aarch64-linux-android` (API 26)
of the harness cdylib, which pulls the whole profile-A graph including
ring (C/asm), bundled SQLite (C amalgamation via NDK clang), diesel,
rustls, tokio. No OpenSSL. First attempt failed only on 5 errors in my
harness code (jni 0.22 API, non-exhaustive VideoOptions, MessageField
accessor, SendResult::stanza_id()) — all upstream crates compiled.
Fixed (jni 0.21, builder setters, as_option_mut) and relinked clean.

- libclaristatus_wa_spike.so unstripped: 44,702,056 bytes (42.6 MiB)
- stripped: 26,612,880 bytes (25.4 MiB)
- ELF aarch64, NEEDED only libdl/libm/libc. JNI symbols exported:
  nativeVersion/nativeStart/nativePairCode/nativeState/nativePostVideoStatus.
- Size profile (opt-level=s, lto, codegen-units=1, strip): 14,307,064 bytes (13.6 MiB), build OK in 9m28s — roughly half the default stripped size; recommend shipping this profile (evidence/build-android-size.log, evidence/libclaristatus_wa_spike.release-size.so)
- Evidence: evidence/build-android.log, evidence/*.so, cargo-tree files.
- mobile-transport-native profile also compile-checks for aarch64-linux-android (cargo check, clone lock, 3m41s; evidence/check-mobile-android.log).
- Build time ~13.5 min cold on this VM (1.5 CPU); incremental harness-only
  relink ~1 min. CI should cache target/ or this dominates every build.

## 4. Harness (harness/, spike only)

JNI over UniFFI: smallest surface (5 functions), no codegen toolchain,
same Rust core portable to desktop later by swapping the thin JNI shim.
Kotlin: harness/kotlin/WaSpike.kt. Rust: harness/src/lib.rs.

- nativeStart(dbPath, phone): SqliteStore::open(dbPath) (session persists
  in app-private sqlite), Bot::builder().with_pair_code(PairCodeOptions)
  when phone non-empty, empty phone resumes existing session. Pair code
  arrives via on_pair_code callback, polled via nativePairCode();
  nativeState() reports connected/error.
- nativePostVideoStatus(path, thumb, duration, caption, recipientsCsv,
  width, height): reads file as-is, client.upload(data, MediaType::Video),
  builds video_message, then sets VideoMessage.width/height (proto fields
  10/9 exist; convenience VideoOptions does not carry them) and sends via
  status().send_raw(). Returns evidence string with upload
  file_length + file_sha256 hex + stanza id.
- Bitrate: **there is no bitrate field in VideoMessage proto.** ~4.1 Mbps
  is a property of the converted file; nothing in the send path re-encodes
  locally (upload encrypts the bytes as given). Whether WhatsApp servers
  re-encode is exactly what the phone test must measure.
- Recipients: status send requires an explicit recipient JID list and a
  compatible privacy audience (Status::audience()); harness takes phone
  digits and maps Jid::pn. Sophi must wire real audience/recipients —
  do not infer "all contacts".
- Compiled and linked for Android arm64 (above). Not run: no emulator/KVM
  here, and no real pairing by design.

## 5. Quality-verification runbook (no claim without received-file numbers)

Before upload (on phone or desktop, same converted file):
1. ffprobe: width/height (expect 1152x1920), bit_rate (~4.1 Mbps),
   duration, codec; sha256sum of file; record file size.
2. Harness returns UploadResponse file_length + file_sha256 — must equal
   local size and SHA-256 exactly (proves bytes uploaded as-is).
After Bani posts from his phone:
3. On a second account/device, download the status video as received;
   ffprobe it (dimensions, bit_rate, duration, codec) and sha256sum.
4. PASS only if received dimensions/bitrate/duration match within container
   tolerance; hash equality is the gold standard but container remux may
   legitimately change hash without re-encode — then compare stream-level
   parameters and, if available, extracted elementary stream hash.
5. Record table: local vs upload-response vs received. Any server
   re-encode shows as dimension/bitrate drop. Repeat for a >30s clip
   (split parts) and a second recipient device.

## 6. Next steps

- Sophi: integrate harness as a Gradle/CMake or cargo-ndk module, wire
  audience/recipients + thumbnail + duration from the existing converter,
  notices file, size profile decision, minSdk check (built API 26).
- Jarvis: review profile choice (A, not mobile-core), lockfile pinning,
  CI caching for the Rust build.
- Bani (phone test, only he pairs): install spike APK, enter pair code in
  WhatsApp > Linked Devices, confirm session survives app restart, post
  one 1152x1920 status to a test recipient, run section 5 measurements.
- Risks to watch: WhatsApp companion-device policy/rate limits on pair
  code (400 also means throttling, per pair_code.rs), session invalidation,
  upstream is pre-1.0 (0.8.0) with a 1.95 MSRV floor.
