// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;

import ccmue.engine.Board.Hex;
import ccmue.engine.Types.*;

/** A unit (group of blocks) or a leader block. */
public final class Piece implements ccue.engine.Msg.Ref, java.io.Serializable {
  @Override public int id() { return id; }
  public final int id;
  public Side side;             // a Wars of the Roses turncoat changes sides
  public Kind kind;             // null for a leader (a Wars of the Roses unit that dismounts changes kind)
  public final String name;     // leader name (or null for a unit)
  /** Image name (without .png) from the scenario: the army's sticker art. */
  public String art;
  public Hex hex;               // null when off the battlefield
  public int blocks;
  /** Blocks the unit started the battle with (Rally restores up to this). */
  public int startBlocks;
  public boolean gone;          // eliminated, evaded off, or a war machine crew that escaped
  /** Scenario flags: no ranged weapons ("NR"), auxilia with bows (range 3), special unit name (e.g. Sacred Band). */
  public boolean noRanged, bow, relic;
  public String special;
  /** The reserve group a piece waits off the battlefield in (null: on the battlefield from the start). */
  public String reserve;
  /** Wars of the Roses: a scenario marker on the unit (treachery group A/B/C, AMBUSH, LANCASTRIAN...), or null. */
  public String mark;
  /** Wars of the Roses: a royal (King Henry VI): never ordered, attacked or removed; no leader-symbol hits. */
  public boolean royal;
  /** Wars of the Roses ambush: the enemy may not attack this unit until its own side has ordered it. */
  public boolean hidden;
  /** Retreat hexes per flag when the scenario changes them (Wars of the Roses auxilia: 1); 0: the unit type's. */
  public int retreatPerFlag;
  /** Wars of the Roses: called in by a discarded card (Clifford's force): ordered outside the card played. */
  public boolean freeOrder;
  /** Wars of the Roses low morale (Hedgeley Moor, Hexham, Edgcote, Losecoat): Retreat and Panic for this unit alone. */
  public boolean panicky;
  /** Wars of the Roses (Tewkesbury): Queen Margaret, a leader who may not join a unit and supports her whole section. */
  public boolean queen;
  /** Wars of the Roses (Bosworth): the noble group (A, B, C) this piece waits with until the noble declares; null once he has. */
  public String noble;
  /** Norse invasions: Victory Banners the enemy gains for eliminating it (VIK07 the Raven, VIK12 Aethelwold, VIK11 the Family: 2). */
  public int worth = 1;
  /** VIK11: Hastein's family, a leader block that moves 1 hex, gives no leader-symbol hits and is captured when an enemy unit moves in. */
  public boolean family;
  /** BYZ05: the side discards a random Command card when this leader is eliminated. */
  public boolean cardLoss;
  /** BYZ04: a leader bound to his unit (never leaves it, falls with it). */
  public boolean bound;
  /** JB06: a leader in the off-map box with this unit (its id): he comes back with it. */
  public int boxWith;
  /** JB03: a baggage train hit by missile fire may not be ordered while its side's finished turns + 1 equal this. */
  public int stallUntil;
  /** JB04: a unit that dismounted keeps what it was, to mount again. */
  public Kind mountedKind; public String mountedArt; public boolean mountedBow;
  /** JB04: a leader gone into the sea comes back at the end of his side's turn numbered this (0: not at sea). */
  public int seaReturn;
  public boolean reversed;      // MS02: retreats toward the enemy baseline
  /** Battle of Tours: Frankish foot armed with the francisca, a 2-hex missile (FRANCISCA:SIDE). */
  public boolean francisca;

  // ---- per-turn state (reset at the start of each turn) ----
  public boolean ordered;
  public int moved;             // hexes moved this turn
  public boolean moveDone;      // may not move (again) this turn
  public boolean battled;       // has had its battle this turn (ranged or close)
  public boolean noBattle;      // may not battle this turn (terrain, auxilia moved 2, war machine moved, joined by a leader...)
  public boolean mustBattle;    // warriors (or Double Time warriors) that charged 2+ hexes
  public boolean detached;      // a leader ordered to detach and move alone
  public boolean leaderJoined;  // a moving leader attached to this unit: it may move no further this turn
  public int fires;             // Darken the Sky: ranged combats made (2 allowed)
  public int extraDice;         // Cry Havoc, Leaders (+1) this turn
  public boolean moveOnly;      // Cry Havoc flag: ordered to move, may not battle
  public int closeTarget;       // Fire and Close: the unit it fired on (id), which it may close on and battle
  public Hex closeHex;          // ... and where that unit stood
  public boolean initialDone;   // the first Close Combat of a charge/onslaught has been fought (its extra dice are used)
  public boolean passedThrough; // a foot unit a cavalry unit moved through (Expansion #1): may not move or battle
  public boolean ilaUnit;
  public boolean noCharge;      // 013: started, ended or crossed the stream: no charge bonus dice       // ordered by a Leadership card that took an Inspired Leadership Action
  public boolean secondMoveDone;// Move-Fire-Move: the second move has been made
  public int firstMove;         // Move-Fire-Move: hexes moved before firing
  public boolean enteredMarshThisMove;

