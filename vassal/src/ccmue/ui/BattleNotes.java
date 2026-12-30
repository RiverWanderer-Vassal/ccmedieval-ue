// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;
import ccue.engine.Side;

import ccmue.engine.*;
import ccmue.engine.Types.*;
import java.awt.*;
import java.util.List;
import javax.swing.*;

/** The scenario's Battle Notes: armies, commanders, cards, who moves first, victory, special rules and the published notes. */
public final class BattleNotes {
  private BattleNotes() {}
  private static JFrame frame; private static Object shownFor;

  public static String html(Game g) { return html(g.scenario, g); }
  /** The notes of a scenario (g may be null: the scenario browser). */
  public static String html(Scenario sc, Game g) {
    Text t = I18n.text();
    StringBuilder sb = new StringBuilder("<html><body style='font-family:serif; margin:10px; background:#f6f0dc'>");
    sb.append("<h2 style='margin:0'>").append(esc(t.scenarioPart(sc, "name"))).append("</h2>");
    if (!sc.date.isEmpty()) sb.append("<i>").append(esc(t.scenarioPart(sc, "date"))).append("</i>");
    sb.append("<br><font size=2>").append(esc(sc.collection)).append(sc.code.isEmpty() ? "" : " · " + esc(sc.code)).append("</font>");
    if (!sc.ready()) {
      sb.append("<p style='color:#a01010'><b>").append(I18n.t("ui.notes.notReady")).append("</b></p><ul>");
      for (String p : sc.problems) sb.append("<li><font size=2>").append(esc(p)).append("</font></li>");
      sb.append("</ul>");
    }
    sb.append("<h3>").append(I18n.t("ui.notes.warCouncil")).append("</h3><table cellpadding=4><tr>");
    for (Side s : new Side[] { Side.TOP, Side.BOTTOM }) {
      sb.append("<td valign=top width=50%><b>").append(I18n.t("ui.notes.army", esc(ScenarioBrowser.army(sc, s)))).append("</b> (")
        .append(I18n.t(s == Side.TOP ? "ui.notes.top" : "ui.notes.bottom")).append(")<br>");
      String cmd = sc.commander.get(s); if (cmd != null && !cmd.isEmpty()) sb.append("• ").append(I18n.t("ui.notes.commander", esc(cmd))).append("<br>");
      sb.append("• ").append(I18n.t("ui.notes.cards", sc.cards.get(s))).append("<br>");
      if (sc.first == s) sb.append("• <b>").append(I18n.t("ui.notes.moveFirst")).append("</b><br>");
      sb.append("</td>");
    }
    sb.append("</tr></table><h3>").append(I18n.t("ui.notes.victory")).append("</h3>").append(I18n.t("ui.notes.banners", sc.banners));
    // commandsandcolors.net's special-rule tags: each at the end of the rule it covers, the rest in the lead-in (core RuleTags)
    List<List<String>> tags = placeTags(sc);
    sb.append("<h3>").append(I18n.t("ui.notes.specialRules")).append(tagsHtml(tags.get(0), 0)).append("</h3>");
    if (sc.specialRules.isEmpty()) sb.append(I18n.t("ui.notes.none"));
    else { sb.append("<ul>"); for (int i = 1; i <= sc.specialRules.size(); i++) sb.append("<li>").append(esc(t.scenarioPart(sc, "rule." + i))).append(tagsHtml(tags.get(i), i)).append("</li>"); sb.append("</ul>"); }
    List<String[]> faqs = Scenarios.faqs(sc);   // its own, or else commandsandcolors.net's
    sb.append(ccue.ui.RuleTags.faqHtml(esc(I18n.t("ui.notes.faq")), faqs, i -> esc(sc.faqs.isEmpty() ? faqs.get(i - 1)[2] : t.scenarioText(sc, "faq." + i, faqs.get(i - 1)[2])), (a, d) -> esc(d.isEmpty() ? a : I18n.t("ui.notes.faqBy", a, d))));
    String notes = Scenarios.notes(sc.code);
    if (!notes.isEmpty()) {
      sb.append("<h3>").append(I18n.t("ui.notes.published")).append("</h3>");   // at the body's size (Mark's first game, 29 Dec 2026: "too small")
      String[] ps = notes.split("\n\\s*\n"); int n = 0;   // each paragraph in this language where translated (scen.<code>.note.N, tools/i18n/scen.py)
      for (String p : ps) { if (p.trim().isEmpty()) continue; n++; sb.append("<p>").append(esc(t.scenarioText(sc, "note." + n, p)).replace("\n", "<br>")).append("</p>"); }
    }
    String url = scenarioUrl(sc);
    if (url != null) sb.append("<p><a href='").append(url).append("'>").append(I18n.t("ui.notes.online")).append("</a></p>");
    return sb.append("</body></html>").toString();
  }
  /** Medieval's tag kinds: core's common ones (a game adds its own after them). */
  static final List<ccue.ui.RuleTags.Kind> KINDS = ccue.ui.RuleTags.COMMON;
  static List<List<String>> placeTags(Scenario sc) { return ccue.ui.RuleTags.place(ccue.ui.RuleTags.tags(sc.ruleTags), sc.specialRules, KINDS); }
  static String tagsHtml(List<String> tags, int rule) {
    StringBuilder sb = new StringBuilder();
    for (String tg : tags) { String k = ccue.ui.RuleTags.nameKey(tg); sb.append(ccue.ui.RuleTags.html(tg, esc(I18n.has(k) ? I18n.t(k) : tg), rule)); }
    return sb.toString();
  }
  /** A tag's hover: its kind's words, else the rule it covers in full. */
  static String tagHover(Scenario sc, String tag, int rule) {
    String k = ccue.ui.RuleTags.tipKey(KINDS, tag);
    String text = k != null && I18n.has(k) ? I18n.t(k, tag.replaceFirst("(?i)^designer:\\s*", "")) : rule > 0 && rule <= sc.specialRules.size() ? I18n.text().scenarioPart(sc, "rule." + rule) : tag;
    return "<html><body style='width:320px'>" + esc(text) + "</body></html>";
  }
  static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
  /** commandsandcolors.net scenario page (by the scenario's code), or null. */
  public static String scenarioUrl(Scenario sc) {
    String[] c = Scenarios.cnet(sc.code);   // its page on commandsandcolors.net (the old link pointed at Ancients' pages)
    return c == null || c[2].isEmpty() ? null : c[2];
  }
  static JEditorPane pane(Scenario sc, Game g) {
    JEditorPane ep = new JEditorPane("text/html", html(sc, g)); ep.setEditable(false); ep.setCaretPosition(0);
    ccue.ui.RuleTags.hover(ep, (tag, rule) -> tagHover(sc, tag, rule));   // the special-rule tags: their rule on hover
    ep.addHyperlinkListener(e -> { if (e.getEventType() == javax.swing.event.HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null) try { Desktop.getDesktop().browse(e.getURL().toURI()); } catch (Exception ignored) { } });
    return ep;
  }

  public static void show(Component near, Game g) {
    if (g == null) return;
    // already open for this battle: bring it forward rather than open another
    if (frame != null && frame.isDisplayable() && shownFor == g.scenario) { frame.setState(java.awt.Frame.NORMAL); frame.setVisible(true); frame.toFront(); return; }
    if (frame != null) frame.dispose();
    shownFor = g.scenario;
    frame = new JFrame(I18n.t("ui.panel.battleNotes"));
    JScrollPane sp = new JScrollPane(pane(g.scenario, g)); sp.getVerticalScrollBar().setUnitIncrement(20);
    frame.add(sp); frame.setSize(640, 760); frame.setLocationRelativeTo(near);
    frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE); frame.setVisible(true);
  }
}
