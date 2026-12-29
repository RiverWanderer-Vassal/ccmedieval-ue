Commands & Colors: Medieval - Ultimate Edition for Vassal (CCM UE), the rules-enforced Vassal module. This file is a source for the "using the module" notebook: questions about the module itself (menus, buttons, options, online play, the computer player, films and reports). Questions about the game's rules belong to the rules notebook.

# Commands & Colors: Medieval - UE 0.0.84: module description and reuse guide

Generated from the source at packaging (29 Dec 2026, cc-ue-core v0.149.0 (9136268)). It travels with the release: `CCMedievalUltimate.vmod`, its Guest/public builds, the version stub and the private source bundle. Part 1 says what the module is; Part 2 says how to reuse what it is made of.

## Part 1. The module

- **Name:** Commands & Colors: Medieval - UE (in the Vassal library; outside Vassal, "Commands & Colors: Medieval - UE for Vassal")
- **Version:** 0.0.84; **library description:** Ultimate Edition - taking Medieval fun to another level!
- **Vassal:** written for 3.8.0 and later; package `ccmue` (game) on `ccue` (shared core, cc-ue-core v0.149.0 (9136268))

"Ultimate Edition - taking Medieval fun to another level!" A fully rules-enforced Commands & Colors: Medieval module
for VASSAL 3.8, on the shared UE rules engine (the CCN UE / CCA UE architecture; this repository was forked from
CCA UE, whose early history it keeps).

