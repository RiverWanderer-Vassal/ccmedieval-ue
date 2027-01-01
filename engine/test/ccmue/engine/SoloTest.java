package ccmue.engine;

import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/** CDG Solo System and Power of Three: deal and display invariants through random games.
 *  Run: SoloTest <scenario files> (leave out *.notes.txt and tournaments.txt). */
public final class SoloTest {
  static int fails;
  static void ok(boolean b, String what) { if (!b) { fails++; System.out.println("FAIL " + what); } }

  public static void main(String[] a) throws Exception {
    int games = 0;
    for (String f : a) {
      if (f.endsWith(".notes.txt") || f.contains("tournaments")) continue;   // scenario notes, not scenarios (tools/tests.txt passes *.txt)
      Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(f)), "UTF-8"));
      if (!sc.ready()) continue;
      for (String mode : new String[] { "SOLO:CDG", "SOLO:PO3" }) {
        Random r = new Random(f.hashCode() + mode.length());
        Game g = new Game(sc, r);
        g.start(new TreeSet<>(Collections.singleton(mode)));
        ok(g.solo != null, sc.code + " " + mode + " no solo");
        if (g.solo == null) continue;
        games++;
        boolean cdg = mode.endsWith("CDG");
        for (Side s : Side.values()) {
          if (cdg) {
            ok(g.solo.display.get(s).size() == 5, sc.code + " five slots");
            ok(g.solo.displayCount(s) >= 5, sc.code + " " + s + " display " + g.solo.displayCount(s));
          } else ok(g.hands.get(s).size() >= 3 || sc.option("NO_DRAW", s), sc.code + " " + s + " PO3 deal " + g.hands.get(s).size());
        }
        RandomPlayer pl = new RandomPlayer(r);
        for (int step = 0; step < 400 && g.phase() != Game.Phase.OVER; step++) {
          Action x = pl.choose(g);
          if (x == null) break;
          try { g.apply(x); } catch (IllegalArgumentException e) { continue; }
          for (Side s : Side.values()) {
            if (cdg) {
              ok(g.hands.get(s).size() == g.solo.displayCount(s), sc.code + " hand mirrors display " + s + " " + g.hands.get(s).size() + "/" + g.solo.displayCount(s) + " after " + x + " turn " + g.turn());
              ok(g.solo.display.get(s).size() == 5, sc.code + " slots stay five");
              // (Solachon's Cards Remaining table adds a card to A, B, D, E at 4 to 1 left, whatever the slot holds: playsheet)
              if (g.solo.remaining.get(s) == null) for (int i = 0; i < 5; i++) ok(g.solo.display.get(s).get(i).size() <= 2, sc.code + " " + s + " slot " + i + " holds " + g.solo.display.get(s).get(i).size() + " cards after " + x);
              if (g.decision() != null && g.decision().kind == Decision.Kind.PLAY_CARD && g.decision().side == s)
                for (Card c : g.decision().cards) ok(g.hands.get(s).contains(c), sc.code + " offered card on display");
            } else ok(g.hands.get(s).size() <= 4, sc.code + " PO3 hand " + g.hands.get(s).size());
          }
          if (fails > 20) break;
        }
      }
    }
    // A slot doubled, undoubled (its second card still there) and doubled again never holds three cards.
    for (String f : a) {
      if (f.endsWith(".notes.txt") || f.contains("tournaments")) continue;
      Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(f)), "UTF-8"));
      if (!sc.ready()) continue;
      Game g = new Game(sc, new Random(7));
      g.start(new TreeSet<>(Collections.singleton("SOLO:CDG")));
      if (g.solo == null || g.solo.note(g) != null) continue;
      Side s = Side.values()[0];
      int base = g.solo.level.get(s), before = g.solo.displayCount(s);
      for (int k = 0; k < 3; k++) { g.solo.levelChanged(g, s, base + 2); g.solo.levelChanged(g, s, base); }
      g.solo.levelChanged(g, s, base + 2);
      for (int i = 0; i < 5; i++) ok(g.solo.display.get(s).get(i).size() <= 2, sc.code + " redoubled slot " + i + " holds " + g.solo.display.get(s).get(i).size());
      ok(g.solo.displayCount(s) <= before + 2, sc.code + " redoubling drew extra cards: " + before + " -> " + g.solo.displayCount(s));
      ok(g.hands.get(s).size() == g.solo.displayCount(s), sc.code + " hand mirrors display after redoubling");
      games++;
      break;
    }
    System.out.println(fails == 0 ? "SOLO OK (" + games + " games)\nALL OK" : fails + " SOLO FAILURES");
    if (fails > 0) System.exit(1);
  }
}
