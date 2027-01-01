// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Board.*;
import ccmue.engine.Game.Phase;
import ccmue.engine.Modes.Mode;
import ccmue.engine.Types.*;
import java.util.*;

/** Movement (rule book, Phase 3 and Terrain; Expansion #1, Cavalry Interpenetrate). Each ordered piece makes one move. */
final class Moves {
  private Moves() {}

  static void begin(Game g) {
    g.phase = Phase.MOVE;
    boolean any = false;
    for (Piece p : g.pieces) if (!p.gone && p.side == g.active && (p.ordered || p.detached) && !Modes.noMove(Modes.mode(g, p))) any = true;
    if (!any) { Combat.begin(g); return; }
    decision(g);
  }

  static void decision(Game g) {
    boolean second = g.phase == Phase.MOVE2;
    g.decision = g.dec(Decision.Kind.MOVE, g.active, second ? "prompt.move2" : "prompt.move", g.active);
    for (Piece p : g.pieces) if (!p.gone && p.side == g.active && canMove(g, p) && (!destinations(g, p).isEmpty() || canExit(g, p))) g.decision.pieces.add(p.id);
    if (!second && g.canBattlefield(g.active, Inspired.Battlefield.RECALL) || g.recallLeft > 0)
      for (Piece p : g.units(g.active)) if (canRecall(g, p)) { g.decision.options.add("RECALL"); break; }
    if (!second && !g.decision.options.contains("RECALL") && g.waived(g.active, () -> g.canBattlefield(g.active, Inspired.Battlefield.RECALL)))
      for (Piece p : g.units(g.active)) if (canRecall(g, p)) { g.decision.spent.add("RECALL"); break; }
    // nothing (more) to move: on at once only if nothing has moved yet; after a move the player ends the phase (Done)
    if (g.decision.pieces.isEmpty() && !anyMoved(g)) done(g);
  }
  static boolean anyMoved(Game g) {
    for (Piece p : g.pieces) if (p.side == g.active && (g.phase == Phase.MOVE2 ? p.secondMoveDone : p.moveDone)) return true;
    return false;
  }

  static void done(Game g) {
    if (g.phase == Phase.MOVE2) { g.endTurn(); return; }
    Combat.begin(g);
  }

  /** Ordered and still free to move (an attached leader moves with his unit; a leader ordered to detach moves alone). */
  static boolean canMove(Game g, Piece p) {
    if (p.gone || p.side != g.active) return false;
    boolean second = g.phase == Phase.MOVE2;
    if (second ? p.secondMoveDone : p.moveDone) return false;
    if (p.leaderJoined || p.passedThrough) return false;
    Mode m = Modes.mode(g, p);
    if (second && !Modes.secondMove(m)) return false;
    // a unit whose first move stopped it on terrain (mounted in broken ground, a fordable river...) may not move again (FAQ 2022)
    if (second && p.firstMove > 0 && p.hex != null && stops(g, p, p.hex)) return false;
    if (!second && Modes.noMove(m)) return false;
    if (p.isLeader()) {
      if (p.hex == null) return p.ordered;
      if (g.isLoneLeader(p)) return p.ordered || p.detached;
      if (p.detached) return true;
      return g.effective == Card.LEADERS && p.ordered && !g.oneUnitChoice;   // Leaders: an attached leader may detach
    }
    if (!p.ordered) return false;
    if (p.kind.wagon() && (g.unitAt(p.hex) != null || g.leaderAt(p.hex) != null)) return false;   // 2C05: a wagon may not move while a unit or leader shares its hex
    if (m == Mode.FIRE_CLOSE && !second) return closeTargetStill(g, p);
    return true;
  }
  /** Fire and Close: the unit fired, and its target is still where it was (not retreated or eliminated). */
  static boolean closeTargetStill(Game g, Piece p) {
    if (p.closeTarget == 0 || p.closeHex == null) return false;
    Piece t = g.piece(p.closeTarget);
    return !t.gone && p.closeHex.equals(t.hex);
  }

