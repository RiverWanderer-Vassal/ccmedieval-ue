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
    /** The settings a schedule may preset (the browser's tick boxes; Medieval's battle rules come with each scenario). */
    public boolean knowsOption(String key) { return KEYS.contains(key); }
  };
  static final Set<String> KEYS = new HashSet<>(Arrays.asList(Schedule.SECURE_DICE, Game.TOUCH_MOVE, Game.COMPETITIVE, Game.CONFIRM_ROLLS, ScenarioBrowser.PLAY_MANUAL, ScenarioBrowser.HIDDEN_HANDS));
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

  /** A secret of the player's Discord sign-in for a purpose (core Identity.secret), or null when not signed in. */
  public static java.util.function.Function<String, byte[]> secret = p -> null;
  /** Reads a web page as text, or null if it can't; replaced by tests. */
  public static java.util.function.Function<String, String> fetch = Tournaments::get;
  /** Berthier's public list of the names registered for a tournament on Discord (the tournament's id follows). */
  public static String registry = "https://discord-relay.commandsandcolors.workers.dev/tournaments/";

  /**
   * Where this player stands in a tournament: not signed in; no commandsandcolors.net name yet; not in the players;
   * in the players but their sign-up post isn't shown to be theirs yet (C&amp;C.net tournaments); not registered yet
   * (tournaments run on Discord); playing.
   */
  public enum Who { SIGN_IN, NEED_CCNET, NOT_LISTED, NEED_PROOF, PENDING, REGISTER, PLAYER }
  public static Who who(Schedule s) {
    String[] a = account.get();
    if (a == null || a[0] == null) return Who.SIGN_IN;
    if (Schedule.CCNET.equals(s.idKind)) {
      if (ccnetName() == null) return Who.NEED_CCNET;
      // the sign-up post holds their code: signed up. Until the organiser publishes the players (the schedule lists
      // them, and is no placeholder), pending (Mark 29 Dec 2026: "should say pending"; the forum is the sign-up list)
      if (proven(s)) return s.placeholder || s.playerById(ccnetName()) == null ? Who.PENDING : Who.PLAYER;
      return s.playerById(ccnetName()) == null ? Who.NOT_LISTED : Who.NEED_PROOF;
    }
    if (me(s) != null) return Who.PLAYER;
    if (s.placeholder && (registration(s) != null || s.playerById(a[1]) != null)) return Who.PENDING;
    return registration(s) == null && registry != null ? Who.REGISTER : Who.NOT_LISTED;
  }
  /** The player's own id for this tournament: their commandsandcolors.net name, or the name they registered (else their Discord name); null if none. */
  public static String myId(Schedule s) {
    String[] a = account.get();
    if (a == null || a[0] == null) return null;
    if (Schedule.CCNET.equals(s.idKind)) return ccnetName();
    SignupProof.Registration r = registration(s);
    return r != null ? r.name : a[1];
  }
  /**
   * The listed player this person is, or null: no one else's games are offered. On commandsandcolors.net only once
   * their sign-up post is shown to be theirs (their code in a post by that name, or a Tournament Director's
   * confirmation on Discord). On Discord: the player the schedule lists by their Discord name, or the name they
   * registered with their code (playable before a director confirms it: {@link #unconfirmed}).
   */
  public static String me(Schedule s) {
    String[] a = account.get();
    if (a == null || a[0] == null || s.placeholder) return null;   // placeholder pairings are never anyone's real games
    if (Schedule.CCNET.equals(s.idKind)) { Schedule.Player p = s.playerById(ccnetName()); return p != null && proven(s) ? p.name : null; }
    Schedule.Player p = s.playerById(a[1]);
    if (p != null) return p.name;
    SignupProof.Registration r = registration(s);
    if (r != null) for (Schedule.Player x : s.players) if (SignupProof.key(x.name).equals(SignupProof.key(r.name))) return x.name;
    return null;
  }
  /** Playing under a name registered on Discord that no Tournament Director has confirmed yet. */
  public static boolean unconfirmed(Schedule s) {
    if (Schedule.CCNET.equals(s.idKind)) return false;
    String[] a = account.get();
    if (a == null || a[0] == null || s.playerById(a[1]) != null) return false;
    SignupProof.Registration r = registration(s);
    return r != null && !r.confirmed;
  }
  /** This player's code for the tournament ("UE-7KQ2MD"): the same on every computer they sign in on; null when not signed in. */
  public static String code(Schedule s) { byte[] k = secret.apply(SignupProof.PURPOSE + s.id); return k == null ? null : SignupProof.codeOf(k); }
  /** The name registered on Discord with this player's code, or null (none, or the list hasn't been read). */
  public static SignupProof.Registration registration(Schedule s) {
    String c = code(s);
    return c == null ? null : SignupProof.byCode(regs.get(s.id), c);
  }
  /** The commandsandcolors.net name is shown to be this player's: their code in a post by it, or a director's confirmation. */
  public static boolean proven(Schedule s) {
    String n = ccnetName(), c = code(s); String[] a = account.get();
    if (n == null || c == null) return false;
    if ((SignupProof.key(n) + "|" + c).equals(props().getProperty("proof." + a[0] + "." + s.id))) return true;
    SignupProof.Registration r = registration(s);
    return r != null && r.confirmed && SignupProof.key(r.name).equals(SignupProof.key(n));
  }
  static final Map<String, List<SignupProof.Registration>> regs = new java.util.concurrent.ConcurrentHashMap<>();
  static final Set<String> checked = java.util.concurrent.ConcurrentHashMap.newKeySet();
  /** Looked already since the module started (a tournament is looked at when opened, never on a timer). */
  public static boolean checked(Schedule s) { return checked.contains(s.id); }
  /**
   * Looks again, off the event thread: the names registered on Discord, and for a commandsandcolors.net tournament
   * the forum thread for a post by the player's name holding their code (remembered once found).
   */
  public static void check(Schedule s) {
    checked.add(s.id);
    String code = code(s); String[] a = account.get();
    if (code == null || a == null || a[0] == null) return;
    if (registry != null) { String j = fetch.apply(registry + s.id); if (j != null) regs.put(s.id, SignupProof.registrations(j)); }
    String name = ccnetName(), url = s.links.get("forum");
    if (!Schedule.CCNET.equals(s.idKind) || name == null || url == null || proven(s)) return;
    String html = fetch.apply(url);
    boolean ok = SignupProof.postedBy(html, name, code);
    for (String u : SignupProof.otherPages(html, url, 20)) { if (ok) break; ok = SignupProof.postedBy(fetch.apply(u), name, code); }
    if (ok) { Properties p = props(); p.setProperty("proof." + a[0] + "." + s.id, SignupProof.key(name) + "|" + code); save(p); }
  }
  static String get(String url) {
    try {
      java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
      c.setConnectTimeout(8000); c.setReadTimeout(12000); c.setRequestProperty("User-Agent", "CCMedievalUltimate");
      if (c.getResponseCode() != 200) return null;
      try (java.io.InputStream in = c.getInputStream()) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0 && o.size() < 4_000_000) o.write(b, 0, n);
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
      }
    } catch (Exception e) { return null; }
  }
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
