---
depends-on: [16]
---

Tracker: [the Syncop tracker].

Syncop users can drag beyond the recording and then find that dragging back does nothing. Clamp or reset the accumulated gesture position so the playhead responds immediately at either end and after Erase.

Source: finding F8 and step 6 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its
"Status, 2026-10-19" section rates F8 as still open. The review described the state before this change.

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

Use the JVM Compose tests enabled by task 16 for pinch zoom and mixed pan/zoom.
No phone step is needed for this agent-owned regression proof.

[the Syncop tracker]: ../../TASKS.md

## Result, 2026-11-02

Syncop users could drag past the recording limits and then get no response
when they reversed the drag. The timeline now clamps the stored position
on each pan. It restarts the gesture handler when Erase clears the session.
The next drag uses the cleared playhead. The zoom level stays the same.

The change retains Compose transform gesture detection. It removes the
outer loop, which could not start another iteration. The tests now send
pointer events through the real Timeline composable on the JVM. They check
10 px reverse drags at both ends within one gesture, new content after
Erase, an empty session after Erase, repeated pinches, and combined pan
and zoom. The Erase test uses synthetic cleared state, not recordings or
a device. The test that repeated one marker-peak call was replaced.

- **Thread:** protected main thread
  `6b292d3b-b902-4458-a4c5-ab9338353ec4`. No related threads were started.
- **Review:** the change is limited to timeline gesture state, its JVM
  tests, the architecture guide, the development guide, and this record.
  The app still clamps the displayed playhead. Audio code is unchanged.
- **Regression proof:** the new tests were run against the old Timeline
  code at `f655504`. The reverse-drag test failed with position -8760000
  instead of 0. The Erase test failed with 420000 instead of 90000 frames.
  Both failures are expected and confirm that the tests detect the fault.
- **Before merge:** all 73 JVM tests passed with no failures, errors or
  skipped tests. Android lint, debug, unsigned release, and instrumentation
  APK builds passed. Nine tests are in TimelineScrollTest.
- **Limits:** no APK was installed, no real recording was changed, and no
  phone audio test was run. No push or deployment was made. Acceptance is
  unchecked. Antti must settle the main thread to accept the result.

### Commands and resource use before merge

The agent used the repository Nix shell. Each heavy command ran alone,
with a 30 minute timeout, memory and swap monitoring, and a 10 GiB free
space guard. No command was stopped by a resource guard. Free space stayed
above 10 GiB. The following reports contain no build output.

- **Initial gesture tests:** `nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.TimelineScrollTest'`. started at once; wait 0.0 s; MemAvailable 55445 MiB at admission and 53351 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 32.01 s; exit 0.
- **Old-code regression proof:** `nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.TimelineScrollTest'`. started at once; wait 0.0 s; MemAvailable 51473 MiB at admission and 54633 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 35.04 s; exit 1.
- **Full required checks:** `nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'`. started at once; wait 0.0 s; MemAvailable 54716 MiB at admission and 54376 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 66.03 s; exit 0.

### Checks at the merged commit

The agent ran the checks again on a clean, detached task worktree at
`2abf267549f3534291f67f7bbac23d2848bd2af2` after merging into local main.
The base commit was `bb7103c773e56df49cd34058ada5ad334a936e85`.
The only delivery commit is `2abf267549f3534291f67f7bbac23d2848bd2af2`.
The task branch and worktree are retained. Nothing was pushed or deployed.

- **Build and tests:** all 84 JVM tests passed, with no failures, errors or
  skipped tests. Nine TimelineScrollTest cases include reverse drags at
  both ends, the cleared playhead after Erase, repeated pinch zoom and
  mixed pan and zoom. Android lint and debug, unsigned release and
  instrumentation APK builds passed. No device tests were run.
- **Scope:** the literal base-to-delivery diff contains only Timeline,
  TimelineScrollTest, the architecture guide, the development guide, and
  this task record. The diff has no whitespace errors. Audio code and
  device-test boundaries are unchanged by this delivery.
- **Dependencies:** there is no dependency lockfile in this repository.
  The receipt records SHA-256 hashes of the dependency version catalogue
  and Nix shell. The acceptance commands use no editable local packages.
  The Nixpkgs channel is not pinned by this task.
- **Handoff:** native T3 configuration and thread reads confirmed thread
  `6b292d3b-b902-4458-a4c5-ab9338353ec4` and active run
  `run:thread:6b292d3b-b902-4458-a4c5-ab9338353ec4:ordinal:1`.
  No related threads or timeline implementation gaps remain. Antti is the next actor:
  review the result and settle this protected main thread to accept it,
  or report a correction here. Acceptance stays unchecked.
- **Receipt:** [recorded checks]. Both recorded checks passed with exit 0.
  The receipt includes the full rerunnable commands and results.

**jvm-lint-builds command:**

