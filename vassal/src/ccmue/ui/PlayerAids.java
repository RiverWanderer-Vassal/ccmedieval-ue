// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

/**
 * The player aids: this battle's notes and Inspired Action sheets, the CCM reference sheets, the Terrain Charts and the Crusades unit reference
 * cards (the GMT sheets of the v4 module). One window, a tab per sheet, each whole in core's AidViewer.
 */
public final class PlayerAids {
  private PlayerAids() {}
  private static JFrame frame;

  static void add(JTabbedPane t, String title, Component c) { if (c != null) t.addTab(title, c); }
  /** One printed sheet, whole, in core's player aid viewer (wheel zoom at the pointer, drag, + / - / whole / width;
   *  core v0.156.0, standards row "Player aids are whole sheets"). */
  static Component page(String img) {
    BufferedImage im = Art.get(img); if (im == null) return null;
    return new ccue.ui.AidViewer(new Dimension(im.getWidth(), im.getHeight()), () -> Art.get(img), I18n::t);
  }
  /** The sharp render where the build has it, else the older picture. */
  static String sharp(String render, String older) { return Art.get(render) != null ? render : older; }
  /** Several printed pages as sub-tabs (those present). */
  static Component pages(String... imgs) {
    JTabbedPane p = new JTabbedPane(); Component only = null; int n = 0;
    for (int i = 0; i < imgs.length; i++) { Component c = page(imgs[i]); if (c != null) { p.addTab(I18n.t("ui.aids.page", i + 1), c); only = c; n++; } }
    return n == 0 ? null : n == 1 ? only : p;
  }

  /** The Inspired Action Reference Sheet of an army. */
  /** The 2.2.0 module's Inspired Leadership Action cards: those on this battle's sheets (every card with no battle). */
  static final String[][] ILA_CARDS = { { "MOUNTED_CHARGE", "ia_mounted_charge.png" }, { "FOOT_ONSLAUGHT", "ia_foot_onslaught.png" },
      { "RALLY", "ia_rally.png" }, { "FIRE_AND_CLOSE", "ia_fire_and_close.png" }, { "DARKEN_THE_SKY", "ia_darken_the_sky.png" },
      { "MOVE_FIRE_MOVE", "ia_move_fire_move.png" }, { "REDEPLOY", "ia_redeploy.png" }, { "FIGHTING_MARCH", "ia_fightingmarch.png" },
      { "LINE_COMMAND", "ia_line_command.png" }, { "HIT_AND_RUN", "ia_hitnrun.png" } };
  /** The Inspired Leadership Action card of an action, or null where there is none (Berserk, Divine Light). */
  public static BufferedImage ilaCard(String action) { return ilaCard(action, null); }
  /** The card as printed on this army's sheet: the sharp base game cards for BYZ/SAS (the Crusades sheets word some differently). */
  public static BufferedImage ilaCard(String action, String sheet) {
    BufferedImage hd = !"BYZ".equals(sheet) && !"SAS".equals(sheet) ? null : Art.get("ia_hd_" + action.toLowerCase(java.util.Locale.ROOT) + ".jpg");   // cut from the sharp base game sheets (2756 px)
    if (hd != null) return hd;
    for (String[] c : ILA_CARDS) if (c[0].equals(action)) return Art.get(c[1]); return null;
  }
  static String inspiredSheet(String id) {
    switch (id == null ? "" : id) {
      case "BYZ": return sharp("aid_ia_byz.jpg", "ccm-ref-sheet-inspired-byz.jpg"); case "SAS": return sharp("aid_ia_sas.jpg", "ccm-ref-sheet-inspired-sas.jpg");
      case "CRUSADER": return sharp("aid_ia_crus.jpg", "Crusader IA.png"); case "TURK": return sharp("aid_ia_turk.jpg", "Turk IA.png");
      case "FATIMID": return sharp("aid_ia_fat.jpg", "Fatamid IA.png"); case "AYYUBID": return sharp("aid_ia_ayy.jpg", "Ayyubid IA.png");
      case "VIKING": return sharp("aid_ia_viking.jpg", "VIKING INSPIRED ACTIONS.png"); case "SAXON": return sharp("aid_ia_saxon.jpg", "SAXON INSPIRED ACTIONS.png");
      default: return null;
    }
  }
  /** The game whose Battle Notes head the aids (set by the host). */
  public static java.util.function.Supplier<ccmue.engine.Game> game = () -> null;
  private static Object shownFor;
  /** F1: open the aids, or close them when they are open (core KeyRouter standard). */
  public static void toggle(Component near) { if (frame != null && frame.isShowing()) frame.dispose(); else show(near); }
  /** Esc: close the aids if they are open; whether it did. */
  public static boolean close() { if (frame != null && frame.isShowing()) { frame.dispose(); return true; } return false; }
  public static void show(Component near) {
    ccmue.engine.Game cur = game.get(); Object key = cur == null ? "" : cur.scenario;
    if (frame != null && frame.isDisplayable() && shownFor == key) { frame.setState(java.awt.Frame.NORMAL); frame.setVisible(true); frame.toFront(); return; }   // already open: bring it forward
    shownFor = key;
    if (frame != null) frame.dispose();
    frame = new JFrame(I18n.t("ui.aids.title"));
    JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
    if (cur != null) { JScrollPane sp = new JScrollPane(BattleNotes.pane(cur.scenario, cur)); sp.getVerticalScrollBar().setUnitIncrement(20); tabs.addTab(I18n.t("ui.panel.battleNotes"), sp); }
    if (cur != null) for (ccue.engine.Side sd : ccue.engine.Side.values()) {   // this battle's Inspired Action sheets
      String f = inspiredSheet(cur.scenario.sheet.get(sd));
      if (f != null) add(tabs, I18n.t("ui.aids.inspired", I18n.side(cur, sd)), page(f));
    }
    add(tabs, I18n.t("ui.aids.reference"), pages(sharp("aid_ref_base1.jpg", "ccm-ref-sheet-base1.jpg"), sharp("aid_ref_base2.jpg", "ccm-ref-sheet-base2.jpg")));
    add(tabs, I18n.t("ui.aids.terrain"), pages(sharp("aid_terrain-1.png", "CCM.Terrain.Chart.v1.0.png"), sharp("aid_terrain-2.png", "Chart.Terrain.Gates.v1.0.png")));
    add(tabs, I18n.t("ui.aids.exp1"), pages(sharp("aid_ref_crus1.jpg", "Exp1 Foot Unit Reference.png"), sharp("aid_ref_crus2.jpg", "Exp1 Mounted Unit Reference.png")));
    add(tabs, I18n.t("ui.aids.card"), pages("aid_reference-1.png", "aid_reference-2.png"));   // Douglas Triggs' CCM reference card (community)
    if (cur != null) tabs.addTab(I18n.t("ui.aids.tabStats"), new GameStats(game));   // the game's statistics, live (core standards, as CCN)
    if (tabs.getTabCount() == 0) tabs.addTab(I18n.t("ui.aids.tab"), new JLabel(I18n.t("ui.aids.missing"), SwingConstants.CENTER));
    frame.add(tabs);
    Dimension sc = Toolkit.getDefaultToolkit().getScreenSize();
    frame.setSize(Math.min(1000, sc.width - 80), Math.min(1000, sc.height - 80));
    frame.setLocationRelativeTo(near);
    frame.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
    frame.setVisible(true);
  }
}