  Piece(int id, Side side, Kind kind, String name, String art, Hex hex) {
    this.id = id; this.side = side; this.kind = kind; this.name = name; this.art = art; this.hex = hex;
    this.blocks = kind == null ? 1 : kind.blocks; this.startBlocks = blocks;
  }
  public boolean isLeader() { return kind == null; }
  /** Hexes retreated for each flag not ignored. */
  public int retreat() { return retreatPerFlag > 0 ? retreatPerFlag : kind.retreat; }
  public boolean full() { return kind != null && blocks >= startBlocks; }
  /** The unit's type as the rule book names it: Medium and Heavy Cavalry with a bow marker are Medium Bow Cavalry (MBC)
   *  and Heavy Bow Cavalry (HBC) (Crusader rules, Bow/Non-Bow Weapon Markers; Mark's rule: the game's formal unit names). */
  public String typeCode() { return kind == null ? null : bow && (kind == Kind.MC || kind == Kind.HC) ? kind.name().charAt(0) + "BC" : kind.name(); }
  /** Ranged weapons (scenario flags may take them away, or add them to auxilia bows). */
  public boolean missile() { return range() > 0; }
  /** Fire range: the unit type's, or 3 hexes for medium, heavy and super heavy cavalry the scenario arms with bows. */
  public int range() { if (kind == null || noRanged) return 0; if (kind.range > 0) return kind.range; if (francisca) return 2; return bow && (kind.mounted() || kind == Kind.M) ? 3 : 0; }   // JB01: medium infantry with bows
  public void resetTurn() {
    ordered = false; moved = 0; moveDone = battled = noBattle = mustBattle = detached = leaderJoined = false;
    fires = 0; extraDice = 0; secondMoveDone = false; firstMove = 0; enteredMarshThisMove = false;
    moveOnly = false; freeOrder = false; closeTarget = 0; closeHex = null; initialDone = false; passedThrough = false; ilaUnit = false; noCharge = false;
  }
  /** The per-turn state of another copy of this piece (a catch-up puts back the turn as it ended). */
  void copyTurn(Piece q) {
    ordered = q.ordered; moved = q.moved; moveDone = q.moveDone; battled = q.battled; noBattle = q.noBattle; mustBattle = q.mustBattle;
    detached = q.detached; leaderJoined = q.leaderJoined; fires = q.fires; extraDice = q.extraDice; secondMoveDone = q.secondMoveDone;
    firstMove = q.firstMove; enteredMarshThisMove = q.enteredMarshThisMove; moveOnly = q.moveOnly; freeOrder = q.freeOrder;
    closeTarget = q.closeTarget; closeHex = q.closeHex; initialDone = q.initialDone; passedThrough = q.passedThrough; ilaUnit = q.ilaUnit; noCharge = q.noCharge;
  }
  Piece copy() {
    Piece p = new Piece(id, side, kind, name, art, hex);
    p.kind = kind; p.blocks = blocks; p.startBlocks = startBlocks; p.gone = gone; p.reserve = reserve; p.noRanged = noRanged; p.bow = bow; p.special = special; p.relic = relic;
    p.mark = mark; p.royal = royal; p.freeOrder = freeOrder; p.hidden = hidden; p.retreatPerFlag = retreatPerFlag;
    p.panicky = panicky; p.queen = queen; p.noble = noble; p.worth = worth; p.family = family; p.cardLoss = cardLoss; p.bound = bound; p.francisca = francisca; p.boxWith = boxWith; p.stallUntil = stallUntil; p.mountedKind = mountedKind; p.mountedArt = mountedArt; p.mountedBow = mountedBow; p.seaReturn = seaReturn; p.reversed = reversed;
    p.moveOnly = moveOnly; p.closeTarget = closeTarget; p.closeHex = closeHex; p.initialDone = initialDone; p.passedThrough = passedThrough; p.ilaUnit = ilaUnit; p.noCharge = noCharge;
    p.ordered = ordered; p.moved = moved; p.moveDone = moveDone; p.battled = battled; p.noBattle = noBattle; p.mustBattle = mustBattle;
    p.detached = detached; p.leaderJoined = leaderJoined; p.fires = fires; p.extraDice = extraDice; p.secondMoveDone = secondMoveDone;
    p.firstMove = firstMove; p.enteredMarshThisMove = enteredMarshThisMove;
    return p;
  }
  @Override public String toString() { return "#" + id + " " + (isLeader() ? name : side + " " + kind) + (hex == null ? "" : " @" + hex); }
}
