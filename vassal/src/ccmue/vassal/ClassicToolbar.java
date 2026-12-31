// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccue.engine.Side;
import ccmue.ui.Art;
import ccmue.ui.GamePanel;
import ccmue.ui.I18n;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;

/**
 * The Classic Vassal toolbar (core ClassicLook, as Samurai Battles 0.0.94 and Ancients): for a player who came from the
 * classic C&C Medieval module (2.2.2), the toolbar is laid out as that module's, in its order and with its own icons
 * (art-gmt cc-medieval/sources/classic-toolbar, copied into art/ as cl_*.png by tools/get-scenarios.sh), unless the
 * setting "Ultimate Edition features" is on. Every button works through this module's own actions:
 * <ul>
 * <li>Player 1 (Top) / Player 2 (Bottom): show that army's hand (faces only where this player may see them);</li>
 * <li>x1 to x7: dice rolled by hand in Manual (under the rules the module rolls each battle's dice);</li>
 * <li>Terrain and Units windows: the pieces off the battlefield, as a palette, in Manual;</li>
 * <li>Notes and Charts: the battle's notes and the player aids;</li>
 * <li>End Turn / Clear Board: the phase's finish button (as F12);</li>
 * <li>Command Cards Inventory: the card manifest.</li>
 * </ul>
 * Left out, as the module does these itself: Retire (seats are taken in the game's own way), Save Map as PNG image, the
 * layer button that hides the units, the Pieces window and the Draw / Inspired Action buttons of the classic hand windows.
 * The buttons show only while a game is on the battlefield. Game-only.
 */
final class ClassicToolbar {
  private ClassicToolbar() {}
  static final List<JComponent> made = new ArrayList<>();

  static void install(CCMUEModule m, JToolBar tb) {
    made.clear();
    add(tb, button("cl_icn_user_silhouette_up_tan.png", null, I18n.t("ui.classic.handTop")), p -> p.classicHand(Side.TOP));
    add(tb, button("cl_icn_user_silhouette_down_purple.png", null, I18n.t("ui.classic.handBottom")), p -> p.classicHand(Side.BOTTOM));
    sep(tb);
    for (int n = 1; n <= 7; n++) { final int k = n; add(tb, button("cl_icn_dice_1.png", "x" + n, I18n.t("ui.classic.dice", n)), p -> p.classicRoll(k)); }
    sep(tb);
    add(tb, button("cl_icn_layers_map.png", null, I18n.t("ui.classic.terrain")), GamePanel::classicPalette);
    add(tb, button("cl_icn_unit_block.png", null, I18n.t("ui.classic.units")), GamePanel::classicPalette);
    add(tb, button("cl_script_yellow.png", null, I18n.t("ui.classic.notes")), GamePanel::classicNotes);
    add(tb, button("cl_icn_clipboard_invoice.png", null, I18n.t("ui.classic.charts")), GamePanel::classicCharts);
    add(tb, button("cl_icn_hourglass.png", null, I18n.t("ui.classic.endTurn")), GamePanel::classicFinish);
    add(tb, button("cl_icn_card.png", null, I18n.t("ui.classic.manifest")), GamePanel::classicManifest);
    shown(false);
  }

  /** The buttons are there only while a game is on the battlefield (core standards: no toolbar before the game). */
  static void shown(boolean on) {
    for (JComponent c : made) c.setVisible(on);
    if (!made.isEmpty() && made.get(0).getParent() != null) { made.get(0).getParent().revalidate(); made.get(0).getParent().repaint(); }
  }

  static void add(JToolBar tb, JButton b, java.util.function.Consumer<GamePanel> act) {
    b.addActionListener(e -> { CCMUEModule m = CCMUEModule.getInstance(); if (m != null && m.panel != null) act.accept(m.panel); });
    tb.add(b); made.add(b);
  }
  static void sep(JToolBar tb) { JToolBar.Separator s = new JToolBar.Separator(); tb.add(s); made.add(s); }

  static JButton button(String art, String text, String tip) {
    JButton b = new ccue.ui.ReadableButton();
    if (text != null) b.setText(text);
    Icon ic = icon(art, 24);
    if (ic != null) b.setIcon(ic); else if (text == null) b.setText(tip);   // (no icon in this build: its name)
    b.setToolTipText(tip); b.setFocusable(false); b.setMargin(new Insets(1, 3, 1, 3));
    return b;
  }
  static Icon icon(String art, int h) {
    BufferedImage im = Art.get(art);
    if (im == null) return null;
    int w = Math.max(1, im.getWidth() * h / im.getHeight());
    return new ImageIcon(im.getScaledInstance(w, h, Image.SCALE_SMOOTH));
  }
}
