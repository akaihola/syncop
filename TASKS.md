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

- [~] [18] Delete the merged local branches Antti approved
      <!-- hai:{"id":"simple-3fe5fc8c-cd21-40bd-a937-0e89452d98ac","createdAt":"2026-12-04T05:33:19.838Z","updatedAt":"2026-12-04T05:46:32.242Z"} -->

- [~] [2] Put click and clap measurement controls on the main screen, with quarter-note
  defaults and tempo in quarter notes per minute.
      <!-- hai:{"updatedAt":"2026-11-29T19:01:52.643Z"} -->

- [~] [4] Keep leaked click offsets stable across recording runs, including after Erase;
  research Android audio timing accuracy.
      <!-- hai:{"updatedAt":"2026-11-29T19:01:52.500Z"} -->

## Completed / Accepted

[2]: docs/tasks/2-main-screen-rhythm-controls.md
[4]: docs/tasks/4-stable-click-timing.md
[*]: TASKS.md

---


<!-- hai:reserved-numbers:1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18 -->




[9]: docs/tasks/9-mask-click-bleed-before-the-detector-reports-it-and-tie-calibration-to.md



[12]: docs/tasks/12-keep-device-calibration-out-of-backups-and-give-exports-unique-names-a.md

[13]: docs/tasks/13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md

[18]: docs/tasks/18-delete-the-merged-local-branches-antti-approved.md

## Rules

Follow the shared tracker rules packaged with the installed `hai-tasks` skill.

Before committing tracker edits, run `python3 tools/check_tasks_md.py TASKS.md`; it must pass.
