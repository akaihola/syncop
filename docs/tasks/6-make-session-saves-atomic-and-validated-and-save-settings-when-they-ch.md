Tracker: [the Syncop tracker].

Syncop users can lose a complete saved session if a write is interrupted between its audio and metadata files. Publish complete saves atomically, report failures and preserve the previous valid recording.

Source: finding F4 and step 2 of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its "Status, 2026-10-19" section rates step 2 as partly done.

## State before this change

Commit 0732665 copies the stopped session before the background write. Each
prepared save has a version number. A newer save or Erase cancels an older
queued save. `SessionStoreTest` covers this.

The following parts were open before this change:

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

## Delivery, 2026-11-02

Syncop users now keep the earlier complete recording when a new save is
interrupted. Each save publishes a verified audio and metadata pair with one
atomic manifest replacement. The screen shows storage progress, completion
and errors. Control changes survive restart without another recording.

- **Storage:** each new pair has a unique generation name. File flushes,
  validation, atomic publication and a directory sync precede cleanup. The
  manifest keeps the current and previous valid pair. Load reports damaged
  data, tries the previous pair and leaves the files unchanged. Legacy pairs
  remain readable until a new pair is verified and published.
- **Erase:** the main thread invalidates queued writes without waiting for
  the file writer. A worker publishes an empty manifest before deletion.
  A later save must apply any pending erase first. File deletion failures
  produce an error instead of being ignored.
- **Controls:** tempo, density, grid, manual offset and playback clicks use
  separate Android shared preferences. Legacy recording values initialize
  controls that have no preference. Restored markers are rescored when the
  saved control preference differs from the recording metadata.
- **Save entry:** `SessionStore.save` was removed. Production and test code
  use the prepared snapshot path. Clicks queued beyond the captured audio
  are excluded from the snapshot. The audio itself is unchanged.
- **Guides:** [persistence and export] explains publication and recovery.
  [The raw recording procedure] copies a manifest-selected pair and checks
  its byte count and marker ranges.

### Checks and limits

The JVM tests inject an interruption after the audio file, after the metadata
file and after the prepared manifest. A new store then reads the earlier
complete pair. Latch tests hold each file step while a resumed recording
snapshot and Erase are prepared. These calls must finish within one second
without releasing the writer. The writer must not publish canceled data.
A separate test starts a newer save before the erase worker runs and fails
that save; the old erased recording must still stay absent.

Damage tests cover invalid JSON, short PCM, unsorted clicks, an out-of-range
attack and an unsupported sample rate. They compare all disk bytes before
and after recovery. ViewModel tests check visible errors for JSON, short PCM
and unsorted clicks, a visible save failure, independent settings across
recreation and Erase, and grid scores after a settings-only change.
Legacy migration and deletion failure also have JVM tests.

These are storage and ViewModel tests with synthetic audio. They do not run
the real recording engine or verify phone timing. The instrumentation APK build command is
run, but no device test is run. No APK was installed, no real
recording was read, and nothing was pushed or deployed. The release APK is
unsigned. Legacy metadata has no expected frame count, so an even-length
truncation that leaves every marker in range cannot be detected. Android
writes preference changes asynchronously; a forced process kill before the
preference writer finishes can lose the most recent change.

Tracker checks found that all numbered issue links resolve and issue numbers
are unique. An initial extra audit looked for a literal `Tracker:` label and
stopped at an existing description without that label. A subsequent link
check found existing missing tracker backlinks in [the documentation task],
[the review-plan task] and [the calibration task]. Their files are unchanged
from commit `deb55ba`. This does not limit the session-save change. Steward
owns adding those backlinks during the next tracker maintenance; this task
does not change those unrelated descriptions.

### Ownership and acceptance

This work runs in [the protected main task thread]. No child or supporting
thread was created. Antti reviews the delivered result and settles that
thread to accept it. The acceptance checkbox stays unchecked. The branch
and worktree stay in place. No device test or deployment is requested.

[persistence and export]: ../architecture.md#persistence-and-export
[the raw recording procedure]: ../device-testing.md#pull-the-raw-recording
[the documentation task]: 14-correct-the-stale-statements-in-the-readme-architecture-development-an.md
[the review-plan task]: 5-check-the-2026-09-16-architecture-review-s-remediation-plan-against-th.md
[the calibration task]: 3-zenfone8-auto-calibration.md
[the protected main task thread]: t3-thread://v1/216b4c90-dfa0-468c-97bf-148cc40299d9

### Feature-branch verification

The final feature-branch command was:

```bash
nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

The command exited with code 0. JVM results: 73 tests, 0 failures, 0 errors and 0 skipped tests. Android lint, debug APK, unsigned release APK and instrumentation APK tasks passed. `git diff --check` and `python3 tools/check_tasks_md.py TASKS.md` passed. The build prints existing Gradle deprecation and Nix aapt2 override warnings.

### Feature-branch memory records

Each command below used the resource guard. It admitted at least 2048 MiB,
checked host memory and free space once per second, allowed no more than
two Gradle workers and bounded each process group to 30 minutes. Values are
MiB. No build reached the 10 GiB free-space stop threshold.

- **Run 1:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest`. started at once; wait 0.0 s; admission 55372; final 53405; starting swap 406; swap growth 0; elapsed 28.0 s; exit code 0.
- **Run 2:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 55909; final 55868; starting swap 406; swap growth 2; elapsed 89.1 s; exit code 0.
- **Run 3:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 55406; final 55435; starting swap 408; swap growth 0; elapsed 59.0 s; exit code 0.
- **Run 4:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 55562; final 55144; starting swap 408; swap growth 0; elapsed 60.0 s; exit code 0.

