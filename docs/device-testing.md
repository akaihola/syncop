# Device testing

This document tells you how to test timing on a real phone and what we
learned on 2026-09-08 from the ASUS Zenfone 8. Read [architecture.md] first.

## Connect the phone

- The 2026-09-08 Zenfone investigation used Wireless debugging because USB
  data did not connect. See the [test device record] for the observations.
  Enable Wireless debugging in Developer options, then:

  ```
  adb pair <ip>:<pair-port>
  adb connect <ip>:<port>
  ```

  The port changes each time Wireless debugging is switched on.
- If a sandbox cannot reach the connected `adb` server, use an authorized
  environment that can. The recorded Zenfone tests used `adb` outside the
  sandbox.
- When `adb devices` lists a stale `offline` entry as well, set
  `ANDROID_SERIAL` to the live one.

## Drive the app without touching it

`adb shell input tap X Y` presses buttons. Get the coordinates from
`adb shell uiautomator dump /sdcard/ui.xml` and read the `bounds` of the
element whose `content-desc` is `Record`, `Settings`, `Erase` and so on.
The dialog buttons use text labels, such as `Erase` and `Done`.
Historical coordinates on the Zenfone 8 (1080 x 2400): Record (556, 2130), Settings
(147, 2125), Erase (933, 2125), Erase dialog confirm (833, 1358), Settings
Done (834, 1578).
Read the current bounds before each test; these coordinates are not a current
UI check.

Do not use the Export WAV share sheet from `adb` taps. The targets are the
user's cloud accounts, and one test uploaded a recording to the user's
Dropbox by mistake. Pull the raw data instead, as shown below.

## Pull the raw recording

Only a debug build allows this. Debug and release builds use the same package
name but different signing keys. A debug APK cannot update the signed release
in place.

**Warning:** `adb uninstall fi.kaihola.syncop` deletes the saved session,
settings and device calibration estimate. Export any recording that you need
before you uninstall. Use a disposable test installation. Ask the owner before
you remove a release build or its data. If a debug build with the same signing
key is already installed, use `adb install -r` to keep its data instead of
uninstalling it.

```
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle assembleDebug'
adb uninstall fi.kaihola.syncop
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant fi.kaihola.syncop android.permission.RECORD_AUDIO
```

After recording stops, wait for "Recording saved" on the screen. If the app
shows an error, keep the recording and report the error. Do not Erase, start
another recording or stop the app process while you copy files.

The manifest selects one complete audio and metadata pair. Copy the manifest
first, then copy the two files it names. The following commands run in Bash
on the computer connected to the disposable debug installation:

```bash
adb exec-out run-as fi.kaihola.syncop cat files/session-manifest.json > run1-manifest.json
generation=$(python3 -c 'import json,re; g=json.load(open("run1-manifest.json"))["current"]; assert re.fullmatch(r"session-[0-9a-f-]{36}",g); print(g)') || exit 1
adb exec-out run-as fi.kaihola.syncop cat "files/$generation.pcm" > run1.pcm
adb exec-out run-as fi.kaihola.syncop cat "files/$generation.json" > run1.json
python3 - <<'CHECK'
import json
from pathlib import Path
meta = json.loads(Path("run1.json").read_text())
frames = meta["frames"]
assert Path("run1.pcm").stat().st_size == frames * 2
assert meta.get("sampleRate", 48000) == 48000
assert meta.get("channels", 1) == 1 and meta.get("bitsPerSample", 16) == 16
clicks = meta["clicks"]
assert all(0 <= f < frames for f in clicks)
assert all(a < b for a, b in zip(clicks, clicks[1:]))
assert all(0 <= frame < frames for frame, deviation in meta["onsets"])
print("Complete PCM16 mono 48 kHz pair; click and attack frames are in range")
CHECK
```

If a command fails, do not use the copy as timing evidence. Copy again after
a successful save. An empty manifest means that Erase was published. Before
the first new-format save, an old installation can still have only the
legacy `session.pcm` and `session.json` files. Keep those files if needed;
make a new recording in the disposable installation to test the new format.

`run1.pcm` is the aligned input (16-bit mono, 48 kHz). `run1.json` holds the
click frames. Measure where the click bleed sits relative to each click with
[tools/bleed_offsets.py]:

