# Commands & Colors: Medieval UE

"Ultimate Edition - taking Medieval fun to another level!" A fully rules-enforced Commands & Colors: Medieval module
for VASSAL 3.8, on the shared UE rules engine (the CCN UE / CCA UE architecture; this repository was forked from
CCA UE, whose early history it keeps).

- `engine/` — `ccmue.engine`: pure-Java rules engine (no VASSAL dependency). A game = scenario + encoded actions
  carrying their own dice and draws, so saves, logs, online play and undo are replay.
- `engine/src/ccmue/scenarios/` — scenarios converted from CCMedieval 2.2.0 and its extensions, with `catalogue.tsv`.
- `engine/test/` — `ScriptedRules` (forced-dice rule checks) and `Soak` (random games on every ready scenario,
  invariants, replay equality).
- `vassal/` — `ccmue.ui` (Swing view) and `ccmue.vassal` (VASSAL GameComponent / CommandEncoder, bug reports).
- `tools/` — `scen/ccm_to_ue.py` (scenario converter; hand encodings in `scen/manual/<code>.txt`),
  `scen/decode_vsav.py`, `build_art.py` (art/ and sounds from the 2.2.0 module, copied unchanged; MP3 → WAV),
  `package.sh` (vmod + git bundle), `dev_build.sh`.
- `core/` — cc-ue-core at the pinned release (`core/SYNCED_FROM.txt`), copied by `tools/sync-core.sh <tag>`; never edited here. Built into the module and the tests.
- `results/` — `CCMResults` (this game's answers for core's results summariser, `ccue.results.ResultsHooks`) and the
  `ResultsSoak` proof. Built against core's `core/engine/src/ccue/results`, not part of the module:
  `javac -d build/res -cp build/eng core/engine/src/ccue/results/*.java results/src/ccmue/results/*.java results/test/ccmue/results/*.java`,
  then `java -cp build/eng:build/res:engine/src:<VASSAL>/lib/xz-1.12.jar ccue.results.Summarise ccmue.results.CCMResults <vlog folder> --csv games.csv --out json/`.
  `vassal/src/ccmue/results/TimelineRecorder.java` is core's, copied (shared file) until the game builds against core.
- `module/` — buildFile, moduledata, CHANGELOG, CREDITS, LICENSE.
- `harness/` — `CCMHarness` (real VASSAL 3.8.1 under Xvfb (`tools/vassal-lib.sh`): scenario browser, start, play, save, reload,
  screenshots), `ccmue/ui/ClickPlay` and `ccmue/ui/UiSoak` (interface-only play).

Build: `python3 -I tools/build_art.py <CCMedieval 2.2.0 module dir> art`, commit, then `tools/package.sh <version>`
→ `build/CCMedievalUltimate.vmod` and `build/ccmue-src.bundle`. Versions are 0.0.x, one per build.
Tests: `ScriptedRules`, then `Soak 6 engine/src/ccmue/scenarios/*.txt`, then the harness on a few scenarios.
Status, rulings and open points: `docs/handover.md`.

Sources: CCM rule book (2nd printing, 2023), Expansion #1 The Crusades (2024), C&C Medieval FAQ 1.0,
commandsandcolors.net/medieval. GMT art is not stored here; it is built into the module from local copies under
GMT's VASSAL permission. Bug reports from players go to the public issues repository
`RiverWanderer-Vassal/vassal-module-issues` (shared by the UE modules).

## Copyright and licence
Vassal module produced under GMT Games' Fan Creation Policy (gmtgames.com/t-licensing.aspx).  
All original game content for Commands & Colors: Medieval is copyright and TM GMT Games, LLC, and may be used only under that policy.  
An unofficial community project; not an official GMT Games release.

### Reusing this module
Anyone considering reusing material from this module, its source or its files must know that the GMT Games content in it (the art, card text, scenario set-ups, rules wording, names and anything else that comes from Commands & Colors: Medieval or its expansions) may be reused only under GMT Games' Fan Creation Policy (https://www.gmtgames.com/t-licensing.aspx), whatever licence covers the module's code. Neither code licence grants any right in GMT Games' content. Questions about it go to GMT Games (licensing@gmtgames.com).

The code is under two licences ([LICENSE](LICENSE) says which files each covers):
- **The game's own code and data** (rules engine, computer opponents, Vassal interface, tests, build and tools; package `ccmue`): the [Fan Module Source Licence 1.0](LICENSE-FAN-MODULE.md). Source-available, not open source: use, study and modify it only to play Commands & Colors: Medieval in Vassal or CyberBoard, within GMT Games' Fan Creation Policy, free of charge; no ports to other platforms (by AI or otherwise), no reuse for other games, no commercial use. These files carry `SPDX-License-Identifier: LicenseRef-Fan-Module-1.0`.
- **The shared UE core** (`core/`, packages `ccue.*`, and the other files in [core-files.txt](core-files.txt)): the GNU Lesser General Public License 2.1 ([LICENSE-LGPL-2.1.txt](LICENSE-LGPL-2.1.txt)), as Vassal itself.

Copies taken before 12 December 2026, when the whole repository was LGPL 2.1, keep that licence. Neither licence covers GMT Games' art, rules, scenarios or card text, or other people's material (see `module/LICENSE.txt`). That material is not in this repository: `tools/get-scenarios.sh` fetches it from the owner's private art repository (the build and the tests do it when it is missing), so only the owner's account can build the module. GMT's rule books are not in the module either: Help › Rules opens GMT's own published copies. The built module file is published only on its page in the Vassal Game Library at vassalengine.org. The licences are a plain-English draft, not legal advice.

<!-- >>> cc-ue-core workflow (synced by cc-ue-core tools/align-repo.sh) -->
## Workflow
This repo follows the UE git workflow in `RiverWanderer-Vassal/cc-ue-core` `docs/workflow.md` (a branch and pull request per build or fix, squash-merged; tag `vX.Y.Z` and a GitHub Release per build) and the repo standard in `docs/repo-standard.md` there. Shared services: Fair Play (`docs/fair-play.md`), issue reporting (`docs/reporting.md`).
<!-- <<< cc-ue-core workflow -->
