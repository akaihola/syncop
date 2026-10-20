---
name: zenfone8-calibration-findings
description: "2026-09-08 device investigation of unstable auto-calibration on the Zenfone 8; timestamps are accurate; missing silence padding caused the startup offset, not claps"
metadata: 
  node_type: memory
  type: project
  originSessionId: 64a2ce1b-5f3e-4730-8d39-0ef289e79a01
  modified: 2026-09-08T18:59:34.223Z
---

On 2026-09-08, we checked the [Zenfone 8 test device] with dumpsys while the
app recorded. These are the results from that investigation.

- The input used UNPROCESSED with no effects. Input timestamp jitter was less
  than 1 ms, with no overruns. The input HAL buffer was 20 ms, without fast
  capture.
- The output used the FAST primary path with a 4 ms mix period. AudioFlinger
  reported track latency of 117 to 139 ms. HAL start latency after standby
  was 107 to 332 ms.
- We copied raw PCM from a debug build with run-as over six Erase and Record
  cycles. The phone did not move, and applied latency was zero. Click bursts
  were at +30, -28, -17, -41, -33 and +30 ms relative to saved clicks. Within
  each run the offset was constant to 0.1 ms. This showed a startup alignment
  fault, rather than jitter or drift.
- Bursts more than 20 ms early were outside the calibration search window.
  Those runs reported "no click bleed detected". At that time, Settings kept
  its old value unless Erase was pressed. This made the fault harder to find.
- Click bleed at the microphone peaked at about -25 dBFS. The earlier theory
  that claps caused this fault was wrong. Claps remain a possible separate
  calibration concern, but these results do not establish that cause.
- Do not use adb taps on the share sheet to collect test data. One attempt
  uploaded a file to the user's Dropbox. Copy raw data from a debug build.

## Cause

The timestamps were accurate and stable. With a warm output HAL, output
started at once, but input started about 80 to 90 ms later. The old code
clamped a negative `alignmentSkipFrames` value to zero instead of adding
silence. The resulting error matched the measured burst positions within
0.5 ms. With a cold output HAL (150 ms start latency), input started first.
The positive skip then aligned the streams correctly.

## Fix and verification

Commit `e25fe4d` added silence padding for negative alignment. We verified it
on 2026-09-08 over six Erase and Record cycles with different pauses. Bursts
were at 30.2 to 30.4 ms in every run. The device residual was about 30 ms.

A later commit saved the auto estimate in shared preferences across Erase.
Verification then found bursts at 0.0 to 0.4 ms after Erase and an app restart.
These results identify startup alignment as the cause of the reported fault.

At the end of the investigation, the Zenfone had a debug build installed.
To restore the signed release, download it from GitHub. Follow the
[debug installation warning] before changing builds: uninstall deletes app
data and the calibration estimate.

[Zenfone 8 test device]: zenfone8-test-device.md
[debug installation warning]: ../device-testing.md#pull-the-raw-recording
