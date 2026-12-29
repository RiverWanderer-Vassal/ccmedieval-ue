// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

/**
 * Varrobot's badge on its side's army bar: a robot knight's head (Mark, 29 Dec 2026: "Robot medieval leader head would
 * be better"): a steel great helm with a crest, glowing eyes in the vision slit and rivets, on a bronze disc, drawn here.
 */
public final class BotBadge {
  private BotBadge() {}
  private static BufferedImage im;
  public static synchronized BufferedImage get() {
    if (im != null) return im;
    int s = 96; BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = b.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(new Color(0, 0, 0, 90)); g.fill(new Ellipse2D.Double(5, 7, s - 9, s - 9));
    g.setPaint(new RadialGradientPaint(new Point2D.Double(s * 0.38, s * 0.34), s * 0.62f, new float[] { 0f, 1f }, new Color[] { new Color(236, 196, 120), new Color(140, 92, 36) }));
    g.fill(new Ellipse2D.Double(2, 2, s - 8, s - 8));
    g.setColor(new Color(90, 55, 18)); g.setStroke(new BasicStroke(3f)); g.draw(new Ellipse2D.Double(3, 3, s - 10, s - 10));
    double cx = (s - 6) / 2.0;
    // the crest: a red plume over the helm
    Path2D plume = new Path2D.Double(); plume.moveTo(cx - 4, 24); plume.curveTo(cx - 2, 8, cx + 14, 6, cx + 22, 14); plume.curveTo(cx + 12, 13, cx + 6, 18, cx + 5, 24); plume.closePath();
    g.setColor(new Color(178, 30, 30)); g.fill(plume); g.setColor(new Color(90, 10, 10)); g.setStroke(new BasicStroke(1.2f)); g.draw(plume);
    // the great helm: flat top, straight sides, a slight taper to the chin
    Path2D helm = new Path2D.Double();
    helm.moveTo(cx - 22, 30); helm.quadTo(cx - 22, 22, cx - 12, 21); helm.lineTo(cx + 12, 21); helm.quadTo(cx + 22, 22, cx + 22, 30);
    helm.lineTo(cx + 21, 66); helm.quadTo(cx, 74, cx - 21, 66); helm.closePath();
    g.setPaint(new LinearGradientPaint(new Point2D.Double(cx - 22, 0), new Point2D.Double(cx + 22, 0), new float[] { 0f, 0.35f, 1f },
        new Color[] { new Color(120, 126, 134), new Color(226, 230, 236), new Color(96, 100, 108) }));
    g.fill(helm); g.setColor(new Color(40, 42, 48)); g.setStroke(new BasicStroke(2f)); g.draw(helm);
    g.setStroke(new BasicStroke(1.6f)); g.draw(new Line2D.Double(cx, 22, cx, 71));   // the ridge down the front
    // the vision slit, with two glowing eyes
    g.setColor(new Color(20, 20, 26)); g.fill(new RoundRectangle2D.Double(cx - 18, 38, 36, 7, 3, 3));
    for (int k = -1; k <= 1; k += 2) {
      double ex = cx + k * 9;
      g.setPaint(new RadialGradientPaint(new Point2D.Double(ex, 41.5), 7f, new float[] { 0f, 1f }, new Color[] { new Color(120, 255, 255, 230), new Color(0, 180, 255, 0) }));
      g.fill(new Ellipse2D.Double(ex - 7, 34.5, 14, 14));
      g.setColor(new Color(200, 255, 255)); g.fill(new Ellipse2D.Double(ex - 2.5, 39.5, 5, 4));
    }
    // breathing holes and rivets
    g.setColor(new Color(30, 32, 38));
    for (int r = 0; r < 2; r++) for (int i = 0; i < 3; i++) { g.fill(new Ellipse2D.Double(cx + 5 + i * 4.5, 52 + r * 5, 2.4, 2.4)); g.fill(new Ellipse2D.Double(cx - 7.4 - i * 4.5, 52 + r * 5, 2.4, 2.4)); }
    g.setColor(new Color(250, 250, 255)); for (int k = -1; k <= 1; k += 2) for (int i = 0; i < 3; i++) g.fill(new Ellipse2D.Double(cx + k * 18 - 1.3, 28 + i * 14, 2.6, 2.6));
    g.dispose();
    return im = b;
  }
}
