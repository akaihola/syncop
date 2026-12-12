# Architecture and design decisions

This document explains how Syncop works and why it is built this way. Read it
before you change the audio or timeline code.

## Requirements and decisions

The initial decisions were agreed with the product owner on 2026-09-05.
This table includes later changes to click density and measurement grids.

| Topic | Decision |
| --- | --- |
| Stack | Kotlin, Jetpack Compose, single Activity, one ViewModel |
| Minimum Android | API 31 (Android 12) |
| Package and name | `fi.kaihola.syncop`, "Syncop" |
| Tempo | 1 to 300 BPM, default 120 |
| Beat scoring | Select a measurement grid from 1/1 to 1/32. Select click density separately from 1/1 to 1/16. Both default to 1/4. Each run keeps its density and grid origin. No accents |
| Marker colour | Green at 0 ms. Red at 50 ms or more from the nearest measurement-grid line. Yellow and orange between |
| Timeline zoom | Pinch gesture, 1 to 30 seconds visible; default 6 seconds |
| Playback start | From the fixed playhead; from zero if the playhead is at the end |
| Clicks in playback | User toggle in settings, default off |
| Click bleed | Filters reduce bleed; calibration detects it. Full rejection is not guaranteed; see [attack detection] |
| Latency | Auto-calibrate from click bleed; manual offset defaults to 0 ms, with a slider from -100 to +300 ms |
| Persistence | Save the session in app storage. Restore on launch. Export as WAV |

## Modules

[settings.gradle.kts] declares one Gradle module, `:app`.
Production Kotlin code is in [app/src/main/java/fi/kaihola/syncop/], under
package `fi.kaihola.syncop`. Tests and build commands are in the
[development guide].

| File | Responsibility |
| --- | --- |
| [model/Session.kt] | Mono PCM16 buffer at 48 kHz, list of click frames, list of attacks (`Onset`) |
| [model/ClickDensity.kt] | Click spacing at the selected tempo, from whole notes to sixteenth notes |
| [model/MeasurementGrid.kt] | Scoring grid choices, from whole notes to thirty-second notes |
| [model/BeatColor.kt] | Deviation in ms to ARGB colour (green to red) |
| [audio/ClickSynth.kt] | The 4 kHz, 4 ms click sample. Also the template for calibration |
| [audio/Biquad.kt] | Second-order IIR filters (low pass, high pass, band pass) |
| [audio/OnsetDetector.kt] | Streaming attack detector |
| [audio/Calibration.kt] | Finds the click bleed after each click and estimates latency |
| [audio/RecordingCalibration.kt] | Collects complete, isolated click windows and rejects runs without valid startup alignment |
| [audio/StartupAlignment.kt] | Owns held input, timestamp checks, replay and the fixed input shift; falls back after 500 ms of captured input |
| [audio/RecordEngine.kt] | Runs `AudioTrack` (clicks) and `AudioRecord` (microphone) together |
| [audio/PlaybackEngine.kt] | Streams the session to `AudioTrack`, optionally mixes clicks |
| [SessionStore.kt] | Save and load the session, write WAV for export |
| [SyncopViewModel.kt] | Transport state, tempo, playhead, latency, calls to the engines |
| [ui/Timeline.kt] | Canvas: envelope, click ticks, attack markers, playhead, gestures |
| [ui/TempoControl.kt] | BPM number, minus and plus buttons, draggable ruler |
| [ui/SyncopApp.kt] | Screen layout, transport buttons, erase and settings dialogs |
| [MainActivity.kt] | Permission request, edge to edge, WAV share intent |

## Audio run states and failures

Each recording or playback run has one worker. That worker owns the audio
streams from construction through release. Recording pumps microphone input
and click output on the same worker. The small input and output adapters use
Android's nonblocking calls. Zero means that no frames are available now.
The worker waits for 2 ms when neither stream makes progress. Stop sets a
cancellation flag and wakes this wait. It does not join a thread on the main
thread.

A run reports `STARTING`, then `RUNNING` after all streams start. It reports
`STOPPING` before cleanup, then exactly one terminal state: `STOPPED` or
`ERROR`. A construction, start, read, write or cleanup exception produces
`ERROR`. A negative read or write also produces `ERROR`. A stream that makes
no progress for 2 seconds produces an error instead of waiting forever.
This timeout also applies to the playback drain. Stop does not drain queued
output. Natural playback waits for the accepted audio to reach the playback
head. Android construction and cleanup calls stay on the worker; a driver
that blocks one of these calls can delay cleanup, but cannot block the UI.

