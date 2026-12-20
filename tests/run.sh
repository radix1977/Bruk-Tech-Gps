#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
javac --release 17 -d "$OUT" app/src/main/java/pl/bruktech/gps/PhotoRules.java tests/PhotoRulesTest.java
java -cp "$OUT" pl.bruktech.gps.PhotoRulesTest
