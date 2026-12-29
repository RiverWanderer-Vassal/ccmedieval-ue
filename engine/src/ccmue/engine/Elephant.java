package ccmue.engine;

import ccue.engine.Side;
import ccue.engine.Msg;
import ccmue.engine.Board.*;
import ccmue.engine.Game.Phase;
import ccmue.engine.Types.*;
import java.util.*;

/** MS04 Al-Qadissiyah: the Sassanid elephant (the scenario's own rules): moves 2; ignores swords; no support or leader
 *  benefit; battles with the defender's dice (one against a lone leader) and rerolls its swords once for more hits and
 *  flags; retreats a hex per flag; rampages (two dice on each adjacent unit, symbols only) before it retreats; a blocked
 *  retreat costs the blocking units a block per flag and the elephant stays. Also the al-Atiq canal (CANAL_FLEE). */
final class Elephant {
  private Elephant() {}

  static boolean is(Piece p) { return p != null && !p.isLeader() && p.kind == Kind.EL; }

  /** The swords an elephant rolled in Close Combat are rolled again once, the new faces added to the roll. */
  static void reroll(Game g, Piece a, Piece d, List<Face> faces) {
    int s = 0; for (Face f : faces) if (f == Face.SWORD) s++;
    if (s == 0) return;
    List<Face> more = g.rollDice(s);
    g.log("log.elephantReroll", Msg.p(a), s, Msg.dice(more));
    faces.addAll(more);
  }

  /** Before an elephant retreats: two dice on every adjacent unit, friend and foe; hits on that unit's symbol only. */
  static void rampage(Game g, Combat.Seq seq, Piece el) {
    if (el.gone || el.hex == null) return;
    g.log("log.rampage", Msg.p(el));
    List<Piece> near = new ArrayList<>();
    for (Hex n : g.board.neighbours(el.hex)) { Piece u = g.unitAt(n); if (u != null && !u.kind.wagon()) near.add(u); }
    for (Piece u : near) {
      if (u.gone || g.phase == Phase.OVER) continue;
      List<Face> f = g.rollDice(2);
      int hits = 0; for (Face x : f) if (x.weight() != null && x.weight() == u.kind.weight) hits++;
      Game.Roll r = g.showRoll(el.side, Msg.of("roll.rampage", Msg.p(el), Msg.p(u)), f, u.id);
      EnumSet<Face> hf = EnumSet.of(Face.of(u.kind.weight)); r.hitsOn(hf); r.result = Msg.of("result.hits", hits, 0);
      g.log("log.rampageRoll", Msg.p(u), Msg.dice(f), hits);
      if (hits == 0) continue;
      Piece led = g.attachedLeader(u);
      int lost = g.removeBlocks(u, hits, null);
      if (g.phase == Phase.OVER) return;
      if (led != null && lost > 0) Combat.leaderCheck(g, seq, led, u.gone);
    }
  }

  /** A blocked elephant: the units in its way each lose a block per flag still to retreat; it stays where it is.
   *  True if units blocked it (otherwise the usual blocked retreat applies). */
  static boolean blocked(Game g, Combat.Seq seq, Piece el, int left) {
    List<Piece> in = new ArrayList<>();
    for (Hex n : g.board.rearNeighbours(el.hex, Walaja.home(el))) { Piece u = g.unitAt(n); if (u != null && !u.kind.wagon()) in.add(u); }
    if (in.isEmpty()) return false;
    g.log("log.elephantBlocked", Msg.p(el), left);
    for (Piece u : in) {
      if (u.gone || g.phase == Phase.OVER) continue;
      Piece led = g.attachedLeader(u);
      int lost = g.removeBlocks(u, left, null);
      if (g.phase == Phase.OVER) return true;
      if (led != null && lost > 0) Combat.leaderCheck(g, seq, led, u.gone);
    }
    return true;
  }

  /** CANAL_FLEE:SIDE: that side's unit whose retreat runs onto a canal hex (zone CANAL) flees the battlefield. */
  static boolean flees(Game g, Piece u) {
    if (u.isLeader() || !g.scenario.option("CANAL_FLEE", u.side)) return false;
    Set<Hex> canal = g.scenario.zones.getOrDefault("CANAL", Collections.emptySet());
    for (Hex n : g.board.rearNeighbours(u.hex, Walaja.home(u))) if (canal.contains(n)) return true;
    return false;
  }
}
