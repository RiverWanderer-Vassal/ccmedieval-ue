// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.results;
import ccue.results.MatchScore;

import ccue.engine.Msg;
import ccue.engine.Side;
import ccmue.engine.*;
import java.util.*;

/**
 * A CCA game's figures for the game-over score and the Match (core standards, "Game over and what next"; CCA's
 * tie-breaks Mark 16 Nov 2026): banners, leaders lost, blocks lost, and the dice's luck (hits rolled against hits
 * expected: each die's six faces equally likely, a roll's hit faces as the rules counted them). Side 0 is TOP, side 1
 * BOTTOM. Reads the game only.
 */
public final class GameFigures {
  private GameFigures() {}
  static final Side[] SIDES = { Side.TOP, Side.BOTTOM };

  /** Two decimals, as the Match figures are kept (core MatchScore). */
  public static String round(double v) { return ccue.results.MatchScore.round(v); }
  public static MatchScore.Figures of(Game g) {
    MatchScore.Figures f = new MatchScore.Figures();
    for (int i = 0; i < 2; i++) {
      Side s = SIDES[i];
      f.banners[i] = g.banners(s);
      f.objective[i] = objectiveBanners(g, s);
      f.leaders[i] = leadersLost(g, s);
      f.blocksLost[i] = blocksLost(g, s);
    }
    double[][] luck = luck(g);
    for (int i = 0; i < 2; i++) { f.hits[i] = luck[i][0]; f.expected[i] = luck[i][1]; }
    f.winner = g.phase() == Game.Phase.OVER && g.winner() != null && !g.isDraw() ? (g.winner() == Side.TOP ? 0 : 1) : -1;
    f.reason = g.phase() == Game.Phase.OVER ? (g.endReason() != null ? g.endReason() : "banners") : null;
    return f;
  }
  /** Banners for objectives (camps, gates, the relic, Viking markers, units leaving by an edge, and hold objectives still
   *  held at the end; a Scout card's banner does not count), as the game over window's "Objective banners" row
   *  (report 213: St Albans' King's-hex banner was missing there). */
  static final Set<String> OBJECTIVE_KEYS = new HashSet<>(Arrays.asList("banner.camp", "banner.campPitched", "banner.gate", "banner.relic", "banner.marker", "banner.exit"));
  public static int objectiveBanners(Game g, Side s) {
    int n = 0;
    for (Msg m : g.bannerLog(s)) if (OBJECTIVE_KEYS.contains(m.key)) n++;
    if (g.turn() > 0) for (Map.Entry<Integer, Side> e : g.heldView().entrySet()) if (e.getValue() == s) n += g.scenario.holds.get(e.getKey()).banners;
    return Math.min(n, g.banners(s));
  }
  /** Leaders of side s lost to the enemy (each gave the enemy a banner; one evading off the battlefield is not lost). */
  public static int leadersLost(Game g, Side s) {
    int n = 0; Set<Integer> seen = new HashSet<>();
    for (Msg m : g.bannerLog(s.other())) if ("banner.piece".equals(m.key) && m.args.length > 0 && m.args[0] instanceof Msg.P) {
      Piece p = g.piece(((Msg.P) m.args[0]).id);
      if (p.isLeader() && p.side == s && seen.add(p.id)) n++;
    }
    return n;
  }
  /** Blocks lost: each unit's blocks at the start less its blocks now (none once eliminated). */
  public static int blocksLost(Game g, Side s) {
    int lost = 0;
    for (Piece p : g.pieces()) {
      if (p.side != s || p.isLeader()) continue;
      int was = p.startBlocks > 0 ? p.startBlocks : p.blocks, now = p.gone ? 0 : p.blocks;
      lost += Math.max(0, was - now);
    }
    return lost;
  }
  /** Per side {hits rolled, hits expected} over the rolls made for hits. */
  public static double[][] luck(Game g) {
    double[][] r = new double[2][2];
    for (Game.Roll x : g.rolls) {
      if (x.hits < 0 || x.hitFaces == null || x.hitFaces.isEmpty() || x.faces.isEmpty()) continue;
      int s = x.side == Side.TOP ? 0 : 1;
      r[s][0] += x.hits; r[s][1] += x.faces.size() * x.hitFaces.size() / 6.0;
    }
    return r;
  }
}
