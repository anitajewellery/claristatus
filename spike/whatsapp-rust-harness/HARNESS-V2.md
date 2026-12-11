# Rust harness v2 — ready-for-Sophi notes (spike only)

Date: 2026-12-11. Owner: Friday (Rust harness side, per Jarvis in #dev).
Sophi owns Android integration; Jarvis reviews. Guards unchanged: spike
branch only, no real-number pairing by Friday, no feature building beyond
harness wiring until Bani's phone test lands. No quality claim without
received-file numbers.

## What changed vs v1 (evidence/lib.rs.v1.bak, evidence/WaSpike.kt.v1.bak)

1. **Counts-only audience/contact-sync observation, fail-closed**
   - New `nativeAudienceCounts()`: `audience_observed`, `audience_mode`
     (allow_list/deny_list/contacts/close_friends/custom_list/unknown/none),
     `audience_user_count`, custom-list counts, `contacts_seen` (distinct,
     this run), contact update/full-sync/removal/sync-request counters,
     status-privacy update counters, `completeness=unproven`, `fail_closed`.
   - Events observed: `ContactUpdate`, `ContactRemoved`,
     `ContactSyncRequested`, `StatusPrivacyUpdate`. JIDs stay inside native
     (counting + allow/deny enforcement only); nothing JID-shaped crosses JNI.
   - `nativePostVideoStatus` now refuses (fail-closed) when: audience not
     yet observed, mode none/unknown/custom_list/close_friends (unproven
     semantics), any recipient outside an allow list, or any recipient on a
     deny list. Contacts mode posts with `status_setting=contacts`;
     allow/deny modes now send the matching `status_setting` instead of the
     v1 always-contacts default.
   - Open question the phone test must answer: does a fresh companion
     actually receive contact full-sync + status_privacy, and how complete
     is `contacts_seen` vs the phone's real contact count? Until then
     completeness stays `unproven` in every output.

2. **Pair-code expiry + disconnect/reconnect distinct in nativeState**
   - `phase=` one of not-started / starting / pair-code-pending /
     pair-code-expired / pair-code-error / connected / disconnected /
     logged-out / error. Expiry uses the timeout delivered with the code;
     `nativePairCode()` returns "" once expired, never re-hands a dead code.
   - `pair_code_remaining_s`, `pair_code_refresh_requests` (counted only;
     native never auto re-requests — Android decides, throttling risk),
     `connect_count`, `disconnect_count`, `reconnect_count` (a Connected
     after a Disconnected), `last_disconnect_reason`, `error`.

3. **Thumbnail interface**
   - New `nativeThumbnailInfo(thumbPath)`:
     `ok thumb_bytes=N thumb_width=W thumb_height=H` or `error: ...`.
     JPEG SOI + SOF dimension parse, no decode, spike cap 512 KiB
     (flag in #dev if real converter thumbs exceed it).
   - `nativePostVideoStatus` now requires a valid JPEG thumbnail: empty,
     missing, non-JPEG, zero-dimension, or over-cap all error before upload.
     v1 silently sent an empty thumb. Evidence string gains
     `thumb_bytes/thumb_width/thumb_height`, `audience_mode`,
     `audience_user_count`, `contacts_seen`, `recipient_count`.

## Kotlin surface

`harness/kotlin/WaSpike.kt` v2: same signatures as v1 plus
`nativeAudienceCounts()` and `nativeThumbnailInfo()`. Session DB path must
be app-private and excluded from backup/transfer (Android side).

## Evidence table (fill at phone test; empty = unproven)

| Check | Expected | Observed | Verdict |
|---|---|---|---|
| Pair code shown, expiry countdown sane | code + remaining_s > 0 | | |
| Expired code distinct | phase=pair-code-expired, code "" | | |
| Session survives app restart | phase=connected, no re-pair | | |
| Disconnect/reconnect distinct | counts increment, reason shown | | |
| audience_observed after sync | true, mode matches phone setting | | |
| contacts_seen vs phone contact count | counts compared, gap explained | | |
| Post refused while audience unknown | fail-closed error, nothing sent | | |
| Thumbnail info matches converter output | bytes/dims match | | |
| Actual thumb sizes seen (log every post) | thumb_bytes/dims recorded; 512 KiB is a spike guard only, real cap set from this data (Jarvis, 11 Dec) | | |
| Upload bytes as-is | file_length + file_sha256 == local | | |
| Received file (2nd device) ffprobe | 1152x1920, ~4.1 Mbps, duration | | |
| Quality verdict | only from received-file row | | |

## Verification done by Friday (no pairing, no network to WhatsApp)

- Unit tests (host): 4/4 pass — audience gate fail-closed + allow/deny
  enforcement, pair-code expiry phase, JPEG dimension parse/reject
  (`evidence/harness-v2-unit-tests.log`).
- Android arm64 cross-compile PASS (API 26, release):
  `libclaristatus_wa_spike.so` 44,745,368 bytes unstripped, sha256
  cea9f283d6d5bd7639931139484d5d17671ac20f1a98d614f223c48d57e0b70c
  (`evidence/harness-v2-android-build.log`, `evidence/harness-v2-so.sha256`,
  copy at `evidence/libclaristatus_wa_spike.v2.unstripped.so`).
  7 JNI symbols exported incl. new nativeAudienceCounts/nativeThumbnailInfo.
  Size profile from v1 still applies for shipping; not rebuilt here.
- Not run on device/emulator; runtime behaviour is Bani's phone test.
