// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import ccue.engine.Msg;
import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * Community battles of the Byzantine series with rules of their own (game-only).
 * BYZ06 Aghdam (option DICE_REINFORCE:SIDE): at the start of each of that side's turns it rolls one die. A unit symbol
 * places a new unit on its baseline (green light cavalry, blue medium bow cavalry, red heavy bow cavalry); a helmet a
 * Leader, or light bow cavalry once 3 of its Leaders are on the battlefield; a sword lets one unit next to an enemy battle
 * without moving (Close Combat); a flag lets one unit retreat 1 hex at once (no panic roll). Each is optional.
 */
public final class Byzantine {
  private Byzantine() {}

  static boolean diceReinforce(Game g) { return g.scenario.option("DICE_REINFORCE", g.active); }

  static final class DiceReinforce implements Game.Proc {
    int stage; Face face; Kind kind; int unit;
    @Override public Decision run(Game g) {
      Side s = g.active;
      if (stage == 0) {
        face = g.rollDie();
        Game.Roll r = g.showRoll(s, Msg.of("roll.reinforce", s), Collections.singletonList(face), -1);
        g.log("log.reinforceRoll", s, Msg.dice(Collections.singletonList(face)));
        if (face.weight() != null) kind = face == Face.LIGHT ? Kind.LC : face == Face.MEDIUM ? Kind.MC : Kind.HC;
        else if (face == Face.LEADER) kind = leaders(g, s) >= 3 ? Kind.LBC : null;
        r.result = Msg.of("result.reinforce." + face.name());
        if (face == Face.SWORD) { stage = 10; return pickUnit(g, s, true); }
        if (face == Face.FLAG) { stage = 20; return pickUnit(g, s, false); }
        stage = 1;
        List<Hex> hs = placeHexes(g, s, kind == null);
        if (hs.isEmpty()) return null;
        Decision d = g.dec(Decision.Kind.ADVANCE, s, kind == null ? "prompt.reinforceLeader" : "prompt.reinforceUnit", s, kind == null ? Msg.k("ui.reinforceLeader") : Msg.k("kind." + kind.name()));
        d.hexes.addAll(hs); d.canDecline = true;
        return d;
      }
      return null;
    }
    @Override public boolean accept(Game g, Action a) {
      Side s = g.active;
      if (stage == 1) {
        if (a.type == Action.Type.DECLINE) { stage = 99; g.log("log.reinforceDeclined", s); return true; }
        if (a.type != Action.Type.ADVANCE) return false;
        Hex h = Board.parse(a.arg(0));
        if (!placeHexes(g, s, kind == null).contains(h)) return false;
        String set = artSet(g, s);
        int id = 0; for (Piece p : g.pieces) id = Math.max(id, p.id + 1);
        Piece p;
        if (kind == null) p = new Piece(id, s, null, g.scenario.sideName.getOrDefault(s, s.name()) + " " + (leaders(g, s) + 1), set + "_leader", h);
        else {
          String art = set + (kind == Kind.LC ? "_cav_lc" : kind == Kind.MC ? "_cav_mc" : kind == Kind.HC ? "_cav_hc" : "_cav_lbc");
          p = new Piece(id, s, kind, null, art, h); p.bow = kind == Kind.MC || kind == Kind.HC;
        }
        g.pieces.add(p);
        g.log("log.reinforces", Msg.p(p), h);
        stage = 99; return true;
      }
      if (stage == 10 || stage == 20) {
        if (a.type == Action.Type.DECLINE) { stage = 99; return true; }
        if (a.type != Action.Type.SELECT_PIECE) return false;
        Piece u = g.piece(a.intArg(0));
        if (!candidates(g, s, stage == 10).contains(u)) return false;
        unit = u.id;
        if (stage == 20) {   // a retreat of one hex at once, no panic roll (only offered with room to retreat)
          stage = 99; g.procs.pop();
          g.push(new Combat.Retreat(new Combat.Seq(), u.id, 1, false));
          return true;
        }
        stage = 11;
        g.procs.pop();
        g.push(new SwordBattle(u.id));
        return true;
      }
      return false;
    }
    private Decision pickUnit(Game g, Side s, boolean sword) {
      List<Piece> c = candidates(g, s, sword);
      if (c.isEmpty()) return null;
      Decision d = g.dec(Decision.Kind.SELECT_PIECE, s, sword ? "prompt.reinforceSword" : "prompt.reinforceFlag", s);
      for (Piece p : c) d.pieces.add(p.id);
      d.canDecline = true;
      return d;
    }
  }

