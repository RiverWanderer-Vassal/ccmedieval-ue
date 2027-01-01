// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccue.vassal.ServerPlay;
import ccmue.engine.Game;
import ccmue.ui.Edition;
import ccmue.ui.I18n;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import javax.swing.*;
import VASSAL.build.GameModule;

/**
 * The Start Screen and the slim About (core FrontDoor and StartStrings; core standards "The Start Screen and About", as
 * CCN and CCA UE): the box picture, What's new, the verbs (Back to the game while one is in progress; New game, Join,
 * Open), About… and Quit, and "Start at the scenario browser next time". The scenario browser has a "‹ Start Screen"
 * button at its top left; Tools › Start Screen opens it too.
 */
final class StartScreen {
  private StartScreen() { }

  /** The Start Screen's words: this module's, else core's English. */
  static String st(String key, Object... args) { return ccue.ui.StartStrings.t((k, x) -> I18n.has(k) ? I18n.t(k, x) : null, key, args); }

  static BufferedImage picture;
  /** The box cover (images/box-cover.jpg), or null. */
  static BufferedImage picture() {
    if (picture != null) return picture;
    try (InputStream in = ccmue.ui.Art.stream("box-cover.jpg")) { if (in != null) picture = javax.imageio.ImageIO.read(in); }
    catch (IOException | RuntimeException e) { picture = null; }
    return picture;
  }
  /** The picture at a size that leaves room in the module's window for the toolbar, the verbs, the footer and the chat. */
  static BufferedImage fitted(BufferedImage im, int window) {
    if (im == null) return null;
    int h = window > 600 ? Math.min(im.getHeight(), window - 380) : im.getHeight();
    if (h >= im.getHeight()) return im;
    int w = (int) Math.round(im.getWidth() * (double) h / im.getHeight());
    BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    java.awt.Graphics2D g = r.createGraphics();
    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.drawImage(im, 0, 0, w, h, null); g.dispose();
    return r;
  }
  /** The module's change log (CHANGELOG.txt in the module), or null. */
  static String changelog() {
    try (InputStream in = GameModule.getGameModule().getDataArchive().getInputStream("CHANGELOG.txt")) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    catch (IOException | RuntimeException e) { return null; }
  }
  static final String NAME = "Commands & Colors: Medieval";

  /** "Start at the scenario browser next time" (the Start Screen's tick box; Preferences has it too). */
  static VASSAL.configure.BooleanConfigurer startAtBrowserPref;
  static void installPrefs(GameModule gm, String tab) {
    startAtBrowserPref = new VASSAL.configure.BooleanConfigurer("ccmue.START_AT_BROWSER", st("start.startAtBrowser"), Boolean.FALSE);
    gm.getPrefs().addOption(tab, startAtBrowserPref);
  }
  static boolean startAtBrowser() { return startAtBrowserPref != null && Boolean.TRUE.equals(startAtBrowserPref.getValue()); }

