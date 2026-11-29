

## Retained obligation, 2026-11-29

Antti performs the recorded user checks and connectedDebugAndroidTest with the phone. Response: the original task thread when recorded below; otherwise main implementation thread b5067e78-d6a8-4846-9410-9e603e7c75d1.

# Main screen rhythm controls

## Problem

`Clicks: 1/1` was on the main screen, but `Measure claps: 1/1` was in Settings.

## Requirements and acceptance criteria

- Put both controls on the main screen.
- Use standard or well-established Android widgets for both controls.
- Use `1/4` as the default for both controls.
- Express the selected tempo in quarter notes per minute.
- At 120 BPM, `Clicks: 1/4` must produce 120 clicks per minute. This is
  2 clicks per second, or 500 ms per click.

The separate grid and click density issues in [TASKS.md](../../TASKS.md)
define the available values. This issue concerns control placement, defaults,
and tempo units.

## Delivered changes

The main screen already had both rhythm menus and quarter-note defaults when
this task started. Those controls remain in place. The tempo unit now sits
below the number and buttons, so it does not take space from the Faster button
in the narrow landscape panel. Commit: `5599b99`.

Clap measurement now uses the nearest recorded click when only one click is
available. This prevents an index error before the second click. Empty sessions
still have no timing score. Multi-click measurement is unchanged.
Commit: `d65a77d`.

Android Compose tests cover defaults, independent menu selections, tempo units,
saved settings, score updates, disabled controls, landscape orientation, and
compact tempo controls. Test storage is separate from user recordings.
Commits: `fe7f0b9` and `5599b99`.

## User checks

Use a separate test installation. Do not erase an existing recording to check
fresh-install defaults.

1. Open a fresh installation. Check that the main screen shows Clicks: 1/4 and
   Measure claps: 1/4. Check that tempo is 120 quarter notes per minute.
2. Change each rhythm menu. Check that the other selection and tempo stay the
   same. With Clicks: 1/4 at 120, record and listen for two clicks per second.
3. Rotate the phone to landscape. Check that the tempo unit and both tempo
   buttons are visible. Tap Faster and Slower. Each tap changes tempo by one.
4. Start a new recording and clap after the first click but before the second.
   Check that recording continues without a crash.
5. Stop recording and change Measure claps. Check that the timing scores update.
   Save by stopping a recording, then reopen the app and check the saved choices.

## Verification and release status

Implementation is merged. The Completed tracker entry records that merge; it
does not mean Android runtime acceptance has passed.

All 29 JVM tests passed. Debug lint, debug and optimized release APK builds,
and Android test APK compilation passed. A review build suffered JVM SIGBUS
crashes. The release-only retry passed with JAVA_TOOL_OPTIONS=-XX:-UsePerfData
and one Gradle worker.

Android UI tests have not run. connectedDebugAndroidTest failed with
DeviceException: No connected devices. A later device check also found none.
Emulator setup nearly exhausted host storage. Automatic approval review
rejected another SDK provisioning attempt because it could disrupt the host.
No signed release was published for this change.

Before release, run the user checks above and connectedDebugAndroidTest on an
isolated Android API 31 or newer device. Resolve any failures before acceptance.
