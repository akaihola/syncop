Tracker: [the Syncop tracker].

Agents cannot run Syncop screen checks without an attached Android target. Move the checks that use synthetic state to the JVM, so routine UI changes have automatic regression coverage. Preserve tests that need real hardware.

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


## Agent verification on tinni

Steward opened the repository Nix shell on November 2, 2026 with JDK 17.0.20.1,
Gradle 8.14.4 and SDK/Build-Tools 35. The unchanged main passed all 62 JVM
tests, Android lint, debug and unsigned release builds, and the instrumentation
APK build. These checks do not verify phone audio or run the device tests.

Use the existing Nix shell and at most two Gradle workers. Repeat
`testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`
after the change. Preserve unrelated behaviour and the current device-test
boundaries. Do not install an APK, touch real recordings, push, deploy or remove
a worktree. Stop if free space falls below the existing 10 GiB working minimum.
Record actual commands, results and limits here, then leave acceptance unchecked
in the protected main thread. The pacer launches the worker; Steward collects
its result.

[the Syncop tracker]: ../../TASKS.md
