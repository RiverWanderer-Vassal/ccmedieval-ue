// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import ccue.ui.SheetMap;
import ccmue.engine.*;
import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/**
 * The browser's GMT view: any scenario (GMT's, the Wars of the Roses, Community ones) drawn as GMT's printed setup maps
 * draw a battle, with core {@link SheetMap}: white hexes on a tan frame, the terrain tiles, each unit's sticker with its
 * type code (above it for the side at the top, below for the side at the bottom), each Leader's portrait sticker and his
 * name in italic, the place names, the dashed section lines and the armies' ribbons (Mark, 30 Dec 2026: "why can't you
 * generate GMT-style maps for CCM fan scenarios... Same applies to all other scenarios"). As Napoleonics' SetupSheet.
 */
public final class SetupSheet {
  private SetupSheet() {}
  static final double R = BoardCanvas.R;
  /** A Leader's sticker beside his unit's, as GMT's Medieval maps set it: below and to the left of the unit, overlapping. */
  static final double WITH_DX = -0.30, WITH_DY = 0.18, UNIT_DX = 0.22, UNIT_DY = -0.09;

  private static final Map<BufferedImage, BufferedImage> STICKERS = Collections.synchronizedMap(new WeakHashMap<>());
  /**
   * The flat sticker cut from a block picture (the module's art is the block drawn in relief: its face at the bottom
   * left, its top and right sides shaded): the face, less its coloured border, as GMT's maps print a sticker.
   */
  static BufferedImage sticker(BufferedImage im) {
    if (im == null) return null;
    return STICKERS.computeIfAbsent(im, k -> {
      int w = k.getWidth(), h = k.getHeight(), d = 0;
      while (d < w / 3 && (k.getRGB(d, 1) >>> 24) <= 128) d++;
      if (d >= w / 3) d = 0;
      int b = (int) Math.round(0.055 * Math.min(w - d, h - d));
      int x0 = b, y0 = d + b, x1 = w - d - b, y1 = h - b - 1;
      int bc = k.getRGB(1, (d + h) / 2);
      for (int i = 0; i < 2 * b + 2 && x1 - x0 > w / 3 && y1 - y0 > h / 3; i++) {   // the border's last pixels
        boolean ch = false;
        if (borderShare(k, bc, x1, y0, x1, y1) > 0.5) { x1--; ch = true; }
        if (borderShare(k, bc, x0, y0, x0, y1) > 0.5) { x0++; ch = true; }
        if (borderShare(k, bc, x0, y0, x1, y0) > 0.5) { y0++; ch = true; }
        if (borderShare(k, bc, x0, y1, x1, y1) > 0.5) { y1--; ch = true; }
        if (!ch) break;
      }
      if (x1 - x0 < w / 3 || y1 - y0 < h / 3) return k;
      return k.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    });
  }
  /** The share of a line of pixels that is the block's border colour (or see-through). */
  static double borderShare(BufferedImage k, int bc, int xa, int ya, int xb, int yb) {
    int n = 0, near = 0;
    for (int y = ya; y <= yb; y++) for (int x = xa; x <= xb; x++) {
      int c = k.getRGB(x, y); n++;
      int dr = (c >> 16 & 255) - (bc >> 16 & 255), dg = (c >> 8 & 255) - (bc >> 8 & 255), db = (c & 255) - (bc & 255);
      if ((c >>> 24) < 128 || dr * dr + dg * dg + db * db < 45 * 45) near++;
    }
    return n == 0 ? 0 : near / (double) n;
  }

  /** The type code GMT's maps print under a unit: its kind, with a B for mounted bows (MBC, HBC). */
  static String code(Piece u) {
    if (u.kind == null || u.kind.wagon()) return "";
    String k = u.kind.name();
    if (u.bow && k.endsWith("C") && !k.contains("B")) return k.substring(0, k.length() - 1) + "BC";
    return k;
  }

  /** The tan frame round the hexes, in board units. */
  static Rectangle2D frame(BoardCanvas bc) {
    double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y0 = Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
    for (Hex h : bc.g().board.allHexes()) { Point2D c = bc.centre(h); x0 = Math.min(x0, c.getX()); x1 = Math.max(x1, c.getX()); y0 = Math.min(y0, c.getY()); y1 = Math.max(y1, c.getY()); }
    double hw = BoardCanvas.SQ3 / 2 * R; SheetMap.Layout lay = SheetMap.EPIC;
    double side = lay.frameSide, end = lay.frameEnd;
    return new Rectangle2D.Double(x0 - hw - side * R, y0 - R - end * R, x1 - x0 + 2 * hw + 2 * side * R, y1 - y0 + 2 * R + 2 * end * R);
  }

