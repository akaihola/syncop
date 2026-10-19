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
