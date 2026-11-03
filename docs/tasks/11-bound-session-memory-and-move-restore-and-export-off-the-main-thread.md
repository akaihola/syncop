---
depends-on: [6, 7, 15]
---

SynCop users can now load and export recordings with storage work away from
the screen thread. New capture stops safely at ten minutes and shows an
explanation. Erase releases spare recording memory. Previously saved audio
above ten minutes remains available in full. This change is merged on local
main; no APK was published or installed. Antti's acceptance remains open.

## Original requirements

SynCop users can wait while a long recording loads or exports, and long sessions keep extra memory after Erase. Bound the recording buffers and run storage work away from the screen thread. Preserve recordings, scoring and the existing save-recovery behaviour.

Tracker: [the SynCop tracker](../../TASKS.md).

Source: finding F7 and step 6 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its
"Status, 2026-10-19" section rates F7 as still open.

## Problem

- `Session` keeps the full recording in one array. The array grows by 1.5
  times and does not shrink after Erase (`model/Session.kt:17,87-107`).
- Save and export each make a full PCM copy and a full byte buffer
  (`SessionStore.kt:42-50,79-87`). Since commit 0732665 the save copy runs on
  the main thread, in `stop()`.
- `SyncopViewModel.init` loads the session on the main thread.
  `MainActivity.shareWav` exports on the main thread.
- `Timeline` searches all attacks for each pixel column
  (`ui/Timeline.kt:141-149`).

PCM16 mono at 48 kHz uses 5.76 MB per minute. A save of a 30-minute session
holds more than 500 MB.

## What to do

- Move load and export off the main thread. Show progress and errors.
- Write PCM and WAV in bounded blocks. Do not make a second full byte buffer.
- Set a tested session length limit with a safe automatic stop. Release spare
  capacity after Erase.
- When drawing, look up only the attacks in the visible range.
- Measure 1-, 10- and 30-minute sessions on a phone before you add waveform
  caches.

## Acceptance criteria

- WAV export is byte-correct for empty, short and maximum-length sessions
  (JVM test).
- A failed export leaves the session unchanged.
- No load, save copy or export runs on the main thread.
- Marker lookup time does not grow with the number of attacks outside the view
  (JVM test).
- `docs/architecture.md` states the session length limit.


## Execution scope, November 3

Steward confirmed the problem on current main: the ViewModel loads the saved
session in its initializer, WAV export copies all PCM and allocates a full
byte buffer, and Erase leaves the session array allocated. The atomic-save
prerequisite is completed and accepted. Wait for the scoring and alignment
changes to complete before starting; preserve their run records and timing.

Keep the implementation small. Do not add waveform caches in this task. The
original phone measurements remain required before anyone adds such caches;
this task can verify its existing acceptance criteria with JVM tests and
local builds. Do not claim real-phone performance or audio proof.

Choose and document a conservative, tested recording limit with a clear
automatic stop and visible explanation. Preserve existing saved recordings,
including recordings above the new capture limit: do not truncate or delete
them. Keep restore and export available. Preserve atomic save generations,
fallback to the previous valid recording, Erase ordering, settings, signed
alignment, per-run scoring and WAV bytes. Keep backup, export-retention and
audio-route policy in their existing tasks.

## Local verification and delivery

Use the repository Nix shell on agent@tinni, with at most two Gradle workers.
The shell passed JVM tests, lint and APK builds on November 2; that is dated
environment evidence, not proof of this change. Require 10 GiB free before
building. From the repository root:

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

Add regressions that fail on the old behaviour. Check the capture-limit
boundary, safe stop, memory release after Erase, byte-correct empty/short/limit
WAVs, failed export without session changes, background storage execution and
visible-range marker lookup. Use deterministic checks instead of fragile
wall-clock performance assertions. Keep existing storage, scoring and audio
tests. A required check that also fails on unchanged main is baseline evidence,
not a passing item check.

Keep the change local: no push, APK publication, phone installation or release.
After merging and recording fresh completion evidence, leave the task
completed unchecked and its protected main thread open for Antti's settlement.
Keep the short outcome and checks in that thread and detailed evidence here.


## Implementation, 2026-11-03

The agent is changing recording storage so SynCop users can keep using the
screen while a saved recording loads or exports. New capture stops at ten
minutes. Saved audio above that limit remains available in full. No phone
performance or audio timing result is claimed.

The scoring and startup-alignment changes were completed before this work
started. Their run records, signed timing correction and scoring are retained.
The tracker start move is commit `d33fe43`. This work uses the protected main
thread `6f6ac8fa-a41e-4d83-928b-33876a635d3c`; there are no supporting threads.

The implementation uses 8192-frame PCM blocks and shared stable views for
saves. Only a later append copies the shared tail block. Erase releases block
references and spare marker capacity. Load and export use IO workers. Save,
load and WAV conversion use bounded blocks, with no full audio copy. The
capture limit is 28,800,000 frames: 57.6 MB of PCM, about 55 MiB. This is a
conservative memory bound, not a phone benchmark. Visible attack ranges use
binary searches. No waveform cache, backup policy or export-retention policy
is added.

The agent owns implementation review, required local checks, the local merge
and fresh checks at the merged commit. Antti owns acceptance in this thread.
No APK is published or installed.


## Local checks before merge

