// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.ui.ViewOptions;
import ccmue.ui.ViewOptions.Opt;
import ccue.setup.Profile;
import ccue.setup.QuickSetupGame;
import java.util.function.Supplier;

/**
 * CCM's answers to core's Quick setup (core QuickSetupGame, docs/quick-setup.md; core standards "Play levels are core"),
 * after CCSB's CcsbQuickSetup and CCA's CcaQuickSetup: each level turned into this module's own preferences, and its
 * preferences read back into levels. Module preferences only: never Vassal's global settings or the log pointer flashes.
 * Not in CCM yet (left out of the questions or mapped to the nearest): Key moments
 * sound, the battle close-up (Cinematic plays as Standard), a phase that ends by itself (Full auto is double-click
 * always, which asks before a step that can't be undone; core v0.101.0), the usual opponent (the scenario chooser keeps no opening choice yet).
 */
final class CcmQuickSetup implements QuickSetupGame {
  final Supplier<Profile> stored;
  final boolean computer;
  CcmQuickSetup(Supplier<Profile> stored, boolean computer) { this.stored = stored; this.computer = computer; }

  static boolean on(Opt o) { return ViewOptions.raw(o); }   // the player's own choices, whatever light graphics has off
  static void set(Opt o, boolean v) { if (on(o) != v) ViewOptions.set(o, v); }

  @Override public Profile current() {
    Profile p = stored.get().copy();
    String dc = ViewOptions.doubleClick();
    p.automation = "NONE".equals(dc) ? Profile.Automation.HANDS_ON
        : "ALWAYS".equals(dc) ? Profile.Automation.FULL   // core v0.101.0: Assisted is gone, double-click always reads as Full auto
        : Profile.Automation.STANDARD;
    p.help = !on(Opt.ORDER_HINTS) && !ccue.ui.UnitDetails.any() ? Profile.BoardHelp.CLEAN : !on(Opt.ARROWS) ? Profile.BoardHelp.LIGHT : Profile.BoardHelp.FULL;
    p.show = on(Opt.DICE_ON_BOARD) && on(Opt.MOVE_ANIM) ? (p.show == Profile.Show.CINEMATIC ? Profile.Show.CINEMATIC : Profile.Show.STANDARD)
        : Profile.Show.BRISK;   // core v0.101.0: None is gone, Brisk is the light one
    p.sound = on(Opt.SOUND) ? Profile.Sound.ON : Profile.Sound.OFF;
    ViewOptions.Pieces pc = ViewOptions.pieces();
    p.units = pc == ViewOptions.Pieces.FIGURES ? Profile.Units.FIGURES : pc == ViewOptions.Pieces.LABELS ? Profile.Units.LABELS : Profile.Units.BLOCKS;
    String solo = ViewOptions.soloSystem();   // the scenario chooser's Solo cards
    p.soloMode = "CDG".equals(solo) ? Profile.SoloMode.CDG : "PO3".equals(solo) ? Profile.SoloMode.POWER_OF_THREE : Profile.SoloMode.NORMAL;
    if (p.style == Profile.Style.TABLE && (p.automation != Profile.Automation.HANDS_ON || on(Opt.DICE_PREVIEW))) p.style = Profile.Style.ADMIN;
    return p;
  }

