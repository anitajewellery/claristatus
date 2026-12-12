# CapCraft integration (feat/capcraft)

Status: prepared, **not merged, not published**. Build proof is the
`build-capcraft-apk.yml` workflow (manual dispatch); no local build was run
for this branch.

## What this branch does

- **Licence: AGPL-3.0-or-later for the whole combined work.** `LICENSE` is the
  upstream AGPL text verbatim; `NOTICE` keeps Banishwor's copyright plus the
  CapCraft/Concat notices verbatim; `THIRD_PARTY_NOTICES.md` is upstream's
  plus ClariStatus additions (Media3, OkHttp, whatsapp-rust, Baileys,
  Electron/Express). README licence section + badges updated. This is
  effectively irrevocable for any release that ships CapCraft code, and AGPL
  section 13 (network use) reaches any hosted companion serving a modified
  version — see `NOTICE`.
- **Submodule**: `capcraft/` -> bearcraft-studios/capcraft-android @
  `31b4109dbee216612c5416eb400532e4d01a8a16` (upstream main, 2026-11-04).
- **Library module**: `android/settings.gradle.kts` includes `:capcraft` with
  projectDir `../capcraft/src/crates/capcraft-android/android/app`;
  `android/app` depends on `project(":capcraft")`.
  Upstream ships that module as an **application**, which cannot be a project
  dependency, and its build script derives crate paths from `rootDir`, which
  is wrong when included from ClariStatus's root. So
  `patches/capcraft/0001-library-and-handoff.patch` (applied by
  `scripts/apply-capcraft-patches.sh`, and by CI) converts it: library
  plugin, projectDir-based paths, app version/signing removed, consumer
  proguard rules, library manifest (no launcher/share filters,
  `exported=false`, `launchMode=standard` so activity-result delivery works),
  and the export handoff below. The submodule itself stays pristine.
- **Editor entry**: a "CapCraft Editor" pill next to Trim/Edit in the convert
  flow (`PureStatusEditorCard`). It launches CapCraft's `MainActivity`
  explicitly with `ACTION_SEND`, `EXTRA_STREAM` = selected video Uri,
  `FLAG_GRANT_READ_URI_PERMISSION`, and extra
  `com.claristatus.app.extra.CAPCRAFT_HANDOFF=true`.
- **Result handling**: with the handoff extra, CapCraft's export returns
  `RESULT_OK` with the exported cache-file Uri instead of publishing to
  Movies/CapCraft (patch). `MainViewModel.onCapCraftExported()` copies it to
  a cache intermediate and swaps the pipeline source exactly like the Media3
  edit step (`applyEdit`), preserving the original for remove/re-edit.
  **Encode is untouched**: conversion still goes through
  `TargetConfigResolver` — 1152x1920 @ 3.2 Mbps, cap 3.5 Mbps. Cancelling or
  failing in the editor leaves the selection unchanged; quick convert + post
  never depends on the editor. Note the CapCraft export is a lossy
  intermediate: export at high resolution/bitrate in CapCraft (e.g. 1440
  short side, ~50 Mbps) so the final exact-spec encode is not degraded;
  pinning those defaults in the patch is a follow-up.
- **Application class**: `ClariStatusApp` now extends `CapCraftApplication`
  (its `MainActivity` casts the application). Engine init is lazy, so the
  quick path pays nothing until the editor is first opened.
- **versionCode 3 -> 4** (versionName unchanged).

## Toolchain upgrade + breakage assessment

Matched to CapCraft: **AGP 9.2.1, Kotlin 2.3.21, Gradle 9.5.1** (wrapper
properties + jar + `gradlew` taken from upstream), **compileSdk 37**,
**minSdk 29**, targetSdk stays 36, NDK 29.0.14206865. A version catalog
(`android/gradle/libs.versions.toml`, mirrored from upstream) now exists
because the CapCraft module references `libs.*`; ClariStatus deps bumped to
the same matrix (Compose BOM 2026.09.00, core-ktx 1.17.0, lifecycle 2.9.4,
activity-compose 1.11.0, coroutines 1.10.2).

