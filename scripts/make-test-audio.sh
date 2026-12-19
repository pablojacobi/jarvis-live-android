#!/bin/sh
# Generate the instrumented-test WAV files locally. They are not committed
# because the macOS system voices that produce them are not redistributable.
# Run this before `./gradlew connectedDebugAndroidTest` on macOS; without the
# files WakeWordWavTest skips itself.
set -eu

cd "$(dirname "$0")/.."
out=app/src/androidTest/assets
mkdir -p "$out"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

say -v Samantha -o "$tmp/hey_jarvis.aiff" "Hey Jarvis"
say -v Samantha -o "$tmp/negative.aiff" "Good morning, the weather is nice today."

for name in hey_jarvis negative; do
    afconvert -f WAVE -d LEI16@16000 -c 1 "$tmp/$name.aiff" "$out/$name.wav"
done

echo "wrote $out/hey_jarvis.wav and $out/negative.wav"
