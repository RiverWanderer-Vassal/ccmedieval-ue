// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Msg;

import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.util.*;

/** Battlefield Actions taken outside a battle: Move a Leader (end of turn), Rally on Leader (before orders). */
final class Battlefield {
  private Battlefield() {}

  // ------------------------------------------------------------------ Move a Leader

  static List<Integer> movableLeaders(Game g) {
    List<Integer> l = new ArrayList<>();
    for (Piece p : g.own(g.active)) if (p.isLeader() && !Moves.leaderDestinations(g, p, 5).isEmpty()) l.add(p.id);
    return l;
  }
  /** MOVE|leader|hex in the end-of-turn decision: spend a token, move the leader up to 5 hexes. */
  static boolean moveALeader(Game g, Action a) {
    if (a.type != Action.Type.MOVE) return false;
    Piece l = g.piece(a.intArg(0)); Hex to = Board.parse(a.arg(1));
    if (!l.isLeader() || l.side != g.active || l.gone || !Moves.leaderDestinations(g, l, 5).containsKey(to)) return false;
    if (!g.canBattlefield(g.active, Inspired.Battlefield.MOVE_A_LEADER)) return false;
    g.spend(g.active, Msg.k("bfa.MOVE_A_LEADER"));
    Hex from = l.hex; List<Hex> way = Moves.leaderRoute(g, l, 5, to); if (way != null) g.noteWay(l, way); else g.noteStep(l, from, to); l.hex = to;
    g.log("log.moves", Msg.p(l), from, to);
    Piece u = g.unitAt(to);
    if (u != null) g.log("log.leaderAttaches", Msg.p(l), Msg.p(u));
    if (g.board.terrain(to) == Terrain.MARSH && u == null) Combat.marshCheck(g, l, Msg.of("roll.marsh"));
    return true;
  }

  // ------------------------------------------------------------------ Rally on Leader (Crusaders)

  static List<Piece> rallyLeaders(Game g) {
    List<Piece> out = new ArrayList<>();
    for (Piece l : g.own(g.active)) if (l.isLeader() && !rallyable(g, l).isEmpty()) out.add(l);
    return out;
  }
  static List<Piece> rallyable(Game g, Piece l) {
    List<Piece> out = new ArrayList<>();
    for (Piece u : g.units(g.active)) if (u.blocks < u.startBlocks && (u.hex.equals(l.hex) || g.board.adjacent(u.hex, l.hex))) out.add(u);
    return out;
  }
  /** Two dice: a helmet or a unit's symbol rallies a block in an under-strength unit with or next to the leader. */
  static void rallyOnLeader(Game g, Piece l) {
    g.need(l.isLeader() && l.side == g.active && !l.gone && !rallyable(g, l).isEmpty(), "err.notLegalNow");
    g.need(g.canBattlefield(g.active, Inspired.Battlefield.RALLY_ON_LEADER), "err.noToken");
    g.spend(g.active, Msg.k("bfa.RALLY_ON_LEADER"));
    List<Face> f = g.rollDice(2);
    int[] sym = new int[5];
    for (Face x : f) { if (x.weight() != null) sym[x.weight().ordinal()]++; else if (x == Face.LEADER) sym[Orders.S_LEADER]++; }
    Game.Roll r = g.showRoll(g.active, Msg.of("roll.rallyOnLeader", Msg.p(l)), f, l.id);
    r.result = Msg.of("result.symbols", sym[0], sym[1], sym[2], sym[3], 0);
    g.log("log.rallyOnLeader", Msg.p(l), Msg.dice(f));
    g.push(new Proc(l.id, sym));
  }
  static final class Proc implements Game.Proc {
    final int leader; final int[] sym;
    Proc(int leader, int[] sym) { this.leader = leader; this.sym = sym; }
    @Override public Decision run(Game g) {
      List<Integer> ok = new ArrayList<>();
      for (Piece u : rallyable(g, g.piece(leader))) if (symbol(u) >= 0) ok.add(u.id);
      if (ok.isEmpty()) return null;
      Decision d = g.dec(Decision.Kind.SELECT_PIECE, g.active, "prompt.rally", sym[0], sym[1], sym[2], sym[3]);
      d.pieces.addAll(ok); d.canDecline = true;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type == Action.Type.DECLINE) { g.procs.pop(); return true; }
      if (a.type != Action.Type.SELECT_PIECE) return false;
      Piece u = g.piece(a.intArg(0));
      if (!rallyable(g, g.piece(leader)).contains(u)) return false;
      int s = symbol(u); if (s < 0) return false;
      sym[s]--; u.blocks++;
      g.log("log.rallied", Msg.p(u), u.blocks);
      return true;
    }
    private int symbol(Piece u) { int w = u.kind.weight.ordinal(); return sym[w] > 0 ? w : sym[Orders.S_LEADER] > 0 ? Orders.S_LEADER : -1; }
  }
}
