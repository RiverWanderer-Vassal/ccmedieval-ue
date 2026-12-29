// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccmue.engine.Board.Flank;

/** The 65 Command cards (rule book, Command Cards). Section orders are {left, center, right}; -1 = equal to Command. */
public enum Card {
  //                                           n   L   C   R
  SCOUT("Scout",                               3,  0,  0,  0, Group.SECTION),
  ORDER_2_LEFT("Order Two Units Left",         3,  2,  0,  0, Group.SECTION),
  ORDER_2_CENTER("Order Two Units Center",     4,  0,  2,  0, Group.SECTION),
  ORDER_2_RIGHT("Order Two Units Right",       3,  0,  0,  2, Group.SECTION),
  ORDER_3_LEFT("Order Three Units Left",       3,  3,  0,  0, Group.SECTION),
  ORDER_3_CENTER("Order Three Units Center",   4,  0,  3,  0, Group.SECTION),
  ORDER_3_RIGHT("Order Three Units Right",     3,  0,  0,  3, Group.SECTION),
  LEFT_COMMAND("Left Command",                 1, -1,  0,  0, Group.SECTION),
  CENTER_COMMAND("Center Command",             1,  0, -1,  0, Group.SECTION),
  RIGHT_COMMAND("Right Command",               1,  0,  0, -1, Group.SECTION),
  COORDINATED_ATTACK("Coordinated Attack",     2,  1,  1,  1, Group.SECTION),
  OUT_FLANKED("Out Flanked",                   2,  2,  0,  2, Group.SECTION),
  FORWARD("Forward",                           2,  2,  2,  2, Group.SECTION),
  // Troop cards: orders equal to Command
  ORDER_LIGHT("Order Light Troops",            2, Group.TROOP),
  ORDER_MEDIUM("Order Medium Troops",          2, Group.TROOP),
  ORDER_HEAVY("Order Heavy Troops",            2, Group.TROOP),
  // Leadership cards: the leader's hex plus 2 (Any Section) or 3 (a named section) adjacent linked hexes
  LEADERSHIP_ANY("Leadership Any Section",     4, Group.LEADERSHIP),
  LEADERSHIP_LEFT("Leadership Left Section",   1, Group.LEADERSHIP),
  LEADERSHIP_CENTER("Leadership Center Section", 1, Group.LEADERSHIP),
  LEADERSHIP_RIGHT("Leadership Right Section", 1, Group.LEADERSHIP),
  // Tactic cards
  AMBUSH("Ambush",                             2, Group.TACTIC),
  CLASH_OF_SHIELDS("Clash of Shields",         1, Group.TACTIC),
  COUNTER_ATTACK("Counter Attack",             2, Group.TACTIC),
  CRY_HAVOC("Cry Havoc",                       1, Group.TACTIC),
  DARKEN_THE_SKY("Darken The Sky",             1, Group.TACTIC),
  DOUBLE_TIME("Double Time",                   1, Group.TACTIC),
  FIRE_AND_CLOSE("Fire and Close",             1, Group.TACTIC),
  FIRST_STRIKE("First Strike",                 2, Group.TACTIC),
  FOOT_ONSLAUGHT("Foot Onslaught",             2, Group.TACTIC),
  LEADERS("Leaders",                           1, Group.TACTIC),
  LINE_COMMAND("Line Command",                 2, Group.TACTIC),
  MOVE_FIRE_MOVE("Move Fire Move",             1, Group.TACTIC),
  MOUNTED_CHARGE("Mounted Charge",             2, Group.TACTIC),
  RALLY("Rally",                               1, Group.TACTIC),
  // Hidden hands (cc-ue-core docs/fair-play.md rule 13; as CCN, CCA and Neptune UE): a card the fair play service dealt
  // locked to its seat, as every computer's game holds it until it is played or revealed. Never in a deck (counts 0);
  // HiddenHands binds each to a dealt card. 60: more than the 60-card deck could ever leave unseen.
  H01("Hidden card", 0, Group.HIDDEN), H02("Hidden card", 0, Group.HIDDEN), H03("Hidden card", 0, Group.HIDDEN), H04("Hidden card", 0, Group.HIDDEN), H05("Hidden card", 0, Group.HIDDEN), H06("Hidden card", 0, Group.HIDDEN), H07("Hidden card", 0, Group.HIDDEN), H08("Hidden card", 0, Group.HIDDEN), H09("Hidden card", 0, Group.HIDDEN), H10("Hidden card", 0, Group.HIDDEN), H11("Hidden card", 0, Group.HIDDEN), H12("Hidden card", 0, Group.HIDDEN), H13("Hidden card", 0, Group.HIDDEN), H14("Hidden card", 0, Group.HIDDEN), H15("Hidden card", 0, Group.HIDDEN), H16("Hidden card", 0, Group.HIDDEN), H17("Hidden card", 0, Group.HIDDEN), H18("Hidden card", 0, Group.HIDDEN), H19("Hidden card", 0, Group.HIDDEN), H20("Hidden card", 0, Group.HIDDEN), H21("Hidden card", 0, Group.HIDDEN), H22("Hidden card", 0, Group.HIDDEN), H23("Hidden card", 0, Group.HIDDEN), H24("Hidden card", 0, Group.HIDDEN), H25("Hidden card", 0, Group.HIDDEN), H26("Hidden card", 0, Group.HIDDEN), H27("Hidden card", 0, Group.HIDDEN), H28("Hidden card", 0, Group.HIDDEN), H29("Hidden card", 0, Group.HIDDEN), H30("Hidden card", 0, Group.HIDDEN), H31("Hidden card", 0, Group.HIDDEN), H32("Hidden card", 0, Group.HIDDEN), H33("Hidden card", 0, Group.HIDDEN), H34("Hidden card", 0, Group.HIDDEN), H35("Hidden card", 0, Group.HIDDEN), H36("Hidden card", 0, Group.HIDDEN), H37("Hidden card", 0, Group.HIDDEN), H38("Hidden card", 0, Group.HIDDEN), H39("Hidden card", 0, Group.HIDDEN), H40("Hidden card", 0, Group.HIDDEN), H41("Hidden card", 0, Group.HIDDEN), H42("Hidden card", 0, Group.HIDDEN), H43("Hidden card", 0, Group.HIDDEN), H44("Hidden card", 0, Group.HIDDEN), H45("Hidden card", 0, Group.HIDDEN), H46("Hidden card", 0, Group.HIDDEN), H47("Hidden card", 0, Group.HIDDEN), H48("Hidden card", 0, Group.HIDDEN), H49("Hidden card", 0, Group.HIDDEN), H50("Hidden card", 0, Group.HIDDEN), H51("Hidden card", 0, Group.HIDDEN), H52("Hidden card", 0, Group.HIDDEN), H53("Hidden card", 0, Group.HIDDEN), H54("Hidden card", 0, Group.HIDDEN), H55("Hidden card", 0, Group.HIDDEN), H56("Hidden card", 0, Group.HIDDEN), H57("Hidden card", 0, Group.HIDDEN), H58("Hidden card", 0, Group.HIDDEN), H59("Hidden card", 0, Group.HIDDEN), H60("Hidden card", 0, Group.HIDDEN);

