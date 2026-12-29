// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Types.Face;
import ccue.engine.Msg;
import ccue.engine.Side;
import java.util.*;

/**
 * The end of a battle film: the battle in figures (core film standard "The battle in figures", CCN's FilmFigures order:
 * turns, First Strikes, battle dice by side with the luckiest side, hits against those expected, blocks and Leaders
 * lost) and how the scenario's special rules played out (core film standard "The special rules, as they played out";
 * Mark, 3 Dec 2026: "say something meaningful ... and what are the chances of that?"). Every figure a whole number; a
 * rule that did not come up is left out. Read from the game's own log and rolls, so it agrees with the battle log.
 */
final class FilmEnd {
  private FilmEnd() {}
  static int ix(Object s) { return s == Side.TOP ? 0 : 1; }
  static final Set<String> RANGED = Collections.singleton("roll.ranged");
  static final Set<String> MELEE = new HashSet<>(Arrays.asList("roll.close", "roll.battleBack", "roll.firstStrike", "roll.bonus", "roll.ambush", "roll.evade", "roll.feign", "roll.parthian"));

  /** The battle in figures: {style, text} lines (core ccue.film.FilmCards). */
  static List<String[]> figures(Game g) {
    String a = I18n.side(g, Side.TOP), b = I18n.side(g, Side.BOTTOM);
    int[] turns = new int[2], fs = new int[2], melee = new int[2], ranged = new int[2], hits = new int[2];
    double[] expect = new double[2];
    for (Msg m : g.logMsgs()) {
      Object o = m.args.length > 0 ? m.args[0] : null;
      if ("log.turn".equals(m.key) && o instanceof Side) turns[ix(o)]++;
      if ("log.firstStrike".equals(m.key) && o instanceof Side) fs[ix(o)]++;
    }
    for (Game.Roll r : g.rolls) {
      String k = r.title == null ? "" : r.title.key; boolean rg = RANGED.contains(k), ml = MELEE.contains(k);
      if (!rg && !ml) continue;
      int s = ix(r.side);
      if (rg) ranged[s] += r.faces.size(); else melee[s] += r.faces.size();
      if (r.hits >= 0 && r.hitFaces != null && !r.hitFaces.isEmpty()) { hits[s] += r.hits; expect[s] += r.faces.size() * r.hitFaces.size() / 6.0; }
    }
    List<String[]> out = new ArrayList<>();
    out.add(new String[] { "H", I18n.t("ui.film.stats") });
    out.add(new String[] { "B", turns[0] == turns[1] ? I18n.t("ui.film.statTurnsEach", turns[0]) : I18n.t("ui.film.statTurnsSides", a, turns[0], b, turns[1]) });
    if (fs[0] + fs[1] > 0) out.add(new String[] { "B", I18n.t("ui.film.statFirstStrikes", a, fs[0], b, fs[1]) });
    long diff = Math.round((hits[0] - expect[0]) - (hits[1] - expect[1]));
    for (int i = 0; i < 2; i++) {
      String dl = I18n.t("ui.film.statDiceSideCc", i == 0 ? a : b, melee[i] + ranged[i], melee[i], ranged[i]);
      if (diff != 0 && (diff > 0) == (i == 0)) dl += "    " + I18n.t("ui.film.statLuckiest", i == 0 ? a : b, Math.abs(diff));
      out.add(new String[] { "B", dl });
    }
    if (expect[0] > 0 || expect[1] > 0) out.add(new String[] { "B", I18n.t("ui.film.statHits", a, hits[0], expected(hits[0], expect[0]), b, hits[1], expected(hits[1], expect[1])) });
    out.add(new String[] { "B", I18n.t("ui.film.statBlocks", a, ccmue.results.GameFigures.blocksLost(g, Side.TOP), b, ccmue.results.GameFigures.blocksLost(g, Side.BOTTOM))
        + "    " + I18n.t("ui.film.statLeadersOnly", a, ccmue.results.GameFigures.leadersLost(g, Side.TOP), b, ccmue.results.GameFigures.leadersLost(g, Side.BOTTOM)) });
    return out;
  }
  static String expected(int n, double e) { long r = Math.round(e); return r == n ? I18n.t("ui.film.statAsExpected") : I18n.t("ui.film.statExpected", r); }
  static int pct(double p) { return (int) Math.round(Math.max(0, Math.min(1, p)) * 100); }

