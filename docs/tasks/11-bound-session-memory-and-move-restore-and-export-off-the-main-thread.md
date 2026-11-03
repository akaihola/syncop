---
depends-on: [6, 7, 15]
---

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