### Verification after rebase

The shared main advanced during this task. Rebase onto
`f6555041a0d0afc64a4da7776fc74d721e3b0fbe` included the completed UI-test
migration from task 16. Its Compose tests now run on the JVM. The save-entry
update followed the renamed test into [the JVM UI test]. No device-only test
source remains. Gradle still builds a test APK; that artifact does not show
that any device test ran. A progress message initially called the whole
instrumentation task skipped; the next message corrected it.

The full command above was repeated after rebase. It exited with code 0:
81 JVM tests passed with no failure, error or skip. Android lint, debug APK,
unsigned release APK and the instrumentation build command passed.

- **Rebased run:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 54444 MiB; final 52981 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 78.0 s; exit code 0.

[the JVM UI test]: ../../app/src/test/java/fi/kaihola/syncop/ui/SyncopAppTest.kt

### Recorded merged checks

The agent recorded checks from the clean task worktree, with its HEAD detached.
The shared checkout stayed on main. The original delivery range is:

- **Base:** `f6555041a0d0afc64a4da7776fc74d721e3b0fbe`.
- **Delivery, oldest first:** `bb7103c773e56df49cd34058ada5ad334a936e85`.
- **Original merge and first tested commit:** `bb7103c773e56df49cd34058ada5ad334a936e85`.

The original merged build passed 81 JVM tests with zero failures, errors or
skips. The tracker invariant check and the delivery scope check passed too.
A concurrent task then merged the timeline fix at
`2abf267549f3534291f67f7bbac23d2848bd2af2`. All checks were repeated at that
clean commit: 84 JVM tests passed with zero failures, errors or skips, along
with Android lint, debug APK, unsigned release APK and instrumentation APK
build tasks. No device-only tests exist in the test APK, and no APK was run.
The task's scope check still uses the literal original base and delivery
hashes. It excludes the tracker, task record and receipt and confirms that
only the eight intended source, test and guide files changed.

The recorded build command forces a fresh JVM test run:

```bash
nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

The receipt adds a test-report summary assertion, the tracker command
`python3 tools/check_tasks_md.py TASKS.md`, and the exact fixed-hash scope
command. See [the evidence receipt] for these complete acceptance commands,
their input hashes, timestamps and exit codes. This repository has no lockfile
or editable local package dependency. The version catalog, Nix shell and app
build definition have SHA-256 declarations.

Native T3 tools verified this delivering thread and active run before recording:

```text
thread: 216b4c90-dfa0-468c-97bf-148cc40299d9
run: run:thread:216b4c90-dfa0-468c-97bf-148cc40299d9:ordinal:1
```

No commit by this agent was made between the implementation merge and the
completion move. Antti's acceptance remains unchecked. The branch and worktree
are retained. No operational action is required from Antti; he reviews the
record and receipt, then settles the protected main thread to accept the work.

### Recording memory reports

All recording commands used the same memory, swap, free-space and timeout
guard as the feature builds. The following reports contain resource readings,
not command output. No recording was unavailable, skipped, failed or stopped.

- **Record call 1:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' android-checks`. started at once; wait 0.0 s; admission 51925 MiB; final 54848 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 21.0 s; exit code 0.
- **Record call 2:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' tracker-invariants`. started at once; wait 0.0 s; admission 54765 MiB; final 54733 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 1.0 s; exit code 0.
- **Record call 3:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' delivery-scope`. started at once; wait 0.0 s; admission 54682 MiB; final 54677 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 1.0 s; exit code 0.
- **Record call 4:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' android-checks`. started at once; wait 0.0 s; admission 52474 MiB; final 54739 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 76.0 s; exit code 0.
- **Record call 5:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' tracker-invariants`. started at once; wait 0.0 s; admission 54742 MiB; final 54723 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 1.0 s; exit code 0.
- **Record call 6:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' delivery-scope`. started at once; wait 0.0 s; admission 54721 MiB; final 54725 MiB; starting swap 408 MiB; swap growth 0 MiB; elapsed 1.0 s; exit code 0.

[the evidence receipt]: 6-make-session-saves-atomic-and-validated-and-save-settings-when-they-ch.evidence.json

### Final receipt refresh

Task 10 committed its completion record after the concurrent-code check. To
keep this receipt current, all three checks were recorded again from the
clean detached checkout at
`49b6823a0a404ba107644bdc58fa55bea7bcbea2`, the main revision immediately
before this task's completion. The fresh JVM run passed 84 tests, with zero
failures, errors or skips. Lint and all required build commands passed. The
tracker invariant and fixed-hash delivery scope checks both exited with 0.
This refresh does not add the timeline change to this task's delivery commits.

The final terminal capture was:

```text
BUILD SUCCESSFUL in 15s
121 actionable tasks: 4 executed, 117 up-to-date
{'tests': 84, 'failures': 0, 'errors': 0, 'skipped': 0}
```

Additional recording resource reports, in call order after call 6 above:

- **Record call 7:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' android-checks`. started at once; wait 0.0 s; admission 54818 MiB; final 54515 MiB; starting swap 412 MiB; swap growth 1 MiB; elapsed 17.0 s; exit code 0.
- **Record call 8:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' tracker-invariants`. started at once; wait 0.0 s; admission 54702 MiB; final 54678 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 1.0 s; exit code 0.
- **Record call 9:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/0fc886f7fbcf27af75dcbee15ee1ceded419c6aa04dcec7505c02825c20b916f.evidence.json 'syncop [6]' delivery-scope`. started at once; wait 0.0 s; admission 54678 MiB; final 54677 MiB; starting swap 413 MiB; swap growth 0 MiB; elapsed 1.0 s; exit code 0.
