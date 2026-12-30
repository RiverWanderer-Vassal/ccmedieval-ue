// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccue.engine.Side;
import ccue.tournament.*;
import java.nio.file.*;
import java.util.*;

/**
 * The tournaments this module knows (core {@code ccue.tournament}, docs/tournaments.md): the approved schedules
 * fetched at most once a day, else those the module was built with (ccmue/scenarios/tournaments.txt lists them;
 * they come with the scenarios from the private art repository). Where the player stands is core's (Players); this
 * class keeps what needs Medieval's rules: the tournament log name and the forum post at the end of a tournament game.
 * No Vassal here.
 */
public final class Tournaments {
  private Tournaments() {}
  static String version = "0";
  /** The game's side of the seam: scenario codes and names, side names, option keys. */
  public static final TournamentRules RULES = new TournamentRules() {
    public String game() { return "CCM"; }
    public String version() { return version; }
    public boolean hasScenario(String code) { return Scenarios.text(code) != null; }
    public String scenarioName(String code) { Scenario s = scenario(code); return s == null ? code : ScenarioBrowser.name(s); }
    public String sideName(String code, String side) { Scenario s = scenario(code); return s == null ? side : ScenarioBrowser.army(s, Side.valueOf(side)); }
    /** The settings a schedule may preset (the browser's tick boxes; Medieval's battle rules come with each scenario). */
    public boolean knowsOption(String key) { return KEYS.contains(key); }
  };
  static final Set<String> KEYS = new HashSet<>(Arrays.asList(Schedule.SECURE_DICE, Game.TOUCH_MOVE, Game.COMPETITIVE, Game.CONFIRM_ROLLS, ScenarioBrowser.PLAY_MANUAL, ScenarioBrowser.HIDDEN_HANDS));
  static Scenario scenario(String code) { String t = Scenarios.text(code); try { return t == null ? null : Scenario.parse(t); } catch (RuntimeException e) { return null; } }

  /** The tournaments and this player's place in them (core ccue.tournament.Players; the schedules the module was built
   *  with come with its scenarios, ccmue/scenarios/tournaments.txt). */
  public static final Players P = new Players("CCM", RULES, "tournaments.txt", n -> Scenarios.read("ccmue/scenarios/" + n));
  static { P.userAgent = "CCMedievalUltimate"; }

  /** Called once at start with the module's version and a folder of its own for fetched schedules. */
  public static void init(String moduleVersion, Path folder) { version = moduleVersion; P.init(folder); }
  /** Fetches the approved schedules if a day has passed (call off the event thread). */
  public static void refresh() { P.refresh(); }
  public static List<Schedule> schedules() { return P.schedules(); }
  public static Schedule byId(String id) { return P.byId(id); }
  public static Players.Who who(Schedule s) { return P.who(s); }
  public static String me(Schedule s) { return P.me(s); }
  public static String code(Schedule s) { return P.code(s); }
  public static boolean signupOpen(Schedule s) { return P.signupOpen(s); }

  /** The game's tournament schedule and option fields, or null for a game outside a tournament. */
  static Object[] of(Game g) {
    String[] f = g == null ? null : Schedule.fromOptions(g.options());
    Schedule s = f == null ? null : byId(f[0]);
    return s == null ? null : new Object[] { s, f };
  }
  /** "MT08-R1-G1-Gileforn-v-gonzo" for a tournament game's log, or null. */
  public static String logName(Game g) {
    Object[] o = of(g); if (o == null) return null;
    Schedule s = (Schedule) o[0]; String[] f = (String[]) o[1];
    Schedule.Pair p = s.pairOf(f); if (p == null) return null;
    Schedule.Round r = s.round(f[1]);
    for (Schedule.Slot sl : s.slots(r, p.a)) if (String.valueOf(sl.game).equals(f[2])) return TournamentText.logName(s, sl);
    return null;
  }
  /** The tournament and round a game belongs to, for the end of the game ("MT08 Round 1"), or null. */
  public static String label(Game g) {
    Object[] o = of(g); if (o == null) return null;
    String[] f = (String[]) o[1];
    return ((Schedule) o[0]).name + " · " + roundLabel(f[1]);
  }
  /** The result as players post it on the forum, once the game is over; null before, or outside a tournament. */
  public static String forumPost(Game g) {
    Object[] o = of(g); if (o == null || g.phase() != Game.Phase.OVER) return null;
    Schedule s = (Schedule) o[0];
    int[] banners = { g.banners(Side.TOP), g.banners(Side.BOTTOM) };
    int[] lost = { blocksLost(g, Side.TOP), blocksLost(g, Side.BOTTOM) };
    Schedule.Result r = s.resultOf((String[]) o[1], banners, lost);
    return r == null ? null : TournamentText.forumPost(s, RULES, r);
  }
  /**
   * Blocks lost as mini-tournaments count them for ties: blocks taken by the enemy, not units that left the
   * battlefield by an exit or an evasion (their blocks stay on them).
   */
  public static int blocksLost(Game g, Side s) {
    int lost = 0;
    for (Piece p : g.pieces()) if (p.side == s && !p.isLeader()) lost += Math.max(0, (p.startBlocks > 0 ? p.startBlocks : p.blocks) - p.blocks);
    return lost;
  }
  /** A round's name in the player's language: Training, Round 1, Semi-finals, Final. */
  public static String roundLabel(String id) {
    if (id == null) return "";
    if (id.matches("R\\d+")) return I18n.t("ui.browser.round.n", id.substring(1));
    switch (id.toLowerCase(Locale.ROOT)) {
      case "training": return I18n.t("ui.browser.round.training");
      case "sf": return I18n.t("ui.tourn.round.sf");
      case "final": case "f": return I18n.t("ui.browser.round.final");
      default: return id;
    }
  }
}
