Commands & Colors: Medieval - Ultimate Edition for Vassal (CCM UE), the rules-enforced Vassal module. This file is a source for the "using the module" notebook: questions about the module itself (menus, buttons, options, online play, the computer player, films and reports). Questions about the game's rules belong to the rules notebook.

# Commands & Colors: Medieval - UE 0.0.75: module description and reuse guide

Generated from the source at packaging (29 Dec 2026, cc-ue-core v0.148.0 (b6bfea8)). It travels with the release: `CCMedievalUltimate.vmod`, its Guest/public builds, the version stub and the private source bundle. Part 1 says what the module is; Part 2 says how to reuse what it is made of.

## Part 1. The module

- **Name:** Commands & Colors: Medieval - UE (in the Vassal library; outside Vassal, "Commands & Colors: Medieval - UE for Vassal")
- **Version:** 0.0.75; **library description:** Ultimate Edition - taking Medieval fun to another level!
- **Vassal:** written for 3.8.0 and later; package `ccmue` (game) on `ccue` (shared core, cc-ue-core v0.148.0 (b6bfea8))

"Ultimate Edition - taking Medieval fun to another level!" A fully rules-enforced Commands & Colors: Medieval module
for VASSAL 3.8, on the shared UE rules engine (the CCN UE / CCA UE architecture; this repository was forked from
CCA UE, whose early history it keeps).

### Editions built from this source
- `tools/package.sh [version]`: (commit first: the bundle holds the committed history)
- `tools/package.sh [version] --guest`: the Guest Module (as CCA, CCN and CCSB UE; Mark, 3 Dec 2026), build/CCMedievalUltimate-Guest.vmod: the same code, name and version WITHOUT the set-up code (ccmue/vassal/Setup), the computer player and the scenario library; it joins games and opens the games it is sent (they carry their scenario's text).

### What is new in 0.0.75

```
0.0.75 (29 Dec 2026) - Start here, Find an opponent, flares
- Start here on the Start Screen (framed in gold): three steps to your first battle against VarRobot. Open the rules,
  look at the Player Aids, then a small battle from the base game with a side drawn at random and a hint window for
  each step of your turn. It goes once you have finished a battle against the computer, or when you say so.
- Tools > Find an opponent...: the battle on the board goes up in a room of its own on the Vassal server, and the first
  player to come in plays you. Stop looking at any time.
- Flares: Alt (Option on a Mac) + click on a hex shows red rings there for a few seconds, with your name, on every
  player's board. Never logged.
- About lists the module's languages, each by its own name; a click says how to switch.
- Hovers: plain open ground no longer says "Open ground", and an empty open hex shows no hover at all.
- In all 11 languages. Shared core v0.148.0.
```

### Materials in the module

Counted from `art/` (no built module found). Families are the file-name prefix before the first `_`.

**Data resources:** `ccmue/i18n (.properties)` 22

**Translations (keys per language):** da 1974, de 1974, en 1959, es 1974, fr 1974, it 1974, ja 1974, ko 1974, nl 1974, pl 1974, zh 1974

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
