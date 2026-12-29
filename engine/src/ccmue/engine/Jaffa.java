package ccmue.engine;

import ccue.engine.Side;
import ccue.engine.Msg;
import ccmue.engine.Board.*;
import ccmue.engine.Game.Phase;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * JB04 and JB05 Jaffa, 1192 (commandsandcolors.net, Joe Bisio): mounting and dismounting, Saladin's reluctance, Richard's
 * ferocity and his escape by sea, the Sudanese who strike their own army, the Genoese sailors Richard rallies, and the
 * banner for ending a move on the enemy's baseline. Game-only rules: each is switched on by its own scenario line, so no
 * other battle sees them.
 */
final class Jaffa {
  private Jaffa() {}

  static boolean in(Game g, String zone, Hex h) { Set<Hex> z = g.scenario.zones.get(zone); return h != null && z != null && z.contains(h); }

  // =============================================================== mounting and dismounting (MOUNT_SWAP:SIDE)

  /** The foot counterpart a mounted unit becomes (null: it may not dismount). NO_DISMOUNT_HC:SIDE keeps heavy cavalry mounted. */
  static Kind footOf(Game g, Piece p) {
    if (p.isLeader() || p.kind == null) return null;
    if (g.scenario.option("KNIGHT_DISMOUNT", p.side))   // JB01 Arsuf: only knights, never mounted again
      return p.kind == Kind.HKC ? Kind.K : p.kind == Kind.HHKC ? Kind.HK : p.kind == Kind.THKC ? Kind.TK : null;
    if (!g.scenario.option("MOUNT_SWAP", p.side)) return null;
    switch (p.kind) {
      case LBC: case TLBC: return Kind.LB;
      case MC: return p.bow ? Kind.AB : Kind.M;
      case LC: return Kind.A;
      case MXBC: return Kind.MXB;
      case HC: return g.scenario.option("NO_DISMOUNT_HC", p.side) ? null : Kind.H;
      case HKC: case THKC: case HHKC: return Kind.K;
      default: return null;
    }
  }
  /** Ordered, has neither moved nor battled, and no enemy unit or leader within 2 hexes: it may change instead of moving or firing. */
  private static boolean ready(Game g, Piece p) {
    boolean knights = g.scenario.option("KNIGHT_DISMOUNT", p.side);
    if (!(knights || g.scenario.option("MOUNT_SWAP", p.side)) || g.phase != Phase.COMBAT || p.side != g.active || p.gone || p.hex == null || p.isLeader()) return false;
    if (!p.ordered || p.moved > 0 || p.battled || p.fires > 0) return false;
    if (knights) return !g.adjacentEnemyUnit(p.hex, p.side);   // JB01: not next to an enemy unit
    for (Piece e : g.pieces) if (!e.gone && e.hex != null && e.side != p.side && !(e.kind != null && e.kind.wagon()) && Board.distance(e.hex, p.hex) <= 2) return false;
    return true;
  }
  static int lightBowsDismounted(Game g, Side s) { int n = 0; for (String k : g.scored) if (k.startsWith("lbcDown:" + s + ":")) n++; return n; }
  static boolean canDismount(Game g, Piece p) {
    if (!ready(g, p)) return false;
    Kind f = footOf(g, p);
    if (f == null) return false;
    if (g.scenario.option("KNIGHT_DISMOUNT", p.side)) { int n = 0; for (String k : g.scored) if (k.startsWith("kDown:" + p.side + ":" + f + ":")) n++; return n < (f == Kind.K ? 2 : 1); }   // JB01: 2 knights, 1 Hospitaller, 1 Templar
    return f != Kind.LB || lightBowsDismounted(g, p.side) < 3;   // at most 3 light bow cavalry become light bow infantry
  }
  /** A unit that dismounted may mount again (never foot knights), but not in a Town or Citadel hex. */
  static boolean canMount(Game g, Piece p) {
    return g.scenario.option("MOUNT_SWAP", p.side) && ready(g, p) && p.mountedKind != null && p.kind != Kind.K && !in(g, "TOWN", p.hex) && !in(g, "CITADEL", p.hex);
  }
  static void dismount(Game g, Piece p) {
    g.need(canDismount(g, p), "err.cannotDismount", Msg.p(p));
    Kind f = footOf(g, p);
    if (f == Kind.LB) g.scored.add("lbcDown:" + p.side + ":" + p.id);
    if (g.scenario.option("KNIGHT_DISMOUNT", p.side)) g.scored.add("kDown:" + p.side + ":" + f + ":" + p.id);
    p.mountedKind = p.kind; p.mountedArt = p.art; p.mountedBow = p.bow;
    p.kind = f; p.bow = false; p.art = footArt(p.art, f);
    p.battled = true; p.noBattle = true;
    g.log("log.jaffaDismounts", Msg.p(p));
  }
  static void mount(Game g, Piece p) {
    g.need(canMount(g, p), "err.cannotDismount", Msg.p(p));
    p.kind = p.mountedKind; p.art = p.mountedArt; p.bow = p.mountedBow; p.mountedKind = null; p.mountedArt = null; p.mountedBow = false;
    p.battled = true; p.noBattle = true;
    g.log("log.mounts", Msg.p(p));
  }
  /** The foot sticker of the same army (Crusader art crus_, the Muslim armies' sar_/mide_). */
  static String footArt(String art, Kind f) {
    boolean crus = art != null && art.startsWith("crus_");
    switch (f) {
      case LB: return crus ? "crus_inf_LB" : "sar_inf_lb";
      case AB: return crus ? "crus_inf_aux" : "mide_inf_auxbow";
      case A: return crus ? "crus_inf_aux" : "sar_inf_aux";
      case M: return crus ? "crus_inf_mi" : "sar_inf_mi";
      case MXB: return "crus_inf_MXB";
      case H: return crus ? "crus_inf_hi" : "hun_inf_hi";
      case K: return "crus_inf_k";
      case HK: return "crus_inf_HK";
      case TK: return "crus_inf_TK";
      default: return art;
    }
  }

