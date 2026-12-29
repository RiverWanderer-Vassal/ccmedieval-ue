// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Types.*;
import java.util.*;

/**
 * Norse invasions of England (Community scenarios VIK01-14, commandsandcolors.net). Most of the series' rules are
 * switches elsewhere: Boar's Snout (Modes.boarsSnout), Shield Wall (Game.ShieldWall), auxilia battling back with an
 * extra die (Combat, AUX_BATTLEBACK:SIDE), tokens on Battlefield Actions only (Orders.inspireOptions, IA_BATTLEFIELD_ONLY:SIDE),
 * pieces worth 2 banners (worth=2), Hastein's family (leader keyword family), banner markers (bannermarker:).
 * Here: the Personal Combat of the Battle of the Holme (VIK12, option PERSONAL_COMBAT).
 */
final class Norse {
  private Norse() {}

  /** VIK12: a unit with a leader Close Combats a unit with a leader: either player may declare a personal challenge. */
  static boolean duelApplies(Game g, Combat.Strike s, Piece a, Piece d) {
    if (!g.scenario.option("PERSONAL_COMBAT") || d.isLeader() || a.isLeader()) return false;
    if (s.type != Combat.Strike.Type.CLOSE && s.type != Combat.Strike.Type.BONUS) return false;
    return a.side == g.active && g.attachedLeader(a) != null && g.attachedLeader(d) != null;
  }

  /**
   * Personal Combat (VIK12): the attacker may declare a challenge first, then the defender. Each leader rolls 1 die plus
   * 1 for each Inspired Action token its side spends on it (any number, outside the usual one a turn); both roll at once
   * and a helmet kills the opposing leader: either, both or neither may die. The units then battle as usual.
   * Decisions: BONUS_DIE with options DUEL:k (k tokens); DECLINE = no challenge (the answering side cannot decline).
   */
  static final class Duel implements Game.Proc {
    final int al, dl; int stage, bidA = -1, bidD = -1; Side challenger;
    Duel(Piece aLeader, Piece dLeader) { al = aLeader.id; dl = dLeader.id; }
    @Override public Decision run(Game g) {
      Piece a = g.piece(al), d = g.piece(dl);
      if (a.gone || d.gone) return null;
      if (stage == 0) return ask(g, a.side, a, d, true);
      if (stage == 1) return ask(g, d.side, d, a, true);
      if (stage == 2) return bidA < 0 ? ask(g, a.side, a, d, false) : bidD < 0 ? ask(g, d.side, d, a, false) : resolve(g, a, d);
      return null;
    }
    private Decision ask(Game g, Side s, Piece own, Piece other, boolean declare) {
      Decision dd = g.dec(Decision.Kind.BONUS_DIE, s, declare ? "prompt.duel" : "prompt.duelAnswer", Msg.p(own), Msg.p(other));
      for (int i = 0; i <= g.tokens(s); i++) dd.options.add("DUEL:" + i);
      dd.canDecline = declare; dd.subject = own.id;
      return dd;
    }
    @Override public boolean accept(Game g, Action x) {
      Piece a = g.piece(al), d = g.piece(dl);
      Side s = g.decision.side;
      if (x.type == Action.Type.DECLINE) {
        if (stage == 0) { stage = 1; return true; }
        if (stage == 1) { g.log("log.noDuel"); stage = 9; return true; }
        return false;
      }
      if (x.type != Action.Type.SPEND || x.arg(0) == null || !x.arg(0).startsWith("DUEL:")) return false;
      int k = Integer.parseInt(x.arg(0).substring(5));
      if (k < 0 || k > g.tokens(s)) return false;
      if (s == a.side) bidA = k; else bidD = k;
      if (stage < 2) { challenger = s; g.log("log.duelDeclared", Msg.p(s == a.side ? a : d), Msg.p(s == a.side ? d : a)); }
      stage = 2;
      return true;
    }
    private Decision resolve(Game g, Piece a, Piece d) {
      stage = 9;
      pay(g, a.side, bidA); pay(g, d.side, bidD);
      List<Face> fa = g.rollDice(1 + bidA), fd = g.rollDice(1 + bidD);
      boolean killD = fa.contains(Face.LEADER), killA = fd.contains(Face.LEADER);
      show(g, a, d, fa, killD); show(g, d, a, fd, killA);
      g.log("log.duelRolls", Msg.p(a), Msg.dice(fa), Msg.p(d), Msg.dice(fd));
      if (killD) g.eliminate(d, null);
      if (killA && g.phase != Game.Phase.OVER) g.eliminate(a, null);
      if (!killA && !killD) g.log("log.duelNone");
      return null;
    }
    private static void show(Game g, Piece who, Piece target, List<Face> f, boolean kill) {
      Game.Roll r = g.showRoll(who.side, Msg.of("roll.duel", Msg.p(who), Msg.p(target)), f, target.id);
      r.hitsOn(EnumSet.of(Face.LEADER));
      r.result = Msg.of(kill ? "result.leaderHit" : "result.leaderMissed");
    }
    private static void pay(Game g, Side s, int n) {
      if (n <= 0) return;
      g.tokens.put(s, g.tokens.get(s) - n);
      g.log("log.duelPays", s, n, g.tokens.get(s));
    }
  }
}
