// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import java.util.*;

/**
 * Catch-up (core InGameRules "Catch-up: X completes its last turn", standard more.inGameRules; as Napoleonics, Mark 3 Nov
 * 2026 there, and Neptune's CatchUp): the side whose turn has just ended finishes what its last card still allowed, until
 * the other side plays its Command card. New games only (start option {@link #OPTION}, from 0.0.167).
 *
 * <p>MEDIEVAL PICKS, PROVISIONAL (coordinator, 1 Jan 2027: Napoleonics' answers where a card question comes up, else
 * Neptune's; to be shown to Mark, who has not ruled). Each is kept easy to switch:
 * <ol>
 * <li>Catch-up at all, from the end of a side's turn until the other side plays its card: {@link #OPTION} in
 *     {@code Game.startAction} (drop it there to turn Catch-up off for new games). A unit that moved doesn't move again, a
 *     unit that battled doesn't battle again, an ordered unit stays ordered (and cannot be un-ordered).</li>
 * <li>No further orders under cards whose orders come from dice, are automatic or are tied to a Leader
 *     ({@link #NO_MORE_ORDERS}: Cry Havoc, Rally, Clash of Shields, Leaders and the four Leadership cards, as Napoleonics'
 *     Élan, Rally and Leadership); only units already ordered may still act.</li>
 * <li>No further orders after an Inspired Leadership Action was taken with the card: {@link #NO_ORDERS_AFTER_ILA} (the
 *     action's own limits are not rebuilt). No new Inspired Leadership Action in a catch-up (built only this way).</li>
 * <li>The end of the turn stands (built only this way): the card stays discarded, tokens gained then (Scout, Leaders,
 *     Leadership, Cry Havoc) are not gained again, the draw stands (Scout's draw 2, keep 1 too), and a catch-up never draws:
 *     {@link #END_STANDS}.</li>
 * <li>In a catch-up battle the other side may answer with First Strike or Ambush, and tokens may be spent (Battle Bonus,
 *     Shower Shooting...) as in any battle; cards a reply owes are drawn when the catch-up ends, as Napoleonics:
 *     {@link #REPLY_DRAWS_AT_END}.</li>
 * <li>A turn whose start scored a banner or brought an event (an arrival, reinforcements, an ambush from the woods)
 *     allows no catch-up: {@link #QUIET_START_ONLY} (Neptune; Napoleonics undoes the start's banners instead).</li>
 * <li>The catch-up ends as soon as its combat is over: no Move a Leader Battlefield Action and no End turn press, the
 *     other side's turn starting again on the battlefield as it is now (its start-of-turn checks made again):
 *     {@link #NO_END_ACTIONS} (built only this way).</li>
 * <li>Online the other player agrees first: the start is an OVERRIDE, which the module sends to the opponent to agree.</li>
 * <li>Not in solo play (the system's displays), nor while any side plays in Manual.</li>
 * </ol>
 * Optional rules (core InGameRules' other item): none of Medieval's game options may change during a game, so it is not
 * applicable ({@link #CHANGEABLE} is empty; More… shows no Optional rules item).
 */
public final class CatchUp {
  private CatchUp() {}
  /** Start option: Catch-up is offered in this game (new games from 0.0.167). */
  public static final String OPTION = "CATCH_UP";
  /** Pick 2: cards under which a catch-up gives no further orders (the card as it acted: a Counter Attack's copy). */
  public static final Set<Card> NO_MORE_ORDERS = Collections.unmodifiableSet(EnumSet.of(Card.CRY_HAVOC, Card.RALLY,
      Card.CLASH_OF_SHIELDS, Card.LEADERS, Card.LEADERSHIP_ANY, Card.LEADERSHIP_LEFT, Card.LEADERSHIP_CENTER, Card.LEADERSHIP_RIGHT));
  /** Pick 3: no further orders once the card took an Inspired Leadership Action. */
  public static final boolean NO_ORDERS_AFTER_ILA = true;
  /** Pick 4 (built only this way): the end of the turn stands, and a catch-up draws nothing and gains no token. */
  public static final boolean END_STANDS = true;
  /** Pick 5: cards owed by First Strike (and other extra draws) in a catch-up are drawn as it ends. */
  public static final boolean REPLY_DRAWS_AT_END = true;
  /** Pick 6: only after a turn start that scored nothing and brought no event. */
  public static final boolean QUIET_START_ONLY = true;
  /** Pick 7 (built only this way): the catch-up ends with its combat, no end-of-turn actions. */
  public static final boolean NO_END_ACTIONS = true;
  /** The game options a player may change during a game (none: Optional rules not applicable). */
  public static final List<String> CHANGEABLE = Collections.emptyList();

  /** May this card still give orders in a catch-up? */
  static boolean freeOrders(Game g) {
    Card c = g.effective;
    if (c == null || c == Card.COUNTER_ATTACK || g.played == Card.FIRST_STRIKE || NO_MORE_ORDERS.contains(c)) return false;   // (a Counter Attack with nothing to copy orders nothing)
    return !(NO_ORDERS_AFTER_ILA && g.ila != null);
  }

