Source: finding F5, step 5 and the route part of finding F9 of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its "Status, 2026-10-19" section rates step 5
as partly done.

## Current state

Commits 1482097 and 9631be5 bind each calibration window to its exact start
frame and drop late windows. Only clicks at least 274 ms from both neighbours
are used. Peaks at the window edge are rejected. The applied correction is
fixed for the run. A run with fewer than three bleeds keeps the stored
estimate. `RecordingCalibrationTest` covers these cases.

## Still open

- The bleed mask arrives late. `RecordingCalibration.feed` reports a bleed
  only when the full 270 ms window is complete. `RecordEngine.consume` has
  already given those frames to the detector. `maskUntil` therefore comes
  about 250 ms after the bleed.
- At dense settings no click is isolated, so no mask is set. Only the filter
  rejects the bleed.
- The stored estimate stays the same when the audio route changes (speaker,
  wired headset, Bluetooth).
- The 80 ms refractory period limits dense grids. No document or test states
  this limit.
- `tools/bleed_offsets.py` takes the maximum with no confidence or spacing
  check. `docs/device-testing.md` warns about this, but the script does not.
- Nobody has done the six-run phone check in `docs/device-testing.md` for this
  build.

## What to do

- Mask the expected bleed range before the detector processes it. Use the
  known click frame plus the applied estimate, or delay detection over a short
  bounded buffer.
- Keep a real clap near a click detectable.
- Store the audio route with the estimate. Do not apply an estimate from a
  different route.
- State the refractory limit for dense grids in `docs/architecture.md`.
- Add a confidence and spacing check to `tools/bleed_offsets.py`.

## Acceptance criteria

- An engine-level JVM test feeds full-amplitude click bleed at 10 ms lag in
  480-frame chunks, at quarter and at sixteenth density. The detector reports
  no attack at the bleed frames.
- The same test with a 440 Hz clap 30 ms after a click reports the clap.
- After a route change, the estimate from the old route is not applied.
- `tools/bleed_offsets.py` reports "no confident peak" for silence and for a
  window that holds two clicks.
- On a phone: the six-run check in `docs/device-testing.md` is recorded in
  `docs/tasks/4-stable-click-timing.md` with date, build, device and settings.