  /** Movement allowance for this move. */
  static int allowance(Game g, Piece p) {
    Mode m = Modes.mode(g, p);
    int a;
    if (p.isLeader()) a = p.family ? 1 : m == Mode.REDEPLOY ? 5 : m == Mode.LINE ? 1 : 3;   // VIK11: Hastein's family moves 1 hex, whatever the card
    else {
      Kind k = p.kind;
      a = k == Kind.W ? 2 : k.move;   // a warrior's second hex is a charge
      if (g.phase != Phase.MOVE2) switch (m) {
        case LINE: a = 1; break;
        case DOUBLE: if (k.foot) a = 2; break;
        case ONSLAUGHT: if (k.foot) a = k == Kind.W ? 3 : 2; break;
        case CHARGE: if (k.heavyMounted()) a = 3; if (swordOfAllah(g, p)) a = 4; break;
        case REDEPLOY: a = 5; break;
        case FIRE_CLOSE: a = 2; break;
        default: break;
      }
    }
    if (p.hex == null && p.reserve != null && g.scenario.reserve(p.reserve) != null && g.scenario.reserve(p.reserve).free) a += 1;   // JB06: placed on the baseline, then a full move
    if (!p.isLeader() && p.kind.wagon()) a = g.scenario.option("BAGGAGE_TRAIN", p.side) ? 1 : m == Mode.LINE ? 1 : m == Mode.CHARGE ? 3 : 2;   // JB03: a baggage train moves 1   // 2C05: a baggage wagon moves 2 (Line Command 1, Mounted Charge 3)
    if (!p.isLeader() && Jaffa.ferocious(g, p)) a += 1;   // JB04: Richard's unit moves a hex further
    a = Arsuf.marchCap(g, p, a);   // JB01: the marching battleplan
    if (!p.isLeader() && p.kind == Kind.ART && m != Mode.REDEPLOY) a = fleet(g, p) ? 2 : Math.min(a, 1);   // artillery: one hex, whatever the card (London's fleet: 2 along the river)
    Terrain here = p.hex == null ? Terrain.CLEAR : g.board.terrain(p.hex);
    if (here == Terrain.MARSH || here == Terrain.CAMP) a = Math.min(a, 1);   // leaving a marsh or a camp: one hex only
    return a;
  }
  /** The Sword of Allah (MS03-MS06): that side's medium cavalry ordered by a Mounted Charge card move up to 4 hexes and may
   *  battle (SWORD_OF_ALLAH:SIDE); SWORD_OF_ALLAH_IA:SIDE also by the Inspired Mounted Charge. */
  static boolean swordOfAllah(Game g, Piece p) {
    if (p.isLeader() || p.kind != Kind.MC) return false;
    if (g.scenario.option("SWORD_OF_ALLAH_IA", p.side)) return true;
    return g.scenario.option("SWORD_OF_ALLAH", p.side) && g.effective == Card.MOUNTED_CHARGE;
  }
  /** Hexes a unit may move and still battle. */
  static int battleAllowance(Game g, Piece p) {
    Kind k = p.kind;
    if (k.gunpowder()) return Modes.mode(g, p) == Mode.REDEPLOY ? -1 : 0;   // Wars of the Roses: artillery and hand gunners never move and battle
    switch (Modes.mode(g, p)) {
      case LINE: return 1;
      case DOUBLE: if (k.foot) return 2; break;
      case ONSLAUGHT: if (k.foot) return k == Kind.W ? 3 : 2; break;
      case CHARGE: if (swordOfAllah(g, p)) return 4; if (k.heavyMounted()) return 3; break;
      case FIRE_CLOSE: return 2;   // a crossbow that closes 2 hexes may still Close Combat (Expansion #1 clarification)
      case REDEPLOY: return -1;
      default: break;
    }
    return k == Kind.W ? 2 : k.moveBattle;
  }

  /** May this unit pass through friendly units? Light foot on Order Light Troops and Move Fire Move; Redeploy. */
  static boolean passThrough(Game g, Piece p) {
    if (p.isLeader() || g.oneUnitChoice) return false;
    Mode m = Modes.mode(g, p);
    if (m == Mode.REDEPLOY) return true;
    return p.kind.lightFoot() && (g.effective == Card.ORDER_LIGHT || m == Mode.MFM);
  }

  /** Movement stops on entering this hex. */
  static boolean stops(Game g, Piece p, Hex h) {
    Terrain t = g.board.terrain(h);
    if (t == Terrain.FORDABLE_RIVER && g.scenario.option("STREAM")) return false;   // 013: the stream does not stop movement
    if (t == Terrain.FOREST || t == Terrain.MARSH || t == Terrain.FORDABLE_RIVER || t == Terrain.CAMP) return true;
    if (wall(g, h) || wall(g, p.hex)) return true;   // onto or off a scalable wall: no further movement
    if (t == Terrain.BROKEN && (p.isLeader() || p.kind.mounted())) return true;
    if (t == Terrain.HILL && g.scenario.option("RUGGED_HILLS")) return true;   // 014: rugged hills stop movement
    Piece w = g.wagonAt(h); if (w != null && w != p) return true;   // 2C05: entering a baggage wagon's hex ends the move
    return false;
  }
  /** The Siege of London (SCALABLE_WALLS): city walls and gates are hexes foot may scale, as in C&C: Ancients. */
  static boolean wall(Game g, Hex h) {
    if (h == null || !g.scenario.option("SCALABLE_WALLS")) return false;
    Terrain t = g.board.terrain(h); return t == Terrain.CITY_WALL || t == Terrain.CITY_GATE;
  }
  /** The Siege of London: the Lancastrian fleet, artillery on the river, which moves 1 or 2 hexes along the river only. */
  static boolean fleet(Game g, Piece p) {
    return !p.isLeader() && p.kind == Kind.ART && p.hex != null && g.board.terrain(p.hex) == Terrain.RIVER && g.scenario.option("FLEET", p.side);
  }
  static boolean enterable(Game g, Piece p, Hex h) {
    if (!g.board.onBoard(h)) return false;
    if (g.royalBars(p, h)) return false;   // King Henry VI's hex: no other leader, of either side
    if (fleet(g, p)) return g.board.terrain(h) == Terrain.RIVER;   // the fleet keeps to the river
    if (wall(g, h)) {   // scalable walls: never cavalry or siege engines; gates do not stop foot climbing the walls
      if (!p.isLeader() && (p.kind.mounted() || p.kind == Kind.ART)) return false;
      if (!p.isLeader()) { Piece q = g.leaderAt(h); if (q != null && q.queen && q.side == p.side) return false; }
      return true;
    }
    if (g.board.impassable(h)) return false;
    if (g.board.terrain(h) == Terrain.CITY_GATE && g.board.owner(h) != null && g.board.owner(h) != p.side) return false;   // a closed gate
    if (!p.isLeader()) { Piece q = g.leaderAt(h); if (q != null && q.queen && q.side == p.side) return false; }   // Tewkesbury: Queen Margaret may not be joined
    return true;
  }

