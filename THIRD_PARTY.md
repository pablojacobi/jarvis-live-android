# Third-party code

The app's own code is MIT. See `LICENSE`. The pieces below are vendored with
their license and notice files unchanged. `third_party/NOTICE` is the same
text as `app/src/main/assets/third_party/NOTICE`, and that assets copy is
packed into the APK.

## TensorFlow Lite Micro audio frontend

- Files: `app/src/main/cpp/tensorflow/lite/experimental/microfrontend/`
- Copyright 2018 The TensorFlow Authors.
- License: Apache License 2.0. Most files carry the upstream header;
  `kiss_fft_int16.cc` depends on `kiss_fft_int16.h` for the notice. Full text:
  `third_party/LICENSE-APACHE-2.0` and
  `app/src/main/assets/third_party/LICENSE-APACHE-2.0`.
- Vendored from `tensorflow/tensorflow` at commit
  `96c8ad77f2ff6473efe148c1a0ea9c924b64a5c9`, path
  `tensorflow/lite/experimental/microfrontend/lib/`.
- Source: https://github.com/tensorflow/tensorflow/tree/96c8ad77f2ff6473efe148c1a0ea9c924b64a5c9/tensorflow/lite/experimental/microfrontend/lib

## kissfft

- Files: `app/src/main/cpp/kissfft/`
- Copyright (c) 2003-2010, Mark Borgerding.
- License: BSD 3-Clause. Full text: `app/src/main/cpp/kissfft/COPYING` and
  `app/src/main/assets/third_party/kissfft/COPYING`.
- Vendored version: v1.3.0 (tag `v130`). Modified from upstream: the
  out-of-place FFT memcpy in `kiss_fft.c` is commented out, and
  `extern "C++"` guards are added in `kiss_fft.h` and `tools/kiss_fftr.h` so
  the headers work from C++. The memcpy change matches the copy that ships with
  the frontend above.
- Source: https://github.com/mborgerding/kissfft/tree/v130

## JNI wrapper

- File: `app/src/main/cpp/MicroFrontend.cpp`
- Adapted from the microfeatures module of Ava (`brownard/Ava`) at commit
  `2c76f5106597b309ab97d4d586c24c5d872c85ae`, Copyright the Ava authors,
  licensed under the Apache License 2.0, and modified for Jarvis Live. The
  file header records the upstream source and the modifications.
- License: Apache License 2.0. Full text:
  `third_party/LICENSE-APACHE-2.0` and
  `app/src/main/assets/third_party/LICENSE-APACHE-2.0`.
- Source: https://github.com/brownard/Ava/tree/2c76f5106597b309ab97d4d586c24c5d872c85ae

## microWakeWord model `hey_jarvis` v2

- Files: `app/src/main/assets/wakewords/` (`hey_jarvis.tflite`,
  `hey_jarvis.json`, `LICENSE`, `NOTICE`).
- Copyright Kevin Ahrendt. Published by the Open Home Foundation in
  `esphome/micro-wake-word-models`.
- License: Apache License 2.0. The upstream notice says the license covers
  the trained weights (`.tflite`) and the manifests (`.json`). Full text:
  `app/src/main/assets/wakewords/LICENSE`.
- Vendored from commit `40ff33f57f8fc6ad71a75ef085abbf742495b225`.
- SHA-256 of `hey_jarvis.tflite`:
  `21a7976add39ee24ec96c63d96b7aaa18e24d1d9824b963e451da8feb4b78b77`
- Default cutoff 0.97, sliding window 5, feature step 10 ms. The manifest
  lists trained language `en` and wake word `Hey Jarvis`.
- Source: https://github.com/esphome/micro-wake-word-models/tree/40ff33f57f8fc6ad71a75ef085abbf742495b225

## Not vendored

`app/build.gradle.kts` depends on `com.google.ai.edge.litert:litert:1.4.2`
(LiteRT, the TensorFlow Lite interpreter). Gradle downloads it. It is not
copied into this tree; its license is the one published with that artifact.

The Gradle wrapper scripts under `gradlew` and `gradlew.bat` carry the
Apache License 2.0 header from the Gradle project.
