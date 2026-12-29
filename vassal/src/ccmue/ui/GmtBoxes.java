// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.awt.Component;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Find a copy (Help menu, and the boxes lock): the Base Game and Expansion #1, each as its cover opening its page at GMT
 * Games, in core's {@link ccue.ui.Boxes}, as CCN UE's GmtBoxes. Under each box, BoardGamePrices, GeekMarket and eBay.
 * The pages and BoardGameGeek ids were read on 29 Dec 2026 (GMT: p-887 the 2nd printing, the only base game page in
 * GMT's Medieval list; p-899 the Crusades). The Base Game's cover is the module's images/box-cover.jpg; the Crusades box
 * shows an empty frame until its cover is in the art.
 */
public final class GmtBoxes {
  private GmtBoxes() { }
  static final String GAME = "Commands & Colors: Medieval";
  /** cover image in the module (or null), title key, page at GMT, BoardGameGeek id, search text. */
  static final String[][] BOXES = {
    { "images/box-cover.jpg", "ui.box.base", "https://www.gmtgames.com/p-887-commands-colors-medieval-2nd-printing.aspx", "209003", "Commands & Colors Medieval" },
    { "images/box-exp1.jpg", "ui.box.exp1", "https://www.gmtgames.com/p-899-commands-colors-medieval-expansion-1-crusades-mid-eastern-battles-1.aspx", "325623", "Commands & Colors Medieval Crusades" },
  };
  static BufferedImage cover(String path) {
    try (java.io.InputStream in = VASSAL.build.GameModule.getGameModule().getDataArchive().getInputStream(path)) { return javax.imageio.ImageIO.read(in); }
    catch (Exception e) { return null; }
  }
  /** The boxes' short names, 0 the Base Game, for the Quick setup's boxes question. */
  public static List<String> names() { List<String> l = new ArrayList<>(); for (String[] b : BOXES) l.add(I18n.t(b[1])); return l; }
  /** A box's full name: "Commands & Colors: Medieval (Base Game)". */
  public static String title(int box) {
    String[] b = BOXES[Math.max(0, Math.min(box, BOXES.length - 1))];
    return box == 0 ? GAME + " (" + I18n.t(b[1]) + ")" : GAME + " " + I18n.t(b[1]);
  }
  public static List<ccue.ui.Boxes.Box> all() {
    List<ccue.ui.Boxes.Box> l = new ArrayList<>();
    for (int i = 0; i < BOXES.length; i++) { String[] b = BOXES[i];
      l.add(new ccue.ui.Boxes.Box(i == 0 ? GAME + "<br>(" + I18n.t(b[1]) + ")" : GAME + "<br>" + I18n.t(b[1]), cover(b[0]), b[2], b[4], Integer.parseInt(b[3]))); }
    return l;
  }
  /** The Find a copy window near {@code near}. */
  public static void show(Component near) {
    ccue.ui.Boxes.show(near, I18n.t("ui.find.title"), I18n.t("ui.find.head"), I18n.t("ui.boxes.close"),
        b -> I18n.t("ui.find.tip", b.title.replace("<br>", " ")), s -> I18n.t("ui.find.linkTip", s), all());
  }
}
