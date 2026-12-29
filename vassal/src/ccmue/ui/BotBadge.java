// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

/**
 * VarRobot's badge on its side's army bar (as Ancients' Varrobot and CCN's Bernabotte): a bronze coin struck with a cog for the automaton
 * and a V, drawn here.
 */
public final class BotBadge {
  private BotBadge() {}
  private static BufferedImage im;
  public static synchronized BufferedImage get() {
    if (im != null) return im;
    int s = 96; BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = b.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setColor(new Color(0, 0, 0, 90)); g.fill(new Ellipse2D.Double(5, 7, s - 9, s - 9));
    g.setPaint(new RadialGradientPaint(new Point2D.Double(s * 0.38, s * 0.34), s * 0.62f, new float[] { 0f, 1f }, new Color[] { new Color(236, 196, 120), new Color(140, 92, 36) }));
    g.fill(new Ellipse2D.Double(2, 2, s - 8, s - 8));
    g.setColor(new Color(90, 55, 18)); g.setStroke(new BasicStroke(3f)); g.draw(new Ellipse2D.Double(3, 3, s - 10, s - 10));
    g.setStroke(new BasicStroke(1.2f)); g.draw(new Ellipse2D.Double(10, 10, s - 24, s - 24));   // the coin's inner rim
    double cx = (s - 6) / 2.0, cy = (s - 6) / 2.0, ro = s * 0.33, ri = s * 0.26;
    Path2D cog = new Path2D.Double(); int teeth = 10;
    for (int i = 0; i < teeth * 2; i++) {
      double a0 = Math.PI * i / teeth, a1 = Math.PI * (i + 1) / teeth, r = i % 2 == 0 ? ro : ri;
      double x0 = cx + r * Math.cos(a0), y0 = cy + r * Math.sin(a0), x1 = cx + r * Math.cos(a1), y1 = cy + r * Math.sin(a1);
      if (i == 0) cog.moveTo(x0, y0); else cog.lineTo(x0, y0);
      cog.lineTo(x1, y1);
    }
    cog.closePath();
    Area a = new Area(cog); a.subtract(new Area(new Ellipse2D.Double(cx - s * 0.17, cy - s * 0.17, s * 0.34, s * 0.34)));
    g.setColor(new Color(105, 64, 22, 200)); g.fill(a);
    g.setColor(new Color(255, 236, 190, 120)); g.setStroke(new BasicStroke(1f)); g.draw(a);
    g.setFont(new Font("Serif", Font.BOLD, (int) (s * 0.30))); FontMetrics fm = g.getFontMetrics();
    g.setColor(new Color(70, 40, 10)); g.drawString("V", (float) (cx - fm.stringWidth("V") / 2.0), (float) (cy + fm.getAscent() * 0.36));
    g.dispose();
    return im = b;
  }
}
