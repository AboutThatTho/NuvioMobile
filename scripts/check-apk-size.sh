#!/usr/bin/env bash
# APK size guard (see "APK size" in LAUNCHER_RULES.md). Usage: scripts/check-apk-size.sh <apk>...
# Fails if something we deliberately leave out is back in an APK, if translations are back in resources.arsc
# (app/language-packs.gradle), or if the all-in-one APK grows past MAX_MB; warns when it passes WARN_MB.
set -euo pipefail
WARN_MB=${WARN_MB:-140}
MAX_MB=${MAX_MB:-150}
MAX_ARSC_MB=${MAX_ARSC_MB:-6}
status=0
for apk in "$@"; do
  libs=$(unzip -Z1 "$apk" | grep '^lib/' || true)
  bad=$(grep -E '^lib/x86(_64)?/|/libvlc(jni)?\.so$|/libonnxruntime\.so$|/libsherpa-onnx-jni\.so$|/libcronet[^/]*\.so$|/libmediainfo\.so$' <<<"$libs" || true)
  # The Usenet engine stays out until the app has code that starts it (app/launcher.gradle).
  if [ ! -d app/src/main/java/com/nuvio/tv/core/usenet ]; then
    bad+=$(grep -E '/libnuvio_usenet\.so$' <<<"$libs" || true)
  fi
  if [ -n "$bad" ]; then
    echo "::error::$(basename "$apk") contains libraries we leave out (x86, VLC, the bundled speech engine, Cronet or MediaInfo):"
    echo "$bad"
    status=1
  fi
  if unzip -Z1 "$apk" 'org/bouncycastle/pqc/crypto/picnic/*' >/dev/null 2>&1; then
    echo "::error::$(basename "$apk") contains BouncyCastle's Picnic tables (app/launcher.gradle excludes them)."
    status=1
  fi
  arsc_mb=$(( $(unzip -p "$apk" resources.arsc | wc -c) / 1048576 ))
  if [ "$arsc_mb" -gt "$MAX_ARSC_MB" ]; then
    echo "::error::$(basename "$apk") has a ${arsc_mb} MB resources.arsc: are the translations back in it?"
    status=1
  fi
  mb=$(( $(stat -c %s "$apk") / 1048576 ))
  echo "$(basename "$apk"): ${mb} MB"
  if [ "$mb" -gt "$MAX_MB" ]; then
    echo "::error::$(basename "$apk") is ${mb} MB (over ${MAX_MB} MB): check the size breakdown for what grew."
    status=1
  elif [ "$mb" -gt "$WARN_MB" ]; then
    echo "::warning::$(basename "$apk") is ${mb} MB (over ${WARN_MB} MB): check the size breakdown for what grew."
  fi
done
exit $status
