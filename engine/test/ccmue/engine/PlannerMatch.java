// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.ai.*;
import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/**
 * Paired games: the turn planner ({@link TurnPlanner}) against the first-level bot ({@link HeuristicBot}) in every ready
 * scenario given, each seed played twice with the sides swapped, so the scenario's own lean cancels out. Prints a line
 * per pair and the planner's share of the games won.
 *
 *   java -cp <classes> ccmue.engine.PlannerMatch [pairs per scenario, default 2] [--scen all|<code>,...] [--seed base]
 *        [--dir engine/src/ccmue/scenarios]
 */
public final class PlannerMatch {
  public static void main(String[] a) throws Exception {
    int n = 2; long base = 1; String scen = "all", dir = "engine/src/ccmue/scenarios";
    for (int i = 0; i < a.length; i++) {
      if (a[i].equals("--scen")) scen = a[++i]; else if (a[i].equals("--dir")) dir = a[++i]; else if (a[i].equals("--seed")) base = Long.parseLong(a[++i]);
      else n = Integer.parseInt(a[i]);
    }
    Set<String> want = scen.equals("all") ? null : new HashSet<>(Arrays.asList(scen.split(",")));
    AiRules rules = new AiRules();
    List<Path> files = new ArrayList<>();
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get(dir), "*.txt")) { for (Path p : ds) if (!p.getFileName().toString().contains(".notes")) files.add(p); }
    Collections.sort(files);
    int won = 0, lost = 0, other = 0; long t0 = System.currentTimeMillis(), searched = 0, nanos = 0;
    Map<String, int[]> per = new TreeMap<>();
    for (Path f : files) {
      Scenario sc; try { sc = Scenario.parse(new String(Files.readAllBytes(f), "UTF-8")); } catch (RuntimeException e) { continue; }
      if (want != null && !want.contains(sc.code)) continue;
      if (!sc.ready()) continue;
      for (int i = 0; i < n; i++) {
        long seed = base * 1000003L + 1000L * (i + 1) + 31L * sc.code.hashCode();
        StringBuilder line = new StringBuilder(sc.code + " seed " + seed + ":");
        for (Side ps : Side.values()) {
          Game g = new Game(sc, new Random(seed));
          try { g.start(new TreeSet<>()); } catch (RuntimeException e) { line.append(" cannot start"); break; }
          TurnPlanner tp = new TurnPlanner();
          Map<Side, Bot<Game, Action>> seats = new EnumMap<>(Side.class);
          seats.put(ps, new Guard<>(rules, tp)); seats.put(ps.other(), new Guard<>(rules, new HeuristicBot()));
          Map<Side, Random> rand = new EnumMap<>(Side.class); rand.put(Side.TOP, new Random(seed * 7919 + 13)); rand.put(Side.BOTTOM, new Random(seed * 104729 + 3));
          Match.Outcome o = Match.play(rules, g, seats, rand, 20000, EnumSet.noneOf(Side.class), null);
          searched += tp.searched; nanos += tp.nanos;
          int[] r = per.computeIfAbsent(sc.code, k -> new int[3]);
          String res;
          if (o.over && o.winner == ps) { won++; r[0]++; res = "W"; } else if (o.over && o.winner == ps.other()) { lost++; r[1]++; res = "L"; } else { other++; r[2]++; res = "D"; }
          line.append(" planner ").append(ps).append(' ').append(res).append(' ').append(g.banners(ps)).append('-').append(g.banners(ps.other()));
        }
        System.out.println(line); System.out.flush();
      }
    }
    for (Map.Entry<String, int[]> e : per.entrySet()) System.out.printf("%-8s %d-%d-%d%n", e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]);
    int tot = won + lost + other;
    System.out.printf(Locale.ROOT, "planner v first level: %d-%d-%d of %d = %.1f%% (%.2f s per card choice, %.0f min)%n", won, lost, other, tot,
      tot == 0 ? 0 : 100.0 * (won + 0.5 * other) / tot, searched == 0 ? 0 : nanos / 1e9 / searched, (System.currentTimeMillis() - t0) / 60000.0);
  }
}
