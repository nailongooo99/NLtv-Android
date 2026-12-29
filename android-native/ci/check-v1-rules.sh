#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
if command -v javac >/dev/null 2>&1; then
    compiler=(javac)
else
    compiler=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
"${compiler[@]}" -encoding UTF-8 -d "$out" app/src/main/java/com/rcst20/currentmusic/engine/CtReleaseRules.java ci/CtReleaseRulesSelfTest.java
java -cp "$out" com.rcst20.currentmusic.engine.CtReleaseRulesSelfTest
