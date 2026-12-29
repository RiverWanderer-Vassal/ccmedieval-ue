// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import javax.swing.SwingUtilities;

/** The harness's look at the Victory Banner track (core BannerTrack): each side's track shows as many banners as the side
 *  has, a click on the bar's banners opens it and a second closes it. Prints TRACKCHECK OK or MISMATCH. */
public final class TrackProbe {
  private TrackProbe() { }
  public static String run(GamePanel p) throws Exception {
    StringBuilder sb = new StringBuilder(); boolean[] ok = { true };
    SwingUtilities.invokeAndWait(() -> {
      ccmue.engine.Game g = p.c.game();
      for (Side s : Side.values()) {
        ccue.ui.BannerTrack.Host h = BannerTrackCcm.host(p, s);
        int shown = h.won().size() + h.held().size();
        sb.append(' ').append(s).append(' ').append(shown).append('/').append(g.banners(s)).append(" of ").append(h.needed());
        if (shown != g.banners(s)) ok[0] = false;
      }
      BannerTrackCcm.toggle(p.leftBar, p, Side.TOP);
      boolean open = ccue.ui.BannerTrack.isOpen(Side.TOP);
      BannerTrackCcm.toggle(p.leftBar, p, Side.TOP);
      boolean shut = !ccue.ui.BannerTrack.isOpen(Side.TOP);
      sb.append(" opens=").append(open).append(" closes=").append(shut);
      if (!open || !shut) ok[0] = false;
    });
    return "TRACKCHECK " + (ok[0] ? "OK" : "MISMATCH") + ":" + sb;
  }
}
