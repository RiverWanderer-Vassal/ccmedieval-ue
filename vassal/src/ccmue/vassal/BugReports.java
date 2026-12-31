// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccue.engine.Side;
import ccue.vassal.IssueReporter;
import ccmue.engine.Game;
import ccmue.ui.I18n;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import VASSAL.build.GameModule;
import VASSAL.tools.BrowserSupport;
import VASSAL.tools.ErrorDialog;
import VASSAL.tools.bug.BugHandler;

/**
 * Takes errors raised in this module's own code before VASSAL's bug dialog sees them (VASSAL 3.8
 * {@link ErrorDialog#addBugHandler}), so they come to the module's issue tracker instead of VASSAL's.
 * Errors with no frame from this module in them are left to VASSAL: they are VASSAL's. Faults that
 * turn out to be VASSAL's are forwarded to vassalengine/vassal after triage, with a minimal repro.
 *
 * An error reports itself through the report relay (no GitHub account; Mark, 19 Nov 2026), and the chat names the
 * issue; only if that fails does the player see the dialog, once a session, offering the report by hand. Every error is
 * also written to VASSAL's errorLog.
 */
final class BugReports implements BugHandler {
  /** Classes from this module: any frame from them marks an error as ours. */
  static final String PACKAGE = "ccmue.";
  static final String MODULE = "CCM UE";
  /** This module's label at the report relay (as Fair.SERVICE_MODULE). */
  static final String RELAY_MODULE = "CCMue";
  /**
   * The UE modules' shared public issue tracker (issues only, no code). While it is unavailable errors are left to
   * VASSAL's own bug dialog, as before; once it is reachable they come here, with no rebuild needed.
   */
  static final String REPO = "https://github.com/RiverWanderer-Vassal/vassal-module-issues";
  static final String ISSUES = REPO + "/issues/new";
  /** This module's issue form: it adds the module, bug and needs-triage labels for any reporter. */
  static final String FORM = "ccm-ue.yml";
  static final String FULL_NAME = "Commands & Colors: Medieval UE";
  static final int TRACE_CHARS = 3000;

  private static final Logger LOG = LoggerFactory.getLogger(BugReports.class);
  private static final AtomicBoolean SHOWN = new AtomicBoolean();
  private static boolean installed;
  /** Set once a background check finds the repository public. Until then, accept() declines. */
  private static volatile boolean available;

  /** Registers the handler once (called from the module's addTo). */
  static synchronized void install() {
    if (installed) return;
    ErrorDialog.addBugHandler(new BugReports());
    installed = true;
    Thread t = new Thread(BugReports::checkRepo, MODULE + " issue tracker check");
    t.setDaemon(true);
    t.start();
  }

