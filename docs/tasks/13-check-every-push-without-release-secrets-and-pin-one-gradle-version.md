Source: finding F10 and step 8 of the [architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its
"Status, 2026-10-19" section rates both as still open.
`.github/workflows/release.yml` and `shell.nix` have not changed since the
review.

## Problem

- The only workflow runs on `v*` tags and on manual runs. It checks the
  signing secrets before the tests. It runs `gradle testDebugUnitTest
  assembleRelease`, with no lint and no debug build.
- CI uses Gradle 8.11.1. `shell.nix` uses the Gradle of the ambient nixpkgs
  channel. The repository has no Gradle wrapper.

## What to do

- Add a workflow for pushes and pull requests that needs no signing secrets.
  It runs `testDebugUnitTest lintDebug assembleDebug assembleRelease`
  (unsigned).
- Give `contents: write` only to the release job.
- Add a Gradle wrapper with one version. Use it in CI and in the docs.

## Acceptance criteria

- A push to a branch runs the new workflow without secrets. It reports results
  for tests, lint and both builds.
- The release workflow still publishes a signed APK for a tag.
- `docs/development.md` names the Gradle version and the wrapper command.
- The workflow is tested on a branch. Do not push a release tag to test it.
