Antti can stop or switch audio without waiting for a worker on the screen
thread. Audio failures now end the run, release its streams and show an
error. Short writes keep the remaining audio. Stopped recordings keep a sorted
click list within the captured audio. On 2026-11-05, Antti reported that
everything works as expected after testing on a phone. The task is accepted.
See [phone test and acceptance](#phone-test-and-acceptance-2026-11-05).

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

## Merged verification, 2026-11-02

Antti can use Stop without a main-thread join, see an audio failure, and start
another run after cleanup. The local main branch contains the implementation.
The agent did not install or publish a build. Antti's phone smoke checks and
acceptance remain open in the protected main thread.

- Base: `2cca4317aa5792b1c756c555f2dded8967488550`.
- Delivery, oldest first: `849a7b1efe5c8bdcb8486dfa206083d000142717`.
- Merged commit: `849a7b1efe5c8bdcb8486dfa206083d000142717`.
- Checks ran from the task worktree detached at that merged commit. The
  checkout had no tracked or untracked changes. The branch and worktree stay.
- Native thread and run identity were read again through T3 before recording.
  The receipt assigns the phone smoke check and acceptance to Antti.
- See the [evidence receipt] for exact commands, dependency hashes, results
  and tested commit. It records checks, not independent review or acceptance.

### Commands and results at the merged commit

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --rerun lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

Result: exit 0. The Java virtual machine tests ran again with `--rerun`:
95 tests, zero failures, zero errors and zero skipped tests. Lint and debug,
unsigned release and Android-test APK assembly passed. The Android-test APK
was assembled only. The command did not run phone tests. The build still
reports the existing Gradle 9 deprecation warning.

```bash
python3 tools/check_tasks_md.py TASKS.md && git diff --check 2cca4317aa5792b1c756c555f2dded8967488550 849a7b1efe5c8bdcb8486dfa206083d000142717 && python3 -c 'import subprocess; actual=subprocess.check_output(['"'"'git'"'"', '"'"'diff'"'"', '"'"'--name-only'"'"', '"'"'2cca4317aa5792b1c756c555f2dded8967488550'"'"', '"'"'849a7b1efe5c8bdcb8486dfa206083d000142717'"'"', '"'"'--'"'"', '"'"'.'"'"', '"'"':(exclude)TASKS.md'"'"', '"'"':(exclude)docs/tasks/8-make-recording-and-playback-stop-and-fail-predictably.md'"'"', '"'"':(exclude)docs/tasks/8-make-recording-and-playback-stop-and-fail-predictably.evidence.json'"'"'],text=True).splitlines(); assert actual == ['"'"'app/src/main/java/fi/kaihola/syncop/SyncopViewModel.kt'"'"', '"'"'app/src/main/java/fi/kaihola/syncop/audio/AudioIO.kt'"'"', '"'"'app/src/main/java/fi/kaihola/syncop/audio/AudioRun.kt'"'"', '"'"'app/src/main/java/fi/kaihola/syncop/audio/PlaybackEngine.kt'"'"', '"'"'app/src/main/java/fi/kaihola/syncop/audio/RecordEngine.kt'"'"', '"'"'app/src/main/java/fi/kaihola/syncop/ui/SyncopApp.kt'"'"', '"'"'app/src/test/java/fi/kaihola/syncop/AudioTransportTest.kt'"'"', '"'"'app/src/test/java/fi/kaihola/syncop/audio/AudioLifecycleTest.kt'"'"', '"'"'docs/architecture.md'"'"', '"'"'docs/development.md'"'"'], actual; print("Scope: 10 implementation, test and design files; no unrelated paths")'
```

Result: exit 0. Each tracker issue is under exactly one heading. The
literal base-to-delivery diff has no whitespace errors and contains exactly
the ten implementation, test and design files listed in the command. The
tracker, task record and receipt are excluded from the scope comparison.

No dependency lockfile exists in this Android project. The receipt hashes
the [version catalog], [development shell], [application build settings] and
[Gradle settings]. The application build uses no editable local code checkout.
The Nix channel and Gradle tool version remain unpinned, as recorded in the
existing [build verification issue].

### Resource use for evidence recording

The agent used the same memory and disk guard as before the merge. The
commands below ran one at a time. No command reached a stop limit.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/52394a29f0cf7d231817ef786b8ac1bbc2f84d917a121c3fb8b49b459fa9934d.evidence.json 'syncop [8]' jvm-lint-apks
```

**Build and JVM receipt:** started at once; wait 0.0 seconds; admission 54575 MiB; final 54353 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 20.01 seconds; exit 0.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/52394a29f0cf7d231817ef786b8ac1bbc2f84d917a121c3fb8b49b459fa9934d.evidence.json 'syncop [8]' tracker-and-scope
```

**Tracker and scope receipt:** started at once; wait 0.0 seconds; admission 54822 MiB; final 54760 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 1.0 seconds; exit 0.

### Phone test and acceptance, 2026-11-05

Antti reported in the protected main thread:

> Everything works as expected. The phone I tested on is now connected on USB/ADB.

This is Antti's phone test result and acceptance. The agent did not run or
repeat the phone tests. Antti gave an overall successful result rather than
separate results for each smoke-test step. The agent marked the task accepted
in the canonical tracker. No operational task remains. Only Antti can settle
the protected main thread. No related threads exist.

The agent tried to read the phone model and Android version on tinni.
The direct ADB command completed with exit 0 and an empty device list:

```bash
timeout 15 /nix/store/lrf0mwnywl8iap9rl30g3y7cr2hn5x9z-android-sdk-platform-tools-37.0.1/bin/adb devices -l
```

```text
List of devices attached

```

Thus no phone was visible to ADB on tinni at this check. The phone model,
Android version and installed application version were not read and remain
unspecified. This does not change Antti's reported test result. The agent did
not try SSH to atom, install an APK, open recordings or run more phone tests.
The November 2 receipt remains the historical automated-check record; its
owner-action handoff is superseded by this acceptance note, not rewritten.

Before using the existing ADB executable, the agent tried
`NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'adb devices -l'`. The unpinned shell
unexpectedly started fetching and building updated SDK tools. The agent
stopped that command with SIGTERM; it ended with exit 1, "interrupted by the
user". This was a stopped shell setup attempt, not a failed application test.
No application rebuild was requested or completed. Memory outcome:
**stopped while running**. Admission memory, starting swap, swap growth and
elapsed time were not measured because this was intended as a small metadata
lookup. At the stop check, MemAvailable was 56323 MiB, swap use was 419 MiB
and disk free space was 13 GiB. No resource threshold caused the stop.
The agent then used the installed ADB executable directly, as shown above.

[evidence receipt]: 8-make-recording-and-playback-stop-and-fail-predictably.evidence.json
[version catalog]: ../../gradle/libs.versions.toml
[development shell]: ../../shell.nix
[application build settings]: ../../app/build.gradle.kts
[Gradle settings]: ../../gradle.properties
[build verification issue]: 13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md
[task tracker]: ../../TASKS.md
