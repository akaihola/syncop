---
depends-on: [16]
---

Tracker: [the Syncop tracker].

Syncop users can drag beyond the recording and then find that dragging back does nothing. Clamp or reset the accumulated gesture position so the playhead responds immediately at either end and after Erase.

Source: finding F8 and step 6 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its
"Status, 2026-10-19" section rates F8 as still open. No commit has changed
`ui/Timeline.kt` since the review.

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