  /** Why the rules refuse this unit a move to {@code want} ("rule.far:2"), or null where they allow it or give no reason
   *  (core RulesNote; standards "Rules notes", as CCA). Quick: the same searches as {@link #destinations}, no replay. */
  static String whyNot(Game g, Piece p, Hex want) {
    if (p.hex == null || want == null || want.equals(p.hex) || p.isLeader()) return null;
    if (!p.ordered) return "rule.notOrdered";
    if (destinations(g, p).containsKey(want)) return null;
    int d = Board.distance(p.hex, want), m = allowance(g, p);
    Terrain here = g.board.terrain(p.hex);
    if (d > 1 && m <= 1 && (here == Terrain.MARSH || here == Terrain.CAMP)) return "rule.leaveSlow";
    if (d > m) return "rule.far:" + m;
    if (!enterable(g, p, want)) return wall(g, want) ? "rule.wallHorse" : "rule.terrain";
    Piece u = g.unitAt(want);
    if (u != null && u != p) return u.hidden && u.side != p.side ? null : "rule.occupied";   // never speak of an ambush not yet shown
    if (!p.isLeader() && g.phase != Phase.MOVE2 && p.kind == Kind.W && d >= 2 && !g.adjacentEnemy(want, p.side)) return "rule.warriorCharge";
    if (Modes.mode(g, p) == Modes.Mode.FIRE_CLOSE && p.closeHex != null && !g.board.adjacent(want, p.closeHex)) return "rule.fireClose";
    if (!openPath(g, p, want, m, true, true)) {
      if (openPath(g, p, want, m, false, true)) return "rule.stopTerrain";
      if (openPath(g, p, want, m, true, false)) return "rule.blocked";
    }
    return null;
  }
  /** Could the unit walk to {@code want} in {@code m} hexes, a hex at a time, over enterable hexes (stopping where terrain
   *  stops it when {@code stops}, and not through other units when {@code units})? */
  static boolean openPath(Game g, Piece p, Hex want, int m, boolean stopsToo, boolean units) {
    Map<Hex, Integer> dist = new HashMap<>(); Deque<Hex> q = new ArrayDeque<>(); dist.put(p.hex, 0); q.add(p.hex);
    while (!q.isEmpty()) {
      Hex h = q.poll(); int d = dist.get(h);
      if (h.equals(want)) return true;
      if (d >= m || d > 0 && stopsToo && stops(g, p, h)) continue;
      for (Hex n : g.board.neighbours(h)) {
        if (dist.containsKey(n) || !enterable(g, p, n)) continue;
        Piece u = g.unitAt(n);
        if (units && u != null && u != p && !n.equals(want)) continue;
        dist.put(n, d + 1); q.add(n);
      }
    }
    return false;
  }

  /** Legal destinations, with the number of hexes moved to reach each. */
  static Map<Hex, Integer> destinations(Game g, Piece p) {
    Map<Hex, Integer> out = new LinkedHashMap<>();
    int max = allowance(g, p);
    if (max <= 0) return out;
    if (p.hex == null) {   // a reserve entering on the hexes its scenario rule lists: that is its whole move
      Scenario.Reserve r = p.reserve == null ? null : g.scenario.reserve(p.reserve);
      if (r != null && !r.enter.isEmpty() && !r.free) { for (Hex e : entryHexes(g, p)) out.put(e, 1); return out; }
    }
    bfs(g, p, p.hex, 0, max, out, false);
    // Cavalry Interpenetrate (Expansion #1): an ordered cavalry unit may, on its first hex, move through one adjacent friendly foot unit
    if (canInterpenetrate(g, p)) for (Map.Entry<Hex, Hex> e : interpenetrate(g, p).entrySet()) out.putIfAbsent(e.getKey(), 0);
    if (p.hex != null) out.remove(p.hex);
    if (p.hex != null && Jaffa.reluctant(g, p)) out.keySet().removeIf(h -> g.adjacentEnemyUnit(h, p.side));   // JB04: Saladin keeps away from the Crusaders
    out.keySet().removeIf(h -> Arsuf.forbidden(g, p, h));   // JB01: the rivalries
    Mode m = Modes.mode(g, p);
    if (!p.isLeader() && g.phase != Phase.MOVE2) {
      // a warrior moving 2 hexes charges: it must end next to an enemy (rule book, Warrior; Foot Onslaught 3 hexes)
      if (p.kind == Kind.W && m != Mode.DOUBLE && m != Mode.ONSLAUGHT && m != Mode.REDEPLOY) out.entrySet().removeIf(e -> dist(g, p, e) >= 2 && !g.adjacentEnemy(e.getKey(), p.side));
      if (p.kind == Kind.W && m == Mode.ONSLAUGHT) out.entrySet().removeIf(e -> dist(g, p, e) >= 3 && !g.adjacentEnemy(e.getKey(), p.side));
      // Fire and Close: the move closes on the unit it fired on
      if (m == Mode.FIRE_CLOSE) out.entrySet().removeIf(e -> !g.board.adjacent(e.getKey(), p.closeHex));
    }
    // fill in the hexes moved for interpenetration destinations
    for (Map.Entry<Hex, Integer> e : out.entrySet()) if (e.getValue() == 0) e.setValue(Board.distance(p.hex, e.getKey()));
    return out;
  }
  private static int dist(Game g, Piece p, Map.Entry<Hex, Integer> e) { return e.getValue() == 0 ? Board.distance(p.hex, e.getKey()) : e.getValue(); }

