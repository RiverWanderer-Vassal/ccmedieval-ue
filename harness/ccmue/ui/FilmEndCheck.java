// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
// The film end card on every battle: random games played out, the battle in figures and the special rules as they
// played out written for each, with no template left unfilled.
//   java -cp "out:build/mod:$V/*" ccmue.ui.FilmEndCheck <games each> <scenario files...>
package ccmue.ui;
import ccmue.engine.*;
import java.nio.file.*; import java.util.*;
public class FilmEndCheck {
  public static void main(String[] a) throws Exception {
    int games = Integer.parseInt(a[0]); int lines = 0, fails = 0;
    for (int i = 1; i < a.length; i++) {
      String t = new String(Files.readAllBytes(Paths.get(a[i])), "UTF-8");
      for (int k = 0; k < games; k++) {
        Game g = new Game(Scenario.parse(t), new Random(k)); g.start();
        RandomPlayer rp = new RandomPlayer(new Random(k + 7));
        for (int n = 0; n < 4000 && g.phase() != Game.Phase.OVER; n++) { Action x = rp.choose(g); if (x == null) break; if (x.type == Action.Type.CONCEDE || x.type == Action.Type.OVERRIDE) continue; try { g.apply(x); } catch (RuntimeException e) { } }
        try {
          List<String[]> r = FilmEnd.rules(g); List<String[]> f = FilmEnd.figures(g);
          for (String[] l : r) { System.out.println(g.scenario.code + " #" + k + "  " + l[1]); lines++; if (l[1].contains("{") || l[1].contains("NaN")) fails++; }
          for (String[] l : f) if (l[1].contains("{") || l[1].contains("NaN")) { fails++; System.out.println("BAD " + l[1]); }
          GameFilm.resultLines(g); GameFilm.openingLines(g); GameFilm.creditLines(g);
        } catch (RuntimeException e) { fails++; System.out.println("FAIL " + g.scenario.code + " " + e); e.printStackTrace(System.out); }
      }
    }
    System.out.println(fails == 0 ? "FilmEndCheck ALL OK (" + lines + " rule lines)" : "FilmEndCheck FAILURES " + fails);
  }
}
