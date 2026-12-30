// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.nio.file.*;
import java.util.*;

/**
 * How noisy is the planner's choice? At card-choice positions from plain bot games over every ready scenario, the
 * planner chooses with 6 play-outs per card and stance and, separately, twice with 48 (different seeds). Reports how
 * often the 6-sample choice matches the 48-sample one (card and stance; card only), and how often the two 48-sample
 * choices match each other (the floor the 48s themselves have).
 *
 *   java -cp <classes> ccmue.engine.NoiseCheck [positions, default 200]
 */
public final class NoiseCheck {
  public static void main(String[] a) throws Exception {
    int want = a.length > 0 ? Integer.parseInt(a[0]) : 200;
    List<Path> files = new ArrayList<>();
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get("engine/src/ccmue/scenarios"), "*.txt")) { for (Path p : ds) if (!p.getFileName().toString().contains(".notes")) files.add(p); }
    Collections.sort(files);
    List<Scenario> scs = new ArrayList<>();
    for (Path f : files) { try { Scenario sc = Scenario.parse(new String(Files.readAllBytes(f), "UTF-8")); if (sc.ready()) scs.add(sc); } catch (RuntimeException e) { } }
    int pos = 0, same648 = 0, card648 = 0, same4848 = 0, card4848 = 0, round = 0;
    while (pos < want && round < 20) {
      for (Scenario sc : scs) {
        if (pos >= want) break;
        long seed = 5000L + round * 7919L + sc.code.hashCode();
        Game g = new Game(sc, new Random(seed));
        try { g.start(new TreeSet<>()); } catch (RuntimeException e) { continue; }
        Random r = new Random(seed + 1); HeuristicBot b = new HeuristicBot(); RandomPlayer rp = new RandomPlayer(r);
        int cardTurn = 0, pick = 3 + new Random(seed).nextInt(10); String lastKey = null; int lastH = -1, steps = 0;
        while (g.phase() != Game.Phase.OVER && steps++ < 5000) {
          Decision d = g.decision(); if (d == null) break;
          if (d.kind == Decision.Kind.PLAY_CARD && d.options.isEmpty() && ++cardTurn == pick) {
            TurnPlanner p6 = new TurnPlanner(6), p48a = new TurnPlanner(48), p48b = new TurnPlanner(48);
            p6.search(g, d, new Random(seed * 11)); p48a.search(g, d, new Random(seed * 13)); p48b.search(g, d, new Random(seed * 17));
            if (p6.lastChoice >= 0 && p48a.lastChoice >= 0 && p48b.lastChoice >= 0) {
              int ns = HeuristicBot.STANCES; pos++;
              if (p6.lastChoice == p48a.lastChoice) same648++;
              if (p6.lastChoice / ns == p48a.lastChoice / ns) card648++;
              if (p48a.lastChoice == p48b.lastChoice) same4848++;
              if (p48a.lastChoice / ns == p48b.lastChoice / ns) card4848++;
              if (pos % 20 == 0) System.out.printf(Locale.ROOT, "%d positions: 6 v 48 same %.0f%% (card %.0f%%); 48 v 48 same %.0f%% (card %.0f%%)%n", pos,
                100.0 * same648 / pos, 100.0 * card648 / pos, 100.0 * same4848 / pos, 100.0 * card4848 / pos);
            }
            break;
          }
          String k = String.valueOf(d); int h = g.historySize(); boolean again = k.equals(lastKey) && h == lastH; lastKey = k; lastH = h;
          try { g.apply(again ? rp.choose(g) : b.choose(g, r)); } catch (RuntimeException e) { }
        }
      }
      round++;
    }
    System.out.printf(Locale.ROOT, "FINAL %d positions: 6 v 48 same %.1f%% (card %.1f%%); 48 v 48 same %.1f%% (card %.1f%%)%n", pos,
      100.0 * same648 / pos, 100.0 * card648 / pos, 100.0 * same4848 / pos, 100.0 * card4848 / pos);
  }
}