  private static void bfs(Game g, Piece p, Hex start, int d0, int max, Map<Hex, Integer> out, boolean fromPass) { bfs(g, p, start, d0, max, out, fromPass, null); }
  /** The legal route of a move to {@code to}, hex by hex from where the piece stands (the same search as
   *  {@link #destinations}), or null (not a step-by-step move: a reserve entering, interpenetration). */
  static List<Hex> route(Game g, Piece p, Hex to) {
    if (p.hex == null || to == null) return null;
    Map<Hex, Hex> prev = new HashMap<>(); Map<Hex, Integer> out = new HashMap<>();
    bfs(g, p, p.hex, 0, allowance(g, p), out, false, prev);
    if (!out.containsKey(to)) return null;
    LinkedList<Hex> r = new LinkedList<>();
    for (Hex h = to; h != null && r.size() < 64; h = prev.get(h)) { r.addFirst(h); if (h.equals(p.hex)) return r; }
    return null;
  }
  private static void bfs(Game g, Piece p, Hex start, int d0, int max, Map<Hex, Integer> out, boolean fromPass, Map<Hex, Hex> prev) {
    boolean leader = p.isLeader(), through = passThrough(g, p);
    Piece myLeader = leader ? null : g.attachedLeader(p);
    Map<Hex, Integer> dist = new HashMap<>(); Deque<Hex> q = new ArrayDeque<>();
    if (start == null) {   // a reserve entering: set onto an empty hex of the enemy baseline (the first hex of its move)
      for (Hex e : entryHexes(g, p)) { dist.put(e, 1); out.put(e, 1); q.add(e); }
    } else { dist.put(start, d0); q.add(start); }
    while (!q.isEmpty()) {
      Hex h = q.poll(); int d = dist.get(h);
      if (d >= max) continue;
      if (d > 0 && stops(g, p, h)) continue;
      if (d > 0 && wall(g, start)) continue;   // off a scalable wall: an adjacent hex only
      for (Hex n : g.board.neighbours(h)) {
        if (dist.containsKey(n) || !enterable(g, p, n)) continue;
        if (d > 0 && wall(g, n)) continue;   // onto a scalable wall: only from the hex next to it
        if (prev != null) prev.put(n, h);
        Piece u = g.unitAt(n), l = g.leaderAt(n);
        if (!leader && p.kind.wagon() && (u != null || l != null || g.wagonAt(n) != null)) continue;   // 2C05: a wagon enters no hex with a unit, leader or wagon
        if (!leader && p.kind.wagon() && g.scenario.option("BAGGAGE_TRAIN", p.side) && (g.board.terrain(n) == Terrain.FOREST || g.board.terrain(n) == Terrain.MARSH)) continue;   // JB01: no woods or marsh
        if (leader) {
          if (u != null && u.side != p.side) continue;
          if (u == null && l != null && l.side != p.side) continue;
          dist.put(n, d + 1);
          boolean end = (l == null || l == p) && !(p.queen && u != null);   // may not end on another friendly leader (nor the Queen on a unit)
          if (end && !(u != null && g.attachedLeader(u) != null && g.attachedLeader(u) != p)) out.putIfAbsent(n, d + 1);
          q.add(n);   // leaders move through friendly units and leaders
          continue;
        }
        if (u != null) {
          if (u.side == p.side && through && d + 1 < max) { dist.put(n, d + 1); q.add(n); }   // pass through, may not stop
          continue;
        }
        if (l != null) {
          if (l.side != p.side) { if (l.family) { dist.put(n, d + 1); out.putIfAbsent(n, d + 1); } continue; }   // VIK11: a unit may move in on the family alone, and stops (capture)
          if (myLeader == null) { dist.put(n, d + 1); out.putIfAbsent(n, d + 1); }   // joins a lone friendly leader and stops
          continue;
        }
        dist.put(n, d + 1); out.putIfAbsent(n, d + 1); q.add(n);
      }
    }
  }

