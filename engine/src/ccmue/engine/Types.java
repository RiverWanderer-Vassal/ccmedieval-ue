// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.util.*;

/**
 * Core enums and unit data for Commands & Colors: Medieval: the core rule book (2nd printing, 2023) and Expansion #1,
 * The Crusades (2024, Crusades Units recap and unit reference sheets).
 */
public final class Types {
  private Types() {}

  /** The colour of a unit's symbol, which the battle dice hit: green circle, blue triangle, red square. */
  public enum Weight { LIGHT, MEDIUM, HEAVY }

  /**
   * Armour class, lowest to highest (Expansion #1, Armor Class clarification): Light, Medium, Heavy, Heavy Knight,
   * Super Heavy. A unit hit on swords in Close Combat by a unit of a lower class ignores the first sword.
   */
  public enum Armour { LIGHT, MEDIUM, HEAVY, KNIGHT, SUPER }

  /** Battle die faces: one of each (rule book, Battle Dice). */
  public enum Face {
    LIGHT, MEDIUM, HEAVY, LEADER, FLAG, SWORD;
    public static final Face[] DIE = { LIGHT, MEDIUM, HEAVY, LEADER, FLAG, SWORD };
    public static Face of(Weight w) { return w == Weight.LIGHT ? LIGHT : w == Weight.MEDIUM ? MEDIUM : HEAVY; }
    public Weight weight() { return this == LIGHT ? Weight.LIGHT : this == MEDIUM ? Weight.MEDIUM : this == HEAVY ? Weight.HEAVY : null; }
  }

  /** Who a unit may Evade (rule book, Unit Evade; Expansion #1 recap). */
  public enum Evade { NEVER, ALWAYS, FOOT_AND_HIGHER_MOUNTED, FOOT }

  /**
   * A unit type. Values from the unit reference sheets: blocks, movement (hexes; hexes and still battle), Close Combat
   * dice (also Battle Back), fire range (0: no missile weapons unless the scenario arms the unit with bows), retreat
   * hexes per flag, sword hits in Close Combat, Evade.
   */
  public enum Kind {
    //                                    foot   weight        armour          mv mvB cc rng ret swords evade
    LB("Light Bow Infantry",              true,  Weight.LIGHT,  Armour.LIGHT,   2, 2, 2, 4, 2, false, Evade.ALWAYS),
    A("Auxilia Infantry",                 true,  Weight.LIGHT,  Armour.LIGHT,   2, 2, 2, 2, 2, true,  Evade.NEVER),
    AB("Auxilia Bow Infantry",            true,  Weight.LIGHT,  Armour.LIGHT,   2, 2, 2, 4, 2, true,  Evade.NEVER),
    W("Warrior Infantry",                 true,  Weight.MEDIUM, Armour.MEDIUM,  1, 1, 3, 0, 2, true,  Evade.NEVER),
    M("Medium Infantry",                  true,  Weight.MEDIUM, Armour.MEDIUM,  2, 1, 3, 0, 1, true,  Evade.NEVER),
    MXB("Medium Crossbow Infantry",       true,  Weight.MEDIUM, Armour.MEDIUM,  2, 1, 2, 4, 1, true,  Evade.NEVER),
    H("Heavy Infantry",                   true,  Weight.HEAVY,  Armour.HEAVY,   1, 1, 4, 0, 1, true,  Evade.NEVER),
    K("Foot Knight Infantry",             true,  Weight.HEAVY,  Armour.KNIGHT,  1, 1, 4, 0, 1, true,  Evade.NEVER),
    TK("Templar Foot Knight Infantry",    true,  Weight.HEAVY,  Armour.KNIGHT,  1, 1, 4, 0, 1, true,  Evade.NEVER),
    HK("Hospitaller Foot Knight Infantry",true,  Weight.HEAVY,  Armour.KNIGHT,  1, 1, 4, 0, 1, true,  Evade.NEVER),
    LC("Light Cavalry",                   false, Weight.LIGHT,  Armour.LIGHT,   4, 4, 2, 2, 4, false, Evade.ALWAYS),
    LBC("Light Bow Cavalry",              false, Weight.LIGHT,  Armour.LIGHT,   4, 4, 2, 3, 4, false, Evade.ALWAYS),
    TLBC("Turcopole Light Bow Cavalry",   false, Weight.LIGHT,  Armour.LIGHT,   4, 4, 2, 3, 4, true,  Evade.ALWAYS),
    MC("Medium Cavalry",                  false, Weight.MEDIUM, Armour.MEDIUM,  3, 3, 3, 0, 3, true,  Evade.FOOT_AND_HIGHER_MOUNTED),
    MXBC("Medium Crossbow Cavalry",       false, Weight.MEDIUM, Armour.MEDIUM,  3, 3, 2, 4, 3, true,  Evade.FOOT_AND_HIGHER_MOUNTED),   // Liegnitz: 3 hexes, 2 dice in Close Combat, fires as MXB (4 hexes, swords) only when standing
    HC("Heavy Cavalry",                   false, Weight.HEAVY,  Armour.HEAVY,   2, 2, 4, 0, 2, true,  Evade.FOOT),
    HKC("Heavy Knight Cavalry",           false, Weight.HEAVY,  Armour.KNIGHT,  2, 2, 4, 0, 2, true,  Evade.FOOT),
    THKC("Templar Heavy Knight Cavalry",  false, Weight.HEAVY,  Armour.KNIGHT,  2, 2, 4, 0, 2, true,  Evade.FOOT),
    HHKC("Hospitaller Heavy Knight Cavalry", false, Weight.HEAVY, Armour.KNIGHT, 2, 2, 4, 0, 2, true, Evade.FOOT),
    SHC("Super Heavy Cataphract Cavalry", false, Weight.HEAVY,  Armour.SUPER,   2, 2, 4, 0, 2, true,  Evade.FOOT),
    // Community scenarios (Arab Ascendancy): the Sassanid elephant. Its rules are not in the GMT books: scenarios with
    // elephants stay marked as not yet rules-complete.
    EL("Elephant",                        false, Weight.HEAVY,  Armour.HEAVY,   2, 2, 4, 0, 2, true,  Evade.NEVER),
    // Wars of the Roses (DrOrpheus's unofficial expansion notes, New Units): artillery (2 blocks, 1 hex and no battle,
    // fire 6 hexes) and hand gunners (2 hexes and no battle, fire 3 hexes). Their dice and misfires are in Combat.
    ART("Artillery",                      true,  Weight.HEAVY,  Armour.HEAVY,   1, 0, 4, 6, 1, true,  Evade.NEVER, 2),
    LHG("Light Hand Gunners",             true,  Weight.LIGHT,  Armour.LIGHT,   2, 0, 2, 3, 2, false, Evade.ALWAYS),
    // 2C05 Mount Cadmus (C&C: Ancients' rule): a baggage wagon, one black block. Not a unit: it never battles, is never
    // attacked, shares its hex with a unit (Game.wagonAt; Game.unitAt never returns it) and moves as mounted units do.
    WAGON("Baggage Wagon",                false, Weight.MEDIUM, Armour.LIGHT,   2, 0, 0, 0, 0, false, Evade.NEVER, 1);

