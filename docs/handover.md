# CCM UE (Commands & Colors: Medieval UE) — handover

Status at 4 Nov 2026, build **0.0.3** (0.0.3: the combat window is placed clear of every unit in or near the battle — Mark's first game showed it covering the two Warriors still due to battle after a First Strike). Module name "Commands & Colors: Medieval UE"; description "Ultimate Edition - taking Medieval fun to another level!".

## Where things are
- Module (from 0.0.10; Mark, 12 Nov 2026): iCloud Drive `CCUE/CCM/CCMedievalUltimate.vmod`; full source (git bundle, history included): `CCUE/CCM/src/ccmue-src.bundle` (`git clone ccmue-src.bundle ccmue`). Earlier builds: Dropbox `CCN/`.
- Forked from the CCA UE bundle: Java 11 engine `ccmue.engine` (rules, procedure stack, replay with recorded dice), Swing/VASSAL 3.8.0 interface `ccmue.ui` / `ccmue.vassal`, same UI spec as CCN/CCA UE (auto-ordering, take back orders, movable/closeable combat window, leader casualty checks pause, battle log, player aids, auto game logs, bug reports to the shared public RiverWanderer-Vassal/cc-ue-issues (form ccm-ue.yml) — not the GMT repos).
- Art and sounds: copied unchanged from CCMedieval 2.2.0 (sounds decoded MP3 → WAV, no recompression). No higher-resolution CCM art found on the iMac or Google Drive; the laptop was not reachable.
- Scenario converter: `tools/scen/ccm_to_ue.py <decoded saves> <out>` reads the 2.2.0 saves (VASSAL XOR save decoding in `decode_vsav.py` / `vpieces.py`), then merges hand encodings from `tools/scen/manual/<code>.txt` (`resolves:` rule numbers / `cards` / `reserves` / `all`; `drop:` prefix). Output goes to `engine/src/ccmue/scenarios` with `catalogue.tsv`.
- Build: `tools/package.sh <version>` (commit first). Tests: `ScriptedRules` (69 forced-dice rule checks), `Soak <n> <scenarios>` (random games + replay equality), `harness/CCMHarness.java` (real VASSAL Player under xvfb at 1440 × 810: scenario browser, set-out, battle dice, save/reload equality, screenshots).

## Test results (0.0.2)
- 69/69 scripted rule checks pass.
- Soak: 288 random games over every ready scenario, all finish and replay identically (only failure was the one-army Yarmuk save, now listed as not ready).
- VASSAL harness: Dara, Dorylaeum (camps) and Hattin – Raymond III Escapes (rugged hills, exits): save/reload identical, auto log written, screenshots checked.

## Scenarios
85 converted (EPIC-board saves skipped). **47 play as published**, including **all 19 core and all 20 Crusades scenarios**. The other 38 are community scenarios listed greyed with their open points (special rules not yet encoded: Zeal, Night, Fog, Francisca, Sword of Allah, Viking/Saxon "no War Council" saves, etc.; Yarmuk's save holds only the Rashidun army; Liegnitz puts a unit on a river; Kleidion needs ramparts and impassable hills).

Scenario rules encoded in 0.0.2: single-unit reserves and reinforcements, fordable stream (013), Sassanid flag zone (017), exits (by kind, from the start of the turn, own/enemy baseline, clear terrain, given hexes, a named leader, the relic unit; leaders scoring), roll for first player (009), no draw / Scout banner / hill majority (019), rugged hills (117–120), lake and mountain hexes (105, 106), gate banner (107), Crusader leader banners (109), Turkish LBC feigning with the Fatimids (111), four camps (112), Robert Fulcoy's exit (114), Saladin's growing hand (116), card loss and camp sudden death (120), pitched Crusader camps (102).

## Rulings taken while working unattended — please confirm
1. Leadership Any Section keeps the 1-unit fallback.
2. First Strike played as the only card orders nothing.
3. Rally: a new leader may only replace one that was lost.
4. Cry Havoc assigns symbols own colour → helmet → flag; a leader may use a flag.
5. Fire and Close: movement optional (card clarification); must end adjacent to the target.
6. Feigned retreat: attacker eliminated → normal Momentum Advance; no sword rolled → no advance (FAQ).
7. Bravery: +1 flag ignored, or all flags on the Expansion #1 sheets.
8. Dara: Scout is not a left-flank card; entering is the unit's move and it may then battle.
9. Stream crossing (013) approximated by row.
10. Elephants and Medium Crossbow Cavalry are flagged (no rules in the GMT books); Light Cavalry Swarm and Shield Wall Battlefield Actions are not implemented yet.
11. Dorylaeum (102): a camp may be pitched only on clear ground, on a medium or heavy foot unit not next to a Turkish unit, using one of the card's orders, once a turn; that unit may not move or battle. **The camp's banner is kept until a Turkish unit takes the camp** (not lost when the Crusader unit leaves it) — confirm, the card says "deployed and occupied".
12. Hab (114): the exit point is on the left edge beside the fourth row; the three hexes touching it are the exit hexes. Robert must be attached to the knights; neither scores alone.
13. Hattin – Raymond III (117) and Balian (118): a leader exiting with its unit scores its own banner too ("unit and/or leader").
14. Hattin (120): cards are lost at random at the end of each turn in which Crusader pieces were eliminated (either player's turn), never below 3.
15. Tell Danith (112): all four camps are Turkish (the save's camp owners were mislabelled).
16. Nicaea (101): the lake is just the river (shoreline) hexes — nothing lies behind them on this board.
17. Rugged hills keep their hill art but play as broken ground; they block sight like ordinary hills.

## Open / next
- Mark's answers to the rulings above.
- Swarm and Shield Wall Battlefield Actions; elephants and MXBC rules if wanted.
- Community scenario special rules (list above), then a UI click-through soak like CCA UE's UiSoak/ClickPlay.
- Higher-resolution art from the laptop, if any.
- Checked against the FAQ 1.0 (Google Drive `C&C_Medieval_FAQ_1.0.docx`): Mounted Charge (heavy cavalry move 3, no ranged), the Ambush procedure (bonus combat only against the ambusher, no battle back), Fire and Close (may fire without closing; if it moves it must close; battle optional), Rally new leader (never into a unit with a leader), Leadership token gain, Move a Leader, and the Dara entry rules all match the engine. `CCM_Reference_v1_0_4.pdf` (player reference) not yet compared.