  static boolean canInterpenetrate(Game g, Piece p) {
    return !p.isLeader() && p.hex != null && p.kind.mounted() && !p.kind.wagon() && g.phase != Phase.MOVE2 && g.scenario.option("INTERPENETRATE", p.side) && Modes.mode(g, p) != Mode.REDEPLOY;
  }
  /** Destinations reached only by moving through one adjacent friendly foot unit on the first hex: destination -> that hex. */
  /** An interpenetrating move's route: onto the friendly foot unit's hex, then on by the legal search from there. */
  static List<Hex> viaRoute(Game g, Piece p, Hex via, Hex to) {
    Map<Hex, Hex> prev = new HashMap<>(); Map<Hex, Integer> more = new HashMap<>();
    bfs(g, p, via, 1, allowance(g, p), more, true, prev);
    LinkedList<Hex> r = new LinkedList<>();
    for (Hex h = to; h != null && r.size() < 64; h = prev.get(h)) { r.addFirst(h); if (h.equals(via)) { r.addFirst(p.hex); return r; } }
    return null;
  }
  static Map<Hex, Hex> interpenetrate(Game g, Piece p) {
    Map<Hex, Hex> via = new LinkedHashMap<>();
    Map<Hex, Integer> normal = new HashMap<>(); bfs(g, p, p.hex, 0, allowance(g, p), normal, false);
    int max = allowance(g, p);
    if (max < 2) return via;
    for (Hex n : g.board.neighbours(p.hex)) {
      Piece f = g.unitAt(n);
      if (f == null || f.side != p.side || !f.kind.foot || f.moveDone || f.moved > 0 || !enterable(g, p, n) || stops(g, p, n) || g.leaderAt(n) != null && g.attachedLeader(f) == null) continue;
      Map<Hex, Integer> more = new HashMap<>();
      bfs(g, p, n, 1, max, more, true);
      for (Hex h : more.keySet()) if (!normal.containsKey(h) && !h.equals(p.hex) && !h.equals(n)) via.putIfAbsent(h, n);
    }
    return via;
  }

  /** Scenario exits that apply to this piece (its side, kind, leader, relic). */
  static List<Scenario.Exit> exitRules(Game g, Piece p) {
    List<Scenario.Exit> l = new ArrayList<>();
    for (Scenario.Exit x : g.scenario.exits) {
      if (x.side != p.side) continue;
      if (p.isLeader() ? !x.leaders : (!x.kinds.isEmpty() && !x.kinds.contains(p.kind)) || (x.relic && !p.relic)) continue;
      if (x.with != null) { Piece ld = p.isLeader() ? null : g.attachedLeader(p); if (ld == null || ld.name == null || !x.with.replace('_', ' ').equals(ld.name.replace('_', ' '))) continue; }
      l.add(x);
    }
    return l;
  }
  static Scenario.Exit exitRule(Game g, Piece p) { List<Scenario.Exit> l = exitRules(g, p); return l.isEmpty() ? null : l.get(0); }
  /** May this baseline hex be left by the exit rule (row, section seen from the baseline's owner, clear terrain)? */
  private static boolean exitHex(Game g, Scenario.Exit x, Piece p, Hex h) {
    if (!x.hexes.isEmpty()) return x.hexes.contains(h);
    Side rowOwner = x.own ? p.side : p.side.other();
    if (h.r != g.board.baselineRow(rowOwner)) return false;
    if (x.clear && g.board.terrain(h) != Terrain.CLEAR) return false;
    if (x.flanks.isEmpty()) return true;
    for (Flank f : g.board.flanks(h, rowOwner)) if (x.flanks.contains(f)) return true;
    return false;
  }
  static boolean canExit(Game g, Piece p) {
    if (p.hex == null || g.phase != Phase.MOVE || !canMove(g, p)) return false;
    for (Scenario.Exit x : exitRules(g, p)) {
      if (x.start) { if (p.moved == 0 && !p.moveDone && exitHex(g, x, p, p.hex)) return true; continue; }   // it began its turn on the baseline
      int max = allowance(g, p);
      Map<Hex, Integer> d = new HashMap<>(destinations(g, p)); d.put(p.hex, 0);
      for (Map.Entry<Hex, Integer> e : d.entrySet()) {
        Hex h = e.getKey();
        if (e.getValue() >= max || (e.getValue() > 0 && stops(g, p, h)) || g.leaderAt(h) != null && !h.equals(p.hex) && !p.isLeader()) continue;
        if (exitHex(g, x, p, h)) return true;
      }
    }
    return false;
  }
  static void exit(Game g, Piece p) {
    g.need(p.side == g.active && canExit(g, p), "err.cannotExit", Msg.p(p));
    Scenario.Exit x = exitRule(g, p);
    Piece led = p.isLeader() ? null : g.attachedLeader(p);
    p.moveDone = true;
    g.log("log.exits", Msg.p(p));
    p.gone = true; p.hex = null;
    if (led != null) { led.hex = null; led.gone = true; g.log("log.exits", Msg.p(led)); }
    if (x.once > 0) {   // JB01: one banner, once, for the Nth unit out this way
      int k = g.scenario.exits.indexOf(x); g.scored.add("exitBy:" + k + ":" + p.id);
      int n = 0; for (String s : g.scored) if (s.startsWith("exitBy:" + k + ":")) n++;
      if (n >= x.once && g.scored.add("exitOnce:" + k)) g.gainBanner(p.side, Msg.of("banner.exit", Msg.p(p)));
      return;
    }
    for (int i = 0; i < x.banners && g.phase != Phase.OVER; i++) g.gainBanner(p.side, Msg.of("banner.exit", Msg.p(p)));
    if (led != null && x.leaders && x.with == null) for (int i = 0; i < x.banners && g.phase != Phase.OVER; i++) g.gainBanner(p.side, Msg.of("banner.exit", Msg.p(led)));   // 117: a leader scores too
  }

