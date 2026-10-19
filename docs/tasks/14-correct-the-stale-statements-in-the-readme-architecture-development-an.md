Source: the documentation list in finding F10 and step 8 of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its "Status, 2026-10-19" section rates these
corrections as still open.

## Stale statements

- `docs/architecture.md` "Beat scoring" says "No subdivisions". The app has
  click density and measurement grid controls.
- The module table in `docs/architecture.md` does not list
  `model/ClickDensity.kt`, `model/MeasurementGrid.kt`,
  `audio/RecordingCalibration.kt` or `audio/StartupAlignment.kt`.
- Time model point 5 says each attack is scored against the nearest click. The
  code uses the selected grid.
- "Known problems and probable causes" describes drag, pinch and portrait
  faults that are fixed. Keep the timeline overshoot fault (F8) as its own
  item.
- `README.md` says the detector band ends at 2.5 kHz. The code uses 2 kHz.
- `docs/agent-memory/MEMORY.md` and the front matter of
  `docs/agent-memory/zenfone8-calibration-findings.md` blame claps. The body
  of that note rejects this cause.
- `docs/device-testing.md` says the session is on disk after each recording
  stops. The save is asynchronous and gives no completion signal. The debug
  install recipe runs `adb uninstall` without a data-loss warning.
- `docs/development.md` "Tests" lists old test areas. It says the engines and
  the UI have no tests. It does not mention `app/src/androidTest/` or
  Robolectric.
- `docs/development.md` "Making a release" does not separate a downgrade (a
  lower `versionCode`) from a reinstall with the same code. Check the new text
  against the real distribution procedure.
- No document says that attack markers saved before commit 1482097 can be at
  wrong positions in resumed recordings.

## Acceptance criteria

- Each statement above is corrected, or removed with a reason in the commit
  message.
- Each changed document uses Simplified Technical English.
- No code changes.
