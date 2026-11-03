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

## Local delivery, November 3

SynCop maintainers now have one owner for startup input alignment and a
direct callback for calibration estimates. The recording engine no longer
keeps a held list, held-frame count, alignment flag or signed-shift helper.
Bleed frames still reach the attack mask separately from the estimates.
The fallback, recorded sample order, resume origin and timing arithmetic
stay the same.

The change is merged into local main. Nothing was pushed or installed.
Antti is the next actor: review this record and the receipt, then settle the
protected main thread to accept the task. No supporting threads were used.
No operational action remains. The acceptance checkbox stays unchecked.

Main gained the separate recording-grid history change before this delivery.
The agent rebased this task on that commit and tested the combined result.
The scope comparison uses that base, so the grid-history model and storage
changes are not attributed to this task.

- **Base:** `871ee7e6fadba3df928c814f570c330b767d1c58`.
- **Delivery and tested merge:** `2af773ea542ac65456fe11a475bcfaf8fd94a007`.
- **Clean check location:** the [retained task worktree], detached at the tested
  merge. The feature branch is retained at the same commit.
- **Full command:** 136 JVM tests passed, with no failures, errors or skipped
  tests. Lint and debug, unsigned release and debug instrumentation APK builds
  passed. Lint reported 21 warnings, from dependency-version checks and existing
  app configuration; no lint error occurred.
- **Relevant command:** all 53 audio and ViewModel tests passed, with no failures, errors or skipped cases.
- **Limits:** no real-device audio check ran. Phone checks remain with their
  existing owners. The built instrumentation APK was not run on a device.

There is no committed lockfile in this repository. The receipt records SHA-256
values for the [Gradle version catalog], [app build file] and [Nix shell file].
The old-code regression also records its external harness file by SHA-256.
The build uses no editable local package checkout. The Nix channel and Gradle
versions remain subject to the separate build-environment task.

The native delivering identity was verified before recording:

```text
thread_id: 0b1c63fe-20f6-4280-ba83-37c7d18de5d0
run_id: run:thread:0b1c63fe-20f6-4280-ba83-37c7d18de5d0:ordinal:1
```

All four checks are recorded as passing in the [delivery receipt].
The old-code regression again failed for the intended reason: the old
callback returned bleed frame 24966. Its harness verified this exact failure.
The scope check confirmed that this delivery changes no session model or
storage source, leaves no alignment state in the recording loop and removes
the ViewModel's indirect calibration read. It also checked the delivery diff
for whitespace errors. The scope uses literal base and delivery hashes;
it excludes the later tracker, task-record and receipt commit.

The full command's terminal result at the tested merge was:

```text
BUILD SUCCESSFUL in 1m 12s
121 actionable tasks: 24 executed, 97 up-to-date
```

This confirms the build tasks finished. The JUnit XML reports separately
show 136 tests, zero failures, zero errors and zero skipped tests.
This evidence does not measure real speaker-to-microphone timing.

<details>
<summary>Recorded commands and memory reports</summary>

The following record calls ran from the clean checkout at the tested merge.
The guard used the same limits as before merge. Memory readings are MiB.
Full command output and resource reports are retained in the [check logs].
No command needed the memory fallback or stopped for memory or swap use.

- **full-build:** started at once; wait 0.0 s; admission 56348; final 55142; starting swap 414; swap growth 0 (peak 0); elapsed 74.0 s; exit 0. The check result is pass.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/77d7376064b76d80cb60999aa556e7947fe56b6b860097a1d7404cf1593675e6.evidence.json 'syncop [15]' full-build
```

Acceptance command:

```bash
test $(df -B1 --output=avail . | tail -1) -ge 10737418240 && NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

- **relevant-tests:** started at once; wait 0.0 s; admission 54839; final 53752; starting swap 414; swap growth 0 (peak 0); elapsed 18.0 s; exit 0. The check result is pass.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/77d7376064b76d80cb60999aa556e7947fe56b6b860097a1d7404cf1593675e6.evidence.json 'syncop [15]' relevant-tests
```

Acceptance command:

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.audio.RecordEngineTest --tests fi.kaihola.syncop.audio.StartupAlignmentTest --tests fi.kaihola.syncop.audio.RecordingCalibrationTest --tests fi.kaihola.syncop.audio.CalibrationTest --tests fi.kaihola.syncop.audio.AudioLifecycleTest --tests fi.kaihola.syncop.SyncopViewModelTest'
```

- **old-code-regression:** started at once; wait 0.0 s; admission 53869; final 56642; starting swap 414; swap growth 0 (peak 0); elapsed 32.0 s; exit 0. The check result is pass.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/77d7376064b76d80cb60999aa556e7947fe56b6b860097a1d7404cf1593675e6.evidence.json 'syncop [15]' old-code-regression
```

Acceptance command:

```bash
python3 /home/agent/.local/state/kandev-pacer/t3/evidence/syncop-15/baseline.py
```

- **interface-and-data-scope:** started at once; wait 0.0 s; admission 56691; final 56592; starting swap 414; swap growth 0 (peak 0); elapsed 2.0 s; exit 0. The check result is pass.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/77d7376064b76d80cb60999aa556e7947fe56b6b860097a1d7404cf1593675e6.evidence.json 'syncop [15]' interface-and-data-scope
```

Acceptance command:

```bash
git diff --check 871ee7e6fadba3df928c814f570c330b767d1c58 2af773ea542ac65456fe11a475bcfaf8fd94a007 && git diff --exit-code 871ee7e6fadba3df928c814f570c330b767d1c58 2af773ea542ac65456fe11a475bcfaf8fd94a007 -- app/src/main/java/fi/kaihola/syncop/model app/src/main/java/fi/kaihola/syncop/SessionStore.kt && ! rg -n 'timestampAligned|heldFrames|AlignedInput|initialInputSkip|alignmentSkipFrames|val held' app/src/main/java/fi/kaihola/syncop/audio/RecordEngine.kt && ! rg -n 'recorderCalibration|calibrationMs|onBleed' app/src/main/java/fi/kaihola/syncop/SyncopViewModel.kt
```

</details>

[delivery receipt]: 15-put-startup-alignment-and-calibration-results-behind-narrower-recorden.evidence.json
[retained task worktree]: http://tinni/.t3/worktrees/syncop/pacer-15-put-startup-alignment-and-calibration-results-behind-narrower-re-0b1c63fe/?f
[Gradle version catalog]: ../../gradle/libs.versions.toml
[app build file]: ../../app/build.gradle.kts
[Nix shell file]: ../../shell.nix
[check logs]: http://tinni/.local/state/kandev-pacer/t3/evidence/syncop-15/?f
