Tracker: [the Syncop tracker].

Syncop users can lose a complete saved session if a write is interrupted between its audio and metadata files. Publish complete saves atomically, report failures and preserve the previous valid recording.

Source: finding F4 and step 2 of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its "Status, 2026-10-19" section rates step 2 as partly done.

## Current state

Commit 0732665 copies the stopped session before the background write. Each
prepared save has a version number. A newer save or Erase cancels an older
queued save. `SessionStoreTest` covers this.

These parts are still open:

- `SessionStore.prepareSave` writes `session.pcm` and then `session.json` in
  place. An interruption between the two writes leaves a mixed pair.
- `SessionStore.load` does not check lengths, sample format, click order or
  marker range. `getOrNull` hides every load error.
- `SessionStore.delete` ignores a failed delete.
- The app shows no save result. The user does not see a failed save.
- Tempo, density, grid and manual offset are saved only when a recording stops.
  `clicksOnPlayback` is never saved.
- One lock covers the full file write. `prepareSave` (called by `stop`) and
  `delete` (called by `erase`) run on the main thread. They wait while a
  large write runs.
- Only tests call `SessionStore.save` (new finding N4).

## What to do

- Write each new generation to temporary files. Then publish it in one atomic
  step, for example with a renamed manifest that names the generation. Keep the
  last valid generation until the new one is complete.
- Read the current PCM and JSON pair as the legacy format. Do not delete it
  before a new generation is verified.
- Validate loaded data before it goes into `Session`. Show a message when a
  load or a save fails.
- Save settings when the user changes them, separately from the recording.
- Do not hold a lock on the main thread while a file write runs.
- Remove `SessionStore.save`, or make it the only save path.
- Update the persistence section of [the architecture guide](../architecture.md) and the raw-pull
  steps in [the device-testing guide](../device-testing.md).

## Acceptance criteria

- A JVM test stops a write after the PCM file and before the publish step. The
  next load gives the complete earlier generation.
- A JVM test runs stop, resume, stop and Erase with writes held at each file
  step. Erased data does not come back. Each load gives one complete generation.
- Corrupt JSON, a short PCM file and unsorted clicks each give a visible error.
  The last valid copy stays on disk.
- Tempo, density, grid, manual offset and the playback click setting survive an
  app restart without a new recording.
- `stop()` and `erase()` do not wait for a file write on the main thread.
- A legacy `session.pcm` and `session.json` pair loads once. The next save
  uses the new format.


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
