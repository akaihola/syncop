# Issue tracking for SynCop

Rules for TASKS.md usage are at the bottom of the file.

## Unverified proposals

- [13] Check every push without release secrets, and pin one Gradle version
  <!-- hai:{"id":"simple-c84a51fa-a4ca-4761-9a50-41968380882c","labels":["steward"],"createdAt":"2026-10-19T12:52:22.341Z","updatedAt":"2026-10-19T12:52:22.341Z"} -->

- [12] Keep device calibration out of backups, and give exports unique names and
  a lifetime
  <!-- hai:{"id":"simple-5a14bf95-d29e-43ba-bf88-21f3b6dd268a","labels":["steward"],"createdAt":"2026-10-19T12:52:22.024Z","updatedAt":"2026-10-19T12:52:22.024Z"} -->

- [9] Mask click bleed before the detector reports it, and tie calibration to
  the audio route
  <!-- hai:{"id":"simple-0b70b9d3-55db-4ba9-803e-ed014bc03530","labels":["steward"],"createdAt":"2026-10-19T12:52:21.071Z","updatedAt":"2026-10-19T12:52:21.071Z"} -->

## Ordered backlog

## Scheduled

## In Progress

- [~] [*] Apply vault 475 completion rules and retire finished records
      <!-- hai:{"id":"simple-b13fa31b-ca9d-4611-80c5-0dbf54de7a0d","createdAt":"2026-11-29T18:02:13.600Z","updatedAt":"2026-11-29T18:02:13.600Z"} -->

## Completed / Accepted

- [x] [11] Bound session memory, and move restore and export off the main thread
    - Depends on: [6], [7], [15]

      <!-- hai:{"id":"simple-31a17b04-87eb-4b9a-9f10-bb2f8fca6d57","labels":["steward"],"createdAt":"2026-10-19T12:52:21.705Z","updatedAt":"2026-11-03T21:32:41.326Z"} -->

- [x] [7] Keep the measurement-grid phase and the click density of each run when
  scoring claps
    - Depends on: [6]

      <!-- hai:{"id":"simple-40227567-20fe-4b56-9a00-6dd9102f2529","labels":["steward"],"createdAt":"2026-10-19T12:52:20.340Z","updatedAt":"2026-11-09T21:02:32.034Z"} -->

- [x] [15] Put startup alignment and calibration results behind narrower
  RecordEngine interfaces
      <!-- hai:{"id":"simple-d3bde7cd-678e-4525-a34b-c1c3b99f6034","labels":["steward"],"createdAt":"2026-10-19T12:52:22.974Z","updatedAt":"2026-11-03T21:32:57.029Z"} -->

- [x] [8] Make recording and playback stop and fail predictably
      <!-- hai:{"id":"simple-91a3c586-d05e-4045-9676-718b34f59c42","labels":["steward"],"createdAt":"2026-10-19T12:52:20.745Z","updatedAt":"2026-11-05T16:54:02.645Z"} -->

- [x] [6] Make session saves atomic and validated, and save settings when they
  change
      <!-- hai:{"id":"simple-73ead9a6-bba5-45bf-9241-3cba148bf0b5","labels":["steward"],"createdAt":"2026-10-19T12:51:57.792Z","updatedAt":"2026-11-02T21:30:13.985Z"} -->

- [x] [10] Stop the timeline drag position from overshooting the ends of the
  recording
    - Depends on: [16]

      <!-- hai:{"id":"simple-7e08af02-5c40-4c86-9fae-80dd2e9caf6a","labels":["steward"],"createdAt":"2026-10-19T12:52:21.403Z","updatedAt":"2026-11-02T21:30:35.720Z"} -->

- [x] [16] Run the Compose UI tests on the JVM and remove the duplicate calibration
  lifecycle test
      <!-- hai:{"id":"simple-045e4499-00df-4724-8cd2-9d4d3741c965","labels":["steward"],"createdAt":"2026-10-19T12:52:23.456Z","updatedAt":"2026-11-02T21:30:21.092Z"} -->

- [ ] [17] Check syncop's README, agent guide and docs against current main
      <!-- hai:{"id":"simple-4ec94c0c-f624-4f34-a29a-4056982c7057","labels":["steward","review"],"createdAt":"2026-10-22T00:17:03.899Z","updatedAt":"2026-10-22T00:39:12.793Z"} -->

- [x] [14] Correct the stale statements in the README, architecture, development and
  device-testing docs
      <!-- hai:{"id":"simple-f20de568-6c18-42fa-bd22-a937158d0c2d","labels":["steward"],"createdAt":"2026-10-19T12:52:22.657Z","updatedAt":"2026-10-21T05:18:05.775Z"} -->

