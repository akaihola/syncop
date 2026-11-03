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

## Implementation, November 3

SynCop maintainers now use one input aligner instead of keeping the held
chunks, frame count, alignment flag and shift in step in the engine.
The aligner copies held input, waits for advancing timestamps, reports one
alignment result, and replays input on the session time line. It keeps the
500 ms captured-input fallback and the short stopped-run fallback.
Calibration receives the alignment result once per run. The ViewModel receives
the estimate directly. The separate bleed frame still controls attack masking.
The sample shift, attack origin and saved-data format stay the same.

This work runs in the protected main thread
[Startup alignment and calibration interfaces]. No supporting threads were
created. The thread stays open for Antti's acceptance.

The regression cases exercise replay after the first usable timestamp,
copied input buffers, the exact 500 ms limit, short stopped runs, fixed
fallback calibration and direct estimates. Existing signed-shift, resumed
input, click-window and calibration convergence cases are retained.

[Startup alignment and calibration interfaces]: t3-thread://v1/0b1c63fe-20f6-4280-ba83-37c7d18de5d0

## Checks before merge

The agent ran the relevant audio and ViewModel tests on agent@tinni.
The first run passed 51 of 52 tests. The new engine callback test had a
fake output clock with no queued speaker audio. After the test modeled
queued output before capture, all 52 tests passed. This was a test setup
correction; no production change was needed.

The same engine callback test ran against old commit
`deb89dcfbd8e8194c504f797962cd869072aabcf` in a temporary source copy.
It failed with `Callback returned a bleed frame: 24966`. The new callback
returns a `Float` estimate near 30 ms. This is an expected regression
failure, not a passing baseline check. The baseline harness checked the
JUnit failure message and returned exit code 0 only for that failure.
The temporary source copy was removed after the check.

The disk check reported 26 GiB free before the first build and 22 GiB
before the full build, above the required 10 GiB. No phone was used, and
no APK was installed, published or released.

<details>
<summary>Memory reports before merge</summary>

Each command ran alone under a process-group timeout of 2400 seconds.
The guard checked available memory and swap every two seconds. All
measurements below are MiB. Each report gives command output status,
not a test verdict.

- **relevant:** started at once; wait 0.0 s; admission 56139; final 56697; starting swap 412; swap growth 0 (peak 0); elapsed 130.0 s; exit 1.

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.audio.RecordEngineTest --tests fi.kaihola.syncop.audio.StartupAlignmentTest --tests fi.kaihola.syncop.audio.RecordingCalibrationTest --tests fi.kaihola.syncop.audio.CalibrationTest --tests fi.kaihola.syncop.audio.AudioLifecycleTest --tests fi.kaihola.syncop.SyncopViewModelTest'
```

- **relevant-fixed:** started at once; wait 0.0 s; admission 56204; final 56120; starting swap 412; swap growth 0 (peak 0); elapsed 24.0 s; exit 0.

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.audio.RecordEngineTest --tests fi.kaihola.syncop.audio.StartupAlignmentTest --tests fi.kaihola.syncop.audio.RecordingCalibrationTest --tests fi.kaihola.syncop.audio.CalibrationTest --tests fi.kaihola.syncop.audio.AudioLifecycleTest --tests fi.kaihola.syncop.SyncopViewModelTest'
```

- **baseline:** started at once; wait 0.0 s; admission 56226; final 54241; starting swap 412; swap growth 2 (peak 2); elapsed 38.0 s; exit 0.

```bash
python3 /home/agent/.local/state/kandev-pacer/t3/evidence/syncop-15/baseline.py
```

</details>

The final full command before merge passed: 101 JVM tests, no failed or
skipped cases; Android lint; debug APK; unsigned release APK; and debug
instrumentation-test APK. The APK build does not run device tests.
The agent reviewed the production diff: timestamp arithmetic and signed
shift code moved without arithmetic changes; the detector reset and
mask end frame are unchanged; storage and session model files are unchanged.
All existing test cases remain, including four timestamp arithmetic cases
moved from CalibrationTest to the aligner tests.

<details>
<summary>Full build memory report before merge</summary>

- **Full build:** started at once; wait 0.0 s; admission 53876 MiB; final 56743 MiB; starting swap 414 MiB; swap growth 0 MiB (peak 0 MiB); elapsed 86.0 s; exit 0.

```bash
test $(df -B1 --output=avail . | tail -1) -ge 10737418240 && NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

</details>
