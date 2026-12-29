// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

/**
 * The player aids: this battle's notes and Inspired Action sheets, the CCM reference sheets, the Terrain Charts and the Crusades unit reference
 * cards (the GMT sheets of the v4 module). One window, a tab per sheet, fit-to-width with zoom.
 */
public final class PlayerAids {
  private PlayerAids() {}
  private static JFrame frame;

  static void add(JTabbedPane t, String title, Component c) { if (c != null) t.addTab(title, c); }
  /** One printed page, fit to width, zoomable. */
  static Component page(String img) {
    BufferedImage im = Art.get(img); if (im == null) return null;
    Page pg = new Page(im); JScrollPane sp = new JScrollPane(pg);
    sp.getVerticalScrollBar().setUnitIncrement(24); sp.getHorizontalScrollBar().setUnitIncrement(24);
    sp.getViewport().addComponentListener(new ComponentAdapter() { @Override public void componentResized(ComponentEvent e) { pg.revalidate(); pg.repaint(); } });
    return sp;
  }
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
  public static BufferedImage ilaCard(String action) { for (String[] c : ILA_CARDS) if (c[0].equals(action)) return Art.get(c[1]); return null; }
  static Component ilaCards(ccmue.engine.Game cur) {
    JTabbedPane p = new JTabbedPane(JTabbedPane.LEFT, JTabbedPane.SCROLL_TAB_LAYOUT); int n = 0;
    for (String[] c : ILA_CARDS) {
      boolean onSheet = cur == null;
      if (cur != null) for (ccue.engine.Side sd : ccue.engine.Side.values()) onSheet |= cur.sheet(sd).has(ccmue.engine.Inspired.Leadership.valueOf(c[0]));
      Component pg = onSheet ? page(c[1]) : null;
      if (pg != null) { p.addTab(I18n.t("ila." + c[0]), pg); n++; }
    }
    return n == 0 ? null : p;
  }
  static String inspiredSheet(String id) {
    switch (id == null ? "" : id) {
      case "BYZ": return "ccm-ref-sheet-inspired-byz.jpg"; case "SAS": return "ccm-ref-sheet-inspired-sas.jpg";
      case "CRUSADER": return "Crusader IA.png"; case "TURK": return "Turk IA.png"; case "FATIMID": return "Fatamid IA.png"; case "AYYUBID": return "Ayyubid IA.png";
      case "VIKING": return "VIKING INSPIRED ACTIONS.png"; case "SAXON": return "SAXON INSPIRED ACTIONS.png";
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
    add(tabs, I18n.t("ui.aids.ilaCards"), ilaCards(cur));
    add(tabs, I18n.t("ui.aids.reference"), pages("ccm-ref-sheet-base1.jpg", "ccm-ref-sheet-base2.jpg"));
    add(tabs, I18n.t("ui.aids.terrain"), pages("CCM.Terrain.Chart.v1.0.png", "Chart.Terrain.Gates.v1.0.png"));
    add(tabs, I18n.t("ui.aids.exp1"), pages("Exp1 Foot Unit Reference.png", "Exp1 Mounted Unit Reference.png"));
    if (tabs.getTabCount() == 0) tabs.addTab(I18n.t("ui.aids.tab"), new JLabel(I18n.t("ui.aids.missing"), SwingConstants.CENTER));
    frame.add(tabs);
    JLabel hint = new JLabel("  " + I18n.t("ui.aids.hint"));
    hint.setFont(hint.getFont().deriveFont(11f));
    frame.add(hint, BorderLayout.SOUTH);
    Dimension sc = Toolkit.getDefaultToolkit().getScreenSize();
    frame.setSize(Math.min(1000, sc.width - 80), Math.min(1000, sc.height - 80));
    frame.setLocationRelativeTo(near);
    frame.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
    frame.setVisible(true);
  }

  static final class Page extends JComponent {
    final BufferedImage im; double zoom = 0; // 0 = fit width
    Page(BufferedImage im) {
      this.im = im;
      addMouseWheelListener(e -> {
        if (!(e.isControlDown() || e.isMetaDown())) { Container sp = SwingUtilities.getAncestorOfClass(JScrollPane.class, this); if (sp != null) sp.dispatchEvent(SwingUtilities.convertMouseEvent(this, e, sp)); return; }
        setZoom(cur() * Math.pow(1.12, -e.getPreciseWheelRotation()));
      });
      addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) setZoom(0); } });
      setFocusable(true);
      addKeyListener(new KeyAdapter() {
        @Override public void keyTyped(KeyEvent e) {
          if (e.getKeyChar() == '+' || e.getKeyChar() == '=') setZoom(cur() * 1.2);
          if (e.getKeyChar() == '-') setZoom(cur() / 1.2);
        }
      });
    }
    double fit() { Container v = getParent(); int w = v == null ? 900 : v.getWidth(); return Math.max(0.1, (w - 4) / (double) im.getWidth()); }
    double cur() { return zoom > 0 ? zoom : fit(); }
    void setZoom(double z) { zoom = z <= 0 ? 0 : Math.max(0.2, Math.min(3, z)); revalidate(); repaint(); }
    @Override public Dimension getPreferredSize() { double z = cur(); return new Dimension((int) (im.getWidth() * z), (int) (im.getHeight() * z)); }
    @Override protected void paintComponent(Graphics g0) {
      Graphics2D g = (Graphics2D) g0.create();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      double z = cur();
      g.drawImage(im, 0, 0, (int) (im.getWidth() * z), (int) (im.getHeight() * z), null);
      g.dispose();
    }
  }
}