  // =============================================================== Saladin's reluctance (RELUCTANT_<mark>)

  /** The leader (or the unit he is attached to) may not move, or advance, next to an enemy unit. */
  static boolean reluctant(Game g, Piece p) {
    Piece l = p.isLeader() ? p : g.attachedLeader(p);
    return l != null && l.mark != null && g.scenario.option("RELUCTANT_" + l.mark);
  }

  // =============================================================== Richard's ferocity (FEROCITY_<mark>)

  /** The leader with the mark, attached to this unit (or the leader himself when alone). */
  static boolean ferocious(Game g, Piece p) {
    if (p == null || p.gone || p.hex == null) return false;
    Piece l = p.isLeader() ? p : g.attachedLeader(p);
    return l != null && l.mark != null && g.scenario.option("FEROCITY_" + l.mark);
  }

  // =============================================================== Retreat & Panic while a leader lives (panicwhile:)

  static boolean panicWhile(Game g, Piece u) {
    String m = g.scenario.panicWhile.get(u.side);
    if (m == null) return false;
    for (Piece l : g.pieces) if (l.isLeader() && l.side != u.side && m.equals(l.mark) && !l.gone) return true;
    return false;
  }

  // =============================================================== the sea (SEA_<mark>)

  /** The leader may evade off his baseline into the sea: a helmet and he drowns, otherwise he comes back later. */
  static boolean sea(Game g, Piece l) { return l.isLeader() && l.mark != null && g.scenario.option("SEA_" + l.mark); }
  static void intoSea(Game g, Piece l) {
    List<Face> f = g.rollDice(1);
    boolean drowns = f.get(0) == Face.LEADER;
    Game.Roll r = g.showRoll(l.side, Msg.of("roll.sea", Msg.p(l)), f, l.id);
    r.hitsOn(EnumSet.of(Face.LEADER)); r.result = Msg.of(drowns ? "result.drowns" : "result.sailsAway");
    if (drowns) { g.log("log.drowns", Msg.p(l)); g.eliminate(l, null); return; }
    l.hex = null; l.reserve = "SEA";
    l.seaReturn = g.sideTurns(l.side) + (g.active == l.side ? 1 : 0) + 2;   // back at the end of his side's second card play from now
    g.log("log.toSea", Msg.p(l));
  }
  /** Where the leader may land: his own baseline, not on an enemy, not with another leader. */
  static List<Hex> landing(Game g, Piece l) {
    List<Hex> out = new ArrayList<>();
    for (Hex h : g.board.allHexes()) {
      if (!g.board.isBaseline(h, l.side) || g.board.impassable(h) || !Moves.enterable(g, l, h) || g.leaderAt(h) != null) continue;
      Piece u = g.unitAt(h); if (u != null && u.side != l.side) continue;
      out.add(h);
    }
    return out;
  }
  static final class SeaReturn implements Game.Proc {
    final int leader; boolean asked;
    SeaReturn(Piece l) { leader = l.id; }
    @Override public Decision run(Game g) {
      if (asked) return null;
      Piece l = g.piece(leader);
      List<Hex> hs = landing(g, l);
      if (hs.isEmpty()) { l.seaReturn += 1; return null; }   // nowhere to land: he tries again a turn later
      asked = true;
      Decision d = g.dec(Decision.Kind.ADVANCE, l.side, "prompt.seaLand", Msg.p(l));
      d.hexes.addAll(hs); d.subject = l.id;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      Piece l = g.piece(leader);
      List<Hex> hs = landing(g, l);
      Hex to = a.type == Action.Type.DECLINE ? hs.get(0) : a.type == Action.Type.ADVANCE ? Board.parse(a.arg(0)) : null;
      if (to == null || !hs.contains(to)) return false;
      g.procs.pop();
      l.hex = to; l.reserve = null; l.seaReturn = 0;
      g.log("log.landsFromSea", Msg.p(l), to);
      Piece u = g.unitAt(to); if (u != null) g.log("log.leaderAttaches", Msg.p(l), Msg.p(u));
      return true;
    }
  }

