---
depends-on: [6]
---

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
