// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import VASSAL.build.GameModule;
import VASSAL.build.module.BasicLogger;
import ccmue.ui.I18n;
import ccmue.ui.ViewOptions;
import ccue.vassal.ChatLog;
import ccue.vassal.LogNames;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

/**
 * Every game is logged without asking: Documents/C&amp;C Ultimate Edition for Vassal/Medieval/&lt;scenario&gt;/&lt;game&gt;/&lt;game&gt;.vlog, a standard VASSAL log file
 * (open it with File › Load Saved Game to step through it). The file is rewritten after each action, so it is
 * always complete, even if VASSAL is closed without ending the log. On by default (Preferences › CCM Ultimate Edition).
 *
 * VASSAL's logger has no API to start a log on a given file without a file chooser, so this sets the logger's own
 * fields as its "Begin logfile" does (VASSAL 3.8 BasicLogger.beginOutput), with the file chosen here.
 */
final class AutoLog {
  private AutoLog() {}
  static File current;
  /** The game as the log began, encoded: VASSAL's write() appends the moves to its starting state each time it runs, so
   *  a fresh copy is put back before every save (otherwise the moves would be written again and again). */
  private static String startState;
  private static int retries;

  static boolean on() { return ViewOptions.on(ViewOptions.Opt.AUTO_LOG); }

  /** No "Start new logfile?" question at the start of a session while automatic logging is on. */
  static void quietPrompts() {
    try {
      if (on()) { GameModule.getGameModule().getPrefs().setValue("PromptNewLogAtStart", Boolean.FALSE); GameModule.getGameModule().getPrefs().setValue("PromptNewLogEnd", Boolean.FALSE); }
    } catch (RuntimeException ignored) { }
  }

  /** The game's folder name inside Documents/C&amp;C Ultimate Edition for Vassal (core LogFolders), and the folder it had before. */
  static final String GAME = "Medieval", OLD = "CCMUE Logs";
  /**
   * The logs folder (core standards "Where games are kept"; Mark, 24 Nov 2026): Documents/C&amp;C Ultimate Edition for
   * Vassal/Medieval. The first call in a session moves the old Documents/CCMUE Logs in (core LogFolders: never overwrites,
   * never deletes).
   */
  public static File base() { return ccue.vassal.LogFolders.forGame(GAME, OLD); }
  /** The logs folder for a scenario: &lt;logs folder&gt;/&lt;scenario name&gt;. */
  static File folder(String scenario) {
    String safe = scenario == null ? "Unknown" : scenario.replace("\u2014", "-").replace("\u2013", "-").replaceAll("[\\\\/:*?\"<>|]", "-").trim();
    if (safe.length() > 80) safe = safe.substring(0, 80).trim();
    return new File(base(), safe);
  }
  private static boolean movedTold;
  /** Once a session, after the old folder was moved: say where the games went (and what stayed behind). */
  static void tellMoved(GameModule gm) {
    if (movedTold) return; movedTold = true;
    ccue.vassal.LogFolders.Moved m = ccue.vassal.LogFolders.moved(GAME);
    if (m == null || gm == null) return;
    if (m.any()) gm.warn(I18n.t("ui.log.moved", m.from.getPath(), m.to.getPath()));
    if (!m.left.isEmpty()) gm.warn(I18n.t("ui.log.movedLeft", m.left.size(), m.from.getPath()));
  }
  /** The game's {scenario code, player 1 (TOP), player 2 (BOTTOM), game key} for its log name (set by the module), or null. */
  static java.util.function.Supplier<String[]> names = () -> null;
  /**
   * The log file for this game (core's {@link LogNames}, cc-ue-core v0.10.0): a folder per game,
   * "CCM&lt;code&gt;-&lt;player 1&gt;Vs&lt;player 2&gt;-&lt;key&gt;/", the log and its companions inside, a later session as -2, -3. The key
   * (6 hex digits of the game's first action) is the same on every player's computer. Logs made before then
   * ("Game NNN.vlog") keep their names.
   */
  static File nextFile(File dir) {
    String[] nm = null; try { nm = names.get(); } catch (RuntimeException ignored) { }
    if (nm == null || nm.length < 4 || nm[3] == null || nm[3].isEmpty()) return new File(dir, String.format("Game %03d.vlog", LogNames.next(dir)));
    // a tournament game: the tournament's own name for it, as its forum asks ("MT08-R1-G1-Gileforn-v-gonzo"), with the key
    String name = nm.length > 4 && nm[4] != null ? nm[4] + "-" + nm[3] : LogNames.name("CCM", nm[0], nm[1], nm[2], nm[3]);
    File game = new File(dir, name);
    if (!game.isDirectory() && !game.mkdirs()) return LogNames.session(dir, name);
    return LogNames.session(game, name);
  }

