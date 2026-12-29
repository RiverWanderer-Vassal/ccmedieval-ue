// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import java.awt.Point;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import javax.swing.SwingUtilities;

/** The harness's look at a card landed on the battlefield (core CardLanding): with the battlefield zoomed in, a click on
 *  the card as drawn picks it up (it was missed away from zoom 1, the click going to the hex below), and puts it away.
 *  Prints CARDCLICKCHECK OK or MISMATCH. */
public final class CardProbe {
  private CardProbe() { }
  public static String run(GamePanel p) throws Exception {
    String[] out = { null };
    SwingUtilities.invokeAndWait(() -> {
      BoardCanvas bc = p.board;
      double s0 = bc.scale, ox0 = bc.ox, oy0 = bc.oy;
      try {
        bc.scale = s0 * 1.7; bc.ox = ox0 - 120; bc.oy = oy0 - 60;   // zoomed in and panned
        ccmue.engine.Card c = ccmue.engine.Card.values()[0];
        BufferedImage im = CardFaces.image(c);
        if (im == null) { out[0] = "CARDCLICKCHECK SKIPPED: no card art"; return; }
        CardPlays.Play pl = new CardPlays.Play(im, Side.TOP, c); pl.t0 = ccue.ui.CardLanding.now() - 60000; pl.auto = false;
        bc.cards.plays.add(pl);
        BufferedImage frame = new BufferedImage(Math.max(1, bc.getWidth()), Math.max(1, bc.getHeight()), BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = frame.createGraphics(); bc.paint(g); g.dispose();
        Rectangle2D r = bc.cards.rects.get(pl);
        if (r == null) { out[0] = "CARDCLICKCHECK MISMATCH: card not drawn"; bc.cards.plays.remove(pl); return; }
        Point2D sc = bc.toScreen(r.getCenterX(), r.getCenterY());
        Point at = new Point((int) Math.round(sc.getX()), (int) Math.round(sc.getY()));
        Point2D b = bc.toBoard(at.x, at.y);
        boolean grabbed = bc.cards.grab(b.getX(), b.getY(), at);
        bc.cards.release(at);
        boolean gone = !bc.cards.plays.contains(pl) || pl.offAt > 0;
        bc.cards.plays.remove(pl); bc.cards.rects.remove(pl);
        out[0] = "CARDCLICKCHECK " + (grabbed && gone ? "OK" : "MISMATCH") + ": zoom " + String.format("%.2f", bc.scale) + " grabbed=" + grabbed + " put away=" + gone;
      } finally { bc.scale = s0; bc.ox = ox0; bc.oy = oy0; bc.repaint(); }
    });
    return out[0];
  }
}
