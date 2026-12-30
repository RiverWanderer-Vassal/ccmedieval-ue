// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import ccue.engine.Msg;
import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * Wars of the Roses (Community: DrOrpheus's unofficial expansion notes and Mark McGilchrist's scenarios): the rules that
 * are not plain unit values. Artillery misfires, treachery (units that desert or change sides), dismounting, and a
 * reserve called in by discarding a card (Wakefield, Clifford's force). The unit values, longbows, auxilia, stakes,
 * King Henry and the ambush live where the base rules they change live (Types, Combat, Game).
 */
final class Wotr {
  private Wotr() {}

  // =============================================================== artillery misfires

  /**
   * Misfires: any leader symbols an artillery unit rolls are re-rolled once; another leader symbol (in heavy rain,
   * MISFIRE_RAIN, also any coloured symbol) and one artillery block is lost. A misfire then rolls 2 dice against every
   * unit next to the gun, either side's, hitting on its unit symbol only. The last block lost to a misfire gives the
   * enemy no banner. The re-rolled faces take the leader symbols' places in the roll. Returns true on a misfire.
   */
  static boolean misfireCheck(Game g, Piece a, List<Face> faces) {
    int leaders = 0; for (Face f : faces) if (f == Face.LEADER) leaders++;
    if (leaders == 0) return false;
    List<Face> again = g.rollDice(leaders);
    boolean rain = g.scenario.option("MISFIRE_RAIN");
    boolean misfire = false;
    for (Face f : again) if (f == Face.LEADER || (rain && f.weight() != null)) misfire = true;
    Game.Roll rr = g.showRoll(a.side, Msg.of("roll.misfire", Msg.p(a)), again, a.id);
    rr.result = Msg.of(misfire ? "result.misfire" : "result.noMisfire");
    g.log("log.misfireReroll", Msg.p(a), Msg.dice(again));
    int k = 0; for (int i = 0; i < faces.size(); i++) if (faces.get(i) == Face.LEADER) faces.set(i, again.get(k++));
    if (!misfire) return false;
    Hex at = a.hex;
    if (a.blocks <= 1) { a.blocks = 0; g.removeNoBanner(a, "log.misfireDestroyed"); }
    else { a.blocks--; g.log("log.misfire", Msg.p(a), a.blocks); }
    for (Hex n : g.board.neighbours(at)) {
      Piece u = g.unitAt(n);
      if (u == null || g.phase == Game.Phase.OVER) continue;
      List<Face> blast = g.rollDice(2);
      int hits = 0; for (Face f : blast) if (f.weight() == u.kind.weight) hits++;
      Game.Roll br = g.showRoll(a.side, Msg.of("roll.blast", Msg.p(u)), blast, u.id);
      br.result = Msg.of("result.hits", hits, 0);
      g.log("log.blast", Msg.p(u), Msg.dice(blast), hits);
      g.removeBlocks(u, hits, null);
    }
    return true;
  }

  // =============================================================== treachery

  /** A unit of the active side ended a move (or a momentum advance): Northampton's Lord Grey (move=), Second St Albans' Lovelace (camp=). */
  static void afterMove(Game g, Piece p) {
    if (p.gone || p.isLeader() || p.hex == null) return;
    for (Scenario.Treachery t : g.scenario.treacheries) {
      if (t.by != p.side || done(g, t)) continue;
      boolean fire = false;
      if ("move".equals(t.trigger)) for (Hex h : t.hexes) if (g.board.adjacent(p.hex, h)) fire = true;
      if ("camp".equals(t.trigger)) fire = g.board.terrain(p.hex) == Terrain.CAMP;
      if (fire) roll(g, t);
      if (g.phase == Game.Phase.OVER) return;
    }
  }
  /** A unit was eliminated: Mortimer's Cross, the reluctant mercenaries (elim=SIDE). */
  static void afterElimination(Game g, Piece p) {
    if (p.isLeader() || g.phase == Game.Phase.OVER) return;
    if ("PRINCE".equals(p.mark)) { g.log("log.princeKilled", Msg.p(p)); g.gainBanner(p.side.other(), Msg.of("banner.prince")); if (g.phase == Game.Phase.OVER) return; }   // Tewkesbury: Edward, Prince of Wales
    for (Scenario.Treachery t : g.scenario.treacheries) if ("elim".equals(t.trigger) && t.by == p.side && !done(g, t)) roll(g, t);
  }
  private static boolean done(Game g, Scenario.Treachery t) {
    if (g.scored.contains("treachery:" + t.group)) return true;
    for (Piece u : g.pieces()) if (!u.gone && t.group.equals(u.mark) && !u.isLeader()) return false;
    return true;   // nobody left to turn
  }
  private static void roll(Game g, Scenario.Treachery t) {
    List<Face> f = g.rollDice(t.dice);
    boolean hit = false;
    for (Face x : f) {
      if ("COLOUR".equals(t.on) && x.weight() != null) hit = true;
      if ("FLAG".equals(t.on) && x == Face.FLAG) hit = true;
      if ("SWORD".equals(t.on) && x == Face.SWORD) hit = true;
    }
    Object who = t.name != null ? t.name : Msg.k("treachery." + t.group);
    Game.Roll r = g.showRoll(g.active, Msg.of("roll.treachery", who), f, -1);
    r.result = Msg.of(hit ? "result.treachery" : "result.loyal");
    g.log("log.treacheryRoll", who, Msg.dice(f));
    if (!hit) return;
    g.scored.add("treachery:" + t.group);
    for (Piece u : new ArrayList<>(g.pieces())) {
      if (u.gone || u.hex == null || !t.group.equals(u.mark) || u.isLeader()) continue;
      if ("switch".equals(t.effect)) turncoat(g, u);
      else g.removeNoBanner(u, "log.deserts");
    }
  }
  /** Lovelace: the unit changes sides (once), with the other army's sticker; a leader with it slips away to a free hex beside it. */
  static void turncoat(Game g, Piece u) {
    Piece led = g.attachedLeader(u);
    Side was = u.side;
    u.side = was.other(); u.mark = null;
    u.ordered = false; u.moveDone = true; u.battled = true;
    if (u.art != null) u.art = u.art.startsWith("york_") ? "lan_" + u.art.substring(5) : u.art.startsWith("lan_") ? "york_" + u.art.substring(4) : u.art;
    g.log("log.turncoat", Msg.p(u), u.side);
    if (led != null && led.side == was) {
      Hex best = null; int bd = 99;
      for (Hex n : g.board.neighbours(u.hex)) {
        Piece f = g.unitAt(n);
        if (g.leaderAt(n) != null || g.board.impassable(n) || (f != null && f.side != was)) continue;
        int d = Math.abs(g.board.baselineRow(was) - n.r);   // towards its own baseline
        if (d < bd) { bd = d; best = n; }
      }
      if (best != null) { led.hex = best; g.log("log.leaderSlips", Msg.p(led), best); }
      else g.removeNoBanner(led, "log.leaderOff");
    }
  }

  // =============================================================== treason (Barnet)

  /** Oxford's marked units: the unmarked friendly units next to the attacker, which a treason roll would turn the attack on. */
  static List<Piece> treasonTargets(Game g, Piece a) {
    List<Piece> l = new ArrayList<>();
    for (Hex n : g.board.neighbours(a.hex)) { Piece u = g.unitAt(n); if (u != null && u.side == a.side && u.mark == null) l.add(u); }
    return l;
  }
  /** Two dice: a leader symbol and the attack falls on a friendly unit instead. */
  static boolean treasonRoll(Game g, Piece a) {
    List<Face> f = g.rollDice(2);
    boolean hit = false; for (Face x : f) if (x == Face.LEADER) hit = true;
    Game.Roll r = g.showRoll(a.side.other(), Msg.of("roll.treason", Msg.p(a)), f, a.id);
    r.result = Msg.of(hit ? "result.treason" : "result.loyal");
    g.log("log.treasonRoll", Msg.p(a), Msg.dice(f));
    return hit;
  }

  // =============================================================== nobles who wait to declare (Bosworth)

  /** Ordering a piece of a noble who has not declared: both sides may pay tokens in secret, then both roll. */
  static final class NobleRoll implements Game.Proc {
    final int id; final String group; int stage, bidOwn, bidOther;
    NobleRoll(Piece p) { id = p.id; group = p.noble; }
    @Override public Decision run(Game g) {
      Piece p = g.piece(id);
      Side own = p.side, other = own.other();
      if (stage == 0) { stage = 1; Decision d = bid(g, own); if (d != null) return d; }
      if (stage == 1) { stage = 2; Decision d = bid(g, other); if (d != null) return d; }
      if (stage != 2) return null;
      stage = 3;
      Scenario.Noble n = g.scenario.noble(group);
      Object who = n.name != null ? n.name : group;
      if (bidOwn + bidOther > 0) g.log("log.nobleBids", own, bidOwn, other, bidOther);
      for (int i = 0; i < bidOwn; i++) pay(g, own, who);
      for (int i = 0; i < bidOther; i++) pay(g, other, who);
      int lo = rollFor(g, n, own, bidOwn, who), lx = rollFor(g, n, other, bidOther, who);
      if (lo == lx) {
        g.scored.add("nobleTie:" + group + ":" + g.turn);
        g.log("log.nobleWaits", who);
        return null;
      }
      Side to = lo > lx ? own : other;
      for (Piece q : new ArrayList<>(g.pieces())) {
        if (q.gone || !group.equals(q.noble)) continue;
        q.noble = null; q.mark = null;
        if (q.side != to) {
          q.side = to; q.ordered = false; q.moveDone = true; q.battled = true;
          if (q.art != null) q.art = q.art.startsWith("york_") ? "lan_" + q.art.substring(5) : q.art.startsWith("lan_") ? "york_" + q.art.substring(4) : q.art;
        }
      }
      g.log("log.nobleDeclares", who, to);
      if (to == own && !p.gone && Orders.canAdd(g, p)) Orders.accept(g, new Action(Action.Type.ORDER, String.valueOf(p.id)));   // the order goes ahead
      return null;
    }
    private Decision bid(Game g, Side s) {
      if (g.tokens(s) <= 0) return null;
      Decision d = g.dec(Decision.Kind.BONUS_DIE, s, "prompt.nobleBid", nobleName(g, group));
      for (int i = 1; i <= g.tokens(s); i++) d.options.add("BID:" + i);
      d.canDecline = true; d.subject = id;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (stage != 1 && stage != 2) return false;
      int v = 0;
      if (a.type == Action.Type.SPEND && a.arg(0) != null && a.arg(0).startsWith("BID:")) v = Integer.parseInt(a.arg(0).substring(4));
      else if (a.type != Action.Type.DECLINE) return false;
      Side s = g.decision.side;
      if (v < 0 || v > g.tokens(s)) return false;
      if (stage == 1) bidOwn = v; else bidOther = v;
      return true;
    }
  }
  static String nobleName(Game g, String group) { Scenario.Noble n = g.scenario.noble(group); return n != null && n.name != null ? n.name : group; }
  /** Tokens paid for a noble's roll come out of the side's stock (outside the turn's Inspired Action limit). */
  private static void pay(Game g, Side s, Object who) { g.tokens.put(s, g.tokens.get(s) - 1); }
  /** The side's dice for the noble (+1 with its commander next to the noble, + tokens paid): the leader symbols rolled. */
  private static int rollFor(Game g, Scenario.Noble n, Side s, int bid, Object who) {
    int dice = n.dice.getOrDefault(s, 1) + bid;
    Piece lord = null; for (Piece q : g.pieces()) if (!q.gone && q.hex != null && q.isLeader() && n.group.equals(q.noble)) lord = q;
    String cmd = g.scenario.commander.get(s);
    if (lord != null && cmd != null) for (Piece q : g.pieces()) if (!q.gone && q.hex != null && q.isLeader() && q.side == s && cmd.equals(q.name) && g.board.adjacent(q.hex, lord.hex)) dice++;
    List<Face> f = g.rollDice(dice);
    int l = 0; for (Face x : f) if (x == Face.LEADER) l++;
    Game.Roll r = g.showRoll(s, Msg.of("roll.noble", who), f, lord == null ? -1 : lord.id);
    r.result = Msg.of("result.nobleSymbols", l);
    g.log("log.nobleRoll", s, who, Msg.dice(f), l);
    return l;
  }
  /** A noble's tie this turn: none of his troops may be ordered. */
  static boolean nobleBlocked(Game g, Piece p) { return p.noble != null && g.scored.contains("nobleTie:" + p.noble + ":" + g.turn); }

  // =============================================================== dismount

  /** May this unit dismount now: an ordered medium, heavy or heavy knight cavalry unit that has not battled. */
  static boolean canDismount(Game g, Piece p) {
    return g.scenario.option("WOTR") && g.phase == Game.Phase.COMBAT && p.side == g.active && !p.gone && p.hex != null && p.ordered
        && !p.battled && p.fires == 0 && footOf(p.kind) != null;
  }
  static Kind footOf(Kind k) { return k == Kind.MC ? Kind.M : k == Kind.HC ? Kind.H : k == Kind.HKC ? Kind.K : null; }
  /** Dismount instead of battling: infantry of the same armour class, block for block; never mounted again. */
  static void dismount(Game g, Piece p) {
    g.need(canDismount(g, p), "err.cannotDismount", Msg.p(p));
    Kind was = p.kind;
    p.kind = footOf(was); p.battled = true; p.noBattle = true;
    if (p.art != null) {
      String a = p.art.replace("_cav_hkc", "_inf_k").replace("_cav_hc", "_inf_hi").replace("_cav_mc", "_inf_mi");
      if (a.endsWith("_inf_mi")) a += "2";   // the medium infantry stickers are numbered from 2
      p.art = a;
    }
    g.log("log.dismounts", Msg.p(p));
  }

  // =============================================================== a reserve called by a discard (Wakefield)

  /** The cards in the active hand that could call this reserve now (once a battle, while giving orders). */
  static List<Card> discardsFor(Game g, Scenario.Reserve r) {
    List<Card> l = new ArrayList<>();
    if (!r.discard || r.side != g.active || g.phase != Game.Phase.ORDER || g.scored.contains("call:" + r.group)) return l;
    boolean any = false;
    for (Piece p : g.reserves(r.side)) if (r.group.equals(p.reserve) && !Moves.entryHexes(g, p).isEmpty()) any = true;
    if (!any) return l;
    for (Card c : g.hands.get(r.side)) if (r.cards.contains(c) && !l.contains(c) && (g.solo == null || g.solo.mayDiscard(r.side, c))) l.add(c);
    return l;
  }
  /** Discard the card, order the whole force to enter (outside the card played), and draw an extra card at the end of the turn. */
  static void callByDiscard(Game g, String group, Card c) {
    Scenario.Reserve r = g.scenario.reserve(group);
    g.need(r != null && discardsFor(g, r).contains(c), "err.notLegalNow");
    if (g.solo != null) g.solo.discardFromHand(g, r.side, c); else g.hands.get(r.side).remove(c);
    g.discard.add(c);
    g.scored.add("call:" + group);
    for (Piece p : g.reserves(r.side)) if (group.equals(p.reserve)) { p.ordered = true; p.freeOrder = true; }
    if (g.solo == null) g.extraDraws.add(r.side);   // solo: the emptied slot is refilled (CDG) or the hand drawn back up (Power of Three)
    g.log("log.reserveByDiscard", r.side, Msg.k("reserve." + group), c);
  }
}
