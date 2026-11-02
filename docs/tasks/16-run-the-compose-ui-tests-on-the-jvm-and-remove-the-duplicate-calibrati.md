Agents can now run the Syncop screen regression tests without a connected
Android target. The tests use Robolectric on the JVM. The duplicate calibration
test is removed. Real-device audio checks are still required.

Tracker: [the Syncop tracker].

Agents cannot run Syncop screen checks without an attached Android target. Move the checks that use synthetic state to the JVM, so routine UI changes have automatic regression coverage. Preserve tests that need real hardware.

Source: new finding N3 in the "Status, 2026-10-19" section of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md).

## Problem

- `app/src/androidTest/` holds `ui/SyncopAppTest.kt` (204 lines) and
  `CalibrationLifecycleTest.kt` (67 lines). They need a connected device. No
  workflow runs them. `docs/tasks/4-stable-click-timing.md` records two
  failed runs with "No connected devices!".
- `CalibrationLifecycleTest` repeats
  `SyncopViewModelTest.shortRunKeepsEstimateAcrossEraseAndRecreation`, which
  runs on the JVM with Robolectric. Both tests put values straight into
  `updateCalibration`.
- Robolectric is already a test dependency.

## What to do

- Move `SyncopAppTest` to `app/src/test/`. Run it with Robolectric and
  `createComposeRule`. If a test needs a real device, keep it in
  `app/src/androidTest/` and write the reason in the test.
- Delete `CalibrationLifecycleTest`.
- Remove the androidTest dependencies that no test uses after the move.
- Update the "Tests" section of `docs/development.md`.

## Acceptance criteria

- `gradle testDebugUnitTest` runs the UI tests on the JVM, and they pass.
- No two tests check the same calibration behaviour.
- `docs/development.md` says which tests need a device and how to run them.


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


## Delivery record, 2026-11-02

The eight [screen tests] now run with Robolectric, Android 35, native graphics
and `createComposeRule`. Portrait uses 411 × 891 dp and landscape uses
891 × 411 dp, both at xxhdpi. Android resources are enabled for JVM tests.
The Compose test dependencies moved to the JVM test configuration. The unused
Android test runner dependency was removed from the build and version catalog.

The old clipping assertion compared the full paragraph width with the smaller
text node width. For example, it reported overflow for a 1161-pixel paragraph,
although the text ended at pixel 204 inside a 206-pixel node. The new assertion
checks each rendered line against the visible node bounds. It also rejects
vertical overflow and shortened lines. No app code changed.

The duplicate calibration lifecycle test was deleted. The four existing
[ViewModel calibration tests] remain unchanged. They cover saved estimates
after a short run and Erase, absent estimates, replacement estimates, and
manual offsets.

The [development guide] now identifies the JVM screen tests and explains how
to run future device-only tests and real-device audio checks.

### Checks before merge

Command for full checks:

```bash
nix-shell --run 'gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest'
```

The final full run passed: 70 JVM tests, including all eight screen tests;
Android lint; debug APK; unsigned release APK; and instrumentation APK.
The instrumentation APK has no test sources. It does not verify a device.
No APK was installed. No real recording was read or changed. No push or
deployment was done. Free disk space stayed above 10 GiB (about 12 GiB after
the build).

Earlier runs exposed one compile error from an unnecessary type argument,
then five false clipping failures. Native graphics alone and a change of
Android version and density did not remove those failures. A focused run
showed that the paragraph width caused the false result. The line-bounds
assertion fixed the failures without removing the layout checks.

### Resource reports before merge

Each command ran under a monitor with a 30-minute timeout. The monitor checked
available memory, swap growth and free disk space every two seconds.
It would stop the process group below 1024 MiB available memory, above
512 MiB swap growth, or below 10 GiB free disk space.