Short writes keep the unwritten part of the same chunk. Only accepted frames
advance the output position. Click markers are added only when their start
frame is accepted. The next chunk completes the previous click tail before
it mixes new clicks. A tempo change cannot change that existing tail.

Cleanup uses `finally` to stop and release each constructed stream, including
when the other stream fails. A failed stop does not prevent release. Once
recording cleanup ends, click frames after the captured session length are
removed and the list is sorted. A resumed recording therefore starts with a
valid click list. Input held for startup alignment is kept with the fallback
latency correction when a short run stops before alignment is ready.

The ViewModel changes the visible transport from run callbacks on the main
thread. It shows starting and stopping while a run changes state. A switch
between playback and recording waits for the old run's terminal callback;
the last requested mode wins. Stop cancels a queued switch. Erase also waits
for cleanup before it clears the session. A recording is saved after cleanup,
including after an audio error. The screen shows the audio error separately
from storage messages. A new start clears the audio error. A failed run leaves
the transport stopped so the user can try again.

## Time model

All positions are **frames at 48 kHz on the output clock**. One second is
48 000 frames.

1. When recording starts, both audio streams start at the current session
   length. The first click comes one click interval later. `AudioRecord` and `AudioTrack`
   do not start at the same instant, and the difference changes on each run.
2. The recording worker writes 10 ms chunks. It counts frames as it writes. When
   the frame of the next click falls inside a chunk, it mixes the click into the
   chunk at that offset and records the frame in `Session.clicks` after the
   output accepts that frame.
3. Tempo is in quarter notes per minute. The click interval is
   `60 * 48000 * 4 / tempo / clickDensity.denominator` frames, rounded to the
   nearest frame. The tempo is read at each click, so a tempo change applies
   from the next click.
4. The recording worker holds the microphone frames until both streams report an
   `AudioTimestamp` with advancing output positions, or for 500 ms of captured
   audio. From the two timestamps it computes
   how many input frames were captured before the first output frame was presented
   (in [audio/StartupAlignment.kt]). It drops that many frames
   plus `latencyFrames`. If the value is negative, the input started after
   output frame 0 and that many frames of silence are padded in front instead.
   This shifts the input so that a sound heard exactly on a click lands on the
   click frame. If no timestamp arrives, only `latencyFrames` are dropped, as
   before.
5. Each attack gets `deviationMs`, its signed distance to the nearest line of
   the selected measurement grid. Each run stores its start frame, exclusive
   end frame, click density and first emitted click frame. That first click is
   quarter beat zero for all grids, including 1/1 and 1/2. Each later click
   advances the musical position by `4 / clickDensity.denominator` quarter
   beats. The code interpolates between clicks in that run to place grid
   lines. Before the first click and after the last click, it uses the nearest
   interval in the same run. It never uses a gap between runs as an interval.
   A run with fewer than two captured clicks has no measured period and gives
   null scores. Stop and a grid change recalculate the scores.
6. **Legacy scoring mode:** audio without run records keeps the old calculation.
   The 1/1 grid uses the nearest saved click. Other grids use a nearby click
   as their origin and derive spacing from adjacent clicks and the saved
   session density. This mode retains the old coarse-grid and run-gap limits.
   Load does not infer run boundaries. Appending a new run leaves the old
   part in legacy mode and excludes new clicks from its calculation. A save
   keeps the legacy density separately, so later control changes cannot
   replace it.

Click density and measurement grid can change only while stopped. Tempo can
change during recording. The manual offset and auto estimate are read at the
start of each recording run. [MainActivity.kt] stops recording or playback
when the Activity receives `onStop`; there is no background recording service.

`latencyFrames` = (auto estimate + manual offset) in ms, converted to frames,
never negative. The auto estimate is the residual after the timestamp
alignment: mostly the acoustic path from speaker to microphone plus any delay
the HAL does not report.

Assumptions of the alignment (sources: the `AudioTimestamp`, `AudioTrack` and
`AudioRecord` reference documentation in AOSP, and `FullDuplexStream` in Oboe):

- Both timestamps use the `System.nanoTime` clock (`TIMEBASE_MONOTONIC`), so
  frames of the two streams can be placed on one time line.
- The input timestamp is the capture time at the earliest point of the input
  pipeline. The output timestamp is the time the frame was, or is committed to
  be, presented. Hardware delay unknown to the HAL is not included.
- Output timestamps can be missing or wrong while the audio clock stabilises
  after start. The code waits until the reported output position advances.
  Oboe's full-duplex helper discards the first input callbacks for the same
  reason.
