# Documentation review, 2026-10-22

Checked local `main` at `b670146d03bf778643e6e1d6ff749efe24ae40a5`,
after the start move for [this task]. The worktree was rebased on that commit.
The earlier documentation fix, `4b2cf6a`, was already on main. No application
or build changes followed that fix before this check. The task's statement
that no documentation check had run was therefore out of date.

This review changes documentation only. It makes no new device claim and
does not run a device, emulator or GitHub Actions workflow.

## Documents read

The tracked-file inventory contained these nine Markdown documents outside
the task and review directories and the tracker. All nine were read in full;
the README and agent guide were read first. The tracker and this task were
also read for their workflow rules.

| Document | Result |
| --- | --- |
| [Project README] | Corrected feature claims; shortened setup and timing guidance |
| [Agent guide] | Added direct links to workflow and technical guides |
| [Architecture guide] | Corrected settings, calibration and persistence descriptions |
| [Development guide] | Clarified build versions, test scope and release checks |
| [Device guide] | Corrected code-dependent test guidance; kept measured values |
| [Memory index] | Linked current procedures and dated evidence |
| [Device record] | Fixed the findings link; linked the connection procedure |
| [Calibration record] | Read and kept unchanged; historical measurements |
| [Dated architecture review] | Read and kept unchanged; historical findings and proposals |

## Changes and code evidence

- **Project README.** Added the minimum Android version from [app build
  configuration], and click/grid choices and defaults from [ClickDensity],
  [MeasurementGrid] and [SyncopViewModel]. Described detected attacks instead
  of all attacks, matching [OnsetDetector] and [BeatColor]. Replaced the promise
  of full click rejection with the actual filter limit in `RecordEngine.consume`
  and `feedCalibration` in [RecordEngine]. Linked the architecture for timing
  details and the development guide for the build and signing steps. Those
  steps match [Nix shell], [app build configuration] and [release workflow].

- **Agent guide.** Replaced bare file names with direct links to the tracker
  rules and existing guides. Added device-test entry points. The code locations
  remain the single `:app` module in [Gradle settings], with [RecordEngine]
  and [Timeline] as the audio and timeline entry points. No new validation or
  permission rule was added.

- **Architecture guide.** Named the single module and production package from
  [Gradle settings] and [app build configuration]. Added the 6-second initial
  zoom and manual slider range from [SyncopApp]. Added playback-at-end behavior,
  stopped-only grid/density changes, manual default and preference lifetime
  from [SyncopViewModel]. Added foreground stopping from `MainActivity.onStop`
  in [MainActivity]. Documented late bleed masks from [RecordEngine], the strict
  amplitude and window-edge checks in `Calibration.analyse` in [Calibration],
  and the absence of a fresh auto estimate until three accepted bleeds.
  Startup alignment and a manual correction can still apply before that.
  Explained that Settings shows the stored estimate, not the latest run's
  detection status, as implemented by [SyncopApp]. Documented the settings
  saved by `persist`, the unsaved playback toggle, and Erase/relaunch defaults
  in [SyncopViewModel] and [SessionStore]. Linked the existing storage and
  masking issues. Kept calibration storage in the persistence section, linked
  device residuals to the device guide, and marked old verification as history.
  The historical values were not remeasured or changed.

- **Development guide.** Kept one main build recipe, with unsigned and signed
  output paths matching [app build configuration]. Explained that [Nix shell]
  uses the local Nixpkgs channel while [release workflow] selects Gradle 8.11.1.
  Removed claims that every sandbox blocks Nix and that every build must run
  in the background. Added the heap limit from [Gradle properties], the local
  lint task and the `:app:` task prefix from [Gradle settings] and the Android
  application plugin in [app build configuration]. Linked tuning values to
  [OnsetDetector], [ClickSynth] and [Calibration]. Clarified that
  [CalibrationLifecycleTest] uses synthetic windows and never starts the audio
  engine. [SyncopViewModelTest] covers similar preference state on the JVM;
  [SyncopAppTest] remains an instrumented Compose test. Listed the actual
  workflow triggers, secret gate and omitted debug/lint tasks from
  [release workflow]. Linked the agent guide for writing rules.

- **Device guide.** Kept USB observations and old coordinates as dated evidence,
  linked the device record, and required fresh UI bounds for a new test.
  Dialog text and transport descriptions match [SyncopApp]. Kept the raw-save
  procedure, package name and installation warning; these match [SessionStore],
  [MainActivity] and [app build configuration]. Removed the instruction to use
  Erase to clear a stale calibration value: `erase` preserves calibration and
  `updateCalibration` ignores null estimates in [SyncopViewModel]. Linked the
  repeat-run settings instead of repeating a near-zero target without its
  manual-offset condition. Documented the broad window and lack of a confidence
  check in [bleed analysis tool], and linked [RecordingCalibrationTest] for
  synthetic dense-click coverage. Device measurements remain unchanged.

