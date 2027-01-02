// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.engine.Board.Hex;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.Predicate;
import javax.swing.*;

/**
 * A click means the piece drawn on top there (core v0.251.1 PieceHit and OrderedClick; Mark, 2 Jan 2027: "Ability to order
 * the unit with attached leader, the unit and leader individually or the leader alone is fundamental"; "let's get this
 * fixed and established in Core for all"). In every view (Blocks flat and tilted, with and without the Leader's standard;
 * One block flat and tilted; Block icons; Labels; Figures flat and tilted), at two zooms, on battles found by random play:
 * <ul>
 * <li>every unit and Leader on the board is recorded as drawn, shows at least 15% of itself and 9 mm2 (normal zoom), and
 *     the middle of what shows of it means that piece;</li>
 * <li>a section card with a unit and its Leader: the unit's click orders the unit (its Leader goes with it, one order),
 *     the Leader's click orders him alone, both clicks order both, in either order;</li>
 * <li>a Leader alone in his hex: his click orders him;</li>
 * <li>a Leadership card: the unit's click and the Leader's click each order both.</li>
 * </ul>
 * Prints ALL OK.
 * Run: javac -cp "build/mod:$V/*" -d /tmp/h harness/ccmue/ui/LeaderClickCheck.java;
 *      xvfb-run java -Dccmue.art=art -cp "/tmp/h:build/mod:$V/*" ccmue.ui.LeaderClickCheck
 */
public final class LeaderClickCheck {
  static int fails, oks;
  static void check(String what, boolean ok) { if (!ok || Boolean.getBoolean("verbose")) System.out.println((ok ? "ok    " : "FAIL  ") + what); if (ok) oks++; else fails++; }
  /** name, pieces, tilted, standard */
  static final Object[][] VIEWS = {
    { "Blocks flat", ViewOptions.Pieces.BLOCKS, false, false }, { "Blocks flat, standard", ViewOptions.Pieces.BLOCKS, false, true },
    { "Blocks tilted", ViewOptions.Pieces.BLOCKS, true, false }, { "Blocks tilted, standard", ViewOptions.Pieces.BLOCKS, true, true },
    { "One block flat", ViewOptions.Pieces.BLOCK_NUMBER, false, false }, { "One block tilted", ViewOptions.Pieces.BLOCK_NUMBER, true, false },
    { "Block icons flat", ViewOptions.Pieces.BLOCK_ICONS, false, false },
    { "Labels", ViewOptions.Pieces.LABELS, false, false },
    { "Figures flat", ViewOptions.Pieces.FIGURES, false, false }, { "Figures tilted", ViewOptions.Pieces.FIGURES, true, false } };

  static final String CODE = System.getProperty("scenario", "001");

  /** A position found by random play: the history, the unit and its Leader (or a lone Leader: unit -1). */
  static final class Spot { List<String> rec; int unit, leader; String card; }

  public static void main(String[] a) throws Exception {
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    ViewOptions.setQuiet(ViewOptions.Opt.MOVE_ANIM, false);
    Spot pair = find(false, c -> c.group != Card.Group.LEADERSHIP), lone = find(true, c -> c.group != Card.Group.LEADERSHIP), lead = find(false, c -> c.group == Card.Group.LEADERSHIP);
    check("found a section or troop card with a unit and its Leader to order (" + (pair == null ? null : pair.card) + ")", pair != null);
    check("found a Leader alone to order (" + (lone == null ? null : lone.card) + ")", lone != null);
    check("found a Leadership card with a unit and its Leader (" + (lead == null ? null : lead.card) + ")", lead != null);
    for (Object[] v : VIEWS) for (double zoom : new double[] { 1, 2.5 }) {
      String tag = v[0] + " x" + zoom + ": ";
      Set<Integer> r;
      if (pair != null) {
        int U = pair.unit, L = pair.leader;
        r = clicks(v, zoom, tag, pair, U);
        check(tag + "the unit's click orders the unit, its Leader going with it (" + r + ")", r.contains(U) && !r.contains(L));
        r = clicks(v, zoom, tag, pair, L);
        check(tag + "the Leader's click orders him alone (" + r + ")", r.contains(L) && !r.contains(U));
        r = clicks(v, zoom, tag, pair, U, L);
        check(tag + "the unit, then the Leader, order both (" + r + ")", r.contains(U) && r.contains(L));
        r = clicks(v, zoom, tag, pair, L, U);
        check(tag + "the Leader, then the unit, order both (" + r + ")", r.contains(U) && r.contains(L));
      }
      if (lone != null) {
        r = clicks(v, zoom, tag + "alone: ", lone, lone.leader);
        check(tag + "a Leader alone is ordered by his click (" + r + ")", r.contains(lone.leader));
      }
      if (lead != null) {
        r = clicks(v, zoom, tag + lead.card + ": ", lead, lead.unit);
        check(tag + "Leadership card, the unit's click orders both (" + r + ")", r.contains(lead.unit) && r.contains(lead.leader));
        r = clicks(v, zoom, tag + lead.card + ": ", lead, lead.leader);
        check(tag + "Leadership card, the Leader's click orders both (" + r + ")", r.contains(lead.unit) && r.contains(lead.leader));
      }
    }
    System.out.println(fails == 0 ? "ALL OK (" + oks + " checks)" : fails + " FAILED of " + (oks + fails));
    System.exit(fails == 0 ? 0 : 1);
  }