  /** Reserve entry hexes: empty hexes of the enemy baseline, in the section the card names (any for Leadership Any Section). */
  static List<Hex> entryHexes(Game g, Piece p) {
    List<Hex> l = new ArrayList<>();
    Scenario.Reserve rv = p.reserve == null ? null : g.scenario.reserve(p.reserve);
    if (rv != null && !rv.enter.isEmpty()) {
      for (Hex h : rv.enter) {
        if (!enterable(g, p, h)) continue;
        if (rv.sectioned && g.effective != null && g.effective.section() && !g.effective.anySection()) { boolean in = false; for (Flank f : g.board.flanks(h, p.side)) if (g.effective.orders(f) != 0) in = true; if (!in) continue; }   // JB06: the card's sections
        Piece u = g.unitAt(h), ld = g.leaderAt(h);
        if (p.isLeader() ? (ld != null || (u != null && u.side != p.side)) : (u != null || (ld != null && ld.side != p.side))) continue;
        l.add(h);
      }
      return l;
    }
    int row = g.board.baselineRow(p.side.other());
    Flank f = g.effective == null ? null : g.effective.leadershipFlank();
    for (Hex h : g.board.allHexes()) {
      if (h.r != row || g.unitAt(h) != null || !enterable(g, p, h)) continue;
      Piece ld = g.leaderAt(h); if (ld != null && (ld.side != p.side || p.isLeader())) continue;
      if (f != null && !g.board.flanks(h, p.side).contains(f)) continue;
      l.add(h);
    }
    return l;
  }

  /** Moving n hexes to {@code to} takes away this unit's battle (its battle allowance, forest, broken ground for mounted). */
  static boolean barsBattle(Game g, Piece p, Hex to, int n) {
    int ba = battleAllowance(g, p);
    if (ba < 0 || n > ba) return true;
    Terrain t = g.board.terrain(to);
    return t == Terrain.FOREST && !p.kind.forestFighter() || t == Terrain.BROKEN && p.kind.mounted();
  }
  /** Movement signs (core MoveSigns): {stop, no battle} for moving n hexes to {@code to}, as the move works them out. */
  static boolean[] signs(Game g, Piece p, Hex to, int n) {
    boolean stop = n > 0 && stops(g, p, to);
    if (p.isLeader() || n == 0 || g.phase == Phase.MOVE2) return new boolean[] { stop, false };   // no battle follows a second move
    boolean bar = p.noBattle || p.moveOnly || barsBattle(g, p, to, n)
        || (p.kind.crossbow() || p.kind.gunpowder());   // a crossbow or gun that moves may not fire (Combat.canBattle)
    return new boolean[] { stop, bar };
  }
  static void move(Game g, Piece p, Hex to, boolean recall) {
    if (recall) { recall(g, p, to); return; }
    g.need(p.side == g.active && canMove(g, p), "err.cannotMove", Msg.p(p));
    Map<Hex, Integer> d = destinations(g, p);
    g.need(d.containsKey(to), "err.badDestination", Msg.p(p), to);
    int n = d.get(to);
    Hex via = null;
    if (canInterpenetrate(g, p)) { Map<Hex, Integer> plain = new HashMap<>(); bfs(g, p, p.hex, 0, allowance(g, p), plain, false); if (!plain.containsKey(to)) via = interpenetrate(g, p).get(to); }
    Hex from = p.hex;
    List<Hex> way = via != null ? viaRoute(g, p, via, to) : route(g, p, to);
    if (way == null && from != null) way = Arrays.asList(from, to);
    g.noteWay(p, way);
    boolean second = g.phase == Phase.MOVE2;
    if (second) p.secondMoveDone = true; else p.moveDone = true;
    if (p.isLeader()) { moveLeader(g, p, to, n); return; }
    Piece led = g.attachedLeader(p);
    p.hex = to; p.moved += n;
    if (!second) p.firstMove = n;
    if (led != null) { led.hex = to; led.moveDone = true; led.detached = false; g.noteWay(led, way); }
    if (from == null) g.log("log.enters", Msg.p(p), to); else g.log("log.moves", Msg.p(p), from, to);
    if (from == null) for (Piece q : g.pieces) if (!q.gone && q.hex == null && q.boxWith == p.id) { q.hex = to; q.reserve = null; q.boxWith = 0; q.moveDone = true; g.log("log.leaderAttaches", Msg.p(q), Msg.p(p)); }   // JB06: his leader comes back with him
    if (from == null && p.reserve != null && g.scenario.reserve(p.reserve) != null && g.scenario.reserve(p.reserve).free) { n = Math.max(0, n - 1); p.moved = Math.max(0, p.moved - 1); }   // JB06: the placing is free
    { Piece fam = null; for (Piece q : g.pieces) if (!q.gone && q.family && q.side != p.side && to.equals(q.hex)) fam = q;   // VIK11 (not leaderAt: a leader moving with the unit is there too now)
      if (fam != null) { g.log("log.familyCaptured", Msg.p(p), Msg.p(fam)); g.eliminate(fam, null); if (g.phase == Phase.OVER) return; } }
    g.takeBannerMarker(p, to);   // VIK14
    if (g.phase == Phase.OVER) return;
    if (g.scenario.option("STREAM") && from != null && crossesStream(g, from, to)) p.noCharge = true;
    if (via != null) {
      Piece f = g.unitAt(via);
      f.passedThrough = true; f.noBattle = true; f.moveDone = true;
      g.log("log.interpenetrates", Msg.p(p), Msg.p(f));
      if (g.scenario.option("INTERPENETRATE_ROLL", p.side)) {   // Mid-Eastern: one die, the foot unit's symbol costs a block
        Face x = g.rollDie();
        Game.Roll r = g.showRoll(p.side, Msg.of("roll.interpenetrate", Msg.p(f)), Collections.singletonList(x), f.id);
        { Set<Face> hf = EnumSet.noneOf(Face.class); for (Face y : Face.values()) if (y.weight() != null && y.weight() == f.kind.weight) hf.add(y); r.hitsOn(hf); }
        g.log("log.interpenetrateRoll", Msg.p(f), Msg.dice(Collections.singletonList(x)));
        if (x.weight() == f.kind.weight) { r.result = Msg.of("result.hits", 1, 0); g.removeBlocks(f, 1, null); } else r.result = Msg.of("result.none");
      }
    }
    // after the move: battle restrictions
    if (!second) {
      Kind k = p.kind; Mode m = Modes.mode(g, p);
      if (barsBattle(g, p, to, n)) p.noBattle = true;
      if (k == Kind.W && n >= 2 && m != Mode.DOUBLE && m != Mode.ONSLAUGHT) p.mustBattle = true;
      if (k == Kind.W && n >= 3 && m == Mode.ONSLAUGHT) p.mustBattle = true;
    }
    Piece lone = g.leaderAt(to);
    if (lone != null && lone != led) { g.log("log.leaderAttaches", Msg.p(lone), Msg.p(p)); }
    if (g.board.terrain(to) == Terrain.MARSH) Combat.marshCheck(g, p, Msg.of("roll.marsh"));
    if (!g.scenario.caltrops.isEmpty() && way != null) for (int i = 1; i < way.size() && !p.gone; i++) Combat.caltrops(g, p, way.get(i));   // MS07
    if (p.gone || g.phase == Phase.OVER) return;
    capture(g, p);
  }

