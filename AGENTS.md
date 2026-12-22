# jarvis-live-android

On-device wake-word listener for Jarvis Assistant. Audio stays on the device. No Home Assistant, no API key, no network session. Build, install and limits: `README.md`. This repo has no CI.

## Checks

```sh
export JAVA_HOME=$(/usr/libexec/java_home)   # macOS
./gradlew test
./gradlew assembleDebug assembleDebugAndroidTest
```

JVM tests do not load the native frontend. Instrumented tests need a device or emulator.

## Device tests

- TDD: failing test first, then the code. Keep the red and green output.
- Platform APIs (AudioRecord, foreground microphone service, permissions) need an `androidTest` on a device.
- Install both APKs with `adb install -r`, then run each class with `adb shell am instrument`. Do not use `connectedAndroidTest` or `connectedDebugAndroidTest`: they uninstall the app when they finish.
- `WakeWordWavTest` needs WAVs from `./scripts/make-test-audio.sh`. Those files are gitignored. If they are missing, the test skips.

## Rules

- `local.properties`, keystores and signing files stay out of git.
- Do not add a server URL, token or key to this tree.
- A detection does not start an assistant session; `WakeWordService.onDetected` is the hook for later work.
- Commits, PRs, issues and docs do not name which model or tool did the work.
- This is a public repo. Merge locally with the noreply identity and UTC dates, then push. `gh pr merge` and the GitHub web UI stamp the account's primary email.

## Related

- Assistant stack: https://github.com/pablojacobi/jarvis-assistant
