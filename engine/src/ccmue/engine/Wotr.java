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
    for (Card c : g.hands.get(r.side)) if (r.cards.contains(c) && !l.contains(c)) l.add(c);
    return l;
  }
  /** Discard the card, order the whole force to enter (outside the card played), and draw an extra card at the end of the turn. */
  static void callByDiscard(Game g, String group, Card c) {
    Scenario.Reserve r = g.scenario.reserve(group);
    g.need(r != null && discardsFor(g, r).contains(c), "err.notLegalNow");
    g.hands.get(r.side).remove(c); g.discard.add(c);
    g.scored.add("call:" + group);
    for (Piece p : g.reserves(r.side)) if (group.equals(p.reserve)) { p.ordered = true; p.freeOrder = true; }
    g.extraDraws.add(r.side);
    g.log("log.reserveByDiscard", r.side, Msg.k("reserve." + group), c);
  }
}
