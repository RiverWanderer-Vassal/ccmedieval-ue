// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.Game;
import ccmue.ui.I18n;
import ccmue.ui.ViewOptions;
import ccue.engine.Side;
import ccue.vassal.ActionComments;
import ccue.vassal.ReportRelay;
import ccue.vassal.TestReport;
import ccue.vassal.TestReportPrompt;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import VASSAL.build.GameModule;

/**
 * Test reports, offered by a prompt (Mark, 6 Dec 2026: "no github account required is the requirement"; "give the player a
 * one stop shop. prompt to report to github when they close a game or the game crashes. Except games that end normally
 * (close) with no actions taken"; "once one player per game reports, stop prompting"; "Wait for the close of the game or
 * the module itself"; core {@link TestReportPrompt}, v0.79.0, the standard for every module; cc-ue-core docs/reporting.md).
 *
 * <ul>
 * <li>When a game with actions taken in it here is closed (File › Close, another game, Vassal quit; modal, Vassal waits),
 *     over or not, never at the moment it ends; after an error in a game in play (in place of the automatic error
 *     report); and at the next start when Vassal died during a game.</li>
 * <li>The prompt: a summary box, an optional email (remembered, never on the tracker), Send or Not now. One issue through
 *     the report relay (module {@code CCMue}): the summary, the players' #comments, the debug details, and a zip of the
 *     game's files (its log and what lies beside it). The issue's text names the sides, never the players.</li>
 * <li>Once per game: once any player has sent it, no one is asked again (a record in the logs folder, then the relay by
 *     the game's key). Preferences turns the reports off; {@code -Dccmue.testReports=off} for the harnesses.</li>
 * </ul>
 */
final class TestReports {
  private TestReports() {}

  static boolean off() { return "off".equalsIgnoreCase(System.getProperty("ccmue.testReports", "")); }

  /** An action was played here (live, not a log being stepped through): the game is one to offer a report of at its close. */
  static void acted(CCMUEModule m) {
    Game g = m.game;
    if (g == null || g.historySize() < 2 || m.replayingLog()) return;
    String key = key(g);
    if (TestReportPrompt.actedIn(key)) return;   // cheap after the first
    TestReportPrompt.acted(HOST, key, title(m, g, key), BugReports.scenario(), AutoLog.current);
  }

  /** The game is closing, its log written: offer its report (OVER when it had ended, CLOSED when not). */
  static void closed(CCMUEModule m, File log) {
    Game g = m.game;
    if (g == null || m.replayingLog()) return;
    if (g.historySize() < 2) { TestReportPrompt.forget(HOST, key(g)); return; }
    closingLog = log;
    try { TestReportPrompt.offer(HOST, g.phase() == Game.Phase.OVER ? TestReportPrompt.Reason.OVER : TestReportPrompt.Reason.CLOSED, null); }
    finally { closingLog = null; }
  }
  private static File closingLog;

  /** An error in a game in play: its report, with the error, in place of the error report; false when there is none to offer. */
  static boolean crashed(Throwable thrown) {
    CCMUEModule m = CCMUEModule.getInstance();
    if (m == null || m.game == null) return false;
    return TestReportPrompt.offer(HOST, TestReportPrompt.Reason.CRASH, thrown);
  }

  private static boolean startedUp;
  /** Once a session, when the module is open: a game Vassal closed under last time is offered now. */
  static void startUp() {
    if (startedUp) return;
    startedUp = true;
    TestReportPrompt.startUp(HOST);
  }

  /** What core's test-report prompt needs from CCM UE. */
  static final TestReportPrompt.Host HOST = new TestReportPrompt.Host() {
    @Override public String relayModule() { return BugReports.RELAY_MODULE; }
    @Override public boolean wanted() {
      CCMUEModule m = CCMUEModule.getInstance();
      return !off() && ViewOptions.on(ViewOptions.Opt.TEST_REPORTS) && m != null && !m.isObserver();
    }
    @Override public TestReportPrompt.Draft draft(TestReportPrompt.Reason why) {
      CCMUEModule m = CCMUEModule.getInstance();
      Game g = m == null ? null : m.game;
      if (g == null || m.replayingLog() || g.historySize() < 2) return null;
      AutoLog.flush();
      return build(m, g, key(g));
    }
    @Override public File logsFolder() { return AutoLog.folder("x").getParentFile(); }
    @Override public java.awt.Window window() { GameModule gm = GameModule.getGameModule(); return gm == null ? null : gm.getPlayerWindow(); }
    @Override public void chat(String line) { GameModule gm = GameModule.getGameModule(); if (gm != null && gm.getGameState().isGameStarted()) gm.warn(line); }
    @Override public String text(String key, Object... args) { return I18n.t(key, args); }
    @Override public String environment() { return BugReports.environment(); }
  };

  /** The game's key: six hex digits from its first action (the START with its options and seed), the same on every
   *  player's computer all game long. */
  static String key(Game g) { return TestReport.key(String.valueOf(g.scenario.code), g.encodedHistory().subList(0, Math.min(1, g.historySize()))); }

