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

/** Rendered check of the hand strip in every Medieval layout (core HandStrip and HandWin; Mark, 1 Jan 2027: "do make the
 *  hand window / panel handling absolutely core for CCUE"), as Napoleonics' harness/HandStripCheck: the column (hand at
 *  the top and at the bottom of the battlefield, few and many cards), the CDG solo Card Display and the hand's own window,
 *  at 1024x700, 1440x875 and 2560x1400. Every card and the detach button on the strip, the button in the column and the
 *  Card Display, none in the window, and a click on the button opens the window. Pictures to the folder given (optional).
 *  xvfb-run java -cp "build/mod:$V/*:build/harness" ccmue.ui.HandStripCheck [outDir] */
public final class HandStripCheck {
  static int fails, checks;
  static void check(String what, boolean ok) { checks++; if (!ok) { fails++; System.out.println("FAIL " + what); } }

  @SuppressWarnings("unchecked")
  static void fill(Game g, Side s, int n) throws Exception {   // the test's own way to a long hand
    java.lang.reflect.Field f = Game.class.getDeclaredField("hands"); f.setAccessible(true);
    List<Card> h = ((Map<Side, List<Card>>) f.get(g)).get(s);
    Card[] all = Card.values(); int i = 0;
    while (h.size() < n) { Card c = all[i++ % all.length]; if (!c.isHidden()) h.add(c); }
  }

  static void shot(JComponent c, String out, String tag) {
    if (out == null || c.getWidth() <= 0 || c.getHeight() <= 0) return;
    BufferedImage im = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
    Graphics2D gr = im.createGraphics(); c.paintAll(gr); gr.dispose();
    try { javax.imageio.ImageIO.write(im, "png", new File(out, tag + ".png")); } catch (Exception e) { throw new RuntimeException(e); }
  }

  static void strip(String tag, GamePanel.HandBar b, boolean wantButton) {
    check(tag + ": no layout", b.strip != null);
    if (b.strip == null) return;
    check(tag + ": " + b.strip.problems(), b.strip.problems().isEmpty());
    check(tag + (wantButton ? ": no detach button" : ": a detach button in the window"), (b.detachRect != null) == wantButton);
    if (b.detachRect != null) check(tag + " button off the strip " + b.detachRect, new Rectangle(0, 0, b.getWidth(), b.getHeight()).contains(b.detachRect));
    for (Rectangle r : b.rects) {   // as drawn, in the strip's card units, scaled to pixels
      Rectangle px = new Rectangle((int) Math.floor(b.off + r.x * b.k), (int) Math.floor(r.y * b.k), (int) Math.ceil(r.width * b.k), (int) Math.ceil(r.height * b.k));
      check(tag + " card drawn off the strip " + px + " in " + b.getWidth() + "x" + b.getHeight(), px.x >= -1 && px.getMaxX() <= b.getWidth() + 2 && px.y >= -1 && px.getMaxY() <= b.getHeight() + 2);
    }
  }

