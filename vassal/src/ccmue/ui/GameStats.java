// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import ccue.results.MatchScore;
import ccmue.engine.*;
import ccmue.engine.Types.*;
import ccmue.results.GameFigures;
import java.awt.*;
import java.util.*;
import javax.swing.*;

/**
 * The Statistics page of the Player Aids (core standards "Statistics tab in Player Aids", as CCN UE's GameStats): the
 * game in hand, side by side, live while the page is open: the result so far (Victory Banners, objective banners, side
 * turns), the dice (hits against expected, the luck figure of the game-over window and the Match tie-break; the dice
 * thrown and each face against its expected count) and the losses (blocks, units, Leaders, dice per enemy block). Every
 * figure comes from what the game-over window already counts ({@link GameFigures}) and the game's own record of its
 * rolls; nothing new is counted in the engine and no hand is shown. Display only: no rule reads it.
 */
public final class GameStats extends JPanel {
  private final java.util.function.Supplier<Game> game;
  private final JEditorPane pane = new JEditorPane("text/html", "");
  private final javax.swing.Timer timer;
  private Object shownFor; private int shownSize = -1;

  GameStats(java.util.function.Supplier<Game> game) {
    super(new BorderLayout());
    this.game = game;
    pane.setEditable(false); pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
    pane.setFont(new JLabel().getFont());
    JScrollPane sp = new JScrollPane(pane); sp.getVerticalScrollBar().setUnitIncrement(20); sp.setBorder(null);
    add(sp);
    timer = new javax.swing.Timer(2000, e -> refresh());   // looked at again every two seconds while on screen
    addHierarchyListener(e -> { if (isShowing()) { timer.start(); refresh(); } else timer.stop(); });
    refresh();
  }

