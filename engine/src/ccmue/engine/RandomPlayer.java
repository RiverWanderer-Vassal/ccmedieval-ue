// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;

import ccmue.engine.Board.Hex;
import java.util.*;

/** Plays random legal actions (soak tests; a stand-in opponent until the AI exists). */
public final class RandomPlayer {
  private final Random r;
  public RandomPlayer(Random r) { this.r = r; }

  static int nearestEnemy(Game g, Hex h, Side s) {
    int best = 99;
    for (Piece e : g.pieces()) if (!e.gone && e.hex != null && e.side != s && !e.isLeader()) best = Math.min(best, Board.distance(h, e.hex));
    return best;
  }
  public Action choose(Game g) {
    Decision d = g.decision();
    switch (d.kind) {
      case PLAY_CARD: {
        Card c = d.cards.get(r.nextInt(d.cards.size()));
        if (c.scoutAlternative() && r.nextInt(3) == 0) return new Action(Action.Type.PLAY_CARD, c.name(), "SCOUT");
        return new Action(Action.Type.PLAY_CARD, c.name());
      }
      case SOLO_FLIP: return new Action(Action.Type.CHOOSE_CARD, d.options.get(r.nextInt(d.options.size())));
      case SOLO_KEEP: return new Action(Action.Type.CHOOSE_CARD, d.cards.get(r.nextInt(d.cards.size())).name());
      case SCOUT_PICK:
        if (d.options.contains("BANNER") && r.nextInt(3) == 0) return new Action(Action.Type.SPEND, "BANNER");
        return new Action(Action.Type.PLAY_CARD, d.cards.get(r.nextInt(d.cards.size())).name());
      case INSPIRE:
        if (d.options.isEmpty() || r.nextInt(3) == 0) return new Action(Action.Type.DECLINE);
        return new Action(Action.Type.INSPIRE, d.options.get(r.nextInt(d.options.size())));
      case END_ACTIONS: {
        if (d.pieces.isEmpty() || r.nextInt(3) != 0) return new Action(Action.Type.DECLINE);
        Piece l = g.piece(d.pieces.get(r.nextInt(d.pieces.size())));
        List<Hex> hs = new ArrayList<>(Moves.leaderDestinations(g, l, 5).keySet());
        return new Action(Action.Type.MOVE, String.valueOf(l.id), hs.get(r.nextInt(hs.size())).toString());
      }
      case BONUS_DIE: return d.canDecline && r.nextInt(2) == 0 ? new Action(Action.Type.DECLINE) : new Action(Action.Type.SPEND, d.options.get(r.nextInt(d.options.size())));   // (VIK12: the answer to a challenge cannot be declined)
      case AMBUSH:
        if (d.pieces.isEmpty() || r.nextInt(2) == 0) return new Action(Action.Type.DECLINE);   // (hidden hands: no Ambush in the seen hand)
        return new Action(Action.Type.SELECT_PIECE, String.valueOf(d.pieces.get(r.nextInt(d.pieces.size()))), r.nextInt(3) == 0 ? "BB" : "");
      case ORDER:
        if (d.options.contains("RALLY_ON_LEADER") && r.nextInt(4) == 0) {
          List<Piece> ls = Battlefield.rallyLeaders(g);
          return new Action(Action.Type.SPEND, "RALLY_ON_LEADER", String.valueOf(ls.get(r.nextInt(ls.size())).id));
        }
        if (d.options.contains("ORDER_LEADER") && r.nextInt(4) == 0) {   // BYZ04
          List<Piece> ls = Byzantine.leaderOrders(g);
          return new Action(Action.Type.SPEND, "ORDER_LEADER", String.valueOf(ls.get(r.nextInt(ls.size())).id));
        }
        if (d.options.contains("CAMP") && r.nextInt(3) == 0) {
          List<Piece> cs = Orders.campHosts(g);
          return new Action(Action.Type.SPEND, "CAMP", String.valueOf(cs.get(r.nextInt(cs.size())).id));
        }
        if (d.options.contains("ONE_UNIT") && r.nextInt(4) == 0) return new Action(Action.Type.SPEND, "ONE_UNIT");
        for (String o : d.options) if (o.startsWith("CALL:") && r.nextInt(3) == 0) { String[] w = o.split(":"); return new Action(Action.Type.SPEND, "CALL", w[1], w[2]); }
        if (d.pieces.isEmpty() || r.nextInt(12) == 0) return new Action(Action.Type.ORDERS_DONE);
        return new Action(Action.Type.ORDER, String.valueOf(d.pieces.get(r.nextInt(d.pieces.size()))));
      case MOVE: {
        if (r.nextInt(12) == 0) for (Piece q : g.pieces()) if (g.canUnorder(q)) return new Action(Action.Type.UNORDER, String.valueOf(q.id));   // take an order back now and then
        if (d.pieces.isEmpty() || r.nextInt(10) == 0) return new Action(Action.Type.MOVES_DONE);
        if (d.options.contains("RECALL") && r.nextInt(6) == 0) for (Piece q : g.pieces()) if (Moves.canRecall(g, q)) {
          List<Hex> rh = new ArrayList<>(Moves.recallDestinations(g, q).keySet());
          return new Action(Action.Type.MOVE, String.valueOf(q.id), rh.get(r.nextInt(rh.size())).toString(), "RECALL");
        }
        Piece p = g.piece(d.pieces.get(r.nextInt(d.pieces.size())));
        if (g.canExit(p) && r.nextInt(2) == 0) return new Action(Action.Type.MOVE, String.valueOf(p.id), "OFF");
        List<Hex> hs = new ArrayList<>(g.destinations(p).keySet());
        if (hs.isEmpty()) return new Action(Action.Type.MOVES_DONE);
        Hex pick = hs.get(r.nextInt(hs.size()));
        if (r.nextInt(4) != 0) {   // mostly close on the enemy, so that random games end
          int best = Integer.MAX_VALUE;
          for (Hex h : hs) { int dd = nearestEnemy(g, h, p.side); if (dd < best) { best = dd; pick = h; } }
        }
        return new Action(Action.Type.MOVE, String.valueOf(p.id), pick.toString());
      }
      case COMBAT: {
        List<Piece> must = new ArrayList<>();
        for (int id : d.pieces) { Piece p = g.piece(id); if (p.mustBattle && !p.battled) must.add(p); }
        for (String o : d.options) if (o.startsWith("DISMOUNT:") && r.nextInt(5) == 0) return new Action(Action.Type.SPEND, "DISMOUNT", o.substring(9));
        for (String o : d.options) if (o.startsWith("MOUNT:") && r.nextInt(3) == 0) return new Action(Action.Type.SPEND, "MOUNT", o.substring(6));
        for (String o : d.options) if (o.startsWith("WAGONCAMP:") && r.nextInt(2) == 0) return new Action(Action.Type.SPEND, "WAGONCAMP", o.substring(10));
        if (d.canDecline && r.nextInt(4) == 0) return new Action(Action.Type.DECLINE);   // Darken the Sky: the second shot given up
        if (must.isEmpty() && (d.pieces.isEmpty() || r.nextInt(20) == 0)) return new Action(Action.Type.COMBAT_DONE);
        Piece p = must.isEmpty() ? g.piece(d.pieces.get(r.nextInt(d.pieces.size()))) : must.get(0);
        List<Hex> ts = g.targets(p);
        Hex t = ts.get(r.nextInt(ts.size()));
        String extra = "";
        if (r.nextInt(4) == 0) extra = Board.distance(p.hex, t) > 1 ? "SHOWER" : "BB";
        if (extra.equals("BB") && !g.canBattlefield(p.side, Inspired.Battlefield.BATTLE_BONUS)) extra = "";
        if (extra.equals("SHOWER") && !g.canBattlefield(p.side, Inspired.Battlefield.SHOWER_SHOOTING)) extra = "";
        return extra.isEmpty() ? new Action(Action.Type.ATTACK, String.valueOf(p.id), t.toString()) : new Action(Action.Type.ATTACK, String.valueOf(p.id), t.toString(), extra);
      }
      case RESPOND: return new Action(Action.Type.RESPOND, d.options.get(r.nextInt(d.options.size())));
      case IGNORE_FLAGS:
        if (d.options.contains("BRAVERY") && r.nextInt(2) == 0) return new Action(Action.Type.IGNORE_FLAGS, String.valueOf(d.max + 1), "BRAVERY");
        return new Action(Action.Type.IGNORE_FLAGS, String.valueOf(d.min + r.nextInt(d.max - d.min + 1)));
      case RETREAT: case EVADE: return new Action(Action.Type.RETREAT, d.hexes.get(r.nextInt(d.hexes.size())).toString());
      case LEADER_RETREAT: {
        int n = d.hexes.size() + d.options.size(); int i = r.nextInt(n);
        return new Action(Action.Type.LEADER_RETREAT, i < d.hexes.size() ? d.hexes.get(i).toString() : d.options.get(i - d.hexes.size()));
      }
      case ADVANCE:
        if (r.nextInt(4) == 0) return new Action(Action.Type.DECLINE);
        return new Action(Action.Type.ADVANCE, d.hexes.get(r.nextInt(d.hexes.size())).toString());
      case BONUS_ATTACK:
        if (r.nextInt(4) == 0) return new Action(Action.Type.DECLINE);
        return new Action(Action.Type.BONUS_ATTACK, d.hexes.get(r.nextInt(d.hexes.size())).toString());
      case LEADER_CHECK: return new Action(Action.Type.ROLL);
      case SELECT_PIECE:
        if (d.options.contains("NEW_LEADER") && r.nextInt(2) == 0) for (Piece q : g.pieces()) if (!q.gone && !q.isLeader() && q.side == d.side && q.ordered && q.hex != null && g.attachedLeader(q) == null)
          return new Action(Action.Type.SELECT_PIECE, "NEW_LEADER", String.valueOf(q.id));
        if (d.pieces.isEmpty() || r.nextInt(5) == 0) return new Action(Action.Type.DECLINE);
        return new Action(Action.Type.SELECT_PIECE, String.valueOf(d.pieces.get(r.nextInt(d.pieces.size()))));
      default: return null;
    }
  }
}
