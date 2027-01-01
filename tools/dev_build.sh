#!/bin/bash
# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
# Compile engine + UI + VASSAL classes into build/mod with the i18n bundles and scenarios (for tests and Standalone).
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd); V=${VASSAL_LIB:-$("$(dirname "$0")/vassal-lib.sh")}
(cd "$ROOT" && python3 tools/standards_check.py) || exit 1   # core register of checkable standards (core v0.163.0)
(cd "$ROOT" && python3 tools/i18n/dangling.py) || exit 1   # no text cut off with a trailing space
rm -rf $ROOT/build/mod && mkdir -p $ROOT/build/mod
# a failed compile stops the build (overnight review, 1 Jan 2027: the old "| grep ... || true" hid javac's exit status)
javac -Xlint:-options --release 11 -cp "$V/*" -d $ROOT/build/mod $(find $ROOT/engine/src $ROOT/core $ROOT/vassal/src -name '*.java') > $ROOT/build/javac.log 2>&1 \
  || { grep -v "Picked up\|^Note" $ROOT/build/javac.log; echo "dev_build: compile FAILED"; exit 1; }
grep -v "Picked up\|^Note" $ROOT/build/javac.log || true
compgen -G "$ROOT/engine/src/ccmue/scenarios/*.txt" >/dev/null || bash $ROOT/tools/get-scenarios.sh
mkdir -p $ROOT/build/mod/ccmue/i18n $ROOT/build/mod/ccmue/scenarios
cp $ROOT/engine/src/ccmue/i18n/*.properties $ROOT/build/mod/ccmue/i18n/
cp $ROOT/engine/src/ccmue/scenarios/*.txt $ROOT/engine/src/ccmue/scenarios/*.tsv $ROOT/build/mod/ccmue/scenarios/
cp $ROOT/engine/src/ccmue/scenarios/*.json $ROOT/build/mod/ccmue/scenarios/ 2>/dev/null || true   # tournament schedules (docs/tournaments.md in cc-ue-core)