- After startup, the correction is fixed for the run. This avoids jumps in the
  stored recording, but does not correct clock drift in long runs. Android asks
  for sparse timestamp polling after startup. See the
  [timing research].
- The skip can be negative. A warm output stream starts at once while the
  microphone takes about 85 ms to start on some devices (Zenfone 8), so the
  input is padded with silence. Clamping this to zero misaligned every warm
  run by 50 to 90 ms on the Zenfone 8 (found 2026-09-08).

## Attack detection

`OnsetDetector` reads the input stream in order and reports attack frames.
On resume, its counter starts at the existing session length. Onset callbacks
and bleed masks therefore use the same session frame origin.

- The signal goes through a 100 Hz high pass and three cascaded 2 kHz low
  passes. This gives about 36 dB attenuation at the 4 kHz click.
- The RMS is computed for every 5 ms hop (240 frames).
- An attack fires when the hop RMS is above 1.5 times the previous hop, above 3
  times the slow background level, and above the absolute floor 0.02 (about
  -34 dBFS).
- After an attack, 80 ms are ignored (refractory period).
- The caller can mask a frame range with `maskUntil`. `RecordEngine` masks the
  frames where the calibration found the click bleed. This happens only after
  a complete calibration window. It cannot remove an attack already reported
  from that window. Filters and the detection floor reduce bleed, but full
  rejection is not guaranteed. See the [click masking issue].

Legacy scoring has limits for coarse grids and changes between runs. See the
[time model].

Why the floor is 0.02: a simulation of the click through the filter chain gave a
peak hop RMS of 0.0125 at digital gain 0.5, while a moderate 440 Hz hit gave
0.38. The click onset is broadband, so filtering alone cannot remove it. The
cost is that attacks softer than about -34 dBFS are not marked.

Implementation note: the "last onset" frame must not start at `Long.MIN_VALUE`.
Subtracting it overflows and no attack ever fires. It starts at `-1L shl 40`.

## Latency calibration

After each click, `RecordEngine` collects input from 20 ms before the click
frame to 250 ms after it and gives it to `Calibration.analyse` through
`RecordingCalibration`. Late or incomplete windows are discarded. A click must
be at least 274 ms from both neighbors to avoid ambiguous lag measurements.
Dense click settings keep the previous estimate. Use 120 BPM and quarter-note
clicks for calibration. Runs without valid startup timestamps also keep the
previous estimate, because their lag includes an unknown startup offset.
`StartupAlignment` gives this result to `RecordingCalibration` once, before
it replays held input. The result stays fixed until the next run.
`RecordingCalibration` returns the bleed frame and current estimate together.
`RecordEngine` uses the frame for attack masking and sends each available
estimate directly to the ViewModel. The ViewModel does not read the engine's
calibration state.

- The window is band passed at 4 kHz (Q = 8). The 4 ms segment with the highest
  mean amplitude is the candidate.
- The lag is measured from the click frame. It can be negative when the applied
  latency shift overshoots. This is why the window starts 20 ms early.
- The stored value is the actual total applied correction plus the lag. For
  physical residual L and applied correction T, the measured lag is L - T.
  Adding T recovers L. Subtracting the manual offset again would cancel that
  offset on the next run. A calibrated run with manual offset M has bleed near
  -M, unless the total correction was clamped to zero.
- `RecordEngine.start` resets the calibration, the pending click queue and the
  window. Old lags and clicks from a previous run (or from before an erase)
  cannot leak into the new estimate.
- The candidate counts as click bleed only if its mean is more than 6 times
  the window mean and above 0.002, and its full segment ends before the window
  boundary. Without detected bleed, no new estimate is produced.
- The estimate is the median of the last 32 lags, available after 3 lags.
- The estimate is applied at the next `RecordEngine.start`, not during the
  run in which it was measured. A fresh install has no auto correction until
  a run gives a valid estimate. Startup alignment and any manual offset still
  apply. See [persistence and export] for storage across Erase and restart.
- Historical device residuals are in the [device results].
- Settings keeps the last valid estimate when a run finds fewer than three
  bleeds, including zero detections.
  A bleed more than 20 ms ahead of the click is outside the window. Settings
  shows "no click bleed detected yet" only when no estimate is stored; it
  does not show whether the latest run found bleed.
- The filter adds about 6 frames of delay to the lag (0.1 ms). Tests allow 10
  frames.

## Timeline drawing

- The playhead line is fixed at 72 % of the width. Content moves under it.
- The envelope is one column per pixel: the peak absolute sample in that
  column's frame range, drawn mirrored around a midline.
- Attack lookup uses binary searches for the visible frame range. Per-column
  lookup searches only that range. Attacks outside the view add logarithmic
  bound-search work, not a full scan for each column.
