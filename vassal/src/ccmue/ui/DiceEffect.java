// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Msg;
import ccmue.engine.*;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * Which dice of a roll took effect, for the rings round them (core standard "Ring only the dice that took effect",
 * core {@link ccue.engine.DiceEffect}; as CCN UE): no hit beyond the target's last block, no flags on a unit the hits
 * eliminated, flags unringed once ignored. Display only: worked out from the game's own record (the roll and the battle
 * log after it), never from the rules.
 */
final class DiceEffect {
  private DiceEffect() {}

  /** {hit dice, flag dice} of roll i that took effect. */
  static int[] of(Game g, int i) {
    Game.Roll r = g.rolls.get(i);
    if (r.hitFaces == null || r.hitFaces.isEmpty()) return new int[] { 0, 0 };   // not a roll for hits
    int hitDice = 0, flagDice = 0;
    for (Face f : r.faces) { if (r.hitFaces.contains(f)) hitDice++; else if (f == Face.FLAG) flagDice++; }
    Piece t = null; try { t = r.targetId > 0 ? g.piece(r.targetId) : null; } catch (RuntimeException e) { t = null; }
    if (t == null) return new int[] { hitDice, 0 };
    if (t.isLeader()) { String k = r.result == null ? "" : r.result.key; return new int[] { "result.leaderHit".equals(k) ? hitDice : 0, 0 }; }
    int hits = hitDice, flags = flagDice;
    if (r.result != null && "result.hits".equals(r.result.key) && r.result.args.length > 1) {   // as the rules counted them (shields, ferocity...)
      if (r.result.args[0] instanceof Integer) hits = Math.min(hits, (Integer) r.result.args[0]);
      if (r.result.args[1] instanceof Integer) flags = Math.min(flags, (Integer) r.result.args[1]);
    }
    int[] w = ccue.engine.DiceEffect.window(g.logMsgs(), g.rolls.size(), i, j -> { Game.Roll x = g.rolls.get(j); return m -> ccue.engine.DiceEffect.rollLine(m, x.faces, -1); }, 80);
    List<Msg> log = g.logMsgs();
    int lost = -1; boolean wiped = false; int ignored = 0;
    if (w != null) {
      int was = -1;
      for (int k = w[0] + 1; k < w[1]; k++) {
        Msg m = log.get(k);
        if (m.args.length < 1 || ccue.engine.DiceEffect.pid(m.args[0]) != t.id) continue;
        if (lost < 0 && hits > 0 && m.key.equals("log.loses") && m.args.length > 2 && m.args[1] instanceof Integer) lost = (Integer) m.args[1];
        if (lost < 0 && hits > 0 && m.key.equals("log.eliminated")) { wiped = true; lost = hits; }   // its last blocks: every hit up to them counted
        if ((m.key.equals("log.ignoresFlags") || m.key.equals("log.autoIgnore")) && m.args.length > 1 && m.args[1] instanceof Integer) ignored += (Integer) m.args[1];
      }
    }
    return ccue.engine.DiceEffect.settle(hits, flags, lost, wiped, ignored, w != null, t.gone, t.blocks);
  }
}
