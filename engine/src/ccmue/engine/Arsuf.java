package ccmue.engine;

import ccue.engine.Side;
import ccue.engine.Msg;
import ccmue.engine.Board.*;
import ccmue.engine.Game.Phase;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * JB01 Arsuf, 1191 (commandsandcolors.net, Joe Bisio): Richard's marching battleplan, the rivalries of the military
 * orders, the ruins of Arsuf, the baggage trains that may form a fortified camp, leaders who cancel a hit, and Crusader
 * leaders who flee to the fleet. Game-only rules, each switched on by its own scenario option.
 */
final class Arsuf {
  private Arsuf() {}

  // =============================================================== the marching battleplan (MARCH:SIDE)

  static boolean marching(Game g, Side s) { return g.scenario.option("MARCH", s) && !g.scored.contains("released:" + s); }
  /** Move limits while marching: foot and baggage 1 hex, mounted 2, a leader on his own 3. */
  static int marchCap(Game g, Piece p, int a) {
    if (!marching(g, p.side)) return a;
    if (p.isLeader()) return Math.min(a, 3);
    return Math.min(a, p.kind.foot || p.kind.wagon() ? 1 : 2);
  }
  /** From the side's 5th turn, a Leadership card and 2 tokens release the army. */
  static boolean canRelease(Game g) {
    return marching(g, g.active) && g.phase == Phase.ORDER && g.effective != null && g.effective.group == Card.Group.LEADERSHIP
        && g.sideTurns(g.active) >= 4 && g.tokens(g.active) >= 2;
  }
  static void release(Game g) {
    g.need(canRelease(g), "err.notLegalNow");
    g.tokens.put(g.active, g.tokens(g.active) - 2);   // two tokens with the Leadership card (outside the one-a-turn limit)
    g.log("log.spendsTokens2", g.active, Msg.k("bfa.RELEASE"), g.tokens(g.active));
    g.scored.add("released:" + g.active);
    g.log("log.released", g.active);
  }

  // =============================================================== rivalries

  static boolean order(Piece u) { return u != null && !u.isLeader() && (hospitaller(u.kind) || templar(u.kind)); }
  static boolean hospitaller(Kind k) { return k == Kind.HHKC || k == Kind.HK; }
  static boolean templar(Kind k) { return k == Kind.THKC || k == Kind.TK; }
  /** The leader may not stack with a Hospitaller or Templar unit: NO_ORDERS_<mark> always, NO_ORDERS_MARCH_<mark> while marching. */
  static boolean shunsOrders(Game g, Piece l) {
    if (l == null || !l.isLeader() || l.mark == null) return false;
    return g.scenario.option("NO_ORDERS_" + l.mark) || (g.scenario.option("NO_ORDERS_MARCH_" + l.mark) && marching(g, l.side));
  }
  /** Destinations the rivalries forbid (Moves.destinations). */
  static boolean forbidden(Game g, Piece p, Hex h) {
    if (p.isLeader()) return shunsOrders(g, p) && order(g.unitAt(h));
    if (order(p)) {
      Piece l = g.leaderAt(h); if (l != null && l.side == p.side && shunsOrders(g, l)) return true;
      if (g.scenario.option("ORDERS_APART", p.side)) for (Hex n : g.board.neighbours(h)) {
        Piece o = g.unitAt(n);
        if (o != null && o != p && o.side == p.side && order(o) && hospitaller(o.kind) != hospitaller(p.kind)) return true;
      }
    }
    return false;
  }

  // =============================================================== leaders who cancel a hit

  /** CANCEL_SH_<mark>: a sword or helmet hit; CANCEL_H_<mark>: a helmet hit. 0 none, 1 helmet, 2 sword or helmet. */
  static int cancels(Game g, Piece d) {
    Piece l = d.isLeader() ? null : g.attachedLeader(d);
    if (l == null || l.mark == null) return 0;
    if (g.scenario.option("CANCEL_SH_" + l.mark)) return 2;
    if (g.scenario.option("CANCEL_H_" + l.mark)) return 1;
    return 0;
  }

  // =============================================================== leaders fleeing to the fleet (SEA_DROWN:SIDE)