- No waveform cache is used. Phone measurements at 1, 10 and 30 minutes are
  required before adding a cache. These measurements have not been made for
  this change.
- Click ticks are small triangles in a lane above the waveform with a faint
  vertical guide.
- Each attack is a filled circle just above the waveform peak near the attack,
  coloured by `deviationColor`.
- `revision` in the ViewModel increments on every session change. The canvas
  reads it so Compose redraws.
- Pan clamps the stored gesture position to the recording limits on each
  event. A reverse drag therefore moves at once after either limit.
- Erase makes the session empty and restarts the gesture handler from the
  cleared playhead. The zoom level stays the same.

## Persistence and export

New capture stops at **10 minutes** (28,800,000 frames at 48 kHz). This
conservative limit keeps captured PCM at 57.6 MB (about 55 MiB). It is a
memory limit tested on the JVM, not a measured phone performance limit.
The recording worker accepts only the remaining frames, then stops and
releases the audio streams through normal cleanup. The screen explains the
limit. Play and export remain available; Erase permits a new recording.
Previously saved recordings above this limit load, play and export in full.
They cannot accept more capture until Erase.

`Session` holds PCM in 8192-frame blocks (16 KiB each). It allocates one
block at a time. Erase releases all blocks and the spare marker capacity.
A save retains a stable view by sharing audio blocks; a later append copies
only a shared tail block on the recording worker. The main thread copies
block references and marker records, never the full PCM. A save already in
progress can retain its view until the worker finishes.

`SessionStore` writes PCM and WAV through 8192-frame conversion blocks.
It does not allocate a full PCM copy or a full byte buffer for a save or
export. Load reads PCM in the same bounded blocks on an IO worker. The screen
shows loading and export progress or errors and disables transport and Erase
until the operation finishes. The share chooser opens on the main thread
only after WAV export finishes.
Each save writes a new `session-<UUID>.pcm` and `session-<UUID>.json` pair in
`filesDir`. These files are not selected for loading until both are complete.
The audio is raw little endian PCM16, mono, at 48 kHz. Metadata includes the
frame count, sample format, clicks, attacks, run records and the recording's control values.
Clicks queued by the output buffer beyond the captured audio are excluded from
the saved copy.
The writer flushes each file to disk and reads the pair in bounded blocks
before publication. It does not allocate another recording to verify it.
It then atomically renames a prepared `session-manifest.json` file to select
that pair. The manifest names the current and previous valid generations.
The writer syncs the directory before it removes older files.

Load checks the byte count, sample format, tempo, offset, click order, click
range, run order, run ranges, first clicks and attack range before it changes `Session`. A damaged current pair
produces a visible error and load tries the previous pair. Load does not
remove damaged files or the last valid pair. A damaged manifest produces an
error; the app does not guess which unselected generation is complete.
The old `session.pcm` and `session.json` pair is read when no manifest exists.
It stays on disk until a new pair has passed validation and publication.
Legacy files have no frame count, so load can check only whole PCM16 samples
and marker ranges, not an exact expected audio length.

A newer prepared save invalidates older saves. Erase invalidates queued saves
at once. Its worker publishes an empty manifest before it deletes the audio
and metadata. That empty manifest prevents old audio from loading after an
interrupted deletion. A later save must finish a pending erase first. File
writes and deletion share a worker lock. The main thread shares only the
short version check and atomic rename, so Stop and Erase do not wait for
whole file writes. Preparing a save copies only references and marker records.

The screen shows saving, saved, erasing and erased messages, or an error.
Tap the message to dismiss it. Wait for "Recording saved" before copying raw
files; see the [raw recording procedure]. A save error keeps the earlier
published pair. A cleanup error can occur after publication and is also
reported; the published recording remains selected.

Tempo, manual offset, click density, measurement grid and playback clicks
are saved to the `syncop` shared preferences when they change. The app uses
Android's asynchronous preference writer. These controls survive Erase and
restart without another recording. Existing recording settings supply the
initial values when no preference exists. Later preference values take
priority over recording metadata. The playback-click default remains off.

The `syncop` shared preferences keep the device's auto latency estimate
across Erase and restart. The estimate applies from the first run after
calibration.

Android cloud backup and device transfer exclude shared preferences and
the private files directory. Calibration and the other controls stay on
the device because they share one preference file. Private recordings and
their metadata stay on the device. This also keeps the manual latency
offset in saved recordings from transferring to a new device.
Backups from earlier versions can still contain these files.