```bash
nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest' && python3 - <<'PYTEST'
import xml.etree.ElementTree as E
from pathlib import Path
roots = [E.parse(p).getroot() for p in Path('app/build/test-results/testDebugUnitTest').glob('TEST-*.xml')]
assert roots
assert all(int(r.get(k, 0)) == 0 for r in roots for k in ('failures', 'errors', 'skipped'))
timeline = next(r for r in roots if r.get('name') == 'fi.kaihola.syncop.ui.TimelineScrollTest')
required = {'reverseDragMovesAtOnceAtBothEnds', 'firstDragAfterEraseStartsAtZero', 'pinchZoomAccumulatesAcrossGestures', 'mixedPanAndZoomUsesAccumulatedZoom'}
assert required <= {t.get('name') for t in timeline.findall('testcase')}
assert all(t.find('failure') is None and t.find('skipped') is None for t in timeline.findall('testcase'))
print(f"PASS: {sum(int(r.get('tests')) for r in roots)} JVM tests; no failures, errors or skipped tests")
print('PASS: reverse drags at both ends, cleared playhead after Erase, repeated pinch zoom, mixed pan and zoom')
PYTEST
```

**timeline-scope command:**

```bash
git diff --check bb7103c773e56df49cd34058ada5ad334a936e85 2abf267549f3534291f67f7bbac23d2848bd2af2 && python3 - <<'PYSCOPE'
import subprocess
changed = set(subprocess.check_output(['git', 'diff', '--name-only', 'bb7103c773e56df49cd34058ada5ad334a936e85', '2abf267549f3534291f67f7bbac23d2848bd2af2'], text=True).splitlines())
assert changed == {'app/src/main/java/fi/kaihola/syncop/ui/Timeline.kt', 'app/src/test/java/fi/kaihola/syncop/ui/TimelineScrollTest.kt', 'docs/architecture.md', 'docs/development.md', 'docs/tasks/10-stop-the-timeline-drag-position-from-overshooting-the-ends-of-the-reco.md'}
print('PASS: only timeline gestures, their tests, and their documentation changed; audio and device-test boundaries unchanged')
PYSCOPE
```

### Resource use for recording

- **build recording:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/df72968852d44501cd5a7604b2c7c1ee26e4d543a07a8566a26f41bbdda59ba2.evidence.json 'syncop [10]' jvm-lint-builds`. started at once; wait 0.0 s; MemAvailable 55101 MiB at admission and 52549 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 69.05 s; exit 0.
- **scope recording:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/df72968852d44501cd5a7604b2c7c1ee26e4d543a07a8566a26f41bbdda59ba2.evidence.json 'syncop [10]' timeline-scope`. started at once; wait 0.0 s; MemAvailable 52441 MiB at admission and 52320 MiB at exit; starting swap 408 MiB; maximum swap growth 0 MiB; elapsed 1.0 s; exit 0.

[recorded checks]: 10-stop-the-timeline-drag-position-from-overshooting-the-ends-of-the-reco.evidence.json

### Tracker checks

The tracker invariant check passed. All numbered links resolve and each
number is unique. This task file links to the tracker. A broader check
found these older task files without a tracker link; they were retained
to keep this delivery within scope:

- [docs/tasks/3-zenfone8-auto-calibration.md](3-zenfone8-auto-calibration.md).
- [docs/tasks/5-check-the-2026-09-16-architecture-review-s-remediation-plan-against-th.md](5-check-the-2026-09-16-architecture-review-s-remediation-plan-against-th.md).
- [docs/tasks/7-keep-the-measurement-grid-phase-and-the-click-density-of-each-run-when.md](7-keep-the-measurement-grid-phase-and-the-click-density-of-each-run-when.md).
- [docs/tasks/8-make-recording-and-playback-stop-and-fail-predictably.md](8-make-recording-and-playback-stop-and-fail-predictably.md).
- [docs/tasks/9-mask-click-bleed-before-the-detector-reports-it-and-tie-calibration-to.md](9-mask-click-bleed-before-the-detector-reports-it-and-tie-calibration-to.md).
- [docs/tasks/11-bound-session-memory-and-move-restore-and-export-off-the-main-thread.md](11-bound-session-memory-and-move-restore-and-export-off-the-main-thread.md).
- [docs/tasks/12-keep-device-calibration-out-of-backups-and-give-exports-unique-names-a.md](12-keep-device-calibration-out-of-backups-and-give-exports-unique-names-a.md).
- [docs/tasks/13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md](13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md).
- [docs/tasks/14-correct-the-stale-statements-in-the-readme-architecture-development-an.md](14-correct-the-stale-statements-in-the-readme-architecture-development-an.md).
- [docs/tasks/15-put-startup-alignment-and-calibration-results-behind-narrower-recorden.md](15-put-startup-alignment-and-calibration-results-behind-narrower-recorden.md).

Steward owns the next tracker maintenance check: add the missing return
links in those existing task files. This does not limit the timeline
regression proof or require an owner decision for this task.