  /** Random play until an ordering step (nothing ordered yet, two or more orders) offers a unit with its Leader (or a
   *  Leader alone in his hex) and the card played passes the test (a Leadership card first asks for its one Leader). */
  static Spot find(boolean alone, Predicate<Card> card) {
    for (long seed = 1; seed <= 40; seed++) {
      Game g = new Game(Scenario.parse(Scenarios.text(CODE)), new Random(seed)); g.start();
      RandomPlayer rp = new RandomPlayer(new Random(seed * 7));
      for (int step = 0; step < 1500 && g.phase() != Game.Phase.OVER; step++) {
        Decision d = g.decision(); if (d == null) break;
        if (d.kind == Decision.Kind.ORDER && g.played() != null && card.test(g.played()) && d.max >= (g.played().group == Card.Group.LEADERSHIP ? 1 : 2)) {
          boolean none = true; for (Piece q : g.pieces()) if (q.ordered || q.detached) none = false;
          if (none) for (int id : d.pieces) {
            Piece l = g.piece(id); if (!l.isLeader() || l.royal || l.hex == null) continue;
            Piece u = g.unitAt(l.hex);
            if (alone ? u == null : u != null && u.side == l.side && d.pieces.contains(u.id)) {
              Spot s = new Spot(); s.rec = g.encodedHistory(); s.leader = l.id; s.unit = u == null ? -1 : u.id; s.card = g.played().title; return s;
            }
          }
        }
        Action x = rp.choose(g); if (x == null) break;
        try { g.apply(x); } catch (RuntimeException e) { break; }
      }
    }
    return null;
  }

  /** Core v0.251.1: every unit and Leader drawn shows at least 15% of itself and 9 mm2 (at normal zoom) to press. */
  static void sizes(String tag, Game g, BoardCanvas b, double zoom) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      double perMm = 2 * BoardCanvas.R * Math.cos(Math.PI / 6) / 54 * b.scale;
      for (Piece q : g.pieces()) if (!q.gone && q.hex != null) {
        double share = b.hit.shownShare(q.id), mm2 = b.hit.shownArea(q.id) / (perMm * perMm);
        check(tag + "piece " + q.id + " shows " + Math.round(share * 100) + "% (" + Math.round(mm2) + " mm2)", share >= 0.15 && (zoom > 1 || mm2 >= 9));
      }
    });
  }

  /** The position rebuilt, then a click on the middle of each piece named, as drawn; the pieces ordered after. */
  static Set<Integer> clicks(Object[] v, double zoom, String tag, Spot spot, int... ids) throws Exception {
    Object[] h = new Object[2];
    SwingUtilities.invokeAndWait(() -> {
      ViewOptions.setPieces((ViewOptions.Pieces) v[1], false);
      ViewOptions.setQuiet(ViewOptions.Opt.TILT, (Boolean) v[2]); ViewOptions.setQuiet(ViewOptions.Opt.LEADER_STANDARD, (Boolean) v[3]);
      Game g = Game.replay(Scenario.parse(Scenarios.text(CODE)), spot.rec);
      Standalone s = new Standalone(g); GamePanel p = s.panel = new GamePanel(s);
      p.setSize(1440, 875); Standalone.layout(p); p.refresh();
      BoardCanvas b = p.board(); b.hitsOnImages = true; b.userZoom = zoom; b.panX = b.panY = 0; b.layoutView();
      if (zoom > 1) { Hex hx = g.piece(ids[0]).hex; for (int it = 0; it < 6; it++) { Point2D cc = b.centre(hx); Point2D s0 = b.toScreen(cc.getX(), cc.getY()); b.panX += b.getWidth() / 2.0 - s0.getX(); b.panY += b.getHeight() / 2.0 - s0.getY(); b.layoutView(); } }
      h[0] = g; h[1] = p;
    });
    Game g = (Game) h[0]; BoardCanvas b = ((GamePanel) h[1]).board();
    long t = System.currentTimeMillis();
    for (int id : ids) {
      paint(b, (Boolean) v[2]);
      Point2D[] m = new Point2D[1]; List<Integer> missing = new ArrayList<>();
      SwingUtilities.invokeAndWait(() -> {
        for (Piece q : g.pieces()) if (!q.gone && q.hex != null && !b.hit.ids().contains(q.id)) missing.add(q.id);
        m[0] = b.hit.middle(id);
      });
      check(tag + "every unit and Leader recorded as drawn" + (missing.isEmpty() ? "" : " (missing " + missing + ")"), missing.isEmpty());
      if (id == ids[0]) sizes(tag, g, b, zoom);
      check(tag + "piece " + id + " shows", m[0] != null);
      if (m[0] == null) continue;
      Point pt = new Point((int) Math.round(m[0].getX()), (int) Math.round(m[0].getY()));
      int at = b.hit.at(pt.x, pt.y);
      check(tag + "the middle of piece " + id + " means it (got " + at + ")", at == id);
      final long when = t += 5000;
      SwingUtilities.invokeAndWait(() -> { Hex hx = b.hexAt(pt); b.click(hx, new MouseEvent(b, MouseEvent.MOUSE_CLICKED, when, 0, pt.x, pt.y, 1, false, MouseEvent.BUTTON1)); });
    }
    Set<Integer> out = new TreeSet<>();
    for (Piece q : g.pieces()) if (q.ordered || q.detached) out.add(q.id);
    return out;
  }
  static void paint(BoardCanvas b, boolean tilt) throws Exception {
    BufferedImage im = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_RGB);
    SwingUtilities.invokeAndWait(() -> { Graphics2D gr = im.createGraphics(); b.paintComponent(gr); gr.dispose(); });
    if (tilt) for (int q = 0; q < 60; q++) { Thread.sleep(20); SwingUtilities.invokeAndWait(() -> { }); }
    SwingUtilities.invokeAndWait(() -> { Graphics2D gr = im.createGraphics(); b.paintComponent(gr); gr.dispose(); });
  }
}