  static ccue.ui.FrontDoor.Spec spec(CCMUEModule m) {
    GameModule gm = GameModule.getGameModule();
    boolean busy = m.game != null && m.game.phase() != Game.Phase.OVER;
    ccue.ui.FrontDoor.Spec s = new ccue.ui.FrontDoor.Spec();
    s.t = I18n::t; s.title = st("start.title");
    s.picture = fitted(picture(), GameModule.getGameModule().getPlayerWindow().getHeight()); s.name = NAME;
    s.versionLine = Edition.GUEST ? I18n.t("ui.guest.title", CCMUEModule.VERSION) : I18n.t("ui.browser.version", CCMUEModule.VERSION).replaceAll("<[^>]+>", "");
    s.privacy = false;   // on About
    s.whatsNewLabel = I18n.t("ui.front.whatsNew", CCMUEModule.VERSION); s.whatsNew = ccue.ui.FrontDoor.whatsNewAll(changelog(), CCMUEModule.VERSION);
    m.checkForUpdate();
    if (m.newerRelease != null) { s.updateText = st("start.updateLine", m.newerRelease.version); s.updateLink = st("start.updateLink"); s.onUpdate = m::showUpdate; }
    s.busy = busy; s.busyTip = I18n.t("ui.front.startBusy");
    if (busy) s.verbs.add(ccue.ui.FrontDoor.Action.staying(st("start.backToGame"), st("start.backToGameTip"), () -> m.show("game")).always());
    if (!Edition.GUEST) s.verbs.add(ccue.ui.FrontDoor.Action.staying(st("start.browse"), st("start.browseTip"), m::newGame));   // the Guest joins and opens games, never sets one up
    if (!Edition.GUEST && !busy && FirstBattle.offered()) s.verbs.add(ccue.ui.FrontDoor.Action.staying(FirstBattle.label(), I18n.t("ui.first.buttonTip"), () -> FirstBattle.show(m)));   // Start here (core StartHere)
    s.verbs.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.front.join"), I18n.t("ui.front.joinTip"), m::playOnline));
    {   // Turn-based games (as CCN UE): "Your move: N turn-based games" while any wait for this player
      java.util.List<String> w = ServerPlay.waiting; final int nw = w == null ? 0 : w.size(); shownWaiting = nw;
      String label = nw == 0 ? I18n.t("ui.server.menu") : I18n.t(nw == 1 ? "ui.server.waiting1" : "ui.server.waiting", nw);
      String tip = nw == 0 ? I18n.t("ui.server.menuTip") : "<html>" + I18n.t("ui.server.waitingTip") + "<br>" + ServerPlay.waitingList() + "</html>";
      ccue.ui.FrontDoor.Action a = ccue.ui.FrontDoor.Action.staying(label, tip, () -> { if (nw > 0) m.server.chooseWaiting(m.holder); else m.server.choose(gm.getPlayerWindow()); });
      s.verbs.add(nw > 0 ? a.always() : a);
    }
    s.verbs.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.front.open"), I18n.t("ui.front.openTip"), () -> gm.getGameState().loadGame()));
    if (!Edition.GUEST) s.verbs.add(ccue.ui.FrontDoor.Action.staying(st("start.report"), st("start.reportTip"), () -> m.showReportDialog(null)).always());
    s.defaultVerb = 0;
    if (!Edition.GUEST) s.buttons.add(ccue.ui.QuickSetup.aboutButton(I18n::t, m::openQuickSetup));
    s.buttons.add(ccue.ui.FrontDoor.Action.staying(st("start.about"), st("start.aboutTip"), () -> showAbout(m)));
    if (!busy) s.buttons.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.front.quit"), I18n.t("ui.front.quitTip"), () -> {
      JFrame w = gm.getPlayerWindow(); w.dispatchEvent(new java.awt.event.WindowEvent(w, java.awt.event.WindowEvent.WINDOW_CLOSING)); }));
    s.intro = true;
    if (startAtBrowserPref != null && !Edition.GUEST) {
      s.dontShowLabel = st("start.startAtBrowser");
      s.dontShow = startAtBrowser();
      s.onDontShow = v -> startAtBrowserPref.setValue(v);
    }
    s.footerRight = ccue.vassal.ModuleAbout.vassalBadge(new java.awt.Color(0x9aa4c0));
    return s;
  }

  static JPanel card;
  /** The Start Screen in the module's own window; Enter presses the default verb. */
  /** The count the Start Screen's turn-based button showed when it was drawn. */
  static int shownWaiting;
  static boolean showing() { return card != null && card.isShowing(); }
  static void show(CCMUEModule m) {
    m.checkServerGames();
    if (card != null) m.holder.remove(card);
    card = ccue.ui.FrontDoor.card(spec(m), null);
    m.holder.add(card, "front");
    m.show("front");
    m.maximiseOnce();
    if (!Edition.GUEST && CCMUEModule.quickSetup != null && CCMUEModule.quickSetup.showAtStart(m.newInstall)) {   // a new install: one window at a time (core FirstRun, v0.167.0)
      boolean fresh = m.newInstall; m.newInstall = false;
      new ccue.ui.FirstRun()
          .step("setup", next -> { JDialog d = m.openQuickSetup(); if (d == null) next.run(); else d.addWindowListener(ccue.ui.FirstRun.closed(next)); })
          .step("startHere", next -> { if (fresh && FirstBattle.offered() && showing()) { JDialog d = FirstBattle.show(m); if (d == null) next.run(); else d.addWindowListener(ccue.ui.FirstRun.closed(next)); } else next.run(); })
          .run();
    }
    if (!Edition.GUEST && FirstBattle.offered()) ccue.ui.StartHere.goldFrame(card, FirstBattle.label());   // framed in gold (core StartHere)
    JButton def = ccue.ui.FrontDoor.defaultButton(card);
    if (def != null) SwingUtilities.invokeLater(() -> { JRootPane r = SwingUtilities.getRootPane(def); if (r != null) r.setDefaultButton(def); def.requestFocusInWindow(); });
  }
  /** The scenario browser's way back (its top left). */
  static JComponent backButton(CCMUEModule m) { return ccue.ui.FrontDoor.backButton(st("start.back"), st("start.backTip"), () -> show(m)); }

  /** Help › About (the macOS application menu's About): the picture, the version, Credits, Licence, Privacy, Close. */
  static void showAbout(CCMUEModule m) {
    if (ccue.ui.OneWindow.front("ccm.about")) return;
    ccue.ui.FrontDoor.AboutSpec a = new ccue.ui.FrontDoor.AboutSpec();
    a.t = I18n::t;
    a.title = Edition.GUEST ? I18n.t("ui.guest.aboutTitle") : I18n.t("ui.about.menu", "Commands & Colors: Medieval - Ultimate Edition for Vassal");
    a.name = NAME; a.picture = picture();
    a.versionLine = Edition.GUEST ? I18n.t("ui.guest.title", CCMUEModule.VERSION) : I18n.t("ui.browser.version", CCMUEModule.VERSION).replaceAll("<[^>]+>", "");
    // what the module is, then GMT's notice, once each, all readable under the picture (Mark, 12 Dec 2026)
    a.line = I18n.t("about.line") + "<br><br>" + CCMUEModule.gmtNoticeHtml();
    a.buttons.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.module.menuCredits"), null, () -> credits(m)));
    // Credits · Find a copy · Licence · Privacy (core standards "The Start Screen and About"; Find a copy left Help's top level, 30 Dec 2026)
    if (!Edition.GUEST) a.buttons.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.find.menu"), null, () -> ccmue.ui.GmtBoxes.show(GameModule.getGameModule().getPlayerWindow())));
    a.buttons.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.module.menuLicence"), null, () -> text(m, "LICENSE.txt", I18n.t("ui.module.menuLicence"))));
    a.buttons.add(ccue.ui.FrontDoor.Action.staying(I18n.t("ui.privacy.menu"), null, () -> ccue.ui.PrivacyNotice.show(GameModule.getGameModule().getPlayerWindow(), I18n::t)));
    a.closeLabel = I18n.t("ui.module.close");
    {   // Play in your language (core v0.148.0 LanguageRow): each language by its own name; a click says how to switch
      javax.swing.JPanel foot = new javax.swing.JPanel(new java.awt.BorderLayout(0, 4)); foot.setOpaque(false);
      javax.swing.JComponent langs = ccue.ui.LanguageRow.row(I18n.t("ui.alpha.langs"), ccue.ui.LanguageRow.LANGS,
          l -> ccmue.engine.Text.of(l).t("ui.alpha.langHow", ccue.setup.Settings.where()), null, new java.awt.Color(0x9aa4c0), new java.awt.Color(0xe8c870));
      langs.setOpaque(false);
      foot.add(langs, java.awt.BorderLayout.CENTER);
      foot.add(ccue.vassal.ModuleAbout.vassalBadge(new java.awt.Color(0x9aa4c0)), java.awt.BorderLayout.EAST);
      a.footerRight = foot;
    }
    JDialog d = ccue.ui.FrontDoor.about(GameModule.getGameModule().getPlayerWindow(), a);
    ccmue.ui.AboutLinks.apply(d);   // the policy's name clickable
    ccue.ui.OneWindow.track("ccm.about", d);
  }
  /**
   * The credits on the About page's colours, rolling up when taller than the window (core standards "Credits", core
   * ScrollingCredits): the module's CREDITS.txt (first line the heading, each "- " point a paragraph), then the
   * Community scenarios' designers.
   */
  static void credits(CCMUEModule m) {
    String t;
    try (InputStream in = GameModule.getGameModule().getDataArchive().getInputStream("CREDITS.txt")) { t = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    catch (IOException | RuntimeException e) { t = ""; }
    StringBuilder b = new StringBuilder("<h1>Commands &amp; Colors: Medieval</h1><p class='sub'>Ultimate Edition for Vassal</p>");
    StringBuilder para = null;
    String[] lines = t.split("\r?\n");
    for (int i = 1; i < lines.length; i++) {   // the first line is the file's own title
      String l = lines[i];
      if (l.startsWith("- ")) { if (para != null) b.append("<p class='names'>").append(para).append("</p>"); para = new StringBuilder(esc(l.substring(2).trim())); }
      else if (!l.trim().isEmpty() && para != null) para.append(' ').append(esc(l.trim()));
    }
    if (para != null) b.append("<p class='names'>").append(para).append("</p>");
    java.util.Set<String> designers = new java.util.TreeSet<>();
    for (String txt : ccmue.ui.Scenarios.all().values()) { try { ccmue.engine.Scenario sc = ccmue.engine.Scenario.parse(txt); if (!sc.official && sc.designer != null && !sc.designer.isEmpty()) designers.add(sc.designer); } catch (RuntimeException e) { } }
    if (!designers.isEmpty()) b.append("<h2>").append(esc(I18n.t("ui.about.creditsCommunity"))).append("</h2><p class='names'>").append(esc(String.join(" \u00b7 ", designers))).append("</p>");
    b.append("<p class='note'><br>Unofficial: not a GMT product, and not endorsed by GMT Games or Richard Borg.</p>");
    ccue.ui.ScrollingCredits.show(GameModule.getGameModule().getPlayerWindow(), I18n.t("ui.module.menuCredits"), b.toString(), I18n.t("ui.module.close"));
  }
  static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
  /** A text file of the module (credits, licence) in a scrolling window. */
  static void text(CCMUEModule m, String file, String title) {
    String t;
    try (InputStream in = GameModule.getGameModule().getDataArchive().getInputStream(file)) { t = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    catch (IOException | RuntimeException e) { t = file; }
    JTextArea ta = new JTextArea(t, 22, 90); ta.setEditable(false); ta.setLineWrap(true); ta.setWrapStyleWord(true); ta.setCaretPosition(0);
    JOptionPane.showMessageDialog(GameModule.getGameModule().getPlayerWindow(), new JScrollPane(ta), title, JOptionPane.PLAIN_MESSAGE);
  }
}
