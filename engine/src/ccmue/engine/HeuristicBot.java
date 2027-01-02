// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import ccmue.engine.Board.Flank;
import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * Varrobot, CCM UE's computer opponent (first level, "Standard"): a heuristic player on core's {@code ccue.ai.Bot}
 * seam, ported from CCA UE's HeuristicBot (the bot thread's first level for CCA, itself from CCN's) and fitted to
 * Medieval's rules. It answers every decision of the standard game:
 * <ul>
 * <li>cards by what they could order (units in the named sections, troop weights, a leader's group, the tactic's
 *     effect), each unit judged by the expected hits it could make this turn; Scout keeps the better card;</li>
 * <li>orders to the units with the most potential; moves weighing the best attack from a hex against what the enemy
 *     could put on it, support from friends, and ground gained;</li>
 * <li>battles by expected hits and the chance of a banner, less the battle back; Close Combat against a unit that may
 *     evade is worth less;</li>
 * <li>the defender's choices: First Strike when its strike first would hurt, evasion when the attack would cost more
 *     than evading, Ambush when its two extra dice are worth it; flags ignored, retreats toward safety and friends,
 *     leaders onto friendly units, Momentum Advances and bonus Close Combats when they gain;</li>
 * <li>Inspired Leadership tokens: an Inspired Leadership Action when the card's units suit it and a token is left over;
 *     Move a Leader at the end of the turn for a lone leader.</li>
 * </ul>
 * Expected hits come from the engine's own dice count ({@code Combat.Strike.dice}) and the die's faces (rule book: the
 * target's symbol, swords in Close Combat for units that hit on them less superior armour and stature, leader helmets
 * with a leader by), never re-derived. It sees only its own hand (core standard: bots know their own cards). Anything
 * it has no rule for gets a random legal answer with an empty {@link #reason()}.
 * Weights may be tuned with -Dai.&lt;name&gt;=value, as CCA's.
 */
public final class HeuristicBot implements ccue.ai.Bot<Game, Action> {
  static double w(String k, double d) { String v = System.getProperty("ai." + k); return v == null ? d : Double.parseDouble(v); }
  double W_DANGER = w("danger", 0.6), W_SUPPORT = w("support", 0.15), W_CLOSER = w("closer", 0.08), W_BANNER = w("banner", 2.5),
    W_BACK = w("back", 0.9), MIN_ATTACK = w("minAttack", -0.3), W_URGE = w("urge", 0.03), URGE_FROM = w("urgeFrom", 8),
    W_LEADER_TARGET = w("leaderTarget", 0.05), W_BLOCKED = w("blocked", 1.0), W_TOKEN = w("token", 0.9);

  /** Number of stances {@link TurnPlanner} weighs for each card. */
  static final int STANCES = 3;
  /** What coming onto the battlefield from off it is worth, before the hex it comes to (ai.enter; 0 keeps the old bot, which never entered). */
  double W_ENTER = Double.parseDouble(System.getProperty("ai.enter", "3"));
  /** The bot in one of the turn's stances, as CCA's (0.1.302): 0 the plain bot, 1 assault (close in, accept risk), 2
   *  advance together (closer, supported). The weights above are per bot so a stance can vary them; the defaults are
   *  the plain bot's, unchanged. */
  static HeuristicBot stance(int i) {
    HeuristicBot b = new HeuristicBot();
    if (i == 1) { b.W_DANGER = 0.25; b.W_BACK = 0.6; b.W_CLOSER = 0.25; b.MIN_ATTACK = -1.0; }
    if (i == 2) { b.W_DANGER = 0.35; b.W_CLOSER = 0.3; b.W_SUPPORT = 0.3; }
    return b;
  }
  private String reason = "";
  public String reason() { return reason; }

  public Action choose(Game g, Random r) {
    reason = "";
    try {
      Action a = decide(g, r);
      if (a != null) return a;   // core's Guard turns a refused answer into a random one
    } catch (RuntimeException e) { if (Boolean.getBoolean("ai.debug")) e.printStackTrace(); /* a rule it does not know: random below */ }
    reason = "";
    return new RandomPlayer(r).choose(g);
  }
  private Action decide(Game g, Random r) {
    Decision d = g.decision(); if (d == null) return null;
    switch (d.kind) {
      case PLAY_CARD: return playCard(g, d);
      case SCOUT_PICK: return scoutPick(g, d);
      case INSPIRE: return inspire(g, d);
      case ORDER: return order(g, d);
      case MOVE: return move(g, d);
      case COMBAT: return combat(g, d);
      case RESPOND: if (d.options.size() == 1 && (d.options.contains("READY") || d.options.contains("SEEN"))) { reason = "goes on"; return new Action(Action.Type.RESPOND, d.options.get(0)); } return respond(g, d);   // Confirmed rolls
      case AMBUSH: return ambush(g, d);
      case BONUS_DIE: return bonusDie(g, d);
      case IGNORE_FLAGS: reason = "ignores " + d.max + " flag(s)"; return new Action(Action.Type.IGNORE_FLAGS, String.valueOf(d.max));
      case RETREAT: case EVADE: return retreat(g, d);
      case LEADER_RETREAT: return leaderRetreat(g, d);
      case ADVANCE: return advance(g, d);
      case BONUS_ATTACK: return bonus(g, d);
      case LEADER_CHECK: reason = "rolls the leader check"; return new Action(Action.Type.ROLL);
      case SELECT_PIECE: return selectPiece(g, d);
      case END_ACTIONS: return endActions(g, d);
      default: return null;
    }
  }

  // ================================================================ the board, as the bot reads it

  List<Piece> units(Game g, Side s) { List<Piece> l = new ArrayList<>(); for (Piece p : g.pieces()) if (!p.gone && p.hex != null && !p.isLeader() && !p.kind.wagon() && p.side == s) l.add(p); return l; }
  List<Piece> leaders(Game g, Side s) { List<Piece> l = new ArrayList<>(); for (Piece p : g.pieces()) if (!p.gone && !p.royal && p.hex != null && p.isLeader() && p.side == s) l.add(p); return l; }
  boolean adjacentEnemyUnit(Game g, Hex h, Side s) { for (Hex n : g.board.neighbours(h)) { Piece u = g.unitAt(n); if (u != null && u.side != s) return true; } return false; }
  int distEnemy(Game g, Hex h, Side s) { int d = 99; for (Piece e : units(g, s.other())) d = Math.min(d, Board.distance(e.hex, h)); return d; }
  int friends(Game g, Hex h, Side s, Piece self) { int n = 0; for (Hex x : g.board.neighbours(h)) { Piece u = g.unitAt(x); if (u != null && u.side == s && u != self) n++; } return n; }

  // ================================================================ dice and hits

  /** The engine's dice for a strike by {@code a} standing on {@code from} (moved there if it is not its hex) at {@code d}. */
  int dice(Game g, Piece a, Hex from, Piece d, Combat.Strike.Type type) {
    Hex ah = a.hex; int am = a.moved;
    try {
      if (!from.equals(ah)) { a.hex = from; a.moved = Math.max(1, am + Board.distance(ah, from)); }
      return Math.max(0, new Combat.Strike(new Combat.Seq(), a, d, type).dice(g, a, d));
    } finally { a.hex = ah; a.moved = am; }
  }
  /** Swords ignored by the target in Close Combat: superior armour class, superior stature (not in Crusades battles); at most two. */
  int swordIgnores(Game g, Piece a, Piece d) {
    int n = 0;
    if (d.kind.armour.compareTo(a.kind.armour) > 0) n++;
    if (!g.scenario.crusadesEra() && d.kind.mounted() && a.kind.foot) n++;
    return Math.min(2, n);
  }
  boolean swordsHit(Game g, Piece a, boolean close) { return close ? a.kind.swordsCC || (a.kind == Kind.LC && g.scenario.crusadesEra()) : a.kind.crossbow(); }
  /** Leader helmets hit in Close Combat: a friendly leader attached or beside it; the Military Orders always. */
  boolean helmets(Game g, Piece a) {
    if (a.kind.militaryOrder()) return true;
    if (a.hex == null) return false;
    if (g.attachedLeader(a) != null) return true;
    for (Hex n : g.board.neighbours(a.hex)) { Piece l = g.leaderAt(n); if (l != null && l.side == a.side) return true; }
    return false;
  }
  /** Chance one die hits {@code d}: its symbol; swords (less what it ignores, roughly); helmets with a leader by. */
  double hitP(Game g, Piece a, Piece d, boolean close) {
    if (d.isLeader()) return 1 / 6.0;
    double p = 1 / 6.0;
    if (swordsHit(g, a, close)) { int ig = close ? swordIgnores(g, a, d) : 0; p += ig >= 2 ? 1 / 24.0 : ig == 1 ? 1 / 12.0 : 1 / 6.0; }
    if (close && helmets(g, a)) p += 1 / 6.0;
    return p;
  }
  /** Chance of at least k hits from n dice of probability p each. */
  double atLeast(int n, double p, int k) {
    if (k <= 0) return 1; if (k > n) return 0;
    double t = 0;
    for (int i = k; i <= n; i++) t += choose(n, i) * Math.pow(p, i) * Math.pow(1 - p, n - i);
    return t;
  }
  double choose(int n, int k) { double c = 1; for (int i = 1; i <= k; i++) c = c * (n - k + i) / i; return c; }

  /** A strike's worth to the attacker: hits (capped at the blocks), a banner's chance, less the battle back and its banner. */
  double attackValue(Game g, Piece a, Hex from, Piece d) {
    Hex ah = a.hex; int am = a.moved;
    try {
      if (!from.equals(ah)) { a.hex = from; a.moved = Math.max(1, am + Board.distance(ah, from)); }
      boolean close = Board.distance(from, d.hex) == 1;
      int n = Math.max(0, new Combat.Strike(new Combat.Seq(), a, d, close ? Combat.Strike.Type.CLOSE : Combat.Strike.Type.RANGED).dice(g, a, d));
      if (n == 0) return -0.5;
      double p = hitP(g, a, d, close);
      int blocks = d.isLeader() ? 1 : d.blocks;
      double kill = atLeast(n, p, blocks), hits = Math.min(n * p, blocks);
      double v = (d.isLeader() ? 0 : hits) + W_BANNER * kill + 0.15 * n / 6.0;   // flags push it back
      // a unit that cannot retreat takes its flags as hits
      if (W_BLOCKED > 0 && !d.isLeader() && kill < 0.99) {
        int need = d.retreat(), got = reach(g, d, d.hex, need);
        if (got < need) v += W_BLOCKED * Math.min(d.blocks - hits, n / 6.0 * (need - got)) * (1 + W_BANNER * 0.3 / Math.max(1, d.blocks));
      }
      Piece lead = d.isLeader() ? null : g.attachedLeader(d);
      // its leader may fall (a banner): worth it for ranged fire, and in Close Combat when the unit is likely to go (as CCA)
      if (lead != null && (!close || kill >= 0.5)) { double any = 1 - Math.pow(1 - p, n); v += (W_BANNER + 0.5) * (kill / 6 + Math.max(0, any - kill) / 36) + W_LEADER_TARGET; }
      if (close && !d.isLeader()) {
        if (Combat.canEvade(g, d, a)) v *= 0.55;   // it may evade (fewer hits; the attacker may still advance)
        else {
          int bb = Math.max(0, new Combat.Strike(new Combat.Seq(), d, a, Combat.Strike.Type.BATTLE_BACK).dice(g, d, a));
          double bp = hitP(g, d, a, true), survive = 1 - kill;
          double back = survive * 0.65 * (Math.min(bb * bp, a.blocks) + W_BANNER * atLeast(bb, bp, a.blocks));
          v -= W_BACK * back;
        }
      }
      return v;
    } finally { a.hex = ah; a.moved = am; }
  }

  /** The best strike a unit could make from a hex (Close Combat if an enemy is next to it, else ranged), and at whom. */
  double bestShot(Game g, Piece p, Hex h, boolean mayBattle, Piece[] at) {
    if (!mayBattle || p.isLeader() || p.kind == null) return 0;
    double best = 0; boolean adj = false;
    for (Hex n : g.board.neighbours(h)) {
      Piece e = Combat.enemyAt(g, n, p.side); if (e == null) continue;
      if (!e.isLeader()) adj = true;
      if (p.ordered && !Combat.closeAllowed(g, p)) continue;
      double v = attackValue(g, p, h, e); if (v > best) { best = v; if (at != null) at[0] = e; }
    }
    if (adj || !p.missile()) return best;
    if (p.ordered && !Combat.rangedAllowed(g, p)) return best;
    Hex ph = p.hex;
    try {
      p.hex = h;
      for (Piece e : g.pieces()) {
        if (e.gone || e.hex == null || e.side == p.side || (e.isLeader() && !g.isLoneLeader(e))) continue;
        int dist = Board.distance(h, e.hex);
        if (dist < 2 || dist > Combat.range(g, p) || !Combat.los(g, h, e.hex)) continue;
        p.hex = ph; double v = attackValue(g, p, h, e); p.hex = h;
        if (v > best) { best = v; if (at != null) at[0] = e; }
      }
    } finally { p.hex = ph; }
    return best;
  }

  /** What the enemy could put on this unit standing on {@code h} next turn (hits, and banner risk), roughly. */
  double danger(Game g, Piece p, Hex h) {
    if (p.isLeader()) return 0;
    Hex ph = p.hex; double t = 0;
    try {
      p.hex = h;
      for (Piece e : units(g, p.side.other())) {
        int dist = Board.distance(e.hex, h); double hits;
        if (dist == 1) { int n = dice(g, e, e.hex, p, Combat.Strike.Type.CLOSE); hits = n * hitP(g, e, p, true); t += Math.min(hits, p.blocks) + W_BANNER * atLeast(n, hitP(g, e, p, true), p.blocks); continue; }
        if (e.missile() && dist <= Combat.range(g, e) && Combat.los(g, e.hex, h)) { hits = 2 / 6.0; t += 0.8 * hits; continue; }
        int reach = e.kind.moveBattle + 1;
        if (dist <= reach && e.kind.cc > 0) { hits = e.kind.cc * hitP(g, e, p, true); t += 0.45 * (Math.min(hits, p.blocks) + W_BANNER * atLeast(e.kind.cc, hitP(g, e, p, true), p.blocks)); }
      }
    } finally { p.hex = ph; }
    return 0.5 * t;   // the enemy orders only some of its units
  }

  /** The pull toward the enemy grows after the opening, so two cautious bots never face each other for ever (as CCA). */
  double closer(Game g, Side s) { return W_CLOSER + W_URGE * Math.max(0, g.sideTurns(s) - URGE_FROM); }
  /** A hex's worth to a unit: its best strike less the danger, with support and ground gained. */
  double hexValue(Game g, Piece p, Hex h, boolean mayBattle) {
    double v = bestShot(g, p, h, mayBattle, null) - W_DANGER * danger(g, p, h) + W_SUPPORT * Math.min(2, friends(g, h, p.side, p));
    int de = distEnemy(g, h, p.side);
    if (!(p.missile() && de >= 2 && de <= Combat.range(g, p))) v -= closer(g, p.side) * Math.min(8, de);
    if (p.blocks <= 1) v -= 0.3 * Math.max(0, 4 - de);   // a unit near its end keeps away
    int dc = campDistance(g, p.side, h);   // CAMP_STORM2 (MS05): enemy camps draw the army that can storm them
    if (dc >= 0) v += dc == 0 ? 3 : 1.5 - 0.15 * Math.min(10, dc);
    return v;
  }
  /** Hexes to the nearest enemy camp this side may storm (CAMP_STORM2), or -1. */
  int campDistance(Game g, Side s, Hex h) {
    if (!g.scenario.option("CAMP_STORM2", s)) return -1;
    int best = -1;
    for (Hex c : g.board.allHexes()) if (g.board.terrain(c) == Terrain.CAMP && g.board.owner(c) != null && g.board.owner(c) != s) { int d = Board.distance(h, c); if (best < 0 || d < best) best = d; }
    return best;
  }

  // ================================================================ cards and orders

  /** A unit's worth to order this turn: the best strike it could reach, or getting a weak unit out of danger. */
  double unitPotential(Game g, Piece p) {
    if (p.isLeader() || p.hex == null || p.kind == null) return 0;
    double best = bestShot(g, p, p.hex, true, null);
    int move = Math.max(1, p.kind.moveBattle);
    for (Piece e : units(g, p.side.other())) {
      int dist = Board.distance(p.hex, e.hex);
      if (dist >= 2 && dist <= move + 1) {
        double v = 0.75 * p.kind.cc * hitP(g, p, e, true) + W_BANNER * 0.5 * atLeast(p.kind.cc, hitP(g, p, e, true), e.blocks);
        best = Math.max(best, v);
      }
      if (p.missile() && dist > Combat.range(g, p) && dist <= Combat.range(g, p) + p.kind.move) best = Math.max(best, 0.6 / 6.0);
    }
    double esc = p.blocks <= 2 ? 0.4 * danger(g, p, p.hex) : 0;
    int dc = campDistance(g, p.side, p.hex);
    if (dc >= 0) best = Math.max(best, dc == 0 ? 2 : dc <= Math.max(1, p.kind.move) ? 1.2 : 0.3);
    return Math.max(best, esc) + 0.1;
  }

  /** The best n of these units' potentials, added. */
  double topSum(List<Double> vals, int n) { vals.sort(Collections.reverseOrder()); double t = 0; for (int i = 0; i < Math.min(n, vals.size()); i++) t += vals.get(i); return t; }

  /** Units of this side in a section. */
  List<Piece> inSection(Game g, Side s, Flank f, List<Piece> us) { List<Piece> l = new ArrayList<>(); for (Piece p : us) if (g.board.flanks(p.hex, s).contains(f)) l.add(p); return l; }

  double cardScore(Game g, Side s, Card c, Map<Piece, Double> pot) {
    List<Piece> us = units(g, s);
    int hand = g.hand(s).size();
    switch (c.group) {
      case SECTION: {
        if (c == Card.SCOUT) return 0.4 + topSum(vals(us, pot, 1), 1);   // one unit anywhere, and a better card
        double t = 0; Set<Piece> used = new HashSet<>();
        for (Flank f : Flank.values()) {
          int n = c.orders(f); if (n == 0) continue;
          if (n < 0) n = hand;   // "as many as cards in hand" (Left/Center/Right Command)
          List<Piece> in = inSection(g, s, f, us); in.removeAll(used);
          in.sort((a, b) -> Double.compare(pot.get(b), pot.get(a)));
          for (int i = 0; i < Math.min(n, in.size()); i++) { t += pot.get(in.get(i)); used.add(in.get(i)); }
        }
        return t;
      }
      case TROOP: {
        List<Double> v = new ArrayList<>();
        for (Piece p : us) if ((c == Card.ORDER_LIGHT && p.kind.light()) || (c == Card.ORDER_MEDIUM && p.kind.medium()) || (c == Card.ORDER_HEAVY && p.kind.heavy())) v.add(pot.get(p));
        return topSum(v, Math.max(2, hand));
      }
      case LEADERSHIP: {
        double best = 0;
        for (Piece l : leaders(g, s)) {
          Flank need = c.leadershipFlank(); if (need != null && !g.board.flanks(l.hex, s).contains(need)) continue;
          List<Double> v = new ArrayList<>(); for (Piece p : us) if (Board.distance(p.hex, l.hex) <= 2) v.add(pot.get(p) * (Board.distance(p.hex, l.hex) <= 1 ? 1 : 0.8));
          best = Math.max(best, topSum(v, c.linkedHexes() + 1));
        }
        return best + (g.tokens(s) > 0 ? 0.2 : 0);
      }
      default:
    }
    switch (c) {
      case CLASH_OF_SHIELDS: { double t = 0; for (Piece p : us) if (adjacentEnemyUnit(g, p.hex, s)) t += pot.get(p) * 1.5 + 0.2; return t; }
      case DARKEN_THE_SKY: { double t = 0; for (Piece p : us) if (p.missile()) t += 1.6 * bestShot(g, p, p.hex, true, new Piece[1]); return t; }
      case MOUNTED_CHARGE: { boolean boar = g.scenario.option("BOARS_SNOUT"); List<Double> v = new ArrayList<>(); for (Piece p : us) if (boar ? p.kind.foot : p.kind.mounted()) v.add(pot.get(p) * (boar ? 1.15 : 1.3)); return topSum(v, Math.max(2, hand)); }
      case FOOT_ONSLAUGHT: { List<Double> v = new ArrayList<>(); for (Piece p : us) if (p.kind.foot) v.add(pot.get(p) * 1.25); return topSum(v, Math.max(2, hand)); }
      case MOVE_FIRE_MOVE: case FIRE_AND_CLOSE: { List<Double> v = new ArrayList<>(); for (Piece p : us) if (p.missile()) v.add(pot.get(p) * 0.9 + 0.2); return topSum(v, Math.max(2, hand)); }
      case DOUBLE_TIME: { List<Double> v = new ArrayList<>(); for (Piece p : us) if (p.kind.foot) v.add(pot.get(p) * 1.1); return topSum(v, 4); }
      case LINE_COMMAND: { List<Double> v = new ArrayList<>(); for (Piece p : us) if (p.kind.foot) v.add(pot.get(p) * 0.6); return topSum(v, 5); }
      case CRY_HAVOC: { List<Double> v = vals(us, pot, 1.1); return topSum(v, 3); }
      case LEADERS: { double t = 0; for (Piece l : leaders(g, s)) { Piece u = g.unitAt(l.hex); if (u != null) t += pot.get(u) * 1.2 + 0.2; } return t; }
      case RALLY: { double t = 0; for (Piece p : us) t += 0.35 * Math.max(0, p.startBlocks - p.blocks); return Math.min(t, 0.8 * hand); }
      case COUNTER_ATTACK: { Card last = g.played(); return last == null || last == Card.COUNTER_ATTACK ? 0.5 : 0.9 * cardScore(g, s, last.mirrored(), pot); }
      case FIRST_STRIKE: case AMBUSH: return 0.05;   // kept for the reaction it is made for
      default: return 0.3;
    }
  }
  List<Double> vals(List<Piece> us, Map<Piece, Double> pot, double k) { List<Double> v = new ArrayList<>(); for (Piece p : us) v.add(pot.get(p) * k); return v; }
  Map<Piece, Double> potentials(Game g, Side s) { Map<Piece, Double> pot = new HashMap<>(); for (Piece p : units(g, s)) pot.put(p, unitPotential(g, p)); return pot; }

  Action playCard(Game g, Decision d) {
    Map<Piece, Double> pot = potentials(g, d.side);
    Card best = null; double bv = -1e9;
    for (Card c : d.cards) { if (g.scoutOnly(c) || !g.playable(c)) continue; double v = cardScore(g, d.side, c, pot); if (v > bv) { bv = v; best = c; } }
    if (best == null) { best = d.cards.get(0); for (Card c : d.cards) if (c.scoutAlternative()) best = c; reason = "plays " + best.title + " as a Scout"; return new Action(Action.Type.PLAY_CARD, best.name(), "SCOUT"); }
    reason = String.format(Locale.ROOT, "plays %s (worth %.1f)", best.title, bv);
    return new Action(Action.Type.PLAY_CARD, best.name());
  }
  Action scoutPick(Game g, Decision d) {
    Map<Piece, Double> pot = potentials(g, d.side);
    Card best = null; double bv = -1e9;
    for (Card c : d.cards) { double v = cardScore(g, d.side, c, pot); if (v > bv) { bv = v; best = c; } }
    if (best == null) return null;
    reason = "keeps " + best.title;
    return new Action(Action.Type.PLAY_CARD, best.name());
  }

  /** An Inspired Leadership Action when its units suit it and a token is to spare (a token is gained if it declines). */
  Action inspire(Game g, Decision d) {
    if (d.options.isEmpty() || g.tokens(d.side) < 2) { reason = "keeps its token"; return new Action(Action.Type.DECLINE); }
    List<Piece> us = units(g, d.side); String best = null; double bv = W_TOKEN;
    for (String o : d.options) {
      double v = 0;
      switch (Inspired.Leadership.valueOf(o)) {
        case MOUNTED_CHARGE: for (Piece p : us) if ((g.scenario.option("BOARS_SNOUT") ? p.kind.foot && distEnemy(g, p.hex, p.side) <= 2 : p.kind.mounted() && distEnemy(g, p.hex, p.side) <= 3)) v += 0.6; break;
        case FOOT_ONSLAUGHT: for (Piece p : us) if (p.kind.foot && distEnemy(g, p.hex, p.side) <= 2) v += 0.5; break;
        case DARKEN_THE_SKY: case FIRE_AND_CLOSE: case MOVE_FIRE_MOVE: for (Piece p : us) if (p.missile() && distEnemy(g, p.hex, p.side) <= p.range()) v += 0.5; break;
        case RALLY: for (Piece p : us) v += 0.3 * Math.max(0, p.startBlocks - p.blocks); break;
        default: v = 0.5;
      }
      if (v > bv) { bv = v; best = o; }
    }
    if (best == null) { reason = "keeps its token (no Inspired Action worth it)"; return new Action(Action.Type.DECLINE); }
    reason = String.format(Locale.ROOT, "takes the Inspired Action %s (worth %.1f)", best, bv);
    return new Action(Action.Type.INSPIRE, best);
  }

  Action order(Game g, Decision d) {
    Piece best = null; double bv = -1e9;
    for (int id : d.pieces) {
      Piece p = g.piece(id); double v;
      if (p.hex == null) v = 0.4;   // a reserve called in
      else if (p.isLeader()) v = g.isLoneLeader(p) && distEnemy(g, p.hex, p.side) > 1 ? 0.15 : -1;
      else v = unitPotential(g, p);
      if (v > bv) { bv = v; best = p; }
    }
    if (d.options.contains("ONE_UNIT") && (best == null || bv < 0.05)) {   // the card's printed "Or order one unit of your choice"
      double any = -1e9;
      for (Piece p : g.units(g.active)) if (p.hex != null && !p.ordered) any = Math.max(any, unitPotential(g, p));
      if (any >= 0.05) { reason = String.format(Locale.ROOT, "orders 1 unit of its choice instead (potential %.1f)", any); return new Action(Action.Type.SPEND, "ONE_UNIT"); }
    }
    if (best == null || bv < 0.05) { reason = "orders done"; return new Action(Action.Type.ORDERS_DONE); }
    reason = String.format(Locale.ROOT, "orders %s (potential %.1f)", label(best), bv);
    return new Action(Action.Type.ORDER, String.valueOf(best.id));
  }

  Action move(Game g, Decision d) {
    Piece bp = null; Hex bh = null; double gain = 0.05;
    for (int id : d.pieces) {
      Piece p = g.piece(id);
      if (p.hex == null) {   // ordered to enter from off the battlefield (a reserve, the Jaffa scenarios' off-map box): coming on beats staying off
        for (Hex h : g.destinations(p).keySet()) {
          double v = W_ENTER + (p.isLeader() ? (g.unitAt(h) != null && g.unitAt(h).side == p.side ? 0.5 : 0) : hexValue(g, p, h, false));
          if (v > gain) { gain = v; bp = p; bh = h; }
        }
        continue;
      }
      Map<Hex, Integer> dests = g.destinations(p);
      if (!p.isLeader() && g.canExit(p) && Moves.exitRule(g, p) != null && Moves.exitRule(g, p).banners > 0) { reason = "takes " + label(p) + " off the battlefield"; return new Action(Action.Type.MOVE, String.valueOf(p.id), "OFF"); }   // an exit for a banner
      if (p.isLeader()) {   // a lone leader joins a unit nearer the fight
        Hex best = null; int bd = 99;
        for (Hex h : dests.keySet()) { Piece u = g.unitAt(h); if (u == null || u.side != p.side) continue; int v = distEnemy(g, h, p.side); if (v < bd) { bd = v; best = h; } }
        if (best != null && 1.0 > gain) { gain = 1.0; bp = p; bh = best; }
        continue;
      }
      int battle = Moves.battleAllowance(g, p);
      double here = hexValue(g, p, p.hex, true);
      for (Map.Entry<Hex, Integer> e : dests.entrySet()) {
        if (e.getKey().equals(p.hex)) continue;
        double v = hexValue(g, p, e.getKey(), e.getValue() <= battle) - here;
        if (v > gain) { gain = v; bp = p; bh = e.getKey(); }
      }
    }
    if (bp == null) { reason = "moves done"; return new Action(Action.Type.MOVES_DONE); }
    reason = String.format(Locale.ROOT, "moves %s to %s (gain %.1f)", label(bp), bh, gain);
    return new Action(Action.Type.MOVE, String.valueOf(bp.id), bh.toString());
  }

  Action combat(Game g, Decision d) {
    Piece ba = null; Hex bt = null; double bv = -1e9;
    Piece pend = g.darkenPending();   // Darken the Sky: a unit's second shot, taken if worth it, else given up
    for (int id : d.pieces) {
      Piece p = g.piece(id);
      boolean must = p.mustBattle && !p.battled;
      for (Hex t : g.targets(p)) {
        Piece e = Combat.enemyAt(g, t, p.side);
        double v;
        if (e == null) {   // MS05: a camp or gate worth two banners is worth a roll
          if (t.equals(p.hex) || (Combat.gateToStorm(g, p, t) && g.scenario.option("GATE_BANNERS2", p.side))) v = 40;
          else if (g.wagonAt(t) != null) v = 6;   // JB03: fire on a baggage train to stop it moving
          else continue;
        } else v = attackValue(g, p, p.hex, e) + (must ? 100 : 0);
        if (v > bv) { bv = v; ba = p; bt = t; }
      }
    }
    if (pend != null && (ba == null || bv < MIN_ATTACK)) { reason = label(pend) + " gives up its second shot"; return new Action(Action.Type.DECLINE); }
    if (ba == null || bv < MIN_ATTACK) { reason = "combat done"; return new Action(Action.Type.COMBAT_DONE); }
    Piece e = Combat.enemyAt(g, bt, ba.side);
    reason = e == null ? label(ba) + (g.wagonAt(bt) != null ? " fires on the baggage at " : " storms ") + bt : String.format(Locale.ROOT, "%s battles %s (worth %.1f)", label(ba), label(e), bv >= 50 ? bv - 100 : bv);
    return new Action(Action.Type.ATTACK, String.valueOf(ba.id), bt.toString());
  }

  // ================================================================ the defender

  /** The ordered enemy unit next to {@code me} (the attacker of a declared Close Combat), or null. */
  Piece attackerOf(Game g, Piece me) {
    if (me == null || me.hex == null) return null;
    for (Hex n : g.board.neighbours(me.hex)) { Piece u = g.unitAt(n); if (u != null && u.side != me.side && u.ordered) return u; }
    return null;
  }

  Action respond(Game g, Decision d) {
    Piece me = d.subject > 0 ? g.piece(d.subject) : null, att = attackerOf(g, me);
    String stand = d.options.contains("STAND") ? "STAND" : d.options.get(0);
    if (me == null || att == null) { reason = "stands"; return new Action(Action.Type.RESPOND, stand); }
    int in = dice(g, att, att.hex, me, Combat.Strike.Type.CLOSE); double ip = hitP(g, att, me, true);
    double cost = Math.min(in * ip, me.blocks) + W_BANNER * atLeast(in, ip, me.blocks);
    for (String o : d.options) if (o.startsWith("FIRST_STRIKE")) {
      int bb = dice(g, me, me.hex, att, Combat.Strike.Type.BATTLE_BACK); double bp = hitP(g, me, att, true);
      double gainFs = Math.min(bb * bp, att.blocks) + W_BANNER * atLeast(bb, bp, att.blocks);
      if (gainFs >= 1.0 || atLeast(bb, bp, att.blocks) >= 0.25) { reason = String.format(Locale.ROOT, "plays First Strike (%.1f hits first)", gainFs); return new Action(Action.Type.RESPOND, o); }
    }
    if (d.options.contains("EVADE")) {
      double evadeCost = Math.min(in / 6.0, me.blocks) + W_BANNER * atLeast(in, 1 / 6.0, me.blocks);
      if (cost - evadeCost >= 0.5 || me.kind.weight == Weight.LIGHT) { reason = String.format(Locale.ROOT, "evades (%.1f expected if it stands, %.1f evading)", cost, evadeCost); return new Action(Action.Type.RESPOND, "EVADE"); }
    }
    reason = String.format(Locale.ROOT, "stands (%.1f expected)", cost);
    return new Action(Action.Type.RESPOND, stand);
  }

  /** Ambush: the unit that would strike the attacker hardest first, when that is worth the card. */
  Action ambush(Game g, Decision d) {
    Piece best = null; double bv = 0.9;
    for (int id : d.pieces) {
      Piece u = g.piece(id), att = null;
      for (Hex n : g.board.neighbours(u.hex)) { Piece e = g.unitAt(n); if (e != null && e.side != u.side && e.ordered) { att = e; break; } }
      if (att == null) continue;
      int n = dice(g, u, u.hex, att, Combat.Strike.Type.CLOSE) + 2; double p = hitP(g, u, att, true);
      double v = Math.min(n * p, att.blocks) + W_BANNER * atLeast(n, p, att.blocks);
      if (v > bv) { bv = v; best = u; }
    }
    if (best == null) { reason = "keeps its Ambush"; return new Action(Action.Type.DECLINE); }
    reason = String.format(Locale.ROOT, "ambushes with %s (%.1f expected)", label(best), bv);
    return new Action(Action.Type.SELECT_PIECE, String.valueOf(best.id), "");
  }

  /** Battle Bonus or Shower Shooting before a roll: spend a token when one is to spare. */
  Action bonusDie(Game g, Decision d) {
    if (!d.options.isEmpty() && d.options.get(0).startsWith("DUEL:")) {   // VIK12 Personal Combat: challenge with tokens to spare, answer with one
      int t = g.tokens(d.side);
      if (d.canDecline && t < 2) { reason = "declines the challenge"; return new Action(Action.Type.DECLINE); }
      int bid = d.canDecline ? Math.min(2, t) : Math.min(1, t);
      reason = "personal combat, " + bid + " token(s)";
      return new Action(Action.Type.SPEND, "DUEL:" + bid);
    }
    if (d.options.contains("KEEP")) { reason = "keeps the cavalry with a token"; return new Action(Action.Type.SPEND, "KEEP"); }   // PR01
    if (d.options.contains("FALLBACK")) { reason = "falls back rather than lose a block"; return new Action(Action.Type.SPEND, "FALLBACK"); }   // MS02
    if (d.options.contains("ESCAPE")) { reason = "saves the leader with a token"; return new Action(Action.Type.SPEND, "ESCAPE"); }   // BYZ01: a leader is worth a token
    if (d.options.contains("SHIELD_WALL")) {   // Shield Wall: only with enemy units close to its supported foot units
      int near = 0;
      for (Piece u : units(g, d.side)) if (u.kind.foot && Combat.supported(g, u) && distEnemy(g, u.hex, u.side) <= 2) near++;
      if (near < 2 || g.tokens(d.side) < 2) { reason = "keeps its token"; return new Action(Action.Type.DECLINE); }
      reason = "forms a shield wall"; return new Action(Action.Type.SPEND, "SHIELD_WALL");
    }
    // Battle Back (games from 0.0.155 also offer NO_BACK): always battles back; a token only with tokens to spare
    if (!d.options.contains("BATTLE_BONUS") && d.options.contains("NO_BACK")) { reason = "battles back"; return new Action(Action.Type.DECLINE); }
    if (d.options.isEmpty() || g.tokens(d.side) < 2) { reason = "keeps its token"; return new Action(Action.Type.DECLINE); }
    reason = "spends a token for an extra die";
    return new Action(Action.Type.SPEND, d.options.contains("BATTLE_BONUS") ? "BATTLE_BONUS" : d.options.get(0));
  }

  Action retreat(Game g, Decision d) {
    Piece u = d.subject > 0 ? g.piece(d.subject) : null;
    Hex best = null; double bv = -1e9;
    for (Hex h : d.hexes) {
      double v = u == null ? 0 : -danger(g, u, h) + 0.3 * friends(g, h, u.side, u) + 0.05 * distEnemy(g, h, u.side);
      if (v > bv) { bv = v; best = h; }
    }
    if (best == null) return null;
    reason = (d.kind == Decision.Kind.EVADE ? "evades" : "retreats") + " to " + best + " (the safest step)";
    return new Action(Action.Type.RETREAT, best.toString());
  }

  Action leaderRetreat(Game g, Decision d) {
    Piece l = d.subject > 0 ? g.piece(d.subject) : null; Side s = l != null ? l.side : d.side;
    Hex best = null; double bv = -1e9;
    for (Hex h : d.hexes) {
      Piece u = g.unitAt(h);
      double v = (u != null && u.side == s ? 3 : 0) + 0.2 * Math.min(6, distEnemy(g, h, s));
      if (v > bv) { bv = v; best = h; }
    }
    if (best == null) { reason = "leader leaves the battlefield"; return new Action(Action.Type.LEADER_RETREAT, d.options.get(0)); }
    reason = "leader goes to " + best + (g.unitAt(best) != null ? " (joins a unit)" : "");
    return new Action(Action.Type.LEADER_RETREAT, best.toString());
  }

  Action advance(Game g, Decision d) {
    Piece u = d.subject > 0 ? g.piece(d.subject) : null;
    if (g.procs.peek() instanceof Walaja.Arrive && !d.hexes.isEmpty()) {   // MS02: behind the enemy, nearest its units
      Hex best = null; int bd = Integer.MAX_VALUE;
      for (Hex h : d.hexes) { int dd = distEnemy(g, h, d.side); if (dd < bd) { bd = dd; best = h; } }
      reason = "comes round behind the enemy at " + best;
      return new Action(Action.Type.ADVANCE, best.toString());
    }
    if (u == null && g.procs.peek() instanceof Byzantine.WoodsAmbush && !d.hexes.isEmpty()) {   // BYZ04: out of the woods nearest the enemy
      Hex best = null; int bd = Integer.MAX_VALUE;
      for (Hex h : d.hexes) { int dd = distEnemy(g, h, d.side); if (dd < bd && dd >= 2) { bd = dd; best = h; } }
      if (best == null) { reason = "keeps the horsemen in the woods"; return new Action(Action.Type.DECLINE); }
      reason = "brings the horsemen out of the woods at " + best;
      return new Action(Action.Type.ADVANCE, best.toString());
    }
    if (u == null && g.procs.peek() instanceof Byzantine.DiceReinforce && !d.hexes.isEmpty()) {   // BYZ06: always take the new unit, nearest the middle
      Hex best = null; int bd = Integer.MAX_VALUE; int mid = (g.board.cols + 1) / 2;
      for (Hex h : d.hexes) { int dd = Math.abs(h.c - mid); if (dd < bd) { bd = dd; best = h; } }
      reason = "places the new piece at " + best;
      return new Action(Action.Type.ADVANCE, best.toString());
    }
    if (u == null || u.isLeader()) { reason = "declines the advance"; return new Action(Action.Type.DECLINE); }
    double here = hexValue(g, u, u.hex, true);
    Hex best = null; double bv = -1e9;
    for (Hex h : d.hexes) { double v = hexValue(g, u, h, true) + (u.kind.bonusWithoutLeader() || g.attachedLeader(u) != null ? 0.6 : 0.1); if (v > bv) { bv = v; best = h; } }
    if (best == null || bv < here) { reason = "declines the advance (better where it stands)"; return new Action(Action.Type.DECLINE); }
    reason = String.format(Locale.ROOT, "advances to %s (%.1f against %.1f)", best, bv, here);
    return new Action(Action.Type.ADVANCE, best.toString());
  }

  Action bonus(Game g, Decision d) {
    Piece u = d.subject > 0 ? g.piece(d.subject) : null;
    Hex best = null; double bv = -1e9;
    for (Hex h : d.hexes) { Piece e = Combat.enemyAt(g, h, u == null ? d.side : u.side); if (e == null || u == null) continue; double v = attackValue(g, u, u.hex, e); if (v > bv) { bv = v; best = h; } }
    if (best == null || bv < MIN_ATTACK) { reason = "declines the bonus Close Combat"; return new Action(Action.Type.DECLINE); }
    reason = String.format(Locale.ROOT, "bonus Close Combat at %s (worth %.1f)", best, bv);
    return new Action(Action.Type.BONUS_ATTACK, best.toString());
  }

  Action selectPiece(Game g, Decision d) {
    Piece best = null; double bv = 0;
    for (int id : d.pieces) { Piece p = g.piece(id); if (p.isLeader() || p.kind == null) continue; double v = (p.startBlocks - p.blocks) + 0.1 * unitPotential(g, p); if (v > bv) { bv = v; best = p; } }
    if (best == null) { if (d.canDecline || d.pieces.isEmpty()) { reason = "declines"; return new Action(Action.Type.DECLINE); } return null; }
    reason = "picks " + label(best) + " (" + (best.startBlocks - best.blocks) + " blocks lost)";
    return new Action(Action.Type.SELECT_PIECE, String.valueOf(best.id));
  }

  /** Move a Leader at the end of the turn: a lone leader onto the friendly unit nearest the fight, when a token is to spare. */
  Action endActions(Game g, Decision d) {
    if (g.tokens(d.side) >= 2) for (int id : d.pieces) {
      Piece l = g.piece(id); if (!g.isLoneLeader(l)) continue;
      Hex best = null; int bd = 99;
      for (Hex h : Moves.leaderDestinations(g, l, 5).keySet()) { Piece u = g.unitAt(h); if (u == null || u.side != l.side || g.attachedLeader(u) != null) continue; int v = distEnemy(g, h, l.side); if (v < bd) { bd = v; best = h; } }
      if (best != null) { reason = "moves " + l.name + " to join the unit at " + best; return new Action(Action.Type.MOVE, String.valueOf(l.id), best.toString()); }
    }
    reason = "no end-of-turn action"; return new Action(Action.Type.DECLINE);
  }

  /** Hexes of retreat the unit can make from h (a lone friendly leader ends it in full, as the engine's). */
  int reach(Game g, Piece u, Hex h, int left) {
    if (left <= 0) return 0;
    Piece l = g.leaderAt(h); if (l != null && l.side == u.side && l != g.attachedLeader(u)) return left;
    int best = 0;
    for (Hex n : Combat.evadeSteps(g, u, h)) { best = Math.max(best, 1 + reach(g, u, n, left - 1)); if (best >= left) break; }
    return best;
  }

  String label(Piece p) { return p == null ? "?" : p.isLeader() ? p.name : p.kind.name + " [" + p.blocks + "] at " + p.hex; }
}