  /** The sword's battle: the unit picks an adjacent enemy and battles it in Close Combat. */
  static final class SwordBattle implements Game.Proc {
    final int unit; boolean asked;
    SwordBattle(int unit) { this.unit = unit; }
    @Override public Decision run(Game g) {
      if (asked) return null;
      Piece u = g.piece(unit);
      Decision d = g.dec(Decision.Kind.BONUS_ATTACK, u.side, "prompt.reinforceTarget", Msg.p(u));
      for (Hex n : g.board.neighbours(u.hex)) { Piece e = g.unitAt(n); if (e != null && e.side != u.side && !e.hidden) d.hexes.add(n); }
      if (d.hexes.isEmpty()) return null;
      d.canDecline = true; d.subject = u.id;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type == Action.Type.DECLINE) { asked = true; return true; }
      if (a.type != Action.Type.BONUS_ATTACK) return false;
      Hex t = Board.parse(a.arg(0));
      if (!g.decision.hexes.contains(t)) return false;
      asked = true; g.procs.pop();
      g.battleRollStart = g.rolls.size();
      g.push(new Combat.Battle(g.piece(unit), t, false));
      return true;
    }
  }

  static int leaders(Game g, Side s) { int n = 0; for (Piece p : g.pieces) if (!p.gone && p.hex != null && p.isLeader() && p.side == s) n++; return n; }
  /** Free baseline hexes (for a leader: any baseline hex without a leader, alone or with a unit of his side). */
  static List<Hex> placeHexes(Game g, Side s, boolean leader) {
    List<Hex> l = new ArrayList<>();
    for (Hex h : g.board.allHexes()) {
      if (!g.board.isBaseline(h, s) || g.board.impassable(h)) continue;
      Piece u = g.unitAt(h);
      if (leader ? g.leaderAt(h) == null && (u == null || u.side == s) : !g.occupied(h)) l.add(h);
    }
    return l;
  }
  static List<Piece> candidates(Game g, Side s, boolean sword) {
    List<Piece> l = new ArrayList<>();
    for (Piece p : g.pieces) {
      if (p.gone || p.hex == null || p.isLeader() || p.side != s || p.hidden) continue;
      if (sword ? g.adjacentEnemyUnit(p.hex, s) : !Combat.bestSteps(g, p, p.hex, 1).isEmpty()) l.add(p);
    }
    return l;
  }
  /** The army's art set ("hun"), from its first unit's picture. */
  static String artSet(Game g, Side s) {
    for (Piece p : g.pieces) if (p.side == s && p.art != null && p.art.contains("_")) return p.art.substring(0, p.art.indexOf('_'));
    return s == Side.TOP ? "hun" : "byz";
  }

  // ---------------------------------------------------------------- BYZ04 Ophlimus
  /** WOODS_AMBUSH:SIDE: at the start of that side's turn, a token (the turn's token use) places its waiting heavy
   *  cavalry and leader (reserve=WOODS) in any vacant woods hex; the leader is bound to that unit. */
  static boolean woodsAmbush(Game g) {
    return g.scenario.option("WOODS_AMBUSH", g.active) && g.canSpend(g.active) && !woodsPieces(g, g.active).isEmpty() && !woodsHexes(g).isEmpty();
  }
  static List<Piece> woodsPieces(Game g, Side s) {
    List<Piece> l = new ArrayList<>();
    for (Piece p : g.pieces) if (!p.gone && p.hex == null && p.side == s && "WOODS".equals(p.reserve)) l.add(p);
    return l;
  }
  static List<Hex> woodsHexes(Game g) {
    List<Hex> l = new ArrayList<>();
    for (Hex h : g.board.allHexes()) if (g.board.terrain(h) == Terrain.FOREST && !g.occupied(h)) l.add(h);
    return l;
  }
  static final class WoodsAmbush implements Game.Proc {
    boolean done;
    @Override public Decision run(Game g) {
      if (done || !woodsAmbush(g)) return null;
      Decision d = g.dec(Decision.Kind.ADVANCE, g.active, "prompt.woodsAmbush", g.active);
      d.hexes.addAll(woodsHexes(g)); d.canDecline = true;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type == Action.Type.DECLINE) { done = true; return true; }
      if (a.type != Action.Type.ADVANCE) return false;
      Hex h = Board.parse(a.arg(0));
      if (!woodsHexes(g).contains(h)) return false;
      g.spend(g.active, Msg.k("bfa.WOODS_AMBUSH"));
      for (Piece p : woodsPieces(g, g.active)) { p.hex = h; if (p.isLeader()) p.bound = true; else if (p.kind.mounted()) p.bow = true; }
      Piece u = g.unitAt(h);
      g.log("log.woodsAmbush", u == null ? (Object) g.active : Msg.p(u), h);
      done = true; return true;
    }
  }
  /** ORDER_LEADER:SIDE (Byzantine Battlefield Action): in the order phase a token (the turn's token use) orders a leader
   *  and any unit with him, besides the card's orders. */
  public static List<Piece> leaderOrders(Game g) {
    List<Piece> l = new ArrayList<>();
    if (!g.scenario.option("ORDER_LEADER", g.active) || !g.canSpend(g.active)) return l;
    for (Piece p : g.own(g.active)) if (p.isLeader() && p.hex != null && !p.ordered && !p.detached && !p.royal) { Piece u = g.unitAt(p.hex); if (u == null || (!u.ordered && !u.detached)) l.add(p); }
    return l;
  }
  static void orderLeader(Game g, Piece l) {
    g.need(leaderOrders(g).contains(l), "err.notLegalNow");
    g.spend(g.active, Msg.k("bfa.ORDER_LEADER"));
    l.ordered = true; l.freeOrder = true;
    Piece u = g.unitAt(l.hex);
    if (u != null) { u.ordered = true; u.freeOrder = true; g.log("log.orderedWith", Msg.p(l), Msg.p(u)); }
    else g.log("log.ordered", Msg.p(l));
  }

  // ---------------------------------------------------------------- PR01 Mammes
  /** CAMEL_CIRCLE:SIDE: before the battle that side rolls a die for each cavalry unit; anything but a helmet turns it into
   *  a 3-block infantry unit (warrior for medium cavalry, auxilia for light bow cavalry, warrior otherwise) unless it
   *  spends a token to keep it. */
  static final class CamelCircle implements Game.Proc {
    final Side side; final List<Integer> todo = new ArrayList<>(); int current = -1;
    CamelCircle(Game g, Side s) { side = s; for (Piece p : g.pieces) if (!p.gone && p.hex != null && p.side == s && !p.isLeader() && p.kind.mounted()) todo.add(p.id); }
    @Override public Decision run(Game g) {
      while (current >= 0 || !todo.isEmpty()) {
        if (current < 0) {
          Piece p = g.piece(todo.remove(0));
          Face f = g.rollDie();
          Game.Roll r = g.showRoll(side.other(), Msg.of("roll.camelCircle", Msg.p(p)), Collections.singletonList(f), p.id);
          boolean hit = f != Face.LEADER;
          r.hitsOn(EnumSet.complementOf(EnumSet.of(Face.LEADER)));
          r.result = Msg.of(hit ? "result.camelHit" : "result.none");
          g.log("log.camelCircle", Msg.p(p), Msg.dice(Collections.singletonList(f)));
          if (!hit) continue;
          if (!g.canSpend(side)) { convert(g, p); continue; }
          current = p.id;
        }
        Decision d = g.dec(Decision.Kind.BONUS_DIE, side, "prompt.camelKeep", Msg.p(g.piece(current)));
        d.options.add("KEEP"); d.canDecline = true; d.subject = current;
        return d;
      }
      return null;
    }
    @Override public boolean accept(Game g, Action a) {
      if (current < 0) return false;
      Piece p = g.piece(current);
      if (a.type == Action.Type.DECLINE) { convert(g, p); current = -1; return true; }
      if (a.type != Action.Type.SPEND || !"KEEP".equals(a.arg(0)) || !g.canSpend(side)) return false;
      g.spend(side, Msg.k("bfa.KEEP")); g.spentThisTurn.put(side, 0);   // before the battle: not the turn's token
      g.log("log.camelKept", Msg.p(p));
      current = -1; return true;
    }
    static void convert(Game g, Piece p) {
      Kind k = p.kind == Kind.LBC || p.kind == Kind.LC ? Kind.A : Kind.W;
      String set = p.art != null && p.art.contains("_") ? p.art.substring(0, p.art.indexOf('_')) : "byz";
      p.kind = k; p.bow = false; p.blocks = 3; p.startBlocks = 3;
      p.art = set + (k == Kind.A ? "_inf_aux" : "_inf_w");
      g.log("log.camelConverted", Msg.p(p));
    }
  }
}
