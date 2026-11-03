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
