// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.Board.Hex;
import ccmue.engine.Decision;
import ccmue.engine.Game;
import ccmue.engine.Piece;
import ccue.engine.RulesNote;

/**
 * CCM's reasons for core's rules notes (standards "Rules notes", as CCA): why the rules refuse a picked unit the hex the
 * player points at or clicks, as "Rules note: &lt;the rule&gt;". Moves: Moves.whyNot; battles: Combat.whyNoAttack. Null
 * where the rules allow it or give no reason (the plain refusal stays). Quick enough for the hover.
 */
final class RuleNotes implements RulesNote.Source<Game, Piece, Hex> {
  static final RuleNotes SOURCE = new RuleNotes();
  private RuleNotes() {}

  @Override public String why(Game g, Piece p, RulesNote.Kind kind, Hex h) {
    if (g == null || p == null || h == null || h.equals(p.hex)) return null;
    Decision d = g.decision(); if (d == null) return null;
    switch (kind) {
      case MOVE: return d.kind == Decision.Kind.MOVE ? rule(g.whyNot(p, h)) : null;
      case ATTACK: return d.kind == Decision.Kind.COMBAT ? rule(g.whyNoAttack(p, h)) : null;
      default: return null;
    }
  }
  /** "rule.far:2" in the player's words, or null. */
  static String rule(String code) {
    if (code == null) return null;
    int i = code.indexOf(':');
    if (i < 0) return I18n.t(code);
    try { return I18n.t(code.substring(0, i), Integer.parseInt(code.substring(i + 1))); } catch (NumberFormatException e) { return I18n.t(code.substring(0, i), code.substring(i + 1)); }
  }
  /** The kind of step a point on the board means for the picked piece now. */
  static RulesNote.Kind kindNow(Game g) {
    Decision d = g == null ? null : g.decision(); if (d == null) return RulesNote.Kind.OTHER;
    switch (d.kind) { case MOVE: return RulesNote.Kind.MOVE; case COMBAT: return RulesNote.Kind.ATTACK; default: return RulesNote.Kind.OTHER; }
  }
}