  @Override public void apply(Profile p) {
    boolean table = p.style == Profile.Style.TABLE;   // the board game's pace: hands on, the sums the player's; rules always checked
    if (table) p.automation = Profile.Automation.HANDS_ON;
    boolean hands = p.automation == Profile.Automation.HANDS_ON, assisted = p.automation == Profile.Automation.FULL;
    ViewOptions.setDoubleClick(hands ? "NONE" : assisted ? "ALWAYS" : "UNDOABLE", true);
    boolean full = p.help == Profile.BoardHelp.FULL, clean = p.help == Profile.BoardHelp.CLEAN;
    set(Opt.ORDER_HINTS, !clean);
    set(Opt.DICE_PREVIEW, !clean && !table);
    set(Opt.CLICK_TO_ROLL, hands && !table);   // Click to Roll at Hands on (core v0.82.0); at the board game's pace the player does the sums
    set(Opt.ARROWS, full);
    if (clean) ViewOptions.setUnitDetails(ccue.ui.UnitDetails.Mode.OFF);   // Unit details (core v0.208.0) in place of the hover tick
    else if (!ccue.ui.UnitDetails.any()) ViewOptions.setUnitDetails(ccue.ui.UnitDetails.Mode.SHIFT);
    Profile.Show s = p.show;
    // core v0.101.0: Brisk is light on any computer: dice in the tray, no combat animation, each unit placed straight on
    // its new hex; the results window stays
    boolean shown = s == Profile.Show.CINEMATIC || s == Profile.Show.STANDARD;
    set(Opt.DICE_ON_BOARD, shown);
    set(Opt.MOVE_ANIM, shown);
    set(Opt.ANIMATION, shown);
    set(Opt.COMBAT_WINDOW, true);
    set(Opt.SOUND, p.sound != Profile.Sound.OFF);
    ViewOptions.setSoloSystem(p.soloMode == Profile.SoloMode.CDG ? "CDG" : p.soloMode == Profile.SoloMode.POWER_OF_THREE ? "PO3" : "OPEN", true);
    // units: the classic module's labels, figures, or blocks (a block look already chosen is kept)
    if (p.units == Profile.Units.LABELS) ViewOptions.setPieces(ViewOptions.Pieces.LABELS, true);
    else if (p.units == Profile.Units.FIGURES && offers(Profile.Units.FIGURES)) ViewOptions.setPieces(ViewOptions.Pieces.FIGURES, true);
    else if (p.units == Profile.Units.BLOCKS) { ViewOptions.Pieces pc = ViewOptions.pieces(); if (pc == ViewOptions.Pieces.LABELS || pc == ViewOptions.Pieces.FIGURES) ViewOptions.setPieces(ViewOptions.Pieces.BLOCK_NUMBER, true); }
    // the look chosen ("Like the classic Vassal module"): the Classic Vassal look (the classic module's toolbar and a short
    // settings list), as Samurai Battles and Ancients; a change of look moves it, Custom leaves it as it is
    if (!ccmue.ui.Edition.GUEST && CCMUEModule.getInstance() != null && p.look != Profile.Look.CUSTOM) {
      Profile was = null; try { was = stored.get(); } catch (RuntimeException e) { was = null; }
      Profile.Look wasLook = was == null ? null : was.lookOf(ccue.ui.GraphicsPower.light(), this::offers);
      if (p.look != wasLook) CCMUEModule.getInstance().lookFromQuickSetup(p.look == Profile.Look.V4);
    }
  }
  /** "Like the classic module" preselected when the classic module is on this computer and the Quick setup has never been
   *  answered here (as Samurai Battles, Ancients and Napoleonics; Mark, 19 Dec 2026: "keep the recommendation on UE"). */
  @Override public boolean prefersV4Look() {
    CCMUEModule m = CCMUEModule.getInstance();
    return !ccmue.ui.Edition.GUEST && m != null && (CCMUEModule.quickSetup == null || !CCMUEModule.quickSetup.answered()) && CCMUEModule.EARLIER.found(1500);
  }

  /** Blocks, the classic module's labels, and figures (Pieces › Figures; not in the Guest Module). */
  @Override public boolean offers(Profile.Units u) { return u != Profile.Units.FIGURES || !ccmue.ui.Edition.GUEST; }
  /** "Like the classic Vassal module" on How would you like to play? (as Ancients' "Like the v4 module"): the board game's
   *  pace, a clean board, dice in the tray, the classic labels. */
  @Override public String earlierModule(Profile.Earlier e) { return e == Profile.Earlier.RULES_FREE ? ccmue.ui.I18n.t("setup.look.classicModule") : null; }
  /** The solo card systems (CDG Solo System, Power of Three) as well as open hands. */
  @Override public boolean offers(Profile.SoloMode m) { return true; }
  @Override public boolean offersOpponent() { return false; }
  @Override public boolean offersComputer() { return computer; }
  /** GMT's boxes (as CCN UE): the Base Game and Expansion #1, asked in the Quick setup; the Guest asks nothing. */
  @Override public java.util.List<String> boxes() { return ccmue.ui.Edition.GUEST ? java.util.Collections.emptyList() : ccmue.ui.GmtBoxes.names(); }
  /** Medieval has no lessons yet (core v0.167.0): Quick setup speaks of Start here's first battle instead. */
  @Override public boolean hasLessons() { return false; }
}
