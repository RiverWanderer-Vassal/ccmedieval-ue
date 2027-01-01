// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.nio.file.*;
import java.util.*;

/** Rules notes (core RulesNote): over random games, a reason is given only for hexes the rules refuse, never for a legal
 *  move or target, never about a hidden unit, and never names a hidden unit (occupied, blocked); never throws. Prints the reasons seen and ALL OK. */
public final class RulesNotesTest {
  public static void main(String[] a) throws Exception {
    Map<String, Integer> seen = new TreeMap<>(); int checks = 0;
    for (int i = 0; i < a.length; i++) {
      if (a[i].endsWith(".notes.txt") || a[i].contains("tournaments")) continue;   // scenario notes, not scenarios (tools/tests.txt passes *.txt)
      Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(a[i])), "UTF-8"));
      if (!sc.ready()) continue;
      Random r = new Random(31L * i + 7);
      Game g = new Game(sc, r); RandomPlayer pl = new RandomPlayer(r);
      g.start();
      int steps = 0;
      while (g.phase() != Game.Phase.OVER && steps < 3000) {
        Decision d = g.decision();
        if (d != null && (d.kind == Decision.Kind.MOVE || d.kind == Decision.Kind.COMBAT) && steps % 3 == 0) {
          for (int id : d.pieces) {
            Piece p = g.piece(id); if (p.hex == null) continue;
            Set<Board.Hex> ok = d.kind == Decision.Kind.MOVE ? g.destinations(p).keySet() : new HashSet<>(g.targets(p));
            for (Piece q : g.pieces()) {
              if (q.gone || q.hex == null) continue;
              for (Board.Hex h : new Board.Hex[] { q.hex }) {
                String w = d.kind == Decision.Kind.MOVE ? g.whyNot(p, h) : g.whyNoAttack(p, h); checks++;
                if (w != null && ok.contains(h)) throw new AssertionError(sc.code + ": reason " + w + " for a legal hex " + h + " of " + p);
                if (w != null && (w.startsWith("rule.occupied") || w.startsWith("rule.blocked")) && q.hidden && q.side != p.side) throw new AssertionError(sc.code + ": reason " + w + " about a hidden unit " + q + " for " + p + " in " + d.kind);
                if (w != null) seen.merge(w.replaceAll(":.*", ""), 1, Integer::sum);
              }
            }
            for (Board.Hex n : g.board.neighbours(p.hex)) for (Board.Hex h : g.board.neighbours(n)) {
              String w = d.kind == Decision.Kind.MOVE ? g.whyNot(p, h) : g.whyNoAttack(p, h); checks++;
              if (w != null && ok.contains(h)) throw new AssertionError(sc.code + ": reason " + w + " for a legal hex " + h + " of " + p);
              if (w != null) seen.merge(w.replaceAll(":.*", ""), 1, Integer::sum);
            }
          }
        }
        Action x = pl.choose(g);
        try { g.apply(x); } catch (IllegalArgumentException e) { }
        steps++;
      }
    }
    System.out.println("checks " + checks + "; reasons seen " + seen);
    if (seen.size() < 5) throw new AssertionError("too few kinds of reason seen: " + seen);
    System.out.println("ALL OK");
  }
}
