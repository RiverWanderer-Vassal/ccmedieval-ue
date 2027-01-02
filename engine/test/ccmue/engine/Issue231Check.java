// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Msg;
import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/**
 * Tester report, vassal-module-issues #231 (Utus River, 0.0.173), replayed from the game's own record
 * (Issue231Check.history: its first 327 steps, the seeds as played).
 *  1. Command: after Order Light Troops is played the card icon's number stays the side's Command (5), not the 4 cards
 *     left in hand, and the card gives 5 orders ("For each Command card you have, including this card").
 *  2. Darken the Sky (games with DARKEN_PAIRS, as Ancients' DS2): after a unit's first shot it fires its second or
 *     gives it up (DECLINE, logged) before any other unit battles. Games without the option (0.0.173 and before)
 *     replay as they were played.
 *   java -cp <classes> ccmue.engine.Issue231Check engine/src/ccmue/scenarios/001.txt
 */
public final class Issue231Check {
  static int fails;
  static void check(boolean ok, String what) { if (!ok) fails++; System.out.println((ok ? "ok   " : "FAIL ") + what); }

  public static void main(String[] a) throws Exception {
    Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(a.length > 0 ? a[0] : "engine/src/ccmue/scenarios/001.txt")), "UTF-8"));
    List<String> h = Files.readAllLines(Paths.get("engine/test/ccmue/engine/Issue231Check.history"));
    Side hun = Side.TOP;

    // 1. Command after Order Light Troops
    Game g = Game.replay(sc, h.subList(0, 1));
    check(g.commandSize(hun) == 5, "Command 5 before the card is played (" + g.commandSize(hun) + ")");
    g = Game.replay(sc, h.subList(0, 2));
    check(g.hand(hun).size() == 4, "4 cards left in hand once Order Light Troops is played");
    check(g.commandSize(hun) == 5, "the card icon still shows Command 5 (" + g.commandSize(hun) + ")");
    check(g.decision().max == 5, "Order Light Troops gives 5 orders (" + g.decision().max + ")");
    g = Game.replay(sc, h.subList(0, 6));
    check(g.decision().max == 1 && g.decision().pieces.contains(20), "after 4 orders one is left and the Light Cavalry unit may take it");
    g.apply(new Action(Action.Type.ORDER, "20"));
    check(g.piece(20).ordered, "the fifth unit is ordered by the rules");

    // 2. Darken the Sky, steps 321-327: played, four ordered, the Medium Bow Cavalry unit (7) fires twice
    List<String> old = h.subList(0, 326);   // up to its first shot
    Game o = Game.replay(sc, old);
    check(o.darkenPending() == null, "0.0.173 game: no pair rule (replays as played)");
    o.apply(Action.decode(h.get(326)));
    check(o.piece(7).fires == 2, "0.0.173 game: the second shot replays");

    List<String> nw = new ArrayList<>(old); nw.set(0, h.get(0).replace("|COMBAT_ENDS|", "|COMBAT_ENDS|DARKEN_PAIRS|"));
    Game n = Game.replay(sc, nw);
    check(n.darkenPending() != null && n.darkenPending().id == 7, "after its first shot the Medium Bow Cavalry unit's second comes next");
    check("prompt.darkenSecond".equals(n.decision().msg.key), "the prompt says so (" + n.decision().msg.key + ")");
    Game n2 = n.copy();
    n2.apply(Action.decode(h.get(326)));
    check(n2.piece(7).fires == 2 && n2.darkenPending() == null, "its second shot taken: nothing pending");
    check(n.decision().pieces.equals(Collections.singletonList(7)) && n.decision().canDecline, "only its second shot is offered, or give it up");
    boolean refused = false; try { n.copy().apply(new Action(Action.Type.ATTACK, "16", "10,8")); } catch (RuntimeException ex) { refused = true; }
    check(refused, "another unit may not battle first");
    check("rule.darkenSecond".equals(Combat.whyNoBattle(n, n.piece(16))), "a click on another unit says why");
    int logAt = n.logMsgs().size();
    n.apply(new Action(Action.Type.DECLINE));
    boolean forgo = false; for (Msg m : n.logMsgs().subList(logAt, n.logMsgs().size())) if ("log.darkenForgoes".equals(m.key)) forgo = true;
    check(forgo, "giving the second shot up is logged");
    check(!Combat.canBattle(n, n.piece(7)) && n.darkenPending() == null, "the Medium Bow Cavalry unit may not fire again");
    check(n.decision().pieces.contains(16), "then the other units may battle");
    n.apply(new Action(Action.Type.ATTACK, "16", "10,8"));
    check(n.piece(16).fires == 1, "the next unit fires");
    HeuristicBot hb = new HeuristicBot();
    Game b = Game.replay(sc, nw); Action ba = hb.choose(b, new Random(1));
    check(ba != null && (ba.type == Action.Type.DECLINE || (ba.type == Action.Type.ATTACK && "7".equals(ba.arg(0)))), "Varrobot fires the second shot or gives it up (" + ba + ")");
    check(Game.startAction(Collections.emptySet()).args.contains("DARKEN_PAIRS"), "new games start with DARKEN_PAIRS");

    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    if (fails > 0) System.exit(1);
  }
}