  static boolean fleet(Game g, Piece l) { return l.isLeader() && g.scenario.option("SEA_DROWN", l.side); }
  static void toFleet(Game g, Piece l) {
    List<Face> f = g.rollDice(1);
    boolean drowns = f.get(0) == Face.LEADER;
    Game.Roll r = g.showRoll(l.side, Msg.of("roll.sea", Msg.p(l)), f, l.id);
    r.hitsOn(EnumSet.of(Face.LEADER)); r.result = Msg.of(drowns ? "result.drowns" : "result.sailsAway");
    if (drowns) { g.log("log.drowns", Msg.p(l)); g.eliminate(l, null); return; }
    g.removeNoBanner(l, "log.toFleet");
  }

  // =============================================================== the ruins of Arsuf (zone RUINS)

  static boolean ruins(Game g, Hex h) { return Jaffa.in(g, "RUINS", h); }
  /** A camp of this side: its own fortified camp, or the ruins (a friendly camp for both sides). */
  static boolean ownCamp(Game g, Hex h, Side s) { return g.board.terrain(h) == Terrain.CAMP && (g.board.owner(h) == s || ruins(g, h)); }

  // =============================================================== baggage: the fortified camp (WAGON_CAMP:SIDE)

  static boolean nearEnemyOrRuins(Game g, Piece w) {
    for (Piece e : g.pieces) if (!e.gone && e.hex != null && e.side != w.side && !(e.kind != null && e.kind.wagon()) && Board.distance(e.hex, w.hex) <= 2) return true;
    Set<Hex> r = g.scenario.zones.getOrDefault("RUINS", Collections.emptySet());
    for (Hex h : r) if (Board.distance(h, w.hex) <= 2) return true;
    return false;
  }
  /** The ordered baggage train that may form the camp with this one, or null. */
  static Piece campPartner(Game g, Piece w) {
    if (!g.scenario.option("WAGON_CAMP", w.side) || g.scored.contains("wagonCamp:" + w.side) || g.phase != Phase.COMBAT || w.side != g.active) return null;
    if (!w.kind.wagon() || w.gone || w.hex == null || !w.ordered || w.moved > 0 || nearEnemyOrRuins(g, w)) return null;
    for (Piece o : g.pieces) if (o != w && !o.gone && o.hex != null && o.side == w.side && o.kind != null && o.kind.wagon() && o.ordered && o.moved == 0
        && g.board.adjacent(o.hex, w.hex) && !nearEnemyOrRuins(g, o)) return o;
    return null;
  }
  static void formCamp(Game g, Piece w) {
    Piece o = campPartner(g, w);
    g.need(o != null, "err.notLegalNow");
    Hex h = w.hex;
    g.board.setTerrain(h, Terrain.CAMP); g.board.setOwner(h, w.side);
    for (Piece x : new Piece[] { w, o }) { x.gone = true; x.hex = null; }
    g.scored.add("wagonCamp:" + w.side); g.scored.add("wagonCampAt:" + h);
    g.log("log.wagonCamp", w.side, h);
    g.gainBanner(w.side, Msg.of("banner.wagonCamp"));
  }
  /** After every action: an enemy unit on the camp destroys it at once (2 banners; the camp's banner is lost). */
  static void afterAction(Game g) {
    for (String k : new ArrayList<>(g.scored)) {
      if (!k.startsWith("wagonCampAt:")) continue;
      Hex h = Board.parse(k.substring(12));
      Side s = g.board.owner(h);
      Piece u = g.unitAt(h);
      if (s == null || g.board.terrain(h) != Terrain.CAMP || u == null || u.side == s) continue;
      g.scored.remove(k);
      g.board.setTerrain(h, Terrain.CLEAR); g.board.setOwner(h, null);
      g.log("log.wagonCampTaken", Msg.p(u), h);
      g.loseBanner(s, Msg.of("banner.wagonCamp"));
      for (int i = 0; i < 2 && g.phase != Phase.OVER; i++) g.gainBanner(u.side, Msg.of("banner.wagonCampTaken"));
      if (g.phase == Phase.OVER) return;
    }
  }
}