  /** The opening position as a setup map, width pixels wide (the battlefield turned round when flip). */
  public static BufferedImage render(Game g, int width, boolean flip) {
    BoardCanvas bc = BoardCanvas.previewCanvas(g, flip, false);
    Rectangle2D f = frame(bc);
    double scale = width / f.getWidth();
    BufferedImage im = new BufferedImage(width, (int) Math.round(f.getHeight() * scale), BufferedImage.TYPE_INT_RGB);
    Graphics2D gr = im.createGraphics();
    gr.setColor(SheetMap.EPIC.tan); gr.fillRect(0, 0, im.getWidth(), im.getHeight());
    gr.scale(scale, scale); gr.translate(-f.getX(), -f.getY());
    SheetMap.paint(gr, describe(bc, f));
    gr.dispose();
    return im;
  }

  static SheetMap.Sheet describe(BoardCanvas bc, Rectangle2D f) {
    Game gm = bc.g(); Board b = gm.board; boolean flip = bc.flipped;
    SheetMap.Sheet s = new SheetMap.Sheet(R); s.layout = SheetMap.EPIC; s.frame = f;
    for (Hex h : b.allHexes()) s.hexes.add(bc.centre(h));
    s.terrain = g -> { g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); bc.paintTerrain(g); };
    s.shade = shade(bc, f);
    for (int ex : b.sectionLines()) s.sections.add(new double[] { bc.centre(Board.fromX(ex, ex % 2 == 1 ? 1 : 2)).getX(), f.getY(), f.getMaxY(), 0 });
    // the units first, then the Leaders' stickers over them (as GMT prints a Leader over his unit's corner)
    List<SheetMap.Unit> leaders = new ArrayList<>();
    for (Piece p : gm.pieces()) {
      if (p.gone || p.hex == null || !b.onBoard(p.hex)) continue;
      boolean atTop = (p.side == Side.TOP) != flip;
      Point2D c = bc.centre(p.hex);
      BufferedImage art = sticker(BoardCanvas.art(p));
      if (p.isLeader()) {
        boolean with = gm.unitAt(p.hex) != null;
        Point2D at = with ? new Point2D.Double(c.getX() + WITH_DX * R, c.getY() + (atTop ? 1 : -1) * WITH_DY * R) : c;
        leaders.add(new SheetMap.Unit(at, art, "", SheetMap.INK, atTop));
        // his name in italic under his sticker, as GMT prints it for both sides; else beside it, else above
        double cap = SheetMap.NAME_CAP * R, half = SheetMap.EPIC.sticker * R / 2, ny = at.getY() + half + cap * 0.75;
        String nm = I18n.piece(gm, p);
        if (nm == null || nm.replaceAll("[^\\p{L}]", "").length() < 2) continue;   // a Leader with no name of his own: his sticker alone
        double tw = SheetMap.serifCap(Font.ITALIC, cap).getStringBounds(nm, new java.awt.font.FontRenderContext(null, true, true)).getWidth();
        double nw = tw / 2 + half + R * 0.06;
        // a side at the bottom prints its codes below: the name under the sticker would cover the unit's, so it ends
        // short of the code (as GMT's Artabates)
        double nx = with && !atTop ? Math.min(at.getX(), c.getX() - R * 0.04 - tw / 2) : at.getX();
        SheetMap.Label lb = new SheetMap.Label(nm, nx, ny, 0, cap, 0, SheetMap.INK, true, false);
        lb.spots.add(new Point2D.Double(at.getX() - nw, at.getY() + half * 0.55));
        lb.spots.add(new Point2D.Double(at.getX() + nw, at.getY() + half * 0.55));
        lb.spots.add(new Point2D.Double(at.getX(), at.getY() - half - cap * 0.75));
        lb.spots.add(new Point2D.Double(at.getX(), ny + cap * 1.1));
        // still covered (a crowded hex row: 010's John over a code): slid sideways under or over the sticker, then beside
        // its top or foot, so a name covers a sticker's edge before it covers a code or another name
        for (double dx : new double[] { -0.5, 0.5, -0.9, 0.9 }) {
          lb.spots.add(new Point2D.Double(nx + dx * R, ny));
          lb.spots.add(new Point2D.Double(at.getX() + dx * R, at.getY() - half - cap * 0.75));
          lb.spots.add(new Point2D.Double(nx + dx * R, ny + cap * 1.1));
        }
        lb.spots.add(new Point2D.Double(at.getX() - nw, at.getY() - half * 0.55));
        lb.spots.add(new Point2D.Double(at.getX() + nw, at.getY() - half * 0.55));
        lb.home = c;
        s.labels.add(lb);
        continue;
      }
      boolean led = false;
      for (Piece l : gm.pieces()) if (l.isLeader() && !l.gone && p.hex.equals(l.hex)) led = true;
      Point2D at = led ? new Point2D.Double(c.getX() + UNIT_DX * R, c.getY() + (atTop ? 1 : -1) * UNIT_DY * R) : c;
      s.units.add(new SheetMap.Unit(at, art, code(p), SheetMap.INK, atTop));
    }
    s.units.addAll(leaders);
    labels(bc, s);
    for (Side sd : Side.values()) {
      boolean atTop = (sd == Side.TOP) != flip;
      Color fill = bc.sideColor(sd);
      double out = (SheetMap.EPIC.frameEnd - SheetMap.EPIC.ribbonOut) * R;
      double y = atTop ? f.getY() + out : f.getMaxY() - out;
      boolean light = 0.299 * fill.getRed() + 0.587 * fill.getGreen() + 0.114 * fill.getBlue() > 150;
      s.ribbons.add(new SheetMap.Ribbon(I18n.side(gm, sd).toUpperCase(Locale.ROOT), f.getCenterX(), y, fill, light ? SheetMap.INK : Color.WHITE, fill.darker()));
    }
    return s;
  }

  /** The place names in black, beside their hex where clear of the pieces (above, then below, then to either side). A
   *  name on a run of neighbouring hexes (a row of Exit hexes, a large hill labelled on each hex) is set once, at the
   *  run's middle hex, the others being its other places. */
  static void labels(BoardCanvas bc, SheetMap.Sheet s) {
    Game gm = bc.g(); Board b = gm.board; double size = SheetMap.PLACE_CAP * R;
    Set<Hex> done = new HashSet<>();
    for (Hex h : b.allHexes()) {
      String l = b.label(h); if (l == null || l.isEmpty() || done.contains(h)) continue;
      List<Hex> run = new ArrayList<>(); Deque<Hex> todo = new ArrayDeque<>(); todo.add(h); done.add(h);
      while (!todo.isEmpty()) { Hex x = todo.poll(); run.add(x); for (Hex n : b.neighbours(x)) if (!done.contains(n) && l.equals(b.label(n))) { done.add(n); todo.add(n); } }
      double sx = 0; for (Hex x : run) sx += bc.centre(x).getX();
      final double mx = sx / run.size();
      run.sort(Comparator.comparingDouble(x -> Math.abs(bc.centre(x).getX() - mx)));   // the middle hex first
      String shown = I18n.text().scenarioText(gm, "label." + run.get(0), l);
      SheetMap.Label lb = null;
      for (Hex x : run) {
        Point2D p = bc.centre(x);
        Point2D[] at = { new Point2D.Double(p.getX(), p.getY() + R * 0.62), new Point2D.Double(p.getX(), p.getY() - R * 0.62), new Point2D.Double(p.getX(), p.getY()),
            new Point2D.Double(p.getX() + R * 1.1, p.getY()), new Point2D.Double(p.getX() - R * 1.1, p.getY()) };
        for (Point2D q : at) {
          if (lb == null) { lb = new SheetMap.Label(shown, q.getX(), q.getY(), 0, size, 0, SheetMap.INK, false, true); lb.home = p; lb.preferWhite = true; }
          else lb.spots.add(q);
        }
      }
      s.labels.add(lb);
    }
  }

  /** How light the map is under a point (0 black, 1 white): the white hexes and the tiles painted small. */
  static java.util.function.ToDoubleFunction<Point2D> shade(BoardCanvas bc, Rectangle2D f) {
    double k = 0.4;
    BufferedImage im = new BufferedImage((int) Math.ceil(f.getWidth() * k), (int) Math.ceil(f.getHeight() * k), BufferedImage.TYPE_INT_RGB);
    Graphics2D g = im.createGraphics();
    g.setColor(SheetMap.EPIC.tan); g.fillRect(0, 0, im.getWidth(), im.getHeight());
    g.scale(k, k); g.translate(-f.getX(), -f.getY());
    g.setColor(SheetMap.PAPER); for (Hex h : bc.g().board.allHexes()) g.fill(SheetMap.hex(bc.centre(h), R));
    bc.paintTerrain(g);
    g.dispose();
    return p -> {
      int x = (int) ((p.getX() - f.getX()) * k), y = (int) ((p.getY() - f.getY()) * k);
      if (x < 0 || y < 0 || x >= im.getWidth() || y >= im.getHeight()) return 0.7;
      int c = im.getRGB(x, y);
      return (0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255)) / 255;
    };
  }
}
