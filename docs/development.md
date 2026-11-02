# Development guide

## Build environment

The project needs JDK 17, Gradle and Android SDK 35 with Build-Tools 35.0.0.
On NixOS all of these come from [shell.nix]:

```sh
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle testDebugUnitTest assembleDebug assembleRelease'
```

This runs the JVM tests and builds both APK types in the `:app` module. Their
output paths are:

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release-unsigned.apk
```

The release APK is optimized but unsigned unless the `SYNCOP_*` variables
from the [Releases] section are set. Follow the [debug installation warning]
before installing a debug APK over an existing app.

Notes:

- There is no Gradle wrapper. The shell uses `pkgs.gradle` from the local
  Nixpkgs channel; it does not pin a Gradle version. The [release workflow]
  selects Gradle 8.11.1. This version difference is tracked in the
  [build verification issue].
- The SDK in the Nix store is read only. Gradle cannot install SDK components,
  so `buildToolsVersion` in [app/build.gradle.kts] must name a version that
  [shell.nix] provides. Both list 35.0.0; the shell also has 34.0.0 because the
  Android Gradle plugin asks for it by default.
- If a sandbox blocks the Nix daemon socket, use an authorized environment
  with access to it. Wait for the build to exit and check its status before
  using an APK; an old APK can remain after a failed build.
- [gradle.properties] permits a 2 GiB Gradle heap. Compiler and test processes
  can need more memory. Follow the task's memory limits before a build.

## Tests

Tests in [app/src/test/] run on the JVM with `gradle testDebugUnitTest`.
They cover attack detection, calibration windows, startup alignment, input
padding and dropping, session scoring, click density and session storage.
UI helper tests cover timeline pan, zoom, marker placement and tempo dragging.
[ViewModel tests] use Robolectric to test Android preferences and
calibration state across Erase and ViewModel recreation. These tests do not
verify the real audio hardware. Fake input and output tests cover run states,
start and IO errors, short writes, cancellation, cleanup and transport switches.

[Compose UI tests] also run on the JVM with Robolectric and
`createComposeRule`. They cover tempo controls, independent click and grid
choices, score updates, portrait and landscape layouts, and saved selections.
Robolectric sets the screen size and orientation before each layout test.
Timeline gesture tests use the same JVM setup. They check reverse drags at
both recording limits, Erase, repeated pinch zoom, and combined pan and zoom.
These tests use synthetic state and do not start the audio engine.
The release workflow runs the JVM tests, including these UI tests.

There are no device-only automated tests at present. Future instrumentation
tests must state why they need a device. Run those tests with
`gradle connectedDebugAndroidTest` and a connected device or emulator.
This command does not replace the real-device audio checks below.

For local Android lint, use `gradle lintDebug`. These task names can also be
qualified with `:app:`, for example `gradle :app:testDebugUnitTest`.

Test speaker-to-microphone timing on a real device. See the
[device testing guide] for connection steps, raw recordings and click bleed measurements.
An emulator cannot verify this timing.

## Tuning knobs

| Parameter | Location | Default | Effect |
| --- | --- | --- | --- |
| `RED_AT_MS` | [model/BeatColor.kt] | 50 | Deviation at which a marker is fully red |
| `riseRatio` | [attack detector] constructor | 3.0 | How much above the background an attack must be |
| `minLevel` | [attack detector] constructor | 0.02 | Absolute RMS floor for attacks |
| `refractoryMs` | [attack detector] constructor | 80 | Minimum gap between two attacks |
| Low pass corner and stage count | [attack detector] | 2 kHz, 3 | Click rejection versus sensitivity |
| `FREQUENCY_HZ`, `DURATION_MS` | [click synthesis] | 4000, 4 | Click sound. Keep it above the low pass corner |
| `searchMs` | [calibration] constructor | 250 | How long after a click the bleed is searched |
| `PLAYHEAD_FRACTION` | [ui/Timeline.kt] | 0.72 | Horizontal position of the playhead line |

## Releases

The GitHub Actions workflow [.github/workflows/release.yml] builds a signed
release APK and attaches it to a GitHub Release when a tag that starts with `v`
is pushed. A manual run (`workflow_dispatch`) only uploads the APK as a workflow
artifact.

It does not run on branch pushes or pull requests. It checks the signing
secret before the JVM tests, and does not run lint or build the debug APK.
See the [build verification issue] for the proposed separate checks.

### One-time setup

1. Create the release keystore:

   ```sh
   keytool -genkeypair -v -keystore syncop-release.jks -alias syncop \
     -keyalg RSA -keysize 2048 -validity 10000
   ```

   Keep the keystore file and its passwords safe and make a backup. If they
   are lost, installed apps cannot be updated with new releases. Never commit
   the keystore; [.gitignore] excludes `*.jks` and `*.keystore`.

2. Add these repository secrets on GitHub (Settings > Secrets and variables >
   Actions):

   | Secret | Value |
   | --- | --- |
   | `SYNCOP_KEYSTORE_BASE64` | Output of `base64 -w0 syncop-release.jks` |
   | `SYNCOP_KEYSTORE_PASSWORD` | Keystore password |
   | `SYNCOP_KEY_ALIAS` | `syncop` (or the alias you chose) |
   | `SYNCOP_KEY_PASSWORD` | Key password |

   The workflow fails with a clear message if the keystore secret is missing.
   It never publishes an unsigned APK.

### Making a release

1. Increase `versionCode` and set `versionName` in [app/build.gradle.kts].
   Use a higher code for each new release. Android normally rejects a
   downgrade, which has a lower code than the installed app. An APK with the
   same code can replace the installed app if the package name and signing
   key match. See the [Android version rules].
2. Commit, then tag and push:

   ```sh
   git tag v0.1.0
   git push origin v0.1.0
   ```

3. The workflow creates the GitHub release with `syncop-v0.1.0.apk` attached.
   Users download this signed APK and open it on the phone, as described in
   the [download instructions]. This project distributes APKs through GitHub
   Releases.
4. To reinstall the same signed version with adb and keep app data, use:

   ```sh
   adb install -r syncop-v0.1.0.apk
   ```

   The `-r` option permits replacement; it does not bypass signature checks
   or downgrade checks. See the [adb install options]. A debug APK uses a
   different key from the release APK. See the [debug installation warning]
   before changing between these builds.

### Signed local builds

Set these environment variables before `gradle assembleRelease`:
`SYNCOP_KEYSTORE_PATH`, `SYNCOP_KEYSTORE_PASSWORD`, `SYNCOP_KEY_ALIAS`,
`SYNCOP_KEY_PASSWORD`.

The signed APK is written to:

```text
app/build/outputs/apk/release/app-release.apk
```

## Workflow

Follow the [task rules] for issue moves, checks and merges. Follow the
[agent guide] for writing rules and required reading.

[app/src/test/]: ../app/src/test/
[ViewModel tests]: ../app/src/test/java/fi/kaihola/syncop/SyncopViewModelTest.kt
[device testing guide]: device-testing.md
[Android version rules]: https://developer.android.com/studio/publish/versioning
[download instructions]: ../README.md#download
[adb install options]: https://developer.android.com/tools/adb#move
[debug installation warning]: device-testing.md#pull-the-raw-recording

[shell.nix]: ../shell.nix
[app/build.gradle.kts]: ../app/build.gradle.kts
[model/BeatColor.kt]: ../app/src/main/java/fi/kaihola/syncop/model/BeatColor.kt
[ui/Timeline.kt]: ../app/src/main/java/fi/kaihola/syncop/ui/Timeline.kt
[.github/workflows/release.yml]: ../.github/workflows/release.yml
[.gitignore]: ../.gitignore
[Releases]: #releases
[release workflow]: ../.github/workflows/release.yml
[build verification issue]: tasks/13-check-every-push-without-release-secrets-and-pin-one-gradle-version.md
[gradle.properties]: ../gradle.properties
[Compose UI tests]: ../app/src/test/java/fi/kaihola/syncop/ui/SyncopAppTest.kt
[attack detector]: ../app/src/main/java/fi/kaihola/syncop/audio/OnsetDetector.kt
[click synthesis]: ../app/src/main/java/fi/kaihola/syncop/audio/ClickSynth.kt
[calibration]: ../app/src/main/java/fi/kaihola/syncop/audio/Calibration.kt
[task rules]: ../TASKS.md#rules
[agent guide]: ../AGENTS.md
