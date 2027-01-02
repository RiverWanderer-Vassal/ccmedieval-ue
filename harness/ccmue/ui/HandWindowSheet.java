// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccue.engine.Side;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;
import javax.swing.*;

/**
 * The hand in its own window by default (core v0.248.0; Mark, 2 Jan 2027): on a fresh computer, no window before the
 * cards are dealt and no strip kept for the hand (the battlefield takes the room from the start); once dealt the window
 * opens, sized just right, the Command cards across its full width; a six-card hand's window one card and a gap wider than
 * a five-card one; a size the player set wins. Whole screens (xvfb) to the folder given.
 *   xvfb-run -s '-screen 0 1440x900x24' java -cp ... ccmue.ui.HandWindowSheet [outDir]
 */
public final class HandWindowSheet {
  static int fails;
  static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) fails++; }
  @SuppressWarnings("unchecked")
  static List<Card> hand(Game g, Side s) throws Exception { java.lang.reflect.Field f = Game.class.getDeclaredField("hands"); f.setAccessible(true); return ((Map<Side, List<Card>>) f.get(g)).get(s); }
  static void screen(String out, String tag) throws Exception {
    if (out == null) return;
    Rectangle r = new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
    BufferedImage im = new Robot().createScreenCapture(r);
    javax.imageio.ImageIO.write(im, "png", new File(out, tag + ".png"));
  }
  public static void main(String[] a) throws Exception {
    String out = a.length > 0 ? a[0] : null; if (out != null) new File(out).mkdirs();
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    ViewOptions.setQuiet(ViewOptions.Opt.ANIMATION, false); ViewOptions.setQuiet(ViewOptions.Opt.MOVE_ANIM, false); ViewOptions.setQuiet(ViewOptions.Opt.SOUND, false);
    java.util.prefs.Preferences wp = java.util.prefs.Preferences.userRoot().node("ccmue/handWindow"); wp.clear();   // a fresh computer
    java.util.prefs.Preferences.userRoot().node("ccmue/handColumn").clear();
    Map<Integer, Integer> widths = new TreeMap<>();
    for (int n : new int[] { 5, 6 }) {
      Game g = new Game(Scenario.parse(Scenarios.text("001")), new Random(11)); g.start();
      Standalone[] s = { null }; JFrame[] f = { null };
      Map<Side, List<Card>> dealt = new EnumMap<>(Side.class);
      for (Side sd : Side.values()) { dealt.put(sd, new ArrayList<>(hand(g, sd))); hand(g, sd).clear(); }   // not dealt yet
      SwingUtilities.invokeAndWait(() -> { s[0] = new Standalone(g); s[0].panel = new GamePanel(s[0]);
        f[0] = new JFrame("Medieval"); f[0].setContentPane(s[0].panel); f[0].setBounds(0, 0, 1440, 875); f[0].setVisible(true); s[0].panel.refresh(); s[0].panel.validate(); });
      GamePanel p = s[0].panel;
      Thread.sleep(800);
      SwingUtilities.invokeAndWait(() -> {
        check(p.handWindow() == null, n + " cards: no window before the cards are dealt");
        check(!p.hand.isShowing(), n + " cards: no hand strip before the deal either (its room is the battlefield's)");
      });
      int boardW0 = p.board.getWidth(); boolean flip0 = p.board.flipped;
      screen(out, "medieval-" + n + "-before-deal");
      Side me = p.hand.handSide();
      for (Side sd : Side.values()) {   // dealt: the hand shown holds n cards
        List<Card> kept = dealt.get(sd);
        if (sd == me) { while (kept.size() > n) kept.remove(kept.size() - 1); Card[] all = Card.values(); int i = 0; while (kept.size() < n) { Card c = all[i++]; if (!c.isHidden() && !kept.contains(c)) kept.add(c); } }
        hand(g, sd).addAll(kept);
      }
      SwingUtilities.invokeAndWait(() -> p.refresh());
      Thread.sleep(2500);
      System.out.println("     flipped before the deal " + flip0 + ", after " + p.board.flipped + ", hand side " + p.hand.handSide());
      SwingUtilities.invokeAndWait(() -> {
        Window w = p.handWindow();
        check(w != null && w.isShowing(), n + " cards: the window opens once dealt");
        check(p.board.getWidth() == boardW0, n + " cards: the battlefield keeps its size as the window opens (" + boardW0 + " -> " + p.board.getWidth() + ")");
        if (w == null) return;
        p.hand.paintImmediately(0, 0, p.hand.getWidth(), p.hand.getHeight());
        check(p.hand.rects.size() == n, n + " cards: all " + n + " drawn (" + p.hand.rects.size() + ")");
        int minX = Integer.MAX_VALUE, maxX = 0; boolean overlap = false; Rectangle prev = null;
        for (Rectangle r : p.hand.rects) { int x0 = (int) Math.round(r.x * p.hand.k), x1 = (int) Math.round((r.x + r.width) * p.hand.k); minX = Math.min(minX, x0); maxX = Math.max(maxX, x1); if (prev != null && r.x < prev.x + prev.width) overlap = true; prev = r; }
        check(!overlap, n + " cards: side by side, no overlap");
        check(minX <= 16 && p.hand.getWidth() - maxX <= 16, n + " cards: across the window's full width (margins " + minX + ", " + (p.hand.getWidth() - maxX) + ")");
        int ch = (int) Math.round(GamePanel.HandBar.CH * p.hand.k);
        check(ch >= 200, n + " cards: cards " + ch + " px high (the picture's size, core 220 where the screen allows)");
        widths.put(n, w.getWidth());
        Rectangle wb = w.getBounds(); int hid = 0; for (Rectangle r : p.ownPieces()) if (wb.intersects(r)) hid++;
        check(hid == 0, n + " cards: the window opened where it hides none of the player's own pieces (" + hid + " hidden)");
        System.out.println("     window " + w.getWidth() + "x" + w.getHeight() + " at " + w.getX() + "," + w.getY() + ", card " + (int) Math.round(GamePanel.HandBar.CW * p.hand.k) + "x" + ch);
      });
      screen(out, "medieval-" + n + "-cards");
      if (n == 6) {   // the player's own size wins
        SwingUtilities.invokeAndWait(() -> { Window w = p.handWindow(); if (w != null) { w.setSize(700, 260); } });
        Thread.sleep(800);
        SwingUtilities.invokeAndWait(() -> p.refresh());
        Thread.sleep(1200);
        SwingUtilities.invokeAndWait(() -> { Window w = p.handWindow(); check(w != null && w.getWidth() == 700 && w.getHeight() == 260, "a size the player set is kept (" + (w == null ? "none" : w.getWidth() + "x" + w.getHeight()) + ")"); });
      }
      SwingUtilities.invokeAndWait(() -> { Window w = p.handWindow(); if (w != null) w.dispose(); f[0].dispose(); });
      wp.clear(); Thread.sleep(300);
    }
    if (widths.size() == 2) {
      int dw = widths.get(6) - widths.get(5), want = (int) Math.round(ccue.ui.HandStrip.windowSize(6, 0, GamePanel.HandBar.CW, GamePanel.HandBar.CH, new Rectangle(0, 0, 1440, 875)).width - ccue.ui.HandStrip.windowSize(5, 0, GamePanel.HandBar.CW, GamePanel.HandBar.CH, new Rectangle(0, 0, 1440, 875)).width);
      check(Math.abs(dw - want) <= 2 && dw > 100, "six cards: the window one card and a gap wider than five (" + dw + " px, core says " + want + ")");
    }
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
