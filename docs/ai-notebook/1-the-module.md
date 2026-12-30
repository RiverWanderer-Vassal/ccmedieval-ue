Commands & Colors: Medieval - Ultimate Edition for Vassal (CCM UE), the rules-enforced Vassal module. This file is a source for the "using the module" notebook: questions about the module itself (menus, buttons, options, online play, the computer player, films and reports). Questions about the game's rules belong to the rules notebook.

# Commands & Colors: Medieval - UE 0.0.118: module description and reuse guide

Generated from the source at packaging (30 Dec 2026, cc-ue-core v0.161.0 (40f84ee)). It travels with the release: `CCMedievalUltimate.vmod`, its Guest/public builds, the version stub and the private source bundle. Part 1 says what the module is; Part 2 says how to reuse what it is made of.

## Part 1. The module

- **Name:** Commands & Colors: Medieval - UE (in the Vassal library; outside Vassal, "Commands & Colors: Medieval - UE for Vassal")
- **Version:** 0.0.118; **library description:** Ultimate Edition - taking Medieval fun to another level!
- **Vassal:** written for 3.8.0 and later; package `ccmue` (game) on `ccue` (shared core, cc-ue-core v0.161.0 (40f84ee))

"Ultimate Edition - taking Medieval fun to another level!" A fully rules-enforced Commands & Colors: Medieval module
for VASSAL 3.8, on the shared UE rules engine (the CCN UE / CCA UE architecture; this repository was forked from
CCA UE, whose early history it keeps).

### Editions built from this source
- `tools/package.sh [version]`: (commit first: the bundle holds the committed history)
- `tools/package.sh [version] --guest`: the Guest Module (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026), build/CCMedievalUltimate-Guest.vmod: the same code, name and version WITHOUT the set-up code (ccmue/vassal/Setup), the computer player and the scenario library; it joins games and opens the games it is sent (they carry their scenario's text).

### What is new in 0.0.118

```
0.0.118 (30 Dec 2026) - GMT view for every battle; tournaments as a grouping
- Scenario browser, GMT view: every battle is now drawn as GMT's printed setup maps draw one, Wars of the Roses and Community battles included: white hexes on a tan frame, the terrain, each unit's sticker with its type code (MBC, HBC for mounted bows), each Leader's portrait with his name in italic, the place names, the dashed section lines and the armies' ribbons (Mark 30 Dec 2026). The printed maps are no longer carried in the module, so it is about 14 MB smaller.
- Privacy: the full details now match the summary (rolls kept 12 months, checked from the Dice record, no names shown), and the note under the start button just says "This game uses online dice."
- Scenario browser: Group by has a new choice, Tournament (Mark 30 Dec 2026). Each tournament is a heading with its rounds' battles under it in round order. A battle can appear in several tournaments and rounds, and keeps its usual place under the other groupings. Tournaments no longer sit at the top of the Game box grouping.
- A round sets exactly what its tournament presets for your game, each setting locked: your side, online dice, touch move, confirmed rolls, competitive, manual start, hidden hands. Everything else stays your choice. When a tournament presets everything, the note says so.
- A Tournament page… button opens the tournament's main page. The scenario page button opens a round's own page when the tournament gives one, else the battle's page.
- Under the other groupings, a 🏆 line for each tournament you play in or can sign up for opens it under Group by › Tournament, at your current round.
- Core v0.161.0 (setup maps drawn with core SheetMap). Texts in all 11 languages.
```

### Materials in the module

Counted from the built module `CCMedievalUltimate.vmod`. Families are the file-name prefix before the first `_`.

**Images:** 491 files, 41.5 MB

| Family | Files | MB | Examples |
|---|---:|---:|---|
| `fig` | 113 | 2.47 | `fig_byz_cav_hc.png`, `fig_byz_cav_lbc.png`, `fig_byz_cav_lc.png` |
| `card` | 39 | 4.62 | `card_00_back.gif`, `card_ambush.gif`, `card_clashofshields.gif` |
| `lan` | 38 | 0.33 | `lan_art.png`, `lan_art2.png`, `lan_art3.png` |
| `icn` | 27 | 0.05 | `icn-action-battlefield.png`, `icn-action-leadership.png`, `icn_IA_both.png` |
| `york` | 27 | 0.23 | `york_art.png`, `york_art2.png`, `york_art3.png` |
| `crus` | 25 | 0.28 | `crus_banner.png`, `crus_cav_HHKC.png`, `crus_cav_HHKC2.png` |
| `unittype` | 24 | 0.02 | `unittype-A.png`, `unittype-AB.png`, `unittype-E.png` |
| `ia` | 17 | 4.82 | `ia_darken_the_sky.png`, `ia_fightingmarch.png`, `ia_fire_and_close.png` |
| `aid` | 16 | 15.25 | `aid_ia_ayy.jpg`, `aid_ia_byz.jpg`, `aid_ia_crus.jpg` |
| `terrain` | 16 | 0.74 | `terrain-bridge-corner.png`, `terrain-bridge.png`, `terrain-brokenground.png` |
| `byz` | 12 | 0.16 | `byz_cav_hc.png`, `byz_cav_lbc.png`, `byz_cav_lc.png` |
| `hits` | 12 | 0.01 | `hits-0-blocks.png`, `hits-0.png`, `hits-1-blocks.png` |
| `hun` | 12 | 0.16 | `hun_cav_hc.png`, `hun_cav_lbc.png`, `hun_cav_lc.png` |
| `sar` | 11 | 0.17 | `sar_LBC.png`, `sar_cav_hc.png`, `sar_cav_lbc.png` |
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

**Data resources:** `ccmue/i18n (.properties)` 32; `ccmue/scenarios (.json)` 1; `ccmue/scenarios (.tsv)` 2; `ccmue/scenarios (.txt)` 233

**Translations (keys per language):** da 2453, de 2453, en 2453, es 2453, fr 2453, it 2453, ja 2453, ko 2453, nl 2453, pl 2453, scen_da 1439, scen_de 1439, scen_es 1439, scen_fr 1439, scen_it 1439, scen_ja 1439, scen_ko 1439, scen_nl 1439, scen_pl 1439, scen_zh 1439, zh 2453

**Scenario catalogue** (`scenarios/catalogue.tsv`): 124 scenarios; columns: `code`, `collection`, `name`, `date`, `top`, `bottom`, `banners`, `units_top`, `units_bottom`, `todo`, `skipped`, `warnings`

<details><summary>CREDITS.txt</summary>

```
Commands & Colors: Medieval Ultimate Edition (CCM UE) - credits (licence terms: LICENSE.txt)

- Commands & Colors: Medieval and Expansion #1 The Crusades are designed by Richard Borg and published by GMT Games
  (c) GMT Games. GMT's material is used under GMT's own terms for electronic versions of its games (see LICENSE.txt).
- CCM UE: module by Mark Benson (rules engine and interface, after his Commands & Colors: Napoleonics and Ancients
  Ultimate Editions).
- Varrobot, the computer opponent: a rules-based player built for the UE modules (no AI service is used in games).
- The CCMedieval 2.2.0 VASSAL module and its extensions, whose art, scenario set-ups and sounds this module uses,
  and the community scenarios published via commandsandcolors.net, with thanks to their authors.
- Card flip, dice, shuffle, marching and bell sounds from the CCMedieval VASSAL module.
```
</details>
