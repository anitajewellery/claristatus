#!/usr/bin/env bash
# UI screenshot walk for ClariStatus on a budget-phone emulator profile.
# Called by .github/workflows/android-emulator-ui-check.yml as a single
# line (the android-emulator-runner action runs its `script:` input line
# by line in separate shells, so the whole walk lives in this file).
#
# Honest scope: without a picked video the app only exposes the picker
# screen (EmptyPickerScreen) and the system photo picker. The editor
# card, trim dialog and companion send dialog all require a selected
# video, so the walk makes ONE best-effort attempt with a generated
# test clip pushed to the device; if the editor is not reached it logs
# that plainly instead of faking steps.
PKG=com.claristatus.app.debug
APK=android/app/build/outputs/apk/debug/app-debug.apk
mkdir -p emulator_screenshots emulator_dumps
LOG=nav_log.txt
: > "$LOG"
log() { echo "$1" | tee -a "$LOG"; }

shot() {
  dismiss_anr || true
  adb exec-out screencap -p > "emulator_screenshots/$1.png" 2>/dev/null
  log "SHOT $1"
}

dumpwin() {
  adb shell uiautomator dump /sdcard/dump.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/dump.xml > "emulator_dumps/$1.xml" 2>/dev/null
}

grab_dump() {
  adb shell uiautomator dump /sdcard/dump.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/dump.xml > /tmp/dump.xml 2>/dev/null
}

# The emulator's System UI can ANR under load ("System UI isn't
# responding"), which swallows every tap and leaves the walk
# photographing one frozen screen while the job still exits 0. Detect
# the dialog from the hierarchy dump and tap "Wait".
dismiss_anr() {
  local attempt=0
  while [ $attempt -lt 3 ]; do
    grab_dump
    if grep -q "isn't responding" /tmp/dump.xml 2>/dev/null; then
      log "ANR dialog present — tapping Wait (attempt $((attempt + 1)))"
      tap_text "Wait" || true
      sleep 3
      attempt=$((attempt + 1))
    else
      return 0
    fi
  done
  log "ANR dialog still present after 3 Wait taps"
  return 1
}

# First launch on API 33+ asks for POST_NOTIFICATIONS over the app.
# Decline it so it never covers a screenshot.
dismiss_permission() {
  grab_dump
  if grep -q "send you notifications" /tmp/dump.xml 2>/dev/null; then
    log "Notification permission dialog present — tapping Don't allow"
    tap_text "Don't allow" || tap_text "Don’t allow" || true
    sleep 2
  fi
}

# Wait until the picker screen's own text is visible (up to ~60s).
wait_for_app() {
  local i=0
  while [ $i -lt 12 ]; do
    dismiss_anr || true
    dismiss_permission
    grab_dump
    if grep -q "Select Video from Gallery" /tmp/dump.xml 2>/dev/null && ! grep -q "isn't responding" /tmp/dump.xml 2>/dev/null; then
      log "APP READY after ${i}x5s"
      return 0
    fi
    sleep 5
    i=$((i + 1))
  done
  log "APP NOT READY after 60s — continuing anyway, screenshots will show why"
  return 1
}

# Tap the first on-screen element whose text or content-desc equals
# (or starts with) the given label. Logs HIT/MISS.
tap_text() {
  local label="$1"
  grab_dump
  local coords
  coords=$(python3 - "$label" <<'PYEOF'
import re, sys
label = sys.argv[1]
try:
    xml = open('/tmp/dump.xml', encoding='utf-8', errors='ignore').read()
except Exception:
    sys.exit(1)
for m in re.finditer(r'<node[^>]*>', xml):
    tag = m.group(0)
    t = re.search(r'text="([^"]*)"', tag)
    d = re.search(r'content-desc="([^"]*)"', tag)
    name = (t.group(1) if t else '') or (d.group(1) if d else '')
    if name == label or name.startswith(label):
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if b:
            x = (int(b.group(1)) + int(b.group(3))) // 2
            y = (int(b.group(2)) + int(b.group(4))) // 2
            print(f"{x} {y}")
            sys.exit(0)
sys.exit(1)
PYEOF
  )
  if [ -n "$coords" ]; then
    adb shell input tap $coords
    log "TAP_TEXT '$label' -> $coords"
    sleep 2
    return 0
  fi
  log "MISS tap_text '$label'"
  return 1
}