- [x] [5] Check the 2026-09-16 architecture review's remediation plan against the
  code and draft what remains
      <!-- hai:{"id":"simple-c274dacb-48e6-406d-b555-46adc3db78a4","labels":["steward","review"],"createdAt":"2026-10-19T11:13:09.188Z","updatedAt":"2026-10-19T14:05:50.024Z"} -->

- [ ] [*] Make the APK available for download from the repository.

- [ ] [*] Dragging the BPM tempo indicator doesn't work correctly. The BPM value jumps
  randomly by small amounts when dragging.

- [x] [3] Correct negative timestamp alignment on the Zenfone 8 and preserve the
  auto-calibration estimate across Erase and restart.
      <!-- hai:{"updatedAt":"2026-11-29T11:34:04.046Z"} -->

- [ ] [4] Keep leaked click offsets stable across recording runs, including after Erase;
  research Android audio timing accuracy.

- [ ] [2] Put click and clap measurement controls on the main screen, with quarter-note
  defaults and tempo in quarter notes per minute.

- [ ] [1] Make the tempo dial move in the same direction as the drag.

- [x] [*] Let the user select the grid to measure recorded claps against between 1/1, 1/2,
  1/4, 1/8, 1/16, and 1/32. In other words, claps will be judged against the nearest
  grid line.
      <!-- hai:{"id":"simple-9bda80db92e2e991","updatedAt":"2026-10-21T14:14:23.523Z"} -->

- [x] [*] Let the user select the click density between 1/1, 1/2, 1/4, 1/8, and 1/16.
      <!-- hai:{"id":"simple-8a8985acbc85d94f","updatedAt":"2026-10-21T14:14:24.357Z"} -->

- [ ] [*] The colored accuracy dots wobble up and down when scrolling.

- [x] [*] Stretch the allowed range of the BPM tempo indicator to 1–300 BPM.
      <!-- hai:{"id":"simple-a9cb83a33c1d2941","updatedAt":"2026-10-21T14:14:25.184Z"} -->

- [ ] [*] Always compile both a debug version and an optimized release version.
- [x] [*] Navigating the recording by dragging doesn't work. The timeline only moves a few
  pixels no matter how much I drag.
      <!-- hai:{"id":"simple-4822f9b5a1146497","updatedAt":"2026-10-21T14:14:25.972Z"} -->
- [ ] [*] App must work in horizontal orientation, too.

- [ ] [*] There is no accuracy color coding for peaks in the waveform.

- [x] [*] Pinch zooming only zooms one small step at a time, not continuously as I continue
  to pinch more.
  <!-- hai:{"id":"simple-6ae56685a42ecdfa","updatedAt":"2026-10-06T18:24:16.448Z"} -->


[1]: docs/tasks/1-tempo-dial-direction.md
[2]: docs/tasks/2-main-screen-rhythm-controls.md
[3]: docs/tasks/3-zenfone8-auto-calibration.md
[4]: docs/tasks/4-stable-click-timing.md
[*]: TASKS.md

---

[5]: docs/tasks/5-check-the-2026-09-16-architecture-review-s-remediation-plan-against-th.md

<!-- hai:reserved-numbers:1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17 -->

[6]: docs/tasks/6-make-session-saves-atomic-and-validated-and-save-settings-when-they-ch.md

[7]: docs/tasks/7-keep-the-measurement-grid-phase-and-the-click-density-of-each-run-when.md

[8]: docs/tasks/8-make-recording-and-playback-stop-and-fail-predictably.md

[9]: docs/tasks/9-mask-click-bleed-before-the-detector-reports-it-and-tie-calibration-to.md

[10]: docs/tasks/10-stop-the-timeline-drag-position-from-overshooting-the-ends-of-the-reco.md

[11]: docs/tasks/11-bound-session-memory-and-move-restore-and-export-off-the-main-thread.md

[12]: docs/tasks/12-keep-device-calibration-out-of-backups-and-give-exports-unique-names-a.md

[13]: docs/tasks/13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md

[14]: docs/tasks/14-correct-the-stale-statements-in-the-readme-architecture-development-an.md

[15]: docs/tasks/15-put-startup-alignment-and-calibration-results-behind-narrower-recorden.md

[16]: docs/tasks/16-run-the-compose-ui-tests-on-the-jvm-and-remove-the-duplicate-calibrati.md

[17]: docs/tasks/17-check-syncop-s-readme-agent-guide-and-docs-against-current-main.md

## Rules

Here are the rules for TASKS.md usage:

### Invariant: one heading per issue

At any time, each issue's bullet must be under exactly one `##` heading (for example
`## Ordered backlog` or `## In Progress`). It must never be under two headings at the
same time.

