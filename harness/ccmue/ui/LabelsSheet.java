// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Board.Hex;
import ccue.engine.Side;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Medieval's hex mixes in the Labels view, placed by core LabelLayout (v0.244.0) and drawn bevelled, one hex each on a
 * sheet for Mark: foot and mounted units alone, with a Leader, with a Viking marker and with both, and a Leader alone.
 * Checks each piece takes core's place for its mix.
 *   LabelsSheet <out.png> [scenario, default 001]     (xvfb; art in ./art or -Dccmue.art)
 */
public final class LabelsSheet {
  static int fails;
  static void check(boolean ok, String what) { if (!ok) { System.out.println("FAIL " + what); fails++; } }
  public static void main(String[] a) throws Exception {
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    Scenario sc = Scenario.parse(Scenarios.text(a.length > 1 ? a[1] : "001"));
    Game g = new Game(sc);
    ViewOptions.setPieces(ViewOptions.Pieces.LABELS, false);
    Side s = Side.BOTTOM;
    Piece foot = null, mounted = null, leader = null;
    for (Piece p : g.pieces()) { if (p.side != s || p.gone) continue; if (p.isLeader()) { if (!p.royal && leader == null) leader = p; } else if (p.kind != null && p.kind.foot && foot == null && p.kind != Types.Kind.WAGON) foot = p; else if (p.kind != null && !p.kind.foot && p.kind != Types.Kind.WAGON && mounted == null) mounted = p; }
    BoardCanvas bc0 = BoardCanvas.previewCanvas(g, false, false);
    List<Hex> hs = new ArrayList<>(g.board.allHexes());
    double mx = bc0.boardW() / 2, my = bc0.boardH() * 0.6;
    hs.sort(Comparator.comparingDouble(h -> bc0.centre(h).distance(mx, my)));
    Hex H = hs.get(0);
    Map<Hex, Side> markers = sc.bannerMarkers;
    String[] modes = { "alone", "+ Leader", "+ Viking marker", "+ Leader + Viking marker" };
    List<String> caps = new ArrayList<>(); List<BufferedImage> shots = new ArrayList<>();
    for (boolean tilt : new boolean[] { false }) for (boolean mnt : new boolean[] { false, true }) for (int mode = 0; mode < 4; mode++) {
      Piece u = mnt ? mounted : foot;
      for (Piece p : g.pieces()) p.hex = null;
      u.hex = H; u.blocks = 3; if (mode == 1 || mode == 3) leader.hex = H;
      markers.clear(); if (mode >= 2) markers.put(H, Side.TOP);
      BoardCanvas bc = BoardCanvas.previewCanvas(g, false, tilt);
      int w = 4000, h = (int) Math.round(w * bc.viewH() / bc.viewW()); bc.setSize(w, h);
      BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
      double R = BoardCanvas.R; Point2D c = bc.centre(H);
      Point2D q0 = bc.toScreen(c.getX() - R * 1.05, c.getY() - R * 1.05), q1 = bc.toScreen(c.getX() + R * 1.05, c.getY() + R * 1.05);
      double top = q0.getY() - (q1.getY() - q0.getY()) * (tilt ? 0.55 : 0.0);
      int cx = (int) Math.max(0, q0.getX()), cy = (int) Math.max(0, top), cw = (int) Math.min(w - cx, q1.getX() - q0.getX()), ch = (int) Math.min(h - cy, q1.getY() - top);
      shots.add(im.getSubimage(cx, cy, cw, ch));
      caps.add((mnt ? "Mounted " : "Foot ") + modes[mode] + "");
      ccue.ui.PieceSizes.Kind uk = mnt ? ccue.ui.PieceSizes.Kind.MOUNTED : ccue.ui.PieceSizes.Kind.FOOT;
      ccue.ui.OneBlockLayout.Places op = ccue.ui.LabelLayout.get(new ccue.ui.OneBlockLayout.Mix(uk, mode == 1 || mode == 3, mode >= 2 ? ccue.ui.OneBlockLayout.Marker.SQUARE : ccue.ui.OneBlockLayout.Marker.NONE, false, false, tilt));
      Point2D pu = bc.places(u).unit; double foot0 = 0;
      check(op != null && Math.abs(pu.getX() - op.unit[0]) < 1e-9 && Math.abs(pu.getY() + foot0 - op.unit[1]) < 1e-9, caps.get(caps.size() - 1) + ": the unit at core's place");
      if (op != null && op.leader != null) { Point2D pl = bc.places(u).leader; check(pl != null && Math.abs(pl.getX() - op.leader[0]) < 1e-9 && Math.abs(pl.getY() - op.leader[1]) < 1e-9, caps.get(caps.size() - 1) + ": the Leader at core's place"); }
      if (op != null && op.marker != null) { Point2D pm = bc.places(u).marker; check(Math.abs(pm.getX() - op.marker[0]) < 1e-9 && Math.abs(pm.getY() - op.marker[1]) < 1e-9, caps.get(caps.size() - 1) + ": the marker at core's place"); }
    }
    for (boolean tilt : new boolean[] { false }) {   // a Leader alone
      for (Piece p : g.pieces()) p.hex = null;
      leader.hex = H; markers.clear();
      BoardCanvas bc = BoardCanvas.previewCanvas(g, false, tilt);
      int w = 4000, h = (int) Math.round(w * bc.viewH() / bc.viewW()); bc.setSize(w, h);
      BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
      double R = BoardCanvas.R; Point2D c = bc.centre(H);
      Point2D q0 = bc.toScreen(c.getX() - R * 1.05, c.getY() - R * 1.05), q1 = bc.toScreen(c.getX() + R * 1.05, c.getY() + R * 1.05);
      double top = q0.getY() - (q1.getY() - q0.getY()) * (tilt ? 0.55 : 0.0);
      int cx = (int) Math.max(0, q0.getX()), cy = (int) Math.max(0, top), cw0 = (int) Math.min(w - cx, q1.getX() - q0.getX()), ch0 = (int) Math.min(h - cy, q1.getY() - top);
      shots.add(im.getSubimage(cx, cy, cw0, ch0)); caps.add("Leader alone" + "");
    }
    int cols = 4, cw = 0, ch = 0; for (BufferedImage b : shots) { cw = Math.max(cw, b.getWidth()); ch = Math.max(ch, b.getHeight()); }
    double k = Math.min(1, 300.0 / cw); int pw = (int) (cw * k), ph = (int) (ch * k), cap = 26, rows = (shots.size() + cols - 1) / cols;
    BufferedImage out = new BufferedImage(cols * (pw + 10) + 10, rows * (ph + cap + 10) + 10, BufferedImage.TYPE_INT_RGB);
    Graphics2D o = out.createGraphics(); o.setColor(Color.WHITE); o.fillRect(0, 0, out.getWidth(), out.getHeight());
    o.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC); o.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    o.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15)); o.setColor(Color.BLACK);
    for (int i = 0; i < shots.size(); i++) {
      int x = 10 + (i % cols) * (pw + 10), y = 10 + (i / cols) * (ph + cap + 10);
      o.drawString(caps.get(i), x, y + 18); BufferedImage b = shots.get(i); o.drawImage(b, x, y + cap, (int) (b.getWidth() * k), (int) (b.getHeight() * k), null);
    }
    o.dispose(); ImageIO.write(out, "png", new File(a[0]));
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