  /** A side's turn as it ended: its card, the card's state and every piece's per-turn state. */
  static final class TurnRecord implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    final Side side; final int turn; final Card played, effective; final int command, leadershipLeader, recallLeft, skirmishUnit;
    final int[] symbolsLeft; final List<Types.Face> cardDice; final boolean oneUnitChoice, asScout, skirmishLimited, boxTokenPaid;
    final Inspired.Leadership ila; final Set<Side> shieldWall; final Map<Integer, Integer> cryUse;
    final Map<Integer, Piece> pieces = new TreeMap<>();
    TurnRecord(Game g) {
      side = g.active; turn = g.turn; played = g.played; effective = g.effective; command = g.command; leadershipLeader = g.leadershipLeader;
      recallLeft = g.recallLeft; skirmishUnit = g.skirmishUnit; skirmishLimited = g.skirmishLimited; boxTokenPaid = g.boxTokenPaid;
      symbolsLeft = g.symbolsLeft == null ? null : g.symbolsLeft.clone(); cardDice = new ArrayList<>(g.cardDice); oneUnitChoice = g.oneUnitChoice;
      asScout = g.asScout; ila = g.ila; shieldWall = EnumSet.noneOf(Side.class); shieldWall.addAll(g.shieldWall); cryUse = new TreeMap<>(g.cryUse);
      for (Piece p : g.pieces) pieces.put(p.id, p.copy());
    }
  }

  /** Catch-up may start now: from the end of a side's turn until the other side plays its card, the start of that side's
   *  turn having scored nothing and brought no event (pick 6). */
  static boolean available(Game g) {
    TurnRecord r = g.lastTurn;
    if (!g.option(OPTION) || g.catchUp || r == null || g.solo != null || g.anyManual()) return false;
    if (g.active == null || r.side != g.active.other() || r.turn != g.turn - 1 || !g.procs.isEmpty()) return false;
    if (g.phase != Game.Phase.CARD || g.decision == null || g.decision.kind != Decision.Kind.PLAY_CARD) return false;
    return !QUIET_START_ONLY || g.turnStartMark != null && Arrays.equals(startMark(g), g.turnStartMark);
  }
  /** What the start of a turn could change: both sides' banners. */
  static int[] startMark(Game g) { return new int[] { g.banners.get(Side.TOP), g.banners.get(Side.BOTTOM) }; }

  static void start(Game g, String reason) {
    TurnRecord r = g.lastTurn;
    g.catchUp = true; g.procs.clear();
    g.active = r.side; g.turn = r.turn;
    g.played = r.played; g.effective = r.effective; g.command = r.command; g.leadershipLeader = r.leadershipLeader; g.playedOut = true;   // (still in the discards)
    g.symbolsLeft = r.symbolsLeft == null ? null : r.symbolsLeft.clone(); g.cardDice.clear(); g.cardDice.addAll(r.cardDice); g.oneUnitChoice = r.oneUnitChoice;
    g.ila = r.ila; g.asScout = r.asScout; g.recallLeft = r.recallLeft; g.skirmishLimited = r.skirmishLimited; g.skirmishUnit = r.skirmishUnit; g.boxTokenPaid = r.boxTokenPaid;
    g.shieldWall.clear(); g.shieldWall.addAll(r.shieldWall); g.cryUse.clear(); g.cryUse.putAll(r.cryUse);
    g.routes.clear();   // the catch-up's own moves (the last turn's ways are drawn no more; a Move a Leader may have changed them)
    g.turnRollStart = g.battleRollStart = g.rollsAtOrders = g.rolls.size();
    g.catchUpLocked.clear();
    for (Piece p : g.pieces) {
      Piece q = r.pieces.get(p.id);
      if (q != null) p.copyTurn(q); else p.resetTurn();
      if (p.moved > 0) p.moveDone = true;   // a unit that moved does not move again
      if (p.ordered || p.detached) g.catchUpLocked.add(p.id);   // nor is an ordered piece ordered again, or un-ordered
    }
    g.log("log.catchUpStart", g.active, g.played, reason);
    if (freeOrders(g) && Orders.remaining(g) != 0) { g.phase = Game.Phase.ORDER; Orders.orderDecision(g); }
    else Moves.begin(g);
  }

  /** The catch-up's turn ends: owed draws made (pick 5), no other draw (pick 4), the other side's turn begins again. */
  static void end(Game g) {
    g.catchUp = false; g.catchUpLocked.clear(); g.procs.clear();
    if (REPLY_DRAWS_AT_END) {
      for (Side s : new ArrayList<>(g.firstStrikeDraws)) { g.hands.get(s).add(g.drawCard(s)); g.log("log.firstStrikeDraw", s); }
      g.firstStrikeDraws.clear();
      for (Side s : new ArrayList<>(g.extraDraws)) { g.hands.get(s).add(g.drawCard(s)); g.log("log.extraDraw", s); }
      g.extraDraws.clear();
    }
    g.lastTurn = new TurnRecord(g);   // a further catch-up starts from here
    g.log("log.catchUpEnd", g.active);
    if (g.phase == Game.Phase.OVER) return;
    g.active = g.active.other(); g.turn++; g.routes.clear();
    g.turnStart();
  }
}
