Source: finding F6, step 4 and two lower-priority findings of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its "Status, 2026-10-19" section rates step 4
as still open. Commit 1482097 fixed only the click-tail item.

## Problem

- `RecordEngine.outputLoop`, `RecordEngine.inputLoop` and
  `PlaybackEngine.loop` have no `try`/`finally`. An exception leaves the
  other thread running and the audio objects not released.
- `if (n <= 0) continue` in `audio/RecordEngine.kt:129` loops forever when
  `AudioRecord.read` returns an error.
- Both engines ignore the `AudioTrack.write` result and count the full chunk.
- `SyncopViewModel` sets `transport` before the engine starts. The engines
  have no error callback.
- `stop()` joins the worker threads on the main thread with no time limit.
- The output thread adds each click to `Session.clicks` before it writes the
  chunk. At stop, click frames can be after the last captured PCM frame.
  `PlaybackEngine.mixClicks` expects sorted clicks.

## What to do

- Give each run one owner. Report the states starting, running, stopping,
  stopped and error.
- Handle construction and start exceptions, negative reads, short writes and
  dead audio objects. Count only the frames that the track accepted.
- Release both streams in `finally` blocks. When one worker fails, stop the
  other one.
- Stop without an unbounded join on the main thread.
- At stop, remove click frames after the last captured frame.
- Add small injectable read and write adapters for tests. Do not add a
  framework.

## Acceptance criteria

- JVM tests with fake audio IO cover start failure, negative read, short write,
  blocked read, write failure, repeated stop and fast play/record switching.
  Each run ends once, releases both streams and leaves a usable transport.
- After stop, every saved click frame is at most the session length, and the
  clicks are sorted. A resumed dense-click test checks this.
- A tempo change at a chunk boundary does not lose or move a click tail.
- `docs/architecture.md` describes the run states and the error behaviour.
- Device smoke test (needs a phone): Home and return, rotation, permission
  change, headset route change, playback to the end.

## Agent verification on tinni

Steward read current `main` on November 2, 2026, after the session-save,
screen-test and timeline-drag changes merged. The record and playback loops
still have no `try`/`finally`; `RecordEngine.inputLoop` still loops on
`if (n <= 0) continue` after a failed read; both engines ignore the
`AudioTrack.write` result; `stop()` still joins the worker threads with no time
limit; and `SyncopViewModel` still sets `transport` before the engine starts.

Build on the merged [session saves](6-make-session-saves-atomic-and-validated-and-save-settings-when-they-ch.md)
and the [JVM screen tests](16-run-the-compose-ui-tests-on-the-jvm-and-remove-the-duplicate-calibrati.md).
Use the existing Nix shell and at most two Gradle workers. Repeat
`testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`
after the change. Preserve unrelated behaviour and the current device-test
boundaries. Do not install an APK, touch real recordings, push, deploy or remove
a worktree. Stop if free space falls below the existing 10 GiB working minimum.

The device smoke test in the acceptance criteria is Antti's phone step. Do not
perform or waive it; list it as unverified in the handoff. Record actual
commands, results and limits here, then leave acceptance unchecked in the
protected main thread. The pacer launches the worker; Steward collects its
result.