  /** 013: a unit that starts, ends or moves through the stream gets no charge bonus dice (the stream runs along one row). */
  static boolean crossesStream(Game g, Hex from, Hex to) {
    if (g.board.terrain(from) == Terrain.FORDABLE_RIVER || g.board.terrain(to) == Terrain.FORDABLE_RIVER) return true;
    for (Hex h : g.board.allHexes()) if (g.board.terrain(h) == Terrain.FORDABLE_RIVER && (from.r - h.r) * (to.r - h.r) < 0) return true;
    return false;
  }
  /** Scenario captures: a unit that stops on (or advances onto) an objective tile gains banners, once per hex. */
  static void capture(Game g, Piece p) {
    if (p.gone || p.isLeader() || p.hex == null) return;
    if (!g.scenario.treacheries.isEmpty()) { Wotr.afterMove(g, p); if (p.gone || g.phase == Game.Phase.OVER) return; }
    for (Scenario.Capture c : g.scenario.captures) {
      if (c.side != p.side || g.board.terrain(p.hex) != c.terrain || !g.scored.add("capture:" + p.hex)) continue;
      g.log("log.captures", Msg.p(p), p.hex);
      for (int i = 0; i < c.banners && g.phase != Game.Phase.OVER; i++) g.gainBanner(p.side, Msg.of("banner.capture", p.hex));
    }
  }

  private static void moveLeader(Game g, Piece l, Hex to, int n) {
    Hex from = l.hex;
    Piece left = from == null ? null : g.unitAt(from);
    l.hex = to; l.moved += n;
    if (from == null) g.log("log.enters", Msg.p(l), to); else g.log("log.moves", Msg.p(l), from, to);
    if (from == null) l.reserve = null;
    // Leaders card: the unit a leader leaves is no longer ordered (unless it has moved already)
    if (left != null && g.effective == Card.LEADERS && left.ordered && !left.moveDone && !g.oneUnitChoice) { left.ordered = false; g.log("log.unitLosesOrder", Msg.p(left)); }
    Piece u = g.unitAt(to);
    if (u != null) {
      g.log("log.leaderAttaches", Msg.p(l), Msg.p(u));
      if (!u.moveDone) { u.moveDone = true; u.leaderJoined = true; }
      else u.leaderJoined = true;
    }
    if (g.board.terrain(to) == Terrain.MARSH && u == null) Combat.marshCheck(g, l, Msg.of("roll.marsh"));
  }

