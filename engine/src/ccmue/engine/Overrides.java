// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Board.Hex;

/**
 * Umpire overrides: anything the rules engine would not allow, logged as an override (with a connected opponent's
 * agreement, handled by the client). OVERRIDE|BLOCKS|id|n, OVERRIDE|PLACE|id|c,r, OVERRIDE|REMOVE|id, OVERRIDE|BANNERS|SIDE|n; from an imported classic log also BACK|id|c,r, SWAPC|SIDE|give|take and
 * UNUSED|SIDE|dice|target|why.
 */
final class Overrides {
  private Overrides() {}
  static void apply(Game g, Action a) {
    String k = a.arg(0);
    g.overrides++;
    switch (k) {
      case "BLOCKS": { Piece p = g.piece(Integer.parseInt(a.arg(1))); int n = Integer.parseInt(a.arg(2)); g.need(!p.isLeader() && n >= 1 && n <= Math.max(p.kind.blocks, p.startBlocks), "err.override"); p.blocks = n; g.log("log.overrideBlocks", Msg.p(p), n); break; }
      case "PLACE": { Piece p = g.piece(Integer.parseInt(a.arg(1))); Hex h = Board.parse(a.arg(2)); g.need(g.board.onBoard(h), "err.override"); p.hex = h; p.gone = false; g.log("log.overridePlace", Msg.p(p), h); break; }
      case "REMOVE": { Piece p = g.piece(Integer.parseInt(a.arg(1))); g.removeNoBanner(p, "log.overrideRemove"); break; }
      // hand corrections (core PlayFlow.correction, v0.143.0; standard "Hand corrections", as CCN #167): a card drawn into a
      // hand, or one discarded from it at random, logged (never with hidden hands: the service holds the deck)
      case "DRAW": { Side s = Side.valueOf(a.arg(1)); g.need(!g.hiddenHands(), "err.override"); g.hands.get(s).add(g.drawCard(s)); g.log("log.correctDraw", s); break; }
      case "DISCARD": { Side s = Side.valueOf(a.arg(1)); g.need(!g.hiddenHands() && !g.hands.get(s).isEmpty(), "err.override"); Card c = g.hands.get(s).remove(g.rand(g.hands.get(s).size())); g.discard.add(c); g.log("log.correctDiscard", s); break; }
      case "BANNERS": { Side s = Side.valueOf(a.arg(1)); int n = Integer.parseInt(a.arg(2)); g.banners.put(s, n); g.log("log.overrideBanners", s, n); g.checkVictory(); break; }
      // a classic module's imported log (ccmue.legacy.ClassicReplay, from CCA's V4Replay): what its players did that the
      // rules did not give, put right so the battlefield is the log's
      case "BACK": {   // a lost piece brought back to a hex, a unit at full strength
        Piece p = g.piece(Integer.parseInt(a.arg(1))); Hex h = Board.parse(a.arg(2));
        g.need(p.gone && g.board.onBoard(h) && !g.occupied(h) || p.isLeader() && p.gone && g.board.onBoard(h) && g.leaderAt(h) == null, "err.override");
        p.gone = false; p.hex = h; if (!p.isLeader()) p.blocks = Math.max(p.kind.blocks, p.startBlocks); g.log("log.manualBack", Msg.p(p), h); break;
      }
      case "SWAPC": {   // a card the log played that the hand does not hold: a hand card goes back to the deck for it
        Side s = Side.valueOf(a.arg(1)); Card give = Card.valueOf(a.arg(2)), take = Card.valueOf(a.arg(3));
        g.need(!g.hiddenHands(), "err.override");
        g.need(g.hands.get(s).contains(give) && (g.deck.contains(take) || g.discard.contains(take)), "err.override");
        g.hands.get(s).remove(give); if (!g.deck.remove(take)) g.discard.remove(take);
        g.deck.add(give); g.hands.get(s).add(take); g.log("log.manualSwap", s, give, take); break;
      }
      case "UNUSED": {   // a roll no attack by the rules could have made: only said, nothing changes
        Side s = Side.valueOf(a.arg(1)); int n = Integer.parseInt(a.arg(2)); Piece t = a.args.size() > 4 && Integer.parseInt(a.arg(3)) > 0 ? g.piece(Integer.parseInt(a.arg(3))) : null;
        g.need(n >= 1 && n <= 12, "err.override");
        if (t != null) g.log("log.overrideUnusedAt", s, n, Msg.p(t)); else g.log("log.overrideUnused", s, n);
        break;
      }
      default: throw g.err("err.override");
    }
  }
}
