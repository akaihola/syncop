# Development guide

## Build environment

The project needs JDK 17, Gradle and Android SDK 35 with Build-Tools 35.0.0.
On NixOS all of these come from [shell.nix]:

```sh
NIXPKGS_ALLOW_UNFREE=1 nix-shell --run 'gradle testDebugUnitTest assembleDebug assembleRelease'
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it
with `adb install`. The optimized release APK is written to
`app/build/outputs/apk/release/app-release-unsigned.apk`. It is unsigned unless the
`SYNCOP_*` variables from the [Releases] section are set.

Notes:

- There is no Gradle wrapper. Use the Gradle from the shell.
- The SDK in the Nix store is read only. Gradle cannot install SDK components,
  so `buildToolsVersion` in [app/build.gradle.kts] must name a version that
  [shell.nix] provides. Both list 35.0.0; the shell also has 34.0.0 because the
  Android Gradle plugin asks for it by default.
- For coding agents in the sandbox: `nix-shell` needs the Nix daemon socket,
  which the sandbox blocks, so run it with the sandbox disabled and in the
  background. `$TMPDIR` is not set outside the sandbox; use explicit log paths.

## Tests

Tests in [app/src/test/] run on the JVM with `gradle testDebugUnitTest`.
They cover attack detection, calibration windows, startup alignment, input
padding and dropping, session scoring, click density and session storage.
UI helper tests cover timeline pan, zoom, marker placement and tempo dragging.
[ViewModel tests] uses Robolectric to test Android preferences and
calibration state across Erase and ViewModel recreation. These tests do not
verify the real audio hardware or the full engine lifecycle.

Tests in [app/src/androidTest/] need a device or emulator. Run them with
`gradle connectedDebugAndroidTest`. Compose UI tests cover tempo controls,
independent click and grid choices, score updates, landscape layout and saved
selections. A calibration lifecycle test checks state across short runs,
Erase and reload. The release workflow runs the JVM tests, but does not run
these instrumented tests.

Test speaker-to-microphone timing on a real device. See the
[device testing guide] for connection steps, raw recordings and click bleed measurements.
An emulator cannot verify this timing.

## Tuning knobs

| Parameter | Location | Default | Effect |
| --- | --- | --- | --- |
| `RED_AT_MS` | [model/BeatColor.kt] | 50 | Deviation at which a marker is fully red |
| `riseRatio` | `OnsetDetector` constructor | 3.0 | How much above the background an attack must be |
| `minLevel` | `OnsetDetector` constructor | 0.02 | Absolute RMS floor for attacks |
| `refractoryMs` | `OnsetDetector` constructor | 80 | Minimum gap between two attacks |
| Low pass corner and stage count | `OnsetDetector` | 2 kHz, 3 | Click rejection versus sensitivity |
| `FREQUENCY_HZ`, `DURATION_MS` | `ClickSynth` | 4000, 4 | Click sound. Keep it above the low pass corner |
| `searchMs` | `Calibration` constructor | 250 | How long after a click the bleed is searched |
| `PLAYHEAD_FRACTION` | [ui/Timeline.kt] | 0.72 | Horizontal position of the playhead line |

## Releases

The GitHub Actions workflow [.github/workflows/release.yml] builds a signed
release APK and attaches it to a GitHub Release when a tag that starts with `v`
is pushed. A manual run (`workflow_dispatch`) only uploads the APK as a workflow
artifact.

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

Set these environment variables before `gradle assembleRelease` to get
`app/build/outputs/apk/release/app-release.apk` signed with your key:
`SYNCOP_KEYSTORE_PATH`, `SYNCOP_KEYSTORE_PASSWORD`, `SYNCOP_KEY_ALIAS`,
`SYNCOP_KEY_PASSWORD`.

## Workflow

Issues live in [TASKS.md]. Follow the rules at the end of that file. Write
documentation and comments in Simplified Technical English for a junior
engineer who is new to the project.

[app/src/test/]: ../app/src/test/
[app/src/androidTest/]: ../app/src/androidTest/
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
[TASKS.md]: ../TASKS.md

[Releases]: #releases