  /** Leader destinations for a free move of up to n hexes (Battlefield Action Move a Leader: 5). */
  static Map<Hex, Integer> leaderDestinations(Game g, Piece l, int max) { return leaderDestinations(g, l, max, null); }
  /** The legal route of a leader's free move to {@code to}, hex by hex, or null. */
  static List<Hex> leaderRoute(Game g, Piece l, int max, Hex to) {
    Map<Hex, Hex> prev = new HashMap<>();
    if (l.hex == null || !leaderDestinations(g, l, max, prev).containsKey(to)) return null;
    LinkedList<Hex> r = new LinkedList<>();
    for (Hex h = to; h != null && r.size() < 64; h = prev.get(h)) { r.addFirst(h); if (h.equals(l.hex)) return r; }
    return null;
  }
  static Map<Hex, Integer> leaderDestinations(Game g, Piece l, int max, Map<Hex, Hex> prev) {
    if (l.bound) return new LinkedHashMap<>();   // BYZ04: the leader never leaves his unit
    if (l.family) max = Math.min(max, 1);   // VIK11: the family moves 1 hex (Move a Leader too)
    Map<Hex, Integer> out = new LinkedHashMap<>();
    Map<Hex, Integer> dist = new HashMap<>(); Deque<Hex> q = new ArrayDeque<>();
    dist.put(l.hex, 0); q.add(l.hex);
    while (!q.isEmpty()) {
      Hex h = q.poll(); int d = dist.get(h);
      if (d >= max || (d > 0 && stops(g, l, h))) continue;
      for (Hex n : g.board.neighbours(h)) {
        if (dist.containsKey(n) || !enterable(g, l, n)) continue;
        Piece u = g.unitAt(n), ld = g.leaderAt(n);
        if (u != null && u.side != l.side) continue;
        if (u == null && ld != null && ld.side != l.side) continue;
        dist.put(n, d + 1); q.add(n); if (prev != null) prev.put(n, h);
        if (ld == null && !(l.queen && u != null)) out.put(n, d + 1);
      }
    }
    out.remove(l.hex);
    return out;
  }

  // ------------------------------------------------------------------ Recall (Crusader Battlefield Action)

  /** Up to 3 ordered mounted units may be recalled up to 6 hexes toward their baseline, through friendly units; they may not battle. */
  static boolean canRecall(Game g, Piece p) {
    return !p.isLeader() && p.ordered && p.kind.mounted() && !p.kind.wagon() && !p.moveDone && !p.battled && g.phase == Phase.MOVE && !p.leaderJoined && !recallDestinations(g, p).isEmpty();
  }
  static Map<Hex, Integer> recallDestinations(Game g, Piece p) { return recallDestinations(g, p, null); }
  static Map<Hex, Integer> recallDestinations(Game g, Piece p, Map<Hex, Hex> prev) {
    Map<Hex, Integer> out = new LinkedHashMap<>();
    Map<Hex, Integer> dist = new HashMap<>(); Deque<Hex> q = new ArrayDeque<>();
    dist.put(p.hex, 0); q.add(p.hex);
    while (!q.isEmpty()) {
      Hex h = q.poll(); int d = dist.get(h);
      if (d >= 6 || (d > 0 && stops(g, p, h))) continue;
      for (Hex n : g.board.rearNeighbours(h, p.side)) {
        if (dist.containsKey(n) || !enterable(g, p, n)) continue;
        if (prev != null) prev.put(n, h);
        Piece u = g.unitAt(n), l = g.leaderAt(n);
        if (u != null) { if (u.side == p.side) { dist.put(n, d + 1); q.add(n); } continue; }
        if (l != null) { if (l.side == p.side && g.attachedLeader(p) == null) { dist.put(n, d + 1); out.put(n, d + 1); } continue; }
        dist.put(n, d + 1); out.put(n, d + 1); q.add(n);
      }
    }
    return out;
  }
  private static void recall(Game g, Piece p, Hex to) {
    g.need(p.side == g.active && canRecall(g, p) && recallDestinations(g, p).containsKey(to), "err.cannotRecall", Msg.p(p));
    if (g.recallLeft <= 0) { g.need(g.canBattlefield(g.active, Inspired.Battlefield.RECALL), "err.noToken"); g.spend(g.active, Msg.k("bfa.RECALL")); g.recallLeft = 3; }
    g.recallLeft--;
    Piece led = g.attachedLeader(p);
    int n = recallDestinations(g, p).get(to);
    Hex from = p.hex;
    { Map<Hex, Hex> prev = new HashMap<>(); recallDestinations(g, p, prev); LinkedList<Hex> way = new LinkedList<>();   // the recall's legal route
      for (Hex h = to; h != null && way.size() < 64; h = prev.get(h)) { way.addFirst(h); if (h.equals(from)) break; }
      if (!way.getFirst().equals(from)) { way.clear(); way.add(from); way.add(to); }
      g.noteWay(p, way); if (led != null) g.noteWay(led, way); }
    p.hex = to; p.moved += n; p.moveDone = true; p.noBattle = true;
    if (led != null) { led.hex = to; led.moveDone = true; }
    g.log("log.recalled", Msg.p(p), from, to);
    Piece lone = g.leaderAt(to);
    if (lone != null && lone != led) g.log("log.leaderAttaches", Msg.p(lone), Msg.p(p));
    if (g.board.terrain(to) == Terrain.MARSH) Combat.marshCheck(g, p, Msg.of("roll.marsh"));
  }
}