The final run passed 145 JVM tests, with no failures, errors or skipped tests.
Android lint, the debug APK, the optimized unsigned release APK and the
Android-test APK also passed. The Android-test APK was built, not run on a
device. No check failed during implementation.

New regressions check empty, short and full ten-minute WAV headers and every
PCM byte; a failed export with unchanged audio, markers and run records;
restore and export of audio above ten minutes; capture clipping at an exact
frame; stream release after automatic stop; the visible limit explanation
and refusal to append above the limit; released capacity after Erase; stable
save views after append and Erase; and IO-worker storage with a main-thread
share callback. Marker lookup checks a virtual list of one million attacks
and permits at most 45 element reads to find three visible attacks. It uses
no elapsed-time threshold. Existing save recovery, Erase ordering, scoring,
signed alignment and Compose tests also passed.

Each guarded build ran this command from the task worktree on agent@tinni:

```bash
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

The guard admitted each command with at least 2048 MiB available and at least
10 GiB free disk space. It monitored memory and swap each second, with a
30-minute timeout. The recorded outcome for each run is **started at once**.
Each wait was 0.0 seconds; each command exited with code 0. Memory values
below are MiB. Swap growth is relative to the start of the command.

| Run | Admission | Final available | Start swap | Swap growth | Seconds |
| --- | ---: | ---: | ---: | ---: | ---: |
| first | 56337 | 56338 | 414 | 0 | 67.0 |
| second | 56005 | 53990 | 414 | 0 | 67.0 |
| final | 54901 | 54224 | 414 | 0 | 71.0 |

The [local logs and resource reports] retain the exact commands and readings.
The final build reports `BUILD SUCCESSFUL in 1m 9s`. The source diff has no
whitespace errors. The tracker check reports that each issue is under one
heading. The agent reviewed the changes to block sharing, atomic generation
verification, load error recovery and audio cleanup. Save verification still
reads the entire PCM file, but in bounded blocks without retaining a second
recording.

No phone measurements, phone installation, audio timing check, push or APK
publication were done. Phone measurements at 1, 10 and 30 minutes remain a
prerequisite for any future waveform cache. This task adds no cache and does
not claim those measurements.

[local logs and resource reports]: http://tinni/.local/state/kandev-pacer/t3/evidence/syncop-11/?f


## Completion evidence, 2026-11-03

Antti is the next actor. The implementation and required local checks are
complete. New capture has a tested memory bound, while existing recordings
remain available. Antti can review this record and the [completion receipt],
then settle the protected main thread to accept the result. The task remains
unchecked in Completed / Accepted until acceptance. There are no related
threads to settle, operational owner commands or agent-owned gaps.

The shared main checkout was clean before merge. Its base was
`d33fe43060aebc4810a07d353464f7b7842c2d98`. The sole delivery commit, in oldest
first order, is `596b3f96e7e167c9d827b723267189b44eb9ec28`. The merge was a
fast-forward to that same commit. No commit was made between the merge and
recording the checks. The task branch and worktree are retained. The worktree
is detached at the merged commit so the recorded checkout stays clean.

The native T3 tools confirmed this delivery identity before recording:

```text
thread: 6f6ac8fa-a41e-4d83-928b-33876a635d3c
run: run:thread:6f6ac8fa-a41e-4d83-928b-33876a635d3c:ordinal:1
```

The following checks were recorded from the clean merged checkout. The
receipt contains their exact commands, dependency hashes, exit codes and
timestamps. There is no dependency lockfile in this repository. The receipt
hashes the Gradle version catalogue and Nix shell definition. The build has
no editable checkout dependencies outside this repository. The existing Nix
channel and Gradle-version policy remain unchanged.

- **jvm-lint-apks:** Passed with exit code 0. The command reran all 145 JVM
  tests with no failures, errors or skipped tests, then checked Android lint
  and built debug, optimized unsigned release and Android-test APKs. Terminal
  output: `BUILD SUCCESSFUL in 36s`.
- **tracker-and-diff:** Passed with exit code 0. The tracker checker found each
  issue under exactly one heading. The diff check used the literal base and
  delivery commits above, excluded the tracker, task record and receipt from
  its scope, and found no whitespace errors.

The recording calls were guarded separately, one at a time. Both used
**started at once**, waited 0.0 seconds and completed with exit code 0. Memory
values below are MiB; swap growth is relative to command start.

| Record call | Admission | Final available | Start swap | Swap growth | Seconds |
| --- | ---: | ---: | ---: | ---: | ---: |
| jvm-lint-apks | 55483 | 55907 | 414 | 0 | 38.0 |
| tracker-and-diff | 55599 | 55605 | 414 | 0 | 1.0 |

Each recording call used the following form. Replace only the check ID with
`jvm-lint-apks` or `tracker-and-diff`; the receipt names the fixed clean checkout.
The resource guard around each call monitored the host throughout its run.

```bash
uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/1176a1a42f319ca92f52f73d94de52deb3d605d9eb85976345d54a578d6f67ca.evidence.json 'syncop [11]' jvm-lint-apks
```

No required check failed, was skipped or stopped. No recording fallback was
needed. The Android-test APK was built only. Phone performance and real audio
timing remain unverified; neither is claimed by this delivery. Phone
measurements remain required before any future waveform cache is added.
The [local logs and resource reports] include both record calls and their
memory reports.

[completion receipt]: 11-bound-session-memory-and-move-restore-and-export-off-the-main-thread.evidence.json
