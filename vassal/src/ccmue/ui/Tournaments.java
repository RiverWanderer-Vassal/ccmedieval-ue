// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccue.engine.Side;
import ccue.tournament.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * The tournaments this module knows (core {@code ccue.tournament}, docs/tournaments.md): the approved schedules
 * fetched at most once a day, else those the module was built with (ccmue/scenarios/tournaments.txt lists them;
 * they come with the scenarios from the private art repository). Also the name this player plays under in each
 * tournament, the tournament log name and the forum post at the end of a tournament game. No Vassal here.
 */
public final class Tournaments {
  private Tournaments() {}
  static Feed feed;
  static Path dir;
  static String version = "0";
  /** The game's side of the seam: scenario codes and names, side names, option keys. */
  public static final TournamentRules RULES = new TournamentRules() {
    public String game() { return "CCM"; }
    public String version() { return version; }
    public boolean hasScenario(String code) { return Scenarios.text(code) != null; }
    public String scenarioName(String code) { Scenario s = scenario(code); return s == null ? code : ScenarioBrowser.name(s); }
    public String sideName(String code, String side) { Scenario s = scenario(code); return s == null ? side : ScenarioBrowser.army(s, Side.valueOf(side)); }
    /** Game-wide options a schedule may switch on (none yet: Medieval's battle rules come with each scenario). */
    public boolean knowsOption(String key) { return false; }
  };
  static Scenario scenario(String code) { String t = Scenarios.text(code); try { return t == null ? null : Scenario.parse(t); } catch (RuntimeException e) { return null; } }

  /** Called once at start with the module's version and a folder of its own for fetched schedules. */
  public static synchronized void init(String moduleVersion, Path folder) {
    version = moduleVersion; dir = folder;
    String idx = Scenarios.read("ccmue/scenarios/tournaments.txt");
    List<String> names = new ArrayList<>();
    if (idx != null) for (String l : idx.split("\n")) if (l.trim().endsWith(".tournament.json")) names.add(l.trim());
    feed = new Feed("CCM", folder == null ? null : folder.resolve("fetched"), names.toArray(new String[0]), n -> Scenarios.read("ccmue/scenarios/" + n));
  }
  /** Fetches the approved schedules if a day has passed (call off the event thread). */
  public static void refresh() { Feed f = feed; if (f != null) f.refresh(false); }
  public static synchronized List<Schedule> schedules() { if (feed == null) init(version, null); return feed.schedules(RULES); }
  public static Schedule byId(String id) { for (Schedule s : schedules()) if (s.id.equals(id)) return s; return null; }

  /**
   * This player's ids, from the module (core AccountIdentity): {account key, Discord name}, both null when not signed
   * in with Discord. The commandsandcolors.net name is kept with the account key (Mark, 29 Dec 2026: "associate it to
   * their discord id"), so it follows their Discord sign-in, not the computer.
   */
  public static java.util.function.Supplier<String[]> account = () -> new String[2];
  /** Opens the module's Sign in with Discord window; runs the Runnable once signed in. */
  public static java.util.function.Consumer<Runnable> signIn = r -> { };
  /** Opens a web page in the player's browser. */
  public static java.util.function.Consumer<String> browse = u -> { try { java.awt.Desktop.getDesktop().browse(new java.net.URI(u)); } catch (Exception e) { } };
  /** Today's date (ISO), for sign-ups; replaced by tests. */
  public static java.util.function.Supplier<String> today = () -> java.time.LocalDate.now().toString();

  /** Where this player stands in a tournament. */
  public enum Who { SIGN_IN, NEED_CCNET, NOT_LISTED, PLAYER }
  public static Who who(Schedule s) {
    String[] a = account.get();
    if (a == null || a[0] == null) return Who.SIGN_IN;
    if (Schedule.CCNET.equals(s.idKind) && ccnetName() == null) return Who.NEED_CCNET;
    return me(s) == null ? Who.NOT_LISTED : Who.PLAYER;
  }
  /** The player's own id for this tournament: their commandsandcolors.net name, or their Discord name; null if none. */
  public static String myId(Schedule s) {
    String[] a = account.get();
    if (a == null || a[0] == null) return null;
    return Schedule.DISCORD.equals(s.idKind) ? a[1] : ccnetName();
  }
  /** The listed player this person is (their own id matches), or null: no one else's games are offered. */
  public static String me(Schedule s) { Schedule.Player p = s.playerById(myId(s)); return p == null ? null : p.name; }
  /** The commandsandcolors.net name entered with the current Discord sign-in, or null. */
  public static String ccnetName() {
    String[] a = account.get(); if (a == null || a[0] == null) return null;
    String n = props().getProperty("ccnet." + a[0]);
    return n == null || n.trim().isEmpty() ? null : n.trim();
  }
  public static void setCcnetName(String name) {
    String[] a = account.get(); if (a == null || a[0] == null) return;
    Properties p = props(); p.setProperty("ccnet." + a[0], name == null ? "" : name.trim()); save(p);
  }
  public static boolean signupOpen(Schedule s) { return s.signupOpen(today.get()); }
  static Properties props() {
    Properties p = new Properties();
    if (dir != null) try { p.load(new java.io.StringReader(new String(Files.readAllBytes(dir.resolve("players.properties")), StandardCharsets.UTF_8))); } catch (java.io.IOException ignored) { }
    return p;
  }
  static void save(Properties p) {
    if (dir == null) return;
    try { Files.createDirectories(dir); java.io.StringWriter w = new java.io.StringWriter(); p.store(w, "commandsandcolors.net names by Discord sign-in"); Files.write(dir.resolve("players.properties"), w.toString().getBytes(StandardCharsets.UTF_8)); } catch (java.io.IOException ignored) { }
  }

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
