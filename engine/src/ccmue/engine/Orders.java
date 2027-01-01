// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.Board.*;
import ccmue.engine.Game.Phase;
import ccmue.engine.Modes.Mode;
import ccmue.engine.Types.*;
import java.util.*;

/** Ordering units and leaders with the Command card played (rule book, Phase 2 and Command Cards; Inspired Actions). */
final class Orders {
  private Orders() {}

  // symbol slots for Cry Havoc and Rally dice
  static final int S_LIGHT = 0, S_MEDIUM = 1, S_HEAVY = 2, S_LEADER = 3, S_FLAG = 4;

  // ------------------------------------------------------------------ start of the order phase

  static void begin(Game g) {
    Card c = g.effective; Side s = g.active;
    g.oneUnitChoice = false;
    g.cryUse.clear();
    switch (c) {
      case CLASH_OF_SHIELDS: {
        int n = 0;
        for (Piece u : g.units(s)) if (g.adjacentEnemy(u.hex, s)) { u.ordered = true; n++; }
        g.log("log.clashOrders", n);
        if (n == 0) { g.noOrdersPossible(); return; }
        g.rollsAtOrders = g.rolls.size();
        Combat.begin(g); return;
      }
      case CRY_HAVOC: rollSymbols(g, "roll.cryHavoc"); break;
      case RALLY: {
        rollSymbols(g, "roll.rally");
        g.push(new RallyProc(false));
        return;
      }
      case LEADERS: {
        int n = 0;
        for (Piece l : g.own(s)) if (l.isLeader()) { l.ordered = true; n++; Piece u = g.unitAt(l.hex); if (u != null) u.ordered = true; }
        if (n == 0) { g.oneUnitChoice = true; g.log("log.oneUnitChoice"); break; }
        g.log("log.leadersOrdered", n);
        done(g); return;
      }
      default:
        if (needsFallback(g, c)) { g.oneUnitChoice = true; g.log("log.oneUnitChoice"); }
        else if (c.group == Card.Group.LEADERSHIP && inspireOptions(g).size() > 0) { g.phase = Phase.ORDER; g.push(new InspireProc()); return; }
    }
    g.phase = Phase.ORDER;
    autoOrder(g);
  }

