// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.engine.Board.Hex;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.util.*;
import javax.swing.SwingUtilities;

/**
 * Core v0.251.1 "A click on an ordered unit takes the order back, visibly" (orderedClick.core; Mark, 2 Jan 2027, 09:13 UK,
 * replacing v0.250.0's pick-up click): in the ordering phase, with orders still left, a single click on a unit that has
 * its order takes the order back once the double-click time passes (the order stays until then), and the game says so;
 * the second click of a double-click keeps the order. (With every order given Medieval's engine ends the ordering by itself,
 * so core's "move on" case never arises here.) The pointer over an ordered unit says "Take back this order". Over several battles.
 *   xvfb-run java -cp <classes> ccmue.ui.OrderedClickCheck
 */
public final class OrderedClickCheck {
  static int fails, cases;
  static void check(boolean ok, String what) { if (!ok) fails++; System.out.println((ok ? "ok   " : "FAIL ") + what); }

  public static void main(String[] a) throws Exception {
    for (String code : new String[] { "001", "002", "005", "WOTR01" }) {
      Object[] h = new Object[2];
      SwingUtilities.invokeAndWait(() -> {
        Game g = new Game(Scenario.parse(Scenarios.text(code)), new Random(11));
        Standalone s = new Standalone(g); GamePanel p = s.panel = new GamePanel(s);
        p.setSize(1440, 810); Standalone.layout(p); h[0] = s; h[1] = p;
        g.start(); p.refresh();
      });
      Standalone s = (Standalone) h[0]; GamePanel p = (GamePanel) h[1];
      RandomPlayer rp = new RandomPlayer(new Random(5));
      final int[] tried = { 0 };
      for (int step = 0; step < 3000 && tried[0] < 3; step++) {
        final boolean[] done = { false };
        SwingUtilities.invokeAndWait(() -> {
          Game g = s.game; Decision d = g.decision(); if (d == null || g.phase() == Game.Phase.OVER) { done[0] = true; return; }
          if (d.kind == Decision.Kind.ORDER && d.max >= 2) {   // give one order, then click that unit with orders left
            Piece u = null; for (int id : d.pieces) { Piece q = g.piece(id); if (!q.isLeader() && q.hex != null && g.unitAt(q.hex) == q) { u = q; break; } }
            if (u != null) {
              try { g.apply(new Action(Action.Type.ORDER, String.valueOf(u.id))); } catch (RuntimeException e) { u = null; }
            }
            if (u != null && g.piece(u.id).ordered && g.decision().kind == Decision.Kind.ORDER && g.decision().max >= 1) {
              Hex hx = u.hex; int id = u.id;
              BoardCanvas b = p.board(); b.selected = null; p.refresh(); p.flashText = null;
              long t0 = System.currentTimeMillis();
              // the pointer says what a click will do
              Point2D c0 = b.centre(hx); Point2D sc = b.toScreen(c0.getX(), c0.getY());
              String tip = b.takeBackHint(hx, new MouseEvent(b, MouseEvent.MOUSE_MOVED, t0, 0, (int) sc.getX(), (int) sc.getY(), 0, false));
              cases++;
              check(I18n.t("ui.order.takeBackHint").equals(tip), code + ": the pointer says \"Take back this order\" (" + tip + ")");
              // a single click: the order waits the double-click time, then goes, and the game says so
              b.click(hx, new MouseEvent(b, MouseEvent.MOUSE_CLICKED, t0, 0, 10, 10, 1, false, MouseEvent.BUTTON1));
              check(s.game.piece(id).ordered && b.orderWait.waiting(), code + ": the order stays while the double-click time runs");
              b.flushUnorder(true);
              check(!s.game.piece(id).ordered, code + ": then the order is taken back");
              check(p.flashText != null && p.flashText.contains(I18n.t("ui.order.takenBack", I18n.piece(s.game, s.game.piece(id)))), code + ": and the game says so: " + p.flashText);
              // a double-click keeps it (and ends the ordering, core DoubleClick)
              s.game.apply(new Action(Action.Type.ORDER, String.valueOf(id)));
              b.click(hx, new MouseEvent(b, MouseEvent.MOUSE_CLICKED, t0 + 100, 0, 10, 10, 1, false, MouseEvent.BUTTON1));
              b.click(hx, new MouseEvent(b, MouseEvent.MOUSE_CLICKED, t0 + 200, 0, 10, 10, 2, false, MouseEvent.BUTTON1));
              check(s.game.piece(id).ordered && !b.orderWait.waiting(), code + ": a double-click keeps the order");
              tried[0]++;
              return;
            }
          }
          Action x = rp.choose(g); if (x == null) { done[0] = true; return; }
          try { g.apply(x); } catch (RuntimeException e) { }
          p.refresh();
        });
        if (done[0]) break;
      }
    }
    check(cases >= 4, "clicked ordered units in " + cases + " turns");
    // the right-click menu still offers the take-back too
    String en = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("engine/src/ccmue/i18n/ccmue_en.properties")), "UTF-8");
    check(en.contains("ui.board.takeBackOrder="), "the right-click menu has \"Take back the order\"");
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }

}