### Editions built from this source
- `tools/package.sh [version]`: (commit first: the bundle holds the committed history)
- `tools/package.sh [version] --guest`: the Guest Module (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026), build/CCMedievalUltimate-Guest.vmod: the same code, name and version WITHOUT the set-up code (ccmue/vassal/Setup), the computer player and the scenario library; it joins games and opens the games it is sent (they carry their scenario's text).

### What is new in 0.0.84

```
0.0.84 (29 Dec 2026) - Manual play: the rules off
- More > Manual > Play in Manual... turns the rules off for the whole table (a reason is asked; online, your opponent is
  asked to agree). A red edge and a "RULES OFF" strip show it; a click on the strip turns the rules back on.
- With the rules off, units and Leaders are dragged where they go (Shift: the Leader), and a right-click takes or
  recovers a hit, orders, moves, eliminates, or attacks by hand: the dice the rules give are offered, the hits and flags
  are counted, with Apply hits and the Leader check.
- Manual tools: Off the battlefield (a palette of lost pieces, dragged back onto a hex at full strength), Roll dice,
  Draw a card, Take a card from the discards, Discard at random, and Victory Banners +1/-1. Every change is logged.
- Supervised: the battle log says whether each move or roll is one the rules allow; nothing is stopped.
- Back to the rules checks the position first (one unit and one Leader a hex, blocks within strength, the hand the
  Command gives), then play goes on as it stands, or from the start of the turn if a battle was left half fought.
- New game: "Play in Manual" sets the battle out by the rules, then the whole table plays with the rules off (not with
  online dice). The computer never plays an army while the rules are off.
```

### Materials in the module

Counted from the built module `CCMedievalUltimate.vmod`. Families are the file-name prefix before the first `_`.

**Images:** 468 files, 25.0 MB

| Family | Files | MB | Examples |
|---|---:|---:|---|
| `fig` | 113 | 2.47 | `fig_byz_cav_hc.png`, `fig_byz_cav_lbc.png`, `fig_byz_cav_lc.png` |
| `card` | 39 | 4.62 | `card_00_back.gif`, `card_ambush.gif`, `card_clashofshields.gif` |
| `lan` | 38 | 0.33 | `lan_art.png`, `lan_art2.png`, `lan_art3.png` |
| `icn` | 27 | 0.05 | `icn-action-battlefield.png`, `icn-action-leadership.png`, `icn_IA_both.png` |
| `york` | 27 | 0.23 | `york_art.png`, `york_art2.png`, `york_art3.png` |
| `crus` | 25 | 0.28 | `crus_banner.png`, `crus_cav_HHKC.png`, `crus_cav_HHKC2.png` |
| `unittype` | 24 | 0.02 | `unittype-A.png`, `unittype-AB.png`, `unittype-E.png` |
| `terrain` | 16 | 0.74 | `terrain-bridge-corner.png`, `terrain-bridge.png`, `terrain-brokenground.png` |
| `byz` | 12 | 0.16 | `byz_cav_hc.png`, `byz_cav_lbc.png`, `byz_cav_lc.png` |
| `hits` | 12 | 0.01 | `hits-0-blocks.png`, `hits-0.png`, `hits-1-blocks.png` |
| `hun` | 12 | 0.16 | `hun_cav_hc.png`, `hun_cav_lbc.png`, `hun_cav_lc.png` |
| `sar` | 11 | 0.17 | `sar_LBC.png`, `sar_cav_hc.png`, `sar_cav_lbc.png` |
| `ia` | 10 | 3.55 | `ia_darken_the_sky.png`, `ia_fightingmarch.png`, `ia_fire_and_close.png` |
| `number` | 10 | 0.01 | `number-white-0.png`, `number-white-1.png`, `number-white-2.png` |
| `tan` | 9 | 0.01 | `Tan_A.png`, `Tan_F.png`, `Tan_FA.png` |
| `sax` | 9 | 0.11 | `sax_cav_lc.png`, `sax_cav_mc.png`, `sax_inf_aux.png` |
| `marker` | 7 | 0.01 | `marker-bow-circle.png`, `marker_attacker.png`, `marker_evade.png` |
| `vik` | 7 | 0.08 | `vik_inf_aux.png`, `vik_inf_hi.png`, `vik_inf_lb.png` |
| `dice` | 6 | 0.01 | `dice-banner.png`, `dice-heavy.png`, `dice-leader.png` |
| `ccm` | 5 | 1.31 | `CCM.Terrain.Chart.v1.0.png`, `ccm-ref-sheet-base1.jpg`, `ccm-ref-sheet-base2.jpg` |
| `highlight` | 5 | 0.01 | `highlight-new-block-large.png`, `highlight-new-block-med.png`, `highlight-new-block-rect.png` |
| `victrack` | 5 | 0.19 | `victrack-5.png`, `victrack-6.png`, `victrack-7.png` |
| `mide` | 4 | 0.03 | `mide_banner.png`, `mide_inf_auxbow.png`, `mide_inf_auxbow2.png` |
| `purp` | 3 | 0.00 | `Purp_all.png`, `Purp_byz.png`, `Purp_crus.png` |
| `exp1` | 2 | 1.97 | `Exp1 Foot Unit Reference.png`, `Exp1 Mounted Unit Reference.png` |
| `saxon` | 2 | 0.67 | `SAXON INSPIRED ACTIONS.png`, `Saxon banner.png` |
| `viking` | 2 | 0.62 | `VIKING INSPIRED ACTIONS.png`, `Viking banner.png` |
| `relic` | 2 | 0.02 | `relic.png`, `relic_sm.png` |
| `side` | 2 | 0.00 | `side_purple.png`, `side_tan.png` |
| (single files) | 22 | 7.12 | `Ambush-Morale.png`, `Armor Class table.png`, `Ayyubid IA.png` |

**Sounds:** 5 files, 18.1 MB

| Family | Files | MB | Examples |
|---|---:|---:|---|
| `film` | 5 | 18.11 | `film_call.wav`, `film_end.wav`, `film_intro_ce_fut_en_mai.wav` |

**Data resources:** `ccmue/i18n (.properties)` 32; `ccmue/scenarios (.json)` 1; `ccmue/scenarios (.tsv)` 2; `ccmue/scenarios (.txt)` 203

**Translations (keys per language):** da 2122, de 2122, en 2108, es 2122, fr 2122, it 2122, ja 2122, ko 2122, nl 2122, pl 2122, scen_da 1232, scen_de 1232, scen_es 1232, scen_fr 1232, scen_it 1232, scen_ja 1232, scen_ko 1232, scen_nl 1232, scen_pl 1232, scen_zh 1232, zh 2122

**Scenario catalogue** (`scenarios/catalogue.tsv`): 110 scenarios; columns: `code`, `collection`, `name`, `date`, `top`, `bottom`, `banners`, `units_top`, `units_bottom`, `todo`, `skipped`, `warnings`

<details><summary>CREDITS.txt</summary>

```
Commands & Colors: Medieval Ultimate Edition (CCM UE) - credits (licence terms: LICENSE.txt)

- Commands & Colors: Medieval and Expansion #1 The Crusades are designed by Richard Borg and published by GMT Games
  (c) GMT Games. GMT's material is used under GMT's own terms for electronic versions of its games (see LICENSE.txt).
- CCM UE: module by Mark Benson (rules engine and interface, after his Commands & Colors: Napoleonics and Ancients
  Ultimate Editions).
- VarRobot, the computer opponent: a rules-based player built for the UE modules (no AI service is used in games).
- The CCMedieval 2.2.0 VASSAL module and its extensions, whose art, scenario set-ups and sounds this module uses,
  and the community scenarios published via commandsandcolors.net, with thanks to their authors.
- Card flip, dice, shuffle, marching and bell sounds from the CCMedieval VASSAL module.
```
</details>
