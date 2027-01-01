// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Board.Hex;

/**
 * Umpire overrides: anything the rules engine would not allow, logged as an override (with a connected opponent's
 * agreement, handled by the client). OVERRIDE|BLOCKS|id|n, OVERRIDE|PLACE|id|c,r, OVERRIDE|REMOVE|id, OVERRIDE|BANNERS|SIDE|n; from an imported classic log also BACK|id|c,r, SWAPC|SIDE|give|take and
 * UNUSED|SIDE|dice|target|why.
 * Manual (the rules off; from CCA UE #32): OVERRIDE|MANUAL|SIDE or ALL|1 (on), 2 (on, Supervised) or 0 (back to the
 * rules)|reason[|STAND or TURN:<side>]; in Manual a side's changes are made at once as overrides with "Manual" as their
 * reason, without the opponent's agreement: ORDER|id|1/0, ROLL|n[|attacker|target], DRAWC|SIDE, TAKEDISC|SIDE|card,
 * DISCARDR|SIDE among them.
 */
final class Overrides {
  private Overrides() {}
  /** Manual on or off for one army or (ALL) the whole table; off only after the return check of each, play going on
   *  as it stands (STAND) or, with a battle half fought, from the start of a side's turn (TURN:<side>). */
  static void manual(Game g, Action a) {
    boolean all = "ALL".equals(a.arg(1));
    java.util.List<Side> sides = all ? java.util.Arrays.asList(Side.values()) : java.util.Collections.singletonList(Side.valueOf(a.arg(1)));
    String mode = a.arg(2);
    if (mode == null || !(mode.equals("0") || mode.equals("1") || mode.equals("2"))) throw g.err("err.override");
    boolean on = !"0".equals(mode);
    String why = a.args.size() > 3 ? a.arg(3) : "";
    if (on) {
      boolean any = false;
      for (Side s : sides) if (!g.manual.contains(s)) { any = true; g.manual.add(s); g.manualFrom.put(s, g.historySize() + 1); if ("2".equals(mode)) g.supervised.add(s); }
      g.need(any, "err.notLegalNow");
    } else {
      boolean any = false;
      for (Side s : sides) if (g.manual.contains(s)) { any = true; g.need(g.returnCheck(s).isEmpty(), "err.returnCheck"); }
      g.need(any, "err.notLegalNow");
      String at = a.args.size() > 4 ? a.arg(4) : "STAND";
      if (!(at.equals("STAND") || at.equals("TURN:TOP") || at.equals("TURN:BOTTOM"))) throw g.err("err.override");
      for (Side s : sides) {
        if (!g.manual.contains(s)) continue;
        Integer from = g.manualFrom.remove(s); g.manual.remove(s); g.supervised.remove(s);
        if (from != null) { g.manualSpans.add(new int[] { from, g.historySize() + 1 }); g.log("log.manualSpan", s, from, g.historySize() + 1); }
      }
      if (at.startsWith("TURN:")) { g.need(g.manual.isEmpty(), "err.notLegalNow"); g.resumeTurn(Side.valueOf(at.substring(5))); }
      else g.need(g.procs.isEmpty() || !g.manual.isEmpty(), "err.halfBattle");   // as it stands: not with a battle half fought
    }
    g.overrides--;   // switching is not itself a change to the game
    if (all) g.log(on ? ("2".equals(mode) ? "log.manualAllOnSupervised" : "log.manualAllOn") : "log.manualAllOff", why);
    else g.log(on ? ("2".equals(mode) ? "log.manualOnSupervised" : "log.manualOn") : "log.manualOff", sides.get(0), why);
  }
  static void apply(Game g, Action a) {
    String k = a.arg(0);
    if (k == null) throw g.err("err.override");
    g.overrides++;
    switch (k) {
      case "CATCHUP": {   // the side whose turn has just ended completes what its last card still allowed (CatchUp): OVERRIDE|CATCHUP|reason
        g.need(CatchUp.available(g), "err.notLegalNow");
        CatchUp.start(g, a.args.size() > 1 ? a.arg(a.args.size() - 1) : "");
        break;
      }
      case "BLOCKS": { Piece p = g.piece(Integer.parseInt(a.arg(1))); int n = Integer.parseInt(a.arg(2)); g.need(!p.isLeader() && n >= 1 && n <= Math.max(p.kind.blocks, p.startBlocks), "err.override"); p.blocks = n; g.log("log.overrideBlocks", Msg.p(p), n); break; }
      case "PLACE": { Piece p = g.piece(Integer.parseInt(a.arg(1))); Hex h = Board.parse(a.arg(2)); g.need(g.board.onBoard(h), "err.override"); Hex from = p.hex; p.hex = h; p.gone = false; g.log("log.overridePlace", Msg.p(p), h);
        if (g.supervised(p.side)) {   // the rules monitor (Supervised Manual): could the piece have got there?
          int reach = p.isLeader() ? 3 : p.kind.move;
          g.log(from != null && Board.distance(from, h) <= reach ? "log.monitorMoveOk" : "log.monitorMoveNo", Msg.p(p), h);
        }
        break; }
      case "REMOVE": { Piece p = g.piece(Integer.parseInt(a.arg(1))); g.removeNoBanner(p, "log.overrideRemove"); break; }
      // hand corrections (core PlayFlow.correction, v0.143.0; standard "Hand corrections", as CCN #167): a card drawn into a
      // hand, or one discarded from it at random, logged (never with hidden hands: the service holds the deck)
      case "DRAW": { Side s = Side.valueOf(a.arg(1)); g.need(g.solo == null && !g.hiddenHands(), "err.override"); g.hands.get(s).add(g.drawCard(s)); g.log("log.correctDraw", s); break; }
      case "DISCARD": { Side s = Side.valueOf(a.arg(1)); g.need(g.solo == null && !g.hiddenHands() && !g.hands.get(s).isEmpty(), "err.override"); Card c = g.hands.get(s).remove(g.rand(g.hands.get(s).size())); g.discard.add(c); g.log("log.correctDiscard", s); break; }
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
        g.need(g.solo == null && !g.hiddenHands(), "err.override");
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
      case "MANUAL": manual(g, a); break;
      case "ORDER": { Piece p = g.piece(Integer.parseInt(a.arg(1))); boolean on = "1".equals(a.arg(2)); p.ordered = on; g.log(on ? "log.manualOrder" : "log.manualUnorder", Msg.p(p)); break; }
      case "ROLL": {   // n dice by hand, through the module's dice (secured as any roll); at a target: its hits and flags counted
        int n = Integer.parseInt(a.arg(1)); g.need(n >= 1 && n <= 16, "err.override");
        Piece at = a.args.size() > 3 && !a.arg(2).equals("-") ? g.piece(Integer.parseInt(a.arg(2))) : null, d = at != null ? g.piece(Integer.parseInt(a.arg(3))) : null;
        java.util.List<Types.Face> faces = g.rollDice(n);
        Game.Roll r = g.showRoll(at != null ? at.side : g.active(), Msg.of("ov.manualRoll"), faces, d == null ? -1 : d.id);
        if (d != null) {
          boolean close = at.hex != null && d.hex != null && Board.distance(at.hex, d.hex) <= 1;
          int hits = 0, flags = 0;
          for (Types.Face f : faces) {
            if (f == Types.Face.FLAG) flags++;
            else if (d.isLeader() ? f == Types.Face.LEADER : (f.weight() != null && f.weight() == d.kind.weight) || (close && f == Types.Face.SWORD)) hits++;
          }
          r.hits = hits; r.flags = flags;
          if (g.supervised(at.side)) { int rules = Combat.diceByRules(g, at, d); g.log(rules == n ? "log.monitorDiceOk" : "log.monitorDiceNo", n, rules); }
          g.log("log.manualRollAt", Msg.p(at), Msg.dice(faces), Msg.p(d), hits, flags);
        } else g.log("log.manualRoll", n, Msg.dice(faces));
        break;
      }
      case "DRAWC": { Side s = Side.valueOf(a.arg(1)); g.need(g.solo == null && !g.hiddenHands(), "err.override"); g.hands.get(s).add(g.drawCard(s)); g.log("log.manualDraw", s); break; }
      case "TAKEDISC": { Side s = Side.valueOf(a.arg(1)); Card c = Card.valueOf(a.arg(2)); g.need(g.solo == null && !g.hiddenHands() && g.discard.remove(c), "err.override"); g.hands.get(s).add(c); g.log("log.manualTake", s, c); break; }
      case "DISCARDR": { Side s = Side.valueOf(a.arg(1)); java.util.List<Card> h = g.hands.get(s); g.need(g.solo == null && !h.isEmpty() && !g.hiddenHands(), "err.override"); Card c = h.remove(g.rand(h.size())); g.discard.add(c); g.log("log.manualDiscardRandom", s, c); break; }
      default: throw g.err("err.override");
    }
  }
}
