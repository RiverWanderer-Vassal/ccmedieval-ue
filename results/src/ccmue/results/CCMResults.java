// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.results;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.*;
import ccmue.engine.Types.*;
import ccue.results.ResultsHooks;
import ccue.results.RollInfo;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Commands & Colors: Medieval - Ultimate Edition for Vassal answers for the core results summariser (cc-ue-core docs/results-hooks.md).
 * Game file: every rules answer comes from the engine's own records (the faces each roll could score with, the end
 * reason), never from rules re-implemented here. Built against cc-ue-core's ccue.results (not part of the module).
 */
public final class CCMResults implements ResultsHooks<Game> {
  /** Roll title key -> shared purpose. A title not listed is reported as "unmapped" (named in the summary). */
  static final Map<String, String> PURPOSE = new HashMap<>();
  static {
    PURPOSE.put("roll.ranged", "ranged");
    PURPOSE.put("roll.close", "melee"); PURPOSE.put("roll.ambush", "melee");
    PURPOSE.put("roll.battleBack", "battle-back");
    PURPOSE.put("roll.firstStrike", "first-strike");
    PURPOSE.put("roll.bonus", "bonus"); PURPOSE.put("roll.feign", "bonus"); PURPOSE.put("roll.parthian", "bonus");
    PURPOSE.put("roll.evade", "evade");
    PURPOSE.put("roll.leaderCheck", "leader-check");
    PURPOSE.put("roll.rallyOnLeader", "rally");
    PURPOSE.put("roll.first", "initiative");
    PURPOSE.put("roll.cryHavoc", "card"); PURPOSE.put("roll.rally", "card");
    for (String k : new String[] { "roll.gate", "roll.relic", "roll.marsh", "roll.panic", "roll.pursuit", "roll.escape", "roll.interpenetrate" }) PURPOSE.put(k, "special");
  }
  /** Titles this hook knows (special ones included); any other title is reported as unmapped. */
  static boolean known(String key) { return PURPOSE.containsKey(key); }

  static { ccue.engine.Fair.SERVICE_MODULE = "CCMue"; }   // service rolls check out in replay
  @Override public String module() { return "CCMue"; }
  @Override public String version() { return VERSION; }
  /** Set by the build (tools/package.sh stamps the module class); here for the offline tool. */
  public static String VERSION = "0.0.7";
  @Override public String stateTag() { return "CCMUES"; }
  @Override public String actionTag() { return "CCMUEA"; }

  @Override public Game newGame(String scenarioRef) {
    String text = resource("ccmue/scenarios/" + scenarioRef + ".txt");
    if (text == null) throw new IllegalArgumentException("unknown scenario " + scenarioRef);
    return Game.replay(Scenario.parse(text), new ArrayList<>());
  }
  static String resource(String name) {
    try (InputStream in = CCMResults.class.getResourceAsStream("/" + name)) { return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    catch (Exception e) { return null; }
  }

  @Override public void apply(Game g, String encodedAction) { g.applyRecorded(Action.decode(encodedAction)); }

  @Override public List<String> die() { List<String> l = new ArrayList<>(); for (Face f : Face.DIE) l.add(f.name()); return l; }

  @Override public Map<String, Object> scenario(Game g) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("code", g.scenario.code); m.put("name", g.scenario.name); m.put("date", g.scenario.date);
    m.put("collection", g.scenario.collection); m.put("official", g.scenario.official);
    return m;
  }