  /** Inspired Leadership Actions this side may take now (token in hand and budget, sheet, implemented). */
  static List<String> inspireOptions(Game g) {
    List<String> l = new ArrayList<>();
    if (!g.canSpend(g.active)) return l;
    if (g.scenario.option("IA_BATTLEFIELD_ONLY", g.active)) return l;   // Norse invasions: tokens only on Battlefield Actions
    for (Inspired.Leadership a : g.sheet(g.active).leadership) if (Inspired.LEADERSHIP_DONE.contains(a)) l.add(a.name());
    return l;
  }
  /** A Leadership card: spend a token for an Inspired Leadership Action, or not (a token is then gained at the end of the turn). */
  static final class InspireProc implements Game.Proc {
    boolean asked;
    @Override public Decision run(Game g) {
      if (asked) return null;
      Decision d = g.dec(Decision.Kind.INSPIRE, g.active, "prompt.inspire", g.active, g.tokens(g.active));
      d.options.addAll(inspireOptions(g)); d.canDecline = true;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type == Action.Type.DECLINE) { asked = true; g.log("log.noInspired", g.active); after(g); return true; }
      if (a.type != Action.Type.INSPIRE || !inspireOptions(g).contains(a.arg(0))) return false;
      asked = true;
      g.ila = Inspired.Leadership.valueOf(a.arg(0));
      g.spend(g.active, Msg.k("ila." + g.ila.name()));
      after(g);
      return true;
    }
    private void after(Game g) { g.procs.pop(); orderDecision(g); }
  }

  /**
   * As CCN UE: when every eligible unit (and lone leader) can be ordered together, they are ordered for the player. With
   * no attached leader that could be ordered to detach there is nothing to choose, so play moves on; otherwise the
   * orders stay open for the player to confirm or change. The 1-unit alternative, Leadership (a leader to choose),
   * Cry Havoc (how to use the dice) and cards limited to a number of units are left to the player.
   */
  static void autoOrder(Game g) {
    if (g.oneUnitChoice || g.effective.group == Card.Group.LEADERSHIP || g.effective == Card.CRY_HAVOC || !campHosts(g).isEmpty()) { orderDecision(g); return; }   // 102: the player may want a camp
    if (oneUnitOffered(g)) { orderDecision(g); return; }   // CARD_OR: Fire and Close's printed "or order 1 unit" is the player's choice
    List<Piece> units = new ArrayList<>(); boolean attached = false;
    for (Piece p : g.own(g.active)) {
      if (p.ordered || p.detached || !canAdd(g, p)) continue;
      if (p.isLeader() && !g.isLoneLeader(p)) { attached = true; continue; }
      if (p.noble != null) { orderDecision(g); return; }   // Bosworth: ordering a noble's troops is a choice (it rolls)
      units.add(p);
    }
    if (units.isEmpty()) { orderDecision(g); return; }
    List<Piece> done = new ArrayList<>();
    for (Piece p : units) { if (!canAdd(g, p)) break; p.ordered = true; done.add(p); }
    boolean all = done.size() == units.size();
    if (all) for (Piece p : g.own(g.active)) if (!p.ordered && !p.detached && canAdd(g, p) && !(p.isLeader() && !g.isLoneLeader(p))) all = false;
    if (all) for (Scenario.Reserve r : g.scenario.reserves) if (!Wotr.discardsFor(g, r).isEmpty()) all = false;   // Wakefield: the player may call Clifford first
    if (!all) { for (Piece p : done) p.ordered = false; orderDecision(g); return; }
    if (!attached) { g.log("log.autoOrdered", g.active, g.effective, done.size()); done(g); return; }
    g.log("log.preOrdered", g.active, g.effective, done.size());
    orderDecision(g);
  }

  /** Line Command, Double Time, Fighting March / Line Command actions order a group: a click orders the linked units with it. */
  static void orderGroup(Game g, Piece first) {
    if (g.oneUnitChoice || first.isLeader()) return;
    boolean line = g.effective == Card.LINE_COMMAND || (g.effective.group == Card.Group.LEADERSHIP && lineAction(g));
    if (!line && g.effective != Card.DOUBLE_TIME) return;
    Deque<Piece> q = new ArrayDeque<>(); Set<Integer> seen = new HashSet<>(); q.add(first); seen.add(first.id);
    int added = 0;
    while (!q.isEmpty()) {
      Piece p = q.poll();
      for (Hex n : g.board.neighbours(p.hex)) {
        Piece u = g.unitAt(n);
        if (u == null || u.side != g.active || !seen.add(u.id)) continue;
        if (!line && !u.kind.foot) continue;
        if (!u.ordered) { if (!canAdd(g, u)) continue; u.ordered = true; added++; }
        q.add(u);
      }
    }
    if (added > 0) g.log("log.groupOrdered", added);
  }
  static boolean lineAction(Game g) { return g.ila == Inspired.Leadership.LINE_COMMAND || g.ila == Inspired.Leadership.FIGHTING_MARCH; }

  /** Cards that order a kind of unit: if the side has none of them, it may order 1 unit of its choice. */
  private static boolean needsFallback(Game g, Card c) {
    switch (c) {
      case ORDER_LIGHT: case MOVE_FIRE_MOVE: return none(g, u -> u.kind.light());
      case ORDER_MEDIUM: return none(g, u -> u.kind.medium());
      case ORDER_HEAVY: return none(g, u -> u.kind.heavy());
      case MOUNTED_CHARGE: return g.scenario.option("BOARS_SNOUT") ? none(g, u -> u.kind.foot) : none(g, u -> u.kind.mounted());
      case DOUBLE_TIME: case FOOT_ONSLAUGHT: return none(g, u -> u.kind.foot);
      case DARKEN_THE_SKY: case FIRE_AND_CLOSE: return none(g, u -> u.missile());
      case LEADERSHIP_ANY: case LEADERSHIP_LEFT: case LEADERSHIP_CENTER: case LEADERSHIP_RIGHT: return leadershipLeaders(g).isEmpty();
      default: return false;
    }
  }
  /** The card's printed plain "Or order one unit of your choice" (games from 0.0.140): the four Leadership cards and Fire and
   *  Close, before anything is ordered. Leadership: not once an Inspired Leadership Action is taken (rule book: using it means
   *  no Inspired Leadership Action; the token is still gained at the end of the turn). */
  static boolean oneUnitOffered(Game g) {
    if (!g.option(Game.CARD_OR) || g.oneUnitChoice || g.effective == null || orderedCount(g) > 0) return false;
    if (g.effective == Card.FIRE_AND_CLOSE) return true;
    return g.effective.group == Card.Group.LEADERSHIP && g.ila == null && g.leadershipLeader <= 0;
  }
  private static boolean none(Game g, java.util.function.Predicate<Piece> f) { for (Piece u : g.units(g.active)) if (f.test(u)) return false; return true; }

  static void rollSymbols(Game g, String title) {
    List<Face> f = g.rollDice(g.command);
    g.cardDice.clear(); g.cardDice.addAll(f);
    g.symbolsLeft = new int[5];
    for (Face x : f) {
      if (x.weight() != null) g.symbolsLeft[x.weight().ordinal()]++;
      else if (x == Face.LEADER) g.symbolsLeft[S_LEADER]++;
      else if (x == Face.FLAG) g.symbolsLeft[S_FLAG]++;
    }
    Game.Roll r = g.showRoll(g.active, Msg.of(title), f, -1);
    r.result = Msg.of("result.symbols", g.symbolsLeft[0], g.symbolsLeft[1], g.symbolsLeft[2], g.symbolsLeft[3], g.symbolsLeft[4]);
    g.log("log.cardRoll", g.active, g.effective, Msg.dice(f));
  }

  // ------------------------------------------------------------------ the order decision

  static void orderDecision(Game g) {
    boolean pickLeader = g.effective.group == Card.Group.LEADERSHIP && !g.oneUnitChoice && g.leadershipLeader <= 0 && orderedCount(g) == 0;
    g.decision = pickLeader ? g.dec(Decision.Kind.ORDER, g.active, "prompt.orderLeadership", g.active, g.effective, lineAction(g) ? Msg.of("orders.group") : (Object) g.effective.linkedHexes())
        : g.dec(Decision.Kind.ORDER, g.active, "prompt.order", g.active, g.effective, remainingText(g));
    for (Piece p : g.own(g.active)) if (!p.ordered && !p.detached && canAdd(g, p)) g.decision.pieces.add(p.id);
    for (Piece p : g.reserves(g.active)) {
      Scenario.Reserve r = p.reserve == null ? null : g.scenario.reserve(p.reserve);
      if (r == null || p.ordered) continue;
      if (r.single ? canAddReserve(g, p) : orderedCount(g) == 0 && reserveCallable(g, p)) g.decision.pieces.add(p.id);
    }
    if (orderedCount(g) == 0 && g.canBattlefield(g.active, Inspired.Battlefield.RALLY_ON_LEADER) && !Battlefield.rallyLeaders(g).isEmpty()) g.decision.options.add("RALLY_ON_LEADER");
    else if (orderedCount(g) == 0 && g.waived(g.active, () -> g.canBattlefield(g.active, Inspired.Battlefield.RALLY_ON_LEADER) && !Battlefield.rallyLeaders(g).isEmpty())) g.decision.spent.add("RALLY_ON_LEADER");
    if (!campHosts(g).isEmpty()) g.decision.options.add("CAMP");
    if (Arsuf.canRelease(g)) g.decision.options.add("RELEASE");   // JB01
    if (!Byzantine.leaderOrders(g).isEmpty()) g.decision.options.add("ORDER_LEADER");   // BYZ04
    else if (g.waived(g.active, () -> !Byzantine.leaderOrders(g).isEmpty())) g.decision.spent.add("ORDER_LEADER");
    for (Scenario.Reserve r : g.scenario.reserves) for (Card c : Wotr.discardsFor(g, r)) g.decision.options.add("CALL:" + r.group + ":" + c.name());
    if (oneUnitOffered(g)) g.decision.options.add("ONE_UNIT");
    g.decision.max = remaining(g);
  }
  /**
   * 102: once a turn, one of the card's orders may place a camp on the hex of a medium or heavy infantry unit (clear terrain,
   * not next to an enemy unit). That unit may not move or battle this turn; the camp is worth a banner while it stands.
   */
  static List<Piece> campHosts(Game g) {
    List<Piece> l = new ArrayList<>();
    if (!g.scenario.option("CAMP_PLACE", g.active) || g.campTurn == g.turn || remaining(g) == 0) return l;
    for (Piece p : g.units(g.active)) {
      boolean ma = g.scenario.option("CAMP_PLACE_MA", g.active);   // 2C03: medium or auxilia infantry
      if (p.ordered || p.detached || !p.kind.foot || !(ma ? p.kind.medium() || p.kind == Kind.A || p.kind == Kind.AB : p.kind.medium() || p.kind.heavy()) || g.board.terrain(p.hex) != Terrain.CLEAR) continue;
      if (!canAdd(g, p)) continue;
      boolean near = false; for (Hex n : g.board.neighbours(p.hex)) { Piece e = g.unitAt(n); if (e != null && e.side != p.side) near = true; }
      if (!near) l.add(p);
    }
    return l;
  }
  static void placeCamp(Game g, Piece p) {
    g.need(campHosts(g).contains(p), "err.notLegalNow");
    p.ordered = true; p.moveDone = true; p.noBattle = true;
    g.board.setTerrain(p.hex, Terrain.CAMP); g.board.setOwner(p.hex, p.side); g.campTurn = g.turn; g.placedCamps.add(p.hex);
    g.log("log.campPlaced", Msg.p(p), p.hex);
    g.gainBanner(p.side, Msg.of("banner.campPitched", p.hex));
    if (g.phase == Phase.OVER) return;
    if (remaining(g) == 0) { done(g); return; }
    orderDecision(g);
  }
  /** Orders still available (-1: unlimited within the card's rule). */
  static int remaining(Game g) {
    Card c = g.effective;
    int n = orderedCount(g);
    if (g.oneUnitChoice) return 1 - n;
    switch (c.group) {
      case SECTION: {
        if (c.anySection()) return 1 - n;
        int t = 0; for (Flank f : Flank.values()) { int o = c.orders(f); t += o < 0 ? g.command : o; }
        return t - n;
      }
      case TROOP: return g.command - n;
      case LEADERSHIP: return g.leadershipLeader > 0 ? (lineAction(g) ? -1 : c.linkedHexes() - linkedOrdered(g)) : 1 - n;
      default:
        switch (c) {
          case DOUBLE_TIME: return g.command - n;
          case MOVE_FIRE_MOVE: case DARKEN_THE_SKY: case FIRE_AND_CLOSE: return 4 - n;
          case MOUNTED_CHARGE: case FOOT_ONSLAUGHT: return 3 - n;
          case CRY_HAVOC: { if (g.symbolsLeft == null) return 0; int t = 0; for (int k = 0; k < 5; k++) t += g.symbolsLeft[k]; return t; }
          default: return -1;
        }
    }
  }
  private static Object remainingText(Game g) { int r = remaining(g); return r < 0 ? Msg.of("orders.group") : (Object) Math.max(0, r); }

  /** Pieces carrying an order of their own: ordered units, ordered lone leaders, leaders ordered to detach. */
  static List<Piece> orderedPieces(Game g) {
    List<Piece> l = new ArrayList<>();
    for (Piece p : g.pieces) if (!p.gone && !p.freeOrder && p.side == g.active && (p.ordered || p.detached)) l.add(p);
    return l;
  }
  static int orderedCount(Game g) { return orderedPieces(g).size(); }

  static boolean canAdd(Game g, Piece p) {
    if (p.ordered || p.detached || p.hex == null || p.royal || Wotr.nobleBlocked(g, p)) return false;
    if (p.bound && p.isLeader() && !g.isLoneLeader(p) && !(g.effective != null && g.effective.group == Card.Group.LEADERSHIP && !g.oneUnitChoice)) return false;   // BYZ04: never ordered apart from his unit
    if (g.effective == Card.CRY_HAVOC && !g.oneUnitChoice) return !(p.kind != null && p.kind.wagon()) && crySymbol(g, p) >= 0;   // 2C05: never a wagon
    if (p.isLeader() && !g.isLoneLeader(p)) { p.detached = true; } else { p.ordered = true; }
    boolean ok;
    int lead = g.leadershipLeader;
    try { ok = valid(g, p); } finally { p.ordered = false; p.detached = false; g.leadershipLeader = lead; }
    return ok;
  }

  /** Is the current set of orders (with p just added) legal for the card? May choose the Leadership leader. */
  private static boolean valid(Game g, Piece added) {
    Card c = g.effective;
    List<Piece> ord = orderedPieces(g);
    // An attached leader ordered to detach needs a card with the helmet symbol; Leadership orders its leader whole.
    for (Piece p : ord) if (p.detached && !(c.allowsDetach() && !g.oneUnitChoice)) {
      if (c.group == Card.Group.LEADERSHIP && !g.oneUnitChoice) continue;
      return false;
    }
    // 2C05: a baggage wagon is ordered only by Section and Leadership cards, Line Command and Mounted Charge
    for (Piece p : ord) if (!p.isLeader() && p.kind.wagon() && (g.oneUnitChoice || !(c.group == Card.Group.SECTION || c.group == Card.Group.LEADERSHIP || c == Card.LINE_COMMAND || c == Card.MOUNTED_CHARGE))) return false;
    // JB03: a baggage train only by a Section card or Mounted Charge, and not on the turn after a missile hit
    for (Piece p : ord) if (!p.isLeader() && p.kind.wagon() && g.scenario.option("BAGGAGE_TRAIN", p.side)
        && (!(c.group == Card.Group.SECTION || c == Card.MOUNTED_CHARGE) || stalled(g, p))) return false;
    if (g.oneUnitChoice) return ord.size() <= 1 && (ord.isEmpty() || !ord.get(0).isLeader());
    switch (c.group) {
      case SECTION: return c.anySection() ? ord.size() <= 1 : sectionFit(g, ord, c);
      case TROOP: {
        if (ord.size() > g.command) return false;
        for (Piece p : ord) if (p.isLeader() || !troopFits(c, p.kind)) return false;
        return true;
      }
      case LEADERSHIP: return leadershipValid(g, ord, added, c);
      default: break;
    }
    switch (c) {
      case DOUBLE_TIME: {
        if (ord.size() > g.command) return false;
        for (Piece p : ord) if (p.isLeader() || !p.kind.foot) return false;
        return linked(g, ord);
      }
      case LINE_COMMAND: return linked(g, ord);
      case MOVE_FIRE_MOVE: {
        if (ord.size() > 4) return false;
        for (Piece p : ord) if (p.isLeader() || !p.kind.light()) return false;
        return true;
      }
      case MOUNTED_CHARGE: {
        if (ord.size() > 3) return false;
        if (g.scenario.option("BOARS_SNOUT")) {   // Boar's Snout: one foot unit and up to two foot units next to it
          for (Piece p : ord) if (p.isLeader() || !p.kind.foot) return false;
          if (ord.size() <= 1) return true;
          for (Piece hub : ord) { boolean all = true; for (Piece o : ord) if (o != hub && !g.board.adjacent(hub.hex, o.hex)) all = false; if (all) return true; }
          return false;
        }
        for (Piece p : ord) if (p.isLeader() || !p.kind.mounted()) return false;
        return true;
      }
      case FOOT_ONSLAUGHT: {
        if (ord.size() > 3) return false;
        for (Piece p : ord) if (p.isLeader() || !p.kind.foot) return false;
        return true;
      }
      case DARKEN_THE_SKY: case FIRE_AND_CLOSE: {
        if (ord.size() > 4) return false;
        for (Piece p : ord) if (p.isLeader() || !p.missile() || g.adjacentEnemy(p.hex, p.side)) return false;
        return true;
      }
      default: return false;
    }
  }

  static boolean troopFits(Card c, Kind k) {
    switch (c) {
      case ORDER_LIGHT: return k.light();
      case ORDER_MEDIUM: return k.medium();
      case ORDER_HEAVY: return k.heavy();
      default: return false;
    }
  }

  /** Section cards: every ordered piece fits one of its sections' allotments (a hex on a dotted line counts in either). */
  /** JB03: a baggage train hit by missile fire last enemy turn may not be ordered this turn. */
  static boolean stalled(Game g, Piece p) { return p.stallUntil != 0 && p.stallUntil == g.sideTurns(p.side) + 1; }
  private static boolean sectionFit(Game g, List<Piece> ord, Card c) {
    int[] cap = new int[3];
    for (Flank f : Flank.values()) { int o = c.orders(f); cap[f.ordinal()] = o < 0 ? g.command : o; }
    List<EnumSet<Flank>> need = new ArrayList<>();
    for (Piece p : ord) {
      if (p.hex == null) { Scenario.Reserve r = g.scenario.reserve(p.reserve); need.add(r != null && r.flank != null ? EnumSet.of(r.flank) : EnumSet.allOf(Flank.class)); }
      else if (!p.isLeader() && p.kind.wagon() && g.scenario.option("BAGGAGE_TRAIN", p.side)) need.add(EnumSet.allOf(Flank.class));   // JB03: from any section
      else need.add(stretched(g, p.hex));
    }
    return assign(need, 0, cap);
  }
  /** A piece's sections for a section card; SECTION_STRETCH:SIDE (2C02): a centre hex within 1 hex of the left (right)
   *  section also counts for left (right) section cards. */
  static EnumSet<Flank> stretched(Game g, Hex h) {
    EnumSet<Flank> f = g.board.flanks(h, g.active);
    if (!g.scenario.option("SECTION_STRETCH", g.active) || !f.contains(Flank.CENTER)) return f;
    f = EnumSet.copyOf(f);
    for (Hex n : g.board.neighbours(h)) for (Flank x : g.board.flanks(n, g.active)) if (x != Flank.CENTER) f.add(x);
    return f;
  }
  private static boolean assign(List<EnumSet<Flank>> need, int i, int[] cap) {
    if (i == need.size()) return true;
    for (Flank f : need.get(i)) if (cap[f.ordinal()] > 0) { cap[f.ordinal()]--; boolean ok = assign(need, i + 1, cap); cap[f.ordinal()]++; if (ok) return true; }
    return false;
  }

  /** Units (or lone leaders) in a chain of adjacent hexes. */
  static boolean linked(Game g, List<Piece> ord) {
    if (ord.size() <= 1) return true;
    Set<Hex> hs = new HashSet<>(); for (Piece p : ord) hs.add(p.hex);
    Deque<Hex> q = new ArrayDeque<>(); Set<Hex> seen = new HashSet<>();
    q.add(ord.get(0).hex); seen.add(ord.get(0).hex);
    while (!q.isEmpty()) { Hex h = q.poll(); for (Hex n : g.board.neighbours(h)) if (hs.contains(n) && seen.add(n)) q.add(n); }
    return seen.size() == hs.size();
  }

  // ------------------------------------------------------------------ Cry Havoc

  /** The symbol a Cry Havoc die would give this piece: a unit takes its own symbol, else a leader, else a flag (move only). */
  static int crySymbol(Game g, Piece p) {
    if (g.symbolsLeft == null) return -1;
    if (!p.isLeader() && g.symbolsLeft[p.kind.weight.ordinal()] > 0) return p.kind.weight.ordinal();
    if (g.symbolsLeft[S_LEADER] > 0) return S_LEADER;
    if (g.symbolsLeft[S_FLAG] > 0) return S_FLAG;
    return -1;
  }

  // ------------------------------------------------------------------ Leadership

  /** Leaders a Leadership card may be issued to (Left/Center/Right: in that section). */
  static List<Piece> leadershipLeaders(Game g) {
    List<Piece> l = new ArrayList<>();
    Flank f = g.effective.leadershipFlank();
    for (Piece p : g.own(g.active)) if (p.isLeader() && (f == null || g.board.flanks(p.hex, g.active).contains(f)) && counterSection(g, p.hex)) l.add(p);
    return l;
  }
  /** Counter Attack on Leadership Any Section: the orders are in the section the opponent chose. */
  private static boolean counterSection(Game g, Hex h) {
    if (g.played != Card.COUNTER_ATTACK || g.effective != Card.LEADERSHIP_ANY) return true;
    Set<Section> secs = g.lastLeadershipSections.get(g.active.other());
    if (secs == null) return true;
    for (Section s : g.board.screenSections(h)) if (secs.contains(s)) return true;
    return false;
  }

  private static boolean leadershipValid(Game g, List<Piece> ord, Piece added, Card c) {
    // The card's leader: an ordered leader (lone or attached; a Leadership leader never detaches, he moves with his unit).
    Piece leader = null;
    for (Piece p : ord) if (p.isLeader()) { if (leader != null) { if (p.id != g.leadershipLeader && leader.id != g.leadershipLeader) return false; } if (leader == null || p.id == g.leadershipLeader) leader = p; }
    if (leader == null && g.leadershipLeader > 0) leader = g.piece(g.leadershipLeader);
    if (leader == null) {
      // a unit chosen first takes the card's leader from its own hex, else from a neighbouring hex (the leader is then
      // ordered with it); only a unit with no eligible leader beside it is the "1 unit of your choice" alternative,
      // which an Inspired Leadership Action (a token already spent) does not allow
      if (ord.size() == 1) {
        Piece u = ord.get(0); List<Piece> ls = leadershipLeaders(g);
        Piece l = g.attachedLeader(u);
        if (l == null || !ls.contains(l)) { l = null; for (Piece c2 : ls) if (g.board.adjacent(c2.hex, u.hex) && counterSection(g, u.hex)) { l = c2; break; } }
        if (l != null) g.leadershipLeader = l.id;
        else if (g.ila != null) return false;
        if (l != null && !ilaFits(g, u)) return false;
        return true;
      }
      return false;
    }
    if (!leadershipLeaders(g).contains(leader)) return false;
    g.leadershipLeader = leader.id;
    Hex lh = leader.hex;
    List<Piece> others = new ArrayList<>();
    for (Piece p : ord) if (p != leader && !p.hex.equals(lh)) others.add(p);
    if (!lineAction(g) && others.size() > c.linkedHexes()) return false;
    // linked units may be in other sections (rule book: Leadership cards); only the leader is in the card's section
    for (Piece p : others) { if (!counterSection(g, p.hex)) return false; if (p.isLeader() && !g.isLoneLeader(p)) return false; if (!ilaFits(g, p)) return false; }
    Piece lu = g.unitAt(lh); if (lu != null && !ilaFits(g, lu)) return false;
    // linked: every hex joins the leader's hex through adjacent ordered hexes
    Set<Hex> hs = new HashSet<>(); for (Piece p : others) hs.add(p.hex);
    Deque<Hex> q = new ArrayDeque<>(); Set<Hex> seen = new HashSet<>(); q.add(lh);
    while (!q.isEmpty()) { Hex h = q.poll(); for (Hex n : g.board.neighbours(h)) if (hs.contains(n) && seen.add(n)) q.add(n); }
    return seen.size() == hs.size();
  }
  /** Darken the Sky and Fire and Close actions: ranged units may not be ordered next to an enemy unit or leader. */
  private static boolean ilaFits(Game g, Piece p) {
    if (g.ila == null || p.isLeader()) return true;
    if ((g.ila == Inspired.Leadership.DARKEN_THE_SKY || g.ila == Inspired.Leadership.FIRE_AND_CLOSE) && p.missile() && g.adjacentEnemy(p.hex, p.side)) return false;
    return true;
  }
  private static int linkedOrdered(Game g) {
    if (g.leadershipLeader <= 0) return 0;
    Hex lh = g.piece(g.leadershipLeader).hex; int n = 0;
    for (Piece p : orderedPieces(g)) if (p.id != g.leadershipLeader && !java.util.Objects.equals(p.hex, lh)) n++;
    return n;
  }

  // ------------------------------------------------------------------ input

  static void accept(Game g, Action a) {
    switch (a.type) {
      case ORDER: {
        Piece p = g.piece(a.intArg(0));
        g.need(p.side == g.active && !p.gone && !p.royal, "err.notYours");
        if (p.hex == null && g.scenario.reserve(p.reserve) != null && g.scenario.reserve(p.reserve).single) {   // one order per piece entering
          g.need(canAddReserve(g, p), "err.cannotOrder", Msg.p(p), g.effective);
          if (g.scenario.reserve(p.reserve).token && !g.boxTokenPaid) { g.spend(g.active, Msg.k("bfa.REENTER")); g.boxTokenPaid = true; }   // JB06
          p.ordered = true;
          if (p.isLeader() && g.effective.group == Card.Group.LEADERSHIP) g.leadershipLeader = p.id;
          g.log("log.orderedToEnter", Msg.p(p));
          if (remaining(g) == 0) { done(g); return; }
          orderDecision(g); return;
        }
        if (p.hex == null) {   // a reserve called in: the card orders its whole force
          g.need(orderedCount(g) == 0 && reserveCallable(g, p), "err.cannotOrder", Msg.p(p), g.effective);
          for (Piece q : g.reserves(g.active)) if (p.reserve.equals(q.reserve)) q.ordered = true;
          g.log("log.reserveCalled", g.active, p.reserve);
          Moves.begin(g); return;
        }
        g.need(canAdd(g, p), "err.cannotOrder", Msg.p(p), g.effective);
        if (p.noble != null) { g.push(new Wotr.NobleRoll(p)); return; }   // Bosworth: the noble must declare first
        if (g.effective == Card.CRY_HAVOC && !g.oneUnitChoice) {
          int sym = crySymbol(g, p);
          g.symbolsLeft[sym]--; g.cryUse.put(p.id, sym);
          if (p.isLeader() && !g.isLoneLeader(p)) p.detached = true; else p.ordered = true;
          if (sym == S_FLAG) { p.moveOnly = true; g.log("log.orderedMoveOnly", Msg.p(p)); } else g.log("log.ordered", Msg.p(p));
          if (remaining(g) == 0) { done(g); return; }
          orderDecision(g); return;
        }
        Piece with = null;   // the unit an attached leader is ordered with: the log names it too (Mark, 8 Dec 2026)
        if (p.isLeader() && !g.isLoneLeader(p)) {
          if (g.effective.group == Card.Group.LEADERSHIP && !g.oneUnitChoice) { p.ordered = true; Piece u = g.unitAt(p.hex); if (u != null && u != p) { u.ordered = true; with = u; } }
          else p.detached = true;
        } else p.ordered = true;
        if (g.effective.group == Card.Group.LEADERSHIP && !g.oneUnitChoice) {
          valid(g, p);   // fixes the card's leader
          if (g.leadershipLeader > 0) { Piece l = g.piece(g.leadershipLeader); l.ordered = true; Piece u = g.unitAt(l.hex); if (u != null) u.ordered = true; }
        }
        if (with != null) g.log("log.orderedWith", Msg.p(p), Msg.p(with)); else g.log("log.ordered", Msg.p(p));
        orderGroup(g, p);
        if (remaining(g) == 0) { done(g); return; }
        orderDecision(g);
        break;
      }
      case UNORDER: {
        Piece p = g.piece(a.intArg(0));
        g.need(p.ordered || p.detached, "err.notOrdered");
        g.need(canUnorder(g, p), "err.cannotUnorder", Msg.p(p));
        p.ordered = false; p.detached = false; p.moveOnly = false;
        Integer sym = g.cryUse.remove(p.id); if (sym != null) g.symbolsLeft[sym]++;
        if (p.id == g.leadershipLeader) { g.leadershipLeader = 0; Piece u = g.unitAt(p.hex); if (u != null) u.ordered = false; }
        if (!orderedPieces(g).isEmpty() && g.effective.group == Card.Group.LEADERSHIP && g.leadershipLeader > 0) g.need(valid(g, null), "err.breaksChain");
        orderDecision(g);
        break;
      }
      case SPEND: {
        if ("CAMP".equals(a.arg(0))) { placeCamp(g, g.piece(a.intArg(1))); break; }
        if ("RELEASE".equals(a.arg(0))) { Arsuf.release(g); orderDecision(g); break; }   // JB01
        if ("ORDER_LEADER".equals(a.arg(0))) { Byzantine.orderLeader(g, g.piece(a.intArg(1))); orderDecision(g); break; }
        if ("ONE_UNIT".equals(a.arg(0))) { g.need(oneUnitOffered(g), "err.notLegalNow"); g.oneUnitChoice = true; g.log("log.oneUnitTaken", g.active, g.effective); orderDecision(g); break; }
        if ("CALL".equals(a.arg(0))) { Wotr.callByDiscard(g, a.arg(1), Card.valueOf(a.arg(2))); orderDecision(g); break; }
        g.need("RALLY_ON_LEADER".equals(a.arg(0)) && orderedCount(g) == 0, "err.notLegalNow");
        Battlefield.rallyOnLeader(g, g.piece(a.intArg(1)));
        break;
      }
      case ORDERS_DONE: done(g); break;
      default: throw g.err("err.orderOrFinish");
    }
  }

  /**
   * Mark, 4 Nov 2026: an order may be taken back until the first battle or anything else that rolls dice (a marsh check,
   * say): from the movement or combat phase the orders re-open. A piece that has moved keeps its order; cards that order
   * by themselves (Clash of Shields, Leaders, Rally) and called-in reserves are not re-opened.
   */
  static boolean canUnorder(Game g, Piece p) {
    if (!(p.ordered || p.detached) || p.side != g.active || p.gone || p.hex == null) return false;
    if (g.catchUpLocked.contains(p.id)) return false;   // a catch-up keeps the last turn's orders (CatchUp)
    if (p.moved > 0 || p.moveDone || p.secondMoveDone || p.battled || p.fires > 0) return false;
    if (p.id == g.leadershipLeader) { Piece u = g.unitAt(p.hex); if (u != null && (u.moved > 0 || u.moveDone)) return false; }
    Card c = g.effective;
    if (c == null || c == Card.CLASH_OF_SHIELDS || c == Card.LEADERS || c == Card.RALLY) return false;
    if (g.ila == Inspired.Leadership.RALLY) return false;
    if (c.group == Card.Group.LEADERSHIP && !g.oneUnitChoice && g.leadershipLeader > 0 && !keepsChain(g, p)) return false;
    if (g.phase == Phase.ORDER) return true;
    if (g.phase != Phase.MOVE && g.phase != Phase.COMBAT) return false;
    return g.rolls.size() == g.rollsAtOrders && !Combat.anyBattled(g) && g.procs.isEmpty();
  }
  /** Leadership: the remaining orders still form the leader's linked group without this piece. */
  private static boolean keepsChain(Game g, Piece p) {
    boolean o = p.ordered, d = p.detached; int lead = g.leadershipLeader;
    if (p.id == lead) { int others = 0; Hex lh = p.hex; for (Piece q : orderedPieces(g)) if (q != p && !q.hex.equals(lh)) others++; return others == 0; }
    p.ordered = false; p.detached = false;
    try { return orderedPieces(g).isEmpty() || valid(g, null); } finally { p.ordered = o; p.detached = d; g.leadershipLeader = lead; }
  }
  /** Take back an order from the movement or combat phase: the orders re-open. */
  static void reopen(Game g, Action a) {
    Piece p = g.piece(a.intArg(0));
    g.need(canUnorder(g, p), "err.cannotUnorder", Msg.p(p));
    g.phase = Phase.ORDER;
    g.log("log.ordersReopened", g.active);
    accept(g, a);
  }

  static void done(Game g) {
    g.rollsAtOrders = g.rolls.size();
    if (g.effective == Card.CRY_HAVOC && !g.oneUnitChoice) for (Piece p : orderedPieces(g)) p.extraDice = 1;
    for (Piece p : orderedPieces(g)) if (p.ordered && !p.isLeader()) p.ilaUnit = g.ila != null;
    if (g.effective.group == Card.Group.LEADERSHIP && g.leadershipLeader > 0) {
      Piece l = g.piece(g.leadershipLeader);
      Set<Section> secs = EnumSet.noneOf(Section.class); if (l.hex != null) secs.addAll(g.board.screenSections(l.hex));   // 006: Pharas still off the battlefield
      if (g.effective == Card.LEADERSHIP_ANY && l.hex != null) g.lastLeadershipSections.put(g.active, secs);
    }
    if (orderedPieces(g).isEmpty() && !(g.effective == Card.LEADERS)) { g.noOrdersPossible(); return; }
    if (g.ila == Inspired.Leadership.RALLY && g.leadershipLeader > 0) {
      rollSymbols(g, "roll.rally");
      g.push(new RallyProc(true));
      return;
    }
    afterOrders(g);
  }
  /** Fire and Close units fire before any movement; everyone else moves first. */
  static void afterOrders(Game g) {
    for (Piece p : orderedPieces(g)) if (p.hidden) { p.hidden = false; g.log("log.ambushRevealed", Msg.p(p)); }   // Towton: the ambush is sprung once ordered
    for (Piece p : orderedPieces(g)) if (!p.isLeader() && Modes.mode(g, p) == Mode.FIRE_CLOSE) { Combat.beginFire(g); return; }
    Moves.begin(g);
  }

  /** A single reserve piece may take an order now: its card, room to enter, and the orders still legal with it. */
  static boolean canAddReserve(Game g, Piece p) {
    if (p.ordered || g.oneUnitChoice || !reserveCallable(g, p)) return false;
    p.ordered = true; int lead = g.leadershipLeader;
    try {
      if (g.effective.group == Card.Group.LEADERSHIP) return reserveLeadership(g, p);
      return valid(g, p);
    } finally { p.ordered = false; g.leadershipLeader = lead; }
  }
  /** Leadership: an off-board leader orders himself and up to the card's linked number of his reserve's units (Dara FAQ). */
  private static boolean reserveLeadership(Game g, Piece added) {
    Flank f = g.effective.leadershipFlank();
    Scenario.Reserve r = g.scenario.reserve(added.reserve);
    if (f != null && r.flank != f) return false;
    List<Piece> ord = orderedPieces(g);
    Piece leader = null; int units = 0;
    for (Piece p : ord) {
      if (p.hex != null || !added.reserve.equals(p.reserve)) return false;   // no mixing with units on the battlefield
      if (p.isLeader()) { if (leader != null) return false; leader = p; } else units++;
    }
    if (leader == null) return units == 1 ? hasReserveLeader(g, added.reserve) : false;
    return units <= g.effective.linkedHexes();
  }
  private static boolean hasReserveLeader(Game g, String group) { for (Piece p : g.reserves(g.active)) if (p.isLeader() && group.equals(p.reserve)) return true; return false; }

  /** A reserve may be called in by one of its cards, after its side's first turns. */
  static boolean reserveCallable(Game g, Piece p) {
    if (p.reserve == null || p.hex != null || g.oneUnitChoice) return false;
    Scenario.Reserve r = g.scenario.reserve(p.reserve);
    if (p.boxWith != 0) return false;   // JB06: comes back with his unit
    if (r != null && r.token && !g.boxTokenPaid && !g.canSpend(p.side)) return false;   // JB06: the box costs a token
    return r != null && !r.discard && r.atBanners == 0 && r.side == p.side && r.cards.contains(g.effective) && g.sideTurns(p.side) >= r.afterTurns && !Moves.entryHexes(g, p).isEmpty();
  }

  // ------------------------------------------------------------------ Rally

  /**
   * Rally (card): each unit symbol rolled rallies one block in an under-strength unit of that type anywhere; a leader
   * symbol rallies a block in any unit, or puts a lost leader back with a unit that has just rallied. Rallied units are
   * ordered. Rally (Inspired Leadership Action): the same, for the units the Leadership card ordered.
   */
  static final class RallyProc implements Game.Proc {
    final boolean orderedOnly; final Set<Integer> rallied = new TreeSet<>();
    RallyProc(boolean orderedOnly) { this.orderedOnly = orderedOnly; }
    @Override public Decision run(Game g) {
      List<Integer> ok = new ArrayList<>();
      for (Piece u : g.units(g.active)) if (rallyable(g, u) && symbolFor(g, u) >= 0) ok.add(u.id);
      boolean newLeader = canNewLeader(g);
      if (ok.isEmpty() && !newLeader) { finish(g); return null; }
      Decision d = g.dec(Decision.Kind.SELECT_PIECE, g.active, "prompt.rally", g.symbolsLeft[0], g.symbolsLeft[1], g.symbolsLeft[2], g.symbolsLeft[3]);
      d.pieces.addAll(ok); d.canDecline = true;
      if (newLeader) d.options.add("NEW_LEADER");
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      if (a.type == Action.Type.DECLINE) { g.procs.pop(); finish(g); return true; }
      if (a.type == Action.Type.SELECT_PIECE && "NEW_LEADER".equals(a.arg(0))) {
        if (!canNewLeader(g)) return false;
        Piece u = g.piece(a.intArg(1));
        if (!rallied.contains(u.id) || g.attachedLeader(u) != null || u.gone) return false;
        Piece l = lostLeader(g);
        g.symbolsLeft[S_LEADER]--;
        l.gone = false; l.hex = u.hex; l.blocks = 1;
        g.log("log.newLeader", Msg.p(l), Msg.p(u));
        return true;
      }
      if (a.type != Action.Type.SELECT_PIECE) return false;
      Piece u = g.piece(a.intArg(0));
      if (u.side != g.active || !rallyable(g, u)) return false;
      int s = symbolFor(g, u); if (s < 0) return false;
      g.symbolsLeft[s]--;
      u.blocks++; u.ordered = true; rallied.add(u.id);
      g.log("log.rallied", Msg.p(u), u.blocks);
      return true;
    }
    private boolean rallyable(Game g, Piece u) {
      if (u.gone || u.isLeader() || u.blocks >= u.startBlocks || u.hex == null) return false;
      return !orderedOnly || u.ordered;
    }
    private boolean canNewLeader(Game g) {
      if (orderedOnly || g.symbolsLeft[S_LEADER] <= 0 || lostLeader(g) == null) return false;
      for (int id : rallied) { Piece u = g.piece(id); if (!u.gone && g.attachedLeader(u) == null) return true; }
      return false;
    }
    /** A leader block this side has lost (rule book, Rally: "an unused Leader block" - see the handover ruling). */
    private Piece lostLeader(Game g) { for (Piece p : g.pieces) if (p.isLeader() && p.side == g.active && p.gone && p.hex == null) return p; return null; }
    private void finish(Game g) {
      if (orderedCount(g) == 0) { g.noOrdersPossible(); return; }
      if (orderedOnly) afterOrders(g); else { g.rollsAtOrders = g.rolls.size(); Moves.begin(g); }
    }
  }
  /** The symbol a Rally die gives this unit: its own symbol first, else a leader symbol; -1 if none left. */
  static int symbolFor(Game g, Piece u) {
    int w = u.kind.weight.ordinal();
    if (g.symbolsLeft[w] > 0) return w;
    return g.symbolsLeft[S_LEADER] > 0 ? S_LEADER : -1;
  }
}
