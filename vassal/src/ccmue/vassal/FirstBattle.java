package ccmue.vassal;

import ccmue.engine.Decision;
import ccmue.engine.Game;
import ccmue.engine.Scenario;
import ccue.engine.Side;
import ccmue.ui.I18n;
import ccue.ui.StartHere;
import VASSAL.build.GameModule;
import VASSAL.configure.BooleanConfigurer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.SwingUtilities;

/** Start here (core v0.146.0 StartHere, from CCN UE's First battle path): three steps to a first battle against the
 *  computer. Medieval has no lessons yet, so step 1 opens GMT's Living Rules and step 2 the Player Aids (each ticked once
 *  opened); step 3 is a small battle from the base game, a side at random against Varrobot, with a hint for each step of
 *  the player's turn in a small window over the log's corner. Start here goes once a battle against the computer is
 *  finished, or when the player says not to show it again. */
final class FirstBattle {
  private FirstBattle() {}

  /** The starter battles: base game, small (18 to 27 units), and even on commandsandcolors.net's results (Decimum Phase 2
   *  57% to 43%, Decimum Final Phase 44% to 56%, Melebasa 48% to 52%), smallest first. Callinicum Phase 2 (85% to 15%),
   *  Decimum Phase 1 (17% to 83%) and Petra (83% to 17%) were one-sided for a first battle with a random side. */
  static final List<String> STARTERS = Arrays.asList("011", "012", "005");

  static BooleanConfigurer hintsPref, neverPref, donePref, rulesPref, aidsPref;
  static void register(GameModule gm) {
    hintsPref = pref(gm, "ccmue.FIRST_HINTS", true); neverPref = pref(gm, "ccmue.FIRST_NEVER", false);
    donePref = pref(gm, "ccmue.FIRST_DONE", false); rulesPref = pref(gm, "ccmue.FIRST_RULES", false); aidsPref = pref(gm, "ccmue.FIRST_AIDS", false);
  }
  static BooleanConfigurer pref(GameModule gm, String key, boolean def) {
    BooleanConfigurer c = new BooleanConfigurer(key, null, def); gm.getPrefs().addOption(null, c); return c;
  }
  static boolean on(BooleanConfigurer c) { return !asNew && c != null && Boolean.TRUE.equals(c.getValue()); }
  static void set(BooleanConfigurer c, boolean v) { if (asNew) { if (c == neverPref && v) asNew = false; return; } if (c != null) { c.setValue(v); CCMUEModule.savePrefs(); } }
  /** Tools › Start here as a new player (core ModuleMenus.Tools.startHereAsNew, v0.225.0): until the module closes the
   *  player counts as new (nothing ticked, Start here offered, the board game not known) and nothing is saved. */
  static boolean asNew;
  static void preview(CCMUEModule m) {
    asNew = true;
    StartScreen.show(m);
    SwingUtilities.invokeLater(() -> { if (StartScreen.showing()) show(m); });
  }

  /** The Start Screen shows Start here (framed in gold) until a battle against the computer is done or it is turned off. */
  static boolean offered() { return !on(neverPref) && !on(donePref); }
  static boolean knowsBoardGame() {
    if (asNew) return false;
    try { return CCMUEModule.quickSetup != null && CCMUEModule.quickSetup.stored().experience != ccue.setup.Profile.Experience.NEW; } catch (RuntimeException e) { return false; }
  }
  static int step() { return StartHere.suggested(on(rulesPref), on(aidsPref), knowsBoardGame()); }
  static String label() { return I18n.t("ui.first.buttonStep", step()); }

  /** The game started from Start here (its code), for its hints. */
  static String playing;
  static StartHere.Hints hints;

