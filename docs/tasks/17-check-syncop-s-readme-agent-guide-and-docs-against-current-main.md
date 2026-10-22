Steward issue, 2026-10-22 03:00 refill. Goal: music (syncop is tier 3). Labelled `review` (steward D68). Estimated 1 h.

syncop has had no documentation check yet, and 16 commits have landed on `main` since 2026-10-19. Its nine documents (`README.md`, `AGENTS.md`, `docs/architecture.md`, `docs/development.md`, `docs/device-testing.md`, `docs/agent-memory/` and the dated architecture review) may now disagree with the Kotlin code and the Gradle build. The same check has run for kandev-pacer, Hai, Filemill, pi-akaihola, mailjail, kandev-config and skills-akaihola.

## What to do

1. Read every tracked Markdown file outside `docs/tasks/`, `docs/reviews/` and `TASKS.md`, `README.md` and `AGENTS.md` first, against the code and build files on current `main`: Gradle tasks and their names, module and package layout, settings and their defaults, how to build and test, and what each document says is done or planned.
2. Fix plain discrepancies and stale statements. Where two documents explain the same thing, keep one explanation and link to it from the other. Keep entry points short and put detail behind links.
3. Device steps (`docs/device-testing.md`, `docs/agent-memory/zenfone8-*`) can't be run here: check them against the code only, and don't change a device fact you can't confirm from the repository.
4. Where it's unclear whether the code or the text is wrong, don't guess: list it in `docs/reviews/<run date>-docs-review.md` with the evidence and a proposed answer.
5. That file also lists each change you made, by document, with the code it now matches, and ends with a `## Draft issues` section for anything larger than a documentation fix. Don't file those issues; the steward decides.

## Constraints and acceptance

- Documentation only: no code, build or test changes. Leave task files, earlier reviews and the dated architecture review as they are.
- No device, emulator or GitHub Actions run. Before merging, run the local checks the Rules and `AGENTS.md` ask for that need neither; if a Gradle build is too heavy for the memory rule below, say so and skip it.
- Memory: before each command, wait up to 10 minutes for `MemAvailable` of at least 2 GiB; if it doesn't come, start the command anyway when at least 1.5 GiB is available. Stop a running command when `MemAvailable` falls below 1 GiB or swap grows by more than 512 MiB. Run one heavy command at a time, and bound any background job you start.
- Handoff: a short outcome and the checks run; detail goes in the review file and this task record.
- Acceptance: the review file is on `main`, every document named in step 1 was read, and each change it lists names the code it now matches.

Tracker: [the syncop tracker](../../TASKS.md).
