// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.nio.file.*;
import java.util.*;

/** Battle Bonus and Shower Shooting buttons (Combat.bonusApplies; Mark, 30 Dec 2026: "don't show the button if it
 *  doesn't apply"): in random games, at every combat decision, the button shows exactly when some unit (or the one
 *  picked) can declare a battle with that bonus. Args: scenario files. Prints ALL OK. */
public final class BonusButtonsTest {
  public static void main(String[] a) throws Exception {
    int checks = 0, bad = 0, shown = 0, hidden = 0;
    for (int i = 0; i < a.length; i++) {
      if (a[i].endsWith(".notes.txt") || a[i].contains("tournaments")) continue;   // scenario notes, not scenarios (tools/tests.txt passes *.txt)
      Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(a[i])), "UTF-8"));
      if (!sc.ready()) continue;
      Random r = new Random(17L * i + 3);
      Game g = new Game(sc, r); RandomPlayer pl = new RandomPlayer(r);
      g.start();
      for (int steps = 0; g.phase() != Game.Phase.OVER && steps < 2000; steps++) {
        Decision d = g.decision();
        if (d != null && d.kind == Decision.Kind.COMBAT && steps % 2 == 0) {
          List<Integer> picks = new ArrayList<>(); picks.add(null); picks.addAll(d.pieces);
          for (String bonus : new String[] { "BB", "SHOWER" }) for (Integer only : picks) {
            boolean says = Combat.bonusApplies(g, d.side, bonus, only), can = false;
            for (int id : d.pieces) {
              if (only != null && only != id || can) continue;
              Piece p = g.piece(id);
              for (Board.Hex t : g.targets(p)) {
                if (t.equals(p.hex)) continue;   // MS05's Break the Siege (a storm of the unit's own hex) takes no bonus: declare ignores it
                Game c = g.copyOrReplay();
                try { c.apply(new Action(Action.Type.ATTACK, String.valueOf(id), t.toString(), bonus)); can = true; break; } catch (IllegalArgumentException | IllegalStateException e) { }
              }
            }
            checks++; if (says) shown++; else hidden++;
            if (says != can) { bad++; if (bad < 10) System.out.println("FAIL " + sc.code + " " + bonus + " unit " + only + ": button " + says + ", declare " + can); }
          }
        }
        try { g.apply(pl.choose(g)); } catch (IllegalArgumentException e) { }
      }
    }
    System.out.println(checks + " checks, shown " + shown + ", hidden " + hidden);
    System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED");
    if (bad > 0) System.exit(1);
  }
}