- **Memory index and device record.** Made the index a short route to dated
  evidence and current instructions. Replaced the device record's wiki link
  with a normal relative link. The source-confirmed fix is still negative
  alignment padding in `AlignedInput.feed` in [RecordEngine]; persistent auto
  calibration is still in [SyncopViewModel]. The records do not establish
  current USB, network, installed-build or sandbox state. Device facts and
  metadata were preserved; the connection instructions now have one home.

## Status of the dated review

The dated review is an archive, not a current list of missing features. Its
header gives a 2026-09-19 review date despite the 2026-09-16 filename.

- **Fixed in source.** F1's one-click crash has a fewer-than-two-click branch
  in `Session.deviationMs` in [Session]. F2's detector origin is set by
  `detector.reset(startFrame)` in [RecordEngine]. The click-tail calculation
  now uses `previousClick` instead of reconstructing it from live tempo.
- **Partly fixed.** F4 has a stopped-session copy, save versions and a writer
  lock in [SessionStore], but the file pair is not atomic or range-validated.
  F5 rejects late, dense and unaligned windows in [RecordingCalibration];
  timely masking and route-specific calibration are still missing.
- **Still open.** F3's grid phase/history limit remains in [Session]. F6 still
  has unbounded joins and missing audio error handling in [RecordEngine] and
  [PlaybackEngine]. F7's full-buffer save/export and synchronous restore remain
  in [SessionStore] and [SyncopViewModel]. F8's unclamped gesture position remains
  in [Timeline]. F9 still has `allowBackup` without extraction rules in
  [Android manifest]. These are existing tracker proposals, not new work here.
- **Verification has changed.** JVM preference tests and instrumented tests
  now exist in [app test sources] and [instrumented test sources]. F10's
  release-only workflow remains, but much of its stale-document list was
  corrected by `4b2cf6a` before this review.

## Unresolved questions

- **Q1: Which local Gradle version is supported?** [Nix shell] does not pin
  Nixpkgs or Gradle; [release workflow] selects 8.11.1. This review did not
  resolve the shell or execute Gradle. The repository cannot establish that
  today's local version is the same as CI.

  **Recommendation:** Use the existing [build verification issue] to select
  and test one supported version. Keep the documentation explicit about the
  current difference until then.

- **Q2: Are the old device setup facts still true?** The [device record] gives
  a 2026-09-08 address and USB diagnosis. [SyncopApp] defines labels and layout,
  but cannot confirm phone coordinates or connection state.

  **Recommendation:** Keep these as dated observations. Verify them during a
  later authorized device test; do not infer new device facts from code.

- **Q3: Should the analysis tool reject uncertain input?** The
  [bleed analysis tool] uses `argmax` with no signal threshold. It can report
  an offset for silence or select an adjacent click at dense settings. It is
  unclear whether it should remain a maximum finder or become a detector.

  **Recommendation:** Document its current limit, as done here, and consider
  the draft below before using it as automatic acceptance evidence.

## Verification and limits

The source check covered Gradle task names used by the workflow, module and
package layout, SDK/JDK settings, signing branches, controls and defaults,
storage, calibration, UI labels and test placement. No Gradle task graph was
executed. The Android application plugin supplies `testDebugUnitTest`,
`assembleDebug`, `assembleRelease`, `lintDebug` and `connectedDebugAndroidTest`;
there is no custom task rename in the build files.

Local checks and memory records are in [this task]. Gradle JVM tests, Android
lint and APK builds were skipped for memory: sampled available memory was
about 2.4 to 2.7 GiB, while [Gradle properties] permits a 2 GiB heap before
compiler and test processes. This is a resource decision, not a passed build.
No device, emulator, release workflow or external link check was run.

The document check passed for 136 local links and anchors. The tracker checker
passed in both checkouts; all 17 numbered issue links resolve, each number
occurs once, and the six sections are in order. The extra backlink check found
13 existing task descriptions without a tracker link: [negative alignment],
[earlier architecture check], [session storage], [grid history], [audio lifecycle],
[click masking], [timeline overshoot], [session memory], [backup and exports],
[build verification issue], [earlier documentation fix], [engine interfaces]
and [JVM UI tests]. They were left unchanged under the task-file scope limit.
The steward can include these gaps in a later tracker maintenance run.

## Draft issues

- **D1: Reject uncertain bleed measurements.** In [bleed analysis tool], add
  silence/confidence checks, reject overlapping candidate windows, and report
  when no reliable offset exists. Verify silent, short, dense and valid
  quarter-note inputs. This is a proposal for the steward; no issue was filed.
- **Existing work.** Reuse [session storage], [grid history], [audio lifecycle],
  [click masking], [session memory], [timeline overshoot], [backup and exports],
  [build verification issue], [engine interfaces] and [JVM UI tests]. Their
  code changes are outside this documentation task. Do not create duplicates.

