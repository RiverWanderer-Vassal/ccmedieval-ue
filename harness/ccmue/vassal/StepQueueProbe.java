// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * The harness's look at the received steps' queue (cause before effect, core StepQueue): the game is taken back three
 * steps, those steps arrive at once as the other player's, and each must wait until the board has shown the one before,
 * then all three be applied in order. Prints STEPQUEUECHECK OK or MISMATCH.
 */
public final class StepQueueProbe {
  private StepQueueProbe() { }
  public static String run(CCMUEModule m) throws Exception {
    List<String> h = m.game.encodedHistory();
    int n = h.size(); if (n < 6) return "STEPQUEUECHECK SKIPPED: only " + n + " steps";
    List<String> tail = new ArrayList<>(h.subList(n - 3, n));
    String side = m.mySide() == null ? "" : m.mySide().name();
    SwingUtilities.invokeAndWait(() -> { m.undoing = true; try { m.loadState(m.scenarioName, new ArrayList<>(h.subList(0, n - 3))); } finally { m.undoing = false; } });
    for (int i = 0; i < 10; i++) { SwingUtilities.invokeAndWait(() -> { }); Thread.sleep(200); }
    int[] waitedMax = { 0 }; boolean[] appliedWhileShowing = { false };
    SwingUtilities.invokeAndWait(() -> {
      for (String s : tail) { m.receive(new CCMUEModule.ActionCmd(side, s)); waitedMax[0] = Math.max(waitedMax[0], m.showQueue.size()); }
    });
    long t0 = System.currentTimeMillis(); int last = m.game.historySize(); boolean showingBefore = false;
    while (System.currentTimeMillis() - t0 < 40000 && m.game.historySize() < n) {
      final boolean[] sh = { false }; final int[] hs = { 0 };
      SwingUtilities.invokeAndWait(() -> { sh[0] = m.panel != null && (m.panel.board().animating() || !m.panel.board().caughtUp()); hs[0] = m.game.historySize(); });
      if (hs[0] > last + 1) appliedWhileShowing[0] = true;   // two steps at once: the second came before the first was shown
      last = hs[0]; showingBefore = sh[0];
      Thread.sleep(25);
    }
    long took = System.currentTimeMillis() - t0;
    boolean all = m.game.historySize() == n && m.game.encodedHistory().equals(h);
    boolean ok = all && waitedMax[0] >= 1 && !appliedWhileShowing[0] && !m.showQueue.waiting();
    return "STEPQUEUECHECK " + (ok ? "OK" : "MISMATCH") + ": waited " + waitedMax[0] + " of 3, all applied in order=" + all + " in " + took + " ms, two at once=" + appliedWhileShowing[0];
  }
}
