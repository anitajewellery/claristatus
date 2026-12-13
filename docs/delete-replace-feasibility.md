# Delete/replace live status — spec

Updated 2026-12-14 at main dd9108b. Spec only, no code.

## Corrected evidence
- Harness has no revoke/delete-status call today.
- `stanza_id` is returned in evidence but not persisted.
- Correction: pinned whatsapp-rust cb80dfc DOES expose `client.status().revoke`.
  Earlier "no revoke API" claim was wrong.
- Round-trip: status post returns typed `sent.message_id`; `stanza_id()` is a
  projection of it. Revoke embeds MessageId verbatim. Never Debug-parse
  evidence; never store a revoke's own stanza_id as target.
- Caller-generated id: only via `client.generate_message_id()`, persisted at
  prepare before send. Arbitrary format server acceptance unproven.
- Revoke requires recipient list (empty hard-errors), so snapshot is mandatory.

## Locked design
Delete = typed message_id + native per-part recipient snapshot + opaque
handle, or it does not ship. No JIDs across JNI or in Android prefs.
- Native posts.sqlite (separate): per-part snapshot, post/replace journal
  phases, account binding, expiry/pruning, legacy/corruption fail-closed.
- account_fp from PN user part only, recomputed per attempt, fail-closed if
  pn None. Explicit logout wipes recipient rows/journals.
- JNI handle enumeration; delete journaled; lock covers post.
- rusqlite 0.43+bundled reuses single libsqlite3-sys 0.40; wrong pin fails.
- Replace: post-first then delete old, persisted replace journal.
  Delete-first rejected.
- Same recipients only; never re-derive at delete time.

## Proof required before shipping
Implementation PR with phone evidence: post, delete removes live status,
replace leaves only new status, failure leaves old live, no auto-retry.

## Checklist detail
1. Same-recipients: snapshot taken at post per part/group; delete/replace
   use exactly that set; re-deriving from current audience is HOLD.
2. Caller ID: generate_message_id() at prepare, persisted before send;
   reuse same id on retry of same part, never regenerate mid-journal.
3. ID split: message_id is revoke target; stanza_id projection only;
   revoke's own stanza_id never stored as target.
4. Ordering: post-first, journal phase per step, delete old last;
   crash resumes journal, never auto-resends uncertain post.
5. Persistence: native posts.sqlite schema versioned; corrupt/legacy
   fail-closed (no delete offered); prune expired >24h + pending/unknown.
6. account_fp: PN user part hash, recomputed per attempt, mismatch or
   pn None = fail-closed; logout wipes rows/journals.
7. rusqlite 0.43+bundled, single libsqlite3-sys 0.40; resolver proof in CI.
8. Phone evidence mandatory before merge of implementation.

## Sub-points
- Snapshot: copy-on-write, content hash, counts-only across JNI.
- Send: with_message_id, send_in_flight flag, crash during send = unknown,
  never auto-resend.
- Phases: prepare/posted/delete-pending/done; rollback leaves old live;
  crash recovery resumes journal phase explicitly.
- Storage: WAL + synchronous FULL, backup exclusion, schema version,
  opaque handle, prune expired/pending/unknown.
- account_fp checked pre-connect; mismatch fail-closed.
- Cargo.lock/tree guard in CI for rusqlite pin.
- Phone evidence: post/delete/replace/failure/crash cases listed in PR.

## Holds 1,4,5,6,8 explicit
1. Identical snapshot_hash across all parts; all parts persisted before
   first send; recipients normalized to user parts only.
4. Phases prepare/send_in_flight/posted/delete_pending/done/rollback_new;
   expired = no-op; PASS-with-warning allowed; per-phase crash recovery.
5. Tables posts/parts/journal; 128-bit opaque handle; install_salt;
   -wal/-shm backup exclusion; account_fp threat model; unique active op.
6. Never latch fp; re-check on Connected/pair; mismatch = inert, no delete.
8. Phone evidence in doc: caller-ID on device, kill-mid-send unknown,
   account-mismatch inert, logout wipes, delete/replace/failure cases.