[this task]: ../tasks/17-check-syncop-s-readme-agent-guide-and-docs-against-current-main.md
[Project README]: ../../README.md
[Agent guide]: ../../AGENTS.md
[Architecture guide]: ../architecture.md
[Development guide]: ../development.md
[Device guide]: ../device-testing.md
[Memory index]: ../agent-memory/MEMORY.md
[Device record]: ../agent-memory/zenfone8-test-device.md
[Calibration record]: ../agent-memory/zenfone8-calibration-findings.md
[Dated architecture review]: ../2026-09-16-architecture-review-and-remediation-plan.md
[app build configuration]: ../../app/build.gradle.kts
[Gradle settings]: ../../settings.gradle.kts
[Gradle properties]: ../../gradle.properties
[Nix shell]: ../../shell.nix
[release workflow]: ../../.github/workflows/release.yml
[ClickDensity]: ../../app/src/main/java/fi/kaihola/syncop/model/ClickDensity.kt
[MeasurementGrid]: ../../app/src/main/java/fi/kaihola/syncop/model/MeasurementGrid.kt
[BeatColor]: ../../app/src/main/java/fi/kaihola/syncop/model/BeatColor.kt
[Session]: ../../app/src/main/java/fi/kaihola/syncop/model/Session.kt
[SyncopViewModel]: ../../app/src/main/java/fi/kaihola/syncop/SyncopViewModel.kt
[SessionStore]: ../../app/src/main/java/fi/kaihola/syncop/SessionStore.kt
[MainActivity]: ../../app/src/main/java/fi/kaihola/syncop/MainActivity.kt
[RecordEngine]: ../../app/src/main/java/fi/kaihola/syncop/audio/RecordEngine.kt
[PlaybackEngine]: ../../app/src/main/java/fi/kaihola/syncop/audio/PlaybackEngine.kt
[OnsetDetector]: ../../app/src/main/java/fi/kaihola/syncop/audio/OnsetDetector.kt
[ClickSynth]: ../../app/src/main/java/fi/kaihola/syncop/audio/ClickSynth.kt
[Calibration]: ../../app/src/main/java/fi/kaihola/syncop/audio/Calibration.kt
[RecordingCalibration]: ../../app/src/main/java/fi/kaihola/syncop/audio/RecordingCalibration.kt
[Timeline]: ../../app/src/main/java/fi/kaihola/syncop/ui/Timeline.kt
[SyncopApp]: ../../app/src/main/java/fi/kaihola/syncop/ui/SyncopApp.kt
[Android manifest]: ../../app/src/main/AndroidManifest.xml
[CalibrationLifecycleTest]: ../../app/src/androidTest/java/fi/kaihola/syncop/CalibrationLifecycleTest.kt
[SyncopViewModelTest]: ../../app/src/test/java/fi/kaihola/syncop/SyncopViewModelTest.kt
[SyncopAppTest]: ../../app/src/androidTest/java/fi/kaihola/syncop/ui/SyncopAppTest.kt
[RecordingCalibrationTest]: ../../app/src/test/java/fi/kaihola/syncop/audio/RecordingCalibrationTest.kt
[app test sources]: ../../app/src/test/
[instrumented test sources]: ../../app/src/androidTest/
[bleed analysis tool]: ../../tools/bleed_offsets.py
[session storage]: ../tasks/6-make-session-saves-atomic-and-validated-and-save-settings-when-they-ch.md
[grid history]: ../tasks/7-keep-the-measurement-grid-phase-and-the-click-density-of-each-run-when.md
[audio lifecycle]: ../tasks/8-make-recording-and-playback-stop-and-fail-predictably.md
[click masking]: ../tasks/9-mask-click-bleed-before-the-detector-reports-it-and-tie-calibration-to.md
[session memory]: ../tasks/11-bound-session-memory-and-move-restore-and-export-off-the-main-thread.md
[timeline overshoot]: ../tasks/10-stop-the-timeline-drag-position-from-overshooting-the-ends-of-the-reco.md
[backup and exports]: ../tasks/12-keep-device-calibration-out-of-backups-and-give-exports-unique-names-a.md
[build verification issue]: ../tasks/13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md
[engine interfaces]: ../tasks/15-put-startup-alignment-and-calibration-results-behind-narrower-recorden.md
[JVM UI tests]: ../tasks/16-run-the-compose-ui-tests-on-the-jvm-and-remove-the-duplicate-calibrati.md
[negative alignment]: ../tasks/3-zenfone8-auto-calibration.md
[earlier architecture check]: ../tasks/5-check-the-2026-09-16-architecture-review-s-remediation-plan-against-th.md
[earlier documentation fix]: ../tasks/14-correct-the-stale-statements-in-the-readme-architecture-development-an.md