  public static void main(String[] a) throws Exception {
    String out = a.length > 0 ? a[0] : null; if (out != null) new File(out).mkdirs();
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    ViewOptions.setQuiet(ViewOptions.Opt.ANIMATION, true); ViewOptions.setQuiet(ViewOptions.Opt.MOVE_ANIM, true); ViewOptions.setQuiet(ViewOptions.Opt.SOUND, false);
    java.util.prefs.Preferences.userRoot().node("ccmue/handWindow").clear();
    java.util.prefs.Preferences.userRoot().node("ccmue/handColumn").clear();
    java.util.prefs.Preferences.userRoot().node("ccmue/handWindow").putBoolean("hand.detached", false);   // the player docked the hand (the window is the default from core v0.248.0: HandWindowSheet)
    for (String mode : new String[] { "", "SOLO:CDG" }) {
      Game g = new Game(Scenario.parse(Scenarios.text("001")), new Random(11));
      if (mode.isEmpty()) g.start(); else g.start(new TreeSet<>(Collections.singleton(mode)));
      Standalone[] s = { null }; JFrame[] f = { null };
      SwingUtilities.invokeAndWait(() -> { s[0] = new Standalone(g); s[0].panel = new GamePanel(s[0]);
        f[0] = new JFrame(); f[0].setContentPane(s[0].panel); f[0].setBounds(0, 0, 1440, 875); f[0].setVisible(true); s[0].panel.refresh(); });
      GamePanel p = s[0].panel;
      boolean cdg = !mode.isEmpty();
      for (int cards : cdg ? new int[] { 0 } : new int[] { 0, 12 }) {
        if (cards > 0) for (Side sd : Side.values()) fill(g, sd, cards);
        for (boolean flip : new boolean[] { false, true })
          for (Dimension size : new Dimension[] { new Dimension(1024, 700), new Dimension(1440, 875), new Dimension(2560, 1400) }) {
            SwingUtilities.invokeAndWait(() -> { f[0].setSize(size); p.board.flipped = flip; p.refresh(); p.revalidate(); p.validate(); });
            Thread.sleep(300);
            String tag = (cdg ? "cdg" : "column" + (cards > 0 ? "-" + cards + "cards" : "")) + (flip ? "-flipped" : "") + "-" + size.width + "x" + size.height;
            SwingUtilities.invokeAndWait(() -> {
              p.hand.paintImmediately(0, 0, p.hand.getWidth(), p.hand.getHeight());
              shot(p, out, tag);
              check(tag + " hand showing", p.hand.isShowing() && p.hand.getWidth() > 0);
              strip(tag, p.hand, true);
            });
          }
      }
      if (!cdg) for (String lay : new String[] { "BAND", "ROW" }) {   // docked above and below the battlefield (core v0.226.0 hand layouts)
        for (Dimension size : new Dimension[] { new Dimension(1024, 700), new Dimension(1440, 875), new Dimension(2560, 1400) }) {
          SwingUtilities.invokeAndWait(() -> { f[0].setSize(size); p.board.flipped = false; p.setHandLayout(lay); p.refresh(); p.revalidate(); p.validate(); });
          Thread.sleep(300);
          String tag = lay.toLowerCase() + "-12cards-" + size.width + "x" + size.height;
          SwingUtilities.invokeAndWait(() -> {
            p.hand.paintImmediately(0, 0, p.hand.getWidth(), p.hand.getHeight());
            shot(p, out, tag);
            check(tag + " hand showing", p.hand.isShowing() && p.hand.getWidth() > 0);
            check(tag + " in its place", p.hand.getParent() == (lay.equals("BAND") ? p.bandSlot : p.rowSlot));
            check(tag + " hand across the battlefield " + p.hand.getWidth() + " of " + p.board.getWidth(), p.hand.getWidth() >= p.board.getWidth() - 2);
            check(tag + " battlefield keeps its room " + p.board.getHeight(), p.board.getHeight() > size.height / 2);
            check(tag + " all 12 cards drawn", p.hand.rects.size() == 12);
            strip(tag, p.hand, true);
          });
        }
        SwingUtilities.invokeAndWait(() -> { p.setHandLayout("COLUMN"); p.refresh(); p.validate(); });
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> check(lay.toLowerCase() + ": back in the column", p.hand.getParent() != p.bandSlot && p.hand.getParent() != p.rowSlot));
      }
      // the detach button opens the window; in it, no button and every card inside; closing puts the hand back with its button
      SwingUtilities.invokeAndWait(() -> { f[0].setSize(1440, 875); p.board.flipped = false; p.refresh(); p.validate(); p.hand.paintImmediately(0, 0, p.hand.getWidth(), p.hand.getHeight()); });
      Thread.sleep(300);
      SwingUtilities.invokeAndWait(() -> {
        GamePanel.HandBar b = p.hand; Rectangle r = b.detachRect;
        check((cdg ? "cdg" : "column") + ": button to press", r != null);
        if (r != null) b.dispatchEvent(new java.awt.event.MouseEvent(b, java.awt.event.MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, r.x + r.width / 2, r.y + r.height / 2, 1, false, java.awt.event.MouseEvent.BUTTON1));
      });
      Thread.sleep(1200);
      for (Dimension ws : new Dimension[] { null, new Dimension(360, 160), new Dimension(900, 300), new Dimension(420, 700) }) {
        SwingUtilities.invokeAndWait(() -> { Window w = p.handWindow(); if (w != null && ws != null) { w.setSize(ws); w.validate(); } });
        Thread.sleep(400);
        SwingUtilities.invokeAndWait(() -> {
          Window w = p.handWindow(); String tag = (cdg ? "cdg" : "column") + "-window" + (ws == null ? "-fitted" : "-" + ws.width + "x" + ws.height);
          check(tag + ": the button opened the window", w != null && w.isShowing());
          if (w == null) return;
          GamePanel.HandBar b = p.hand; b.paintImmediately(0, 0, b.getWidth(), b.getHeight());
          check(tag + ": hand in the window", SwingUtilities.getWindowAncestor(b) == w);
          shot((JComponent) ((RootPaneContainer) w).getContentPane(), out, tag);
          if (!cdg) strip(tag, b, false); else check(tag + ": no button in the window", b.detachRect == null);
        });
      }
      SwingUtilities.invokeAndWait(() -> p.toggleHandWindow());
      Thread.sleep(400);
      SwingUtilities.invokeAndWait(() -> {
        p.validate(); p.hand.paintImmediately(0, 0, p.hand.getWidth(), p.hand.getHeight());
        check((cdg ? "cdg" : "column") + ": back in the column", p.handWindow() == null && SwingUtilities.getWindowAncestor(p.hand) == f[0] && p.hand.getWidth() > 0);
        check((cdg ? "cdg" : "column") + ": button back", p.hand.detachRect != null);
        f[0].dispose();
      });
    }
    System.out.println(checks + " checks");
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
