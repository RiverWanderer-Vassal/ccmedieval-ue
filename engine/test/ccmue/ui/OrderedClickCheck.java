// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.engine.Board.Hex;
import java.awt.event.MouseEvent;
import java.util.*;
import javax.swing.SwingUtilities;

/**
 * Core v0.250.0 "A click on an ordered unit picks it up" (orderedClick.core; Mark, 2 Jan 2027): in the ordering phase,
 * with orders still left, a single click on a unit that has its order keeps the order, ends the ordering and selects the
 * unit to move; it never takes the order back. The right-click menu offers "Take back this order". Over several battles.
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
              int left = g.decision().max; Hex hx = u.hex; int id = u.id;
              BoardCanvas b = p.board(); b.selected = null; p.refresh();
              b.click(hx, new MouseEvent(b, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, 10, 10, 1, false, MouseEvent.BUTTON1));
              Game ng = s.game; Decision nd = ng.decision();
              cases++;
              check(ng.piece(id).ordered, code + ": the clicked unit keeps its order (" + left + " order(s) left)");
              check(nd != null && nd.kind == Decision.Kind.MOVE, code + ": ordering ended, on to movement (" + (nd == null ? null : nd.kind) + ")");
              check(Objects.equals(b.selected, id), code + ": the unit is selected to move");
              check(p.flashText != null && p.flashText.contains(String.valueOf(left)), code + ": the note counts the orders left unused: " + p.flashText);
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
    // the right-click menu's take-back (the only way a click gives an order back, with Back)
    String en = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("engine/src/ccmue/i18n/ccmue_en.properties")), "UTF-8");
    check(en.contains("ui.board.takeBackOrder="), "the right-click menu has \"Take back the order\"");
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