Known/expected breakage, in rough order:

1. **minSdk 26 -> 29**: Android 8/9 devices can no longer install. This is
   CapCraft's floor (`cargo-ndk --platform 29`), not a choice. README badge
   updated to Android 10+.
2. **arm64-v8a only** (release abiFilters added; debug already was): 32-bit
   and x86 devices/emulators cannot install/run this build. The emulator UI
   walk (x86_64) will not work against this branch as-is.
3. **APK size +~110 MiB** (Rust engine, static FFmpeg, wgpu, whisper.cpp,
   sherpa-onnx/ONNX Runtime, fonts) and new merged permissions:
   RECORD_AUDIO, READ_MEDIA_VIDEO/IMAGES/AUDIO/VISUAL_USER_SELECTED,
   READ_EXTERNAL_STORAGE (maxSdk 32), FOREGROUND_SERVICE_DATA_SYNC.
4. **AGP 9 / Kotlin 2.3**: `kotlinOptions` DSL removed (migrated to
   `kotlin { compilerOptions }`); no `BuildConfig` usage found. Media3 stays
   1.5.0 — unverified against compileSdk 37/AGP 9, first CI run may demand a
   bump. Compose/material-icons-extended comes from the new BOM; icon or API
   removals would surface as compile errors in CI.
5. **Resource merging**: CapCraft's `app_name`, `ic_launcher`, `file_paths`
   collide with ClariStatus's; the app module wins, which is what we want
   (ClariStatus `file_paths` already covers cache `.` for the export/share
   provider). CapCraft's `Theme.CapCraft` is applied on its activity.
6. **Build cost**: every variant (debug included) runs cargo-ndk release
   Rust + UniFFI bindgen + icon generation; FFmpeg builds from source
   (CI-cached), sherpa-onnx is fetched. CI timeout is 120 min, matching
   upstream. Local builds need Rust, cargo-ndk 4.1.2, cmake, libclang,
   NDK 29, JDK 21, and `capcraft/src/scripts/{ffmpeg,sherpa}-mobile.sh` +
   `mobile-env.sh` (see workflow).
7. **whatsapp-rust .so** still only exists in `src/debug/jniLibs`, so the
   combined convert+post+editor APK is the debug (`.combined`) build signed
   with the persistent keystore, as before. A release build would lack the
   WhatsApp .so until it is wired into `src/main/jniLibs` or CI copies it
   there.

## CI: build-capcraft-apk.yml

Manual dispatch only (no push trigger, nothing published). Adapts CapCraft's
`release.yml` (ubuntu-24.04, JDK 21, cmake/libclang, rustup toolchain from
`capcraft/src`, cargo-ndk 4.1.2, NDK 29, FFmpeg cache, sherpa fetch,
rust-cache, `mobile-env.sh`) plus the whatsapp-rust spike .so build (pinned
`cb80dfc`, API 29 clang) and the persistent signer
(`CLARISTATUS_KEYSTORE_*` secrets, same as build-spike-apk.yml). Verify
steps assert: submodule pin, AGPL licence present, package
`com.claristatus.app.combined`, versionCode 4, minSdk 29, native libs
(`libcapcraft_android.so`, `libclaristatus_wa_spike.so`, sherpa/onnx),
licence assets in the APK, merged permissions, signer certificate SHA-256,
APK size/sha256. Artifact retained 7 days.

## Checklist before merge (phone + CI)

- [ ] CI green end to end (first run is the real toolchain verdict).
- [ ] Install over the current combined build (same persistent signer).
- [ ] Quick convert + post still works without opening the editor.
- [ ] CapCraft Editor opens with the selected video as a new project.
- [ ] Edit -> Export returns to ClariStatus with the edited video selected;
      convert produces 1152x1920 @ ~3.2 Mbps (cap 3.5) and posts.
- [ ] Cancel/back out of the editor: original selection untouched.
- [ ] Editor export quality settings pinned/guided (1440 / ~50 Mbps).
- [ ] Licence decision confirmed by Bani before any distribution.