  void refresh() {
    Game g = game.get();
    if (g == null) { if (shownFor != null || shownSize != -2) pane.setText(page(esc(I18n.t("ui.aids.stats.noGame")))); shownFor = null; shownSize = -2; return; }
    if (g == shownFor && g.historySize() == shownSize) return;
    String h;
    try { h = html(g); } catch (RuntimeException ex) { h = page(esc(I18n.t("ui.aids.stats.failed"))); }
    shownFor = g; shownSize = g.historySize();
    JViewport v = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, pane); int y = v == null ? 0 : v.getViewPosition().y;
    pane.setText(h);
    SwingUtilities.invokeLater(() -> { if (v != null) v.setViewPosition(new Point(0, Math.max(0, Math.min(y, pane.getHeight() - v.getHeight())))); });
  }

  /** The page for a game (static: a harness can draw it without a window). */
  static String html(Game g) {
    MatchScore.Figures f = GameFigures.of(g);
    Side[] sides = { Side.TOP, Side.BOTTOM };
    StringBuilder b = new StringBuilder();
    b.append("<h2>").append(esc(I18n.t("ui.aids.stats.heading", g.scenario.name))).append("</h2>");
    b.append("<p class=sub>").append(esc(I18n.t(g.phase() == Game.Phase.OVER ? "ui.aids.stats.over" : "ui.aids.stats.live", (g.turn() + 1) / 2, g.historySize()))).append("</p>");

    section(b, I18n.t("ui.aids.stats.result"), g);
    row(b, I18n.t("ui.flow.row.banners", g.bannersNeeded()), "" + f.banners[0], "" + f.banners[1], true);
    row(b, I18n.t("ui.flow.row.objective"), "" + f.objective[0], "" + f.objective[1], false);
    row(b, I18n.t("ui.aids.stats.sideTurns"), "" + g.sideTurns(Side.TOP), "" + g.sideTurns(Side.BOTTOM), false);
    b.append("</table>");

    // the dice: every roll for hits, and each face thrown against its expected count (each face once on the die)
    int[] rolls = new int[2], dice = new int[2], thrown = new int[2];
    int[][] faces = new int[2][Face.values().length];
    for (Game.Roll r : g.rolls) {
      int s = r.side == Side.TOP ? 0 : 1;
      thrown[s] += r.faces.size(); for (Face x : r.faces) faces[s][x.ordinal()]++;
      if (r.hits >= 0 && r.hitFaces != null && !r.hitFaces.isEmpty() && !r.faces.isEmpty()) { rolls[s]++; dice[s] += r.faces.size(); }
    }
    section(b, I18n.t("ui.aids.stats.dice"), g);
    row(b, I18n.t("ui.flow.row.luck"), luck(f.hits[0], f.expected[0]), luck(f.hits[1], f.expected[1]), true);
    row(b, I18n.t("ui.aids.stats.hitRolls"), rolls[0] + " · " + dice[0], rolls[1] + " · " + dice[1], false);
    row(b, I18n.t("ui.aids.stats.thrown"), "" + thrown[0], "" + thrown[1], false);
    for (Face x : Face.DIE) {
      String[] v = new String[2];
      for (int i = 0; i < 2; i++) { double exp = thrown[i] / (double) Face.DIE.length; v[i] = faces[i][x.ordinal()] + " / " + String.format(Locale.ROOT, "%.1f", exp) + (exp > 0 ? "  (" + Math.round(100 * faces[i][x.ordinal()] / exp) + "%)" : ""); }
      row(b, "&nbsp;&nbsp;&nbsp;" + esc(I18n.t("ui.aids.stats.face", I18n.t("face." + x.name()))), v[0], v[1], false, true);
    }
    b.append("</table>");

    int[] units = new int[2];
    for (Piece p : g.pieces()) if (p.gone && !p.isLeader()) units[p.side == Side.TOP ? 0 : 1]++;
    section(b, I18n.t("ui.aids.stats.losses"), g);
    row(b, I18n.t("ui.flow.row.blocks"), "" + f.blocksLost[0], "" + f.blocksLost[1], true);
    row(b, I18n.t("ui.aids.stats.units"), "" + units[0], "" + units[1], false);
    row(b, I18n.t("ui.aids.stats.leaders"), "" + f.leaders[0], "" + f.leaders[1], false);
    row(b, I18n.t("ui.aids.stats.dicePerBlock"), per(dice[0], f.blocksLost[1]), per(dice[1], f.blocksLost[0]), false);
    b.append("</table>");
    b.append("<p class=note>").append(esc(I18n.t("ui.aids.stats.note"))).append("</p>");
    return page(b.toString());
  }

  static String page(String body) {
    return "<html><head><style>body{font-family:sans-serif;font-size:12pt;color:#2b2418;background:#fffdf6;margin:10px 16px}"
        + "h2{font-size:16pt;margin:4px 0 2px 0} h3{font-size:13pt;margin:14px 0 4px 0;color:#6b5a37}"
        + "p.sub{color:#6b5a37;margin:0 0 4px 0} p.note{color:#6b5a37;font-size:10pt;font-style:italic;margin:6px 0}"
        + "td{padding:3px 10px 3px 4px;border-bottom:1px solid #e6dcc2} th{padding:3px 10px 3px 4px;border-bottom:2px solid #2b2418;text-align:left}"
        + "td.sub{color:#4a3f2a;font-size:11pt}</style></head><body>" + body + "</body></html>";
  }
  static void section(StringBuilder b, String title, Game g) {
    b.append("<h3>").append(esc(title)).append("</h3><table cellspacing=0 width='100%'><tr><th width='44%'></th><th width='28%'>").append(esc(I18n.side(g, Side.TOP)))
        .append("</th><th width='28%'>").append(esc(I18n.side(g, Side.BOTTOM))).append("</th></tr>");
  }
  static void row(StringBuilder b, String label, String a, String c, boolean bold) { row(b, label, a, c, bold, false); }
  static void row(StringBuilder b, String label, String a, String c, boolean bold, boolean sub) {
    String o = bold ? "<b>" : "", x = bold ? "</b>" : "", cls = sub ? " class=sub" : "";
    b.append("<tr><td").append(cls).append('>').append(o).append(label.contains("&nbsp;") ? label : esc(label)).append(x).append("</td><td").append(cls).append('>')
        .append(o).append(esc(a)).append(x).append("</td><td").append(cls).append('>').append(o).append(esc(c)).append(x).append("</td></tr>");
  }
  static String luck(double hits, double expected) {
    if (expected <= 0) return "–";
    return Math.round(hits) + " / " + String.format(Locale.ROOT, "%.1f", expected) + "  (" + Math.round(100 * hits / expected) + "%)";
  }
  static String per(int dice, int blocks) { return blocks <= 0 ? "–" : String.format(Locale.ROOT, "%.1f", dice / (double) blocks); }
  static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
}
