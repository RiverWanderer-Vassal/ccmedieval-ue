// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.nio.file.*;
import java.util.*;

/**
 * Terrain a special rule changes, named as the rule does (core TerrainByRule, register terrain.byRuleCore): the hover's
 * words for one hex in each battle the list in project file terrain-names/summary.md names, and plain tiles unchanged.
 *   java -cp <classes> ccmue.engine.TerrainRuleTest   (prints ALL OK)
 */
public final class TerrainRuleTest {
  static int bad = 0;
  public static void main(String[] a) throws Exception {
    expect("WOTR01", "5,7", "Town ditch (Plays as Fordable River)");
    expect("WOTR01", "7,7", "Bridge");   // the printed fordable tiles play as bridges: a plain swap
    expect("WOTR01", "7,1", "Town buildings (Plays as Fordable River)");
    expect("WOTR06", "1,4", "Town ditch (Plays as Fordable River)");
    expect("101", "13,7", "Lake shore (Plays as River)");
    expect("105", "3,1", "Lake shore (Plays as River)");
    expect("105", "12,1", "River");   // the Orontes: an ordinary impassable river
    expect("107", "13,1", "Mediterranean coast (Plays as River)");
    expect("2C05", "1,10", "Abyss and crags (Plays as River)");
    expect("117", "6,1", "Rugged hill (Plays as Broken Ground, changed in this battle)");
    expect("014", "8,4", "Rugged hill (Plays as Hill, changed in this battle)");
    expect("013", null, null);
    expect("WOTR02", "5,7", "Broken Ground (In this battle)");
    expect("WOTR14", "4,7", "City Walls (In this battle)");
    expect("MM01", "6,10", "Baggage Train wall (Plays as Clear, changed in this battle)");
    expect("MS05", "4,7", "Moat (Plays as River)");
    expect("GI04", "2,4", "Ford (Plays as Clear)");
    expect("GI04", "1,4", "Fordable River");   // the Amone, made fordable: a plain swap
    expect("2C03", "9,1", "Marsh");
    System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED");
    if (bad > 0) System.exit(1);
  }
  static void expect(String code, String hex, String want) throws Exception {
    Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get("engine/src/ccmue/scenarios/" + code + ".txt")), "UTF-8"));
    Game g = new Game(sc, new Random(1));
    g.start(new TreeSet<>());
    if (hex == null) {   // 013: the stream's hexes, whatever they are
      for (Map.Entry<Board.Hex, Board.Terrain> e : sc.terrain.entrySet()) if (g.board.terrain(e.getKey()) == Board.Terrain.FORDABLE_RIVER) { hex = e.getKey().toString(); break; }
      want = "Stream (Plays as Fordable River, changed in this battle)";
      if (hex == null) { System.out.println("FAIL 013: no stream hex"); bad++; return; }
    }
    String got = ccmue.ui.TerrainNames.of(g, Board.parse(hex)).toString();
    boolean ok = got.equals(want);
    if (!ok) bad++;
    System.out.println((ok ? "ok   " : "FAIL ") + code + " " + hex + ": " + got + (ok ? "" : "   (wanted " + want + ")"));
  }
}
