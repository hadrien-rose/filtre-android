#!/usr/bin/env bash
# Compile le moteur (LightCraft, portage Android de bearcraft-studios, commit épinglé) avec le petit programme
# rust/filtre, pour le Pixel (arm64), et le pose dans app/src/main/jniLibs/arm64-v8a/libfiltre.so.
# Besoin : rustup, cargo-ndk, et ANDROID_NDK_HOME (NDK r29).
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=https://github.com/bearcraft-studios/lightcraft-android
PIN=0378c7ee5a430ffc7ba1907325c0ae2314b7b1cf
SRC=${MOTEUR_SRC:-"$PWD/.moteur"}
if [ ! -d "$SRC/.git" ]; then
  git init -q "$SRC" && git -C "$SRC" remote add origin "$REPO"
fi
if [ "$(git -C "$SRC" rev-parse HEAD 2>/dev/null || true)" != "$PIN" ]; then
  git -C "$SRC" fetch -q --depth 1 origin "$PIN" && git -C "$SRC" checkout -q --force "$PIN"
fi
rm -rf "$SRC/apps/filtre" && cp -R rust/filtre "$SRC/apps/filtre"
grep -q '"apps/filtre"' "$SRC/Cargo.toml" || sed -i.bak 's|^members = \[\(.*\)\]|members = [\1, "apps/filtre"]|' "$SRC/Cargo.toml"
(cd "$SRC" && cargo ndk -t arm64-v8a --platform 29 build --release -p filtre)
OUT=app/src/main/jniLibs/arm64-v8a
mkdir -p "$OUT"
STRIP=$(ls "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin/llvm-strip | head -1)
"$STRIP" -o "$OUT/libfiltre.so" "$SRC/target/aarch64-linux-android/release/filtre"
ls -l "$OUT/libfiltre.so"
