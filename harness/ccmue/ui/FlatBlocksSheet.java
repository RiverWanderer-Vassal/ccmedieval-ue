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
 * Medieval's hex mixes in the flat Blocks view, laid out by core FlatBlocks (v0.241.0), one hex each on a sheet for Mark:
 * foot and mounted units of 1 to 4 blocks alone and with a Leader, and with a banner marker. Checks every block, Leader
 * and marker stands inside its hex (1 mm margin for blocks).
 *   FlatBlocksSheet <out.png> [scenario, default 001]     (xvfb; art in ./art or -Dccmue.art)
 */
public final class FlatBlocksSheet {
  static int fails;
  static void check(boolean ok, String what) { if (!ok) { System.out.println("FAIL " + what); fails++; } }
  public static void main(String[] a) throws Exception {
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    Scenario sc = Scenario.parse(Scenarios.text(a.length > 1 ? a[1] : "001"));
    Game g = new Game(sc);
    ViewOptions.setPieces(ViewOptions.Pieces.BLOCKS, false);
    Side s = Side.BOTTOM;
    Piece foot = null, mounted = null, leader = null;
    for (Piece p : g.pieces()) { if (p.side != s || p.gone) continue; if (p.isLeader()) { if (!p.royal && leader == null) leader = p; } else if (p.kind != null && p.kind.foot && foot == null && p.kind != Types.Kind.WAGON) foot = p; else if (p.kind != null && !p.kind.foot && p.kind != Types.Kind.WAGON && mounted == null) mounted = p; }
    BoardCanvas bc0 = BoardCanvas.previewCanvas(g, false, false);
    List<Hex> hs = new ArrayList<>(g.board.allHexes());
    double mx = bc0.boardW() / 2, my = bc0.boardH() * 0.6;
    hs.sort(Comparator.comparingDouble(h -> bc0.centre(h).distance(mx, my)));
    Hex H = hs.get(0);
    Map<Hex, Side> markers = sc.bannerMarkers;
    List<String> caps = new ArrayList<>(); List<BufferedImage> shots = new ArrayList<>();
    for (boolean mnt : new boolean[] { false, true }) for (int mode = 0; mode < 3; mode++) for (int n = 1; n <= 4; n++) {
      Piece u = mnt ? mounted : foot;
      for (Piece p : g.pieces()) p.hex = null;
      u.hex = H; u.blocks = n; if (mode >= 1) leader.hex = H;
      markers.clear(); if (mode == 2) markers.put(H, Side.TOP);
      BoardCanvas bc = BoardCanvas.previewCanvas(g, false, false);
      int w = 4000, h = (int) Math.round(w * bc.viewH() / bc.viewW()); bc.setSize(w, h);
      BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
      Point2D c = bc.centre(H), q0 = bc.toScreen(c.getX() - BoardCanvas.R * 1.02, c.getY() - BoardCanvas.R * 1.05), q1 = bc.toScreen(c.getX() + BoardCanvas.R * 1.02, c.getY() + BoardCanvas.R * 1.05);
      shots.add(im.getSubimage((int) q0.getX(), (int) q0.getY(), (int) (q1.getX() - q0.getX()), (int) (q1.getY() - q0.getY())));
      caps.add((mnt ? "Mounted " : "Foot ") + n + (mode == 0 ? "" : mode == 1 ? " + Leader" : " + Leader + banner marker"));
      ccue.ui.FlatBlocks.Layout lay = bc.flatLayout(u);
      double R = BoardCanvas.R, upm = BoardCanvas.UPM;
      BufferedImage art = BoardCanvas.relabelled(bc.art(u), BoardCanvas.sizeKind(u)); double sc0 = BoardCanvas.blockScale(u, art), bw = art.getWidth() * sc0 / upm, bh = art.getHeight() * sc0 / upm;
      for (double[] o : lay.blocks) check(BoardCanvas.FLAT.inside(o[0], o[1], bw / 2, bh / 2, mode == 2 ? 0 : 0.99), caps.get(caps.size() - 1) + ": a block inside the hex");   // a marked group may move to the hex edge (core v0.242.0)
      if (lay.marker != null && !BoardCanvas.FLAT.inside(lay.marker[0], lay.marker[1], 6.5, 6.5, 0.99)) System.out.println(caps.get(caps.size() - 1) + " marker at " + lay.marker[0] + "," + lay.marker[1] + " leader " + java.util.Arrays.toString(lay.leader));
      if (lay.marker != null) check(BoardCanvas.FLAT.inside(lay.marker[0], lay.marker[1], 6.5, 6.5, 0.99), caps.get(caps.size() - 1) + ": the marker inside the hex");
      check(mode == 0 || lay.leader != null, caps.get(caps.size() - 1) + ": the Leader placed by FlatBlocks");
      if (lay.marker != null) {   // Mark, 1 Jan 2027, 18:35: "the unit should shift down to reveal more of the marker" (core v0.242.0 markerShowShare)
        double lw = 21 * (2 - BoardCanvas.FACE_SHARE), lh = 26 + 21 * (1 - BoardCanvas.FACE_SHARE), hm = 6.5; int in = 0, all = 0;
        for (double x = -hm; x <= hm; x += 0.5) for (double y = -hm; y <= hm; y += 0.5) {
          double px = lay.marker[0] + x, py = lay.marker[1] + y; boolean hid = false; all++;
          for (double[] o2 : lay.blocks) if (Math.abs(px - o2[0]) <= bw / 2 && Math.abs(py - o2[1]) <= bh / 2) { hid = true; break; }
          if (!hid && lay.leader != null && Math.abs(px - lay.leader[0]) <= lw / 2 && Math.abs(py - lay.leader[1]) <= lh / 2) hid = true;
          if (!hid) in++;
        }
        double share = in / (double) all; System.out.printf("%s: marker shows %.0f%%%n", caps.get(caps.size() - 1), share * 100);
        check(share >= 0.75, caps.get(caps.size() - 1) + ": at least three quarters of the marker shows");
      }
    }
    int cols = 4, cw = 0, ch = 0; for (BufferedImage b : shots) { cw = Math.max(cw, b.getWidth()); ch = Math.max(ch, b.getHeight()); }
    double k = Math.min(1, 300.0 / cw); int pw = (int) (cw * k), ph = (int) (ch * k), cap = 26, rows = (shots.size() + cols - 1) / cols;
    BufferedImage out = new BufferedImage(cols * (pw + 10) + 10, rows * (ph + cap + 10) + 10, BufferedImage.TYPE_INT_RGB);
    Graphics2D o = out.createGraphics(); o.setColor(Color.WHITE); o.fillRect(0, 0, out.getWidth(), out.getHeight());
    o.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC); o.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    o.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16)); o.setColor(Color.BLACK);
    for (int i = 0; i < shots.size(); i++) {
      int x = 10 + (i % cols) * (pw + 10), y = 10 + (i / cols) * (ph + cap + 10);
      o.drawString(caps.get(i), x, y + 18); BufferedImage b = shots.get(i); o.drawImage(b, x, y + cap, (int) (b.getWidth() * k), (int) (b.getHeight() * k), null);
    }
    o.dispose(); ImageIO.write(out, "png", new File(a[0]));
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
