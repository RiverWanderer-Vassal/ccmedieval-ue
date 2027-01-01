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
 * The One block view, flat and tilted, as a rendered check (core v0.230.0/v0.238.0): a Leader with a foot unit, a Leader
 * with a mounted unit and each alone, in four hexes side by side, with a number and with strength icons. Checks that
 * every block's face is Kind.oneW x oneH and that the tilted view is offered for One block and never for Labels.
 *   OneBlockShot <out.png> [scenario, default 001]     (xvfb; art in ./art or -Dccmue.art)
 */
public final class OneBlockShot {
  static int fails;
  static void check(boolean ok, String what) { System.out.println((ok ? "OK   " : "FAIL ") + what); if (!ok) fails++; }
  public static void main(String[] a) throws Exception {
    Standalone.setArt(System.getProperty("ccmue.art", "art"));
    Game g = new Game(Scenario.parse(Scenarios.text(a.length > 1 ? a[1] : "001")));
    Side s = Side.BOTTOM;
    List<Piece> foot = new ArrayList<>(), mounted = new ArrayList<>(), leaders = new ArrayList<>();
    for (Piece p : g.pieces()) { if (p.side != s || p.gone || p.hex == null) continue; if (p.isLeader()) { if (!p.royal) leaders.add(p); } else if (p.kind != null && p.kind.foot) foot.add(p); else if (p.kind != null && p.kind != Types.Kind.WAGON) mounted.add(p); }
    if (foot.size() < 2 || mounted.size() < 2 || leaders.size() < 2) throw new IllegalStateException("scenario needs two foot, two mounted, two Leaders of the bottom side");
    // four hexes in a row near the middle of the battlefield, nobody in them
    BoardCanvas bc0 = BoardCanvas.previewCanvas(g, false, false);
    List<Hex> hs = new ArrayList<>(g.board.allHexes());
    double midY = bc0.boardH() * 0.62, midX = bc0.boardW() * 0.5;
    hs.sort(Comparator.comparingDouble(h -> Math.abs(bc0.centre(h).getY() - midY) * 3 + Math.abs(bc0.centre(h).getX() - midX)));
    Hex h0 = hs.get(0); double y0 = bc0.centre(h0).getY();
    List<Hex> row = new ArrayList<>();
    for (Hex h : g.board.allHexes()) if (Math.abs(bc0.centre(h).getY() - y0) < 1 && bc0.centre(h).getX() >= bc0.centre(h0).getX() - 1) row.add(h);
    row.sort(Comparator.comparingDouble(h -> bc0.centre(h).getX()));
    Hex[] at = row.subList(0, 4).toArray(new Hex[0]);
    for (Piece p : g.pieces()) for (Hex h : at) if (h.equals(p.hex)) p.hex = null;
    foot.get(0).hex = at[0]; leaders.get(0).hex = at[0];
    mounted.get(0).hex = at[1]; leaders.get(1).hex = at[1];
    foot.get(1).hex = at[2]; mounted.get(1).hex = at[3];
    foot.get(0).blocks = 4; mounted.get(0).blocks = 3; foot.get(1).blocks = 2; mounted.get(1).blocks = 1;

    ViewOptions.setPieces(ViewOptions.Pieces.LABELS, false);
    check(!ViewOptions.tiltView(), "Labels: no tilted board");
    check(!BoardCanvas.previewCanvas(g, false, true).tilting(), "Labels: a tilted preview draws flat");
    ViewOptions.setPieces(ViewOptions.Pieces.BLOCK_NUMBER, false);
    check(ViewOptions.tiltView(), "One block: the tilted board is offered");
    check(BoardCanvas.previewCanvas(g, false, true).tilting(), "One block: tilted preview tilts");
    double upm = BoardCanvas.UPM;
    check(Math.abs(BoardCanvas.wMm(ccue.ui.PieceSizes.Kind.FOOT) - ccue.ui.PieceSizes.Kind.FOOT.oneW()) < 1e-9 && Math.abs(BoardCanvas.wMm(ccue.ui.PieceSizes.Kind.MOUNTED) - ccue.ui.PieceSizes.Kind.MOUNTED.oneW()) < 1e-9 && Math.abs(BoardCanvas.hMm(ccue.ui.PieceSizes.Kind.LEADER) - ccue.ui.PieceSizes.Kind.LEADER.oneH()) < 1e-9, "One block: faces at Kind.oneW x oneH");
    { ccue.ui.OneBlockLayout.Places op = ccue.ui.OneBlockLayout.get(new ccue.ui.OneBlockLayout.Mix(ccue.ui.PieceSizes.Kind.FOOT, true, ccue.ui.OneBlockLayout.Marker.NONE, false, false, false)); java.awt.geom.Point2D pu = bc0.places(foot.get(0)).unit; check(Math.abs(pu.getX() - op.unit[0]) < 1e-9 && Math.abs(pu.getY() - op.unit[1]) < 1e-9, "One block: placed by core OneBlockLayout"); }

    String[][] panels = { { "BLOCK_NUMBER", "f", "One block with a number, flat board" }, { "BLOCK_NUMBER", "t", "One block with a number, tilted board" },
      { "BLOCK_ICONS", "f", "One block with strength icons, flat board" }, { "BLOCK_ICONS", "t", "One block with strength icons, tilted board" } };
    List<BufferedImage> crops = new ArrayList<>();
    for (String[] pn : panels) {
      ViewOptions.setPieces(ViewOptions.Pieces.valueOf(pn[0]), false);
      BoardCanvas bc = BoardCanvas.previewCanvas(g, false, pn[1].equals("t"));
      int w = 5200, h = (int) Math.round(w * bc.viewH() / bc.viewW());
      bc.setSize(w, h);
      BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
      double x0 = 1e9, y0b = 1e9, x1 = -1e9, y1 = -1e9, R = BoardCanvas.R;
      for (Hex hx : at) for (double[] o : new double[][] { { -R, -R }, { R, R } }) {
        Point2D c = bc.centre(hx); Point2D q = bc.toScreen(c.getX() + o[0] * 1.05, c.getY() + o[1] * 1.0);
        x0 = Math.min(x0, q.getX()); y0b = Math.min(y0b, q.getY()); x1 = Math.max(x1, q.getX()); y1 = Math.max(y1, q.getY());
      }
      y0b -= (y1 - y0b) * (pn[1].equals("t") ? 0.7 : 0.25);
      int cx = (int) Math.max(0, x0), cy = (int) Math.max(0, y0b), cw = (int) Math.min(w - cx, x1 - x0), ch = (int) Math.min(h - cy, y1 - y0b);
      crops.add(im.getSubimage(cx, cy, cw, ch));
    }
    int cw = 0, ch = 0; for (BufferedImage c : crops) { cw = Math.max(cw, c.getWidth()); ch = Math.max(ch, c.getHeight()); }
    double sc = Math.min(1.0, 900.0 / cw); int pw = (int) (cw * sc), ph = (int) (ch * sc), cap = 34;
    BufferedImage out = new BufferedImage(pw * 2 + 30, (ph + cap) * 2 + 30, BufferedImage.TYPE_INT_RGB);
    Graphics2D o = out.createGraphics(); o.setColor(Color.WHITE); o.fillRect(0, 0, out.getWidth(), out.getHeight());
    o.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC); o.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    o.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 20)); o.setColor(Color.BLACK);
    for (int i = 0; i < 4; i++) {
      int x = 10 + (i % 2) * (pw + 10), y = 10 + (i / 2) * (ph + cap + 10);
      o.drawString(panels[i][2], x, y + 24);
      BufferedImage c = crops.get(i); o.drawImage(c, x, y + cap, (int) (c.getWidth() * sc), (int) (c.getHeight() * sc), null);
    }
    o.dispose();
    ImageIO.write(out, "png", new File(a[0]));
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
