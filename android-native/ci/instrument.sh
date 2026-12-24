#!/usr/bin/env bash
set -euo pipefail

artifact_dir=${1:?Specify the directory containing the app and test APKs}
app_apk=$(find "$artifact_dir" -name app-debug.apk -print -quit)
test_apk=$(find "$artifact_dir" -name app-debug-androidTest.apk -print -quit)
test -n "$app_apk" && test -n "$test_apk"
adb install -r "$app_apk"
adb install -r "$test_apk"
adb shell am instrument -w -r \
  com.rcst20.currentmusic.engine.debug.test/androidx.test.runner.AndroidJUnitRunner |
  tee engine-instrumentation.txt
if grep -Eq '(FAILURES|INSTRUMENTATION_FAILED|shortMsg=)' engine-instrumentation.txt; then
  exit 1
fi
grep -Eq '^OK +\([1-9][0-9]* tests?\)' engine-instrumentation.txt
