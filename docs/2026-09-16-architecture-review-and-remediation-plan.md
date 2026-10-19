# Syncop architecture review and remediation plan

Review date: 2026-09-19. Baseline: `e57d10425d034f1f19720a8fdafb9fb994437264`.

Task: `3d63f9ca-379f-4632-85e5-1bdf30e09a38`. Session: `d230c1ba-51ab-4c0b-91a4-0da58abf8755`. Kandev confirms the Astra Medium profile and Priority Kanban workflow.

This is a review for user approval. The steps below are proposals. No application fixes, tracker edits, commits, deployments, additional tasks, or additional sessions were made. Completion of this review does not authorize implementation.

## Architecture and scope

Syncop is a small, local Android timing trainer. Its single application module, Activity, ViewModel, and pure Kotlin signal processing are suitable for its purpose. Keep this structure. A service, database framework, dependency injection framework, native audio rewrite, or additional Gradle modules are not justified by the findings.

The main problem is the contract between parts. Audio samples, detected attacks, click history, calibration windows, UI state, and saved data do not always describe the same recording interval.

All 52 tracked files were inventoried and inspected. This includes 17 production Kotlin files, five Kotlin test files, all 13 Markdown files, both Python tools, all Gradle and Nix configuration, the manifest and resources, the release workflow, and ignore rules. There is one applicable repository AGENTS.md and no nested repository guidance. Architecture decisions are in docs/architecture.md and the task/device records; there is no separate ADR directory. Tests are JVM unit tests; no instrumented Android tests are checked in. The working tree was clean at review start.

In references below, `src/` means `app/src/main/java/fi/kaihola/syncop/`. Test paths use `app/src/test/java/fi/kaihola/syncop/`. Line numbers refer to the baseline above.

| Area | Responsibility and boundary |
| --- | --- |
| Entry and lifecycle | `src/MainActivity.kt:24` requests microphone permission and starts Compose. `onStop:40` stops transport. This is a foreground screen workflow, with no recording service. |
| State and control | `src/SyncopViewModel.kt:23` owns Session, engines, preferences, transport, tempo, grid, and playhead. Compose events call it directly. Audio worker callbacks also modify its state. |
| Model | `src/model/Session.kt:16` stores growing mono PCM16, click frames, and scored attacks. `ClickDensity` converts quarter-note BPM to click periods. `MeasurementGrid` selects scoring divisions. `BeatColor` maps error to color. |
| Record path | `src/audio/RecordEngine.kt:55` starts independent output and input threads. Output generates clicks in 480-frame chunks. Input aligns timestamps, drops samples or adds silence, appends PCM, runs calibration, then detects attacks. |
| Signal processing | `Biquad`, `ClickSynth`, `OnsetDetector`, and `Calibration` are small, mostly Android-independent units. The 4 kHz click is separated from the attack detector's 100 Hz to 2 kHz band. |
| Playback | `src/audio/PlaybackEngine.kt:22` streams Session in 960-frame chunks, optionally mixes stored clicks, and uses the playback head for progress. |
| UI  | `SyncopApp` provides transport, controls, settings, and portrait/landscape layout. `TempoControl` uses accumulated drag movement. `Timeline` scans PCM and draws clicks and scored attacks. |
| Persistence and sharing | `src/SessionStore.kt:26` saves raw PCM and JSON in private files. Device calibration is in shared preferences. WAV export uses a restricted, non-exported FileProvider and a user-selected share target. |
| Build and release | One Gradle Android application. Kotlin 2.1.0, AGP 8.7.3, JDK 17, min API 31, target/compile API 35. Dependencies are in the version catalog. Nix supplies the SDK. GitHub Actions builds signed releases on v-tags or manual dispatch. |
| External dependencies | Android audio hardware, permissions, timestamps, lifecycle, backup, and share targets. Build dependencies come from Google, Maven Central, Gradle Plugin Portal, Nix, and GitHub Actions. No backend, account system, network client, analytics, database, or native code was found. |

### Critical paths traced

1.  **Fresh recording and scoring:** Record button → ViewModel → two audio threads → click callbacks → Session click list → aligned PCM → calibration → detector → Session scoring → revision/playhead → Timeline. This exposes F1, F2, F3, and F5.
2.  **Stop, resume, Erase, and restart:** Activity or transport stop → worker joins → asynchronous save of the live Session → possible resume or clear/delete → next launch load. This exposes F2 and F4.
3.  **Playback and export:** selected playhead → player stream → optional click mix → completion callback; stopped Session → full WAV allocation → FileProvider → share chooser. This exposes F6 and F7. No share target was opened.
4.  **Calibration:** timestamp alignment → applied latency → queued output clicks → 270 ms input window → estimate → shared preferences → next run. This exposes F5 and F9. The historical negative-alignment fix is present.
5.  **Build and release:** catalog and Nix environment → unit tests → release signing from environment secrets → artifact → tagged GitHub release. This exposes F10. No signing keys were inspected and no APK was installed.

### Sound choices to retain

-   One small app module and direct control flow keep the code understandable.
-   Pure filters, synthesis, and scoring functions support fast JVM checks.
-   Frame-based positions avoid repeated conversion between time units.
-   Signed releases use environment secrets; keystore files are ignored.
-   FileProvider is non-exported and exposes only `cacheDir/export/`, with a read grant on the share intent. No broad filesystem share or network permission was found.
-   Device notes retain useful measured evidence and warn against automated share-sheet taps.

## Prioritized findings

Likelihood below means likelihood under the stated trigger, not measured population frequency. Effort is relative: S is a local change, M spans several modules or needs integration tests, and L changes the saved format or audio state contract. Change risk describes the proposed repair. P0 is an immediate correctness fault; P1 affects saved work or the core timing result; P2 improves reliability and verification.

