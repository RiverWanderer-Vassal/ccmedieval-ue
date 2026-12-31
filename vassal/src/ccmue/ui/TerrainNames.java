// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;

/**
 * Terrain a scenario's special rule changes, named as the rule does (core standard "Terrain a special rule changes is
 * described by that rule", v0.210.1; Mark, 31 Dec 2026), through core {@link ccue.ui.TerrainByRule}, as Ancients. The
 * engine's {@link TerrainRule} says what a rule makes of a hex; plain swaps are drawn as the tile they play as. St Albans'
 * town ditch: "Town ditch", "Plays as Fordable River"; rugged hills: "Rugged hill", "Plays as Broken Ground, changed in
 * this battle", then the line saying how. The pieces list keeps the tiles' own names (the standard).
 */
public final class TerrainNames {
  private TerrainNames() { }

  /** The words for one hex. */
  public static ccue.ui.TerrainByRule.Shown of(Game g, Hex h) {
    Terrain t = g.board.terrain(h);
    String tile = I18n.t("terrain." + t.name());
    TerrainRule.Of r = TerrainRule.of(g, h);
    return ccue.ui.TerrainByRule.of(tile, r.nameKey == null ? null : I18n.t(r.nameKey), r.changed, (k, a) -> I18n.has(k) ? I18n.t(k, a) : null);
  }
  /** The line that says how the rule changes the hex in this battle, or null. */
  public static String line(Game g, Hex h) {
    TerrainRule.Of r = TerrainRule.of(g, h);
    if (!r.changed) return null;
    if ("ui.aid.terrainRule.caltrops".equals(r.lineKey)) return I18n.t(r.lineKey, I18n.side(g, g.scenario.caltrops.get(h)));   // whose cavalry the caltrops hurt
    if ("ui.aid.terrainRule.stakes".equals(r.lineKey)) { for (ccue.engine.Side s : ccue.engine.Side.values()) if (g.scenario.option("STAKES", s)) return I18n.t(r.lineKey, I18n.side(g, s)); }
    return I18n.t(r.lineKey != null ? r.lineKey : "ui.aid.terrainRule.seeNotes");
  }
  /** Whether a special rule names or changes this hex (clear ground is then not left unsaid). */
  public static boolean touched(Game g, Hex h) { TerrainRule.Of r = TerrainRule.of(g, h); return r.nameKey != null || r.changed; }
}
