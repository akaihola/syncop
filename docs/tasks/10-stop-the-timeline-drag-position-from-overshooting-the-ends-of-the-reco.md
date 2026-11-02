---
depends-on: [16]
---

Tracker: [the Syncop tracker].

Syncop users can drag beyond the recording and then find that dragging back does nothing. Clamp or reset the accumulated gesture position so the playhead responds immediately at either end and after Erase.

Source: finding F8 and step 6 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its
"Status, 2026-10-19" section rates F8 as still open. The review described the state before this change.

## Problem

`Timeline` (`ui/Timeline.kt:67-80`) sets `scrollPosition` one time, outside
`detectTransformGestures`. That function does not return, so the value stays
for all later gestures. Nothing clamps it. `SyncopApp` clamps only the shown
playhead. After a drag far past either end, a reverse drag does nothing until
the hidden overshoot is used up. Erase does not reset the value.

Commit 0c2dd6f fixed the same type of fault in the tempo ruler
(`TempoDrag.move`). Use the same approach.

## What to do

- Clamp the accumulated position to 0 .. session length, or read the playhead
  again at the start of each gesture.
- Reset the position after Erase.
- Replace the marker test in `TimelineScrollTest` that repeats one call with
  a test of the gesture state.

## Acceptance criteria

- A test drags past the start, then drags back 10 px. The playhead moves at
  once. The same test passes at the end of the recording.
- After Erase, the first drag starts from the cleared playhead.
- Pinch zoom and mixed pan and zoom still work (Compose UI test or phone
  check).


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

Use the JVM Compose tests enabled by task 16 for pinch zoom and mixed pan/zoom.
No phone step is needed for this agent-owned regression proof.

[the Syncop tracker]: ../../TASKS.md

## Result, 2026-11-02

Syncop users could drag past the recording limits and then get no response
when they reversed the drag. The timeline now clamps the stored position
on each pan. It restarts the gesture handler when Erase clears the session.
The next drag uses the cleared playhead. The zoom level stays the same.

The change retains Compose transform gesture detection. It removes the
outer loop, which could not start another iteration. The tests now send
pointer events through the real Timeline composable on the JVM. They check
10 px reverse drags at both ends within one gesture, new content after
Erase, an empty session after Erase, repeated pinches, and combined pan
and zoom. The Erase test uses synthetic cleared state, not recordings or
a device. The test that repeated one marker-peak call was replaced.

- **Thread:** protected main thread
  `6b292d3b-b902-4458-a4c5-ab9338353ec4`. No related threads were started.
- **Review:** the change is limited to timeline gesture state, its JVM
  tests, the architecture guide, the development guide, and this record.
  The app still clamps the displayed playhead. Audio code is unchanged.
- **Regression proof:** the new tests were run against the old Timeline
  code at `f655504`. The reverse-drag test failed with position -8760000
  instead of 0. The Erase test failed with 420000 instead of 90000 frames.
  Both failures are expected and confirm that the tests detect the fault.
- **Before merge:** all 73 JVM tests passed with no failures, errors or
  skipped tests. Android lint, debug, unsigned release, and instrumentation
  APK builds passed. Nine tests are in TimelineScrollTest.
- **Limits:** no APK was installed, no real recording was changed, and no
  phone audio test was run. No push or deployment was made. Acceptance is
  unchecked. Antti must settle the main thread to accept the result.

### Commands and resource use before merge

The agent used the repository Nix shell. Each heavy command ran alone,
with a 30 minute timeout, memory and swap monitoring, and a 10 GiB free
space guard. No command was stopped by a resource guard. Free space stayed
above 10 GiB. The following reports contain no build output.

- **Initial gesture tests:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.TimelineScrollTest`. started at once; wait 0.0 s; MemAvailable 55445 MiB at admission and 53351 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 32.01 s; exit 0.
- **Old-code regression proof:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.TimelineScrollTest`. started at once; wait 0.0 s; MemAvailable 51473 MiB at admission and 54633 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 35.04 s; exit 1.
- **Full required checks:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; MemAvailable 54716 MiB at admission and 54376 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 66.03 s; exit 0.