```sh
uv run --with numpy --with scipy tools/bleed_offsets.py run1.pcm run1.json
```

Use the settings and targets in the [repeat-run check]. A value that is
constant within a run but different between runs can indicate a startup
alignment problem. It is not proof without checking the applied correction.

## Check the audio path

`adb shell dumpsys media.audio_flinger` while the app records shows:

- The output thread the click track uses, its `Timestamp stats` and the
  `Start latency ms` of the HAL stream.
- The `FastMixer` block. `underruns` for the click track means the output
  thread of the app did not keep up.
- The `Input thread` block: `Audio source: 9 (AUDIO_SOURCE_UNPROCESSED)`
  confirms the requested source was honoured, and its `Timestamp stats` show
  the input timestamp jitter.

`adb shell dumpsys media.audio_policy` lists the mix ports and their flags.
`/vendor/etc/audio_effects.xml` shows which audio sources get vendor
pre-processing.

## Results per device

| Device | Residual after alignment | Notes |
| --- | --- | --- |
| Fairphone 4 (Android 13) | 7 to 11 ms | Works without special care |
| ASUS Zenfone 8 (Android 13) | 30 ms | Warm output starts about 85 ms before the microphone |

Zenfone 8 facts from the 2026-09-08 investigation:

- Input: `UNPROCESSED` honoured, no effects, HAL buffer 20 ms, timestamp
  jitter under 1 ms, no overruns.
- Output: FAST primary path, 4 ms mix period, track latency 117 to 139 ms,
  HAL start latency 107 to 332 ms after standby. The output goes to standby
  3 s after a recording stops.
- Both timestamps are accurate. The bug was in the app: see the alignment
  notes in [architecture.md].

## Lessons

- Check whether the app really applied a change. Settings keeps the last
  valid estimate until a run produces at least three accepted bleeds. Erase
  does not reset it. Measure the PCM; the displayed number alone does not
  show that the latest run calibrated. See [latency calibration].
- Simulations of one theory (for example claps polluting the calibration)
  are not evidence. The raw recording settled the question in minutes.
- Check the build log for `BUILD FAILED` before installing. A failed build
  leaves the old APK in place and `adb install` reports success.

## Repeat-run check for issue 4

Use a disposable test installation. Do not uninstall a user's release build or
erase personal recordings for this check. Keep route, volume, phone position,
and room conditions fixed. Use quarter-note clicks at 120 BPM and manual offset
zero. First record enough clicks to obtain a calibration estimate.

1. Record and stop at least six times. Include quick restarts and pauses longer
   than three seconds, so the output can enter standby.
2. Test both append and Erase between runs. Include short runs with one or two
   detected clicks, then make another full run. The estimate must not disappear.
3. Restart the app, record again, and compare the raw PCM offsets with the
   saved click positions. Confirm that Erase did not restore old session data.
4. Use [tools/bleed_offsets.py] at this click spacing. Record the median offset
   and within-run spread separately for each run. On the documented Zenfone
   setup, target near zero and at most 0.5 ms between run medians after calibration.
   This target is not an Android timing guarantee.
5. Repeat with a small manual offset. A positive 10 ms offset should move the
   bleed to about -10 ms without changing the auto estimate by 10 ms per run.

The script searches from 150 ms before to 250 ms after each click. It always
selects a maximum and has no silence or confidence check. At dense settings it
can select a neighboring click. Its output alone is not proof of detected
bleed or correct lag assignment. Use the [synthetic window tests] for dense
clicks. Record any changed route or audio processing with the result. An
emulator cannot verify speaker-to-microphone timing on a phone. See the
[test coverage] for the scope of the automated tests.

[architecture.md]: architecture.md
[tools/bleed_offsets.py]: ../tools/bleed_offsets.py
[test device record]: agent-memory/zenfone8-test-device.md
[repeat-run check]: #repeat-run-check-for-issue-4
[latency calibration]: architecture.md#latency-calibration
[synthetic window tests]: ../app/src/test/java/fi/kaihola/syncop/audio/RecordingCalibrationTest.kt
[test coverage]: development.md#tests
