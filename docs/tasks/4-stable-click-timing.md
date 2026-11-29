

## Retained obligation, 2026-11-29

Antti performs the six-run timing check during the next phone test. Response: the original task thread when recorded below; otherwise main implementation thread b5067e78-d6a8-4846-9410-9e603e7c75d1.

# Stable click timing

## Problem

Leaked clicks appeared at a different offset from the marked beat on each run.
Erasing the recording between runs did not prevent the variation.

## Requirements

- Keep the offset between leaked clicks and the marked beat stable between runs,
  including when the user erases the recording between runs.
- Do extensive online research into audio timing accuracy in Android apps.

See the [audio architecture](../architecture.md) for timestamp alignment and
calibration details. The Zenfone 8 task (retired task 3) records
a separate negative alignment fault and calibration persistence requirements.

## Android timing research, 2026-09-21

This task is tracked as [issue 4](../../TASKS.md).

- [AudioTimestamp](https://developer.android.com/reference/android/media/AudioTimestamp)
  places output timestamps on TIMEBASE_MONOTONIC. Input can use the same clock.
  Use that clock for both streams. Stream frame positions are not session frames.
- [AudioRecord.getTimestamp](https://developer.android.com/reference/android/media/AudioRecord#getTimestamp(android.media.AudioTimestamp,%20int))
  reports capture at the earliest available pipeline point. Starting after a stop
  resets its frame counter. Obtain new alignment for every recording run.
- [AudioTrack.getTimestamp](https://developer.android.com/reference/android/media/AudioTrack#getTimestamp(android.media.AudioTimestamp))
  can be unavailable at startup or after a route change. Android recommends
  polling until frame positions advance, then polling much less often. Syncop
  now requires two output reports with advancing positions and times. This does
  not prove sub-millisecond accuracy. Short-term timestamp differences are not
  a useful basis for continuous correction.
- [Oboe FullDuplexStream](https://github.com/google/oboe/blob/main/include/oboe/FullDuplexStream.h)
  and its [LiveEffect example](https://github.com/google/oboe/blob/main/samples/LiveEffect/README.md)
  handle input startup with drain, cushion, and discard phases. Input and output
  do not start together. This supports explicit startup handling, but its callback
  counts are not timing constants for Syncop's AudioRecord/AudioTrack threads.
- [Android NDK audio latency](https://developer.android.com/ndk/guides/audio/audio-latency)
  describes independent audio clocks and clock drift. Nominal 48 kHz frame
  conversion is an approximation. One startup alignment corrects a fixed offset;
  it does not correct drift during long recordings. This task does not add
  resampling or a clock servo.
- [UNPROCESSED](https://developer.android.com/reference/android/media/MediaRecorder.AudioSource#UNPROCESSED)
  requests raw input only when supported; otherwise it behaves like DEFAULT.
  Keep the source, but verify effects and routing on each test device. A stored
  estimate is only useful for the route and acoustic setup where it was measured.
- [AOSP latency measurement](https://source.android.com/docs/core/audio/latency/measure)
  uses output-to-input loopback to measure combined latency. A timestamp does not
  measure the complete speaker-to-microphone path. Verify Syncop's residual with
  raw PCM and click frames. No cited API promises the historical Zenfone result
  of 0.0 to 0.4 ms on every device.

## Implementation decisions

For physical residual L and actual total applied correction T, the recorded
bleed lag is L - T. The new auto estimate is T + lag, which gives L. Do not
subtract the manual offset again. With manual offset M, calibrated bleed should
be near -M when the total correction is not clamped. The correction is fixed
at start; new estimates apply to the next run.

Keep the last valid estimate through runs with fewer than three detections,
Erase, and restart. Reset only each run's measurements and pending windows.
Use session frames for onset detection and bleed masks on resumed recordings.

The startup fallback remains 24,000 captured frames. This is 500 ms of audio,
not a wall-clock timeout for a blocked read. If timestamps are unavailable,
record with the saved correction but do not replace the device residual estimate
with a value that also contains an unknown startup offset.

Calibration requires a complete window starting exactly 20 ms before its click.
Discard late windows. Require at least 274 ms between that click and both
neighbors. This includes the 270 ms search window and the 4 ms burst. Within
that lag range, a previous burst cannot extend into the next window. Reject
peaks at the right edge of the search window because a truncated burst can
report a false early lag. At denser settings, keep the last valid estimate.
Calibrate at the
default quarter-note setting and 120 BPM first. A wider ambiguity solver or
route-specific calibration database is outside this change.

## Verification, 2026-09-21

- `gradle --no-daemon testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`
  passed in the repository Nix shell. All 43 JVM tests passed. Lint reported
  zero errors and 24 warnings. Both application APKs and the instrumentation
  APK built.
- Synthetic PCM tests cover repeated calibration, manual offsets of 0, +10,
  -10, and -50 ms, clamped correction, resumed frame origins, partial and late
  windows, dense clicks, and timestamp fallback. File tests cover queued saves
  after Erase, snapshots, and out-of-order save completion.
- The Android lifecycle test uses isolated preferences and files with synthetic
  calibration results. Its APK compiles, but execution needs an Android target.
  `gradle --no-daemon connectedDebugAndroidTest` failed with
  `DeviceException: No connected devices!`. A disposable emulator setup was attempted
  and stopped to protect the host's limited free disk space. No personal app or
  recording was changed. Physical offset measurements remain outstanding.
- The tracker checker and an exact comparison with main confirm that only the
  unchanged issue [4] bullet moved to In Progress. `git diff --check` passed.

The six-run physical test in `docs/device-testing.md` is still required before
claiming the device accuracy target. Historical Zenfone measurements do not
validate this build. At the review step, issue [4] remained In Progress.

## AI review, 2026-09-21

Review found two calibration boundary faults. At 222 BPM, the tail of a
previous late click could enter the next search window. A click at 249 ms
could also be cut off and reported at 246 ms. Both regression tests failed
before repair. The spacing guard now includes the full 4 ms burst, and the
calibration rejects peaks at the right edge of the window. A separate test
confirms that a complete click at 245 ms still calibrates.

All 46 JVM tests pass after repair. The full check command above also passed,
including lint, both application builds, and instrumentation compilation.
The tracker review counted all 15 issue bullets and confirmed that each occurs
exactly once. Removing only the [4] bullet leaves text identical to main, including every other issue's heading,
text, and line wrapping. The review run of `connectedDebugAndroidTest` again
failed with `DeviceException: No connected devices!`. Physical timing accuracy
is still unverified.

## Merge, 2026-09-21

The reviewed implementation was merged into main. Issue [4] moved to Completed
under the repository merge rules. This status records implementation completion;
it does not confirm physical timing accuracy. The Android lifecycle test and
the six-run phone check remain blocked by the lack of a connected Android target.
No APK was installed on a device or published as a signed release.

Retired task sources (3): `git show 76829f96fd1d5500a59afc1e9a18c63d54d79d59:TASKS.md`.