| Rank | Finding | Status | Impact and likelihood | Effort / change risk | Dependencies |
| --- | --- | --- | --- | --- | --- |
| 1 / P0 | F1: scoring crashes with one click | Confirmed by execution | App failure during normal early recording; high when an attack arrives before click two | S / low | None |
| 2 / P1 | F2: resumed attacks use the wrong frame origin | Confirmed in the engine path | Wrong or missing markers on resumed recordings; high | S-M / medium | F1 regression coverage |
| 3 / P1 | F4: saves race with resume and Erase; file pair is not atomic | Confirmed unsafe interleavings, not device-reproduced | Lost, inconsistent, or restored erased recording; timing-dependent | M / medium | Define coherent Session snapshot |
| 4 / P1 | F3: grid lacks stable phase and recording history | Confirmed by execution and source | Incorrect green/red feedback; high for coarse grids or changed density | L / medium-high | F1, F2; F4 before format migration |
| 5 / P1 | F5: calibration windows lose their time origin; bleed masking is late | Confirmed in source and synthetic checks | Wrong next-run latency and unreliable bleed rejection; high at dense settings | M / medium-high | F2 frame contract |
| 6 / P1 | F6: audio failures and stop have no complete ownership contract | Confirmed missing handling; hardware impact unmeasured | Crash, stuck transport, unreleased audio, or blocked UI on faults | M / medium | Snapshot/ownership decisions from F4 |
| 7 / P2 | F7: unbounded recording copies and full-history drawing | Confirmed allocation and work growth; device thresholds unmeasured | Memory pressure and slow save/export/drawing in longer practice sessions | M / medium | F4  |
| 8 / P2 | F8: timeline retains out-of-range gesture position | Confirmed source/framework behavior; no device gesture test | Navigation appears stuck after dragging beyond an end; high for that gesture | S / low | None |
| 9 / P2 | F9: backup can transfer device calibration and private recordings | Confirmed configuration; no backup exercised | Incorrect latency on a different device; undocumented recording backup | S-M / low-medium | F4/F3 if storage paths change |
| 10 / P2 | F10: release-only checks and stale guidance leave gaps | Confirmed | Regressions detected late; misleading repair and test instructions | M / low | Add regression checks with each fix |

### F1. The first scored attack can throw

Evidence: `src/model/Session.kt:69-78`, `deviationMs(frame, grid, clickDensity)`, checks only for an empty click list. With one click, index is zero and line 75 reads `clicks[1]`. `addOnset:52` defaults to QUARTER. `src/SyncopViewModel.kt:59` calls this overload from the recording thread.

Probe: add one click at frame 24,000, then call `addOnset(24_000)`. Result: `IndexOutOfBoundsException: Index 1 out of bounds for length 1`. This is a normal startup state. A percussion attack after the first click can reach it. The recording thread has no exception boundary.

The existing Session tests use at least two clicks for grid scoring. The old overload with only a frame parameter does not have this fault.

### F2. Resume mixes local detector frames with absolute session frames

Evidence: `src/audio/RecordEngine.kt:58-59` reads the existing session length but resets the detector to zero. `consume:157-165` appends at the absolute input position, then forwards the detector frame unchanged. `src/audio/OnsetDetector.kt:67-70` resets its counter to zero. Calibration supplies an absolute `maskUntil` at `RecordEngine.kt:199-201`.

An attack 0.5 seconds into a run appended after 10 seconds belongs at frame 504,000. Calling the actual RecordEngine.consume path with this input emits 24,000 and appends PCM to a session length of 528,000. Thus markers and scoring refer to earlier audio. An absolute calibration mask can also suppress later attacks while the local detector counter catches up.

This is separate from the completed negative timestamp-alignment repair. That repair aligns PCM, but it does not set the detector's session origin. Stored onset order can become non-monotonic after resume, so do not assume sorted attacks when optimizing the renderer.

### F3. Click positions alone do not preserve measurement-grid phase

Evidence: `src/model/Session.kt:70` makes WHOLE mean nearest emitted click, regardless of click density. Lines 74-77 use each nearby click as a new grid anchor. For a grid coarser than the click stream, phase restarts at each click. Probe: quarter clicks at 24,000, 48,000, and 72,000 all score 0 ms against HALF. A half-note grid cannot contain three consecutive quarter-note clicks. WHOLE similarly accepts the second quarter click as exact.

`src/SyncopViewModel.kt:89-96` permits a new click density while stopped and passes that current density when rescoring the entire Session. `SessionStore.Meta:16-23` stores only one density and one tempo. It cannot describe segments recorded with different densities. Click gaps across stop/resume can also be treated as musical intervals. Old recordings can therefore change meaning when the grid or density changes. Probe: with the same click history, frame 60,000 scores 0 ms on an EIGHTH grid using QUARTER density, but -250 ms using EIGHTH density.

There is no explicit saved phase, segment boundary, or tempo map. Preserve emitted clicks for playback, but save enough recording-segment timing data to score consistently. The completed grid and density bullets in TASKS.md do not establish these missing cases.

### F4. Persistence has no transaction or ordered writer

Evidence: `src/SyncopViewModel.kt:151-153` launches independent IO saves that receive the live mutable Session. `erase:141-145` first calls stop, which can enqueue a save, then clears Session and deletes the files. No save job is awaited, invalidated, or serialized. A save can recreate files after Erase, or save different PCM and marker generations after resume. Repeated stops can also interleave writes.

`src/SessionStore.kt:30-36` overwrites PCM first and JSON second. An IO error or process interruption between them leaves no verified matching pair. `load:40-49` accepts the pair without a generation, length, sample-rate, or marker-order check, and suppresses all load errors with `getOrNull`. `delete:52` ignores failed deletion.

The Session lock is not a consistent boundary. ViewModel callbacks and Timeline use it, but `Session.append:25`, `pcmCopy:94`, and save metadata reads do not. Also, settings changed while stopped are not persisted unless another recording stops. `clicksOnPlayback` is never persisted.

These are confirmed code paths and valid schedules. Their frequency and filesystem-failure behavior were not measured on a phone. This finding is new relative to the current tracker.

### F5. Dense clicks break calibration scheduling, and the bleed mask arrives late

Evidence: `src/audio/Calibration.kt:15-19` requires a window beginning 20 ms before each click and lasting 270 ms. `src/audio/RecordEngine.kt:184-204` collects only one window at a time. Once a window completes, it starts the next queued click at the current input frame, even when that click's required window began much earlier. It does not correct the origin or drop the stale request.

At 300 BPM and SIXTEENTH density, clicks are 50 ms apart. A three-second synthetic signal with constant 10 ms bleed yields changing reported lags. In the window probe, the second window starts at frame 14,400 instead of 3,840. The estimate becomes about 0.125 ms despite the fixed 10 ms input lag. Calling the actual RecordEngine.feedCalibration path gives the same 0.125 ms estimate and leaves 48 of 59 queued clicks unprocessed at three seconds. This proves a scheduling defect, not a new claim about the historical Zenfone symptom.

There is a second defect. `consume:163-164` detects attacks as input arrives, but the mask is set only when the entire calibration window completes. For ordinary small positive lags, the detector has already processed the bleed roughly 250 ms earlier. On a resumed run, F2 adds a frame-origin mismatch. Pure click rejection tests only establish that one synthetic click level stays below the detector floor.

