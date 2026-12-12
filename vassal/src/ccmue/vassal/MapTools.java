// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.Game;
import ccmue.ui.I18n;
import ccue.engine.Side;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import VASSAL.build.GameModule;

/**
 * The map buttons' module side (core BoardButtons; as CCA UE's GameFlow and TestReports): the photo of the battlefield
 * beside the game's log, and the comment on the last action into the chat (core CommentWindow and ActionComments), which
 * the chat log (core ChatLog) keeps beside the game's log with the action's index.
 */
final class MapTools {
  private MapTools() { }

  /** This moment's photo, beside the game's automatic log ("&lt;log&gt; action N.jpg", "&lt;log&gt; end.jpg"), or null. */
  static File photoFile(CCMUEModule m) {
    Game g = m.game; File log = AutoLog.current;
    if (g == null || g.historySize() == 0 || log == null) return null;
    String base = log.getPath().replaceFirst("\\.vlog$", "");
    return new File(base + (g.phase() == Game.Phase.OVER ? " end" : " action " + g.historySize()) + ".jpg");
  }
  /** Takes the photo (the battlefield as it stands, under a band naming the battle and the banners). */
  static void takePhoto(CCMUEModule m) {
    Game g = m.game; File f = photoFile(m); if (g == null || f == null || f.exists() || m.panel == null) return;
    AutoLog.flush();
    JComponent board = m.panel.board();
    int w = Math.max(400, board.getWidth()), h = Math.max(300, board.getHeight()), band = 44;
    BufferedImage im = new BufferedImage(w, h + band, BufferedImage.TYPE_INT_RGB);
    Graphics2D g2 = im.createGraphics();
    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g2.setColor(new Color(0x2b2a33)); g2.fillRect(0, 0, w, band);
    g2.setColor(new Color(0xf3ecd6)); g2.setFont(new Font("Serif", Font.BOLD, 18));
    String title = g.scenario.name + (g.scenario.date.isEmpty() ? "" : " - " + g.scenario.date);
    String score = g.banners(Side.TOP) + " - " + g.banners(Side.BOTTOM) + " / " + g.scenario.banners + "   ·   " + (g.phase() == Game.Phase.OVER ? I18n.t("ui.photo.end") : I18n.t("ui.photo.action", g.historySize()));
    g2.drawString(title, 12, 28);
    g2.setFont(new Font("SansSerif", Font.PLAIN, 14)); FontMetrics fm = g2.getFontMetrics();
    g2.drawString(score, w - fm.stringWidth(score) - 12, 28);
    g2.translate(0, band); board.paint(g2); g2.dispose();
    try { javax.imageio.ImageIO.write(im, "jpg", f); m.panel.note(I18n.t("ui.photo.saved", f.getName())); }
    catch (Exception e) { GameModule.getGameModule().warn(I18n.t("ui.photo.failed", f.getName(), String.valueOf(e.getMessage()))); }
    board.repaint();
  }

  /** The game's position as the chat log indexes it ([t3.2.57]), or null before the first action. */
  static String index(Game g) { return g.historySize() == 0 ? null : "t" + g.turn() + "." + g.phase().ordinal() + "." + (g.historySize() - 1); }
  /** The last action's last log line (English, or the player's language), or null before the first. */
  static String lastAction(Game g, boolean local) {
    if (g.historySize() == 0) return null;
    List<String> l = g.log(); List<ccue.engine.Msg> ms = g.logMsgs();
    if (l.isEmpty()) return null;
    int at = l.size() - 1;
    String t = l.get(at);
    if (local && at < ms.size()) { try { t = I18n.r(g, ms.get(at)); } catch (RuntimeException e) { } }
    return t.replaceAll("<[^>]+>", "").trim();
  }
  /** The comment window (the map's speech bubble, More…): core CommentWindow; into the chat for everyone, with the
   *  action's index, so the chat log beside the game's log keeps it. */
  static void comment(CCMUEModule m) {
    Game g = m.game;
    if (g == null) return;
    String idx = index(g), english = lastAction(g, false), shown = lastAction(g, true);
    ccue.ui.CommentWindow.show(SwingUtilities.getWindowAncestor(m.holder), I18n::t, ccue.vassal.ActionComments.KINDS, shown, idx, (kind, said) -> {
      String body = ccue.vassal.ActionComments.line(kind, english, said, idx);
      GameModule gm = GameModule.getGameModule();
      VASSAL.build.module.Chatter ch = gm == null ? null : gm.getChatter();
      if (ch != null) ch.send("<" + CCMUEModule.pointerName() + "> - " + body);
    });
  }
}