  public enum Group { SECTION, TROOP, LEADERSHIP, TACTIC, HIDDEN }
  /** A hidden card's stand-in (hidden hands): its identity is known only to its owner's computer. */
  public boolean isHidden() { return group == Group.HIDDEN; }

  public final String title; public final int count; public final Group group;
  private final int left, center, right;
  Card(String t, int n, int l, int c, int r, Group g) { title = t; count = n; left = l; center = c; right = r; group = g; }
  Card(String t, int n, Group g) { this(t, n, 0, 0, 0, g); }

  public boolean section() { return group == Group.SECTION; }
  /** Orders in a section (-1: equal to the side's Command). Scout orders 1 unit in any section (see anySection). */
  public int orders(Flank f) { return f == Flank.LEFT ? left : f == Flank.CENTER ? center : right; }
  public boolean anySection() { return this == SCOUT; }
  /** Helmet symbol: attached leaders may be ordered to detach (all section cards, Leaders, Cry Havoc). */
  public boolean allowsDetach() { return section() || this == LEADERS || this == CRY_HAVOC; }
  /** Leadership: the section its leader must be in (null: Leadership Any Section). */
  public Flank leadershipFlank() { return this == LEADERSHIP_LEFT ? Flank.LEFT : this == LEADERSHIP_CENTER ? Flank.CENTER : this == LEADERSHIP_RIGHT ? Flank.RIGHT : null; }
  /** Linked hexes a Leadership card orders besides the leader's own hex. */
  public int linkedHexes() { return this == LEADERSHIP_ANY ? 2 : 3; }
  /** Played only in answer to the opponent (First Strike, Ambush); Ambush and Clash of Shields may also be played as a Scout. */
  public boolean reaction() { return this == FIRST_STRIKE || this == AMBUSH; }
  public boolean scoutAlternative() { return this == AMBUSH || this == CLASH_OF_SHIELDS; }

  /** The mirror card used by Counter Attack: left and right swap. */
  public Card mirrored() {
    switch (this) {
      case ORDER_2_LEFT: return ORDER_2_RIGHT; case ORDER_2_RIGHT: return ORDER_2_LEFT;
      case ORDER_3_LEFT: return ORDER_3_RIGHT; case ORDER_3_RIGHT: return ORDER_3_LEFT;
      case LEFT_COMMAND: return RIGHT_COMMAND; case RIGHT_COMMAND: return LEFT_COMMAND;
      case LEADERSHIP_LEFT: return LEADERSHIP_RIGHT; case LEADERSHIP_RIGHT: return LEADERSHIP_LEFT;
      default: return this;
    }
  }
  @Override public String toString() { return title; }
}
