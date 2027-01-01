#!/bin/bash
# SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
# Build build/CCMedievalUltimate.vmod: engine + UI + VASSAL classes, scenarios, i18n, art (as built by build_art.py,
# copied unchanged), buildFile, moduledata, CHANGELOG, CREDITS; and the full source as a git bundle beside it.
#   tools/package.sh [version]      (commit first: the bundle holds the committed history)
#   tools/package.sh [version] --guest  the Guest Module (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026),
#     build/CCMedievalUltimate-Guest.vmod: the same code, name and version WITHOUT the set-up code (ccmue/vassal/Setup),
#     the computer player and the scenario library; it joins games and opens the games it is sent (they carry their
#     scenario's text). A check fails the build if any of them gets in. No bundle.
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd); V=${VASSAL_LIB:-$("$(dirname "$0")/vassal-lib.sh")}
VER=${1:-0.0.1}; GUEST=""; [ "$2" = "--guest" ] && GUEST=1
OUT=CCMedievalUltimate.vmod; [ -n "$GUEST" ] && OUT=CCMedievalUltimate-Guest.vmod
GUEST_GONE='^ccmue/scenarios/|^ccmue/vassal/(Setup|ComputerPlayers)[.$]|^ccmue/ui/Standalone[.$]|^ccmue/engine/(HeuristicBot|RandomPlayer|AiRules)[.$]|^ccue/ai/(Lookahead|Fit|Features|Match|Cases|Record|Candidate|Guard|Search|TrainingData|AiReply|RulesSoak)[.$]'
(cd "$ROOT" && python3 tools/standards_check.py) || exit 1   # core register of checkable standards (core v0.163.0)
(cd "$ROOT" && python3 tools/i18n/dangling.py) || exit 1   # no text cut off with a trailing space
bash "$ROOT/tools/core-drift-check.sh"   # core/ exactly as its release tag, or no build (cc-ue-core docs/repo-standard.md, Mark 29 Dec 2026)
[ -d "$ROOT/art" ] || { echo "art/ missing: run python3 -I tools/build_art.py <v4 module dir> art"; exit 1; }
# the release commit carries its own VERSION (Main said 0.0.62 until 0.0.166); this keeps a test package in step
sed -i "s/public static final String VERSION = \"[^\"]*\"/public static final String VERSION = \"$VER\"/" $ROOT/vassal/src/ccmue/vassal/CCMUEModule.java
rm -rf $ROOT/build/mod $ROOT/build/vmod && mkdir -p $ROOT/build/mod $ROOT/build/vmod/images $ROOT/build/vmod/art $ROOT/build/vmod/sounds
# a failed compile stops the build (overnight review, 1 Jan 2027: "| grep ... || true" hid javac's exit status)
javac -Xlint:-options --release 11 -cp "$V/*" -d $ROOT/build/mod $(find $ROOT/engine/src $ROOT/core $ROOT/vassal/src -name '*.java') > $ROOT/build/javac.log 2>&1 \
  || { grep -v "Picked up\|^Note" $ROOT/build/javac.log; echo "package: compile FAILED"; exit 1; }