Each export writes a separate WAV file in `cacheDir/export/` and shares it
through `FileProvider` with authority `fi.kaihola.syncop.files`. Android
excludes this cache from backup. Erase deletes cached exports. On startup
and before each export, the app removes exports that are at least 24 hours old.

### Recordings saved before the resume fix

Attack markers saved before commit `1482097` can have wrong positions in
resumed recordings. The detector used to restart its frame counter at zero
when recording resumed. Loading a saved session restores those marker frames;
it does not detect the attacks again. Updating the app or changing the grid
does not repair the saved positions. Keep the audio if needed, but use a new
recording to test marker timing.

## Historical verification

These are dated records, not tests of current main. See the [documentation
review] for the 2026-10-22 source check.

- 2026-09-05: The JVM unit tests passed: attack detection within 10 ms, click bleed rejection,
  calibration lag, silence handling, nearest click deviation, colour ramp.
- 2026-09-05: The debug APK built. No device test was done by the agent. The product owner
  tested on a device on 2026-09-06 and listed problems in [TASKS.md].
- 2026-09-06: The click bleed offset fix (timestamp alignment, cumulative
  estimate, state reset) is covered by JVM tests only. The timestamp alignment
  needs a device test.
- 2026-09-08: Device test on an ASUS Zenfone 8 with raw PCM pulled from a
  debug build (see [device-testing.md]). Before the fixes the bleed sat
  anywhere from 58 ms ahead to 30 ms behind the click, constant within a run.
  Cause: a negative timestamp alignment was clamped to zero, and Erase
  discarded the auto estimate. After the fixes the bleed sits at 0.0 to
  0.4 ms on every run, after Erase and after an app restart. The Fairphone 4
  was not retested after the fixes.

## Known problems and probable causes

These notes are for whoever works on the [TASKS.md] backlog.

- **Recorded waveform looks weak next to the click bleed.** The click template
  peaks at 0.8 of full scale and the display is linear. Options: draw the
  envelope on a dB or square root scale, or normalise to the recent peak.
- **Some attacks have no marker.** Waveform columns with detected attacks use
  the accuracy colour. An attack below the 0.02 floor or within the 80 ms
  refractory period has no marker.

[raw recording procedure]: device-testing.md#pull-the-raw-recording

[app/src/main/java/fi/kaihola/syncop/]: ../app/src/main/java/fi/kaihola/syncop/
[model/Session.kt]: ../app/src/main/java/fi/kaihola/syncop/model/Session.kt
[model/ClickDensity.kt]: ../app/src/main/java/fi/kaihola/syncop/model/ClickDensity.kt
[model/MeasurementGrid.kt]: ../app/src/main/java/fi/kaihola/syncop/model/MeasurementGrid.kt
[model/BeatColor.kt]: ../app/src/main/java/fi/kaihola/syncop/model/BeatColor.kt
[audio/ClickSynth.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/ClickSynth.kt
[audio/Biquad.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/Biquad.kt
[audio/OnsetDetector.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/OnsetDetector.kt
[audio/Calibration.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/Calibration.kt
[audio/RecordingCalibration.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/RecordingCalibration.kt
[audio/StartupAlignment.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/StartupAlignment.kt
[audio/RecordEngine.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/RecordEngine.kt
[audio/PlaybackEngine.kt]: ../app/src/main/java/fi/kaihola/syncop/audio/PlaybackEngine.kt
[SessionStore.kt]: ../app/src/main/java/fi/kaihola/syncop/SessionStore.kt
[SyncopViewModel.kt]: ../app/src/main/java/fi/kaihola/syncop/SyncopViewModel.kt
[ui/Timeline.kt]: ../app/src/main/java/fi/kaihola/syncop/ui/Timeline.kt
[ui/TempoControl.kt]: ../app/src/main/java/fi/kaihola/syncop/ui/TempoControl.kt
[ui/SyncopApp.kt]: ../app/src/main/java/fi/kaihola/syncop/ui/SyncopApp.kt
[MainActivity.kt]: ../app/src/main/java/fi/kaihola/syncop/MainActivity.kt
[TASKS.md]: ../TASKS.md
[device-testing.md]: device-testing.md

[timing research]: tasks/4-stable-click-timing.md
[settings.gradle.kts]: ../settings.gradle.kts
[development guide]: development.md
[attack detection]: #attack-detection
[time model]: #time-model
[persistence and export]: #persistence-and-export
[device results]: device-testing.md#results-per-device
[click masking issue]: tasks/9-mask-click-bleed-before-the-detector-reports-it-and-tie-calibration-to.md
[documentation review]: reviews/2026-10-22-docs-review.md
