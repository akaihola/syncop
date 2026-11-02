Antti can stop or switch audio without waiting for a worker on the screen
thread. Audio failures now end the run, release its streams and show an
error. Short writes keep the remaining audio. Stopped recordings keep a sorted
click list within the captured audio. The phone checks below remain unverified.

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

## Implementation record, 2026-11-02

The agent uses one worker per run and nonblocking input and output adapters.
This removes the second audio worker and its failure and join races. Each
run reports starting, running, stopping and one stopped or error result.
Construction, start, negative IO results, exceptions and two seconds without
progress end the run. Each constructed stream is stopped and released in
`finally`; a stop or release error does not skip the other stream.

The ViewModel receives run states on the main thread. It starts the last
requested mode only after cleanup. Stop cancels a queued switch. Erase waits
for cleanup. Audio errors have a separate screen message. Recording saves
start after cleanup, so snapshots cannot include later input from that run.

Writes advance only by the accepted frame count. Click markers are reported
only when output accepts their start frame. Cleanup removes click frames
after the captured length and sorts the list before another run can start.
A separate chunk generator retains the previous click tail across a tempo
change. Startup timestamps, calibration, latency correction, click density
and measurement-grid rules keep their existing meanings.

The injected adapters have a nonblocking contract. The blocked-input test
returns zero while input is unavailable. Stop wakes the worker's short wait;
there is no blocking Android read to interrupt. Android construction and
cleanup can still depend on the driver. These calls stay off the main thread,
and another run waits for their completion.

### Thread and ownership

- Delivering and protected main thread: [recording and playback task].
- Native run: `run:thread:ec34c533-9e6b-46f5-aefb-bcce20e2bf1f:ordinal:1`.
- No child or related threads were created.
- Start move: `2cca431`, committed on shared main. The canonical tracker had
  no uncommitted changes after the move. The task branch was rebased on main.
- The agent owns implementation, checks, merge and evidence recording.
- Antti owns the phone smoke test and acceptance in the protected main thread.
  Acceptance stays unchecked. No APK was installed, no real recording was
  opened, and no push, deployment or worktree removal was done.

### Verification before merge

The agent ran this command in the task worktree through the existing Nix
shell. Each invocation used at most two Gradle workers:

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

The first run passed before the new tests were added. The next run failed to
compile the new transport test because `RuntimeEnvironment.getApplication`
does not take a type argument. The agent removed that argument. The next run
passed with the new lifecycle and transport tests. A final run also includes
cleanup-error and cancellation-during-construction tests; its result is below.

The tests compare exact playback samples after short writes, exact click audio
after partial writes, and click bounds and order across three dense-click
recording runs. They also check input and output start errors, factory errors,
negative reads and writes, thrown reads and writes, cleanup errors, unavailable
input, a stalled stream timeout, repeated Stop, natural playback end, a click
tail across a tempo change and repeated play/record switches. The transport
test checks that at most one output exists and that playback works after a
recording error.

The final pre-merge run passed 95 JVM tests with 0 failures,
0 errors and 0 skipped tests. Lint and debug, release and Android-test
APK assembly passed. The Android-test APK was built only; no device test ran.
The build reports the existing Gradle 9 deprecation warning.

### Memory guard reports

The guard checked host memory once per second while each heavy command ran.
Admission required 2048 MiB available, with the specified ten-minute wait and
1536 MiB fallback. Stop limits were 1024 MiB available, swap growth above
512 MiB, twenty minutes elapsed, or disk free space below 10 GiB. Each command
ran in its own process group so the guard could stop its children. All waits
below are in seconds. Output is kept separate from these resource reports.

- **Initial build:** command above; started at once; wait 0.0; admission 54284 MiB; final 54848 MiB; starting swap 412 MiB; swap growth 1 MiB; elapsed 63.02 seconds; exit 0.
- **Test compile failure:** command above; started at once; wait 0.0; admission 54837 MiB; final 54777 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 20.01 seconds; exit 1.
- **New tests:** command above; started at once; wait 0.0; admission 55150 MiB; final 54741 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 65.02 seconds; exit 0.

- **Final pre-merge build:** command above; started at once; wait 0.0; admission 54595 MiB; final 54349 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 66.03 seconds; exit 0.

### Phone check still required

Antti must use a disposable phone installation of the changed build. Check
Home and return, rotation, microphone permission change, headset route change
and playback to the end. Stop must respond, the app must show an error when
audio fails, and later recording and playback must still work. A playback
that reaches the end must stop by itself. Return the phone model, Android
version and each result in the protected main thread. The agent did not run
or waive these checks. JVM tests cannot establish real hardware timing or
Android driver behaviour.

[recording and playback task]: t3-thread://v1/ec34c533-9e6b-46f5-aefb-bcce20e2bf1f