  // =============================================================== the end of a turn: the Sudanese, the sea

  /** Work at the end of the active side's turn; true when a procedure was pushed. */
  static boolean endOfTurn(Game g) {
    if (g.phase == Phase.OVER) return false;
    boolean pushed = false;
    for (Piece l : g.pieces) if (l.isLeader() && !l.gone && l.hex == null && l.seaReturn != 0 && l.side == g.active && g.sideTurns(l.side) + 1 >= l.seaReturn) { g.push(new SeaReturn(l)); pushed = true; }
    Scenario.Enforcer e = g.scenario.enforcer;
    if (e != null && e.side == g.active) {
      List<Face> f = g.rollDice(1);
      boolean on = e.faces.indexOf("LMHEFS".charAt(f.get(0).ordinal())) >= 0;
      Game.Roll r = g.showRoll(e.side, Msg.of("roll.enforcer", e.side), f, -1);
      EnumSet<Face> ok = EnumSet.noneOf(Face.class); for (char ch : e.faces.toCharArray()) ok.add(Face.values()["LMHEFS".indexOf(ch)]);
      r.hitsOn(ok); r.result = Msg.of(on ? "result.enforcerYes" : "result.enforcerNo");
      if (on && !Enforcer.candidates(g, e).isEmpty()) { g.log("log.enforcerYes", e.side); g.push(new Enforcer()); pushed = true; }
      else g.log(on ? "log.enforcerNone" : "log.enforcerNo", e.side);
    }
    return pushed;
  }

