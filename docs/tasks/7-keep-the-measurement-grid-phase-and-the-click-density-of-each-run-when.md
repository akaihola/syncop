---
depends-on: [6]
---

SynCop users can get misleading clap scores when they choose a coarse grid or
change click density between recording runs. Keep each run's timing context
so changing the measurement grid preserves the intended musical positions.

Tracker: [the SynCop tracker](../../TASKS.md).

Source: finding F3 and step 3 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md).
Its "Status, 2026-10-19" section rates both as still open.

## Problem

`Session.deviationMs(frame, grid, clickDensity)` ([Session scoring](../../app/src/main/java/fi/kaihola/syncop/model/Session.kt))
uses the nearest click as a grid line. It uses the gap to the next click as the
period. For a grid that is coarser than the clicks, every click becomes a grid
line:

- Three quarter-note clicks all score 0 ms on the 1/2 grid.
- On the 1/1 grid, every click scores as exact.

`SessionStore.Meta` stores one tempo and one density. The user can change the
density between runs. A later grid change then scores all old attacks with the
new density. The same attack can score 0 ms or -250 ms.

## What to do

- Define the phase of the 1/1 and 1/2 grids from the first quarter beat of
  each run. Keep one phase for the full run.
- Save a small record for each run: start frame, end frame, click density and
  first click frame. Keep the emitted click frames for playback.
- Score each attack inside its own run. Do not use the pause between two runs
  as a beat period.
- Give legacy sessions without run records a documented legacy scoring mode.
  Do not invent run boundaries.
- Update [the architecture guide](../architecture.md): the "Beat scoring" row and time model point 5.

## Acceptance criteria

- Parameterized JVM tests cover all five densities and all six grids at
  120 BPM. They include the first and the last click of a run.
- Three consecutive quarter-note clicks do not all score 0 ms on the 1/2 grid.
- A 1/8-density run is appended after a 1/4-density run. A grid change scores
  each attack with the density of its own run.
- Save and load keep the run records and the scores.
- Legacy files load and score in the documented legacy mode.

## Readiness, November 3

The persistence prerequisite is completed and accepted. Steward confirmed on
current main that scoring still anchors a coarse grid to each nearby click,
and rescoring still uses the current density for all saved attacks. No worker
or launch record already owns this issue. Implement the existing criteria,
including honest legacy scoring; do not infer missing run boundaries or
rewrite old recordings as if their timing history were known.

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

SynCop users can change the measurement grid without losing the musical
positions of new recording runs. Each run now keeps its click density and
first-click origin. Coarse grids use that origin for the full run. A later
run cannot supply the beat period of an earlier run.

The recording worker stores each run's start and exclusive end frame,
density and first captured click. It removes an empty run after a failed
start. It removes clicks outside captured audio. Stop recalculates the attack
scores after all captured clicks are known. Playback still uses the emitted
click list.

Scoring converts click indices to musical positions. It places the two
adjacent grid lines with the local click intervals and selects the nearer
line in frames. This keeps phase across tempo changes. It extends the first
or last interval only within the same run. Fewer than two captured clicks
give a null score because there is no measured period.

Save and load retain run records. Load checks run ranges, order and the first
click against the saved click list before it changes the session. Audio with
no run history keeps the legacy calculation and saved density. A new run does
not add clicks to the legacy calculation. Saving that mixed session retains
the separate legacy density. No old run boundaries are inferred.

The architecture guide describes the new scoring and the legacy limits.
No phone test, installation, publication or release is part of this task.

### Regression evidence

The new parameterized JVM test covers five densities and six grids at 120
BPM. Each case checks all nine clicks, including the first and last, and
attacks 120 frames before and after each click. Separate tests check resumed
density changes, a different gap at the run boundary, tempo changes, missing
periods, save/load and legacy audio after append and resave. The existing
audio lifecycle test also checks the saved run boundaries and density after
each of three short recording runs.

To test the regression, I temporarily replaced only the public grid-scoring
function with its exact body from start commit `e914f8f`. The new run metadata
code stayed in place so the tests could compile. With that old scoring path,
11 of 30 parameterized cases failed, all three run-scoring cases failed, and
two of 11 storage cases failed. The old function was then removed and the
fixed function was restored. This is a test of the old scoring algorithm,
not a claim that unchanged main has those new test APIs.

The first targeted run had 50 tests and one failure in the new legacy JSON
fixture. The fixture used an array for a Kotlin Pair; the format requires
`{"first":36000,"second":250.0}`. I corrected the fixture. A second attempted
run still used the old compiled fixture and failed. These are test setup
errors, not failures on unchanged main.

### Thread ownership

Delivering and protected main thread:
[run timing and clap scoring][task-thread].
Native run: `run:thread:58ff8068-0921-46e9-9154-d0e910b505b0:ordinal:1`.
No child or supporting threads were created. Antti accepts this task by
settling the protected main thread after the work and checks are complete.
The acceptance checkbox must stay unchecked until that acceptance.

[task-thread]: t3-thread://v1/58ff8068-0921-46e9-9154-d0e910b505b0

### Checks before merge

The full required Gradle command passed: 130 JVM tests, no failures or skipped
tests, lint with zero errors, debug APK, unsigned optimized release APK and
Android test APK. Lint reported 21 warnings about dependency updates, backup
configuration and launcher resources. These files are outside this change.
Gradle also reported deprecated build features. No phone or audio hardware
result is claimed. The tracker uniqueness check and whitespace check passed.

Disk space before the first build was 26 GiB available. Before the full build
it was 22 GiB available.

### Memory reports before merge