An actual consume-path probe with only full-amplitude ClickSynth templates at 10 ms lag, fed in 480-frame blocks, reports attacks at 24,480, 48,480, and 72,480 despite calibration masks. This is synthetic input, not measured speaker bleed. The signal detector may still reject many real clicks through filtering. The review does not claim every real click creates a false attack. Add an engine-level test to distinguish filtering from timely masking.

### F6. Audio startup, IO, failure, and stop are not one controlled lifecycle

Evidence: `src/audio/RecordEngine.kt:55-104,110-154` has no try/finally around audio construction, start, read, write, stop, and release. A negative read loops forever at line 129. Output ignores the write result at line 100 and advances by the whole chunk. `PlaybackEngine.kt:32-60` has the same write/result and cleanup gap.

Android documents short writes and error results even for blocking writes under fault conditions. Counting unaccepted samples can corrupt click timing. See [AudioTrack.write](https://developer.android.com/reference/android/media/AudioTrack#write(short%5B%5D,int,int)).

`SyncopViewModel.kt:120,127` marks transport active before audio startup succeeds. There is no engine error callback. `RecordEngine.stop:68-71` and `PlaybackEngine.stop:27-29` join workers from UI/lifecycle calls without a bound or a way to release blocked IO first. Do not assume the normal short read duration is a stop guarantee.

The shared state has mixed ownership: audio threads update playhead, revision, calibration preferences, and transport; the UI mutates controls; persistence reads Session independently. Compose background state writes are not, by themselves, proof of a fault. The absence of a consistent Session snapshot and transport transition protocol is the concrete risk.

No hardware fault, route change, permission revocation, or long blocked read was injected. These are reliability risks supported by missing handling, not observed device failures.

### F7. Resource use grows with recording duration

Evidence: `src/model/Session.kt:17,103-107` retains the entire recording in one growing array. `clear:88-92` does not reduce its capacity. Save and export each allocate a full PCM copy plus a byte buffer in `SessionStore.kt:31-34,58-66`. Load reads a full byte array, creates a short array, then copies into Session. Load in `SyncopViewModel.init:75-83` and export in `MainActivity.shareWav:45-46` run synchronously from the main thread.

At 48 kHz PCM16 mono, audio alone uses 5.76 MB per minute. A 30-minute session is 172.8 MB of PCM; a save/export holds at least three PCM-sized buffers, over 518 MB before Session spare capacity, metadata, and other app allocations. This is an allocation calculation, not a measured crash threshold.

`src/ui/Timeline.kt:125-131` scans up to the visible PCM range on each draw. At 30 seconds this is about 1.44 million samples. Lines 141-149 search all onsets again for each nonzero pixel column. This grows as display width times total onset count, even for offscreen history.

For this app, first bound supported duration and remove avoidable copies. Add indexed visible markers and cached waveform peaks only with a representative device profile. Do not replace the audio stack based on these counts alone.

### F8. Timeline overscroll accumulates outside the visible range

Evidence: `src/ui/Timeline.kt:67-80` initializes `scrollPosition` outside `detectTransformGestures`. The detector itself handles successive gestures. Cached Compose Foundation 1.7.6 bytecode confirms its call to `awaitEachGesture`; the [AndroidX source](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/TransformGestureDetector.kt) has the same structure.

`SyncopApp.kt:68` clamps the displayed playhead, but the local accumulator remains unbounded. After dragging far before zero, a small reverse drag still computes a negative value. The user must undo the hidden overshoot before the timeline moves. Erase while already stopped can also leave this accumulator inconsistent with the cleared playhead.

Existing `TimelineScrollTest.kt:18-38` checks arithmetic helpers, not pointer state. Its marker test at lines 49-55 repeats the same function call without changing an offset or zoom. It cannot validate the named UI behavior. No device gesture test was performed in this review.

### F9. Backup policy conflicts with device-specific calibration

Evidence: `app/src/main/AndroidManifest.xml:8` enables backup without extraction rules. `src/SyncopViewModel.kt:26-27,62,82` stores and restores calibration in ordinary shared preferences. Session PCM/JSON use filesDir.

Android includes shared preferences and private files by default, so recordings and a device-specific latency value are eligible for backup and restore. The app can apply an estimate from a different phone. Android lint also reports DataExtractionRules at manifest line 8. This is a platform-backed inference from configuration, not evidence that any recording was uploaded. See [Android Auto Backup](https://developer.android.com/identity/data/autobackup).

The same calibration value is also reused across audio routes. The practical route sensitivity needs device measurement. Exclude device calibration from transfer and define route invalidation. Decide explicitly whether recordings should enter cloud backup; document that policy and the platform quota.

### F10. Tests run too late, and documentation mixes current and historical behavior

Evidence: `.github/workflows/release.yml:3-6` runs only on tags and manual dispatch. It checks signing secrets before testing at lines 20-27. Its build at line 53 runs unit tests and assembleRelease, but not assembleDebug or lint. There is no ordinary PR/push verification workflow. The completed tracker requirement to build both APK types is not enforced by this workflow.

`shell.nix:3,11-12,20,27` uses the ambient nixpkgs channel, latest Android tools, and unpinned Gradle. CI specifies Gradle 8.11.1; this review's shell resolved 8.14.4. This is a repeatability gap, not evidence that either version cannot build the app.

Documentation corrections supported by code:

-   `docs/architecture.md:18` says no subdivisions; the app now has density and measurement-grid controls. Its module table omits both model types.
-   `docs/architecture.md:193-205` describes the old gesture capture and portrait lock. Current code accumulates gestures and supports landscape. Keep F8 as a distinct remaining fault.
-   `README.md` says the detector band ends at 2.5 kHz; code and architecture use 2 kHz.
-   `docs/agent-memory/MEMORY.md:2` and the calibration note's frontmatter still blame claps. The body explicitly rejects that explanation for the investigated symptom.
-   `docs/device-testing.md`, “Pull the raw recording,” says data is on disk after stopping. Save is asynchronous and gives no completion signal. The debug installation recipe uninstalls the app and needs an explicit data-loss and backup procedure.
-   `docs/development.md:30-35` omits newer density and timeline helper tests. It needs an explicit distinction between helper coverage and UI/audio integration coverage.
-   The release guide overstates versionCode installation rules: distinguish a downgrade from reinstalling the same version. Verify the revised instructions against the actual distribution procedure.

## Backlog reconciliation

All current issue bullets are under Completed. Unverified proposals, Ordered backlog, Scheduled, In Progress, and Accepted are empty. The duplicate-heading check passes. All four numbered links resolve, and all four docs/tasks files have tracker references.

Do not repeat the earlier tracker maintenance or move these bullets during this review.

| Existing item | Relationship to this review |
| --- | --- |
| \\[1\\] Tempo dial direction | Direction is implemented by `TempoControl.kt:70,117`. No new direction defect established. Retain the requirement. |
| \\[2\\] Main-screen rhythm controls | Both controls and quarter-note defaults are present. F1/F3 concern scoring, not control placement. Extend verification of the existing grid/density items rather than recreate the feature plan. |
| \\[3\\] Zenfone auto-calibration | Negative alignment is padded and calibration survives Erase in preferences. Keep the recorded fix. F2/F5/F9 are separate limits. |
| \\[4\\] Stable click timing | F5 fits the broader timing requirement. Extend its evidence to dense clicks, resume, and route changes. Do not claim the old six-run device result validates all settings. |
| Completed drag, pinch, landscape, color, and marker items | Current code implements changes. F8 needs boundary gesture tests; the general old “unfixed” architecture notes are inaccurate. |
| Completed debug/release and APK download items | Release workflow exists. F10 addresses the missing ordinary verification and debug build, not creation of another distribution system. |
| F4, F6, F7, F9 | No equivalent detailed issue was found in this tracker snapshot. Keep their proposed work here pending approval. |

Task documents are requirements or historical records, not proof of current device acceptance. The two timing documents intentionally distinguish the broad stability requirement from the specific negative-alignment repair. Keep that distinction.

## Ordered remediation plan

The order removes immediate crashes and false positions first, protects saved work before changing its format, then fixes scoring and calibration. Device and performance work comes after those contracts are stable. Each step includes its own regression coverage and documentation updates. Do not wait until the last step to test earlier changes.

### Step 1. Repair startup and resumed frame handling

Addresses F1 and F2. Prerequisites: none.

-   In Session, define safe scoring for zero or one click. Use a known emitted click or mark the score unavailable until sufficient timing data exists; do not infer a period from missing data.
-   In RecordEngine/OnsetDetector, use one documented session-frame origin for detector callbacks and masks. Prefer an explicit detector reset origin or one conversion boundary.
-   Preserve the existing timestamp drop/pad behavior.
-   Add tests for no clicks, one click, first attack, two appended runs, negative alignment padding, and bleed masks during a resumed run.
-   Update architecture time-model and resume descriptions.

Acceptance: one-click scoring does not throw. A hit 0.5 seconds into a run starting at frame 480,000 is recorded near 504,000 within the detector's 10 ms tolerance. A calibration mask suppresses only its intended session range. Existing filter, color, and alignment tests pass.

Benefit: removes the fastest route to app failure and repairs the basic timing position.

Migration/rollback: no mandatory file-format change. Old saved attack positions may already be wrong; do not silently shift them without run history. Keep PCM intact and state that old markers may require re-analysis. A code rollback must not rewrite saved sessions.

### Step 2. Make save, load, resume, and Erase consistent

Addresses F4 and establishes the ownership boundary needed by F6/F7. Prerequisite: Step 1 tests.

-   Define a coherent Session snapshot covering PCM length, click history, onsets, and metadata. All writers must follow the same ownership rule.
-   Serialize persistence operations. Capture data for a particular recording generation; invalidate or finish older saves before Erase can complete.
-   Commit one recoverable session generation. Temporary files plus a committed manifest/generation, or one atomic container, are enough. Renaming two files independently is not a transaction.
-   Validate lengths, supported format, marker order/range, and settings before publishing loaded data. Preserve the last valid copy and report failures.
-   Add explicit save completion/error state. Do not rely on a coroutine first launched during ViewModel clearing.
-   Persist user settings when changed, separately from recording saves where appropriate.
-   Update the architecture persistence section and raw-pull instructions.

Acceptance/tests: deterministic tests pause writes before and after each file operation, then run stop/resume, stop/Erase, rapid successive saves, and simulated interruption. Restart must load either the complete previous generation or the complete new one. Erased data must not reappear. Corrupt input and low disk space must produce a recoverable message, not silent replacement. Stopped settings survive relaunch.

Benefit: protects the user's recording and gives later model changes a safe storage boundary.

Migration/rollback: read the existing PCM/JSON pair as a legacy format, validate it, and keep it until the new generation is verified. Do not delete the only readable copy. Document whether older app versions can read the new format and how to export/recover before downgrade.

### Step 3. Preserve recording timing history and grid phase

Addresses F3. Prerequisites: Steps 1 and 2.

-   Define the phase of WHOLE/HALF grids relative to the first quarter beat. Use one phase across a segment.
-   Add the minimum timing metadata needed for run boundaries, click density, and tempo changes. Retain actual emitted click frames for playback.
-   Score attacks within their own segment. Do not derive tempo from the pause between runs or apply the latest density to all earlier audio.
-   Give a newly captured attack a stable final score when the needed timing interval is known.
-   Update Session, ViewModel, RecordEngine, SessionStore, relevant model tests, and architecture. Add these acceptance cases to the existing rhythm-control/grid work when implementation is approved.

Acceptance/tests: parameterize all five click densities and six grids. Cover 120 BPM, tempo changes, ties, first/last clicks, coarse-grid phase, and mixed-density resumed recordings. Consecutive quarter clicks must not all be zero on a half-note grid. Changing density for a new run must not change historical scores. Save/load must preserve results.

Benefit: makes the app's central green/red feedback trustworthy across its advertised controls.

Migration/rollback: legacy files cannot always reveal historical density or pause boundaries. Preserve their PCM and markers. Mark uncertain history or use a documented legacy scoring mode; do not invent segment history. Version new metadata and retain a recovery/export path.

### Step 4. Make audio transport stop and fail predictably

Addresses F6. Prerequisite: Step 2 ownership contract. Can follow Step 3 without depending on its grid algorithm.

-   Give each run one owner and identifier. Publish starting, running, stopping, stopped, and error outcomes through a small explicit protocol.
-   Handle construction/start exceptions, negative reads, short writes, and dead audio objects. Advance output counters only for accepted frames.
-   Release both streams in finally paths; one worker failure must stop its partner.
-   Stop without blocking the main thread on an unbounded join. Unblock audio IO, confirm worker termination, then allow a new run. A timeout must not leave a hidden worker using Session.
-   Transfer stable run settings to workers and return batched progress to the UI. Keep real-time loops free of storage operations.
-   Add narrow injectable audio IO adapters for lifecycle tests. Do not introduce a general framework.
-   Document foreground-only behavior, interruptions, and error recovery.

Acceptance/tests: fake start failure, permission denial, negative read, short write, blocked read, output failure, repeated stop, and rapid play/record switching. Each run must finish once, release resources, and leave a usable transport state. Device smoke tests cover Home/return, rotation, permission changes, wired/headset route changes, and playback completion.

Benefit: prevents fault paths from damaging timing or leaving the app stuck.

Migration/rollback: no saved-format migration. Keep adapter and transport changes reviewable separately from DSP changes. Do not restore the old implementation on a live stream; stop fully before changing versions.

### Step 5. Correct calibration scheduling and masking

Addresses F5 and route-related F9. Prerequisites: Steps 1 and 4.

-   Bind each calibration window to its actual absolute start frame.
-   At dense settings, select clicks far enough apart for calibration, or use a bounded rolling input buffer. Reject stale requests instead of collecting a window from the wrong position. Do not retain an ever-growing queue.
-   Resolve multiple candidate clicks within a window and require confidence before updating latency.
-   For bleed rejection, use a timely, narrow range or delayed detection over a bounded buffer. A late mask cannot remove an attack already emitted. Verify that a true clap near a click remains detectable.
-   Snapshot applied manual/auto latency consistently for the run. Keep the last valid estimate when a short run has fewer than three valid observations.
-   Invalidate or select calibration when the audio route changes; retain the verified negative alignment fix.
-   Update architecture calibration notes, device procedure, and the existing stable-click-timing verification record.

Acceptance/tests: synthetic constant 10 ms bleed must remain constant at 300 BPM/SIXTEENTH instead of converging near zero. Cover all supported densities, negative lag, silence, headphones, missing timestamps, warm/cold starts, simultaneous instrument attacks, and resumed runs. Pending calibration work stays bounded. On Zenfone/Fairphone or available equivalents, record raw-PCM results across cold/warm, Erase, restart, and routes. Treat the earlier 0.0–0.4 ms Zenfone result as a historical target under its original conditions, not a universal tolerance.

Benefit: stops calibration from introducing systematic scoring error on the next run.

Migration/rollback: preserve known-good estimates until a new estimate passes validation. Version or invalidate estimates whose route/provenance is unknown. Allow manual correction and a clear recalibration path. No automatic device deployment is part of this review.

### Step 6. Bound session costs and repair navigation

Addresses F7 and F8. Prerequisite: Step 2; marker indexing also requires Step 1.

-   Move restore/export IO off the main thread and report progress/errors.
-   Stream WAV and saved PCM in bounded blocks. Avoid holding a second full byte representation.
-   Set a tested duration/memory limit with a visible safe-stop behavior. Release large capacity after Erase. If required practice duration exceeds practical RAM, use an append-only PCM file with a bounded read buffer rather than a new database layer.
-   Profile representative 1-, 10-, and 30-minute recordings on a target phone. Limit marker work to the visible range. Add cached waveform peak levels only if measurements show they are needed.
-   Clamp the gesture accumulator itself. Reset it at the real gesture boundary or synchronize it with the authoritative playhead, including Erase.
-   Replace the repeated-call marker test with actual gesture/render-state verification. Keep tempo drag behavior from task 1.
-   Document the supported session limit and expected export behavior.

Acceptance/tests: save/export produces byte-correct WAV for empty, short, and longest-supported recordings. Failed export leaves the Session intact. Memory stays within a documented measured budget. UI remains responsive during restore/export; record drawing and stop latency on the target phone. At either timeline end, a small reverse drag moves immediately, including after lifting the finger or Erase. Pinch and mixed pan/zoom still work.

Benefit: protects normal practice sessions as their duration grows and removes a visible navigation fault.

Migration/rollback: if storage layout changes, use Step 2's generation/migration scheme. Preserve legacy PCM. Keep rendering optimizations independent so they can be reverted without changing audio data.

### Step 7. Set backup, calibration, and export retention policy

Addresses F9 and the lower-priority export issue below. Prerequisite: final storage layout from Steps 2/3/6.

-   Exclude device/route calibration from cloud backup and device transfer using API-31-appropriate extraction rules or no-backup storage.
-   Make a documented choice about recording backup. Explain backup limits and export as a separate user action.
-   Ensure restore starts with a valid calibration state for the current device.
-   Give exports a defined retention lifetime. Avoid reusing one shared URI for different recordings, and define whether Erase removes cached exports.
-   Keep FileProvider restricted and avoid automated taps into user share targets.

Acceptance/tests: inspect the merged manifest; test backup/restore with disposable data on a test device. A different device must not inherit the old calibration. Confirm that only an explicit share grants access and that an old URI cannot expose a later recording. Verify the chosen Erase/export-retention behavior.

Benefit: aligns “device calibration” and “private recording” with actual Android storage behavior.

Migration/rollback: rules do not retroactively remove previously shared copies. State this limitation. Reset only device calibration, not user recordings, when migrating the preference policy.

### Step 8. Establish ordinary verification and reconcile guidance

Addresses F10 and closes documentation work from every step. Prerequisites: regression tests added with Steps 1–7; an initial CI-only change can be made early after approval.

-   Add a PR/push workflow without signing secrets. Run unit tests, lint, assembleDebug, and an unsigned optimized release build.
-   Keep publishing separate and explicit. Grant contents-write only to the release job that needs it.
-   Pin/document the same supported Gradle version locally and in CI. A Gradle wrapper is sufficient; pin Nix inputs if Nix reproducibility is required.
-   Add focused SessionStore and engine integration tests. Use Compose tests for the actual gesture/control behavior. Avoid tests that merely repeat the implementation.
-   Update README, architecture module/time/persistence sections, development coverage/release instructions, device-testing recovery/save-completion steps, and contradictory agent-memory summaries.
-   Preserve historical measurements with date, build identity, device, settings, and test scope. Do not erase the original successful Zenfone record.
-   Reconcile approved regression work with existing numbered tasks before any later tracker edit. Run the existing tracker checker and verify links. This review does not make those edits.

Acceptance: an ordinary proposed change can be checked without release secrets. Both build types, unit tests, and lint have explicit results. New tests fail against the faulty baseline. Every supported claim has either a current test/device record or an explicit limitation. Documentation no longer claims portrait-only mode, no subdivisions, or immediate save completion.

Benefit: catches recurrence before tagging and prevents future work from following stale diagnoses.

Migration/rollback: no user-data migration. Test CI changes without publishing; never use a release tag to check a draft workflow.

## Lower-priority findings and questions

-   `src/audio/RecordEngine.kt:98` reconstructs the previous click as `nextClick - beatFrames()`, reading the live tempo again. A tempo change between chunks can lose or misplace a click tail. Store the emitted click position and add a chunk-boundary tempo-change test as part of Step 4.
-   Output click callbacks happen before the blocking write, while PCM length follows input. At stop, scheduled clicks can extend beyond captured PCM. Test sorted/in-range click history across high-density resume before relying on binary search. The exact device stop behavior was not measured.
-   `OnsetDetector.kt:19,57` imposes an 80 ms refractory interval. Dense grids do not imply that every dense attack can be detected. Document and test this limit before changing thresholds; lowering it can add false positives.
-   `tools/bleed_offsets.py:main` always selects a maximum without a silence/confidence check. At dense settings it can select an adjacent click. Use a confidence and spacing check before treating script output as latency evidence.
-   `SyncopApp.kt:98,139-160` places controls in a 280 dp landscape column. Five button widths total 292 dp before horizontal padding. Exact clipping/shrinking depends on Compose layout, so test small landscape screens and large fonts. Transport icons change to Stop while their labels remain Play/Record. Timeline has no non-color timing readout or seek semantics. Address these after core correctness.
-   `SessionStore.kt:57` always exports to the same filename, and `delete:52` leaves that cache file. A recipient with a retained URI may see a later overwrite. Step 7 defines retention and unique export behavior.
-   No license file was found. Clarify intended reuse rights if external contributions or redistribution are expected.
-   Dependency versions were inventoried, not audited for vulnerabilities. No unsubstantiated CVE or “outdated dependency” finding is made.

## Review limits and completion gate

The evidence separates source-confirmed defects, synthetic execution, and historical device records. No phone, emulator, real audio route, backup service, permission revocation, signing secret, or release upload was exercised. No timing, memory, or UI latency claim is presented as a new device measurement.

The completed tracker items were assessed against this checkout only. No other task or maintenance worktree was changed. All proposed implementation and data migration work requires a later user decision.

The review is complete when this report and the verification results below are saved in this task plan and are ready for user review. It is not an instruction to start Step 1 automatically.

## Verification results

Checks ran against the unchanged baseline. The Android build used a git archive in `/tmp/syncop-architecture-review/project`. Synthetic probes and logs also stayed under `/tmp/syncop-architecture-review/`.

| Check | Result |
| --- | --- |
| Repository inventory | 52 tracked files; 22 Kotlin files including tests; 13 Markdown files; one workflow |
| Tracker validation | `python3 tools/check_tasks_md.py TASKS.md` passed |
| Task-document links | All four numbered links resolve; no orphan docs/tasks file |
| Full JVM suite | 22 tests, zero failures, zero errors |
| Debug APK | Built successfully |
| Optimized release APK | Built successfully without deployment |
| Android lint | Completed, zero errors, 21 warnings |
| First-click probe | Reproduced IndexOutOfBoundsException in Session.addOnset |
| Resume probe | Actual RecordEngine.consume returned attack frame 24,000 for a run starting at 480,000; expected near 504,000 |
| Coarse-grid probe | All three consecutive quarter clicks scored zero on HALF |
| History probe | Same frame/history scored 0 or -250 ms when only supplied density changed |
| Dense calibration probe | Actual feedCalibration estimated 0.125 ms for constant 10 ms bleed; 48 pending clicks remained from 59 |
| Mask timing probe | Click-only synthetic input produced three detected attacks despite calibration masks |
| Compose dependency check | Cached Foundation 1.7.6 bytecode confirms detectTransformGestures calls awaitEachGesture |
| Repository state | Clean after review; baseline commit unchanged |

The full command was `gradle --no-daemon -p /tmp/syncop-architecture-review/project testDebugUnitTest assembleDebug assembleRelease lintDebug`, in the documented Nix shell. It completed successfully in 3m 3s on the dependency-enabled retry. An earlier offline attempt passed the tests and produced the debug APK, but lint model generation could not resolve uncached `androidx.collection:collection:1.4.0`. That was an environment limit, not a source failure.

The resolved local build used JDK 17.0.20.1 and Gradle 8.14.4. CI still specifies 8.11.1. The 21 lint warnings comprise dependency-version notices and backup/icon resource warnings. They are not proof that a broad dependency upgrade is required. Gradle also reports deprecated features ahead of Gradle 9; identify their owner before upgrading.

Probe method: compile the unchanged model, DSP, and RecordEngine sources with cached Kotlin 2.1.0 and Android API stubs. Call the engine's input-processing methods without constructing audio hardware, using reflection only in the temporary probe. Feed deterministic PCM in the same 480-frame blocks as recording. Dense-click input uses 300 BPM, SIXTEENTH density, and 10 ms bleed. The mask probe uses full-amplitude ClickSynth templates; it does not represent measured microphone gain. These probes establish the code defects while leaving hardware behavior unclaimed.

Temporary evidence:

-   `/tmp/syncop-architecture-review/probe.log`
-   `/tmp/syncop-architecture-review/ReviewProbe.kt`
-   `/tmp/syncop-architecture-review/run_probe.py`
-   `/tmp/syncop-architecture-review/gradle-online.log`
-   `/tmp/syncop-architecture-review/project/app/build/test-results/testDebugUnitTest/`
-   `/tmp/syncop-architecture-review/project/app/build/reports/lint-results-debug.xml`

Temporary files can be removed by environment cleanup. This plan contains the durable findings, triggers, measured probe outputs, references, and acceptance criteria.

## Status, 2026-10-19

This section records which findings and steps are done on `main`. Issue [5] in `TASKS.md` asked for this check. The text above this section is the original review. This check did not change it.

### Method and limits

-   Range: the 41 commits from the review baseline `e57d104` to `744a8d5`. The last code change is `0c2dd6f` from 2026-09-27. Issue [5] says 68 commits. That number counts by date from 2026-09-16, so it includes commits that are older than the baseline.
-   The file name gives 2026-09-16 as the review date. The review text gives 2026-09-19, the same day as the baseline commit.
-   Line numbers in this section refer to `main` on 2026-10-19, not to the baseline. As above, `src/` means `app/src/main/java/fi/kaihola/syncop/`.
-   The check read the source, the tests and `git log` for each path. No Gradle build ran, because Android Gradle builds are not available on this host. No phone was used.
-   Only F3 needed execution. A Python copy of the grid variant of `Session.deviationMs` gave the review's probe results again: 0, 0 and 0 ms for three quarter clicks on the 1/2 grid, 0 ms for the second click on the 1/1 grid, and 0 or -250 ms for the same frame with QUARTER or EIGHTH density. The copy is a transcription, not the Kotlin code. The Kotlin logic at `src/model/Session.kt:69-78` is the same as at the baseline, except for the fewer-than-two-clicks guard.
-   The last recorded test run is in `docs/tasks/4-stable-click-timing.md`. All 46 JVM tests passed on 2026-09-21. Commits 3bce99b, a422dda, 44e8b5f and 0c2dd6f added tests after that run. The repository has no record of a run for them.

Verdicts use four words. "Done" means the code and the tests do what the item asks. "Partly done" means some parts are done, and the table names the open parts. "Still open" means no commit changed the behaviour. "Obsolete" means the item no longer applies. No item is obsolete.

### Findings

| Finding | Verdict | Evidence on `main` | Issue |
| --- | --- | --- | --- |
| F1 | Done | d65a77d. `src/model/Session.kt:70` uses the nearest click when the session has fewer than two clicks. `SessionTest.quarterDefaultsHandleEmptyAndSingleClickSessions` covers zero and one click on all six grids. | None |
| F2 | Done | 1482097. `RecordEngine.start` calls `detector.reset(startFrame)`, see `src/audio/RecordEngine.kt:55` and `src/audio/OnsetDetector.kt:67-71`. `AlignedInput` starts at the same frame and sends the padding through `consume`, so the PCM length and the detector frame stay equal. `OnsetDetectorTest.resumeUsesSessionFramesForOnsetsAndMasks` starts a run at frame 480,000 and checks the attack and the mask in session frames. 3bce99b added `RecordEngineTest.resumedInputKeepsExistingSamplesAndFramePositions`. No test drives the private `consume` path from end to end. | Test gap in [15] |
| F3 | Still open | `src/model/Session.kt:69-78` still uses the nearest click as the grid anchor and the gap to its neighbour as the period. `SessionStore.Meta` at `src/SessionStore.kt:15-23` still stores one tempo and one density. The Python copy above gives the review's probe results. | [7] |
| F4 | Partly done | 0732665. `prepareSave` copies the stopped session after the recorder threads end, `src/SessionStore.kt:38-54`. A version number cancels older queued saves, and `delete` increments it, `src/SessionStore.kt:69-73`. `SessionStoreTest` has two tests for this. Still open: the PCM and JSON files are written in place, one after the other, at lines 49-50. `load` checks nothing and hides errors with `getOrNull`, lines 56-67. `delete` ignores a failed delete. The app shows no save result. Settings are saved only when a recording stops, `src/SyncopViewModel.kt:135,153-156`. `clicksOnPlayback` is never saved. `onCleared` still starts the save on `viewModelScope`, line 158. The fix also adds a new risk. The lock is held for the full file write, and `prepareSave` from `stop` and `delete` from `erase` run on the main thread. They wait while a large write runs. `docs/architecture.md:177-179` states the Erase delay. | [6] |
| F5 | Partly done | 1482097 and 9631be5. `RecordingCalibration` starts a window only at the frame 20 ms before its click, and it drops late requests, `src/audio/RecordingCalibration.kt:35-47`. Only clicks at least 274 ms from both neighbours go into the queue, lines 21-27. Dense settings therefore give no estimate, and `denseClicksDoNotProduceAnAmbiguousEstimate` tests this. The stored estimate stays, `src/SyncopViewModel.kt:71-75`, with tests from a422dda. `src/audio/Calibration.kt:55-56` rejects peaks at the window edge. The applied correction is fixed for the run, `src/audio/RecordEngine.kt:56-57`. Runs without timestamps do not calibrate. Still open: the mask is set only when the 270 ms window is complete, `src/audio/RecordingCalibration.kt:49-51` and `src/audio/RecordEngine.kt:168-173`. By then the detector has processed the bleed. Dense settings set no mask at all. No engine-level test covers masking. Nobody has done the six-run phone check, `docs/tasks/4-stable-click-timing.md:100-102`. | [9] |
| F6 | Still open | `src/audio/RecordEngine.kt:70-105,110-143` and `src/audio/PlaybackEngine.kt:32-61` have no `try`/`finally`. `src/audio/RecordEngine.kt:129` loops forever on a negative read. Both engines ignore the write result, `RecordEngine.kt:100` and `PlaybackEngine.kt:47`. The ViewModel sets the transport state before the engine starts, `src/SyncopViewModel.kt:121-123,129-130`. Both `stop` methods join without a time limit, `RecordEngine.kt:66` and `PlaybackEngine.kt:29`. `PlaybackEngine.kt` has no commit since the baseline. | [8] |
| F7 | Still open | `src/model/Session.kt:17,87-107` keeps one growing array and does not shrink it. Save and export make full copies, `src/SessionStore.kt:42-50,79-87`. Load runs on the main thread in `SyncopViewModel.init`, lines 77-86, and export runs there in `MainActivity.shareWav`, lines 45-46. Since 0732665 the save copy `pcmCopy` also runs on the main thread. `src/ui/Timeline.kt:141-149` still searches all attacks for each pixel column. | [11] |
| F8 | Still open | `src/ui/Timeline.kt` and `TimelineScrollTest.kt` have no commit since the baseline. `scrollPosition` at `src/ui/Timeline.kt:67-80` is set one time and never clamped. 0c2dd6f fixed the same type of fault in `TempoDrag.move` for the tempo ruler, not in the timeline. | [10] |
| F9 | Still open | `app/src/main/AndroidManifest.xml:8` sets `allowBackup="true"` with no extraction rules. The manifest has no commit since the baseline. The calibration is in shared preferences, `src/SyncopViewModel.kt:27,74,84`. No code checks the audio route. | [12], route part in [9] |
| F10 | Still open | `.github/workflows/release.yml` and `shell.nix` have no commit since the baseline. There is no other workflow and no Gradle wrapper. All seven documentation corrections are still open. Two small changes help. `docs/tasks/4-stable-click-timing.md` records dated checks with the command and the scope, and `docs/device-testing.md:131-135` warns about `tools/bleed_offsets.py`. | [13], [14] |

### Remediation steps

| Step | Verdict | Evidence | Issue |
| --- | --- | --- | --- |
| 1. Startup and resumed frames | Done | See F1 and F2. One-click scoring does not throw. A resumed attack and its mask use session frames, in detector-level tests. 46 JVM tests passed on 2026-09-21. `docs/architecture.md:101-103` describes the resume origin. Two small documentation gaps remain. Time model point 5 still says "nearest click", and no text says that markers saved before 1482097 can be wrong in resumed recordings. | Gaps in [14] |
| 2. Save, load, resume and Erase | Partly done | See F4. | [6] |
| 3. Timing history and grid phase | Still open | See F3. | [7] |
| 4. Audio stop and failure | Still open | See F6. Only the click-tail item from the lower-priority list is done. | [8], [15] |
| 5. Calibration scheduling and masking | Partly done | See F5. Done: window start frames, rejection of late requests, a bounded queue, a confidence rule of three lags plus isolation and edge rejection, a fixed correction for each run, and keeping the last valid estimate. Open: a timely mask, route invalidation and the phone record. | [9] |
| 6. Session costs and navigation | Still open | See F7 and F8. | [10], [11] |
| 7. Backup, calibration and export policy | Still open | See F9 and the export file item below. | [12] |
| 8. Verification and guidance | Still open | See F10. Compose UI tests now exist in `app/src/androidTest/`, but nothing runs them. See N3. | [13], [14], [16] |

The backlog reconciliation table above is a record of the tracker on 2026-09-19. Issues [1] to [4] are now in Completed and wait for user acceptance. F4, F6, F7 and F9 had no issue before this check. They have one now.

### Lower-priority findings

| Item | Verdict | Evidence | Issue |
| --- | --- | --- | --- |
| The click tail reads the live tempo | Done in code | 1482097 keeps `previousClick`, `src/audio/RecordEngine.kt:82-99`. The proposed test with a tempo change at a chunk boundary does not exist. | Test in [8] |
| Click frames can pass the end of the captured PCM at stop | Still open | The output thread still adds each click before it writes the chunk, `src/audio/RecordEngine.kt:88-100`. No test checks for sorted clicks inside the PCM range. | [8] |
| The 80 ms refractory period limits dense grids | Still open | `src/audio/OnsetDetector.kt:19` has not changed. `docs/architecture.md:111` and `docs/development.md:44` give the value. No text links it to dense grids, and no test covers it. | [9] |
| `tools/bleed_offsets.py` has no confidence check | Partly done | The script has not changed. It still takes `np.argmax` at line 36. 7d1212b added a warning to `docs/device-testing.md:131-133`. | [9] |
| Landscape column, transport labels and a timing readout | Partly done | 5599b99 moved the tempo unit below the tempo row. It also added `compactTempoKeepsBothButtonsVisible` and `landscapeShowsBothControlsAndTempoUnits`, but these are androidTest tests that have not run on a device. The 280 dp column at `src/ui/SyncopApp.kt:98`, the fixed "Play" and "Record" labels at lines 147-153, and the missing non-colour timing readout remain. | Not filed. The review puts this after core correctness, and it needs checks with large fonts and small screens on a phone. |
| One shared export file name | Still open | `src/SessionStore.kt:78`. `delete` does not remove the export file. | [12] |
| No license file | Still open | `git ls-files` shows no license file. | Not filed. This is a decision for the owner, not a code task. |
| Dependency versions were not audited | No action | The review made no claim here. | None |

### New findings in code added since the review

The check looked for over-engineering and shallow modules. A shallow module has an interface that is almost as large as its implementation. Four findings follow.

N1. Startup alignment is in four shallow parts. `alignmentSkipFrames` is in `src/audio/Calibration.kt:73-77`. `StartupAlignment` and `initialInputSkip` are in `src/audio/StartupAlignment.kt`. `AlignedInput` and the replay of held chunks are in `src/audio/RecordEngine.kt:122-140,176-199`. The caller must keep `held`, `heldFrames`, `timestampAligned` and `input` in step. No test covers the replay of held chunks. One aligner that takes raw chunks and timestamp pairs, and gives chunks on the session time line, would hide all of this. Issue [15].

N2. A calibration result takes three steps. `RecordEngine` calls `onBleed(frame)`. The ViewModel ignores the frame and reads `recorder.calibrationMs` through the one-line wrapper `recorderCalibration()`, `src/SyncopViewModel.kt:59,69`. `RecordingCalibration.feed` takes an `aligned` flag with each chunk, `src/audio/RecordingCalibration.kt:29-34`, but the value is fixed for the run. When the flag is false, each chunk clears the queue again. A callback that carries the estimate, and a flag that the run sets one time, are simpler. Issue [15].

N3. Nothing runs the instrumented tests, and one of them is a duplicate. `app/src/androidTest/` has 271 lines in `SyncopAppTest` and `CalibrationLifecycleTest`, from fe7f0b9, 5599b99 and 1482097. `app/build.gradle.kts:19,65-67` adds a test runner and three androidTest dependencies for them. No workflow runs `connectedDebugAndroidTest`. `docs/tasks/4-stable-click-timing.md:93,117-118` records two failed runs with "No connected devices!". `CalibrationLifecycleTest` checks the same behaviour as the JVM test `SyncopViewModelTest.shortRunKeepsEstimateAcrossEraseAndRecreation` from a422dda. Robolectric is already a test dependency, so the UI tests can run on the JVM. Issue [16].

N4. Only tests call one production method. `SessionStore.save` at `src/SessionStore.kt:34-36` only wraps `prepareSave(...).invoke()`. The ViewModel calls `prepareSave`, `src/SyncopViewModel.kt:154`. Only `SyncopViewModelTest.kt:46` and `SyncopAppTest.kt:189` call `save`. Remove it, or make it the only save path, when issue [6] changes the store. Issue [6].

### Issues filed

The check filed issues [6] to [16] under "Unverified proposals" in `TASKS.md`, with the label `steward`. Each description has acceptance criteria. Hai puts new proposals at the top of the section, so `TASKS.md` lists them from [16] down to [6].

| Issue | Covers | Depends on |
| --- | --- | --- |
| [6] Atomic, validated saves and saved settings | F4, step 2, N4 | None |
| [7] Grid phase and per-run click density | F3, step 3 | [6] |
| [8] Predictable audio stop and failure | F6, step 4, two lower-priority items | None |
| [9] Timely bleed mask and route-bound calibration | F5, step 5, route part of F9, two lower-priority items | None |
| [10] Timeline drag overshoot | F8, step 6 | None |
| [11] Bounded session memory, IO off the main thread | F7, step 6 | [6] |
| [12] Calibration out of backup, export file lifetime | F9, step 7, export file item | None |
| [13] Push checks without secrets, one Gradle version | F10 CI part, step 8 | None |
| [14] Documentation corrections | F10 documentation list, step 8, step 1 gaps | None |
| [15] Narrower alignment and calibration interfaces | N1, N2 | None |
| [16] Compose UI tests on the JVM | N3 | None |

The review lists step 4 before step 5, but [9] does not depend on [8]. JVM tests of `RecordingCalibration` and `OnsetDetector` can test the open mask work without the audio adapters from step 4. [15] fits well before [8], because both change `RecordEngine.inputLoop`.

### Verification of this check

-   `python3 tools/check_tasks_md.py TASKS.md` passed after the issues were filed.
-   Each `[N]` link in `TASKS.md` resolves to a file in `docs/tasks/`, and each file has one link.
-   `git diff --stat main` lists only `TASKS.md`, this document and the new files in `docs/tasks/`. No code changed.
