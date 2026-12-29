// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.util.*;

/**
 * Inspired Actions (rule book, Inspired Actions; Expansion #1, Inspired Action Reference Sheets). Each army has a sheet
 * listing the Inspired Leadership Actions it may take when it plays a Leadership card (spending one token) and the
 * Battlefield Actions it may take in its own or the opponent's turn (one token each).
 */
public final class Inspired {
  private Inspired() {}

  /** Inspired Leadership Actions: how the units a Leadership card ordered act this turn. */
  public enum Leadership {
    MOUNTED_CHARGE, FOOT_ONSLAUGHT, RALLY, FIRE_AND_CLOSE, DARKEN_THE_SKY, MOVE_FIRE_MOVE, REDEPLOY,
    FIGHTING_MARCH, LINE_COMMAND, HIT_AND_RUN, BERSERK, DIVINE_LIGHT
  }

  /** Battlefield Actions: one unit or leader, one token. */
  public enum Battlefield { MOVE_A_LEADER, BATTLE_BONUS, BRAVERY, SHOWER_SHOOTING, LIGHT_CAVALRY_SWARM, RECALL, RALLY_ON_LEADER, SHIELD_WALL }

  /**
   * An army's reference sheet, with the variations between the sheets: extra dice for super heavy charges, the Move Fire
   * Move units (light units, or ranged units firing with an extra die), Battle Bonus dice, Bravery (one flag or all).
   */
  public static final class Sheet {
    public final String id;
    public final List<Leadership> leadership; public final List<Battlefield> battlefield;
    public final boolean superHeavyCharge2, mfmRanged, bravelyAll; public final int battleBonus;
    Sheet(String id, List<Leadership> l, List<Battlefield> b, boolean sh2, boolean mfmRanged, int bonus, boolean all) {
      this.id = id; leadership = l; battlefield = b; superHeavyCharge2 = sh2; this.mfmRanged = mfmRanged; battleBonus = bonus; bravelyAll = all;
    }
    public boolean has(Leadership l) { return leadership.contains(l); }
    public boolean has(Battlefield b) { return battlefield.contains(b); }
  }

  private static final Map<String, Sheet> SHEETS = new LinkedHashMap<>();
  private static void sheet(String id, List<Leadership> l, List<Battlefield> b, boolean sh2, boolean mfmRanged, int bonus, boolean all) {
    SHEETS.put(id, new Sheet(id, l, b, sh2, mfmRanged, bonus, all));
  }
  static {
    List<Battlefield> core = Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.BRAVERY);
    // Core game: Byzantine (also Roman) and Sassanid Persian (also Hun, Vandal) sheets
    sheet("BYZ", Arrays.asList(Leadership.MOUNTED_CHARGE, Leadership.FOOT_ONSLAUGHT, Leadership.RALLY, Leadership.FIRE_AND_CLOSE,
        Leadership.DARKEN_THE_SKY, Leadership.MOVE_FIRE_MOVE), core, true, false, 1, false);
    sheet("SAS", Arrays.asList(Leadership.MOUNTED_CHARGE, Leadership.RALLY, Leadership.REDEPLOY, Leadership.FIRE_AND_CLOSE,
        Leadership.DARKEN_THE_SKY, Leadership.MOVE_FIRE_MOVE), core, true, false, 1, false);
    // Expansion #1
    sheet("CRUSADER", Arrays.asList(Leadership.MOUNTED_CHARGE, Leadership.FOOT_ONSLAUGHT, Leadership.RALLY, Leadership.FIGHTING_MARCH),
        Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.BRAVERY, Battlefield.RECALL, Battlefield.RALLY_ON_LEADER), false, false, 1, true);
    sheet("TURK", Arrays.asList(Leadership.MOUNTED_CHARGE, Leadership.FIRE_AND_CLOSE, Leadership.RALLY, Leadership.MOVE_FIRE_MOVE, Leadership.DARKEN_THE_SKY),
        Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.SHOWER_SHOOTING, Battlefield.BRAVERY, Battlefield.LIGHT_CAVALRY_SWARM), false, true, 1, true);
    sheet("FATIMID", Arrays.asList(Leadership.MOUNTED_CHARGE, Leadership.FOOT_ONSLAUGHT, Leadership.RALLY, Leadership.LINE_COMMAND, Leadership.DARKEN_THE_SKY),
        Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.SHOWER_SHOOTING, Battlefield.BRAVERY), false, true, 2, true);
    sheet("AYYUBID", Arrays.asList(Leadership.MOUNTED_CHARGE, Leadership.MOVE_FIRE_MOVE, Leadership.HIT_AND_RUN, Leadership.FOOT_ONSLAUGHT,
        Leadership.DARKEN_THE_SKY, Leadership.RALLY),
        Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.SHOWER_SHOOTING, Battlefield.BRAVERY, Battlefield.LIGHT_CAVALRY_SWARM), true, true, 1, true);
    // Community sheets (Norse invasions of England, in the 2.2 module)
    sheet("VIKING", Arrays.asList(Leadership.FOOT_ONSLAUGHT, Leadership.RALLY, Leadership.BERSERK, Leadership.LINE_COMMAND),
        Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.SHIELD_WALL, Battlefield.BRAVERY), false, false, 1, false);
    sheet("SAXON", Arrays.asList(Leadership.FOOT_ONSLAUGHT, Leadership.RALLY, Leadership.DIVINE_LIGHT, Leadership.LINE_COMMAND),
        Arrays.asList(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS, Battlefield.SHIELD_WALL, Battlefield.BRAVERY), false, false, 1, false);
  }
  static {
    // Norse invasions (VIK05-07): "Vikings use all Inspired Actions": every action of the core game's two sheets
    List<Leadership> all = new ArrayList<>(SHEETS.get("BYZ").leadership);
    for (Leadership l : SHEETS.get("SAS").leadership) if (!all.contains(l)) all.add(l);
    sheet("ALL", all, SHEETS.get("BYZ").battlefield, true, false, 1, false);
  }
  public static Sheet sheet(String id) { Sheet s = SHEETS.get(id == null ? "BYZ" : id); return s != null ? s : SHEETS.get("BYZ"); }
  public static Set<String> sheetIds() { return SHEETS.keySet(); }

  /** Inspired Leadership Actions implemented by the engine so far (the rest are offered once encoded). */
  public static final EnumSet<Leadership> LEADERSHIP_DONE = EnumSet.of(Leadership.MOUNTED_CHARGE, Leadership.FOOT_ONSLAUGHT,
      Leadership.RALLY, Leadership.FIRE_AND_CLOSE, Leadership.DARKEN_THE_SKY, Leadership.MOVE_FIRE_MOVE, Leadership.REDEPLOY,
      Leadership.FIGHTING_MARCH, Leadership.LINE_COMMAND, Leadership.HIT_AND_RUN, Leadership.BERSERK, Leadership.DIVINE_LIGHT);
  public static final EnumSet<Battlefield> BATTLEFIELD_DONE = EnumSet.of(Battlefield.MOVE_A_LEADER, Battlefield.BATTLE_BONUS,
      Battlefield.BRAVERY, Battlefield.SHOWER_SHOOTING, Battlefield.RECALL, Battlefield.RALLY_ON_LEADER, Battlefield.SHIELD_WALL);
}