  static javax.swing.JDialog show(CCMUEModule m) {
    StartHere.Host h = new StartHere.Host();
    h.words = I18n::t;
    h.knowsBoardGame = knowsBoardGame(); h.rulesDone = on(rulesPref); h.moduleDone = on(aidsPref);
    h.starters = starters();
    h.openCourse = c -> {
      if ("base".equals(c)) { set(rulesPref, true); try { java.awt.Desktop.getDesktop().browse(java.net.URI.create(CCMUEModule.RULES_BASE_URL)); } catch (Exception ex) { /* no browser */ } }
      else { set(aidsPref, true); ccmue.ui.PlayerAids.show(GameModule.getGameModule().getPlayerWindow()); }
      SwingUtilities.invokeLater(() -> { if (StartScreen.showing()) StartScreen.show(m); });
    };
    h.play = code -> {
      playing = code;
      m.newGame();
      SwingUtilities.invokeLater(() -> { if (m.browser != null) m.browser.firstBattle(code); });
    };
    h.start = code -> {   // Start here ends in the battle (core v0.167.0): chosen, a side at random against Varrobot, started
      playing = code;
      m.newGame();
      SwingUtilities.invokeLater(() -> { if (m.browser != null) { m.browser.firstBattle(code); m.browser.pressStart(); } });
    };
    h.hintsOn = () -> on(hintsPref);
    h.setHints = v -> set(hintsPref, v);
    h.never = () -> { set(neverPref, true); SwingUtilities.invokeLater(() -> { if (StartScreen.showing()) StartScreen.show(m); }); };
    h.windowKey = "ccm.firstBattle";
    return StartHere.show(GameModule.getGameModule().getPlayerWindow(), h);
  }

  /** The starter battles by core's rule (StartHere.starters, v0.167.0): playable against the computer, not a tournament
   *  round, boxes owned (the base game's always); ours first (each still checked), then the most even on
   *  commandsandcolors.net's results, then the smallest. */
  static List<StartHere.Starter> starters() {
    java.util.Set<String> rounds = new java.util.HashSet<>();
    try { for (ccue.tournament.Schedule sc : ccmue.ui.Tournaments.schedules()) for (ccue.tournament.Schedule.Round r : sc.rounds) rounds.add(r.scenario); } catch (RuntimeException ignored) { }
    java.util.Set<Integer> owned = null;
    try { owned = CCMUEModule.quickSetup == null ? null : CCMUEModule.quickSetup.owned(); } catch (RuntimeException ignored) { }
    if (owned == null) owned = java.util.Collections.singleton(0);
    List<StartHere.Candidate> all = new ArrayList<>();
    for (java.util.Map.Entry<String, String> e : ccmue.ui.Scenarios.all().entrySet()) {
      try {
        Scenario s = Scenario.parse(e.getValue());
        if (!s.ready()) continue;
        String[] c = ccmue.ui.Scenarios.cnet(s.code);
        int games = c == null ? 0 : ccmue.engine.Balance.num(c[3]);
        double lop = 0.5;
        if (games > 0) { try { double top = Double.parseDouble(c[5].replace("%", "").trim()); lop = Math.abs(top - 50) / 50.0; } catch (RuntimeException ignored) { } }
        all.add(new StartHere.Candidate(s.code, "<html><b>" + s.name + "</b> &nbsp;·&nbsp; " + I18n.t("ui.first.scenario", s.banners) + "</html>",
            true, rounds.contains(s.code), s.boxesMissing(owned).isEmpty(), s.units.size(), lop));
      } catch (RuntimeException ignored) { }
    }
    return StartHere.starters(all, STARTERS, 3);
  }

  /** A game began: the hint window, if it is the Start here battle against the computer and hints are on. */
  static void gameStarted(CCMUEModule m) {
    Game g = m.game;
    if (hints != null) { hints.close(); hints = null; }
    if (g == null || playing == null || !playing.equals(g.scenario.code) || !m.computerGame() || !on(hintsPref)) { playing = null; return; }
    final Game mine = g;
    hints = new StartHere.Hints(GameModule.getGameModule().getPlayerWindow(), I18n::t,
        () -> m.game != mine ? null : hint(m, mine),
        () -> mine.winner() != null,
        () -> set(donePref, true),
        () -> set(hintsPref, false), "ccm.battleLog", () -> hints = null);
    hints.start();
  }

  static String hint(CCMUEModule m, Game g) {
    if (g.winner() != null) return I18n.t("ui.first.hint.OVER");
    Decision d = g.decision();
    Side me = m.mySide();
    String goal = "<br><br><span style='color:#6b5a37'>" + I18n.t("ui.first.goal", g.scenario.banners) + "</span>";
    if (d == null || d.kind == Decision.Kind.GAME_OVER) return I18n.t("ui.first.hint.OVER");
    if (me != null && d.side != me) return I18n.t("ui.first.hint.WAIT") + goal;
    String k = "ui.first.hint." + d.kind.name();
    return (I18n.has(k) ? I18n.t(k) : I18n.t("ui.first.hint.OTHER")) + goal;
  }
}