    public final String name; public final boolean foot; public final Weight weight; public final Armour armour;
    public final int blocks, move, moveBattle, cc, range, retreat;
    public final boolean swordsCC; public final Evade evade;
    Kind(String n, boolean foot, Weight w, Armour a, int move, int moveBattle, int cc, int range, int retreat, boolean swords, Evade e) {
      this(n, foot, w, a, move, moveBattle, cc, range, retreat, swords, e, 4);
    }
    Kind(String n, boolean foot, Weight w, Armour a, int move, int moveBattle, int cc, int range, int retreat, boolean swords, Evade e, int blocks) {
      name = n; this.foot = foot; weight = w; armour = a; this.move = move; this.moveBattle = moveBattle; this.cc = cc;
      this.range = range; this.retreat = retreat; swordsCC = swords; evade = e; this.blocks = blocks;
    }
    /** Wars of the Roses gunpowder units: no battle after moving, no fire after moving, flags from their fire may not be ignored. */
    public boolean gunpowder() { return this == ART || this == LHG; }
    public boolean mounted() { return !foot; }
    /** 2C05: a baggage wagon (not a unit; see WAGON). */
    public boolean wagon() { return this == WAGON; }
    /** Light foot for Order Light Troops and Move Fire Move moving through friends: light bow and auxilia. */
    public boolean lightFoot() { return this == LB || this == A || this == AB; }
    /** Ordered by Order Light Troops (green symbol). */
    public boolean light() { return weight == Weight.LIGHT; }
    /** Ordered by Order Medium Troops (blue symbol): medium infantry, warriors, crossbows, medium cavalry. */
    public boolean medium() { return weight == Weight.MEDIUM; }
    /** Ordered by Order Heavy Troops (red symbol): heavy, knights, super heavy. */
    public boolean heavy() { return weight == Weight.HEAVY; }
    /** Crossbows: no fire after moving; swords hit in Ranged Combat. */
    public boolean crossbow() { return this == MXB || this == MXBC; }
    /** Knights (foot and mounted) and the Military Orders. */
    public boolean knight() { return armour == Armour.KNIGHT; }
    public boolean knightCavalry() { return this == HKC || this == THKC || this == HHKC; }
    /** Templar and Hospitaller units: leader helmets always hit; mounted ignore a flag while blocks remain. */
    public boolean militaryOrder() { return this == TK || this == HK || this == THKC || this == HHKC; }
    public boolean superHeavy() { return this == SHC; }
    /** Heavy class mounted for Mounted Charge's three hexes: heavy, heavy knight and super heavy cavalry. */
    public boolean heavyMounted() { return mounted() && weight == Weight.HEAVY && this != EL; }
    /** Bonus Close Combat after a Momentum Advance without a leader: warriors, foot knights, all mounted units. */
    public boolean bonusWithoutLeader() { return this == W || knight() || mounted(); }
    /** Momentum Advance after a successful Close Combat (artillery never: Wars of the Roses notes). */
    public boolean advances() { return this != ART; }
    /** May move onto a forest hex and battle (rule book, Forest): light bow, auxilia (and auxilia bow), warriors. */
    public boolean forestFighter() { return this == LB || this == A || this == AB || this == W; }
    /** The cavalry's extra hex after a Momentum Advance (super heavy cataphracts never). */
    public boolean extraHex() { return mounted() && this != SHC && this != EL; }
    /** Light bow cavalry fire a Parthian Shot when they Evade (not Turcopoles). */
    public boolean parthian() { return this == LBC; }
  }
}
