// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/**
 * Back right after a Command card play (core v0.234.0, register cards.takeBack; Mark, 1 Jan 2027, 11:35): with Touch move
 * off, in an open-hands game, every opening card play of every battle is tried. A play that rolled or drew stays (the
 * step is revealed); any other is taken back: the history less that step asks the same side for a card again, with the
 * card back in its hand. With Touch move on nothing is taken back. Hidden hands: HiddenHandsTest takes plays back on two
 * computers (core v0.237.0).
 *   CardTakeBackTest <scenario files…>
 */
public class CardTakeBackTest {
  static int pass, fail;
  static void check(boolean ok, String what) { if (ok) pass++; else { fail++; if (fail < 40) System.out.println("FAIL: " + what); } }
  public static void main(String[] args) throws Exception {
    int plays = 0, back = 0, stay = 0, battles = 0;
    for (String f : args) {
      if (f.endsWith(".notes.txt") || f.contains("tournaments")) continue;
      String t = new String(Files.readAllBytes(Paths.get(f)), "UTF-8");
      Scenario sc;
      try { sc = Scenario.parse(t); } catch (RuntimeException e) { continue; }
      Game g = new Game(sc, new Random(7)); g.start();
      Decision d = g.decision();
      if (d == null || d.kind != Decision.Kind.PLAY_CARD || d.side == null) continue;
      battles++;
      check(!g.touchMove(), sc.code + ": Touch move off by default");
      List<String> h0 = g.encodedHistory();
      for (Card c : new LinkedHashSet<>(d.cards)) {
        Game p = Game.replay(sc, h0);
        try { p.apply(new Action(Action.Type.PLAY_CARD, c.name())); } catch (IllegalArgumentException e) { continue; }
        plays++;
        if (p.lastStepRevealed()) { stay++; continue; }
        List<String> h = p.encodedHistory();
        Game b = Game.replay(sc, h.subList(0, h.size() - 1));
        Decision bd = b.decision();
        check(bd != null && bd.kind == Decision.Kind.PLAY_CARD && bd.side == d.side, sc.code + " " + c + ": taken back, the card play is asked again");
        check(b.hand(d.side).contains(c) && b.hand(d.side).size() == g.hand(d.side).size(), sc.code + " " + c + ": taken back, the card is in the hand again");
        back++;
      }
    }
    // Touch move on: the module refuses every Back (CCMUEModule.requestUndo and BackReset's canUndo ask Game.touchMove)
    for (String f : args) {
      if (f.endsWith(".notes.txt")) continue;
      Scenario sc; try { sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(f)), "UTF-8")); } catch (RuntimeException e) { continue; }
      Game g = new Game(sc, new Random(7)); g.start(new TreeSet<>(Collections.singleton(Game.TOUCH_MOVE)));
      check(g.touchMove(), "Touch move on: Back refused");
      break;
    }
    System.out.println(battles + " battles, " + plays + " opening card plays: " + back + " can be taken back, " + stay + " stay (drew or rolled)");
    check(back > 0, "some card plays can be taken back");
    System.out.println(fail == 0 ? "CardTakeBackTest ALL OK (" + pass + ")" : "CardTakeBackTest FAILURES: " + fail);
    System.exit(fail == 0 ? 0 : 1);
  }
}
