// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;

/**
 * Terrain a scenario's special rule changes, for the words a hover gives (core standard "Terrain a special rule changes
 * is described by that rule", v0.210.1; Mark, 31 Dec 2026; the list in project file terrain-names/summary.md). Plain
 * swaps (rivers made fordable, 2C03's Meander River as marsh) are drawn and played as the tile they become and need
 * nothing here. This class names the rest:
 * <ul>
 * <li>the rule's own name for a hex, from the scenario's option {@code TNAME:<tile>=<name>[@hex/hex...]}, the tile being
 *     the one the scenario draws (St Albans' town ditch, Lake Ascania's shore, Faventia's fords, the Baggage Train wall);</li>
 * <li>rules that change a tile's effect: rugged hills (117, 118, 120 broken ground that blocks sight; 014 stop on entry),
 *     013's stream, MS07's Wadi Stream with its caltrops, WOTR02's stakes, the scalable walls of London.</li>
 * </ul>
 * The words themselves are looked up by the caller (keys {@code terrain.rule.<name>}, {@code ui.aid.terrainRule.*}).
 */
public final class TerrainRule {
  private TerrainRule() { }

  /** What a rule makes of one hex: its own name's key (or null), whether the effect changes, and the key of the line
   *  that says how (or null). */
  public static final class Of {
    public final String nameKey, lineKey; public final boolean changed;
    Of(String nameKey, boolean changed, String lineKey) { this.nameKey = nameKey; this.changed = changed; this.lineKey = lineKey; }
  }
  static final Of NONE = new Of(null, false, null);

  /** The rule's words for hex h, or {@link #NONE}. */
  public static Of of(Game g, Hex h) {
    if (g == null || h == null) return NONE;
    Scenario sc = g.scenario;
    Terrain t = g.board.terrain(h), drawn = sc.terrain.getOrDefault(h, Terrain.CLEAR);
    String name = named(sc, drawn, h);
    if (sc.caltrops.containsKey(h)) return new Of(name != null ? name : "terrain.rule.wadiStream", true, "ui.aid.terrainRule.caltrops");   // MS07
    if (drawn == Terrain.HILL && sc.option("HILLS_AS_BROKEN")) return new Of(name != null ? name : "terrain.rule.ruggedHill", true, "ui.aid.terrainRule.ruggedSight");   // 117-120
    if (t == Terrain.HILL && sc.option("RUGGED_HILLS")) return new Of(name != null ? name : "terrain.rule.ruggedHill", true, "ui.aid.terrainRule.ruggedStop");   // 014
    if (t == Terrain.FORDABLE_RIVER && sc.option("STREAM")) return new Of(name != null ? name : "terrain.rule.stream", true, "ui.aid.terrainRule.stream");   // 013
    if (t == Terrain.BROKEN && hasSideOption(sc, "STAKES")) return new Of(name, true, "ui.aid.terrainRule.stakes");   // WOTR02
    if ((t == Terrain.CITY_WALL || t == Terrain.CITY_GATE) && sc.option("SCALABLE_WALLS")) return new Of(name, true, "ui.aid.terrainRule.scalable");   // WOTR14
    if (g.board.blocked(h) && !t.impassable()) return new Of(name, true, "ui.aid.terrainRule.impassable");   // MM01's Baggage Train wall
    return name == null ? NONE : new Of(name, false, null);
  }

  /** The scenario's own name for a hex drawn as tile {@code drawn}: option TNAME:TILE=name, or TNAME:TILE=name@h/h. */
  static String named(Scenario sc, Terrain drawn, Hex h) {
    String all = null;
    for (String o : sc.options) {
      if (!o.startsWith("TNAME:")) continue;
      int eq = o.indexOf('='); if (eq < 0) continue;
      if (!o.substring(6, eq).equals(drawn.name())) continue;
      String rest = o.substring(eq + 1); int at = rest.indexOf('@');
      if (at < 0) { if (all == null) all = "terrain.rule." + rest; continue; }
      for (String x : rest.substring(at + 1).split("/")) { try { if (Board.parse(x.trim()).equals(h)) return "terrain.rule." + rest.substring(0, at); } catch (RuntimeException e) { /* not a hex */ } }
    }
    return all;
  }
  static boolean hasSideOption(Scenario sc, String o) { for (String x : sc.options) if (x.equals(o) || x.startsWith(o + ":")) return true; return false; }
}
