// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.Game;
import java.util.*;

/**
 * Core v0.249.0 "Module versions" (6): every option a new game can start with has an entry in {@link Versions} (core
 * RuleVersions), so an older module that opens it is told to update instead of playing a rule the old way. Starts the
 * options the way the module does: every option switched on by default (Game.startAction), each choice the scenario
 * browser offers, and the module's own additions at the start (the dice game, hidden hands, sign-in; Setup.beginGame).
 *   java -cp <classes> ccmue.vassal.VersionsCheck
 */
public final class VersionsCheck {
  static int fails;
  static void check(boolean ok, String what) { if (!ok) fails++; System.out.println((ok ? "ok   " : "FAIL ") + what); }

  public static void main(String[] a) {
    List<Set<String>> games = new ArrayList<>();
    Set<String> plain = new TreeSet<>(); games.add(plain);   // two players at one table, nothing ticked
    Set<String> online = new TreeSet<>(Arrays.asList("DICE:abc123", ccmue.engine.HiddenHands.OPTION, ccmue.engine.HiddenHands.PROOF,
        ccmue.engine.HiddenHands.ROLLS, ccue.vassal.FairPlaySignIn.OPTION, Game.TOUCH_MOVE, Game.COMPETITIVE, Game.CONFIRM_ROLLS));
    games.add(online);   // two players online, every tick the browser offers
    games.add(new TreeSet<>(Arrays.asList(ccmue.ui.ScenarioBrowser.PLAY_MANUAL, Game.TOUCH_MOVE)));   // Manual play
    for (String s : new String[] { "CDG", "PO3", "OPEN" }) games.add(new TreeSet<>(Collections.singleton("SOLO:" + s)));   // solo systems
    games.add(new TreeSet<>(Collections.singleton(ccue.seat.SeatPlayers.option("TOP", "STANDARD", CCMUEModule.VERSION, null))));   // against Varrobot
    games.add(new TreeSet<>(Arrays.asList("TOURNAMENT:t1:R1:G1:P0:TOP", "DICE:x")));   // a tournament game
    games.add(new TreeSet<>(Collections.singleton(ccue.results.MatchScore.OPTION + "abc")));   // a Match's return game
    for (Set<String> o : games) {
      List<String> opts = new ArrayList<>(Game.startAction(o).args); opts.remove("START");
      List<String> un = Versions.LIST.unlisted(opts);
      check(un.isEmpty(), "every option of a new game is listed " + o + (un.isEmpty() ? "" : ": unlisted " + un));
    }
    Set<String> all = new TreeSet<>(Game.startAction(online).args);
    check(Versions.compare(Versions.needs(all), "0.0.167") >= 0, "a new online game needs at least 0.0.167 (" + Versions.needs(all) + ")");
    check(Versions.compare(Versions.needs(all), CCMUEModule.VERSION) <= 0, "never more than this module (" + CCMUEModule.VERSION + ")");
    check(Versions.LIST.newerThan(CCMUEModule.VERSION).isEmpty(), "no entry newer than this module " + Versions.LIST.newerThan(CCMUEModule.VERSION));
    check(Versions.compare(Versions.needs(new TreeSet<>(Arrays.asList("LR1"))), "0.0.33") == 0, "an old game still needs what it did (LR1: 0.0.33)");
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