  /** The Sudanese: the side takes one enemy unit with the mark, moves it a hex (or not) and has it strike a neighbouring
   *  unit of its own army (not of its own kind, not the excluded leader's): losses only, no Battle Back, no support. */
  static final class Enforcer implements Game.Proc {
    int stage, unit; Hex to;
    static List<Piece> targets(Game g, Scenario.Enforcer e, Piece mi, Hex at) {
      List<Piece> l = new ArrayList<>();
      for (Hex n : g.board.neighbours(at)) {
        Piece u = g.unitAt(n);
        if (u == null || u.side != mi.side || u == mi || u.kind == mi.kind || (e.mark.equals(u.mark))) continue;
        Piece led = g.attachedLeader(u);
        if (led != null && e.exclude != null && e.exclude.equals(led.mark)) continue;
        l.add(u);
      }
      return l;
    }
    static List<Hex> moves(Game g, Scenario.Enforcer e, Piece mi) {
      List<Hex> out = new ArrayList<>();
      if (!targets(g, e, mi, mi.hex).isEmpty()) out.add(mi.hex);
      for (Hex n : g.board.neighbours(mi.hex)) {
        if (g.occupied(n) || g.leaderAt(n) != null || g.wagonAt(n) != null || !Moves.enterable(g, mi, n)) continue;
        Hex was = mi.hex; mi.hex = n;
        boolean any = !targets(g, e, mi, n).isEmpty();
        mi.hex = was;
        if (any) out.add(n);
      }
      return out;
    }
    static List<Piece> candidates(Game g, Scenario.Enforcer e) {
      List<Piece> l = new ArrayList<>();
      for (Piece u : g.units(e.side.other())) if (e.mark.equals(u.mark) && g.attachedLeader(u) == null && !moves(g, e, u).isEmpty()) l.add(u);
      return l;
    }
    @Override public Decision run(Game g) {
      Scenario.Enforcer e = g.scenario.enforcer;
      if (stage == 0) {
        List<Piece> c = candidates(g, e);
        if (c.isEmpty()) return null;
        Decision d = g.dec(Decision.Kind.SELECT_PIECE, e.side, "prompt.enforcerPick", e.side);
        for (Piece u : c) d.pieces.add(u.id);
        return d;
      }
      Piece mi = g.piece(unit);
      if (stage == 1) {
        Decision d = g.dec(Decision.Kind.ADVANCE, e.side, "prompt.enforcerMove", Msg.p(mi));
        d.hexes.addAll(moves(g, e, mi)); d.subject = mi.id;
        return d;
      }
      if (stage == 2) {
        Decision d = g.dec(Decision.Kind.BONUS_ATTACK, e.side, "prompt.enforcerTarget", Msg.p(mi));
        for (Piece t : targets(g, e, mi, mi.hex)) d.hexes.add(t.hex);
        d.subject = mi.id;
        return d;
      }
      return null;
    }
    @Override public boolean accept(Game g, Action a) {
      Scenario.Enforcer e = g.scenario.enforcer;
      if (stage == 0) {
        if (a.type != Action.Type.SELECT_PIECE && a.type != Action.Type.DECLINE) return false;
        Piece u = a.type == Action.Type.DECLINE ? candidates(g, e).get(0) : g.piece(a.intArg(0));   // no choice made: the first
        if (u == null || !candidates(g, e).contains(u)) return false;
        unit = u.id; stage = 1; g.log("log.enforcerTakes", e.side, Msg.p(u));
        return true;
      }
      Piece mi = g.piece(unit);
      if (stage == 1) {
        List<Hex> ms = moves(g, e, mi);
        Hex h = a.type == Action.Type.DECLINE ? (ms.contains(mi.hex) ? mi.hex : ms.get(0)) : a.type == Action.Type.ADVANCE ? Board.parse(a.arg(0)) : null;
        if (h == null || !ms.contains(h)) return false;
        if (!h.equals(mi.hex)) { Hex from = mi.hex; g.noteStep(mi, from, h); mi.hex = h; g.log("log.enforcerMoves", Msg.p(mi), from, h); }
        stage = 2;
        return true;
      }
      if (stage == 2) {
        List<Piece> ts = targets(g, e, mi, mi.hex);
        Piece t = null;
        if (a.type == Action.Type.DECLINE) t = ts.get(0);
        else if (a.type == Action.Type.BONUS_ATTACK) { Hex h = Board.parse(a.arg(0)); for (Piece x : ts) if (x.hex.equals(h)) t = x; }
        if (t == null) return false;
        g.procs.pop();
        int n = Math.max(1, Combat.diceByRules(g, mi, t));
        List<Face> f = g.rollDice(n);
        int hits = 0; for (Face x : f) if (x == Face.SWORD || (x.weight() != null && x.weight() == t.kind.weight)) hits++;
        Game.Roll r = g.showRoll(e.side, Msg.of("roll.enforcerStrike", Msg.p(mi), Msg.p(t)), f, t.id);
        EnumSet<Face> hf = EnumSet.of(Face.SWORD, Face.of(t.kind.weight)); r.hitsOn(hf);
        r.result = Msg.of("result.hits", hits, 0);
        g.log("log.enforcerStrikes", Msg.p(mi), Msg.p(t), Msg.dice(f), hits);
        if (hits > 0) g.removeBlocks(t, hits, null);
        return true;
      }
      return false;
    }
  }

  // =============================================================== after the moves: the Genoese, the baseline banner

