# Syncop

> This is a prototype developed using AI coding agents and not intended for production use.

Android metronome timing trainer for Android 12 or later. Syncop plays clicks
while recording your playing. It shows detected attacks on a scrolling
timeline. Marker colour shows the timing error against a selected grid:
green at 0 ms, through yellow and orange to red at ±50 ms or more.

## Features

- Tempo 1–300 BPM; drag the tempo strip for fast changes, tap − / + for single steps
- Separate click density (1/1–1/16) and measurement grid (1/1–1/32), both default 1/4
- Record, stop, resume; scroll back and play any part; pinch to zoom the timeline
- Optional clicks during playback (settings)
- Filters reduce click bleed in attack detection. Suitable speaker recordings
  can auto-calibrate input latency; a manual offset is also available
- Recording persists across launches; erase to start over; export as WAV via share

See the [timing limits] for click rejection and scoring limitations.

## Download

Get the latest signed APK from the [releases page][releases]. On the phone, allow
installation from unknown sources, then open the downloaded file.

## Building

Use the [development guide][dev] for requirements, build commands, tests and
release signing. Read the [debug installation warning] before you replace an
installed release with a debug build.

## Documentation

- [Architecture and design decisions][arch]
- [Development guide][dev] (build environment, tests, tuning knobs)
- [Device testing][devtest] (connecting phones, pulling raw recordings, measured latencies)
- Issues: [the task tracker]

[releases]: https://github.com/akaihola/syncop/releases/latest
[arch]: docs/architecture.md
[dev]: docs/development.md
[devtest]: docs/device-testing.md

[the task tracker]: TASKS.md
[timing limits]: docs/architecture.md#attack-detection
[debug installation warning]: docs/device-testing.md#pull-the-raw-recording
