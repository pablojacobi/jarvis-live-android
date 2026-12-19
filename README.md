# Jarvis Live

Jarvis Live is the Android device module of
[Jarvis](https://github.com/pablojacobi/jarvis-assistant). Jarvis Assistant is
the home voice stack: an Echo, Home Assistant, and a small skill service.
This repository is the on-device listener. It detects "Hey Jarvis" on the
phone or tablet and does not replace the skill.

The app does not call Home Assistant, does not hold an API key, and does not
open a network session. Audio stays on the device. `WakeWordService.onDetected`
is the one place a later session with the assistant would start. That session
is not in this tree.

## What it does

A foreground service of type `microphone` keeps an `AudioRecord` open at
16 kHz mono PCM16, holds a partial wake lock, and shows a persistent
notification, including while the screen is locked.

- `AudioFramer` splits PCM into 10 ms frames (160 samples).
- `MicroFrontend` runs the TensorFlow Lite Micro audio frontend through JNI
  (30 ms window, 10 ms step, 40 mel features, noise reduction and AGC).
- `WakeWordModel` runs the microWakeWord `hey_jarvis` v2 model with LiteRT.
  Features are int8 in and the probability is uint8 out. The default cutoff
  is 0.97 over a sliding window of 5 scores.
- After a detection the engine ignores further scores until two seconds of
  audio have passed, so one "Hey Jarvis" does not fire twice. The cooldown
  is counted in samples, not in wall-clock time.
- Each detection logs `JarvisWake: detected score=…` (`adb logcat -s JarvisWake`),
  increments an on-screen counter, plays a short tone, and broadcasts the
  score inside the app.
- The screen has a start/stop button, a threshold slider, microphone and
  notification permission requests, and a button for the battery-optimization
  exemption. The UI strings are English by default, with a Spanish translation
  under `app/src/main/res/values-es/`.

`minSdk` is 30. `compileSdk` and `targetSdk` are 36. The application id is
`com.pablojacobi.jarvislive`.

## Requirements

- JDK 17.
- Android SDK platform `android-36` (`compileSdk` 36) and platform-tools.
- The native frontend needs the NDK and CMake. `app/build.gradle.kts` pins
  CMake 3.22.1 and does not pin `ndkVersion`. A debug build on a machine
  that has several NDKs installed selected NDK 27.0.12077973.
- The Gradle file asks for 16 KB ELF alignment
  (`ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON`) and the ABIs `arm64-v8a`,
  `armeabi-v7a`, and `x86_64`. In the debug APK from that build, the `LOAD`
  segments of `libjarvisfeatures.so` are aligned to `0x4000` on arm64-v8a
  and x86_64. armeabi-v7a stays at `0x1000`.
- Android Gradle Plugin 8.13.2, Kotlin 2.1.21, Gradle 8.13. The wrapper is
  in `gradle/wrapper/`.

Point the SDK at the build with `local.properties` or with `ANDROID_HOME`.
There is no Android Studio requirement.

## Build and install

```sh
cp local.properties.example local.properties
# edit sdk.dir, or export ANDROID_HOME instead

export JAVA_HOME=$(/usr/libexec/java_home)  # macOS
./gradlew assembleDebug
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -s JarvisWake
```

On the device: grant the microphone and notifications, exempt the app from
battery optimization, press the start button, lock the screen, and say
"Hey Jarvis" with at least two seconds between tries. Unlock and read the
counter. Logcat should show one `detected score=…` line per detection.

The release build type does not minify and has no signing config. This is
not a Play Store package.

## Configuration

There is no server URL, token, hostname, or keystore in the project.
`local.properties` holds only `sdk.dir` and is gitignored. Copy
`local.properties.example` and replace the placeholder path.

The detection threshold and the sliding window live in the app's private
preferences (`jarvis_live`). The slider sets the threshold from 0.50 to
0.999. The default is 0.97, and the default window is 5, matching
`app/src/main/assets/wakewords/hey_jarvis.json`.

## Tests

JVM unit tests (no device):

```sh
export JAVA_HOME=$(/usr/libexec/java_home)  # macOS
./gradlew test
```

They cover PCM framing (`AudioFramerTest`), the threshold and cooldown
(`WakeWordDecisionTest`), model stride, quantization, and sample accounting
with a fake interpreter (`WakeWordModelTest`), session teardown
(`SessionCoordinatorTest`), and the format specifiers in `strings.xml`
(`StringResourcesTest`). Reports land in
`app/build/reports/tests/testDebugUnitTest/`.

Instrumented tests need a device or emulator. They are not run by
`./gradlew test`. Build the test APK with `./gradlew assembleDebugAndroidTest`
and run it, with a device listed by `adb devices`, with:

```sh
./gradlew connectedDebugAndroidTest
```

`MicroFrontendTest` checks that the native frontend emits 40 features every
10 ms. The native frontend does not load on a plain JVM, so it stays
instrumented.

`WakeWordWavTest` runs `hey_jarvis.wav` and `negative.wav` through the model.
Those files are not committed: the macOS system voices that generate them are
not redistributable. On macOS, generate them with `say` and `afconvert` before
building the test APK:

```sh
./scripts/make-test-audio.sh
./gradlew connectedDebugAndroidTest
```

The script writes 16 kHz mono PCM16 WAVs to
`app/src/androidTest/assets/`, which is gitignored. When the files are missing,
`WakeWordWavTest` skips itself with a message instead of failing.

## Known limitations

- **The process cannot restart the microphone service from the background on
  Android 14 and newer.** A microphone foreground service uses a while-in-use
  permission. `START_STICKY` comes back in the background, and
  `startForeground` can throw. The service catches that, logs it, posts a
  normal notification asking the user to open the app, and stops. Listening
  with the screen locked still works once the service is already running.
  See the Android docs on
  [while-in-use restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start#wiu-restrictions)
  and
  [foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types#while-in-use).
- **On-device detection and battery use are not verified here.** The unit
  tests do not hear a microphone. Confirm on your own hardware with the
  steps above.
- **The wake word model is English.** `hey_jarvis.json` lists
  `trained_languages: ["en"]`. The UI text defaults to English and also has a
  Spanish translation.
- **No assistant session.** A detection does not talk to Jarvis Assistant,
  Home Assistant, or any network API.

## Third-party code and license

MIT for this app's own code. See `LICENSE`. Vendored frontend, kissfft, the
JNI wrapper, and the wake-word model keep their own licenses. See
`THIRD_PARTY.md`.