  /** Before the battles: the once-a-game banner for an ordered move ended on the rows (onceat ... moved), then Richard's
   *  attempt to rally the Genoese sailors. True when a procedure was pushed. */
  static boolean afterMoves(Game g) {
    for (int i = 0; i < g.scenario.onces.size() && g.phase != Phase.OVER; i++) {
      Scenario.Once o = g.scenario.onces.get(i);
      if (!o.moved || o.side != g.active || g.scored.contains("once:" + i)) continue;
      int n = 0;
      for (Piece u : g.units(g.active)) if (u.ordered && u.moveDone && u.moved > 0 && !(o.mounted && !u.kind.mounted()) && (o.rows.contains(u.hex.r) || o.hexes.contains(u.hex))) n++;
      if (n < o.n) continue;
      g.scored.add("once:" + i); g.log("log.onceBanner", g.active, o.name);
      g.gainBanner(g.active, Msg.of("banner.once", o.name));
    }
    if (g.phase == Phase.OVER) return false;
    Scenario.Sailors s = g.scenario.sailors;
    if (s == null || s.side != g.active || g.scored.contains("sailors:" + g.turn)) return false;
    Piece l = null; for (Piece p : g.pieces) if (p.isLeader() && !p.gone && p.hex != null && p.side == s.side && s.mark.equals(p.mark)) l = p;
    if (l == null || !(in(g, "GAP", l.hex) || in(g, "TOWN", l.hex) || in(g, "CITADEL", l.hex))) return false;
    Piece u = g.unitAt(l.hex);
    boolean moved = (l.moved > 0 && (l.ordered || l.detached)) || (u != null && u.side == l.side && u.ordered && u.moved > 0);
    if (!moved) return false;
    boolean threat = false;
    Set<Hex> jaffa = g.scenario.zones.getOrDefault("JAFFA", Collections.emptySet());
    for (Piece e : g.units(s.side.other())) { if (jaffa.contains(e.hex)) threat = true; else for (Hex h : jaffa) if (g.board.adjacent(e.hex, h)) threat = true; }
    if (!threat) return false;
    Piece sailor = null; for (Piece p : g.reserves(s.side)) if (s.group.equals(p.reserve) && !p.gone) { sailor = p; break; }
    if (sailor == null) return false;
    g.scored.add("sailors:" + g.turn);
    List<Face> f = g.rollDice(1);
    boolean ok = s.faces.indexOf("LMHEFS".charAt(f.get(0).ordinal())) >= 0;
    Game.Roll r = g.showRoll(s.side, Msg.of("roll.sailors", Msg.p(l)), f, l.id);
    EnumSet<Face> hf = EnumSet.noneOf(Face.class); for (char ch : s.faces.toCharArray()) hf.add(Face.values()["LMHEFS".indexOf(ch)]);
    r.hitsOn(hf); r.result = Msg.of(ok ? "result.sailorsYes" : "result.sailorsNo");
    if (!ok) { g.log("log.sailorsNo", Msg.p(l)); return false; }
    if (u == null) { place(g, sailor, l.hex); return false; }
    if (Place.hexes(g, sailor, l.hex).isEmpty()) { g.log("log.sailorsNoRoom", Msg.p(l)); return false; }
    g.push(new Place(sailor, l.hex)); return true;
  }
  static void place(Game g, Piece p, Hex h) {
    p.hex = h; p.reserve = null; p.moveDone = true; p.battled = true;   // ashore this turn: no move, no battle
    g.log("log.sailorsRally", Msg.p(p), h);
  }
  static final class Place implements Game.Proc {
    final int unit; final Hex near; boolean asked;
    Place(Piece p, Hex near) { unit = p.id; this.near = near; }
    static List<Hex> hexes(Game g, Piece p, Hex near) {
      List<Hex> out = new ArrayList<>();
      for (Hex n : g.board.neighbours(near)) if (!g.occupied(n) && g.leaderAt(n) == null && g.wagonAt(n) == null && Moves.enterable(g, p, n)) out.add(n);
      return out;
    }
    @Override public Decision run(Game g) {
      if (asked) return null;
      asked = true;
      Piece p = g.piece(unit);
      Decision d = g.dec(Decision.Kind.ADVANCE, p.side, "prompt.sailorsPlace", Msg.p(p));
      d.hexes.addAll(hexes(g, p, near));
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      Piece p = g.piece(unit);
      List<Hex> hs = hexes(g, p, near);
      Hex to = a.type == Action.Type.DECLINE ? hs.get(0) : a.type == Action.Type.ADVANCE ? Board.parse(a.arg(0)) : null;
      if (to == null || !hs.contains(to)) return false;
      g.procs.pop(); place(g, p, to);
      return true;
    }
  }
}
