---
depends-on: [6]
---

Source: finding F3 and step 3 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md).
Its "Status, 2026-10-19" section rates both as still open.

## Problem

`Session.deviationMs(frame, grid, clickDensity)` (`model/Session.kt:69-78`)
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
- Update `docs/architecture.md`: the "Beat scoring" row and time model point 5.

## Acceptance criteria

- Parameterized JVM tests cover all five densities and all six grids at
  120 BPM. They include the first and the last click of a run.
- Three consecutive quarter-note clicks do not all score 0 ms on the 1/2 grid.
- A 1/8-density run is appended after a 1/4-density run. A grid change scores
  each attack with the density of its own run.
- Save and load keep the run records and the scores.
- Legacy files load and score in the documented legacy mode.