screen_w() { adb shell wm size | grep -oE '[0-9]+x[0-9]+' | head -1 | cut -dx -f1; }
screen_h() { adb shell wm size | grep -oE '[0-9]+x[0-9]+' | head -1 | cut -dx -f2; }

tap_frac() {
  local w h
  w=$(screen_w); h=$(screen_h)
  local x=$(( w * $1 / 1000 )) y=$(( h * $2 / 1000 ))
  adb shell input tap $x $y
  log "TAP_FRAC $1,$2 -> $x,$y (screen ${w}x${h})"
  sleep 2
}

back() { adb shell input keyevent 4; sleep 2; }

# ---------------------------------------------------------------- walk
adb install -r "$APK" 2>&1 | tee -a "$LOG"

# Budget-phone screen: force a small 720x1280 frame at density 320 for
# the whole walk (the emulator itself is also capped at 2048 MB RAM
# via the workflow's emulator-options).
adb shell wm size 720x1280
adb shell wm density 320

# Best-effort test clip for the bonus editor attempt (see header).
VIDEO_PUSHED=0
if command -v ffmpeg >/dev/null 2>&1; then
  if ffmpeg -y -v error -f lavfi -i testsrc=duration=8:size=720x1280:rate=30 \
       -f lavfi -i sine=frequency=440:duration=8 \
       -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest /tmp/claristatus_test.mp4; then
    adb push /tmp/claristatus_test.mp4 /sdcard/Movies/claristatus_test.mp4 >/dev/null 2>&1
    adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE \
      -d file:///sdcard/Movies/claristatus_test.mp4 >/dev/null 2>&1 || true
    sleep 3
    VIDEO_PUSHED=1
    log "Test clip generated and pushed (media scan requested)"
  else
    log "ffmpeg present but clip generation failed — bonus editor attempt skipped"
  fi
else
  log "ffmpeg not available on runner — bonus editor attempt skipped"
fi

# ---- Launch & picker screen ----
adb shell am start -n $PKG/com.claristatus.app.MainActivity
sleep 7
wait_for_app || true
dismiss_permission
shot 01_picker
dumpwin 01_picker

# ---- System photo picker (reachable without any media) ----
tap_text "Select Video from Gallery" || tap_frac 500 930
sleep 3
shot 02_photo_picker
dumpwin 02_photo_picker
back
sleep 2
shot 03_picker_after_back

# ---- Bonus: try to actually pick the generated clip ----
EDITOR_REACHED=0
if [ "$VIDEO_PUSHED" = "1" ]; then
  tap_text "Select Video from Gallery" || tap_frac 500 930
  sleep 3
  # First grid cell of the photo picker (top-left media item).
  tap_frac 180 300
  sleep 4
  grab_dump
  if grep -q "Trim Video" /tmp/dump.xml 2>/dev/null || grep -q "Split Time" /tmp/dump.xml 2>/dev/null; then
    EDITOR_REACHED=1
    log "BONUS: editor card reached with generated clip"
    shot 04_editor_card
    dumpwin 04_editor_card
    if tap_text "Trim Video"; then
      sleep 3
      shot 05_trim_dialog
      dumpwin 05_trim_dialog
      tap_text "Done" || back
      sleep 2
    else
      log "BONUS: Trim Video control not tappable from editor"
    fi
    tap_text "720p" || true
    sleep 2
    shot 06_editor_after_quality_tap
    back   # BackHandler with a video selected resets to the picker
    sleep 2
  else
    log "BONUS: editor NOT reached — generated clip not pickable in the photo picker (likely media scan); editor/trim/companion screens remain unwalked"
    back || true
    sleep 1
  fi
fi
log "EDITOR_REACHED=$EDITOR_REACHED"

# ---- Picker in landscape (overflow check) ----
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
shot 07_picker_landscape
dumpwin 07_picker_landscape
adb shell settings put system user_rotation 0
adb shell settings put system accelerometer_rotation 1
sleep 3

# ---- Picker at font_scale 1.3 (budget-phone accessibility) ----
adb shell settings put system font_scale 1.3
adb shell am force-stop $PKG
sleep 1
adb shell am start -n $PKG/com.claristatus.app.MainActivity
sleep 6
wait_for_app || true
shot 08_picker_font130
adb shell settings put system font_scale 1.0

log "WALK DONE"
ls -la emulator_screenshots/ | tee -a "$LOG"
