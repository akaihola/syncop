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


## Execution record, 2026-10-22

The start move was committed on shared main as `b670146` with the supplied
Hai command. The tracker was clean after the command exited. The worktree
was rebased on that main commit before the document check.

All nine in-scope documents were read. Seven guides were corrected. The
[documentation review] records each change with code evidence, the current
status of the old review, unresolved questions and one unfiled draft issue.
The dated architecture review, calibration measurements and other task files
were kept unchanged. This execution record is appended under the handoff
instruction; the original task description is unchanged.

### Local verification

- **Passed:** `python3 tools/check_tasks_md.py TASKS.md` in the worktree and
  against the shared tracker. Each issue is under one heading.
- **Passed:** 136 local Markdown reference and anchor checks, the nine-document
  inventory, all 17 numbered issue destinations, unique issue numbers, the
  six ordered tracker sections, and the documentation-only diff. Protected
  files were compared with the start commit. A temporary Python checker was
  used; no test or tooling file was added to the repository.
- **Passed:** `git diff --check`.
- **Existing gap:** 13 other task descriptions lack tracker backlinks.
  The [review limits] name each task. These files are outside this change.
- **Skipped for memory:** `gradle testDebugUnitTest`, `gradle lintDebug`,
  `gradle assembleDebug` and `gradle assembleRelease`. Available memory during
  inspection was about 2.4 to 2.7 GiB; the configured Gradle heap alone can
  use 2 GiB. Compiler and test processes would add to that. No Gradle process
  was started. Task names and configuration were checked from source only.
- **Not run by scope:** device/emulator tests, device commands and GitHub
  Actions. No external links were fetched. Device steps were checked against
  code only.

The first temporary structure check omitted Hai's `[~]` active-state marker
from its pattern and exited 1. After the pattern was corrected, the issue
count and structure checks passed. The backlink gaps are real baseline gaps,
not that checker error. Temporary-script style checks were also corrected
before the final check. A diagnostic `tail -8` command failed; the relevant
files had already been read and no evidence depends on that command.

### Command memory record

The batches below used a memory guard with a 600-second admission limit and
a 60-second execution timeout. Admission required 2048 MiB, with a 1536 MiB
fallback after the wait. The guard sampled memory every 0.2 seconds and would
stop the process group below 1024 MiB or after swap growth above 512 MiB.
No batch needed the fallback or was stopped. No build, full test suite or
background job was launched.

The inventory batches used `git ls-files`, a bounded `git log`, and streamed
file reads. The code/test batch used `rg` within the application sources.
The other batch names describe short reads, checks or local Git operations.
All measurements below are MiB; elapsed and wait values are seconds. Swap
growth is final use minus starting use. No command output is included here.

| Command batch | Outcome | Wait | Admission | Final | Starting swap | Swap growth | Elapsed | Completion |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| Rebase and document inventory | started at once | 0.0 | 2685.7 | 2674.4 | 2354.9 | -0.2 | 0.4 | exit 0 |
| Read build and task rules | started at once | 0.0 | 2606.9 | 2605.8 | 2370.9 | 0.0 | 0.2 | exit 0 |
| Read architecture and device documents | started at once | 0.1 | 2602.4 | 2587.8 | 2370.9 | 0.0 | 0.2 | exit 0 |
| Read dated architecture review | started at once | 0.0 | 2630.5 | 2628.3 | 2371.9 | 0.0 | 0.2 | exit 0 |
| Read state, storage and model code | started at once | 0.0 | 2630.4 | 2628.5 | 2371.9 | 0.0 | 0.2 | exit 0 |
| Read remaining historical review and audio implementation | started at once | 0.0 | 2689.1 | 2680.9 | 2374.9 | 0.0 | 0.2 | exit 0 |
| Read engine and detector code | started at once | 0.0 | 2476.1 | 2467.3 | 2367.4 | 0.0 | 0.2 | exit 0 |
| Read UI and test coverage | started at once | 0.0 | 2553.1 | 2529.9 | 2366.9 | 0.0 | 0.2 | exit 0 |
| Check focused test evidence and inherited guidance | started at once | 0.0 | 2397.6 | 2396.7 | 2366.1 | 0.0 | 0.2 | exit 0 |
| Review documentation diff | started at once | 0.0 | 2685.6 | 2560.9 | 2474.3 | -0.5 | 0.4 | exit 0 |
| Check documentation links and tracker structure | started at once | 0.0 | 2553.3 | 2660.3 | 2585.2 | 0.0 | 0.4 | exit 1 |
| Inspect tracker validation result | started at once | 0.0 | 2482.5 | 2483.6 | 2573.0 | 0.0 | 0.2 | exit 0 |
| Check baseline tracker links and active issue | started at once | 0.0 | 2506.3 | 2509.3 | 2569.0 | -0.2 | 0.4 | exit 0 |
| Validate documents and tracker | started at once | 0.0 | 2677.2 | 2547.3 | 2564.0 | 0.0 | 1.2 | exit 0 |
| Write task execution record | started at once | 0.0 | 2471.0 | 2471.3 | 2559.1 | 0.0 | 0.2 | exit 0 |
| Final documentation validation | started at once | 0.0 | 2527.2 | 2529.4 | 2564.3 | 0.0 | 0.6 | exit 0 |
| Commit reviewed documentation | started at once | 0.0 | 2771.1 | 2767.4 | 2561.8 | 0.0 | 0.2 | exit 0 |
| Merge documentation into main | started at once | 0.0 | 2728.4 | 2752.4 | 2559.8 | 0.0 | 0.2 | exit 0 |

### Merge and handoff

The review and corrections reached local main by a fast-forward merge of
`8f3aec9` (`docs: check guides against current implementation`). No remote
push or release was needed. The worktree and branch are retained.

The document check passed for 136 local links and anchors. The tracker
checker passed in both checkouts. The only remaining verification limits are
the skipped Gradle/device checks and the 13 existing task backlink gaps listed
above. No owner action is needed for this documentation task. The steward
can decide whether to use the draft and schedule the backlink maintenance.


[documentation review]: ../reviews/2026-10-22-docs-review.md
[review limits]: ../reviews/2026-10-22-docs-review.md#verification-and-limits
