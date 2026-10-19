Source: finding F9, step 7 and the export-file finding of the
[architecture review](../2026-09-16-architecture-review-and-remediation-plan.md). Its "Status, 2026-10-19" section rates them as
still open. `app/src/main/AndroidManifest.xml` has not changed since the
review.

## Problem

- The manifest sets `android:allowBackup="true"` and has no extraction rules.
  Android backs up the shared preferences. A restore can put the auto latency
  of one phone on a different phone.
- The private recording files can also go into cloud backup. No document
  states a policy for this.
- Export always writes `cacheDir/export/syncop-recording.wav`. Erase does not
  delete it. A share target that keeps the URI can read a later recording.

## What to do

- Add API 31 `dataExtractionRules` that exclude the calibration preference,
  or move the preference to no-backup storage.
- Decide if recordings go into backup. Write the decision in
  `docs/architecture.md`.
- Give each export a unique file name. Delete old exports on Erase and after a
  defined age.
- If the persistence issue changes file names, update the rules to match.

## Acceptance criteria

- The merged manifest has extraction rules. Lint reports no
  DataExtractionRules warning.
- After a backup and a restore to a test device, the auto latency is not set.
- Two exports give two different URIs. Erase removes cached exports.
- `docs/architecture.md` states the backup decision.
