// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Dice in the air never stay "in the air": light graphics switched on mid-throw (dice no longer drawn on the battlefield)
 * must let the board stop counting as busy, or every choice after dice waits the full combat hold (Ancients, 1 Jan 2027).
 *   DiceAirCheck [scenario, default 001]     (xvfb or headless; art in ./art or -Dccmue.art)
 */
public final class DiceAirCheck {
  static int fails;
  static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) fails++; }
  public static void main(String[] a) throws Exception {
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    Scenario sc = Scenario.parse(Scenarios.text(a.length > 0 ? a[0] : "001"));
    Game g = new Game(sc, new Random(7)); g.start(new java.util.TreeSet<>());
    ccue.ui.GraphicsPower.setMode(ccue.ui.GraphicsPower.Mode.FULL);
    BoardCanvas bc = BoardCanvas.previewCanvas(g, false, false); bc.film = false;
    int w = 1600, h = (int) Math.round(w * bc.viewH() / bc.viewW()); bc.setSize(w, h);
    BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();   // the board has seen the game before the throw
    HeuristicBot b = new HeuristicBot(); Random r = new Random(11);
    for (int i = 0; i < 2000 && g.phase() != Game.Phase.OVER; i++) {
      if (g.rolls.size() > Math.max(g.battleRollStart, g.turnRollStart)) break;
      try { g.apply(b.choose(g, r)); } catch (RuntimeException e) { break; }
    }
    check(g.rolls.size() > Math.max(g.battleRollStart, g.turnRollStart), "a battle roll to show");
    gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();   // the board has seen a roll (its first paint of dice)
    int seen = g.rolls.size();
    for (int i = 0; i < 2000 && g.phase() != Game.Phase.OVER; i++) {   // the next roll
      if (g.rolls.size() > seen && g.rolls.size() > Math.max(g.battleRollStart, g.turnRollStart)) break;
      try { g.apply(b.choose(g, r)); } catch (RuntimeException e) { break; }
    }
    gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();   // the throw begins
    check(bc.animating(), "full graphics: the dice just thrown count as moving (" + bc.showingWhy() + ")");
    ccue.ui.GraphicsPower.setMode(ccue.ui.GraphicsPower.Mode.LIGHT);   // light graphics come on mid-throw: no dice drawn on the battlefield
    gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
    check(!bc.animating(), "light graphics on mid-throw: nothing counts as moving (" + bc.showingWhy() + ")");
    ccue.ui.GraphicsPower.setMode(ccue.ui.GraphicsPower.Mode.FULL);
    gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
    check(bc.animating(), "full graphics again: the dice still in the air count as moving");
    bc.cwClosedAt = bc.rollsKey();   // the player clicks the dice away mid-throw
    gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
    check(!bc.animating(), "dice clicked away mid-throw: nothing counts as moving (" + bc.showingWhy() + ")");
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