grep -v "Picked up\|^Note" $ROOT/build/javac.log || true
compgen -G "$ROOT/engine/src/ccmue/scenarios/*.txt" >/dev/null || bash $ROOT/tools/get-scenarios.sh
mkdir -p $ROOT/build/mod/ccmue/i18n $ROOT/build/mod/ccmue/scenarios
cp $ROOT/engine/src/ccmue/i18n/*.properties $ROOT/build/mod/ccmue/i18n/
cp $ROOT/engine/src/ccmue/scenarios/*.txt $ROOT/engine/src/ccmue/scenarios/*.tsv $ROOT/build/mod/ccmue/scenarios/
cp $ROOT/engine/src/ccmue/scenarios/*.json $ROOT/build/mod/ccmue/scenarios/ 2>/dev/null || true   # tournament schedules (docs/tournaments.md in cc-ue-core)
cp -r $ROOT/build/mod/ccmue $ROOT/build/mod/ccue $ROOT/build/vmod/   # the game and the shared core (ccue.*)
if [ -n "$GUEST" ]; then   # the Guest Module: no set-up code, no scenario library, no computer player
  (cd $ROOT/build/vmod && find ccmue ccue -type f | grep -E "$GUEST_GONE" | xargs -r rm -f && rm -rf ccmue/scenarios)
fi
# the square UE tile (core standards, "The module's own Dock icon"; Mark, 8 Dec 2026): the Dock icon, the legacy About
# Screen's image and the buildFile's aboutImage; drawn from the box cover when art/ has none, so no build needs a manual step
[ -f "$ROOT/art/ue_tile.png" ] || python3 "$ROOT/tools/build_ue_tile.py" "$ROOT/art/box-cover.jpg" "$ROOT/art/ue_tile.png" || { echo "art/ue_tile.png missing and could not be drawn from art/box-cover.jpg"; exit 1; }
# the films' music (tools/make_film_music.py, medieval tunes on the CC0 VSCO-2 CE samples; docs/film-music.md)
[ -f "$ROOT/art/film_end.wav" ] && [ -f "$ROOT/art/film_call.wav" ] || { echo "art/film_*.wav missing: copy them from iCloud CCUE/CCM/src/film-music/ or run python3 -I tools/make_film_music.py <VSCO-2-CE samples> art (github.com/sgossner/VSCO-2-CE)"; exit 1; }
# art to art/, sounds to sounds/, not images/ (core standards, "Art outside images/"; Mark, 29 Dec 2026: "trim back as
# it helps reduce start up"): Vassal slices every picture in images/ into tiles on a new version's first opening, and
# nothing here draws from its tiles. images/ keeps only what Vassal itself shows: the module's icon (buildFile
# aboutImage). Copied unchanged, never re-encoded.
# GMT's printed setup maps (art-gmt gmt_sheet_<code>.jpg) stay out: the GMT view draws every scenario (ccmue.ui.SetupSheet)
for f in $ROOT/art/*; do case "$(printf %s "$f" | tr "[:upper:]" "[:lower:]")" in */gmt_sheet_*) continue ;; *.wav|*.mp3|*.ogg|*.aif|*.aiff) cp "$f" $ROOT/build/vmod/sounds/ ;; *) cp "$f" $ROOT/build/vmod/art/ ;; esac; done
mv $ROOT/build/vmod/art/ue_tile.png $ROOT/build/vmod/images/
# no GMT rule book in the module (GMT's Fan Creation Policy; Mark, 12 Dec 2026): Help › Rules opens GMT's published copies
find $ROOT/build/vmod -iname '*.pdf' -print -delete | sed 's|^|left out: |'
sed "s/@VERSION@/$VER/" $ROOT/module/buildFile.xml > $ROOT/build/vmod/buildFile.xml
sed "s/@VERSION@/$VER/; s/@DATE@/$(date +%s)000/" $ROOT/module/moduledata > $ROOT/build/vmod/moduledata
[ -n "$GUEST" ] && sed -i 's|<description>[^<]*</description>|<description>Taking Medieval fun to another level! (Guest)</description>|' $ROOT/build/vmod/moduledata
rm -f $ROOT/build/$OUT
# the full licence texts travel with every copy of the module (LICENSE-FAN-MODULE.md, section 1.4; Mark, 12 Dec 2026)
(cd $ROOT/build/vmod && cp $ROOT/module/CHANGELOG.txt $ROOT/module/CREDITS.txt $ROOT/module/LICENSE.txt $ROOT/LICENSE-FAN-MODULE.md $ROOT/LICENSE-LGPL-2.1.txt . && zip -qr -X ../$OUT buildFile.xml moduledata images art sounds ccmue ccue CHANGELOG.txt CREDITS.txt LICENSE.txt LICENSE-FAN-MODULE.md LICENSE-LGPL-2.1.txt)
ls -la $ROOT/build/$OUT
python3 $ROOT/../cc-ue-core/tools/package-check.py $ROOT/build/$OUT   # core's package check: no source, sounds only in sounds/
# Load it as a player would (Vassal's own class loader, nothing on the classpath): the edition must be the one built.
if command -v xvfb-run >/dev/null 2>&1; then
  mkdir -p $ROOT/build/loadcheck && javac -nowarn -cp "$V/*" -d $ROOT/build/loadcheck $ROOT/harness/loadcheck/LoadCheck.java 2>&1 | grep -v "Picked up" || true
  LC=$(cd /tmp && timeout 180 xvfb-run -a java -Duser.home=$(mktemp -d) -Dmenus=true -cp "$V/*:$ROOT/build/loadcheck" LoadCheck $ROOT/build/$OUT 2>&1 | grep "LOADCHECK\|^MENU")
  echo "$LC"
  WANT="GUEST false"; [ -n "$GUEST" ] && WANT="GUEST true"
  echo "$LC" | grep -q "$WANT" || { echo "WRONG EDITION UNDER VASSAL'S LOADER, build refused"; rm -f $ROOT/build/$OUT; exit 1; }
fi
if [ -n "$GUEST" ]; then   # the Guest Module can set up nothing
  BAD=$(unzip -Z1 $ROOT/build/$OUT | grep -E "$GUEST_GONE" || true)
  [ -z "$BAD" ] || { echo "SET-UP CODE, SCENARIO LIBRARY OR COMPUTER PLAYER IN THE GUEST MODULE, build refused:"; echo "$BAD" | head; rm -f $ROOT/build/$OUT; exit 1; }
  echo "Guest Module: no set-up code, no scenario library, no computer player: OK"
  exit 0
fi
(cd $ROOT && git bundle create -q $ROOT/build/ccmue-src.bundle --all) && ls -la $ROOT/build/ccmue-src.bundle
# The release guide beside the module (cc-ue-core docs/release-guide.md): written at every packaging, never a stale copy
python3 -I $ROOT/tools/release_guide.py "$VER" --vmod $ROOT/build/$OUT
