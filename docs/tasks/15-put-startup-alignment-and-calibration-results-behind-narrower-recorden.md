Source: new findings N1 and N2 in the "Status, 2026-10-19" section of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md).

## Problem

Startup alignment is in four parts in three files:

- `alignmentSkipFrames` in `audio/Calibration.kt`,
- `StartupAlignment` and `initialInputSkip` in `audio/StartupAlignment.kt`,
- `AlignedInput` and the held-chunk replay in `RecordEngine.inputLoop`
  (`audio/RecordEngine.kt:122-140`).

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

- `RecordEngine.inputLoop` keeps no alignment state of its own.
- A JVM test covers held chunks that are replayed after the first valid
  timestamp, and the 500 ms fallback.
- All existing cases of `RecordEngineTest`, `StartupAlignmentTest` and
  `RecordingCalibrationTest` pass, moved or unchanged.
- Saved data and timing results do not change.
