Commands & Colors: Medieval - Ultimate Edition for Vassal (CCM UE), the rules-enforced Vassal module. This file is a source for the "using the module" notebook: questions about the module itself (menus, buttons, options, online play, the computer player, films and reports). Questions about the game's rules belong to the rules notebook.

# Commands & Colors: Medieval - UE 0.0.119: module description and reuse guide

Generated from the source at packaging (30 Dec 2026, cc-ue-core v0.166.0 (2ac42e1)). It travels with the release: `CCMedievalUltimate.vmod`, its Guest/public builds, the version stub and the private source bundle. Part 1 says what the module is; Part 2 says how to reuse what it is made of.

## Part 1. The module

- **Name:** Commands & Colors: Medieval - UE (in the Vassal library; outside Vassal, "Commands & Colors: Medieval - UE for Vassal")
- **Version:** 0.0.119; **library description:** Ultimate Edition - taking Medieval fun to another level!
- **Vassal:** written for 3.8.0 and later; package `ccmue` (game) on `ccue` (shared core, cc-ue-core v0.166.0 (2ac42e1))

"Ultimate Edition - taking Medieval fun to another level!" A fully rules-enforced Commands & Colors: Medieval module
for VASSAL 3.8, on the shared UE rules engine (the CCN UE / CCA UE architecture; this repository was forked from
CCA UE, whose early history it keeps).

### Editions built from this source
- `tools/package.sh [version]`: (commit first: the bundle holds the committed history)
- `tools/package.sh [version] --guest`: the Guest Module (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026), build/CCMedievalUltimate-Guest.vmod: the same code, name and version WITHOUT the set-up code (ccmue/vassal/Setup), the computer player and the scenario library; it joins games and opens the games it is sent (they carry their scenario's text).

### What is new in 0.0.119

```
0.0.119 (30 Dec 2026) - A smoother first battle; solo with CDG Solo and Power of Three
- Start Screen and scenario browser: no toolbar, Vassal buttons or chat until the battle is on the board, as in Napoleonics.
- Start here: the three starter battles are now Decimum (Phase 2), Decimum (Final Phase) and Melebasa, all close to even on commandsandcolors.net's results. Callinicum (Phase 2) was 85% to 15%.
- Start here: the hint window sits over the corner of the battle log, not over the cards in play.
- Quick setup no longer promises a lesson (Medieval has none yet): it says Start here gives the rule book, the Player Aids and a small battle with hints.
- The title line reads "Ultimate Edition for Vassal · v…".
- Tools: Play online… and Resync are gone (the browser's Join an open game… and Tools › Find an opponent… cover playing online); Claim the game is greyed, not hidden, when it doesn't apply.
- Game logs name Varrobot's side "Varrobot", not "Open".
- Wars of the Roses: King Henry VI's Royalty marker is half the size it was, about a Napoleonics square marker, and lies wholly inside his hex (lower left), in every piece view, flat or tilted, alone or with a unit; Queen Margaret's too (Mark 30 Dec 2026).
- King Henry's hex: as he counts as a normal leader, no other leader of either side may enter it, alone or with a unit; a unit without a leader may (Mark 30 Dec 2026, "sauce for the goose"). New games only: games already under way and old logs play as before. The battles' rules say so as the module's reading.
- Scenario browser: the number beside each battle is its year (1455 for "22 May 1455"), not the day of the month; ranges, "c." and BC dates read right, and the six Gothic War battles that had no date now have one. Codes such as WOTR12 show whole.
- Quick setup: three texts no longer stop at "Change any of it later in": they end "…in Settings, or run this again from the Start Screen." A build check now refuses any text cut off with a trailing space.
- Core's register of standards is checked at every build: 15 still to catch up, listed in standards-owed.txt (the pre-game bar and the title line now pass).
- GMT view: a Leader's name finds a clear place before it covers a unit's code, and a name shared by a row of hexes (Exit) is printed once.
- Tournaments stay under Group by › 🏆 Tournament, never mixed into the other groupings; each is a heading you can open and close, and the grouping opens at your current round.
- On another computer, your commandsandcolors.net name for a tournament is found again by itself from your sign-up post (it holds your code), and the module checks by itself when you open the tournament, sign in or enter a name: Check again is only for a post made since.
- Core v0.166.0: the tournament part (who you are, sign-up checks, the bar above the preview) now comes from core, unchanged for players. Texts in all 11 languages.
- Playing both sides yourself, the scenario chooser now offers three ways to handle the two hands (Solo, against a person): Open hands as before; GMT's CDG Solo System with the Commands & Colors: Medieval playsheet (Pack 2, Ken Kuhn); and Richard Borg's Power of Three.
- CDG Solo System: each side's cards lie in slots A to E under its army, A and B face up, with second cards in slots by the Command difference. The Fate Die is rolled at the start of every turn and only the cards it allows can be played (the lowest order count where the die says so). A face-down card can be turned up in the slots it names, the played slot is refilled face down, and when all five are face up and none can be played, the top card of the deck is played instead. !! lets the other side use one Inspired Action token that turn; otherwise it uses none in your turns. Ambush and First Strike can be played out of turn only if face up. Losing cards lowers the Max Hand Size. The playsheet's notes for Decimum and Solachon are followed (Solachon's Cards Remaining table included).
- Power of Three: each side holds three cards it has not seen until its own turn; play one, keep one, the rest are discarded and two are drawn (three after a Scout). There is no published Power of Three for Medieval: this follows the Napoleonics rules and is unofficial.
- Help › Rules links the CDG Solo System rules, the Pack 2 playsheet and the Power of Three rules on GMT's site.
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

**Translations (keys per language):** da 2487, de 2487, en 2487, es 2487, fr 2487, it 2487, ja 2487, ko 2487, nl 2487, pl 2487, scen_da 1447, scen_de 1447, scen_es 1447, scen_fr 1447, scen_it 1447, scen_ja 1447, scen_ko 1447, scen_nl 1447, scen_pl 1447, scen_zh 1447, zh 2487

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