- Before you commit any change to TASKS.md, run:
  `python3 tools/check_tasks_md.py TASKS.md`
- The check must pass (exit code 0) before the commit.
- If the check fails, it prints the duplicated bullet. Remove the bullet from all but
  one heading before you commit.

### TASKS.md maintenance sessions

- In `## Completed / Accepted`, `- [ ] [N] summary` or `- [ ] [*] summary`
  means completed work awaiting user acceptance. `- [x] [N] summary` or
  `- [x] [*] summary` means the user has accepted it. Only user acceptance, or the steward's under its
  acceptance policy, changes `[ ]` to `[x]`; completion, tests and deployment do not.
- Move newly completed issues into `## Completed / Accepted` with `[ ]`.
- During the next maintenance run, remove only `[x]` issues from this section,
  plus their unused description files and reference-style links. Keep `[ ]`
  issues and any files or links still referenced by another issue.
- Each issue in every section must retain either
    - a numbered reference-style link (e.g. `[1]`) to a description file, or
    - `[*]` to indicate no description file is needed for a simple task.
- List link references after the `## Completed / Accepted` issues and before the separator
  above `## Rules`.
- Keep simple issues inline with `[*]`. For detailed issues, keep a short summary
  in TASKS.md and put requirements, rationale, examples, and acceptance criteria
  in `docs/tasks/N-issue-description.md`. Preserve all substantive details.
- Reuse an issue's existing number and description file. For a new description,
  use the next unused positive integer above the highest number in TASKS.md and
  `docs/tasks/`. Start at 1 if neither has numbered issues. Use the same number
  in the bullet, link definition, and filename.
- Before you commit, check that all issue links resolve to existing files, each
  number identifies one issue, and each description file has a tracker link.
- Any completed tasks which haven't yet been moved from `## In Progress` to
  `## Completed / Accepted` should be moved there.
- Any in progress tasks which haven't yet been moved from `## Ordered backlog` or
  `## Scheduled` to `## In Progress` should be moved there.
- Ensure there are no duplicate sections, and that they are in the correct order:
  `## Unverified proposals` -> `## Ordered backlog` -> `## Scheduled` ->
  `## In Progress` -> `## Completed / Accepted` -> `## Rules`.
- If there are numbered issues in `TASKS.md` without a reference-style link or a file
  pointed to by a reference-style link, create both. Keep just enough of the description
  in `TASKS.md` and move details to the issue description file.
- Commit all changes.

### Modifying issues

- Ensure dependencies between issues are correctly updated.
- State dependencies using
    - indented `- Depends on: [N]` bullets in TASKS.md, and
    - YAML frontmatter in description files.
- Ensure backlog order respects dependencies.
- When you move an issue, preserve its identifier, text and line wrapping.
  Change only the status checkbox when completion or user acceptance requires it.
  This keeps moves identifiable in Git and reduces avoidable conflicts.

### Workflow for new issue completion

`## Ordered backlog` and `## Scheduled` are the pacer's launch queue.
An agent or person doing the work itself must create or move the issue straight
to `## In Progress` on `main`, commit that change, then create the worktree branch
from there. `## Scheduled` is only for issues the heartbeat hands to the pacer.

1. Choose issue and schedule work (typically by a heartbeat)

- Pick the first backlog issue with no dependency to any uncompleted issue.
- Move it under `## Scheduled` in `TASKS.md` and remove it from `## Ordered backlog` in
  the `main` branch and commit.

2. Work on the issue (typically by a task workflow)

- Rebase the worktree feature branch on `main` before moving the issue, and keep it
  rebased afterwards.
- Move the issue under `## In Progress` in `TASKS.md` in the worktree branch, ensure
  it's not in `## Ordered backlog`, and commit.
- Create or update, review and refine a plan in docs/tasks/<N-issue-description>.md in
  `main` if more description is needed than nicely fits in a bullet point. If you
  created a plan document, link to it using a new `[N]` reference-style link.
- Commit the description file (if any) in `main`.
- Implement the plan, and lint, test, review and refine the implementation in the
  worktree feature branch.

3. Merge and deploy (typically by last steps of a task workflow)

- Merge the rebased branch on `main`.
- Keep the worktree and branch after merging. Remove them only when the user
  explicitly requests it.
- Move the issue from `## In Progress` to `## Completed / Accepted` in TASKS.md with `[ ]`,
  pending user acceptance, and commit.
- Do any deployment steps if defined in the general development worklow.

When TASKS.md conflicts during a rebase or merge:

- Use `main`'s version of every section as the base.
- Apply again only the move of your own issue.
- Never restore, add again or re-word another issue's bullet from your side of the
  conflict.
- After resolving the conflict, read the whole file and ensure that each bullet is under
  exactly one `##` heading.