  /** How the special rules played out, under the heading "The special rules"; empty when none came up. Turns are
   *  numbered as the battle log heads them. */
  static List<String[]> rules(Game g) {
    Scenario sc = g.scenario; List<String[]> out = new ArrayList<>();
    int[] turns = new int[2];
    Map<String, Integer> treacheryRolls = new LinkedHashMap<>(); Map<String, String> treacheryWho = new HashMap<>(); Set<String> turned = new HashSet<>();
    Map<String, Integer> nobleRolls = new LinkedHashMap<>(); Set<String> declared = new HashSet<>();
    List<Double> relicP = new ArrayList<>(); Map<Side, Integer> relicChecks = new EnumMap<>(Side.class); Map<Side, List<Double>> relicOdds = new EnumMap<>(Side.class);
    Set<Side> relicDone = EnumSet.noneOf(Side.class);
    int treasonRolls = 0, treasonHits = 0, misfires = 0, gateTries = 0; double misfireExpect = 0;
    int panicChecks = 0, panicBlocks = 0; double panicExpect = 0;
    int[] dismounts = new int[2];
    boolean rain = sc.option("MISFIRE_RAIN");
    String lastTreachery = null; Side cur = Side.TOP; int round = 1;   // whose turn it is and the turn's number, as the log heads it ("Roman — turn 3")
    for (Msg m : g.logMsgs()) {
      Object o = m.args.length > 0 ? m.args[0] : null;
      switch (m.key) {
        case "log.turn": if (o instanceof Side) { turns[ix(o)]++; cur = (Side) o; } try { round = Integer.parseInt(String.valueOf(m.args[1]).trim()); } catch (RuntimeException e) { round++; } break;
        case "log.reserveCalled": if (o instanceof Side) out.add(new String[] { "B", I18n.t("ui.film.rule.reserve", I18n.side(g, (Side) o), group(m.args.length > 1 ? m.args[1] : ""), round) }); break;
        case "log.reserveByDiscard": if (o instanceof Side) out.add(new String[] { "B", I18n.t("ui.film.rule.reserveDiscard", I18n.side(g, (Side) o), render(g, m.args.length > 1 ? m.args[1] : ""), round) }); break;
        case "log.reinforces": {
          Piece p = piece(g, o); if (p == null) break;
          String k = "reinf:" + p.side; if (!treacheryWho.containsKey(k)) { treacheryWho.put(k, ""); out.add(new String[] { "B", I18n.t("ui.film.rule.reinforce", I18n.side(g, p.side), round) }); }
          break;
        }
        case "log.treacheryRoll": {
          String who = render(g, o); lastTreachery = who; treacheryRolls.merge(who, 1, Integer::sum);
          break;
        }
        case "log.turncoat": case "log.deserts": {
          String who = lastTreachery; Piece p = piece(g, o);
          if (who == null || !turned.add(who) || p == null) break;
          Scenario.Treachery t = treachery(g, who);
          int k = treacheryRolls.getOrDefault(who, 1); double q = t == null ? Double.NaN : perRoll(t);
          Side was = "log.turncoat".equals(m.key) ? p.side.other() : p.side;
          String key = "log.turncoat".equals(m.key) ? "ui.film.rule.turned" : "ui.film.rule.deserted";
          if (Double.isNaN(q)) out.add(new String[] { "B", I18n.t(key + "Plain", who, I18n.side(g, was), round) });
          else out.add(new String[] { "B", I18n.t(key, who, I18n.side(g, was), round, k, pct(1 - Math.pow(1 - q, k))) });
          break;
        }
        case "log.treasonRoll": treasonRolls++; break;
        case "log.treasonAttack": treasonHits++; break;
        case "log.nobleRoll": if (m.args.length > 1) nobleRolls.merge(render(g, m.args[1]), 1, Integer::sum); break;
        case "log.nobleDeclares": {
          String who = render(g, o); if (!declared.add(who) || m.args.length < 2 || !(m.args[1] instanceof Side)) break;
          int rolls = Math.max(1, (nobleRolls.getOrDefault(who, 2) + 1) / 2);   // both sides roll each time
          out.add(new String[] { "B", I18n.t("ui.film.rule.noble", who, I18n.side(g, (Side) m.args[1]), round, rolls) });
          break;
        }
        case "log.relicCheck": {
          Piece p = piece(g, o); if (p == null || !(m.args.length > 1 && m.args[1] instanceof Msg.Dice)) break;
          int n = ((Msg.Dice) m.args[1]).faces.size();
          relicOdds.computeIfAbsent(p.side, x -> new ArrayList<>()).add(n >= 2 ? 1 / 36.0 : 1 / 6.0);
          relicChecks.merge(p.side, 1, Integer::sum);
          break;
        }
        case "log.relicLost": if (o instanceof Side && relicDone.add((Side) o)) {
          Side s = (Side) o; double keep = 1; for (double p : relicOdds.getOrDefault(s, Collections.emptyList())) keep *= 1 - p;
          out.add(new String[] { "B", I18n.t("ui.film.rule.relicLost", I18n.side(g, s), round, relicChecks.getOrDefault(s, 1), pct(1 - keep)) });
        } break;
        case "log.relicRemoved": if (o instanceof Side && relicDone.add((Side) o)) out.add(new String[] { "B", I18n.t("ui.film.rule.relicGone", I18n.side(g, (Side) o), round) }); break;
        case "log.misfireReroll": if (m.args.length > 1 && m.args[1] instanceof Msg.Dice) misfireExpect += 1 - Math.pow(rain ? 2 / 6.0 : 5 / 6.0, ((Msg.Dice) m.args[1]).faces.size()); break;
        case "log.misfire": case "log.misfireDestroyed": misfires++; break;
        case "log.princeKilled": out.add(new String[] { "B", I18n.t("ui.film.rule.prince", round) }); break;
        case "log.campTaken": { Piece p = piece(g, o); if (p != null) out.add(new String[] { "B", I18n.t("ui.film.rule.camp", I18n.side(g, p.side), round) }); break; }
        case "log.stormGate": gateTries++; break;
        case "log.gateOpened": out.add(new String[] { "B", gateTries > 0 ? I18n.t("ui.film.rule.gate", round, gateTries) : I18n.t("ui.film.rule.gateOpened", round) }); gateTries = 0; break;
        case "log.dismounts": { Piece p = piece(g, o); if (p != null) dismounts[ix(p.side)]++; break; }
        default:
      }
    }
    // the totals: rules that came up again and again
    for (Map.Entry<String, Integer> e : treacheryRolls.entrySet()) {
      if (turned.contains(e.getKey())) continue;
      Scenario.Treachery t = treachery(g, e.getKey()); if (t == null) continue;
      out.add(new String[] { "B", I18n.t("ui.film.rule.loyal", e.getKey(), e.getValue(), pct(Math.pow(1 - perRoll(t), e.getValue()))) });
    }
    for (Scenario.Noble n : sc.nobles) { String who = n.name != null ? n.name : n.group; if (!declared.contains(who)) out.add(new String[] { "B", I18n.t("ui.film.rule.nobleNever", who) }); }
    for (Side s : new Side[] { Side.TOP, Side.BOTTOM }) {
      if (relicDone.contains(s) || !relicChecks.containsKey(s)) continue;
      double keep = 1; for (double p : relicOdds.get(s)) keep *= 1 - p;
      out.add(new String[] { "B", I18n.t("ui.film.rule.relicKept", I18n.side(g, s), relicChecks.get(s), pct(keep)) });
    }
    if (treasonRolls > 0) out.add(new String[] { "B", I18n.t("ui.film.rule.treason", treasonHits, treasonRolls, expected(treasonHits, treasonRolls * (1 - 25 / 36.0))) });
    if (misfireExpect > 0) out.add(new String[] { "B", I18n.t("ui.film.rule.misfire", misfires, expected(misfires, misfireExpect)) });
    for (Game.Roll r : g.rolls) if (r.title != null && "roll.panic".equals(r.title.key)) {
      panicChecks++; if (r.hits > 0) panicBlocks += r.hits; if (r.hitFaces != null) panicExpect += r.faces.size() * r.hitFaces.size() / 6.0;
    }
    if (panicChecks > 0) out.add(new String[] { "B", I18n.t("ui.film.rule.panic", panicChecks, panicBlocks, expected(panicBlocks, panicExpect)) });
    if (dismounts[0] + dismounts[1] > 0) out.add(new String[] { "B", I18n.t("ui.film.rule.dismount", I18n.side(g, Side.TOP), dismounts[0], I18n.side(g, Side.BOTTOM), dismounts[1]) });
    if (!out.isEmpty()) out.add(0, new String[] { "H", I18n.t("ui.film.rulesHead") });
    return out;
  }
  static Piece piece(Game g, Object o) { try { return o instanceof Msg.P ? g.piece(((Msg.P) o).id) : null; } catch (RuntimeException e) { return null; } }
  /** A reserve's force by its leader's name as the log gives it. */
  static String group(Object o) { return String.valueOf(o).replace('_', ' '); }
  /** A log argument as the player reads it (a name, a translated key). */
  static String render(Game g, Object o) {
    try { return I18n.text().render(g, Msg.of("ui.film.rule.arg", o)); } catch (RuntimeException e) { return String.valueOf(o); }
  }
  /** The scenario's treachery whose name (or key) reads as {@code who}. */
  static Scenario.Treachery treachery(Game g, String who) {
    for (Scenario.Treachery t : g.scenario.treacheries) {
      String n = t.name != null ? t.name : render(g, Msg.k("treachery." + t.group));
      if (who.equals(n)) return t;
    }
    return null;
  }
  /** The chance one treachery roll turns the troops: any of its dice showing the face it needs. */
  static double perRoll(Scenario.Treachery t) {
    double q = "COLOUR".equals(t.on) ? 0.5 : 1 / 6.0;
    return 1 - Math.pow(1 - q, Math.max(1, t.dice));
  }
}