  @Override public Map<String, Object> format(Game g) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("format", "standard"); m.put("players", 2);
    Map<String, Object> opp = new LinkedHashMap<>(); for (Side s : Side.values()) opp.put(s.name(), "human");   // no AI in CCM UE yet; solo shows in the seats file
    m.put("opponents", opp);
    return m;
  }

  @Override public Map<String, Object> options(Game g) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("start", new ArrayList<>(g.options()));
    m.put("scenarioOptions", new ArrayList<>(g.scenario.options));
    return m;
  }

  @Override public List<String> sides() { return List.of("TOP", "BOTTOM"); }
  @Override public String sideName(Game g, String side) { return g.sideName(Side.valueOf(side)); }

  @Override public Forces forces(Game g, String side) {
    Side s = Side.valueOf(side); int units = 0, blocks = 0, leaders = 0;
    for (Piece p : g.pieces()) {
      if (p.side != s || p.gone) continue;
      if (p.isLeader()) leaders++; else { units++; blocks += p.blocks; }
    }
    return new Forces(units, blocks, leaders);
  }

  @Override public int rollCount(Game g) { return g.rolls.size(); }

  @Override public RollInfo roll(Game g, int i) {
    Game.Roll r = g.rolls.get(i);
    String key = r.title.key;
    String purpose = known(key) ? PURPOSE.get(key) : "unmapped";   // core lists unmapped titles in the summary
    List<String> faces = new ArrayList<>(); for (Face f : r.faces) faces.add(f.name());
    Set<String> hit = null;
    if (r.hitFaces != null) { hit = new LinkedHashSet<>(); for (Face f : r.hitFaces) hit.add(f.name()); }
    else if (r.hits < 0) hit = Collections.emptySet();   // not a roll for hits (initiative, card symbols, rally)
    return new RollInfo(r.side.name(), purpose, key, faces, hit, r.hits, r.flags);
  }

  @Override public int sideTurn(Game g) { return Math.max(1, g.turn()); }
  @Override public String sideOnTurn(Game g) { return g.active().name(); }

  @Override public String cardPlayed(Game g, String encodedAction) {
    Action a = Action.decode(encodedAction);
    return a.type == Action.Type.PLAY_CARD ? a.arg(0) : null;
  }

  static final Set<String> END_KEYS = Set.of("log.wins", "log.draw", "log.outOfCards", "log.holdsHills", "log.campVictory", "log.leaderLostBattle", "log.concedes");
  @Override public Outcome outcome(Game g) {
    if (g.phase() != Game.Phase.OVER) return null;
    String key = null;
    List<Msg> ms = g.logMsgs();
    for (int i = ms.size() - 1; i >= 0 && key == null; i--) if (END_KEYS.contains(ms.get(i).key)) key = ms.get(i).key;
    String reason = g.endReason() != null ? g.endReason() : "banners";
    return new Outcome(g.winner() == null ? null : g.winner().name(), g.isDraw(), reason, key);
  }

  @Override public int banners(Game g, String side) { return g.banners(Side.valueOf(side)); }
  @Override public int target(Game g) { return g.scenario.banners; }

  @Override public Map<String, Integer> bannerReasons(Game g, String side) {
    Map<String, Integer> m = new TreeMap<>();
    for (Msg why : g.bannerLog(Side.valueOf(side))) {
      String r;
      switch (why.key) {
        case "banner.piece": {
          Piece p = why.args.length > 0 && why.args[0] instanceof Msg.P ? g.piece(((Msg.P) why.args[0]).id) : null;
          r = p != null && p.isLeader() ? "leader" : "unit"; break;
        }
        case "banner.exit": r = "exit"; break;
        case "banner.capture": case "banner.hold": r = "objective"; break;
        case "banner.camp": case "banner.campPitched": r = "camp"; break;
        case "banner.gate": r = "gate"; break;
        case "banner.relic": r = "relic"; break;
        case "banner.scout": r = "card"; break;
        default: r = why.key.replaceFirst("^banner\\.", "");
      }
      m.merge(r, 1, Integer::sum);
    }
    return m;
  }

  /** Inspired Action tokens: gained and spent per side (by what they were spent on), and held at the end. */
  @Override public Map<String, Object> extra(Game g) {
    Map<String, Object> out = new LinkedHashMap<>();
    Map<String, Object> tok = new LinkedHashMap<>();
    for (Side s : Side.values()) {
      Map<String, Object> t = new LinkedHashMap<>();
      int gained = 0, spent = 0; Map<String, Integer> on = new TreeMap<>(), why = new TreeMap<>();
      for (Msg m : g.logMsgs()) {
        if (m.args.length == 0 || m.args[0] != s) continue;
        if (m.key.equals("log.gainsToken")) { gained++; if (m.args.length > 1 && m.args[1] instanceof Msg.K) why.merge(((Msg.K) m.args[1]).key, 1, Integer::sum); }
        if (m.key.equals("log.spendsToken")) { spent++; Object w = m.args.length > 1 ? m.args[1] : null; on.merge(w instanceof Msg.K ? ((Msg.K) w).key : String.valueOf(w), 1, Integer::sum); }
      }
      t.put("held", g.tokens(s)); t.put("gained", gained); t.put("gainedFor", why); t.put("spent", spent); t.put("spentOn", on);
      tok.put(s.name(), t);
    }
    out.put("inspiredTokens", tok);
    return out;
  }
}
