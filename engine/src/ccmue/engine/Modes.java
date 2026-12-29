// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccmue.engine.Inspired.Leadership;
import ccmue.engine.Types.*;

/**
 * How an ordered unit acts this turn: under the tactic card played, or under the Inspired Leadership Action a Leadership
 * card took (Expansion #1 clarifies that an action applies only to the units it suits: Mounted Charge to the mounted
 * units, Foot Onslaught to the foot, Darken the Sky / Fire and Close / Move Fire Move to the ranged weapon units; the
 * others move and battle normally).
 */
final class Modes {
  private Modes() {}

  enum Mode { NONE, CHARGE, ONSLAUGHT, FIRE_CLOSE, DARKEN, MFM, REDEPLOY, LINE, DOUBLE, CLASH, HIT_RUN, BERSERK, DIVINE }

  static Mode mode(Game g, Piece p) {
    if (g.effective == null || g.oneUnitChoice || p.side != g.active) return Mode.NONE;
    if (g.effective.group == Card.Group.LEADERSHIP) {
      Leadership a = g.ila;
      if (a == null || !(p.ilaUnit || p.ordered || p.detached)) return Mode.NONE;
      boolean unit = !p.isLeader();
      switch (a) {
        case MOUNTED_CHARGE: return unit && p.kind.mounted() ? Mode.CHARGE : Mode.NONE;
        case FOOT_ONSLAUGHT: return unit && p.kind.foot ? Mode.ONSLAUGHT : Mode.NONE;
        case FIRE_AND_CLOSE: return unit && p.missile() ? Mode.FIRE_CLOSE : Mode.NONE;
        case DARKEN_THE_SKY: return unit && p.missile() ? Mode.DARKEN : Mode.NONE;
        case MOVE_FIRE_MOVE: return unit && (g.sheet(p.side).mfmRanged ? p.missile() : p.kind.light()) ? Mode.MFM : Mode.NONE;
        case REDEPLOY: return Mode.REDEPLOY;
        case FIGHTING_MARCH: case LINE_COMMAND: return Mode.LINE;
        case HIT_AND_RUN: return unit && p.kind.mounted() ? Mode.HIT_RUN : Mode.NONE;
        case BERSERK: return Mode.BERSERK;
        case DIVINE_LIGHT: return Mode.DIVINE;
        default: return Mode.NONE;
      }
    }
    switch (g.effective) {
      case MOUNTED_CHARGE: return boarsSnout(g) ? (p.kind != null && p.kind.foot ? Mode.ONSLAUGHT : Mode.NONE) : Mode.CHARGE;   // Norse invasions: moves as an onslaught
      case FOOT_ONSLAUGHT: return Mode.ONSLAUGHT;
      case FIRE_AND_CLOSE: return Mode.FIRE_CLOSE;
      case DARKEN_THE_SKY: return Mode.DARKEN;
      case MOVE_FIRE_MOVE: return Mode.MFM;
      case LINE_COMMAND: return Mode.LINE;
      case DOUBLE_TIME: return Mode.DOUBLE;
      case CLASH_OF_SHIELDS: return Mode.CLASH;
      default: return Mode.NONE;
    }
  }

  /**
   * Norse invasions of England (BOARS_SNOUT): the Mounted Charge card reads "Boar's Snout: select one foot unit and up to
   * two adjacent foot units. Each unit can move one extra hex and battle. When battling, add 1 die to each supported unit.
   * Ordered units may not engage in Ranged Combat."
   */
  static boolean boarsSnout(Game g) { return g.effective == Card.MOUNTED_CHARGE && !g.oneUnitChoice && g.scenario.option("BOARS_SNOUT"); }
  /** Units in this mode may not fire. */
  static boolean noRanged(Mode m) {
    return m == Mode.CHARGE || m == Mode.ONSLAUGHT || m == Mode.DOUBLE || m == Mode.CLASH || m == Mode.REDEPLOY || m == Mode.HIT_RUN;
  }
  /** Units in this mode may not Close Combat (Fire and Close: only the unit it fired on). */
  static boolean noClose(Mode m) { return m == Mode.MFM || m == Mode.DARKEN || m == Mode.REDEPLOY; }
  /** Units in this mode do not move in the ordinary movement phase (Fire and Close moves to close after firing). */
  static boolean noMove(Mode m) { return m == Mode.DARKEN || m == Mode.CLASH; }
  /** A second move after combat. */
  static boolean secondMove(Mode m) { return m == Mode.MFM || m == Mode.HIT_RUN; }
  /** Extra dice in the unit's initial Close Combat this turn. */
  static int initialCloseBonus(Game g, Piece p, Mode m) {
    switch (m) {
      case CHARGE: {
        if (p.kind == Kind.LBC) return 0;   // light bow cavalry: no extra die
        boolean card = g.effective == Card.MOUNTED_CHARGE;
        if (p.kind.superHeavy() && (card || g.sheet(p.side).superHeavyCharge2)) return 2;
        return 1;
      }
      case ONSLAUGHT: if (boarsSnout(g)) return Combat.supported(g, p) ? 1 : 0; return 1;   // Boar's Snout: +1 die only to a supported unit
      case CLASH: return 1;
      default: return 0;
    }
  }
  /** Extra dice in every ranged attack this turn. */
  static int rangedBonus(Game g, Piece p, Mode m) {
    if (m == Mode.FIRE_CLOSE) return 1;
    if (g.effective != null && g.effective.group == Card.Group.LEADERSHIP && (m == Mode.DARKEN || (m == Mode.MFM && g.sheet(p.side).mfmRanged))) return 1;
    return 0;
  }
}
