SynCop maintainers currently have to keep several startup-alignment states
in step. Put that state behind one interface and deliver calibration estimates
directly, while preserving recorded samples, timing and saved data.

Tracker: [the SynCop tracker](../../TASKS.md).

Source: new findings N1 and N2 in the "Status, 2026-10-19" section of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md).

## Problem

Startup alignment is in four parts in three files:

- `alignmentSkipFrames` in [Calibration](../../app/src/main/java/fi/kaihola/syncop/audio/Calibration.kt),
- `StartupAlignment` and `initialInputSkip` in [StartupAlignment](../../app/src/main/java/fi/kaihola/syncop/audio/StartupAlignment.kt),
- `AlignedInput` and the held-chunk replay in [RecordEngine.runLoop](../../app/src/main/java/fi/kaihola/syncop/audio/RecordEngine.kt).

The caller must keep the held list, the held frame count, the
`timestampAligned` flag and the `AlignedInput` in step. No test covers the
held-chunk replay.

A calibration result takes three steps. `RecordEngine` calls
`onBleed(frame)`. The ViewModel ignores the frame and reads
`recorder.calibrationMs` through `recorderCalibration()`.
`RecordingCalibration.feed` takes an `aligned` flag with each chunk, but the
alignment is fixed for the run.

## What to do

- Make one input aligner. It takes raw chunks and timestamp pairs. It gives
  chunks on the session time line and an "aligned" result. Move
  `alignmentSkipFrames` into it.
- Give the alignment result to `RecordingCalibration` one time per run.
- Replace `onBleed(frame)` with a callback that carries the new estimate.
  Remove `recorderCalibration()`.
- Keep the behaviour the same. Move the existing tests to the new interface.

## Acceptance criteria

- `RecordEngine.runLoop` keeps no alignment state of its own.
- A JVM test covers held chunks that are replayed after the first valid
  timestamp, and the 500 ms fallback.
- All existing cases of `RecordEngineTest`, `StartupAlignmentTest` and
  `RecordingCalibrationTest` pass, moved or unchanged.
- Saved data and timing results do not change.

## Readiness, November 3

Steward confirmed on current main that the held chunks, held-frame count,
startup shift and alignment flag remain split, and the ViewModel still reads
the calibration estimate after an indirect callback. The recording-lifecycle
repair has merged. Preserve that repair, short stopped-run fallback, signed
padding/trimming, onset frame origin and the bleed frame used for masking.
The estimate callback must not remove the separate frame needed by masking.
No worker or launch record already owns this issue.

## Local verification and delivery

Use the repository Nix shell on agent@tinni and at most two Gradle workers.
On November 2, Steward ran the JVM tests, lint and all three APK builds in
this shell; this is dated environment evidence, not proof of this change.
Check that at least 10 GiB of disk space is available before building.

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

Record the changed behaviour with a regression that fails on the old code.
Run the existing relevant tests and the full command above. Preserve existing
cases when moving tests. If a required check also fails on unchanged main,
record that baseline separately; do not count it as a passing item check.

Keep the change local. Do not push, publish an APK, install on a phone or
run a release. Phone audio checks in other tasks remain with their owners.
Complete this task unchecked after merge and record fresh evidence using the
worker completion procedure. Leave its protected main thread for Antti's
settlement. Put the short outcome and checks in the handoff and details here.
