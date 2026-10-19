Source: new finding N3 in the "Status, 2026-10-19" section of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md).

## Problem

- `app/src/androidTest/` holds `ui/SyncopAppTest.kt` (204 lines) and
  `CalibrationLifecycleTest.kt` (67 lines). They need a connected device. No
  workflow runs them. `docs/tasks/4-stable-click-timing.md` records two
  failed runs with "No connected devices!".
- `CalibrationLifecycleTest` repeats
  `SyncopViewModelTest.shortRunKeepsEstimateAcrossEraseAndRecreation`, which
  runs on the JVM with Robolectric. Both tests put values straight into
  `updateCalibration`.
- Robolectric is already a test dependency.

## What to do

- Move `SyncopAppTest` to `app/src/test/`. Run it with Robolectric and
  `createComposeRule`. If a test needs a real device, keep it in
  `app/src/androidTest/` and write the reason in the test.
- Delete `CalibrationLifecycleTest`.
- Remove the androidTest dependencies that no test uses after the move.
- Update the "Tests" section of `docs/development.md`.

## Acceptance criteria

- `gradle testDebugUnitTest` runs the UI tests on the JVM, and they pass.
- No two tests check the same calibration behaviour.
- `docs/development.md` says which tests need a device and how to run them.