  /** "[CCM UE 0.0.27] Test report: Hastings (001) #a1b2c3" (the key at the end: the relay knows the game by it). */
  static String title(CCMUEModule m, Game g, String key) {
    String code = g.scenario.code == null ? "" : g.scenario.code;
    return "[" + BugReports.MODULE + " " + CCMUEModule.VERSION + "] Test report: " + (g.scenario.name == null || g.scenario.name.isEmpty() ? m.scenarioName : g.scenario.name)
        + (code.isEmpty() ? "" : " (" + code + ")") + " #" + key;
  }

  /** The report, gathered on the event thread. */
  static TestReportPrompt.Draft build(CCMUEModule m, Game g, String key) {
    String code = g.scenario.code == null ? "" : g.scenario.code;
    TestReportPrompt.Draft d = new TestReportPrompt.Draft();
    d.key = key; d.title = title(m, g, key);
    d.scenario = g.scenario.name == null || g.scenario.name.isEmpty() ? m.scenarioName : g.scenario.name;
    List<String> comments = ActionComments.fromChat(chatLines());
    StringBuilder sum = new StringBuilder();
    if (g.phase() == Game.Phase.OVER) sum.append(g.winner() == null ? "The game ended." : g.scenario.sideName.get(g.winner()) + " wins the battle.");
    else sum.append("The game was not over.");
    sum.append("\n\nSides: ").append(g.scenario.sideName.get(Side.TOP)).append(" v ").append(g.scenario.sideName.get(Side.BOTTOM));
    sum.append("\nBanners: ").append(g.banners(Side.TOP)).append("-").append(g.banners(Side.BOTTOM)).append(" of ").append(g.scenario.banners);
    sum.append("\nLength: ").append((g.turn() + 1) / 2).append(" turns, ").append(g.historySize()).append(" actions");
    sum.append("\nComments: ").append(comments.size());
    Map<String, String> f = ReportRelay.fields();
    f.put("what-happened", sum.toString());
    f.put("comments", comments.isEmpty() ? "_None._" : String.join("\n", comments));
    f.put("scenario", g.scenario.name + (g.scenario.date == null || g.scenario.date.isEmpty() ? "" : " - " + g.scenario.date) + (code.isEmpty() ? "" : " (" + code + ")"));
    f.put("environment", BugReports.environment());
    f.put("game-state", BugReports.state(null) + "\nOptions: " + new java.util.TreeSet<>(g.options()));
    String debug = BugReports.debugDetails();
    f.put("debug", debug == null ? "" : debug);
    f.replaceAll((k, v) -> v == null ? null : TestReport.scrub(v));
    // the tracker is public: the players' names leave the text (the files keep them, privately)
    String me = m.myName();
    f.replaceAll((k, v) -> v == null ? null : anon(v, me));
    d.fields.putAll(f);
    // the game's files, read now on the event thread (read later, a log being rewritten came out empty: CCN UE)
    File log = AutoLog.current != null ? AutoLog.current : closingLog;
    File folder = log == null ? null : log.getParentFile();
    String base = log == null ? null : log.getName().replaceAll("\\.vlog$", "");
    File[] in = folder == null ? null : folder.listFiles();
    if (in != null) {
      java.util.Arrays.sort(in);
      long total = 0;
      for (File x : in) {
        if (!x.isFile() || !x.getName().startsWith(base) || x.getName().endsWith(" test report.zip") || total + x.length() > TestReport.ZIP_LIMIT) continue;
        try { d.files.put(x.getName(), java.nio.file.Files.readAllBytes(x.toPath())); total += x.length(); } catch (Exception ignored) { }
      }
    }
    d.keepAt = folder != null ? new File(folder, base + " test report.zip") : new File(AutoLog.folder(m.scenarioName), "CCM" + code + "-" + key + " test report.zip");
    return d;
  }

  /** The text with this player's name, and each comment's author, as "a player". */
  static String anon(String text, String me) {
    if (me != null && me.trim().length() >= 2)
      text = text.replaceAll("(?<![\\p{L}\\p{N}])" + java.util.regex.Pattern.quote(me) + "(?![\\p{L}\\p{N}])", "a player");
    return text.replaceAll("(?m)^(- `\\[[^\\]]*\\]` )\\*\\*[^*]+\\*\\*", "$1**a player**");
  }

  /** This session's chat, line by line (VASSAL's chat window). */
  static List<String> chatLines() {
    List<String> out = new ArrayList<>();
    try {
      VASSAL.build.module.Chatter ch = GameModule.getGameModule().getChatter();
      java.lang.reflect.Field fp = VASSAL.build.module.Chatter.class.getDeclaredField("conversationPane");
      fp.setAccessible(true);
      javax.swing.text.JTextComponent pane = (javax.swing.text.JTextComponent) fp.get(ch);
      javax.swing.text.Document d = pane.getDocument();
      for (String s : d.getText(0, d.getLength()).split("\\R")) { s = s.trim(); if (!s.isEmpty()) out.add(s); }
    } catch (Exception | Error ignored) { }
    return out;
  }
}
