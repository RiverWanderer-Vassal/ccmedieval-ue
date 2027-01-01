Commands & Colors: Medieval - Ultimate Edition for Vassal (CCM UE), the rules-enforced Vassal module. This file is a source for the "using the module" notebook: questions about the module itself (menus, buttons, options, online play, the computer player, films and reports). Questions about the game's rules belong to the rules notebook.

# Commands & Colors: Medieval - Ultimate Edition for Vassal 0.0.168: module description and reuse guide

Generated from the source at packaging (1 Jan 2027, cc-ue-core v0.243.1 (ad8672a)). It travels with the release: `CCMedievalUltimate.vmod`, its Guest/public builds, the version stub and the private source bundle. Part 1 says what the module is; Part 2 says how to reuse what it is made of.

## Part 1. The module

- **Name:** Commands & Colors: Medieval - Ultimate Edition for Vassal (in the Vassal library; outside Vassal, "Commands & Colors: Medieval - Ultimate Edition for Vassal for Vassal")
- **Version:** 0.0.168; **library description:** Taking Medieval fun to another level!
- **Vassal:** written for 3.8.0 and later; package `ccmue` (game) on `ccue` (shared core, cc-ue-core v0.243.1 (ad8672a))

"Taking Medieval fun to another level!" A fully rules-enforced Commands & Colors: Medieval module
for VASSAL 3.8, on the shared UE rules engine (the CCN UE / CCA UE architecture; this repository was forked from
CCA UE, whose early history it keeps).

### Editions built from this source
- `tools/package.sh [version]`: (commit first: the bundle holds the committed history)
- `tools/package.sh [version] --guest`: the Guest Module (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026), build/CCMedievalUltimate-Guest.vmod: the same code, name and version WITHOUT the set-up code (ccmue/vassal/Setup), the computer player and the scenario library; it joins games and opens the games it is sent (they carry their scenario's text).

### What is new in 0.0.168

```
0.0.168 (1 Jan 2027) - One block as approved, Blocks view marker fix, Catch-up, hand window, taking back a card play (core v0.243.1)
(0.0.167 was never released: its changes are listed here too.)
- One block: each unit, its Leader and a banner marker stand where the shared C&C layout puts them for that hex, on the flat board and on the tilted board, the same in every C&C game. Markers there have the same bevelled edge as on the flat board.
- Blocks view: the blocks of a unit and its Leader are placed as in the other C&C games. When a banner marker shares the hex, the unit and its Leader move aside so that most of the marker shows; with a mounted unit of 3 or 4 blocks and a Leader, the marker goes below and to the right. Everything stays inside the hex.
- Markers on the flat board have a bevelled edge in place of a shadow.
- Fixed: in the Blocks view a Leader's block was drawn at the One block size.
- Games by email: they now use the same shared code as the other C&C games. Nothing changes in how you play them, and armies keep the names the scenario gives them.
- One block: every unit and Leader is bigger, at the same sizes as Napoleonics (85% of the Labels sizes), with its block thickness in proportion, so the pieces make fuller use of the hex. Each block's bottom edge sits on the board and there are no shadows.
- The tilted board can now be used with One block (both kinds). Labels always stay on the flat board: the tilt choice is greyed there, and says why.
- Labels: the Leader's label no longer has a shadow (no shadows on the flat board).
- The hand window: closing it only closes it; the hand no longer docks back into the battlefield. Click the card count on your army's bar to open it again, or press Escape, which opens and closes it. It also opens again by itself when a prompt needs a card from your hand. Escape no longer opens the Player Aids.
- Back right after playing a Command card puts the card back in your hand (Touch move off), also with hidden hands: the card goes back and is hidden again. A play that rolled dice or drew a card stays.
- Hidden hands: Back can no longer take back a step that dealt you cards (such as a Scout's draw).
- Catch-up (new games only): if a player forgot something on their last turn, More… › "Catch-up: <army> completes its last turn" lets them order, move and battle with what their last card still allowed, until the other side plays its Command card. No unit is ordered, moves or battles twice, nothing is drawn again and no token is gained again. Cards whose orders come from dice, are automatic or go with a Leader (Cry Havoc, Rally, Clash of Shields, Leaders, the Leadership cards), and a turn that took an Inspired Leadership Action, give no further orders: only units already ordered may still act. Online the other player agrees first, as with any override. Not in solo play.
- Fixed (Beamfloet): Hastein's family is captured when a unit moves in with a Leader attached (it was left in the hex with the Leader).
```

### Materials in the module

Counted from the built module `CCMedievalUltimate.vmod`. Families are the file-name prefix before the first `_`.

**Images:** 503 files, 41.5 MB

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
| `cl` | 12 | 0.02 | `cl_icn_camera_black.png`, `cl_icn_card.png`, `cl_icn_clipboard_invoice.png` |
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

**Translations (keys per language):** da 2742, de 2742, en 2713, es 2742, fr 2742, it 2742, ja 2742, ko 2742, nl 2742, pl 2742, scen_da 1447, scen_de 1447, scen_es 1447, scen_fr 1447, scen_it 1447, scen_ja 1447, scen_ko 1447, scen_nl 1447, scen_pl 1447, scen_zh 1447, zh 2742

**Scenario catalogue** (`scenarios/catalogue.tsv`): 124 scenarios; columns: `code`, `collection`, `name`, `date`, `top`, `bottom`, `banners`, `units_top`, `units_bottom`, `todo`, `skipped`, `warnings`

<details><summary>CREDITS.txt</summary>

```
Commands & Colors: Medieval - Ultimate Edition for Vassal (CCM UE) - credits (licence terms: LICENSE.txt)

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
