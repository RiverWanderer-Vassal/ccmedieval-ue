package ccmue.engine;

import ccue.engine.Side;
import ccue.engine.Msg;
import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.util.*;

/** MS02 Walaja: impassable hills behind both baselines, the Arab cavalry waiting in them and arriving on the Sassanid
 *  baseline on the Arabs' third turn, retreating toward it; Fall Back (a sword taken as a flag). */
final class Walaja {
  private Walaja() {}

  /** HILL_WAIT: a piece standing in the impassable hills is not in play until it moves out: it may not battle or be battled,
   *  and is no enemy next door. */
  static boolean waiting(Game g, Piece p) {
    return p != null && p.hex != null && g.board.impassable(p.hex) && g.scenario.option("HILL_WAIT");
  }

  /** The side a piece retreats and evades toward (normally its own; arrivals placed with "reverse" toward the enemy's). */
  static Side home(Piece p) { return p.reversed ? p.side.other() : p.side; }

  /** FALL_BACK:SIDE: that side's unit may take one sword as a flag when attacked in Close Combat or Battle Back. */
  static boolean fallBack(Game g, Combat.Strike s, Piece d) {
    return !d.isLeader() && s.close() && !s.symbolsOnly() && g.scenario.option("FALL_BACK", d.side);
  }

  /** Reserves placed by their side at the start of its turn N ("reserve: GROUP SIDE turn=N enter=..."). */
  static boolean arrivalDue(Game g) {
    for (Scenario.Reserve r : g.scenario.reserves)
      if (r.turn > 0 && r.side == g.active && g.sideTurns(r.side) == r.turn - 1 && !g.scored.contains("arrive:" + r.group)) return true;
    return false;
  }

  static final class Arrive implements Game.Proc {
    Scenario.Reserve r; int unit;
    @Override public Decision run(Game g) {
      if (r == null) for (Scenario.Reserve x : g.scenario.reserves)
        if (x.turn > 0 && x.side == g.active && g.sideTurns(x.side) == x.turn - 1 && g.scored.add("arrive:" + x.group)) { r = x; break; }
      if (r == null) { g.procs.pop(); return null; }
      Piece p = next(g);
      if (p == null) { g.procs.pop(); return null; }
      List<Hex> hs = hexes(g, p);
      if (hs.isEmpty()) { g.procs.pop(); return null; }
      unit = p.id;
      Decision d = g.dec(Decision.Kind.ADVANCE, p.side, "prompt.arrivePlace", Msg.p(p));
      d.hexes.addAll(hs); d.subject = p.id;
      return d;
    }
    Piece next(Game g) {
      Piece lead = null;
      for (Piece p : g.pieces) if (!p.gone && p.hex == null && r.group.equals(p.reserve)) { if (!p.isLeader()) return p; if (lead == null) lead = p; }
      return lead;
    }
    List<Hex> hexes(Game g, Piece p) {
      List<Hex> out = new ArrayList<>();
      for (Hex h : r.enter) {
        if (p.isLeader()) { Piece u = g.unitAt(h); if (g.leaderAt(h) == null && (u == null || u.side == p.side)) out.add(h); }
        else if (g.unitAt(h) == null && (g.leaderAt(h) == null || g.leaderAt(h).side == p.side)) out.add(h);
      }
      return out;
    }
    @Override public boolean accept(Game g, Action a) {
      Piece p = g.piece(unit);
      if (p == null || p.hex != null) return false;
      List<Hex> hs = hexes(g, p);
      Hex to = a.type == Action.Type.DECLINE ? hs.get(0) : a.type == Action.Type.ADVANCE ? Board.parse(a.arg(0)) : null;
      if (to == null || !hs.contains(to)) return false;
      p.hex = to; p.reserve = null; p.reversed = r.reverse;
      g.log("log.reinforces", Msg.p(p), to);
      return true;
    }
  }
}
