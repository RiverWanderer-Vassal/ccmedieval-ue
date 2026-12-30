// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Board.Hex;
import java.util.*;

/** What the engine is waiting for: who must act, what kind of input, and the legal choices. */
public final class Decision implements java.io.Serializable {
  public enum Kind {
    PLAY_CARD,        // active player plays a Command card (cards = hand)
    ORDER,            // select units/leaders to order (pieces = orderable), ORDERS_DONE to finish
    MOVE,             // move ordered pieces, MOVES_DONE to finish
    COMBAT,           // pick an ordered unit and a target, COMBAT_DONE to finish
    RESPOND,          // defender's response to a declared Close Combat (options: STAND, EVADE, FIRST_STRIKE)
    IGNORE_FLAGS,     // owner chooses how many flags to ignore (0..max)
    RETREAT,          // owner chooses the next retreat hex (hexes)
    EVADE,            // owner chooses the evading unit's next hex (hexes)
    LEADER_RETREAT,   // owner chooses where a leader evades to (hexes; "OFF" in options for off the battlefield)
    ADVANCE,          // Momentum Advance or the cavalry's extra hex (hexes), or DECLINE
    BONUS_ATTACK,     // bonus Close Combat target (hexes), or DECLINE
    SELECT_PIECE,     // generic piece pick (Rally: the unit to rally with a die), DECLINE to stop
    LEADER_CHECK,     // a leader casualty check waits for its roll (ROLL), made by the other side (subject = the leader)
    INSPIRE,          // Leadership card: spend a token for an Inspired Leadership Action (options), or DECLINE
    SCOUT_PICK,       // Scout: keep one of the two cards drawn (cards; PLAY_CARD with the card kept)
    END_ACTIONS,      // end of turn: Move a Leader (pieces = leaders; MOVE leader hex), or DECLINE
    BONUS_DIE,        // before a roll: spend a token for Battle Bonus / Shower Shooting (SPEND), or DECLINE
    AMBUSH,           // the opponent may play Ambush: pieces = units that may ambush (SELECT_PIECE), or DECLINE
    SOLO_FLIP,        // CDG Solo System: turn a face-down card (options = slot letters), CHOOSE_CARD|slot
    SOLO_KEEP,        // Power of Three, end of turn: the card to keep (cards), CHOOSE_CARD|card
    GAME_OVER
  }

  public final Kind kind;
  public final Side side;
  /** English prompt (logs, tests); the UI renders {@link #msg} in the reader's language. */
  public final String prompt;
  public final Msg msg;
  public final List<Hex> hexes = new ArrayList<>();
  public final List<Integer> pieces = new ArrayList<>();
  public final List<Card> cards = new ArrayList<>();
  public final List<String> options = new ArrayList<>();
  /** Inspired actions that would be offered but for this turn's token allowance being used: shown greyed, never chosen
   *  (Mark, 30 Dec 2026: "you can display such options greyed out when the token budget(1) is spent to the turn"). */
  public final List<String> spent = new ArrayList<>();
  public int max;             // IGNORE_FLAGS maximum, or remaining selections
  /** IGNORE_FLAGS: the least the player may choose (the flags ignored by themselves, core FlagIgnore.askForMore), else 0. */
  public int min;
  public boolean canDecline;  // DECLINE allowed
  /** The piece this decision is about (the retreating unit, the advancing unit, the defender...), or 0. */
  public int subject;

  public Decision(Kind k, Side s, Msg msg, String english) { kind = k; side = s; this.msg = msg; this.prompt = english; }
  /** A copy with these cards instead (hidden hands: this computer's view of its own cards). */
  public Decision copyWithCards(List<Card> cs) {
    Decision d = new Decision(kind, side, msg, prompt);
    d.hexes.addAll(hexes); d.pieces.addAll(pieces); d.options.addAll(options); d.spent.addAll(spent); d.cards.addAll(cs); d.max = max; d.min = min; d.canDecline = canDecline; d.subject = subject;
    return d;
  }
  @Override public String toString() {
    return kind + " (" + side + "): " + prompt + (hexes.isEmpty() ? "" : " hexes=" + hexes) + (pieces.isEmpty() ? "" : " pieces=" + pieces)
        + (options.isEmpty() ? "" : " options=" + options) + (cards.isEmpty() ? "" : " cards=" + cards) + (max > 0 ? " max=" + max : "");
  }
}