  /** The repository is usable when its public page answers 200 (a private or missing one answers 404). */
  static void checkRepo() {
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(REPO).openConnection();
      c.setRequestMethod("HEAD");
      c.setConnectTimeout(5000);
      c.setReadTimeout(5000);
      c.setInstanceFollowRedirects(true);
      available = c.getResponseCode() == 200;
      c.disconnect();
    }
    catch (Exception e) {
      available = false;   // offline or blocked: VASSAL's dialog still catches the error
    }
  }

  /** Ours whether or not the tracker's page answered: the report goes through the relay, which needs no GitHub. */
  @Override public boolean accept(Throwable thrown) { return ours(thrown); }

  @Override public void handle(Throwable thrown) { report(thrown, null); }

  /** True when any frame in the cause chain belongs to this module. */
  static boolean ours(Throwable thrown) {
    Map<Throwable, Boolean> seen = new IdentityHashMap<>();
    for (Throwable t = thrown; t != null && seen.put(t, Boolean.TRUE) == null; t = t.getCause())
      for (StackTraceElement e : t.getStackTrace())
        if (e.getClassName().startsWith(PACKAGE)) return true;
    return false;
  }

  /** For errors the module catches itself (e.g. a replay mismatch): logs and offers the same report. */
  /** The errors this session has already reported, by where they happened (each once; at most a few). */
  private static final java.util.Set<String> SENT = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
  static final int MAX_SENT = 3;
  /** An error reports itself through the relay, once for each place it happens and at most three a session (Mark, 19 Nov
   *  2026); the chat names the issue. Only if it cannot be sent does the dialog offer the report, once a session. */
  static void report(Throwable thrown, String context) {
    LOG.error(MODULE + " error" + (context == null ? "" : " (" + context + ")"), thrown);
    if (ccue.vassal.ModuleReplaced.is(thrown)) { replacedNotice(); return; }   // not a bug: the module file changed under VASSAL
    String where = signature(thrown);
    if (Boolean.getBoolean("ccmue.noAutoReport") || "off".equals(System.getProperty("ccmue.testReports")) || SENT.size() >= MAX_SENT || !SENT.add(where)) return;
    SwingUtilities.invokeLater(() -> {
      // in a game in play: the one stop shop, its test report with the error (Mark, 6 Dec 2026), in place of this report
      try { if (TestReports.crashed(thrown)) return; } catch (RuntimeException | LinkageError e) { e.printStackTrace(); }
      IssueReporter.autoSend(HOST, thrown, context, () -> {
        if (SHOWN.compareAndSet(false, true)) show(thrown, context);   // one dialog per session, as VASSAL does
      });
    });
  }
  static void replacedNotice() {
    GameModule gm = GameModule.getGameModule();
    ccue.vassal.ModuleReplaced.notice(gm == null ? null : gm.getPlayerWindow(), I18n.t("ui.bug.title"),
        I18n.t("ui.bug.moduleReplaced"), gm == null ? null : gm::warn);
  }
  /** The error's kind and its first frame in this module: the same fault again is not sent again. */
  static String signature(Throwable thrown) {
    for (Throwable t = thrown; t != null; t = t.getCause() == t ? null : t.getCause())
      for (StackTraceElement e : t.getStackTrace()) if (e.getClassName().startsWith(PACKAGE)) return t.getClass().getName() + "@" + e;
    return thrown.getClass().getName();
  }

  private static void show(Throwable thrown, String context) {
    String[] options = { I18n.t("ui.bug.report"), I18n.t("ui.bug.copy"), I18n.t("ui.bug.close") };
    GameModule gm = GameModule.getGameModule();
    java.awt.Component parent = gm == null ? null : gm.getPlayerWindow();
    int choice = JOptionPane.showOptionDialog(parent,
      I18n.t("ui.bug.message", logPath()), I18n.t("ui.bug.title"),
      JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null, options, options[0]);
    if (choice == 0) IssueReporter.open(HOST, thrown, context);
    else if (choice == 1) Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(IssueReporter.details(HOST, thrown, context)), null);
  }

  /** Help › Report an issue…: the same report, with no error attached (sent through the relay only: core v0.93.0). */
  static void reportManually() { IssueReporter.open(HOST, null, null); }

  /** Feedback from the tutorial and the scenario browser (cc-ue-core v0.41.0 Feedback): through the report relay. */
  static void installFeedback() {
    ccue.vassal.Feedback.install(new ccue.vassal.Feedback.Host() {
      @Override public String relayModule() { return RELAY_MODULE; }
      @Override public String shortName() { return MODULE; }
      @Override public String fullName() { return FULL_NAME; }
      @Override public String version() { return CCMUEModule.VERSION; }
      @Override public String environment() { return BugReports.environment(); }
      @Override public String text(String key, Object... args) { return I18n.t(key, args); }
    });
  }

  /** This module, as the shared reporter sees it. */
  static final IssueReporter.Host HOST = new IssueReporter.Host() {
    public String shortName() { return MODULE; }
    public String fullName() { return FULL_NAME; }
    public String version() { return CCMUEModule.VERSION; }
    public String form() { return FORM; }
    public String environment() { return BugReports.environment(); }
    public String scenario() { return BugReports.scenario(); }
    public String gameState(String context) { return state(context); }
    public java.io.File gameLog() { AutoLog.flush(); return AutoLog.current != null && AutoLog.current.isFile() ? AutoLog.current : null; }
    public java.io.File reportsFolder() { return new java.io.File(AutoLog.folder("Reports").getParentFile(), "Reports"); }
    public boolean gameOpen() { CCMUEModule m = CCMUEModule.getInstance(); return m != null && m.game != null; }
    public String text(String key, Object... args) { return I18n.t(key, args); }
    public java.awt.Window window() { GameModule gm = GameModule.getGameModule(); return gm == null ? null : gm.getPlayerWindow(); }
    public String debugDetails() { return BugReports.debugDetails(); }
    public String relayModule() { return RELAY_MODULE; }   // reports need no GitHub account (Mark, 17 Nov 2026)
  };
  /** This game's debug details (Help › Copy debug details, More… › Copy debug details, and every problem report). */
  static String debugDetails() {
    CCMUEModule m = CCMUEModule.getInstance(); Game g = m == null ? null : m.game;
    if (g == null) return null;
    StringBuilder sb = new StringBuilder("Debug details\n").append(HOST.environment()).append("\n\n");
    sb.append("Scenario: ").append(g.scenario.code).append(' ').append(g.scenario.name).append(g.scenario.date.isEmpty() ? "" : " - " + g.scenario.date).append('\n');
    sb.append("Options: ").append(new java.util.TreeSet<>(g.options())).append("; scenario ").append(g.scenario.options).append('\n');
    sb.append("Turn ").append(g.turn()).append(", ").append(g.active()).append(", phase ").append(g.phase())
      .append("; banners ").append(g.banners(Side.TOP)).append('-').append(g.banners(Side.BOTTOM)).append(" of ").append(g.scenario.banners)
      .append("; tokens ").append(g.tokens(Side.TOP)).append('-').append(g.tokens(Side.BOTTOM)).append('\n');
    ccmue.engine.Decision d = g.decision();
    if (d != null) sb.append("Decision: ").append(d.kind).append(" for ").append(d.side).append(d.msg != null ? " (" + d.msg.key + ")" : "")
      .append(d.options.isEmpty() ? "" : "\n  options: " + d.options).append(d.pieces.isEmpty() ? "" : "\n  pieces: " + d.pieces)
      .append(d.hexes.isEmpty() ? "" : "\n  hexes: " + d.hexes).append('\n');
    java.util.List<String> log = g.log();
    java.util.List<String> last = log.subList(Math.max(0, log.size() - 25), log.size());
    sb.append("\nLast ").append(last.size()).append(" log lines:\n");
    for (String l : last) sb.append("  ").append(l.replaceAll("<[^>]+>", "")).append('\n');
    java.util.List<String> acts = g.encodedHistory();
    sb.append("\nActions (").append(acts.size()).append(", for replay):\n");
    for (String x : acts) sb.append(x).append('\n');
    return sb.toString();
  }

  static void copyDebug() {
    String d = debugDetails();
    if (d == null) return;
    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(d), null);
    GameModule gm = GameModule.getGameModule();
    if (gm != null) gm.warn(I18n.t("ui.report.copiedDebug"));
  }

  static String environment() {
    return "Module " + MODULE + " " + CCMUEModule.VERSION
      + "\nVASSAL " + VASSAL.Info.getVersion()
      + "\nJava " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")"
      + "\nOS " + System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch")
      + "\nMax heap " + (Runtime.getRuntime().maxMemory() / 1048576) + " MB"
      + "\n" + ccue.ui.GraphicsCards.line()
      + "\n" + ccmue.ui.Magnifier.debugLine();   // the hover cards, for reports (core v0.206.0, hover.inWindow)
  }

  static String scenario() {
    CCMUEModule m = CCMUEModule.getInstance();
    if (m == null || m.game == null) return "(no game open)";
    String code = m.game.scenario == null ? "" : m.game.scenario.code;
    return (m.scenarioName == null ? "" : m.scenarioName) + (code == null || code.isEmpty() ? "" : " (" + code + ")");
  }

  static String state(String context) {
    CCMUEModule m = CCMUEModule.getInstance();
    Game g = m == null ? null : m.game;
    return "Actions: " + (g == null ? 0 : g.historySize())
      + (context == null ? "" : "\nWhile: " + context)
      + "\nGame log: " + logPath();
  }

  static String logPath() { return AutoLog.current == null ? "-" : AutoLog.current.getAbsolutePath(); }

  static String trace(Throwable thrown, int max) {
    StringWriter w = new StringWriter();
    thrown.printStackTrace(new PrintWriter(w));
    String s = w.toString();
    return s.length() <= max ? s : s.substring(0, max) + "\n…";
  }

  private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20"); }

  private BugReports() { }
}