The guard checked host memory every two seconds. It admitted one command at a
time, with a 40-minute command timeout and the required memory and swap stop
limits. All readings below are MiB. These reports contain no command output.

- **targeted:** `NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.model.RunScoringTest --tests fi.kaihola.syncop.model.RecordingRunTest --tests fi.kaihola.syncop.model.SessionTest --tests fi.kaihola.syncop.SessionStoreTest'`

  started at once; wait 0.0 s; admission 56728; final 54667; starting swap 412; swap growth 0; elapsed 132.0 s; exit 1.

- **targeted-fixed:** `NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.model.RunScoringTest --tests fi.kaihola.syncop.model.RecordingRunTest --tests fi.kaihola.syncop.model.SessionTest --tests fi.kaihola.syncop.SessionStoreTest --tests fi.kaihola.syncop.audio.AudioLifecycleTest'`

  started at once; wait 0.0 s; admission 56682; final 56588; starting swap 412; swap growth 0; elapsed 10.0 s; exit 1.

- **old-scoring:** `NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.model.RunScoringTest --tests fi.kaihola.syncop.model.RecordingRunTest --tests fi.kaihola.syncop.SessionStoreTest'`

  started at once; wait 0.0 s; admission 56690; final 56119; starting swap 412; swap growth 0; elapsed 28.0 s; exit 1.

- **full:** `NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'`

  started at once; wait 0.0 s; admission 56371; final 53641; starting swap 412; swap growth 2; elapsed 98.0 s; exit 0.

Logs and machine-readable memory reports: [local check records].

[local check records]: http://tinni/.local/state/kandev-pacer/t3/evidence/syncop-7-logs/?f

## Local delivery and recorded checks

The scoring change was merged into local main. SynCop now keeps the musical
origin and click density of each new run when it scores claps. Old audio keeps
the documented legacy calculation. No run boundaries were invented for old
audio. Antti's acceptance is the only owner step for this task.

Base before the scoring merge: `deb89dcfbd8e8194c504f797962cd869072aabcf`.
Delivery commit: `871ee7e6fadba3df928c814f570c330b767d1c58`.
The initial merged revision was that delivery commit.

The first recorded full command passed at the delivery commit. While that
check ran, the startup-alignment task merged commit
`2af773ea542ac65456fe11a475bcfaf8fd94a007`. I moved this task's clean, detached
checkout to that integrated revision and recorded the full command again.
It passed with 136 JVM tests, zero failures, zero errors and zero skipped
tests. Lint had zero errors and 21 warnings. The debug APK, unsigned optimized
release APK and Android test APK built. The scope check compares the literal
base and scoring delivery hashes; it excludes the other task's work and later
completion records.

The receipt declares SHA-256 dependencies for the version catalog, Nix shell,
Gradle build files, settings and properties. The repository has no dependency
lockfile or editable checkout dependency for this build. Nixpkgs remains
unpinned as stated in the development guide; this task does not change the
build environment.

The native T3 thread and active run identities were read from T3 before
recording. No child threads exist. The branch and worktree are kept. The
worktree used for the receipt is clean and detached; shared main stays on
main. No push, phone installation, APK publication or release was run.
Phone audio behavior remains outside this task's checks.

[Recorded check receipt][receipt].

### Memory reports for recording

- **record-full:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/4fe7c8f59dec5c0bc362d5181dcfc86cb30bd3d11c1e914898c46ed0e26769a3.evidence.json 'syncop [7]' jvm-lint-apks`

  started at once; wait 0.0 s; admission 55257; final 56348; starting swap 414; swap growth 0; elapsed 20.0 s; exit 0.

- **record-integrated:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/4fe7c8f59dec5c0bc362d5181dcfc86cb30bd3d11c1e914898c46ed0e26769a3.evidence.json 'syncop [7]' jvm-lint-apks`

  started at once; wait 0.0 s; admission 54567; final 55671; starting swap 414; swap growth 0; elapsed 90.0 s; exit 0.

- **record-scope:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/4fe7c8f59dec5c0bc362d5181dcfc86cb30bd3d11c1e914898c46ed0e26769a3.evidence.json 'syncop [7]' scope-and-tracker`

  started at once; wait 0.0 s; admission 56638; final 56655; starting swap 414; swap growth 0; elapsed 2.0 s; exit 0.

- **record-final-full:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/4fe7c8f59dec5c0bc362d5181dcfc86cb30bd3d11c1e914898c46ed0e26769a3.evidence.json 'syncop [7]' jvm-lint-apks`

  started at once; wait 0.0 s; admission 56206; final 56068; starting swap 414; swap growth 0; elapsed 22.0 s; exit 0.

- **record-final-scope:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/4fe7c8f59dec5c0bc362d5181dcfc86cb30bd3d11c1e914898c46ed0e26769a3.evidence.json 'syncop [7]' scope-and-tracker`

  started at once; wait 0.0 s; admission 56191; final 56178; starting swap 414; swap growth 0; elapsed 2.0 s; exit 0.

### Final receipt revision

After the other task's completion and the next queue update, both receipt
checks were recorded again at `4a19512a92f79e72175328ce0afd16930a92165c`.
The full command passed again with 136 JVM tests, no failures, errors or
skipped tests. The source code was the same integrated code described above.
The scope and tracker checks passed. No required check remains failed,
skipped or stopped. The earlier fixture failures were corrected, and the
old-scoring failures were expected regression evidence.

Only the task record, receipt and tracker completion are committed after this
tested revision. The completion remains unchecked for Antti's acceptance.

[receipt]: 7-keep-the-measurement-grid-phase-and-the-click-density-of-each-run-when.evidence.json
