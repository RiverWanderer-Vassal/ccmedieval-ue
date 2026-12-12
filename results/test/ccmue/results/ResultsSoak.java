// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.results;

import ccmue.engine.*;
import ccue.results.Summariser;
import java.nio.file.*;
import java.util.*;

/**
 * Results proof (cc-ue-core handover): random games on every ready scenario, each summarised by replaying its history
 * through the hooks. Checks: the replayed winner is the live winner; luck over all dice is within chance; no unmapped
 * roll titles; and lists luck by purpose so a bias in any one kind of roll shows.
 *   java -cp <engine>:<core results>:<hooks>:<test> ccmue.results.ResultsSoak <games per scenario> <scenario files…>
 */
public final class ResultsSoak {
  @SuppressWarnings("unchecked")
  public static void main(String[] a) throws Exception {
    int games = Integer.parseInt(a[0]);
    CCMResults hooks = new CCMResults();
    int played = 0, mismatched = 0, failed = 0;
    double dice = 0, hits = 0, expected = 0;
    Map<String, double[]> byPurpose = new TreeMap<>();
    Set<String> unmapped = new TreeSet<>();
    Map<String, Integer> reasons = new TreeMap<>();
    for (int i = 1; i < a.length; i++) {
      Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(a[i])), "UTF-8"));
      if (!sc.ready()) continue;
      for (int k = 0; k < games; k++) {
        Random r = new Random(k * 104729L + i);
        Game g = new Game(sc, r); RandomPlayer pl = new RandomPlayer(r);
        try {
          g.start();
          int steps = 0, rejects = 0;
          while (g.phase() != Game.Phase.OVER && steps < 20000) {
            try { g.apply(pl.choose(g)); rejects = 0; steps++; } catch (IllegalArgumentException e) { if (++rejects > 200) throw new IllegalStateException("stuck"); }
          }
          if (g.phase() != Game.Phase.OVER) throw new IllegalStateException("no end");
          Map<String, Object> s = Summariser.summarise(hooks, sc.code, g.encodedHistory(), null, sc.code + "-" + k, null);
          played++;
          Map<String, Object> res = (Map<String, Object>) s.get("result");
          String live = g.isDraw() ? null : g.winner().name();
          if (!Objects.equals(live, res.get("winner")) || g.isDraw() != "draw".equals(res.get("outcome"))) { mismatched++; System.out.println("MISMATCH " + sc.code + " " + k + ": live " + live + " summary " + res.get("winner")); }
          reasons.merge(String.valueOf(res.get("reason")), 1, Integer::sum);
          Map<String, Object> dm = (Map<String, Object>) s.get("dice");
          for (Object side : dm.values()) {
            Map<String, Object> d = (Map<String, Object>) side;
            dice += ((Number) d.get("dice")).doubleValue(); hits += ((Number) d.get("hits")).doubleValue();
            Object e = d.get("expectedHits"); if (e == null) throw new IllegalStateException("expected hits unknown");
            expected += ((Number) e).doubleValue();
            Object um = d.get("unmappedTitles"); if (um != null) unmapped.addAll((List<String>) um);
            Map<String, Object> bp = (Map<String, Object>) d.get("byPurpose");
            if (bp != null) for (Map.Entry<String, Object> pe : bp.entrySet()) {
              Map<String, Object> pm = (Map<String, Object>) pe.getValue();
              double[] acc = byPurpose.computeIfAbsent(pe.getKey(), x -> new double[3]);
              acc[0] += ((Number) pm.get("dice")).doubleValue(); acc[1] += ((Number) pm.get("hits")).doubleValue(); acc[2] += ((Number) pm.get("expectedHits")).doubleValue();
            }
          }
        } catch (Throwable t) { failed++; System.out.println("FAIL " + sc.code + " " + k + ": " + t); }
      }
    }
    System.out.printf("GAMES %d summarised, %d winner mismatches, %d failed%n", played, mismatched, failed);
    System.out.printf("DICE %.0f, hits %.0f, expected %.1f, luck per 100 dice %+.2f (one sd about %.2f)%n", dice, hits, expected, 100 * (hits - expected) / dice, 100 * Math.sqrt(expected * (1 - expected / Math.max(1, dice))) / dice);
    for (Map.Entry<String, double[]> e : byPurpose.entrySet()) { double[] v = e.getValue(); System.out.printf("  %-14s dice %7.0f hits %7.0f expected %8.1f luck/100 %+.2f%n", e.getKey(), v[0], v[1], v[2], v[0] > 0 ? 100 * (v[1] - v[2]) / v[0] : 0); }
    System.out.println("END REASONS " + reasons);
    System.out.println("UNMAPPED " + unmapped);
  }
}
