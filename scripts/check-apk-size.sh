#!/usr/bin/env bash
# APK size guard (see "APK size" in LAUNCHER_RULES.md). Usage: scripts/check-apk-size.sh <apk>...
# Fails if a library we deliberately leave out is back in an APK (usually after a Nuvio One merge);
# or if the Dolby Vision converter is missing; warns if the all-in-one APK grows past WARN_MB.
set -euo pipefail
WARN_MB=${WARN_MB:-150}
MIN_DOVI_BYTES=${MIN_DOVI_BYTES:-200000}
status=0
for apk in "$@"; do
  libs=$(unzip -Z1 "$apk" | grep '^lib/' || true)
  bad=$(grep -E '^lib/x86(_64)?/|/libvlc(jni)?\.so$|/libonnxruntime\.so$|/libsherpa-onnx-jni\.so$' <<<"$libs" || true)
  # The Usenet engine stays out until the app has code that starts it (app/launcher.gradle).
  if [ ! -d app/src/main/java/com/nuvio/tv/core/usenet ]; then
    bad+=$(grep -E '/libnuvio_usenet\.so$' <<<"$libs" || true)
  fi
  if [ -n "$bad" ]; then
    echo "::error::$(basename "$apk") contains libraries we leave out (x86, VLC or the bundled speech engine):"
    echo "$bad"
    status=1
  fi
  # The Dolby Vision Profile 7 to 8.1 converter. Releases up to 1.2.6-beta.1 went out without it because the build
  # skips it when the DOVI_* settings are missing. A build that isn't linked to the real libdovi is only a small stub.
  for abi in $(sed -n 's|^lib/\([^/]*\)/.*|\1|p' <<<"$libs" | sort -u); do
    size=$(unzip -l "$apk" "lib/$abi/libdovi_bridge.so" 2>/dev/null | awk '$NF ~ /libdovi_bridge\.so$/ {print $1}' || true)
    if [ "${size:-0}" -lt "$MIN_DOVI_BYTES" ]; then
      echo "::error::$(basename "$apk") has no working Dolby Vision converter for $abi (libdovi_bridge.so: ${size:-missing}). Check the DOVI_* settings in the workflow."
      status=1
    fi
  done
  mb=$(( $(stat -c %s "$apk") / 1048576 ))
  echo "$(basename "$apk"): ${mb} MB"
  if [ "$mb" -gt "$WARN_MB" ]; then
    echo "::warning::$(basename "$apk") is ${mb} MB (over ${WARN_MB} MB): check the size breakdown for what grew."
  fi
done
exit $status