  /** Start logging this game (a new game, or a saved game opened to continue it). Not while a log is being replayed. */
  static void begin(String scenario) {
    if (Boolean.getBoolean("ccmue.debugLog")) System.err.println("AUTOLOG begin on=" + on() + " scen=" + scenario);
    if (!on()) return;
    GameModule gm = GameModule.getGameModule(); if (gm == null) return;
    BasicLogger bl = gm.getBasicLogger();
    if (Boolean.getBoolean("ccmue.debugLog")) System.err.println("AUTOLOG logger=" + bl + " logging=" + (bl != null && bl.isLogging()) + " replaying=" + (bl != null && bl.isReplaying()));
    if (bl == null || bl.isLogging() || bl.isReplaying()) return;
    try {
      File dir = folder(scenario);
      if (!dir.isDirectory() && !dir.mkdirs()) return;
      File f = nextFile(dir);
      VASSAL.command.Command start = gm.getGameState().isGameStarted() ? gm.getGameState().getRestoreCommand() : null;
      if (start == null) {   // a saved game still loading: try again when it has finished
        if (retries++ < 20) { javax.swing.Timer t = new javax.swing.Timer(500, e -> begin(scenario)); t.setRepeats(false); t.start(); }
        return;
      }
      retries = 0;
      set(bl, "outputFile", f);
      ((List<?>) get(bl, "logOutput")).clear();
      set(bl, "nextUndo", -1);
      startState = gm.encode(start);
      set(bl, "beginningState", start);
      set(bl, "dontUndoPast", 0);
      action(bl, "undoAction", false);
      action(bl, "endLogAction", false);   // the log ends and is saved by itself; no "save the log?" question on closing
      action(bl, "newLogAction", false);
      gm.setGameFile(f.getName(), GameModule.GameFileMode.LOGGING_GAME);
      Object prompt = gm.getPrefs().getValue("promptLogComment");
      try { gm.getPrefs().setValue("promptLogComment", Boolean.FALSE); } catch (RuntimeException ignored) { }
      set(bl, "metadata", new VASSAL.build.module.metadata.SaveMetaData());
      try { if (prompt != null) gm.getPrefs().setValue("promptLogComment", prompt); } catch (RuntimeException ignored) { }
      current = f;
      ccue.vassal.GameFiles.newGame();   // the computer's reasons and the undos noted are this game's
      ChatLog.saveTo(LogNames.beside(f, " chat.txt").toPath());   // the chat, indexed, saved beside the log as it goes
      CCMUEModule m = CCMUEModule.getInstance(); if (m != null) m.timelineBegin(f);
      tellMoved(gm);
      gm.warn(I18n.t("ui.module.autoLog", f.getPath()));
      bl.write();
    } catch (Exception | LinkageError e) {
      current = null;
      if (Boolean.getBoolean("ccmue.debugLog")) e.printStackTrace();
      gm.warn(I18n.t("ui.module.autoLogFailed", String.valueOf(e.getMessage())));
    }
  }

  /**
   * Save the log after an action, so it is complete whenever the game is closed: compressed and written in the
   * background by core's LogSaver (as CCA and CCN). VASSAL's own write, made here after every action until now, also
   * started a new Java process each time to tell its Module Manager (Mark's iMac, 3 Dec 2026: one every 1 to 3 seconds);
   * the background write does not (core v0.73.1). The Module Manager is told when the log is written at once
   * ({@link #flush()}: a report, the game closing or restarting).
   */
  static void flushSoon() { flush(true); }
  /** Save the log now (a report, the game closing or restarting). */
  static void flush() { flush(false); }
  static void flush(boolean background) {
    if (background && !javax.swing.SwingUtilities.isEventDispatchThread()) { javax.swing.SwingUtilities.invokeLater(() -> flush(true)); return; }
    GameModule gm = GameModule.getGameModule(); if (gm == null || current == null) return;
    BasicLogger bl = gm.getBasicLogger();
    try {
      if (bl == null || !current.equals(get(bl, "outputFile"))) { current = null; ChatLog.saveTo(null); return; }   // the game was closed or another log begun
      if (startState != null) { VASSAL.command.Command b = gm.decode(startState); b.append(CCMUEModule.timesAll()); set(bl, "beginningState", b); }   // with the game's times as they are now (core GameTimes)
      CCMUEModule m = CCMUEModule.getInstance(); ccmue.engine.Game g = m == null ? null : m.game();
      // (hidden hands: the finished file waits for the published cards, recorded once both seats agree; as CCN)
      boolean over = g != null && g.phase() == ccmue.engine.Game.Phase.OVER && (!g.hiddenHands() || g.hiddenPublished());
      if (over) { ccue.vassal.LogSaver.writeNow(bl); scrub(current); return; }   // a finished game: written at once, then its passwords out
      if (background) ccue.vassal.LogSaver.write(bl, null, null); else ccue.vassal.LogSaver.writeNow(bl);
    } catch (Exception e) { /* try again after the next action */ }
  }

  /**
   * A finished game's log without the players' Vassal passwords (core RosterScrub, fair-play.md rule 11; from CCN, Mark
   * 19 Nov 2026): each becomes the lower-case side it took ("york", "lancaster"). Players share these files, and a
   * finished game never needs its passwords (a replay does not look at seats). Every save of the log after the game is
   * over is scrubbed; a game still in progress (an email game) keeps them.
   */
  static void scrub(File f) {
    if (f == null || !f.isFile()) return;
    try { if (ccue.vassal.RosterScrub.scrubFile(f)) LOG.info("CCMue: players' passwords replaced by their sides in " + f.getName()); }
    catch (Exception e) { LOG.warn("CCMue: the players' passwords could not be taken out of " + f.getName(), e); }
  }
  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AutoLog.class);

  private static Field field(String n) throws NoSuchFieldException {   // through core's one door to Vassal's internals (v0.91.0)
    Field f = ccue.vassal.VassalHooks.field("VASSAL.build.module.BasicLogger", n);
    if (f == null) throw new NoSuchFieldException(n);
    return f;
  }
  private static void set(BasicLogger bl, String n, Object v) throws Exception { field(n).set(bl, v); }
  private static Object get(BasicLogger bl, String n) throws Exception { return field(n).get(bl); }
  private static void action(BasicLogger bl, String n, boolean on) throws Exception { Object a = get(bl, n); if (a instanceof javax.swing.Action) ((javax.swing.Action) a).setEnabled(on); }
}