- **Run 1:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 56103 MiB; final 56145 MiB available; starting swap 406 MiB; swap growth 0 MiB; elapsed 78.0 s; exit 1.
- **Run 2:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 56133 MiB; final 55949 MiB available; starting swap 406 MiB; swap growth 0 MiB; elapsed 22.0 s; exit 1.
- **Run 3:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 56231 MiB; final 55567 MiB available; starting swap 406 MiB; swap growth 0 MiB; elapsed 22.0 s; exit 1.
- **Run 4:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.SyncopAppTest.defaultsAndTempoControls`. started at once; wait 0.0 s; admission 55882 MiB; final 55246 MiB available; starting swap 406 MiB; swap growth 0 MiB; elapsed 18.0 s; exit 1.
- **Run 5:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.SyncopAppTest`. started at once; wait 0.0 s; admission 54734 MiB; final 54451 MiB available; starting swap 406 MiB; swap growth 0 MiB; elapsed 22.0 s; exit 1.
- **Run 6:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest --tests fi.kaihola.syncop.ui.SyncopAppTest.defaultsAndTempoControls`. started at once; wait 0.0 s; admission 55317 MiB; final 55792 MiB available; starting swap 406 MiB; swap growth 0 MiB; elapsed 18.0 s; exit 1.
- **Run 7:** `nix-shell --run gradle --no-daemon --max-workers=2 testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest`. started at once; wait 0.0 s; admission 55781 MiB; final 53058 MiB available; starting swap 406 MiB; swap growth 2 MiB; elapsed 80.0 s; exit 0.


### Thread and acceptance

The delivery thread is
[Run the Compose UI tests on the JVM](t3-thread://v1/6ea20397-db73-4054-989e-07383fd5d8ba).
There are no supporting threads. Antti owns acceptance in this main thread.
Only Antti settles this thread. The acceptance checkbox stays unchecked.

[screen tests]: ../../app/src/test/java/fi/kaihola/syncop/ui/SyncopAppTest.kt
[ViewModel calibration tests]: ../../app/src/test/java/fi/kaihola/syncop/SyncopViewModelTest.kt
[development guide]: ../development.md#tests


## Recorded checks after merge

Base commit: `deb55ba51b02cdf4a6fb49b0dd438c953d6f7222`.
Delivery and merged commit: `d4d3e5df8b6401e6cd3eee97fb6785389bc7b3f6`.
The shared checkout stays on main. The task worktree is detached at the merged
commit and has no tracked or untracked changes. Its build outputs are ignored.
The worktree and task branch are retained.

The evidence recorder ran each command below from that clean worktree.
The JVM test output was removed first so all 70 tests ran again.
All eight screen tests passed, with no skipped tests, failures or errors.
Lint and the debug, unsigned release and instrumentation APK tasks passed.
The latter has no device-test sources. Real-device audio remains unverified
and outside this task. No device test was run or required for this move.

The scope check compared literal base and delivery commits. It confirmed that
app code and the existing ViewModel calibration tests did not change, all
eight screen test names remain, no instrumentation test sources remain,
the unused dependencies are gone, and the device instructions are present.
Manual review also confirmed that the four ViewModel calibration tests cover
separate calibration conditions.

This project has no dependency lockfile or editable local build dependency.
The receipt records SHA-256 hashes for the Gradle version catalog and Nix
shell declaration. The Nix shell uses the existing local Nixpkgs channel.

### Check: jvm-lint-builds

```bash
nix-shell --run 'gradle --no-daemon --max-workers=2 cleanTestDebugUnitTest testDebugUnitTest lintDebug assembleDebug assembleRelease assembleDebugAndroidTest' && python3 - <<'PYTEST'
import xml.etree.ElementTree as E
from pathlib import Path
roots=[E.parse(p).getroot() for p in Path('app/build/test-results/testDebugUnitTest').glob('TEST-*.xml')]
assert sum(int(r.get('tests')) for r in roots) == 70
assert all(int(r.get(k,0)) == 0 for r in roots for k in ('failures','errors','skipped'))
ui=next(r for r in roots if r.get('name') == 'fi.kaihola.syncop.ui.SyncopAppTest')
assert ui.get('tests') == '8'
print('PASS: 70 JVM tests; 8 Compose UI tests; no failures, errors or skipped tests')
PYTEST
```

Result: exit 0.

### Check: scope-calibration-docs

```bash
git diff --exit-code deb55ba51b02cdf4a6fb49b0dd438c953d6f7222 d4d3e5df8b6401e6cd3eee97fb6785389bc7b3f6 -- app/src/main app/src/test/java/fi/kaihola/syncop/SyncopViewModelTest.kt && git diff --check deb55ba51b02cdf4a6fb49b0dd438c953d6f7222 d4d3e5df8b6401e6cd3eee97fb6785389bc7b3f6 && python3 - <<'PYSCOPE'
from pathlib import Path
import re, subprocess
old=subprocess.check_output(['git','show','deb55ba51b02cdf4a6fb49b0dd438c953d6f7222:app/src/androidTest/java/fi/kaihola/syncop/ui/SyncopAppTest.kt'],text=True)
new=Path('app/src/test/java/fi/kaihola/syncop/ui/SyncopAppTest.kt').read_text()
assert set(re.findall(r'@Test\s+fun (\w+)',old)) == set(re.findall(r'@Test\s+(?:@Config\([^\n]*\)\s+)?fun (\w+)',new))
assert not list(Path('app/src/androidTest').rglob('*.kt'))
assert 'androidTestImplementation' not in Path('app/build.gradle.kts').read_text()
doc=Path('docs/development.md').read_text()
assert all(s in doc for s in ('createComposeRule', 'connectedDebugAndroidTest', 'real device', 'no device-only automated tests'))
assert 'CalibrationLifecycleTest' not in doc
print('PASS: all 8 screen tests retained; duplicate calibration test deleted; ViewModel tests and app code unchanged; device test instructions present')
PYSCOPE
```

Result: exit 0.

- **Evidence record build:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/501d1e710d6dac0a94a8ba903ea6372ed1be12c99ea5d2ccf7c67366e314a161.evidence.json syncop [16] jvm-lint-builds`. started at once; wait 0.0 s; admission 53643 MiB; final 52526 MiB available; starting swap 408 MiB; swap growth 0 MiB; elapsed 30.0 s; exit 0.
- **Evidence record scope:** `uv run /home/agent/my-knowledge/agents/steward/scripts/check-evidence.py record /home/agent/.local/state/kandev-pacer/t3/evidence/501d1e710d6dac0a94a8ba903ea6372ed1be12c99ea5d2ccf7c67366e314a161.evidence.json syncop [16] scope-calibration-docs`. started at once; wait 0.0 s; admission 52775 MiB; final 55439 MiB available; starting swap 408 MiB; swap growth 0 MiB; elapsed 2.0 s; exit 0.

The [recorded receipt] contains the commands, hashes, native thread and run
identity, timestamps, and check results. Steward can inspect this evidence.
Antti acts next: review the result and settle the main task thread to accept
it, or report a specific correction there. No operational action remains.

[recorded receipt]: 16-run-the-compose-ui-tests-on-the-jvm-and-remove-the-duplicate-calibrati.evidence.json
