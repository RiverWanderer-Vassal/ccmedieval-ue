// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.*;
import java.nio.file.*;
import java.util.*;

/**
 * Rolls made here are never the same fixed dice (found 2 Jan 2027 in Mark's games: after a game was rebuilt from its
 * record, as on opening a save, Back or Reset, every roll, the player's and Varrobot's, came from new Random(0)'s
 * sequence; and a step tried on a copy to see whether it ends the turn kept the copy's dice).
 *  1. A game rebuilt for play (CCMUEModule.rebuilt) rolls afresh: the same step on two rebuilds of the same record gets
 *     different dice, and none of them is one of new Random(0)'s first seeds.
 *  2. CCMUEModule.endsTurnOn leaves the step it tried without dice.
 *   java -cp <classes> ccmue.vassal.FreshDiceCheck engine/src/ccmue/scenarios/001.txt
 */
public final class FreshDiceCheck {
  static int fails;
  static void check(boolean ok, String what) { if (!ok) fails++; System.out.println((ok ? "ok   " : "FAIL ") + what); }
  static String seedOf(Action a) { String e = a.encode(); int i = e.indexOf("~SL:"); if (i < 0) return null; String s = e.substring(i + 4); int j = s.indexOf('|'); return j < 0 ? s : s.substring(0, j); }

  public static void main(String[] a) throws Exception {
    Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(a.length > 0 ? a[0] : "engine/src/ccmue/scenarios/001.txt")), "UTF-8"));
    Set<String> fixed = new HashSet<>(); Random r0 = new Random(0);
    for (int k = 0; k < 2000; k++) { StringBuilder s = new StringBuilder(); for (int i = 0; i < 32; i++) s.append(String.format("%02x", (byte) r0.nextInt(256))); fixed.add(s.toString()); }
    // a game played to a step that rolls (RandomPlayer until a step draws)
    Game g = new Game(sc); g.start(new TreeSet<>(Collections.singleton("AI:TOP:STANDARD:0.0.173:")));
    Random rnd = new Random(7); Action roller = null; List<String> before = null;
    for (int n = 0; n < 2000 && roller == null && g.phase() != Game.Phase.OVER; n++) {
      Action x = new RandomPlayer(rnd).choose(g); if (x == null) break;
      List<String> h = g.encodedHistory();
      try { g.apply(x); } catch (RuntimeException e) { continue; }
      if (seedOf(x) != null && n > 3) { roller = Action.decode(x.encode()).fresh(); before = h; }
    }
    check(roller != null, "found a step that rolls: " + roller);
    if (roller == null) { System.out.println(fails + " FAILED"); System.exit(1); }
    Set<String> seeds = new HashSet<>(); int inFixed = 0;
    for (int i = 0; i < 6; i++) {
      Game live = CCMUEModule.rebuilt(sc, before);
      Action x = roller.fresh(); live.apply(x);
      String s = seedOf(x); seeds.add(s); if (fixed.contains(s)) inFixed++;
    }
    check(seeds.size() == 6, "six rebuilds of the same record roll the same step six different ways (" + seeds.size() + " different)");
    check(inFixed == 0, "no roll after a rebuild is one of new Random(0)'s seeds (" + inFixed + " were)");
    // 2. the turn-end test leaves the step without dice
    Game live = CCMUEModule.rebuilt(sc, before);
    Action x = roller.fresh();
    CCMUEModule.endsTurnOn(live, x);
    check(seedOf(x) == null, "trying the step on a copy leaves it without dice (" + x.encode() + ")");
    live.apply(x); String s1 = seedOf(x);
    check(s1 != null && !fixed.contains(s1), "the step then rolls afresh in the game itself");
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
