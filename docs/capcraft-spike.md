# CapCraft spike

Source: https://github.com/bearcraft-studios/capcraft-android @ 31b4109dbee216612c5416eb400532e4d01a8a16
Licence: AGPL-3.0-or-later (whole work). Licence files copied verbatim into third_party/capcraft/.

Inventory: 31MB, 1254 files. Rust workspace: capcraft-android (uniffi) + concat crates
(core, project, media, render, export, effects, text 16MB, vision, speech, host).
Native deps via scripts: FFmpeg, whisper.cpp, ONNX Runtime, sherpa-onnx.

Plan: CI build-feasibility (Rust .so + UniFFI) before copying crates; editor handoff
into existing convert pipeline; quick convert+post untouched; APK delta reported.
