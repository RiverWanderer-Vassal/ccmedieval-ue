// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import java.nio.file.*;
import java.util.*;

/** Random-game soak: every scenario given, N games each; invariants checked after every action; replays must match. */
public final class Soak {
  public static void main(String[] a) throws Exception {
    int games = Integer.parseInt(a[0]); int fails = 0, total = 0, skipped = 0;
    Map<String, int[]> results = new TreeMap<>();
    Map<String, Integer> hits = new TreeMap<>();
    for (int i = 1; i < a.length; i++) {
      if (System.getProperty("only") != null && !a[i].contains(System.getProperty("only"))) continue;   // one scenario, with the seeds it has in the whole list
      if (a[i].endsWith(".notes.txt") || a[i].contains("tournaments")) continue;   // scenario notes, not scenarios (tools/tests.txt passes *.txt)
      Scenario sc = Scenario.parse(new String(Files.readAllBytes(Paths.get(a[i])), "UTF-8"));
      if (!sc.ready() && !"1".equals(System.getProperty("all"))) { skipped++; continue; }
      for (int k = 0; k < games; k++) {
        total++;
        Random r = new Random(k * 7919L + i);
        Game g = new Game(sc, r);
        RandomPlayer pl = new RandomPlayer(r);
        try {
          String op = System.getProperty("opts");   // e.g. -Dopts=CONFIRM_ROLLS
          if (op != null) g.start(new TreeSet<>(Arrays.asList(op.split(",")))); else g.start();
          int steps = 0, rejects = 0;
          while (g.phase() != Game.Phase.OVER && steps < 20000) {
            if (g.catchUpSide() != null && r.nextInt(3) == 0 && System.getProperty("nocu") == null) {   // Catch-up now and then (CatchUp): it must start, play out and replay
              g.apply(new Action(Action.Type.OVERRIDE, "CATCHUP", "soak")); catchUps++; steps++; check(g); continue;
            }
            Action x = pl.choose(g);
            if (x == null) throw new IllegalStateException("no random action for " + g.decision());
            try { g.apply(x); rejects = 0; }
            catch (IllegalArgumentException e) { if (++rejects > 200) throw new IllegalStateException("stuck: " + g.procs + " " + g.decision() + " last " + x + " -> " + e.getMessage()); continue; }
            steps++; if (System.getProperty("rej") != null && steps % 200 == 0) System.out.println("STEP " + steps + " turn " + g.turn() + " " + g.decision().kind + " hist " + g.historySize());
            check(g);
          }
          if (g.phase() != Game.Phase.OVER) {
            // banners only for objectives (MS05): random play rarely reaches them, so an endless game is no fault; its replay is still checked
            if (!sc.option("OBJECTIVES_ONLY")) throw new IllegalStateException("did not finish in " + steps + " steps (turn " + g.turn() + ", " + g.decision() + ")");
            unfinished++;
            Game rep = Game.replay(sc, g.encodedHistory());
            if (!rep.log().equals(g.log())) throw new IllegalStateException("replay differs");
            continue;
          }
          String gp = System.getProperty("grep");
          if (gp != null) for (String l : g.log()) for (String kw : gp.split(",")) if (l.contains(kw)) hits.merge(sc.code + " '" + kw + "'", 1, Integer::sum);
          for (Msg lm : g.logMsgs()) if ("log.autoIgnore".equals(lm.key)) autoIgnored++;
          Game rep = Game.replay(sc, g.encodedHistory());
          if (!rep.log().equals(g.log())) throw new IllegalStateException("replay differs");
          int[] res = results.computeIfAbsent(sc.code, x -> new int[3]);
          res[g.isDraw() ? 2 : g.winner() == Side.TOP ? 0 : 1]++;
        } catch (Throwable e) {
          fails++;
          System.out.println("FAIL " + sc.code + " game " + k + ": " + e);
          if (fails <= 3) { e.printStackTrace(System.out); List<String> l = g.log(); for (int j = Math.max(0, l.size() - Integer.getInteger("tail", 25)); j < l.size(); j++) System.out.println("   " + l.get(j)); System.out.println("   decision: " + g.decision());
            if (System.getProperty("leaders") != null) for (Piece p : g.pieces) if (p.isLeader() && !p.gone) System.out.println("   LEADER " + p + " " + p.hex + " ordered=" + p.ordered + " detached=" + p.detached + " moved=" + p.moved); }
        }
      }
    }
    for (Map.Entry<String, int[]> e : results.entrySet()) System.out.println(e.getKey() + ": top " + e.getValue()[0] + ", bottom " + e.getValue()[1] + ", draw " + e.getValue()[2]);
    for (Map.Entry<String, Integer> e : hits.entrySet()) System.out.println("  log " + e.getKey() + ": " + e.getValue());
    System.out.println("Catch-ups played: " + catchUps);
    System.out.println("Scenarios not yet ready (TODOs): " + skipped);
    System.out.println("flags ignored without asking (retreat blocked): " + autoIgnored);
    if (unfinished > 0) System.out.println("unfinished objectives-only games (replays checked): " + unfinished);
    System.out.println("asked for more flags after the automatic ones: " + askedForMore);
    System.out.println(fails == 0 ? "ALL " + total + " GAMES OK\nALL OK" : fails + " of " + total + " FAILED");
    if (fails > 0) System.exit(1);
  }
  static int autoIgnored, unfinished, askedForMore, catchUps;
  static void check(Game g) {
    Decision dq = g.decision();   // flags never asked about where ignoring all is allowed and the retreat would cost a block (AUTO_IGNORE)
    if (dq != null && dq.kind == Decision.Kind.IGNORE_FLAGS && g.option(Combat.AUTO_IGNORE) && !Combat.offMap(g, g.piece(dq.subject)) && dq.msg != null && dq.msg.args.length > 1 && dq.msg.args[1] instanceof Integer) {
      Piece u = g.piece(dq.subject); int fl = (Integer) dq.msg.args[1], need = fl * u.retreat();
      boolean braveryMatters = dq.options.contains("BRAVERY") && dq.max < fl;   // core FlagIgnore: a card could change it
      if (dq.max > 0 && !braveryMatters && Combat.reach(g, u, u.hex, need) < need) throw new IllegalStateException("asked to ignore flags with a blocked retreat: " + u);
    }
    if (dq != null && dq.kind == Decision.Kind.IGNORE_FLAGS && g.option(Combat.FEWEST_IGNORE) && dq.min == 0 && !g.steering && !Combat.offMap(g, g.piece(dq.subject)) && dq.msg != null && dq.msg.args.length > 1 && dq.msg.args[1] instanceof Integer) {
      Piece u = g.piece(dq.subject); int fl = (Integer) dq.msg.args[1];   // Mark's ruling: asked only where ignoring saves no block
      boolean bravery = dq.options.contains("BRAVERY");
      if (dq.max > 0 && !bravery) {
        int need0 = fl * u.retreat(), lost0 = Math.min(u.blocks, need0 - Combat.reach(g, u, u.hex, need0));
        for (int k = 1; k <= dq.max; k++) { int need = (fl - k) * u.retreat(), lost = need <= 0 ? 0 : Math.min(u.blocks, need - Combat.reach(g, u, u.hex, need)); if (lost < lost0) throw new IllegalStateException("asked to ignore flags where ignoring " + k + " saves a block: " + u); }
      }
    }
    if (dq != null && dq.kind == Decision.Kind.IGNORE_FLAGS && dq.min > 0) { askedForMore++; if (dq.max <= dq.min && !dq.options.contains("BRAVERY")) throw new IllegalStateException("asked with nothing more to ignore: " + dq); }
    for (Piece p : g.pieces()) {   // the way each piece went (core standard "Moves along a legal route"): hex by hex, to where it is
      List<Board.Hex> r = g.route(p.id);
      if (r == null || p.gone || p.hex == null) continue;
      for (int i = 1; i < r.size(); i++) if (!g.board.adjacent(r.get(i - 1), r.get(i))) throw new IllegalStateException("route jumps " + r.get(i - 1) + " to " + r.get(i) + " for " + p + ": " + r);
      if (!r.get(r.size() - 1).equals(p.hex)) throw new IllegalStateException("route ends at " + r.get(r.size() - 1) + " not " + p.hex + " for " + p + ": " + r);
    }
    Set<Object> units = new HashSet<>(); Set<Board.Hex> leaders = new HashSet<>();
    for (Piece p : g.pieces()) {
      if (p.gone || (p.hex == null && p.reserve != null)) continue;
      if (p.hex == null || !g.board.onBoard(p.hex)) throw new IllegalStateException("off board " + p);
      if (g.board.impassable(p.hex) && !Moves.wall(g, p.hex) && !Moves.fleet(g, p) && !Walaja.waiting(g, p)) throw new IllegalStateException("on impassable " + p);
      if (Moves.wall(g, p.hex) && !p.isLeader() && p.kind.mounted()) throw new IllegalStateException("cavalry on a wall " + p);
      if (p.isLeader()) { if (!p.royal && !leaders.add(p.hex)) throw new IllegalStateException("two leaders " + p.hex); }
      else { if (!units.add(p.kind == Types.Kind.WAGON ? "W" + p.hex : p.hex)) throw new IllegalStateException("two units " + p.hex); if (p.blocks < 1 || p.blocks > p.startBlocks) throw new IllegalStateException("blocks " + p); }
    }
  }
}
