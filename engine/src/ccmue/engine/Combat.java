// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Board.*;
import ccmue.engine.Game.Phase;
import ccmue.engine.Modes.Mode;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * Battle (rule book, Phase 4 to Special Actions; Expansion #1 new rules): Ranged Combat, Close Combat with Evade
 * (Parthian Shot), feigned retreat, First Strike and Ambush, Momentum Advance and bonus Close Combat, Battle Back;
 * superior armour and stature, leader casualty checks, flags and bolstered morale, Bravery and Battle Bonus tokens,
 * retreats with panic, relics, storming city gates.
 */
final class Combat {
  private Combat() {}

  // =============================================================== the combat phase

  static void begin(Game g) {
    g.phase = Phase.COMBAT;
    if (Jaffa.afterMoves(g) || g.phase == Phase.OVER) return;   // JB04: a procedure first (the phase decision follows it)
    decision(g);
  }
  /** Fire and Close: the ranged units fire before any movement. */
  static void beginFire(Game g) {
    g.phase = Phase.FIRE;
    decision(g);
  }

  static void decision(Game g) {
    boolean fire = g.phase == Phase.FIRE;
    Piece pair = fire ? null : darkenPending(g);
    g.decision = pair != null ? g.dec(Decision.Kind.COMBAT, g.active, "prompt.darkenSecond", g.active, Msg.p(pair))
        : g.dec(Decision.Kind.COMBAT, g.active, fire ? "prompt.fireFirst" : "prompt.combat", g.active);
    if (pair != null) { g.decision.pieces.add(pair.id); g.decision.canDecline = true; }   // its second shot, or give it up
    else for (Piece p : g.units(g.active)) if (!targets(g, p).isEmpty()) g.decision.pieces.add(p.id);
    for (Piece p : g.units(g.active)) if (Wotr.canDismount(g, p) || Jaffa.canDismount(g, p)) g.decision.options.add("DISMOUNT:" + p.id);   // Wars of the Roses; JB04
    for (Piece p : g.units(g.active)) if (Jaffa.canMount(g, p)) g.decision.options.add("MOUNT:" + p.id);   // JB04
    for (Piece p : g.pieces) if (!p.isLeader() && p.kind != null && p.kind.wagon() && Arsuf.campPartner(g, p) != null) g.decision.options.add("WAGONCAMP:" + p.id);   // JB01
    // no (more) battles: the phase ends at once. Games before 0.0.156 (no COMBAT_ENDS) did so only if there was no
    // battle; after one the player pressed Finish combat. Mark, 31 Dec 2026: "if the combat phase is completely over,
    // don't ask to end it" (core combat.endsItself): the turn still waits for End turn, and Back goes to the last move
    if (g.decision.pieces.isEmpty() && g.decision.options.isEmpty() && (!anyBattled(g) || g.options.contains("COMBAT_ENDS"))) finish(g);
  }
  /** Darken the Sky: the pair's second shot given up (DECLINE in the combat phase). */
  static void forgoSecond(Game g) {
    Piece pair = darkenPending(g);
    g.need(pair != null, "err.battleOrFinish");
    pair.fires = 2; g.log("log.darkenForgoes", Msg.p(pair));
    decision(g);
  }
  static boolean anyBattled(Game g) { for (Piece p : g.units(g.active)) if (p.battled || p.fires > 0) return true; return false; }

  static void finish(Game g) {
    if (g.phase == Phase.FIRE) {
      for (Piece p : g.units(g.active)) if (Modes.mode(g, p) == Mode.FIRE_CLOSE) p.battled = false;   // its Close Combat is still to come
      Moves.begin(g); return;
    }
    for (Piece p : g.units(g.active)) if (p.mustBattle && !p.battled && !targets(g, p).isEmpty()) throw g.err("err.warriorMustBattle", Msg.p(p));
    for (Piece p : g.pieces) if (!p.gone && p.side == g.active && p.ordered && Modes.secondMove(Modes.mode(g, p))) { g.phase = Phase.MOVE2; Moves.decision(g); return; }
    g.endTurn();
  }

  // =============================================================== eligibility

  static boolean canBattle(Game g, Piece p) {
    if (p.isLeader() || p.gone || p.hex == null || Walaja.waiting(g, p) || !p.ordered || p.noBattle || p.moveOnly || p.passedThrough || p.side != g.active || p.kind.wagon()) return false;
    Mode m = Modes.mode(g, p);
    if (g.phase == Phase.FIRE) return m == Mode.FIRE_CLOSE && p.fires == 0;
    if (p.battled) return m == Mode.DARKEN && p.fires < (g.scenario.option("DARKEN_ONE") ? 1 : 2);   // JB06: Darken the Sky gives one shot
    return true;
  }
  static boolean rangedAllowed(Game g, Piece p) {
    if (!p.missile()) return false;
    if (g.scenario.option("NO_RANGED")) return false;   // BYZ07: night, no Ranged Combat
    if (p.francisca && p.moved > 1) return false;   // Tours: the francisca is thrown after holding or moving one hex
    Mode m = Modes.mode(g, p);
    if (Modes.noRanged(m)) return false;
    if (m == Mode.FIRE_CLOSE && g.phase != Phase.FIRE) return false;
    if ((p.kind.crossbow() || p.kind.gunpowder()) && p.moved > 0) return false;   // a crossbow (artillery, hand gunners) that moved may not fire
    return true;
  }
  /** The unit's fire range on this battlefield: Barnet's thick fog (RANGE_MAX:N) shortens every range to N. */
  /** MS05, Rain of Arrows (RAIN_OF_ARROWS:SIDE): that side's light bow infantry shoot indirectly up to 5 hexes with 1 die,
   *  without line of sight. */
  static boolean rainOfArrows(Game g, Piece p) { return !p.isLeader() && p.kind == Kind.LB && g.scenario.option("RAIN_OF_ARROWS", p.side); }
  static int range(Game g, Piece p) {
    int r = p.range();
    if (rainOfArrows(g, p)) r = 5;
    for (String o : g.scenario.options) if (o.startsWith("RANGE_MAX:")) r = Math.min(r, Integer.parseInt(o.substring(10)));
    if (!p.isLeader() && p.kind.crossbow()) for (String o : g.scenario.options) if (o.startsWith("XBOW_RANGE_MAX:")) r = Math.min(r, Integer.parseInt(o.substring(15)));   // JB06: crossbows 3 hexes
    return r;
  }
  static boolean closeAllowed(Game g, Piece p) {
    if (g.phase == Phase.FIRE) return false;
    if (g.skirmishLimited && g.skirmishUnit != 0 && g.skirmishUnit != p.id) return false;   // JB06: one unit's Close Combat this turn
    if (g.scenario.option("NO_CLOSE_FIRST", p.side) && g.sideTurns(p.side) == 0) return false;   // JB03: no Close Combat in the side's first turn
    return !Modes.noClose(Modes.mode(g, p));
  }

  /** Legal target hexes for an ordered unit: adjacent enemies (Close Combat), enemies in range and sight (Ranged), closed gates. */
  static List<Hex> targets(Game g, Piece p) {
    List<Hex> l = new ArrayList<>();
    if (!canBattle(g, p)) return l;
    Mode m = Modes.mode(g, p);
    boolean adjUnit = g.adjacentEnemyUnit(p.hex, p.side);
    if (closeAllowed(g, p)) {
      for (Hex n : g.board.neighbours(p.hex)) {
        Piece e = enemyAt(g, n, p.side);
        if (m == Mode.FIRE_CLOSE && (e == null || e.id != p.closeTarget)) continue;   // Fire and Close: only the unit it fired on
        if (e != null) { if (!e.hidden && e.noble == null) l.add(n); }   // Towton: the ambush may not be attacked until ordered
        else if (m != Mode.FIRE_CLOSE && gateToStorm(g, p, n)) l.add(n);
      }
      if (m != Mode.FIRE_CLOSE && campToStorm(g, p)) l.add(p.hex);   // MS05: the camp it stands on
    }
    if (adjUnit || !rangedAllowed(g, p)) return l;   // next to an enemy unit: Close Combat only
    for (Piece e : g.pieces) {
      if (e.gone || e.hex == null || e.side == p.side || Walaja.waiting(g, e) || e.hidden || e.noble != null || (e.isLeader() && !g.isLoneLeader(e))) continue;
      if (Arsuf.ruins(g, e.hex) && p.moved > 0) continue;   // JB01: only a unit that has not moved fires into the ruins
      if (!e.isLeader() && e.kind.wagon() && (g.unitAt(e.hex) != null || g.leaderAt(e.hex) != null || !g.scenario.option("WAGON_TARGET", e.side))) continue;   // JB03: a lone baggage train may be fired on
      int d = Board.distance(p.hex, e.hex);
      if (d >= 2 && d <= range(g, p) && (los(g, p.hex, e.hex) || rainOfArrows(g, p))) l.add(e.hex);   // MS05: Rain of Arrows needs no line of sight
    }
    return l;
  }
  /** Why the rules refuse this unit a battle against {@code h} ("rule.range:3"), or null where they allow it or give no
   *  reason (core RulesNote, as CCA). Never speaks of what is hidden (an ambush not yet shown). */
  static String whyNoAttack(Game g, Piece p, Hex h) {
    if (p == null || p.isLeader() || p.hex == null || h == null || h.equals(p.hex)) return null;
    Piece e = enemyAt(g, h, p.side);
    if (e == null || e.hidden || e.noble != null) return null;
    if (targets(g, p).contains(h)) return null;
    if (!p.ordered) return "rule.notOrdered";
    if (p.battled && p.fires == 0) return "rule.battled";
    if (p.noBattle || p.moveOnly) return p.moved > 0 ? "rule.movedFar" : "rule.noBattle";
    int d = Board.distance(p.hex, h);
    if (d == 1) return closeAllowed(g, p) ? null : "rule.noClose";
    if (!p.missile()) return "rule.noMissile";
    if (g.adjacentEnemyUnit(p.hex, p.side)) return "rule.adjFire";
    if ((p.kind.crossbow() || p.kind.gunpowder()) && p.moved > 0) return "rule.crossbowMoved";
    if (!rangedAllowed(g, p)) return "rule.noFireCard";
    if (d > range(g, p)) return "rule.range:" + range(g, p);
    if (e.isLeader() && !g.isLoneLeader(e)) return null;
    if (!los(g, p.hex, h)) return "rule.los";
    return null;
  }
  /** Why an ordered unit of the side in combat has no battle at all now ("rule.battled"), or null when it has one or is
   *  not ordered (core battle.whyNot, v0.206.0). Never speaks of what is hidden. */
  static String whyNoBattle(Game g, Piece p) {
    if (p == null || p.isLeader() || p.gone || p.hex == null || !p.ordered || p.side != g.active) return null;
    Piece pair = g.phase == Phase.COMBAT ? darkenPending(g) : null;
    if (pair != null && pair != p && !targets(g, p).isEmpty()) return "rule.darkenSecond";   // Darken the Sky: the other unit's second shot first
    if (!targets(g, p).isEmpty()) return null;
    if (p.battled && p.fires == 0) return "rule.battled";
    if (p.noBattle || p.moveOnly || p.passedThrough) return p.moved > 0 ? "rule.movedFar" : "rule.noBattle";
    if (p.kind.wagon()) return "rule.noBattle";
    if (!canBattle(g, p)) return null;
    if (g.adjacentEnemyUnit(p.hex, p.side)) return closeAllowed(g, p) ? null : "rule.noClose";
    if (!p.missile()) return "rule.noMissile";
    if ((p.kind.crossbow() || p.kind.gunpowder()) && p.moved > 0) return "rule.crossbowMoved";
    if (!rangedAllowed(g, p)) return "rule.noFireCard";
    return "rule.noTarget:" + range(g, p);
  }
  /** True when every target the unit may battle now gives it no battle dice: an attack would roll nothing. */
  static boolean noDiceAnywhere(Game g, Piece p) {
    List<Hex> t = targets(g, p); if (t.isEmpty()) return false;
    for (Hex h : t) { Piece e = enemyAt(g, h, p.side); if (e == null || diceByRules(g, p, e) > 0) return false; }
    return true;
  }
  /** A closed city gate next to the unit, with no unit of the city on it, may be stormed. */
  static boolean gateToStorm(Game g, Piece p, Hex h) {
    if (g.board.terrain(h) != Terrain.CITY_GATE || g.unitAt(h) != null || g.leaderAt(h) != null) return false;
    Side o = g.board.owner(h);
    return o != null && o != p.side;
  }
  /** The enemy piece a battle in this hex would strike: a unit, or a lone leader. */
  static Piece enemyAt(Game g, Hex h, Side s) {
    Piece u = g.unitAt(h); if (u != null) return u.side != s && !Walaja.waiting(g, u) ? u : null;
    Piece l = g.leaderAt(h); return l != null && l.side != s && !Walaja.waiting(g, l) ? l : null;
  }

  // =============================================================== line of sight

  /** Line of sight between hex centres (rule book, Ranged Combat): units, leaders, forests, hills, camps, city walls and gates block. */
  static boolean los(Game g, Hex from, Hex to) {
    if (Board.distance(from, to) <= 1) return true;
    double[] a = Board.centre(from), b = Board.centre(to);
    double dx = b[0] - a[0], dy = b[1] - a[1], len = Math.hypot(dx, dy);
    double nx = -dy / len * 1e-4, ny = dx / len * 1e-4;
    return !blocked(g, from, to, path(g, from, to, 0, a[0] + nx, a[1] + ny, b[0] + nx, b[1] + ny))
        || !blocked(g, from, to, path(g, from, to, 1, a[0] - nx, a[1] - ny, b[0] - nx, b[1] - ny));
  }
  /** The hexes a sight line crosses depend only on the board's size and the two hexes: worked out once and kept (the
   *  turn planner asks thousands of times a turn). Null in the list: the line leaves the battlefield. */
  private static final java.util.concurrent.ConcurrentHashMap<Long, Hex[]> PATHS = new java.util.concurrent.ConcurrentHashMap<>();
  private static Hex[] path(Game g, Hex from, Hex to, int side, double x0, double y0, double x1, double y1) {
    long key = ((((((((long) (g.board.cols & 0xff) << 8 | (g.board.rows & 0xff)) << 8 | (from.c & 0xff)) << 8 | (from.r & 0xff)) << 8 | (to.c & 0xff)) << 8 | (to.r & 0xff)) << 1) | side);
    boolean small = from.c >= 0 && from.c < 256 && from.r >= 0 && from.r < 256 && to.c >= 0 && to.c < 256 && to.r >= 0 && to.r < 256;
    if (!small) return linePath(g, from, to, x0, y0, x1, y1);
    return PATHS.computeIfAbsent(key, k -> linePath(g, from, to, x0, y0, x1, y1));
  }
  private static Hex[] linePath(Game g, Hex from, Hex to, double x0, double y0, double x1, double y1) {
    int steps = 200;
    Set<Hex> seen = new LinkedHashSet<>();
    for (int i = 1; i < steps; i++) {
      double t = (double) i / steps;
      Hex h = g.board.hexAt(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t);
      if (h == null) return new Hex[] { null };   // the edge of the battlefield
      if (!h.equals(from) && !h.equals(to)) seen.add(h);
    }
    return seen.toArray(new Hex[0]);
  }
  /**
   * The hexes that block the line of sight from one hex to another (the line of sight thread on the battlefield, as CCA
   * UE's Game.losBlockers), or null when the line is clear. Read the same way as {@link #los}: the line is blocked only
   * when both of its two hair-width neighbours are, and the blockers are those of the less blocked one.
   */
  static Set<Hex> losBlockers(Game g, Hex from, Hex to) {
    if (los(g, from, to)) return null;
    double[] a = Board.centre(from), b = Board.centre(to);
    double dx = b[0] - a[0], dy = b[1] - a[1], len = Math.hypot(dx, dy);
    double nx = -dy / len * 1e-4, ny = dx / len * 1e-4;
    Set<Hex> one = blockers(g, from, to, a[0] + nx, a[1] + ny, b[0] + nx, b[1] + ny), two = blockers(g, from, to, a[0] - nx, a[1] - ny, b[0] - nx, b[1] - ny);
    return one.size() <= two.size() && !one.isEmpty() ? one : two.isEmpty() ? one : two;
  }
  private static Set<Hex> blockers(Game g, Hex from, Hex to, double x0, double y0, double x1, double y1) {
    Set<Hex> out = new LinkedHashSet<>(), seen = new LinkedHashSet<>();
    for (int i = 1; i < 200; i++) {
      double t = i / 200.0;
      Hex h = g.board.hexAt(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t);
      if (h != null && !h.equals(from) && !h.equals(to)) seen.add(h);
    }
    boolean fromHill = g.board.terrain(from) == Terrain.HILL, toHill = g.board.terrain(to) == Terrain.HILL;
    for (Hex h : seen) {
      Terrain t = g.board.terrain(h);
      if (t == Terrain.FOREST || t == Terrain.CAMP || t == Terrain.CITY_WALL || t == Terrain.CITY_GATE || g.board.blocksSight(h)
          || (t == Terrain.HILL && !(fromHill && toHill)) || g.occupied(h) || g.royalAt(h) != null || g.wagonAt(h) != null) out.add(h);
    }
    return out;
  }
  private static boolean blocked(Game g, Hex from, Hex to, Hex[] seen) {
    if (seen.length == 1 && seen[0] == null) return true;   // the edge of the battlefield
    boolean fromHill = g.board.terrain(from) == Terrain.HILL, toHill = g.board.terrain(to) == Terrain.HILL;
    for (Hex h : seen) {
      Terrain t = g.board.terrain(h);
      if (t == Terrain.FOREST || t == Terrain.CAMP || t == Terrain.CITY_WALL || t == Terrain.CITY_GATE || g.board.blocksSight(h)) return true;
      if (t == Terrain.HILL && !(fromHill && toHill)) return true;   // a hill blocks, except across a plateau
      if (g.occupied(h) || g.royalAt(h) != null || g.wagonAt(h) != null) return true;   // 2C05: a baggage wagon blocks sight
    }
    return false;
  }

  // =============================================================== declaring a battle

  /** Whether Battle Bonus ("BB", Close Combat only) or Shower Shooting ("SHOWER", ranged, not artillery) can add dice to
   *  a battle now: some unit of the side that may still battle (the one given, if any) has a target it fits (Mark,
   *  30 Dec 2026: "melee only, surely? So don't show the button if it doesn't apply"). */
  static boolean bonusApplies(Game g, Side s, String bonus, Integer only) {
    Decision d = g.decision;
    if (d == null || d.kind != Decision.Kind.COMBAT || d.side != s) return false;
    if ("BB".equals(bonus) && !g.canBattlefield(s, Inspired.Battlefield.BATTLE_BONUS)) return false;
    if ("SHOWER".equals(bonus) && !g.canBattlefield(s, Inspired.Battlefield.SHOWER_SHOOTING)) return false;
    for (int id : d.pieces) {
      if (only != null && only != id) continue;
      Piece a = g.piece(id);
      if (a == null || a.gone || a.hex == null || a.isLeader()) continue;
      if ("SHOWER".equals(bonus) && a.kind == Kind.ART) continue;
      for (Hex t : targets(g, a)) {
        if (t.equals(a.hex)) continue;
        boolean ranged = Board.distance(a.hex, t) > 1;
        if ("BB".equals(bonus) ? !ranged : ranged) return true;
      }
    }
    return false;
  }

  /** Declare a battle. Extra words: "BB" spends a token for Battle Bonus (Close Combat), "SHOWER" for Shower Shooting (ranged). */
  static void declare(Game g, Piece a, Hex t, List<String> extra) {
    g.need(a.side == g.active && !a.isLeader(), "err.notYours");
    g.need(targets(g, a).contains(t), "err.badTarget", Msg.p(a), t);
    Piece pair = darkenPending(g);
    if (pair != null && pair != a) throw g.err("err.darkenSecondFirst", Msg.p(pair));   // its second shot (or giving it up) comes first
    if (t.equals(a.hex)) { g.battleRollStart = g.rolls.size(); g.push(new CampStorm(a)); return; }   // MS05: Break the Siege
    boolean ranged = Board.distance(a.hex, t) > 1;
    int bonus = 0;
    if (extra.contains("BB")) {
      g.need(!ranged && g.canBattlefield(a.side, Inspired.Battlefield.BATTLE_BONUS), "err.noToken");
      g.spend(a.side, Msg.k("bfa.BATTLE_BONUS")); bonus = g.sheet(a.side).battleBonus;
    }
    if (extra.contains("SHOWER")) {
      g.need(ranged && a.kind != Kind.ART && g.canBattlefield(a.side, Inspired.Battlefield.SHOWER_SHOOTING), "err.noToken");
      g.spend(a.side, Msg.k("bfa.SHOWER_SHOOTING")); bonus = 2;
    }
    g.battleRollStart = g.rolls.size();
    if (!ranged && enemyAt(g, t, a.side) == null) { g.push(new GateStorm(a, t)); return; }
    if (ranged && enemyAt(g, t, a.side) == null && g.wagonAt(t) != null) { g.push(new WagonFire(a, g.wagonAt(t), bonus)); return; }   // JB03
    Battle b = new Battle(a, t, false); b.attBonus = bonus;
    g.push(b);
    if (g.confirmRolls()) { Piece d = enemyAt(g, t, a.side); if (d != null) g.push(new Confirm(a.side, a.id, d.id, diceByRules(g, a, d) + bonus, ranged ? "prompt.confirmFire" : "prompt.confirmAttack", "READY")); }   // Confirmed rolls: the attacker's Ready
  }

  /** Confirmed rolls (Game.CONFIRM_ROLLS, as CCN UE's ReadyProc and AckProc): one side presses READY (it is about to roll)
   *  or SEEN (it has seen the other side's roll coming): the piece rolling, its target and its dice are shown first. */
  static final class Confirm implements Game.Proc {
    final Side side; final int pieceId, targetId, dice; final String key, option; boolean done;
    Confirm(Side side, int pieceId, int targetId, int dice, String key, String option) { this.side = side; this.pieceId = pieceId; this.targetId = targetId; this.dice = dice; this.key = key; this.option = option; }
    @Override public Decision run(Game g) {
      Piece p = g.piece(pieceId), t = g.piece(targetId);
      if (done || p.gone || t.gone || p.hex == null || t.hex == null) return null;
      Decision d = g.dec(Decision.Kind.RESPOND, side, key, Msg.p(p), Msg.p(t), dice);
      d.options.add(option); d.pieces.add(p.id); d.hexes.add(t.hex); d.subject = p.id;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (done || a.type != Action.Type.RESPOND || !option.equals(a.arg(0))) return false;
      done = true; return true;
    }
  }
  /** The dice a strike will roll, for its confirmation (0 if they cannot be worked out here). */
  static int diceOf(Game g, Strike s, Piece by, Piece at) { try { return Math.max(0, s.dice(g, by, at)); } catch (RuntimeException e) { return 0; } }

  /** Shared by the steps of one combat sequence: one leader casualty check per leader; units' strength at its start. */
  /** The dice the rules give a attacking d (ranged when not adjacent), for a classic log's import. */
  static int diceByRules(Game g, Piece a, Piece d) {
    if (a == null || d == null || a.hex == null || d.hex == null) return 0;
    boolean ranged = Board.distance(a.hex, d.hex) > 1;
    try { return Math.max(0, new Strike(new Seq(), a, d, ranged ? Strike.Type.RANGED : Strike.Type.CLOSE).dice(g, a, d)); } catch (RuntimeException e) { return 0; }
  }
  static final class Seq implements java.io.Serializable {
    final Set<Integer> checked = new HashSet<>();
    final Map<Integer, Boolean> fullAtStart = new HashMap<>();
    /** A Ranged Combat (leader checks after it are not "in Close Combat": LEADER_CHECK_ONE). */
    boolean ranged;
    boolean full(Piece p) { return fullAtStart.computeIfAbsent(p.id, k -> p.full()); }
  }

  // =============================================================== missile fire on a baggage train

  /** JB03 (WAGON_TARGET:SIDE): missile fire on a lone baggage train; a sword or a helmet hits, and a hit stops the train
   *  being ordered in its side's next turn (Piece.stallUntil). The train itself is never destroyed by fire. */
  static final class WagonFire implements Game.Proc {
    final int att, wagon, extra; boolean done;
    WagonFire(Piece a, Piece w, int extra) { att = a.id; wagon = w.id; this.extra = extra; }
    @Override public Decision run(Game g) {
      if (done) return null;
      done = true;
      Piece a = g.piece(att), w = g.piece(wagon);
      a.battled = true; a.fires++;
      g.log("log.firesWagon", Msg.p(a), Msg.p(w));
      int n = Math.max(1, diceByRules(g, a, w) + extra);
      List<Face> f = g.rollDice(n);
      Game.Roll r = g.showRoll(a.side, Msg.of("roll.wagonFire", Msg.p(a)), f, -1);
      r.hitsOn(EnumSet.of(Face.SWORD, Face.LEADER));
      boolean hit = f.contains(Face.SWORD) || f.contains(Face.LEADER);
      r.result = Msg.of(hit ? "result.wagonHit" : "result.wagonMissed");
      if (hit) { w.stallUntil = g.sideTurns(w.side) + 1; g.log("log.wagonHit", Msg.p(w)); } else g.log("log.wagonMissed", Msg.p(w));
      return null;
    }    @Override public boolean accept(Game g, Action x) { return false; }
  }

  // =============================================================== storming a city gate

  /** Two dice against the gate: a sword (or a helmet with an attached leader) opens it; the unit may then advance (no bonus). */
  static final class GateStorm implements Game.Proc {
    final int att; final Hex gate; int stage;
    GateStorm(Piece a, Hex h) { att = a.id; gate = h; }
    @Override public Decision run(Game g) {
      Piece a = g.piece(att);
      if (stage == 0) {
        stage = 1; a.battled = true;
        List<Face> f = g.rollDice(2);
        boolean led = g.attachedLeader(a) != null;
        boolean open = f.contains(Face.SWORD) || (led && f.contains(Face.LEADER));
        Game.Roll r = g.showRoll(a.side, Msg.of("roll.gate", Msg.p(a)), f, -1);
        r.hitsOn(led ? EnumSet.of(Face.SWORD, Face.LEADER) : EnumSet.of(Face.SWORD));
        r.result = Msg.of(open ? "result.gateOpen" : "result.gateHolds");
        g.log("log.stormGate", Msg.p(a), Msg.dice(f));
        if (!open) return null;
        openGate(g, gate);
        if (Moves.enterable(g, a, gate) && !g.occupied(gate)) {
          stage = 2;
          Decision d = g.dec(Decision.Kind.ADVANCE, a.side, "prompt.advance", Msg.p(a), gate);
          d.hexes.add(gate); d.canDecline = true; d.subject = a.id;
          return d;
        }
      }
      return null;
    }
    @Override public boolean accept(Game g, Action x) {
      if (stage != 2) return false;
      if (x.type == Action.Type.DECLINE) { stage = 3; return true; }
      if (x.type != Action.Type.ADVANCE || !Board.parse(x.arg(0)).equals(gate)) return false;
      Piece a = g.piece(att); Piece l = g.attachedLeader(a); Hex from = a.hex;
      g.noteStep(a, from, gate); if (l != null) g.noteStep(l, from, gate); a.hex = gate; if (l != null) l.hex = gate;
      g.log("log.momentum", Msg.p(a), from, gate);
      stage = 3; return true;
    }
  }
  static void openGate(Game g, Hex h) {
    Side city = g.board.owner(h);
    g.board.setTerrain(h, Terrain.CLEAR); g.board.setOwner(h, null);
    g.log("log.gateOpened", h);
    // GATE_BANNERS:SIDE - that side gains a banner for each gate it storms open (006, 007, 017)
    if (city != null && g.scenario.option("GATE_BANNERS", city.other())) g.gainBanner(city.other(), Msg.of("banner.gate", h));
    // GATE_BANNERS2:SIDE - two banners a gate (MS05: Breach the City)
    if (city != null && g.scenario.option("GATE_BANNERS2", city.other())) { g.gainBanner(city.other(), Msg.of("banner.gate", h)); if (g.phase != Phase.OVER) g.gainBanner(city.other(), Msg.of("banner.gate", h)); }
  }
  /** MS05, Break the Siege (CAMP_STORM2:SIDE): an ordered unit of that side on an enemy camp hex may battle the camp: two
   *  dice, a sword (or a helmet with an attached leader) destroys it for two banners. */
  static boolean campToStorm(Game g, Piece p) {
    return p.hex != null && g.scenario.option("CAMP_STORM2", p.side) && g.board.terrain(p.hex) == Terrain.CAMP && g.board.owner(p.hex) != null && g.board.owner(p.hex) != p.side;
  }
  static final class CampStorm implements Game.Proc {
    final int att; boolean done;
    CampStorm(Piece a) { att = a.id; }
    @Override public Decision run(Game g) {
      if (done) return null;
      done = true;
      Piece a = g.piece(att); a.battled = true;
      Hex h = a.hex;
      List<Face> f = g.rollDice(2);
      boolean led = g.attachedLeader(a) != null;
      boolean hit = f.contains(Face.SWORD) || (led && f.contains(Face.LEADER));
      Game.Roll r = g.showRoll(a.side, Msg.of("roll.camp", Msg.p(a)), f, -1);
      r.hitsOn(led ? EnumSet.of(Face.SWORD, Face.LEADER) : EnumSet.of(Face.SWORD));
      r.result = Msg.of(hit ? "result.campDestroyed" : "result.campHolds");
      g.log("log.stormCamp", Msg.p(a), Msg.dice(f));
      if (!hit) return null;
      g.board.setTerrain(h, Terrain.CLEAR); g.board.setOwner(h, null);
      g.log("log.campDestroyed", h);
      g.gainBanner(a.side, Msg.of("banner.camp", h));
      if (g.phase != Phase.OVER) g.gainBanner(a.side, Msg.of("banner.camp", h));
      return null;
    }
    @Override public boolean accept(Game g, Action x) { return false; }
  }

  // =============================================================== one battle by an ordered unit

  /** Hexes of the battles under way: attackers (now and where they attacked from), targets, defenders, ambushers, vacated hexes. */
  static Set<Hex> battleHexes(Game g) {
    Set<Hex> l = new LinkedHashSet<>();
    for (Game.Proc pr : g.procs) {
      if (!(pr instanceof Battle)) continue;
      Battle b = (Battle) pr;
      for (int id : new int[] { b.att, b.defId, b.ambusherId, b.onlyTarget }) if (id > 0 && !g.piece(id).gone && g.piece(id).hex != null) l.add(g.piece(id).hex);
      for (Hex h : new Hex[] { b.target, b.vacated, b.attHex }) if (h != null) l.add(h);
    }
    return l;
  }

  /** The battle markers of the battles under way (the 2.2.0 module's Attacker, Target, Evade and Retreat markers): the
   *  attacker's hex, the target's hex, and the defender's hex once it has evaded or feigned a retreat. Display only. */
  static Map<Hex, String> battleMarks(Game g) {
    Map<Hex, String> m = new LinkedHashMap<>();
    for (Game.Proc pr : g.procs) {
      if (!(pr instanceof Battle)) continue;
      Battle b = (Battle) pr;
      Piece a = b.att > 0 ? g.piece(b.att) : null;
      if (a != null && !a.gone && a.hex != null) m.put(a.hex, "attacker");
      Piece d = b.defId > 0 ? g.piece(b.defId) : null;
      if ((b.evaded || b.feigned) && d != null && !d.gone && d.hex != null) m.put(d.hex, b.evaded ? "evade" : "retreat");
      else if (b.target != null && !m.containsKey(b.target)) m.put(b.target, "target");
    }
    return m;
  }

  /** A battle: Ranged Combat, or Close Combat with its responses, advance, Ambush, bonus combat and Battle Back. */
  static final class Battle implements Game.Proc {
    final int att; Hex target; final boolean bonus; final Seq seq = new Seq();
    int stage, attBonus; Strike strike, firstStrike, back, ambush; int defId, ambusherId; boolean ranged, evaded, feigned, cavExtraOffered, ambushOffered, ambushed, treason, treasonChecked;
    Hex vacated, attHex; boolean gateStormed;
    /** Bonus Close Combat after an Ambush: only against the ambushing unit. */
    int onlyTarget;

    Battle(Piece a, Hex t, boolean bonus) { att = a.id; target = t; this.bonus = bonus; }

    @Override public Decision run(Game g) {
      Piece a = g.piece(att);
      switch (stage) {
        case 0: {
          if (!treasonChecked && a.mark != null && g.scenario.option("TREASON_" + a.mark)) {   // Barnet: Oxford's men may strike their own side
            treasonChecked = true;
            List<Piece> fr = Wotr.treasonTargets(g, a);
            if (!fr.isEmpty() && Wotr.treasonRoll(g, a)) {
              if (fr.size() > 1) {
                stage = 20;
                Decision dd = g.dec(Decision.Kind.SELECT_PIECE, a.side, "prompt.treasonTarget", Msg.p(a));
                for (Piece f : fr) dd.pieces.add(f.id);
                dd.subject = a.id;
                return dd;
              }
              treason = true; defId = fr.get(0).id; target = fr.get(0).hex;
            }
          }
          Piece d = treason ? g.piece(defId) : enemyAt(g, target, a.side);
          if (d == null) return null;
          defId = d.id; attHex = a.hex;
          ranged = !treason && Board.distance(a.hex, target) > 1; seq.ranged = ranged;
          if (treason) {   // the friendly unit takes the attack and must battle back: no response, no momentum
            a.battled = true; seq.full(a); seq.full(d);
            g.log("log.treasonAttack", Msg.p(a), Msg.p(d));
            stage = 2; return run(g);
          }
          a.battled = true;
          if (ranged) {
            a.fires++; seq.full(a); if (!d.isLeader()) seq.full(d);
            if (Modes.mode(g, a) == Mode.FIRE_CLOSE && g.phase == Phase.FIRE) { a.closeTarget = d.id; a.closeHex = d.hex; }
            g.log("log.fires", Msg.p(a), Msg.p(d));
            strike = new Strike(seq, a, d, Strike.Type.RANGED); strike.extra = attBonus; stage = 9; g.push(strike);
            if (g.confirmRolls()) g.push(new Confirm(d.side, a.id, d.id, diceOf(g, strike, a, d), "prompt.seeFire", "SEEN"));   // Confirmed rolls: the target's side sees it coming
            return null;
          }
          seq.full(a); if (!d.isLeader()) seq.full(d);
          if (g.skirmishLimited && g.skirmishUnit == 0 && a.side == g.active) g.skirmishUnit = a.id;   // JB06: this unit takes the turn's one Close Combat
          g.log(bonus ? "log.bonusCombat" : "log.closeCombat", Msg.p(a), Msg.p(d));
          if (d.isLeader()) { strike = new Strike(seq, a, d, Strike.Type.CLOSE); strike.extra = attBonus; stage = 9; g.push(strike); return null; }
          if (Moves.wall(g, d.hex)) {   // London: a unit defending on a scalable wall strikes first
            g.log("log.wallStrikesFirst", Msg.p(d));
            firstStrike = new Strike(seq, d, a, Strike.Type.FIRST_STRIKE); fromWall = true;
            stage = 10; g.push(firstStrike);
            if (g.confirmRolls()) g.push(new Confirm(a.side, d.id, a.id, diceOf(g, firstStrike, d, a), "prompt.seeFirstStrike", "SEEN"));
            return null;
          }
          stage = 1;
          List<String> opts = responses(g, a, d);
          if (opts.size() > 1 || respondPossible(g, a, d) || g.confirmRolls()) {   // Confirmed rolls: the defender always confirms   // pause whenever a First Strike could be held (hidden hands)
            Decision dd = g.dec(Decision.Kind.RESPOND, d.side, "prompt.respond", Msg.p(d), Msg.p(a));
            dd.options.addAll(opts); dd.subject = d.id;
            return dd;
          }
          stage = 2;
          return run(g);
        }
        case 2: {   // stand: the attack
          Piece d = g.piece(defId);
          strike = new Strike(seq, a, d, bonus ? Strike.Type.BONUS : Strike.Type.CLOSE); strike.extra = attBonus;
          stage = 3; g.push(strike); return null;
        }
        case 10: {  // after the defender's First Strike: the attacker, if still in place, attacks as ordered
          if (a.gone || !attHex.equals(a.hex)) { g.log(fromWall ? "log.wallStrikeStops" : "log.firstStrikeStops", Msg.p(a)); return null; }   // the wall's strike is no First Strike card
          Piece d = g.piece(defId);
          if (d.gone || !target.equals(d.hex)) return null;
          stage = 2; return run(g);
        }
        case 3: {   // after the attack: advance, or Battle Back
          Piece d = g.piece(defId);
          if (a.gone || evaded) return null;
          // a feigned retreat: the pursuit roll; with no pursuit the attacker may not enter the hex (FAQ, 2 Dec 2024), as after an Evade
          if (treason && (d.gone || !target.equals(d.hex))) return null;
          if (feigned) { stage = 8; if (!d.gone) g.push(new Pursuit(a.id, d.id, attHex, target)); else if (canAdvance(g, a, target)) { stage = 4; vacated = target; Decision dd = g.dec(Decision.Kind.ADVANCE, a.side, "prompt.advance", Msg.p(a), target); dd.hexes.add(target); dd.canDecline = true; dd.subject = a.id; return dd; } return null; }
          if (d.gone || !target.equals(d.hex)) {   // eliminated or retreated: successful Close Combat
            if (Modes.mode(g, a) == Mode.HIT_RUN || !canAdvance(g, a, target)) return null;
            stage = 4; vacated = target;
            Decision dd = g.dec(Decision.Kind.ADVANCE, a.side, "prompt.advance", Msg.p(a), target);
            dd.hexes.add(target); dd.canDecline = true; dd.subject = a.id;
            return dd;
          }
          if (firstStrike != null || evaded) return null;
          stage = 11;
          return backBonus(g, d, a);
        }
        case 12: {  // Battle Back
          Piece d = g.piece(defId);
          stage = 8;
          if (d.gone || a.gone || !target.equals(d.hex)) return null;
          g.log("log.battleBack", Msg.p(d), Msg.p(a));
          back = new Strike(seq, d, a, Strike.Type.BATTLE_BACK); back.extra = backExtra;
          g.push(back);
          if (g.confirmRolls()) g.push(new Confirm(a.side, d.id, a.id, diceOf(g, back, d, a), "prompt.seeBattleBack", "SEEN"));   // Confirmed rolls: the attacker sees the Battle Back coming
          return null;
        }
        case 5: {   // advanced: the cavalry's extra hex
          if (!bonus && a.kind.extraHex() && !cavExtraOffered && !gateStormed && !Moves.stops(g, a, a.hex)) {
            cavExtraOffered = true;
            List<Hex> hs = new ArrayList<>();
            for (Hex n : g.board.neighbours(a.hex)) {
              if (!Moves.enterable(g, a, n) || g.unitAt(n) != null) continue;
              if (g.leaderAt(n) != null && !(g.leaderAt(n).side == a.side && g.attachedLeader(a) == null)) continue;
              // Motivated Knight Cavalry (Expansion #1): not back onto its original hex, nor next to it
              if (a.kind.knightCavalry() && (n.equals(attHex) || g.board.adjacent(n, attHex))) continue;
              hs.add(n);
            }
            if (!hs.isEmpty()) {
              stage = 6;
              Decision dd = g.dec(Decision.Kind.ADVANCE, a.side, "prompt.cavExtra", Msg.p(a));
              dd.hexes.addAll(hs); dd.canDecline = true; dd.subject = a.id;
              return dd;
            }
          }
          stage = 13; return run(g);
        }
        case 13: {  // the opponent may answer the advance with an Ambush
          if (!ambushOffered) {
            ambushOffered = true;
            List<Integer> amb = ambushers(g, a);
            if (!amb.isEmpty()) {
              stage = 14;
              Decision dd = g.dec(Decision.Kind.AMBUSH, a.side.other(), "prompt.ambush", Msg.p(a));
              dd.pieces.addAll(amb); dd.canDecline = true; dd.subject = a.id;
              return dd;
            }
          }
          stage = 6; return run(g);
        }
        case 15: {  // after the Ambush: the ambushed unit may still bonus combat, against the ambusher only
          if (a.gone || a.hex == null || !a.hex.equals(lastHex)) return null;   // eliminated, off the board or retreated by the Ambush
          Piece amb = g.piece(ambusherId);
          if (amb.gone || amb.hex == null || !g.board.adjacent(a.hex, amb.hex)) return null;
          onlyTarget = amb.id;
          stage = 6; return run(g);
        }
        case 6: {   // bonus Close Combat
          if (bonus || gateStormed || !bonusAllowed(g, a)) return null;
          List<Hex> hs = new ArrayList<>();
          for (Hex n : g.board.neighbours(a.hex)) { Piece e = enemyAt(g, n, a.side); if (e != null && (onlyTarget == 0 || e.id == onlyTarget)) hs.add(n); }
          if (hs.isEmpty()) return null;
          stage = 7;
          Decision dd = g.dec(Decision.Kind.BONUS_ATTACK, a.side, "prompt.bonus", Msg.p(a));
          dd.hexes.addAll(hs); dd.canDecline = true; dd.subject = a.id;
          return dd;
        }
        case 9: {   // JB02, short of arrows: a marked unit that fired rolls one die; green, sword or helmet and its arrows are spent
          stage = 8;
          if (ranged && !a.gone && a.mark != null && g.scenario.option("LOW_ARROWS_" + a.mark) && g.phase != Phase.OVER) {
            List<Face> f = g.rollDice(1);
            boolean out = f.get(0) == Face.LIGHT || f.get(0) == Face.SWORD || f.get(0) == Face.LEADER;
            Game.Roll r = g.showRoll(a.side, Msg.of("roll.arrows", Msg.p(a)), f, -1);
            r.hitsOn(EnumSet.of(Face.LIGHT, Face.SWORD, Face.LEADER));
            r.result = Msg.of(out ? "result.arrowsOut" : "result.arrowsLeft");
            if (out) { a.noRanged = true; a.mark = null; g.log("log.arrowsOut", Msg.p(a)); }
          }
          return null;
        }
        default: return null;   // 1, 4, 7, 11, 14: waiting for input (handled in accept); 8: done
      }
    }
    Hex lastHex; int backExtra;
    /** The strike first came from a defender on a scalable wall (London), not a First Strike card. */
    boolean fromWall;

    /** Before the Battle Back roll the defender may spend a token for Battle Bonus. */
    private Decision backBonus(Game g, Piece d, Piece a) {
      if (g.options.contains("BB_ASK") && !g.steering) {   // games from 0.0.155: always asked; DECLINE battles back without a token, NO_BACK does not battle back
        Decision dd = g.dec(Decision.Kind.BONUS_DIE, d.side, "prompt.bonusBack", Msg.k("kind." + d.typeCode()), Msg.k("kind." + a.typeCode()));
        if (g.canBattlefield(d.side, Inspired.Battlefield.BATTLE_BONUS)) dd.options.add("BATTLE_BONUS");
        else if (g.waived(d.side, () -> g.canBattlefield(d.side, Inspired.Battlefield.BATTLE_BONUS))) dd.spent.add("BATTLE_BONUS");
        dd.options.add("NO_BACK"); dd.canDecline = true; dd.subject = d.id;
        return dd;
      }
      if (g.canBattlefield(d.side, Inspired.Battlefield.BATTLE_BONUS)) {
        Decision dd = g.dec(Decision.Kind.BONUS_DIE, d.side, "prompt.bonusBack", Msg.k("kind." + d.typeCode()), Msg.k("kind." + a.typeCode()));   // "Heavy Infantry against Medium Cavalry" (Mark, 31 Dec 2026: the buttons say the rest)
        dd.options.add("BATTLE_BONUS"); dd.canDecline = true; dd.subject = d.id;
        return dd;
      }
      stage = 12; return run(g);
    }

    @Override public boolean accept(Game g, Action a) {
      Piece at = g.piece(att);
      switch (stage) {
        case 1: {
          if (a.type != Action.Type.RESPOND) return false;
          Piece d = g.piece(defId);
          String o = a.arg(0);
          if (!responses(g, at, d).contains(o)) return false;
          if (o.equals("EVADE")) { evaded = true; g.log("log.evades", Msg.p(d)); strike = new Strike(seq, at, d, Strike.Type.EVADE); strike.extra = attBonus; stage = 3; g.push(strike); return true; }
          if (o.equals("FEIGN")) { feigned = true; g.log("log.feigns", Msg.p(d)); strike = new Strike(seq, at, d, Strike.Type.FEIGN); strike.extra = attBonus; stage = 3; g.push(strike); return true; }
          if (o.startsWith("FIRST_STRIKE")) {
            if (g.solo != null) { g.need(g.solo.mayPlayOutOfTurn(g, d.side, Card.FIRST_STRIKE), "err.cardNotInHand"); g.solo.playOutOfTurn(g, d.side, Card.FIRST_STRIKE); g.discard.add(Card.FIRST_STRIKE); }   // solo: off the display / out of the hand
            else { g.need(g.hands.get(d.side).contains(Card.FIRST_STRIKE), "err.cardNotInHand"); g.hands.get(d.side).remove(Card.FIRST_STRIKE); g.discard.add(Card.FIRST_STRIKE); g.firstStrikeDraws.add(d.side); }
            g.log("log.firstStrike", d.side, Msg.p(d));
            firstStrike = new Strike(seq, d, at, Strike.Type.FIRST_STRIKE);
            if (o.equals("FIRST_STRIKE_BB")) { g.spend(d.side, Msg.k("bfa.BATTLE_BONUS")); firstStrike.extra = g.sheet(d.side).battleBonus; }
            stage = 10; g.push(firstStrike);
            if (g.confirmRolls()) g.push(new Confirm(at.side, d.id, at.id, diceOf(g, firstStrike, d, at), "prompt.seeFirstStrike", "SEEN"));   // Confirmed rolls: the attacker sees the First Strike coming
            return true;
          }
          stage = 2; return true;
        }
        case 20: {   // Barnet: which friendly unit Oxford's men turn on
          if (a.type != Action.Type.SELECT_PIECE || !g.decision.pieces.contains(a.intArg(0))) return false;
          Piece f = g.piece(a.intArg(0));
          treason = true; defId = f.id; target = f.hex; stage = 0;
          return true;
        }
        case 4: {
          if (a.type == Action.Type.DECLINE) { stage = 8; return true; }
          if (a.type != Action.Type.ADVANCE || !Board.parse(a.arg(0)).equals(vacated)) return false;
          advance(g, at, vacated, "log.momentum");
          stage = 5; return true;
        }
        case 6: {
          if (a.type == Action.Type.DECLINE) { stage = 13; return true; }
          if (a.type != Action.Type.ADVANCE) return false;
          Hex h = Board.parse(a.arg(0));
          if (!g.decision.hexes.contains(h)) return false;
          advance(g, at, h, "log.cavExtra");
          stage = 13;
          return true;
        }
        case 7: {
          if (a.type == Action.Type.DECLINE) { stage = 8; return true; }
          if (a.type != Action.Type.BONUS_ATTACK) return false;
          Hex h = Board.parse(a.arg(0));
          if (!g.decision.hexes.contains(h)) return false;
          stage = 8;
          g.procs.pop();   // this battle is over; the bonus battle is its own
          List<String> ex = a.args.subList(1, a.args.size());
          Battle b = new Battle(at, h, true);
          if (ex.contains("BB")) { g.need(g.canBattlefield(at.side, Inspired.Battlefield.BATTLE_BONUS), "err.noToken"); g.spend(at.side, Msg.k("bfa.BATTLE_BONUS")); b.attBonus = g.sheet(at.side).battleBonus; }
          g.push(b);
          return true;
        }
        case 11: {
          if (a.type == Action.Type.DECLINE) { stage = 12; return true; }
          if (a.type == Action.Type.SPEND && "NO_BACK".equals(a.arg(0)) && g.options.contains("BB_ASK")) { g.log("log.noBattleBack", Msg.p(g.piece(defId))); stage = 8; return true; }
          if (a.type != Action.Type.SPEND || !"BATTLE_BONUS".equals(a.arg(0))) return false;
          Piece d = g.piece(defId);
          if (!g.canBattlefield(d.side, Inspired.Battlefield.BATTLE_BONUS)) return false;
          g.spend(d.side, Msg.k("bfa.BATTLE_BONUS")); backExtra = g.sheet(d.side).battleBonus;
          stage = 12; return true;
        }
        case 14: {
          if (a.type == Action.Type.DECLINE) { stage = 6; return true; }
          if (a.type != Action.Type.SELECT_PIECE) return false;
          Piece amb = g.piece(a.intArg(0));
          if (!ambushers(g, at).contains(amb.id)) return false;
          Side s = amb.side;
          if (g.solo != null) { g.need(g.solo.mayPlayOutOfTurn(g, s, Card.AMBUSH), "err.cardNotInHand"); g.solo.playOutOfTurn(g, s, Card.AMBUSH); g.discard.add(Card.AMBUSH); }   // solo: off the display / out of the hand
          else { g.need(g.hands.get(s).contains(Card.AMBUSH), "err.cardNotInHand"); g.hands.get(s).remove(Card.AMBUSH); g.discard.add(Card.AMBUSH); g.firstStrikeDraws.add(s); }
          g.log("log.ambush", s, Msg.p(amb), Msg.p(at));
          ambusherId = amb.id; lastHex = at.hex;
          ambush = new Strike(seq, amb, at, Strike.Type.AMBUSH);
          if ("BB".equals(a.arg(1)) && g.canBattlefield(s, Inspired.Battlefield.BATTLE_BONUS)) { g.spend(s, Msg.k("bfa.BATTLE_BONUS")); ambush.extra = g.sheet(s).battleBonus; }
          stage = 15; g.push(ambush); return true;
        }
        default: return false;
      }
    }

    /**
     * Hidden hands (as CCSB and CCA UE, Mark 4 Nov 2026): the defender is asked whenever he could be holding a First
     * Strike as far as the attacker can see (copies not in the discards, in the attacker's hand or in play), so that a
     * pause never tells the attacker the defender holds one. New games only (option FS_PAUSE, set when a game starts).
     */
    private boolean respondPossible(Game g, Piece a, Piece d) {
      if (!g.options.contains("FS_PAUSE") || g.hands.get(d.side).isEmpty()) return false;
      int fs = Card.FIRST_STRIKE.count;
      for (Card c : g.discard) if (c == Card.FIRST_STRIKE) fs--;
      // copies in the attacker's hand stay unknown to the defender: counting them would tell him where they are
      // (core standards v0.202.3: "no card could answer" counts only the asked player's own hand, the discards and face-up cards)
      if (!g.options.contains("FS_SEEN")) for (Card c : g.hands.get(a.side)) if (c == Card.FIRST_STRIKE) fs--;
      if (g.played == Card.FIRST_STRIKE) fs--;
      return fs > 0;
    }
    /** The defender's choices: stand, Evade (if eligible and it has room), feigned retreat, First Strike (if in hand). */
    private List<String> responses(Game g, Piece a, Piece d) {
      List<String> o = new ArrayList<>(); o.add("STAND");
      if (canEvade(g, d, a)) o.add("EVADE");
      if (canFeign(g, d, a)) o.add("FEIGN");
      if (g.mayHold(d.side, Card.FIRST_STRIKE) && !Jaffa.ferocious(g, a)) {   // (hidden hands: while a hidden card may be one)   // JB04: never against Richard's unit
        o.add("FIRST_STRIKE");
        if (g.canBattlefield(d.side, Inspired.Battlefield.BATTLE_BONUS)) o.add("FIRST_STRIKE_BB");
      }
      return o;
    }
    private boolean canAdvance(Game g, Piece a, Hex to) {
      if (!a.kind.advances()) return false;   // Wars of the Roses artillery: no momentum
      if (Jaffa.reluctant(g, a) && g.adjacentEnemyUnit(to, a.side)) return false;   // JB04: Saladin keeps away
      if (Arsuf.marching(g, a.side)) return false;   // JB01: no momentum while marching
      if (g.occupied(to) || !Moves.enterable(g, a, to)) {
        // the unit of the city left its gate hex: the gate is stormed and stays open (rule book, City Gate)
        if (!g.occupied(to) && g.board.terrain(to) == Terrain.CITY_GATE && g.board.owner(to) != a.side) { openGate(g, to); gateStormed = true; return Moves.enterable(g, a, to); }
        return false;
      }
      Terrain here = g.board.terrain(a.hex);
      if ((here == Terrain.FORDABLE_RIVER || here == Terrain.MARSH) && a.moved > 0) return false;   // only a unit that started there advances out
      return true;
    }
    private boolean bonusAllowed(Game g, Piece a) {
      if (a.gone || Modes.mode(g, a) == Mode.HIT_RUN) return false;
      if (Arsuf.marching(g, a.side)) return false;   // JB01: no momentum attack while marching
      boolean ok = a.kind.bonusWithoutLeader() || (a.kind.foot && g.attachedLeader(a) != null && helps(g, g.attachedLeader(a), a));
      if (!ok) return false;
      Terrain t = g.board.terrain(a.hex);
      if (t == Terrain.FOREST && !a.kind.forestFighter()) return false;
      if (t == Terrain.BROKEN && a.kind.mounted()) return false;
      return true;
    }
    private void advance(Game g, Piece a, Hex to, String key) {
      Piece l = g.attachedLeader(a);
      Hex from = a.hex;
      g.noteStep(a, from, to); if (l != null) g.noteStep(l, from, to);
      a.hex = to; if (l != null) l.hex = to;
      g.log(key, Msg.p(a), from, to);
      Piece lone = g.leaderAt(to);
      if (lone != null && lone != l) g.log("log.leaderAttaches", Msg.p(lone), Msg.p(a));
      if (g.board.terrain(to) == Terrain.MARSH) marshCheck(g, a, Msg.of("roll.marsh"));
      caltrops(g, a, to);
      Moves.capture(g, a);
    }
  }

  /** A reaction pause no card could answer (core standards "Reactions: asked only when there is a real choice"; Mark,
   *  31 Dec 2026, "just follow the memoir 44 pattern"): a First Strike pause with nothing but Stand while the attacker is
   *  one no card may answer (JB04, Richard's unit). The pause itself stays, as old games recorded it; the screen answers it. */
  public static boolean noReactionCard(Game g, Decision d) {
    if (d == null || d.kind != Decision.Kind.RESPOND || d.options.size() != 1 || !"STAND".equals(d.options.get(0)) || d.msg == null || d.msg.args.length < 2 || !(d.msg.args[1] instanceof Msg.P)) return false;
    try { return Jaffa.ferocious(g, g.piece(((Msg.P) d.msg.args[1]).id)); } catch (RuntimeException e) { return false; }
  }

  /** Open hands, new games (AMB_PAUSE, from 0.0.150; core standards "Known and unknown cards", v0.203.0): the Ambush
   *  pause comes whenever an Ambush could be held as both players see it (the side has cards, and not every copy is in
   *  the discards or in play), never only when it is held, so the pause tells the advancing player nothing. */
  static boolean ambushPossible(Game g, Side s) {
    if (g.hands.get(s).isEmpty()) return false;
    int n = Card.AMBUSH.count - java.util.Collections.frequency(g.discard, Card.AMBUSH) - (g.played == Card.AMBUSH ? 1 : 0);
    return n > 0;
  }
  /** Units that may answer a Momentum Advance with the Ambush card: those next to the advanced unit. */
  static List<Integer> ambushers(Game g, Piece a) {
    List<Integer> l = new ArrayList<>();
    if (a.gone || !(g.options.contains("AMB_PAUSE") && !g.hiddenHands() && g.solo == null ? ambushPossible(g, a.side.other()) : g.mayHold(a.side.other(), Card.AMBUSH)) || Jaffa.ferocious(g, a)) return l;   // JB04: never against Richard's unit   // (hidden hands: while a hidden card may be one)
    for (Hex n : g.board.neighbours(a.hex)) { Piece u = g.unitAt(n); if (u != null && u.side != a.side) l.add(u.id); }
    return l;
  }

  // =============================================================== Evade and feigned retreat

  static boolean canEvade(Game g, Piece d, Piece a) {
    if (d.isLeader()) return false;
    boolean ok;
    switch (d.kind.evade) {
      case ALWAYS: ok = true; break;
      case FOOT_AND_HIGHER_MOUNTED: ok = a.kind.foot || a.kind.armour.compareTo(d.kind.armour) > 0; break;
      case FOOT: ok = a.kind.foot; break;
      default: ok = false;
    }
    return ok && evadeRoom(g, d);
  }
  /** An evade needs two hexes toward its own side (one is enough when it reaches a lone friendly leader). */
  static boolean evadeRoom(Game g, Piece d) {
    if (offMap(g, d) && (g.board.isBaseline(d.hex, d.side) || g.board.baselineRow(d.side) == d.hex.r - d.side.homeStep())) {   // JB06: off its baseline into the box
      if (g.board.isBaseline(d.hex, d.side)) return true;
      for (Hex h : evadeSteps(g, d, d.hex)) if (g.board.isBaseline(h, d.side)) return true;
    }
    for (Hex h : evadeSteps(g, d, d.hex)) {
      Piece l = g.leaderAt(h);
      if (l != null && l.side == d.side && l != g.attachedLeader(d)) return true;
      if (!evadeSteps(g, d, h).isEmpty()) return true;
    }
    return false;
  }
  /**
   * Feigned retreat (Expansion #1): a Mid-Eastern light (bow) cavalry unit able to Evade, attacked in Close Combat by a
   * Crusader medium or heavy class cavalry unit, may feign retreat when it can retreat its full four hexes.
   */
  static boolean canFeign(Game g, Piece d, Piece a) {
    if (d.isLeader() || !(g.scenario.option("FEIGN", d.side) || (d.kind == Kind.LBC && g.scenario.option("FEIGN_LBC", d.side)))) return false;   // 111: Turkish light bow cavalry with the Fatimids
    if (!(d.kind == Kind.LC || d.kind == Kind.LBC) || !a.kind.mounted() || a.kind.weight == Weight.LIGHT) return false;
    if (!canEvade(g, d, a)) return false;
    return reach(g, d, d.hex, 4) >= 4;
  }
  /** Hexes an evading (or retreating) unit may step to from h: one row nearer its own side, empty or a lone friendly leader. */
  static List<Hex> evadeSteps(Game g, Piece u, Hex h) {
    List<Hex> l = new ArrayList<>();
    Piece led = g.attachedLeader(u);
    List<Hex> rp = g.scenario.rally.get(u.side);
    int near = Integer.MAX_VALUE; if (rp != null) for (Hex r : rp) near = Math.min(near, Board.distance(h, r));
    for (Hex n : rp != null ? g.board.neighbours(h) : g.board.rearNeighbours(h, Walaja.home(u))) {
      if (rp != null) { boolean closer = false; for (Hex r : rp) if (Board.distance(h, r) == near && Board.distance(n, r) < near) closer = true; if (!closer) continue; }   // 2C04: toward the closest rally point
      if (!Moves.enterable(g, u, n) || g.unitAt(n) != null) continue;
      Piece ld = g.leaderAt(n);
      if (ld != null && (ld.side != u.side || (led != null && ld != led))) continue;
      l.add(n);
    }
    return l;
  }

  // =============================================================== a strike: one roll of battle dice

  static final class Strike implements Game.Proc {
    enum Type { RANGED, CLOSE, BONUS, BATTLE_BACK, FIRST_STRIKE, EVADE, FEIGN, PARTHIAN, AMBUSH }
    final Seq seq; final int att, def; final Type type;
    int stage, flags, ignored, maxIgnore, minIgnore, hitsDone, extra; boolean braveryOffered, bravery, duelAsked;
    boolean fallAsked, fallYes; int[] pend; Game.Roll pendRoll; List<Face> pendFaces; boolean pendBack;   // MS02 Fall Back
    Hex defHex;

    Strike(Seq seq, Piece a, Piece d, Type t) { this.seq = seq; att = a.id; def = d.id; type = t; }
    boolean close() { return type != Type.RANGED && type != Type.PARTHIAN; }
    /** Only the defender's own symbol hits (Evade, feigned retreat, Parthian Shot). */
    boolean symbolsOnly() { return type == Type.EVADE || type == Type.FEIGN || type == Type.PARTHIAN; }
    /** The faces that would hit (Click to Roll's preview; the same set as the roll's results summary, hitsOn). */
    List<Face> hitFaces(Game g) {
      Piece a = g.piece(att), d = g.piece(def);
      List<Face> r = new ArrayList<>();
      if (d.isLeader()) { r.add(Face.LEADER); return r; }
      for (Face f : Face.values()) if (f.weight() != null && f.weight() == d.kind.weight) r.add(f);
      if (symbolsOnly()) return r;
      if ((close() ? swordsHitCC(g, a) : rangedSwords(g, a, d)) && !Elephant.is(d)) r.add(Face.SWORD);
      if (close() && leaderHelmets(g, a)) r.add(Face.LEADER);
      return r;
    }

    @Override public Decision run(Game g) {
      Piece a = g.piece(att), d = g.piece(def);
      switch (stage) {
        case 0: {
          if (!duelAsked && !a.gone && !d.gone && Norse.duelApplies(g, this, a, d)) { duelAsked = true; g.push(new Norse.Duel(g.attachedLeader(a), g.attachedLeader(d))); return null; }   // VIK12: Personal Combat first
          stage = 1;
          if (a.gone || d.gone) { stage = 9; return null; }
          defHex = d.hex;
          int n = dice(g, a, d);
          if (n <= 0) { g.log("log.noDice", Msg.p(a)); stage = 9; return null; }
          Mode am = Modes.mode(g, a), dm = Modes.mode(g, d);
          if (a.side == g.active && (type == Type.CLOSE || type == Type.EVADE || type == Type.FEIGN)) a.initialDone = true;
          List<Face> faces = g.rollDice(n);
          if (close() && !symbolsOnly() && Elephant.is(a) && !d.isLeader()) Elephant.reroll(g, a, d, faces);   // MS04: the elephant rerolls its swords
          if (a.kind == Kind.ART && !d.isLeader() && g.scenario.option("WOTR") && Wotr.misfireCheck(g, a, faces)) {   // the cannon burst
            if (a.gone || g.phase == Phase.OVER) { stage = 9; return null; }
          }
          int swordIgnore = !d.isLeader() && close() ? swordIgnores(g, a, d) : 0, swordIgnore0 = swordIgnore, leaderFaces = 0;
          int swordHits = 0, weightHits = 0, leaderHits = 0; flags = 0;
          boolean helmetsHit = close() && !d.isLeader() && leaderHelmets(g, a);
          boolean swords = !d.isLeader() && (close() ? swordsHitCC(g, a) : rangedSwords(g, a, d));
          // Battle Back against special actions: Hit & Run (only symbols and leaders), Berserk (flags are swords), Divine Light (flags ignored)
          boolean backVsHitRun = type == Type.BATTLE_BACK && dm == Mode.HIT_RUN;
          boolean flagsAreSwords = type == Type.BATTLE_BACK && dm == Mode.BERSERK;
          boolean flagsIgnored = (type == Type.BATTLE_BACK && (dm == Mode.DIVINE || backVsHitRun));
          boolean leaderHit = false, fierceSaved = false;
          // Shield Wall (Norse invasions): a supported foot unit of the side that played it ignores 1 symbol hit in each attack on it
          int shield = !d.isLeader() && d.side != g.active && a.side == g.active && g.shieldWall(d.side) && d.kind.foot && supported(g, d) ? 1 : 0, shield0 = shield;
          for (Face f : faces) {
            if (d.isLeader()) { if (f == Face.LEADER) { if (close() && Jaffa.ferocious(g, d) && !fierceSaved) { fierceSaved = true; continue; } leaderHit = true; } continue; }   // JB04: Richard alone cancels a helmet
            if (symbolsOnly()) { if (f.weight() == d.kind.weight) { if (shield > 0) { shield--; continue; } weightHits++; } continue; }
            if (f.weight() != null) { if (f.weight() == d.kind.weight) { if (shield > 0) { shield--; continue; } weightHits++; } continue; }
            Face ff = (f == Face.FLAG && flagsAreSwords) ? Face.SWORD : f;
            if (ff == Face.SWORD) {
              if (backVsHitRun || !(swords || flagsAreSwords) || Elephant.is(d)) continue;   // MS04: an elephant ignores swords
              if (swordIgnore > 0) { swordIgnore--; continue; }
              swordHits++;
            } else if (ff == Face.LEADER) { if (helmetsHit) leaderHits++; else leaderFaces++; }
            else if (ff == Face.FLAG && !flagsIgnored) flags++;
          }
          Game.Roll r = g.showRoll(a.side, Msg.of(rollTitle(), Msg.p(a), Msg.p(d)), faces, d.id);
          {   // results summary: the faces that could score for this roll (before armour, stature and capped losses)
            Set<Face> hf = EnumSet.noneOf(Face.class);
            if (d.isLeader()) hf.add(Face.LEADER);
            else {
              for (Face f : Face.values()) if (f.weight() != null && f.weight() == d.kind.weight) hf.add(f);
              if (!symbolsOnly()) {
                if (!backVsHitRun && (swords || flagsAreSwords) && !Elephant.is(d)) hf.add(Face.SWORD);
                if (flagsAreSwords && !backVsHitRun) hf.add(Face.FLAG);
                if (helmetsHit) hf.add(Face.LEADER);
              }
            }
            r.hitsOn(hf); r.flags = d.isLeader() || symbolsOnly() ? -1 : flags;
          }
          if (d.isLeader()) {
            g.log("log.rollLeader", Msg.p(a), Msg.dice(faces), Msg.p(d));
            if (leaderHit) { r.result = Msg.of("result.leaderHit"); stage = 9; casualty(g, d); return null; }
            r.result = Msg.of("result.leaderMissed");
            stage = 9; g.push(new LeaderEvade(d.id)); return null;
          }
          if (!fallAsked && swordHits > 0 && Walaja.fallBack(g, this, d)) {   // MS02 Fall Back: the owner may take a sword as a flag
            fallAsked = true; stage = 4; pendRoll = r; pendFaces = faces; pendBack = backVsHitRun;
            pend = new int[] { weightHits, swordHits, leaderHits, leaderFaces, shield0, shield, swordIgnore0, swordIgnore };
            Decision dd = g.dec(Decision.Kind.BONUS_DIE, d.side, "prompt.fallBack", Msg.p(d));
            dd.options.add("FALLBACK"); dd.canDecline = true; dd.subject = d.id; dd.pieces.add(d.id);
            return dd;
          }
          return afterRoll(g, a, d, r, faces, backVsHitRun, weightHits, swordHits, leaderHits, leaderFaces, shield0, shield, swordIgnore0, swordIgnore);
        }
        case 4: {   // MS02: answered Fall Back
          if (pend == null) return null;
          int[] v = pend; pend = null;
          if (fallYes) { v[1]--; flags++; g.log("log.fallBack", Msg.p(d)); pendRoll.flags = flags; }
          return afterRoll(g, a, d, pendRoll, pendFaces, pendBack, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7]);
        }
        case 5: {
          if (g.phase == Phase.OVER || d.gone) { stage = 9; return null; }
          if (type == Type.EVADE) {
            stage = 9;
            g.push(new EvadeMove(d.id));
            if (d.kind.parthian() && !d.noRanged) {   // JB02: no Parthian Shot once out of arrows
            g.log("log.parthian", Msg.p(d), Msg.p(a)); g.push(new Strike(seq, d, a, Type.PARTHIAN)); }   // the shot comes before the evade move
            return null;
          }
          if (type == Type.FEIGN) { stage = 9; g.push(new Retreat(seq, d.id, 4, true)); return null; }
          if (flags == 0) { stage = 9; return null; }
          boolean berserk = Modes.mode(g, a) == Mode.BERSERK && type != Type.BATTLE_BACK;
          boolean gunFire = !close() && a.kind.gunpowder();   // flags from artillery and hand gunner fire may not be ignored
          maxIgnore = berserk || gunFire ? 0 : Math.min(flags, bolster(g, a, d));
          boolean canBrave = !berserk && !gunFire && g.canBattlefield(d.side, Inspired.Battlefield.BRAVERY) && maxIgnore < flags;
          boolean braveSpent = !canBrave && !berserk && !gunFire && maxIgnore < flags && g.waived(d.side, () -> g.canBattlefield(d.side, Inspired.Battlefield.BRAVERY));
          stage = 2;
          // games from 0.0.69 (AUTO_IGNORE; as CCN, Mark 29 Dec 2026): when the unit may ignore every flag and retreating
          // would cost it a block (its way out is blocked, in part or in full), it ignores them without asking; with no room
          // to retreat at all, it ignores all it may (each flag kept costs a block either way) unless Bravery is offered. Not
          // in a game steered by a classic log (its player chose: the question is asked and the log answers).
          // Core FlagIgnore decides (standard "Flags a blocked retreat would cost are ignored by themselves", v0.132.0);
          // Bravery only matters while some flags could not be ignored for free.
          if (maxIgnore > 0 && offMap(g, d)) { /* JB06: a retreat off the baseline goes to the box on a die roll, not a block: the player chooses */ }
          else if (maxIgnore > 0 && g.option(FEWEST_IGNORE)) {
            // games from 0.0.98 (Mark's ruling, 29 Dec 2026; core FlagIgnore.fewest, v0.152.0): the unit ignores, without
            // asking, the fewest of its free flags (support, a leader, the unit itself, terrain) that lose no more blocks
            // than ignoring them all, then retreats as far as is free. Where a full retreat costs nothing, ignoring is the
            // player's choice; Bravery (spent) is always theirs, so its offer keeps the question.
            int[] lost = new int[maxIgnore + 1];
            if (!g.steering) for (int k = 0; k <= maxIgnore; k++) { int need = (flags - k) * d.retreat(); lost[k] = need <= 0 ? 0 : Math.min(d.blocks, need - reach(g, d, d.hex, need)); }
            int auto = ccue.engine.FlagIgnore.fewest(lost, false, g.steering);   // Bravery is spent: never automatic
            // core v0.153.0 ("beyond that, any ignoring is voluntary"): could it ignore more (free flags or Bravery)? Then
            // ask at once, the automatic flags the least it may choose
            int mayIgnore = Math.min(flags, canBrave ? (g.sheet(d.side).bravelyAll ? flags : maxIgnore + 1) : maxIgnore);
            if (auto != ccue.engine.FlagIgnore.ASK && auto > 0 && ccue.engine.FlagIgnore.askForMore(auto, mayIgnore)) {
              minIgnore = auto;
              Decision dd = g.dec(Decision.Kind.IGNORE_FLAGS, d.side, "prompt.ignoreFlags", Msg.p(d), flags, maxIgnore);
              dd.max = maxIgnore; dd.min = Math.min(auto, maxIgnore); dd.subject = d.id;
              if (canBrave) dd.options.add("BRAVERY"); else if (braveSpent) dd.spent.add("BRAVERY");
              return dd;
            }
            if (auto != ccue.engine.FlagIgnore.ASK && auto >= flags) { ignored = flags; stage = 9; g.log("log.autoIgnore", Msg.p(d), flags); return null; }
            if (auto != ccue.engine.FlagIgnore.ASK && auto > 0) { ignored = auto; stage = 3; g.log("log.autoIgnore", Msg.p(d), auto); return run(g); }
          } else if (maxIgnore > 0 && g.option(AUTO_IGNORE)) {
            int need = flags * d.retreat(), reach = g.steering ? need : reach(g, d, d.hex, need);
            int auto = ccue.engine.FlagIgnore.auto(flags, maxIgnore, reach < need, canBrave && maxIgnore < flags, g.steering);
            if (auto >= flags) { ignored = flags; stage = 9; g.log("log.autoIgnore", Msg.p(d), flags); return null; }
            if (auto > 0) { ignored = auto; stage = 3; g.log("log.autoIgnore", Msg.p(d), auto); return run(g); }
          }
          if (maxIgnore > 0 || canBrave) {
            Decision dd = g.dec(Decision.Kind.IGNORE_FLAGS, d.side, "prompt.ignoreFlags", Msg.p(d), flags, maxIgnore);
            dd.max = maxIgnore; dd.subject = d.id;
            if (canBrave) dd.options.add("BRAVERY"); else if (braveSpent) dd.spent.add("BRAVERY");
            return dd;
          }
          ignored = 0; stage = 3; return run(g);
        }
        case 3: {
          int accepted = flags - ignored;
          stage = 9;
          if (accepted <= 0) { if (ignored > 0) g.log("log.ignoresFlags", Msg.p(d), ignored); return null; }
          int hexes = accepted * d.retreat();
          if (ignored > 0) g.log("log.ignoresFlags", Msg.p(d), ignored);
          g.push(new Retreat(seq, d.id, hexes, false));
          if (Elephant.is(d)) Elephant.rampage(g, seq, d);   // MS04: the elephant rampages before it retreats
          return null;
        }
        default: return null;
      }
    }
    /** The roll's hits and flags applied (after the defender's choices about them). */
    Decision afterRoll(Game g, Piece a, Piece d, Game.Roll r, List<Face> faces, boolean backVsHitRun, int weightHits, int swordHits, int leaderHits, int leaderFaces, int shield0, int shield, int swordIgnore0, int swordIgnore) {
      int cancel = close() && !symbolsOnly() ? (Jaffa.ferocious(g, d) ? 2 : Arsuf.cancels(g, d)) : 0;   // JB04 Richard; JB01 Richard (sword or helmet), Saladin (helmet)
      if (cancel == 2 && swordHits + leaderHits > 0) { if (swordHits > 0) swordHits--; else leaderHits--; g.log("log.ferocity", Msg.p(g.attachedLeader(d))); }
      else if (cancel == 1 && leaderHits > 0) { leaderHits--; g.log("log.ferocity", Msg.p(g.attachedLeader(d))); }
      int hits = weightHits + swordHits + leaderHits;
      r.result = Msg.of("result.hits", hits, flags);
      g.log("log.roll", Msg.p(a), Msg.dice(faces), hits, flags);
      // why a rolled symbol did not count, in plain words (Mark's test report 210, 29 Dec 2026)
      if (leaderFaces > 0 && close() && !symbolsOnly() && !backVsHitRun) {
        Piece king = royalNear(g, a);
        g.log(king != null ? "log.why.noLeaderKing" : "log.why.noLeader", leaderFaces, Msg.p(a));
      }
      if (shield0 > shield) g.log("log.why.shieldWall", Msg.p(d));
      List<String> why = swordIgnoreReasons(g, a, d);
      for (int i = 0; i < swordIgnore0 - swordIgnore && i < why.size(); i++) g.log("log.why.sword." + why.get(i), Msg.p(d));
      Piece led = g.attachedLeader(d);
      boolean relic = d.relic;
      int lost = g.removeBlocks(d, hits, null);
      hitsDone = lost;
      if (g.phase == Phase.OVER) { stage = 9; return null; }
      if (relic && lost > 0 && close()) relicCheck(g, d, d.gone);
      if (g.phase == Phase.OVER) { stage = 9; return null; }
      if (d.gone) {
        if (led != null) leaderCheck(g, seq, led, true);
        stage = 9; return null;
      }
      stage = 5;
      if (lost > 0 && led != null) { int before = g.procs.size(); leaderCheck(g, seq, led, false); if (g.procs.size() > before) return null; }   // the check waits for its roll
      return run(g);
    }
    @Override public boolean accept(Game g, Action a) {
      if (stage == 4 && pend != null) {   // MS02 Fall Back
        if (a.type == Action.Type.DECLINE) { fallYes = false; return true; }
        if (a.type == Action.Type.SPEND && "FALLBACK".equals(a.arg(0))) { fallYes = true; return true; }
        return false;
      }
      if (stage != 2 || a.type != Action.Type.IGNORE_FLAGS) return false;
      int n = a.intArg(0);
      Piece d = g.piece(def);
      int max = maxIgnore;
      if ("BRAVERY".equals(a.arg(1))) {
        if (!g.canBattlefield(d.side, Inspired.Battlefield.BRAVERY)) return false;
        g.spend(d.side, Msg.k("bfa.BRAVERY"));
        max = g.sheet(d.side).bravelyAll ? flags : Math.min(flags, maxIgnore + 1);
      }
      if (n < minIgnore || n > max) return false;   // never fewer than the flags it ignores by itself
      ignored = n; stage = 3; return true;
    }
    private String rollTitle() {
      switch (type) {
        case RANGED: return "roll.ranged"; case BATTLE_BACK: return "roll.battleBack"; case FIRST_STRIKE: return "roll.firstStrike";
        case EVADE: return "roll.evade"; case BONUS: return "roll.bonus"; case FEIGN: return "roll.feign"; case PARTHIAN: return "roll.parthian";
        case AMBUSH: return "roll.ambush";
        default: return "roll.close";
      }
    }

    /** Battle dice for this strike (rule book: unit dice, terrain maximum; then card and token dice add to the maximum). */
    int dice(Game g, Piece a, Piece d) {
      Terrain ta = g.board.terrain(a.hex), td = g.board.terrain(d.hex);
      int n;
      if (type == Type.PARTHIAN) n = 2;
      else if (!close() && a.kind == Kind.ART) n = Board.distance(a.hex, d.hex) <= 2 ? 2 : 1;   // Wars of the Roses artillery: 2 dice at 2 hexes, 1 at 3 to 6
      else if (!close()) n = a.kind.crossbow() || a.kind == Kind.LHG ? 2 : a.francisca ? 1 : a.moved == 0 ? 2 : 1;   // Tours: the francisca, 1 die
      else if (a.kind == Kind.EL) n = d.isLeader() ? 1 : d.kind.cc;   // MS04: an elephant battles with the defender's dice, one against a lone leader
      else n = a.kind.cc + (a.kind == Kind.W && seq.full(a) ? 1 : 0);
      if (!close() && type == Type.RANGED && rainOfArrows(g, a) && (Board.distance(a.hex, d.hex) > a.kind.range || !los(g, a.hex, d.hex))) n = 1;   // MS05: the indirect shot
      int cap = 99;
      if (type != Type.PARTHIAN) {
        if (close()) {
          if (ta == Terrain.HILL) cap = Math.min(cap, a.kind.foot ? 3 : 2);
          else if (td == Terrain.HILL) cap = Math.min(cap, 2);
          if (ta == Terrain.FOREST || td == Terrain.FOREST) cap = Math.min(cap, 2);
          if ((ta == Terrain.FORDABLE_RIVER || td == Terrain.FORDABLE_RIVER) && !g.scenario.option("FORD_NO_COMBAT")) cap = Math.min(cap, 2);   // VIK12: the ford has no combat effects
          if (ta == Terrain.MARSH || td == Terrain.MARSH) cap = Math.min(cap, 2);
          if (ta == Terrain.BRIDGE || td == Terrain.BRIDGE) cap = Math.min(cap, 2);
          if (Moves.wall(g, a.hex) || Moves.wall(g, d.hex)) cap = Math.min(cap, 2);   // London: into or out of a scalable wall
        } else {
          if (td == Terrain.FOREST) cap = Math.min(cap, 1);
          if ((ta == Terrain.FORDABLE_RIVER && !g.scenario.option("FORD_NO_COMBAT")) || ta == Terrain.MARSH || ta == Terrain.BRIDGE) cap = Math.min(cap, 1);
          if (td == Terrain.FORDABLE_RIVER && !g.scenario.option("FORD_NO_COMBAT")) cap = Math.min(cap, 2);
        }
        if (ta == Terrain.BROKEN || td == Terrain.BROKEN) cap = Math.min(cap, 2);
        if (td == Terrain.CAMP) cap = Math.min(cap, 2);
        if (ta == Terrain.CAMP) cap = Math.min(cap, Arsuf.ownCamp(g, a.hex, a.side) ? 3 : 2);   // JB01: the ruins, a camp for both
      }
      n = Math.min(n, cap);
      // dice that add to the maximum: the card or action played, tokens, a relic
      Mode m = Modes.mode(g, a), dm = Modes.mode(g, d);
      boolean own = a.side == g.active && (type == Type.CLOSE || type == Type.BONUS || type == Type.RANGED || type == Type.EVADE || type == Type.FEIGN);
      if (own) {
        if (close() && type != Type.BONUS && !a.initialDone && !(m == Mode.CHARGE && (a.noCharge || g.scenario.option("STREAM") && g.board.terrain(a.hex) == Terrain.FORDABLE_RIVER))) n += Modes.initialCloseBonus(g, a, m);
        if (!close() && a.kind != Kind.ART) n += Modes.rangedBonus(g, a, m);   // artillery gains no ranged dice from inspired actions
        n += a.extraDice;   // Cry Havoc
        if (g.effective == Card.LEADERS && !g.oneUnitChoice && a.ordered && g.attachedLeader(a) != null) n += 1;
        if (m == Mode.BERSERK) n += 1;
      }
      if (close() && a.relic) n += 1;
      if (type == Type.AMBUSH) n += 2;
      if (type == Type.BATTLE_BACK && dm == Mode.DIVINE) n -= 2;
      if (type == Type.BATTLE_BACK && a.kind == Kind.A && g.scenario.option("AUX_BATTLEBACK", a.side)) n += 1;   // Norse invasions: auxilia battle back with 1 extra die
      if (close() && type != Type.BONUS && g.scenario.option("FREE_BONUS", a.side) && g.attachedLeader(a) != null) n += g.sheet(a.side).battleBonus;   // Mu'tah: Battle Bonus with an attached leader, free
      n += extra;   // Battle Bonus, Shower Shooting
      if (g.wagonAt(a.hex) != null) n -= 1;   // 2C05: a unit sharing its hex with a baggage wagon rolls one die fewer
      if (!a.isLeader() && (type == Type.CLOSE || type == Type.BONUS || type == Type.BATTLE_BACK || type == Type.FIRST_STRIKE) && Jaffa.ferocious(g, a)) n += 1;   // JB04: Richard's ferocity
      if (type == Type.RANGED && Arsuf.ruins(g, d.hex)) n = 1;   // JB01: into the ruins, exactly one die
      return Math.max(0, n);
    }
    /** Hits on swords in Ranged Combat: crossbows; Wars of the Roses hand gunners, and longbows (light bow infantry) against cavalry. */
    private boolean rangedSwords(Game g, Piece a, Piece d) {
      if (a.kind.crossbow() && Arsuf.ruins(g, d.hex)) return false;   // JB01: no crossbow swords into the ruins
      if (a.kind.crossbow() || a.kind == Kind.LHG) return true;
      return a.kind == Kind.LB && d.kind != null && d.kind.mounted() && g.scenario.option("WOTR");
    }
    /** Hits on swords in Close Combat: units with a sword hit; light cavalry in Crusades battles. */
    private boolean swordsHitCC(Game g, Piece a) { return a.kind.swordsCC || (a.kind == Kind.LC && g.scenario.crusadesEra()); }
    /** Superior armour class (first sword from a lower class) and superior stature (cavalry against foot); at most two. */
    private int swordIgnores(Game g, Piece a, Piece d) {
      int n = 0;
      if (d.kind.armour.compareTo(a.kind.armour) > 0 && d.kind != Kind.ART && !g.scenario.option("NO_ARMOUR", d.side)) n++;   // artillery never ignores a sword for its armour; NO_ARMOUR:SIDE surprised (VIK07, BYZ07)
      if (stakes(g, d)) n++;
      if (Moves.wall(g, d.hex)) n++;   // London: a defender on a scalable wall ignores a sword
      if (!g.scenario.crusadesEra() && d.kind.mounted() && a.kind.foot) n++;
      if (rampartCover(g, a, d)) n++;   // Kleidion: foot behind a rampart
      if (chained(g, d)) n++;   // MS01: the Strength of Chains
      return Math.min(2, n);
    }
    /** The reasons swordIgnores counts, in its order (armour, stakes, wall, stature), capped as it is. */
    private List<String> swordIgnoreReasons(Game g, Piece a, Piece d) {
      List<String> l = new ArrayList<>();
      if (d.kind.armour.compareTo(a.kind.armour) > 0 && d.kind != Kind.ART && !g.scenario.option("NO_ARMOUR", d.side)) l.add("armour");
      if (stakes(g, d)) l.add("stakes");
      if (Moves.wall(g, d.hex)) l.add("wall");
      if (!g.scenario.crusadesEra() && d.kind.mounted() && a.kind.foot) l.add("stature");
      if (rampartCover(g, a, d)) l.add("rampart");
      if (chained(g, d)) l.add("chains");
      return l.size() > 2 ? l.subList(0, 2) : l;
    }
    /** A royal (King Henry VI) with the attacker or next to it: he counts as no leader for leader symbols. */
    private Piece royalNear(Game g, Piece a) {
      Piece k = g.royalAt(a.hex); if (k != null && k.side == a.side) return k;
      for (Hex n : g.board.neighbours(a.hex)) { k = g.royalAt(n); if (k != null && k.side == a.side) return k; }
      return null;
    }
    /** Hits on leader helmets: a friendly leader attached or adjacent; the Military Orders always. */
    private boolean leaderHelmets(Game g, Piece a) {
      if (a.kind.militaryOrder()) return true;
      Piece al = g.attachedLeader(a);
      if (al != null && !al.family && helps(g, al, a)) return true;   // VIK11: the family block gives no hits on leader symbols
      for (Hex n : g.board.neighbours(a.hex)) { Piece l = g.leaderAt(n); if (l != null && l.side == a.side && !l.family && helps(g, l, a)) return true; }
      return false;
    }
    /** Flags the target may ignore (rule book, Bolster Morale; Expansion #1 units and relic): cumulative. */
    private int bolster(Game g, Piece a, Piece d) {
      int n = 0;
      Piece led = g.attachedLeader(d);
      Piece king = g.royalAt(d.hex);
      if ((led != null && helps(g, led, d)) || (king != null && king.side == d.side)) n++;   // Wars of the Roses: King Henry counts as a leader with his own side's unit
      if (supported(g, d)) n++;
      Terrain t = g.board.terrain(d.hex);
      if (t == Terrain.CAMP && Arsuf.ownCamp(g, d.hex, d.side)) n++;   // JB01: the ruins, a camp for both
      if ((d.kind == Kind.K || d.kind == Kind.TK || d.kind == Kind.HK) && d.blocks >= 2 && g.scenario.option("FOOT_KNIGHT_FLAGS2", d.side)) n++;   // JB01: foot knights ignore 2 flags
      if (t == Terrain.BRIDGE && d.kind.foot) n++;
      if (d.kind == Kind.W && seq.full(d)) n++;
      if (d.kind == Kind.K || d.kind == Kind.TK || d.kind == Kind.HK) n++;
      if (d.kind == Kind.HKC && seq.full(d)) n++;
      if (d.kind == Kind.THKC || d.kind == Kind.HHKC) n++;
      boolean relic = d.relic;
      for (Hex h : g.board.neighbours(d.hex)) { Piece u = g.unitAt(h); if (u != null && u.side == d.side && u.relic) relic = true; }
      if (relic) n++;
      if (g.scenario.flagZone.get(d.hex) == d.side) n++;   // 017: inside the walls
      if (stakes(g, d)) n++;   // Blore Heath: archers behind stakes
      if (Moves.wall(g, d.hex)) n++;   // London: a defender on a scalable wall ignores a flag
      if (d.mark != null && g.scenario.option("MARK_FLAG_" + d.mark)) n++;   // Second St Albans: the Scots mercenaries ignore one flag
      if (g.scenario.option("EXTRA_FLAG", d.side)) n++;   // Ajnadayn: Zeal, one more flag for every unit
      if (g.scenario.option("FREE_BRAVERY", d.side) && leaderBeside(g, d)) n++;   // Mu'tah: Bravery without cost next to a leader
      if (rampartCover(g, a, d)) n++;   // Kleidion: foot behind a rampart
      if (chained(g, d)) n = Math.min(n + 1, 2);   // MS01: the Strength of Chains, at most 2 flags from one attack
      return n;
    }
  }

  /** Ancients ramparts (Kleidion: "the wall is rampart"): a foot unit attacked across a forward rampart side ignores one
   *  sword and one flag (in Ranged Combat, the side towards the attacker). */
  static boolean rampartCover(Game g, Piece a, Piece d) {
    if (d.isLeader() || !d.kind.foot || d.hex == null || a.hex == null || !g.board.hasRamparts(d.hex)) return false;
    if (Board.distance(a.hex, d.hex) == 1) return g.board.rampartsBetween(d.hex, a.hex);
    Hex best = null; int bd = 99;
    for (Hex n : g.board.neighbours(d.hex)) { int dd = Board.distance(n, a.hex); if (dd < bd) { bd = dd; best = n; } }
    return best != null && g.board.rampartsBetween(d.hex, best);
  }
  /** MS01, the Strength of Chains (CHAINS:SIDE): that side's foot unit next to another of its foot units. */
  static boolean chained(Game g, Piece d) {
    if (d.isLeader() || !d.kind.foot || d.hex == null || !g.scenario.option("CHAINS", d.side)) return false;
    for (Hex n : g.board.neighbours(d.hex)) { Piece u = g.unitAt(n); if (u != null && u.side == d.side && u.kind.foot) return true; }
    return false;
  }
  /** A friendly leader with the unit or next to it (Mu'tah, FREE_BRAVERY). */
  static boolean leaderBeside(Game g, Piece d) {
    if (g.attachedLeader(d) != null && helps(g, g.attachedLeader(d), d)) return true;
    for (Hex n : g.board.neighbours(d.hex)) { Piece l = g.leaderAt(n); if (l != null && l.side == d.side && helps(g, l, d)) return true; }
    return false;
  }
  /** JB06 (OFFMAP:SIDE): that side's units and leaders retreat and evade off their baseline into the off-map box. */
  static final String BOX = "BOX";
  static boolean offMap(Game g, Piece p) { return p.hex != null && g.scenario.option("OFFMAP", p.side) && g.scenario.reserve(BOX) != null; }
  /** A unit leaving by its baseline: one die, a sword eliminates it (the enemy's banner); otherwise it waits in the box at
   *  full strength, its leader with it. A leader is never lost going off. */
  static void toBox(Game g, Piece u) {
    Piece l = g.attachedLeader(u);
    List<Face> f = g.rollDice(1);
    boolean lost = f.get(0) == Face.SWORD;
    Game.Roll r = g.showRoll(u.side, Msg.of("roll.offMap", Msg.p(u)), f, -1);
    r.hitsOn(EnumSet.of(Face.SWORD)); r.result = Msg.of(lost ? "result.offMapLost" : "result.offMapSafe");
    if (l != null) { l.hex = null; l.reserve = BOX; l.boxWith = lost ? 0 : u.id; }
    if (lost) { g.log("log.offMapLost", Msg.p(u)); g.removeBlocks(u, u.blocks, null); if (l != null) g.log("log.leaderToBox", Msg.p(l)); return; }
    u.blocks = Math.max(u.blocks, u.startBlocks); u.hex = null; u.reserve = BOX;
    g.log("log.toBox", Msg.p(u));
  }
  /** JB02 (ALLY_LEADER_<mark>): a leader marked <mark> (Leo I of Armenia) gives leader support only to units with the same mark. */
  static boolean helps(Game g, Piece l, Piece u) { if (Elephant.is(u)) return false;   // MS04: no benefit from leaders
    return l == null || l.mark == null || !g.scenario.option("ALLY_LEADER_" + l.mark) || l.mark.equals(u.mark); }

  /** Supported (rule book, Bolster Morale): two or more friendly units next to it (a lone leader counts as one for a unit
   *  without its own leader; Wars of the Roses: King Henry, Queen Margaret). Also Boar's Snout and Shield Wall. */
  static boolean supported(Game g, Piece d) {
    if (d.isLeader() || d.hex == null || Elephant.is(d)) return false;   // MS04: an elephant has no support
    Piece led = g.attachedLeader(d);
    int sup = 0;
    for (Hex h : g.board.neighbours(d.hex)) {
      Piece u = g.unitAt(h), l = g.leaderAt(h);
      if (u != null && u.side == d.side) sup++;
      else if (u == null && l != null && l.side == d.side && led == null && helps(g, l, d)) sup++;   // a lone leader supports a unit without its own leader
      else if (u == null && l == null && led == null && g.royalAt(h) != null && g.royalAt(h).side == d.side) sup++;
    }
    if (led == null) for (Piece q : g.pieces) {   // Tewkesbury: Queen Margaret supports every friendly unit in her section(s) as if adjacent
      if (!q.queen || q.gone || q.hex == null || q.side != d.side || g.board.adjacent(q.hex, d.hex)) continue;
      EnumSet<Board.Section> qs = g.board.screenSections(q.hex); qs.retainAll(g.board.screenSections(d.hex));
      if (!qs.isEmpty()) { sup++; break; }
    }
    return sup >= 2;
  }

  /** Blore Heath (STAKES:SIDE): that side's light bow infantry on broken ground are behind stakes (one sword in Close Combat, one flag). */
  static boolean stakes(Game g, Piece d) {
    return d.kind == Kind.LB && g.board.terrain(d.hex) == Terrain.BROKEN && g.scenario.option("STAKES", d.side);
  }

  // =============================================================== relics

  /** Lost Relic Check (Expansion #1): the opponent rolls; two swords on two dice (one sword on one die when the unit is eliminated). */
  static void relicCheck(Game g, Piece d, boolean eliminated) {
    List<Face> f = g.rollDice(eliminated ? 1 : 2);
    int swords = 0; for (Face x : f) if (x == Face.SWORD) swords++;
    boolean lost = eliminated ? swords >= 1 : swords >= 2;
    Game.Roll r = g.showRoll(d.side.other(), Msg.of("roll.relic", Msg.p(d)), f, d.id).hitsOn(EnumSet.of(Face.SWORD));
    g.log("log.relicCheck", Msg.p(d), Msg.dice(f));
    if (!lost && !eliminated) { r.result = Msg.of("result.relicKept"); return; }
    r.result = Msg.of(lost ? "result.relicLost" : "result.relicGone");
    d.relic = false; g.relicLost.add(d.side);
    if (lost) {
      g.log("log.relicLost", d.side);
      if (g.tokens(d.side) > 0) { g.tokens.put(d.side, 0); g.log("log.tokensLost", d.side); }
      g.gainBanner(d.side.other(), Msg.of("banner.relic"));
    } else g.log("log.relicRemoved", d.side);
  }

  // =============================================================== leader casualty checks

  /** Attached leader: two dice (two helmets hit) when his unit loses blocks; one die (a helmet) when it is eliminated. */
  static void leaderCheck(Game g, Seq seq, Piece l, boolean unitEliminated) {
    if (l == null || l.gone) return;
    if (!unitEliminated && seq != null && !seq.checked.add(l.id)) return;
    // one leader casualty check per combat sequence: a leader already checked just evades when his unit goes
    if (unitEliminated && seq != null && !seq.checked.add(l.id)) { if (g.phase != Phase.OVER) g.push(new LeaderEvade(l.id)); return; }
    if (g.phase != Phase.OVER) { LeaderCheck c = new LeaderCheck(l.id, unitEliminated); c.close = seq != null && !seq.ranged; g.push(c); }
  }
  /** A leader casualty check waits for its roll, made by the other side (Mark, 3 Nov 2026), by a button or a click on the leader. */
  static final class LeaderCheck implements Game.Proc {
    final int leader; final boolean unitEliminated; boolean asked, close;
    LeaderCheck(int leader, boolean unitEliminated) { this.leader = leader; this.unitEliminated = unitEliminated; }
    @Override public Decision run(Game g) {
      Piece l = g.piece(leader);
      if (asked || l.gone) return null;
      Decision d = g.dec(Decision.Kind.LEADER_CHECK, l.side.other(), unitEliminated ? "prompt.leaderCheck1" : "prompt.leaderCheck2", Msg.p(l));
      d.subject = l.id; d.pieces.add(l.id);
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type != Action.Type.ROLL) return false;
      asked = true;
      rollLeaderCheck(g, g.piece(leader), unitEliminated, close);
      return true;
    }
  }
  static void rollLeaderCheck(Game g, Piece l, boolean unitEliminated) { rollLeaderCheck(g, l, unitEliminated, false); }
  static void rollLeaderCheck(Game g, Piece l, boolean unitEliminated, boolean close) {
    boolean one = close && g.scenario.option("LEADER_CHECK_ONE", l.side);   // Mu'tah: one die (a helmet) for every check in Close Combat
    List<Face> f = g.rollDice(unitEliminated || one ? 1 : 2);
    int helmets = 0; for (Face x : f) if (x == Face.LEADER) helmets++;
    boolean hit = unitEliminated || one ? helmets >= 1 : helmets >= 2;
    Game.Roll r = g.showRoll(l.side.other(), Msg.of("roll.leaderCheck", Msg.p(l)), f, l.id).hitsOn(EnumSet.of(Face.LEADER));
    r.hits = hit ? 1 : 0;   // a leader check scores once: the leader falls or not
    r.result = Msg.of(hit ? "result.leaderHit" : "result.leaderMissed");
    g.log("log.leaderCheck", Msg.p(l), Msg.dice(f));
    if (hit) { casualty(g, l); return; }
    if (unitEliminated && g.phase != Phase.OVER) g.push(new LeaderEvade(l.id));
  }
  /** A leader hit becomes a casualty, unless (BYZ01, LEADER_ESCAPE:SIDE) his side spends a token and he makes a full 3-hex
   *  retreat instead. */
  static void casualty(Game g, Piece l) {
    if (LeaderEscape.offered(g, l)) { g.push(new LeaderEscape(l.id)); return; }
    g.eliminate(l, null);
  }
  static final class LeaderEscape implements Game.Proc {
    final int leader; boolean asked;
    LeaderEscape(int leader) { this.leader = leader; }
    static boolean offered(Game g, Piece l) {
      return g.phase != Phase.OVER && g.scenario.option("LEADER_ESCAPE", l.side) && g.canSpend(l.side) && !LeaderEvade.fullDests(g, l).isEmpty();
    }
    @Override public Decision run(Game g) {
      Piece l = g.piece(leader);
      if (asked || l.gone) return null;
      Decision d = g.dec(Decision.Kind.BONUS_DIE, l.side, "prompt.leaderEscape", Msg.p(l));
      d.options.add("ESCAPE"); d.canDecline = true; d.subject = l.id; d.pieces.add(l.id);
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      Piece l = g.piece(leader);
      if (a.type == Action.Type.DECLINE) { asked = true; g.procs.pop(); g.eliminate(l, null); return true; }
      if (a.type != Action.Type.SPEND || !"ESCAPE".equals(a.arg(0)) || !g.canSpend(l.side)) return false;
      asked = true; g.procs.pop();
      g.spend(l.side, Msg.k("bfa.ESCAPE"));
      g.log("log.leaderEscapes", Msg.p(l));
      LeaderEvade e = new LeaderEvade(l.id); e.full = true; g.push(e);
      return true;
    }
  }

  /** Entering a marsh: one die; the unit's symbol costs a block (no leader check), a helmet eliminates a lone leader. */
  /** MS07 Horse Caltrops: that side's cavalry entering a caltrop hex rolls 2 dice; a block lost per sword. */
  static void caltrops(Game g, Piece p, Hex h) {
    if (p.gone || p.isLeader() || !p.kind.mounted() || g.scenario.caltrops.get(h) != p.side || g.phase == Phase.OVER) return;
    List<Face> f = g.rollDice(2);
    int hits = 0; for (Face x : f) if (x == Face.SWORD) hits++;
    Game.Roll r = g.showRoll(p.side.other(), Msg.of("roll.caltrops", Msg.p(p)), f, p.id);
    r.hitsOn(EnumSet.of(Face.SWORD)); r.result = Msg.of("result.hits", hits, 0);
    g.log("log.caltrops", Msg.p(p), Msg.dice(f));
    if (hits > 0) {
      Piece l = g.attachedLeader(p);
      g.removeBlocks(p, hits, null);
      if (l != null && p.gone && g.phase != Phase.OVER) g.push(new LeaderEvade(l.id));
    }
  }
  static void marshCheck(Game g, Piece p, Msg title) {
    if (p.gone) return;
    Face f = g.rollDie();
    Game.Roll r = g.showRoll(p.side.other(), Msg.of("roll.marsh"), Collections.singletonList(f), p.id);
    if (p.isLeader()) r.hitsOn(EnumSet.of(Face.LEADER)); else { Set<Face> hf = EnumSet.noneOf(Face.class); for (Face x : Face.values()) if (x.weight() != null && x.weight() == p.kind.weight) hf.add(x); r.hitsOn(hf); }
    g.log("log.marshCheck", Msg.p(p), Msg.dice(Collections.singletonList(f)));
    if (p.isLeader()) {
      if (f == Face.LEADER) { r.result = Msg.of("result.leaderHit"); g.eliminate(p, null); } else r.result = Msg.of("result.none");
      return;
    }
    if (f.weight() == p.kind.weight) {
      r.result = Msg.of("result.hits", 1, 0);
      Piece l = g.attachedLeader(p);
      g.removeBlocks(p, 1, null);
      if (l != null && p.gone && g.phase != Phase.OVER) g.push(new LeaderEvade(l.id));   // no casualty check; the leader evades if his unit is gone
    } else r.result = Msg.of("result.none");
  }

  // =============================================================== retreat

  /** A unit retreats hex by hex toward its own side; unfulfilled hexes cost a block each (with panic: on the baseline, the unit). */
  static final class Retreat implements Game.Proc {
    final Seq seq; final int unit; int left, moved; boolean started; final boolean feign;
    final List<Hex> path = new ArrayList<>();
    Retreat(Seq seq, int unit, int hexes, boolean feign) { this.seq = seq; this.unit = unit; left = hexes; this.feign = feign; }
    @Override public Decision run(Game g) {
      Piece u = g.piece(unit);
      if (u.gone) return null;
      if (!started) { started = true; g.log("log.mustRetreat", Msg.p(u), left); }
      while (left > 0) {
        List<Hex> opts = bestSteps(g, u, u.hex, left);
        if (opts.isEmpty() && offMap(g, u) && g.board.isBaseline(u.hex, u.side)) { left = 0; toBox(g, u); return null; }   // JB06: off the baseline
        if (opts.isEmpty() && Elephant.flees(g, u)) {   // MS04: into the al-Atiq canal, fled from the battlefield
          left = 0; g.log("log.canalFlees", Msg.p(u));
          Piece l = g.attachedLeader(u);
          g.eliminate(u, null);
          if (l != null && g.phase != Phase.OVER) leaderCheck(g, seq, l, true);
          return null;
        }
        if (opts.isEmpty() && Elephant.is(u) && Elephant.blocked(g, seq, u, left)) { left = 0; return null; }   // MS04: the units in the way lose blocks
        if (opts.isEmpty()) {
          Piece l = g.attachedLeader(u);
          if (panics(g, u) && g.board.isBaseline(u.hex, u.side)) {
            g.log("log.panicRout", Msg.p(u));
            left = 0;
            g.removeBlocks(u, u.blocks, null);
            if (l != null && g.phase != Phase.OVER) leaderCheck(g, seq, l, true);
            return null;
          }
          g.log("log.retreatBlocked", Msg.p(u), left);
          int lost = g.removeBlocks(u, left, null);
          left = 0;
          if (g.phase == Phase.OVER) return null;
          if (l != null && lost > 0) leaderCheck(g, seq, l, u.gone);
          panic(g, u);
          return null;
        }
        if (opts.size() > 1) {
          Decision d = g.dec(Decision.Kind.RETREAT, u.side, "prompt.retreat", Msg.p(u), left);
          d.hexes.addAll(opts); d.subject = u.id;
          return d;
        }
        onlyWay = true; step(g, u, opts.get(0)); onlyWay = false;   // made without asking: the log says why (standard "A forced retreat is announced")
        if (u.gone || g.phase == Phase.OVER) return null;
      }
      panic(g, u);
      return null;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type != Action.Type.RETREAT) return false;
      Piece u = g.piece(unit);
      Hex h = Board.parse(a.arg(0));
      if (!bestSteps(g, u, u.hex, left).contains(h)) return false;
      step(g, u, h);
      return true;
    }
    private transient boolean onlyWay;
    private void step(Game g, Piece u, Hex h) {
      Piece l = g.attachedLeader(u), lone = g.leaderAt(h);
      Hex from = u.hex;
      g.noteStep(u, from, h); if (l != null) g.noteStep(l, from, h);
      u.hex = h; if (l != null) l.hex = h;
      left--; moved++; path.add(h);
      g.lastRetreatPath.clear(); g.lastRetreatPath.addAll(path);
      g.log(onlyWay ? "log.retreatsOnlyWay" : "log.retreats", Msg.p(u), from, h);
      if (lone != null && lone != l) { g.log("log.leaderAttachesStop", Msg.p(lone), Msg.p(u)); left = 0; }
      if (g.board.terrain(h) == Terrain.MARSH) marshCheck(g, u, Msg.of("roll.marsh"));
      caltrops(g, u, h);
    }
    /** Retreat & Panic (Expansion #1): one die per hex retreated; the unit's symbol costs a block (no leader check). */
    private void panic(Game g, Piece u) {
      if (feign || u.gone || moved == 0 || g.phase == Phase.OVER || !panics(g, u)) return;
      List<Face> f = g.rollDice(moved);
      int hits = 0; for (Face x : f) if (x.weight() == u.kind.weight) hits++;
      Game.Roll r = g.showRoll(u.side.other(), Msg.of("roll.panic", Msg.p(u)), f, u.id);
      { Set<Face> hf = EnumSet.noneOf(Face.class); for (Face x : Face.values()) if (x.weight() != null && x.weight() == u.kind.weight) hf.add(x); r.hitsOn(hf); }
      r.result = Msg.of("result.hits", hits, 0);
      g.log("log.panic", Msg.p(u), Msg.dice(f));
      if (hits > 0) g.removeBlocks(u, hits, null);
    }
  }
  /** Retreat & Panic in effect for this unit: its army (PANIC:SIDE) or its army's infantry (PANIC_FOOT:SIDE). */
  /** Games from 0.0.69: flags ignored without asking where a retreat would cost a block (as CCN's AUTO_IGNORE). */
  static final String AUTO_IGNORE = "AUTO_IGNORE";
  /** Games from 0.0.98: the fewest free flags that lose no more blocks than ignoring all (core FlagIgnore.fewest). */
  static final String FEWEST_IGNORE = "FEWEST_IGNORE";
  /** Games from 0.0.174: Darken the Sky's two shots are a pair (Mark, issue 231: "each unit should do it's two combats
   *  sequentially before moving to the next unit"), as Ancients' DS2: once a unit has fired its first, it fires its second
   *  or gives it up (DECLINE) before any other unit battles. */
  static final String DARKEN_PAIRS = "DARKEN_PAIRS";
  /** The unit part-way through its Darken the Sky pair (fired once, may fire again), or null. */
  static Piece darkenPending(Game g) {
    if (!g.options.contains(DARKEN_PAIRS)) return null;
    for (Piece p : g.units(g.active)) if (p.battled && p.fires == 1 && Modes.mode(g, p) == Mode.DARKEN && canBattle(g, p) && !targets(g, p).isEmpty()) return p;
    return null;
  }
  static boolean panics(Game g, Piece u) {
    Integer at = g.scenario.panicAt.get(u.side);   // JB02: Retreat & Panic once the enemy has that many banners
    return u.panicky || Jaffa.panicWhile(g, u) || g.scenario.option("PANIC", u.side) || (u.kind.foot && g.scenario.option("PANIC_FOOT", u.side)) || (at != null && g.banners(u.side.other()) >= at);
  }
  /** Retreat steps that fulfil as much of the retreat as possible (a path without losses must be taken when there is one). */
  static List<Hex> bestSteps(Game g, Piece u, Hex from, int left) {
    List<Hex> steps = evadeSteps(g, u, from);
    int best = -1; List<Hex> out = new ArrayList<>();
    for (Hex h : steps) {
      int v = reach(g, u, h, left - 1) + 1;
      if (v > best) { best = v; out.clear(); }
      if (v == best) out.add(h);
    }
    return out;
  }
  /** Hexes of retreat that can still be made from h (a lone friendly leader ends the retreat in full). */
  static int reach(Game g, Piece u, Hex h, int left) {
    if (left <= 0) return 0;
    Piece l = g.leaderAt(h); if (l != null && l.side == u.side && l != g.attachedLeader(u) && !h.equals(u.hex)) return left;
    int best = 0;
    for (Hex n : evadeSteps(g, u, h)) best = Math.max(best, 1 + reach(g, u, n, left - 1));
    return best;
  }

  // =============================================================== pursuit after a feigned retreat

  /** The Crusader rolls two dice: a sword and his cavalry must pursue along the retreat path until adjacent; neither battles. */
  static final class Pursuit implements Game.Proc {
    final int att, fled; final Hex attHex, startHex; boolean done; int stage;
    Pursuit(int att, int fled, Hex attHex, Hex startHex) { this.att = att; this.fled = fled; this.attHex = attHex; this.startHex = startHex; }
    @Override public Decision run(Game g) {
      if (done) return null;
      done = true;
      Piece a = g.piece(att), f = g.piece(fled);
      if (a.gone) return null;
      if (f.gone) return null;
      List<Face> roll = g.rollDice(2);
      boolean pursue = roll.contains(Face.SWORD);
      Game.Roll r = g.showRoll(a.side, Msg.of("roll.pursuit", Msg.p(a)), roll, a.id).hitsOn(EnumSet.of(Face.SWORD));
      r.result = Msg.of(pursue ? "result.pursues" : "result.holds");
      g.log("log.pursuitRoll", Msg.p(a), Msg.dice(roll));
      if (!pursue) return null;
      a.noBattle = true; f.noBattle = true;
      List<Hex> path = new ArrayList<>(); path.add(startHex); path.addAll(g.lastRetreatPath);
      Piece l = g.attachedLeader(a); Hex from = a.hex;
      for (Hex h : path) {
        if (g.board.adjacent(a.hex, f.hex) && !a.hex.equals(attHex)) break;
        if (g.occupied(h) && !(g.leaderAt(h) != null && g.leaderAt(h) == l) || !Moves.enterable(g, a, h)) break;
        g.noteStep(a, a.hex, h); if (l != null) g.noteStep(l, a.hex, h);
        a.hex = h; if (l != null) l.hex = h;
        if (g.board.adjacent(h, f.hex)) break;
      }
      g.log("log.pursues", Msg.p(a), from, a.hex);
      return null;
    }
    @Override public boolean accept(Game g, Action a) { return false; }
  }

  // =============================================================== unit evade

  /** An evading unit moves 2 hexes toward its own side (1 when it reaches a lone friendly leader). */
  static final class EvadeMove implements Game.Proc {
    final int unit; int done; boolean finished;
    EvadeMove(int unit) { this.unit = unit; }
    @Override public Decision run(Game g) {
      Piece u = g.piece(unit);
      if (u.gone) return null;
      while (done < 2) {
        List<Hex> opts = new ArrayList<>();
        for (Hex h : evadeSteps(g, u, u.hex)) {
          if (done == 0) { Piece l = g.leaderAt(h); boolean stop = l != null && l != g.attachedLeader(u); if (stop || !evadeSteps(g, u, h).isEmpty() || (offMap(g, u) && g.board.isBaseline(h, u.side))) opts.add(h); }
          else opts.add(h);
        }
        if (opts.isEmpty() && done == 0) opts.addAll(evadeSteps(g, u, u.hex));
        if (opts.isEmpty() && !u.gone && offMap(g, u) && g.board.isBaseline(u.hex, u.side)) { done = 2; finished = true; toBox(g, u); return null; }   // JB06: evades off into the box
        if (opts.isEmpty() || u.gone) break;
        if (opts.size() > 1) { Decision d = g.dec(Decision.Kind.EVADE, u.side, "prompt.evade", Msg.p(u)); d.hexes.addAll(opts); d.subject = u.id; return d; }
        if (step(g, u, opts.get(0))) done = 2;
        if (u.gone || g.phase == Phase.OVER) return null;
      }
      finished = true;
      return null;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type != Action.Type.RETREAT) return false;
      Piece u = g.piece(unit); Hex h = Board.parse(a.arg(0));
      if (!g.decision.hexes.contains(h)) return false;
      if (step(g, u, h)) done = 2;
      return true;
    }
    /** One evade step; true when it ends the evade (a lone friendly leader joins the unit). */
    private boolean step(Game g, Piece u, Hex h) {
      Piece l = g.attachedLeader(u), lone = g.leaderAt(h);
      Hex from = u.hex; g.noteStep(u, from, h); if (l != null) g.noteStep(l, from, h); u.hex = h; if (l != null) l.hex = h; done++;
      g.log("log.evadeStep", Msg.p(u), from, h);
      if (g.board.terrain(h) == Terrain.MARSH) marshCheck(g, u, Msg.of("roll.marsh"));
      caltrops(g, u, h);
      if (lone != null && lone != l) { g.log("log.leaderAttachesStop", Msg.p(lone), Msg.p(u)); return true; }
      return false;
    }
  }

  // =============================================================== leader evade and escape

  /** A leader evades 1, 2 or 3 hexes toward his own side, or off it; through enemy units he must escape. */
  static final class LeaderEvade implements Game.Proc {
    final int leader;
    /** BYZ01: the escape is a full 3-hex retreat (or off the battlefield from the baseline). */
    boolean full;
    LeaderEvade(int leader) { this.leader = leader; }
    /** The ends of a full 3-hex retreat (key "OFF" style is left to offPath). */
    static Map<Hex, List<Hex>> fullDests(Game g, Piece l) {
      Map<Hex, List<Hex>> dests = new LinkedHashMap<>(); List<Hex> offPath = new ArrayList<>();
      paths(g, l, l.hex, new ArrayList<>(), dests, offPath);
      dests.values().removeIf(p -> p.size() < 3);
      return dests;
    }
    @Override public Decision run(Game g) {
      Piece l = g.piece(leader);
      if (l.gone) return null;
      Map<Hex, List<Hex>> dests = new LinkedHashMap<>(); List<Hex> offPath = new ArrayList<>();
      paths(g, l, l.hex, new ArrayList<>(), dests, offPath);
      if (full) { dests.values().removeIf(p -> p.size() < 3); offPath.clear(); }
      if (dests.isEmpty() && offPath.isEmpty()) { g.log("log.leaderCannotEvade", Msg.p(l)); g.eliminate(l, null); return null; }
      Decision d = g.dec(Decision.Kind.LEADER_RETREAT, l.side, "prompt.leaderEvade", Msg.p(l));
      d.hexes.addAll(dests.keySet()); if (!offPath.isEmpty()) d.options.add("OFF"); d.subject = l.id;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type != Action.Type.LEADER_RETREAT) return false;
      Piece l = g.piece(leader);
      Map<Hex, List<Hex>> dests = new LinkedHashMap<>(); List<Hex> offPath = new ArrayList<>();
      paths(g, l, l.hex, new ArrayList<>(), dests, offPath);
      if (full) { dests.values().removeIf(p -> p.size() < 3); offPath.clear(); }
      boolean off = "OFF".equals(a.arg(0));
      List<Hex> path = off ? offPath : dests.get(Board.parse(a.arg(0)));
      if (path == null || (off && offPath.isEmpty())) return false;
      g.procs.pop();
      Hex from = l.hex;
      int escapes = 0;
      for (Hex h : path) {
        Piece e = g.unitAt(h);
        g.noteStep(l, l.hex, h); l.hex = h;
        if (e != null && e.side != l.side) {
          if (++escapes >= 3) { g.log("log.leaderTrapped", Msg.p(l)); g.eliminate(l, null); return true; }   // a third occupied hex: no roll, eliminated
          int n = escapeDice(g, e);
          List<Face> f = g.rollDice(n);
          boolean hit = f.contains(Face.LEADER);
          Game.Roll r = g.showRoll(e.side, Msg.of("roll.escape", Msg.p(l)), f, l.id).hitsOn(EnumSet.of(Face.LEADER));
          r.result = Msg.of(hit ? "result.leaderHit" : "result.leaderMissed");
          g.log("log.escape", Msg.p(l), Msg.p(e), Msg.dice(f));
          if (hit) { g.eliminate(l, null); return true; }
        } else if (e == null && g.board.terrain(h) == Terrain.MARSH) {
          marshCheck(g, l, Msg.of("roll.marsh"));
          if (l.gone) return true;
        }
      }
      if (off && offMap(g, l)) { l.hex = null; l.reserve = BOX; l.boxWith = 0; g.log("log.leaderToBox", Msg.p(l)); return true; }   // JB06: never lost off the map
      if (off && Jaffa.sea(g, l)) { Jaffa.intoSea(g, l); return true; }   // JB04: Richard into the sea
      if (off && Arsuf.fleet(g, l)) { Arsuf.toFleet(g, l); return true; }   // JB01: to the fleet
      if (off) { g.removeNoBanner(l, "log.leaderOff"); return true; }
      g.log("log.leaderEvades", Msg.p(l), from, l.hex);
      Piece u = g.unitAt(l.hex);
      if (u != null) g.log("log.leaderAttaches", Msg.p(l), Msg.p(u));
      return true;
    }
    /** Destinations and, for each, the path with the fewest escapes; the shortest path off the battlefield. */
    private static void paths(Game g, Piece l, Hex h, List<Hex> path, Map<Hex, List<Hex>> dests, List<Hex> offPath) {
      if (path.size() >= 3) return;
      List<Hex> rear = g.board.rearNeighbours(h, Walaja.home(l));
      if (g.board.isBaseline(h, Walaja.home(l)) && (offPath.isEmpty() || escapes(g, l, path) < escapes(g, l, offPath))) { offPath.clear(); offPath.addAll(path); if (offPath.isEmpty()) offPath.add(h); }
      for (Hex n : rear) {
        if (g.board.impassable(n) || !Moves.enterable(g, l, n)) continue;
        Piece u = g.unitAt(n), ld = g.leaderAt(n);
        List<Hex> p2 = new ArrayList<>(path); p2.add(n);
        boolean enemy = (u != null && u.side != l.side) || (u == null && ld != null && ld.side != l.side);
        boolean friendLeader = ld != null && ld.side == l.side && ld != l;
        if (!enemy && !friendLeader && !(l.queen && u != null)) {   // Tewkesbury: the Queen may not join a unit
          List<Hex> cur = dests.get(n);
          if (cur == null || escapes(g, l, p2) < escapes(g, l, cur)) dests.put(n, p2);
        }
        paths(g, l, n, p2, dests, offPath);
      }
    }
    private static int escapes(Game g, Piece l, List<Hex> p) {
      if (g.option(Game.LR1)) return (int) Math.round(1e6 * lossChance(g, l, p));
      int n = 0; for (Hex h : p) { Piece u = g.unitAt(h); if (u != null && u.side != l.side) n += 10 + u.kind.cc; } return n;
    }
    /** LR1 (games from 0.0.30; Mark, 7 Dec 2026: the way "to maximum benefit" of the retreating player): the chance the
     *  leader is lost on the way, as accept() rolls it: an escape (a helmet on the unit's dice; a third occupied hex is
     *  certain loss) or a marsh check (a helmet). */
    static double lossChance(Game g, Piece l, List<Hex> p) {
      double live = 1; int esc = 0;
      for (Hex h : p) {
        Piece e = g.unitAt(h);
        if (e != null && e.side != l.side) { if (++esc >= 3) return 1; live *= Math.pow(5.0 / 6, escapeDice(g, e)); }
        else if (e == null && g.board.terrain(h) == Terrain.MARSH) live *= 5.0 / 6;
      }
      return 1 - live;
    }
  }
  /** An escaping leader faces the unit's normal Close Combat dice (a full-strength warrior 4); the leader gains nothing from terrain. */
  static int escapeDice(Game g, Piece e) { return e.kind.cc + (e.kind == Kind.W && e.full() ? 1 : 0); }

  // =============================================================== Light Cavalry Swarm (not yet encoded)

  static void swarm(Game g, Action a) { throw g.err("err.notYetEncoded"); }
}
