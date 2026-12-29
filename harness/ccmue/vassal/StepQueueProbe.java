// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * The harness's look at the received steps' queue (cause before effect, core StepQueue): the game is taken back three
 * steps, those steps arrive at once as the other player's, and each must wait until the board has shown the one before (at least the queue's 0.3 s apart, so a log written meanwhile must not apply them all),
 * then all three be applied in order. Prints STEPQUEUECHECK OK or MISMATCH.
 */
public final class StepQueueProbe {
  private StepQueueProbe() { }
  /** The Victory Banner track's check (ccmue.ui.TrackProbe) on this game's panel. */
  public static String track(CCMUEModule m) throws Exception { return m.panel == null ? "TRACKCHECK SKIPPED: no panel" : ccmue.ui.TrackProbe.run(m.panel); }
  /** A card landed on the zoomed battlefield is clicked away (ccmue.ui.CardProbe). */
  public static String cards(CCMUEModule m) throws Exception { return m.panel == null ? "CARDCLICKCHECK SKIPPED: no panel" : ccmue.ui.CardProbe.run(m.panel); }
  public static String run(CCMUEModule m) throws Exception {
    List<String> h = m.game.encodedHistory();
    int n = h.size(); if (n < 6) return "STEPQUEUECHECK SKIPPED: only " + n + " steps";
    List<String> tail = new ArrayList<>(h.subList(n - 3, n));
    String side = m.mySide() == null ? "" : m.mySide().name();
    SwingUtilities.invokeAndWait(() -> { m.undoing = true; try { m.loadState(m.scenarioName, new ArrayList<>(h.subList(0, n - 3))); } finally { m.undoing = false; } });
    for (int i = 0; i < 10; i++) { SwingUtilities.invokeAndWait(() -> { }); Thread.sleep(200); }
    StringBuilder trace = new StringBuilder(" sizes:");
    SwingUtilities.invokeAndWait(() -> trace.append(" after load ").append(m.game.historySize()));
    int[] waitedMax = { 0 }; boolean[] appliedWhileShowing = { false };
    SwingUtilities.invokeAndWait(() -> {
      for (String s : tail) { m.receive(new CCMUEModule.ActionCmd(side, s)); waitedMax[0] = Math.max(waitedMax[0], m.showQueue.size()); trace.append(" ").append(m.game.historySize()).append("/q").append(m.showQueue.size()); }
    });
    long t0 = System.currentTimeMillis(); int last = m.game.historySize(); boolean showingBefore = false;
    while (System.currentTimeMillis() - t0 < 40000 && m.game.historySize() < n) {
      final boolean[] sh = { false }; final int[] hs = { 0 };
      SwingUtilities.invokeAndWait(() -> { sh[0] = m.panel != null && (m.panel.board().animating() || !m.panel.board().caughtUp()); hs[0] = m.game.historySize(); });
      if (hs[0] > last + 1) appliedWhileShowing[0] = true;   // two steps at once: the second came before the first was shown
      if (sh[0] && System.currentTimeMillis() - t0 > 3000 && trace.indexOf("why:") < 0) { final String[] w = { "" }; SwingUtilities.invokeAndWait(() -> w[0] = m.panel.board().showingWhy() + " caught=" + m.panel.board().caughtUp()); trace.append(" why:").append(w[0]); }
      if (hs[0] != last) trace.append(" t+").append(System.currentTimeMillis() - t0).append("=").append(hs[0]);
      last = hs[0]; showingBefore = sh[0];
      Thread.sleep(25);
    }
    long took = System.currentTimeMillis() - t0;
    boolean all = m.game.historySize() == n && m.game.encodedHistory().equals(h);
    boolean ok = all && waitedMax[0] >= 1 && took >= 550 && !appliedWhileShowing[0] && !m.showQueue.waiting();
    return "STEPQUEUECHECK " + (ok ? "OK" : "MISMATCH") + ": waited " + waitedMax[0] + " of 3, all applied in order=" + all + " in " + took + " ms, two at once=" + appliedWhileShowing[0] + trace;
  }
}
