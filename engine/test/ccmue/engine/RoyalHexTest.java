// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/** King Henry VI's hex (WOTR01, WOTR03; Mark, 30 Dec 2026, "sauce for the goose"): in games from 0.0.119 no other
 *  leader of either side may enter it, alone or with a unit; a unit without a leader may; older games keep the old rule.
 *  Also checks that no set-up puts anything in his hex. Arg: the scenarios folder. Prints ALL OK. */
public final class RoyalHexTest {
  static int bad = 0;
  static void check(boolean ok, String what) { if (!ok) { bad++; System.out.println("FAIL " + what); } }
  public static void main(String[] a) throws Exception {
    String dir = a.length > 0 ? a[0] : "engine/src/ccmue/scenarios";
    for (String code : new String[] { "WOTR01", "WOTR03" }) {
      String src = new String(Files.readAllBytes(Paths.get(dir, code + ".txt")), "UTF-8");
      for (boolean newGame : new boolean[] { true, false }) {
        Game g = new Game(Scenario.parse(src));
        if (newGame) g.start(); else g.apply(new Action(Action.Type.CONCEDE, new String[] { "START", Game.SEEDED }));
        check(g.option(Game.ROYAL_ALONE) == newGame, code + " option in " + (newGame ? "new" : "old") + " games");
        Piece k = null; for (Piece p : g.pieces) if (p.royal) k = p;
        check(k != null, code + " has King Henry"); if (k == null) continue;
        final Piece king = k;
        for (Piece p : g.pieces) if (p != king && !p.gone && king.hex.equals(p.hex)) check(false, code + " set-up puts " + p.name + " in his hex");
        Board.Hex kh = king.hex, near = null;
        for (Board.Hex n : g.board.neighbours(kh)) if (!g.occupied(n) && !g.board.impassable(n)) { near = n; break; }
        for (Side s : Side.values()) {
          Piece leader = null, unit = null;
          for (Piece p : g.pieces) if (!p.gone && p.hex != null && p.side == s && !p.royal) { if (p.isLeader() && leader == null) leader = p; if (!p.isLeader() && unit == null && g.attachedLeader(p) == null) unit = p; }
          Board.Hex lw = leader.hex, uw = unit.hex;
          leader.hex = near; unit.hex = null; Board.Hex un = null;
          for (Board.Hex n : g.board.allHexes()) if (!n.equals(near) && !n.equals(kh) && !g.occupied(n) && !g.board.impassable(n) && g.royalAt(n) == null) { un = n; break; }   // where it stands does not matter to enterable
          String tag = code + " " + s + (newGame ? " new game: " : " old game: ");
          check(Moves.enterable(g, leader, kh) == !newGame, tag + "a lone leader " + (newGame ? "may not" : "may") + " enter his hex");
          unit.hex = un;
          check(Moves.enterable(g, unit, kh), tag + "a unit without a leader may enter his hex");
          leader.hex = un;   // now attached to the unit
          check(g.attachedLeader(unit) == leader, tag + "leader attached");
          check(Moves.enterable(g, unit, kh) == !newGame, tag + "a unit with its leader " + (newGame ? "may not" : "may") + " enter his hex");
          leader.hex = lw; unit.hex = uw;
        }
      }
    }
    System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED");
    if (bad > 0) System.exit(1);
  }
}
