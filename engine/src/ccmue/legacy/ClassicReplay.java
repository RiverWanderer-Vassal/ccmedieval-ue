// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.legacy;

import ccmue.engine.Action;
import ccmue.engine.Board;
import ccmue.engine.Board.Hex;
import ccmue.engine.Card;
import ccmue.engine.Decision;
import ccmue.engine.Game;
import ccmue.engine.Piece;
import ccmue.engine.Scenario;
import ccmue.engine.Types;
import ccmue.engine.Types.Face;
import ccue.engine.Msg;
import ccue.engine.Side;
import java.util.*;
import java.util.regex.*;

/**
 * A classic Medieval module's log played again as a Medieval UE game (from CCA's V4Replay, Mark 27 Nov 2026: import a
 * classic log, send it straight to video, and save it as a native UE game; for CCM, Mark 29 Dec 2026). The classic log
 * has no turn lines: a turn begins with its card ("* Mark (Player 1) plays "Forward" card *") and ends with "(Mark)
 * Player 1 - Ends Turn"; which seat is which side comes from its Inspired Action lines. The UE engine plays each turn by its own rules, steered by the log: the card the
 * player played, the units he ordered and moved, his attacks with the dice he rolled, the retreats and advances he
 * made, the cards he drew. Whatever the engine cannot take (the old module enforced no rules, so a player could move
 * a unit too far or forget a retreat) is put right at the end of the turn by logged corrections (overrides), so the
 * battlefield is always the log's. The result is a UE history, replayable without the log or any seed: every card
 * drawn and every die rolled is recorded in its action.
 */
public final class ClassicReplay {
  /** What came of it. */
  public static final class Result {
    public Scenario scenario; public String scenarioCode = "";
    public final List<String> history = new ArrayList<>();
    /** Player names by side ("Top", "Bottom": the seat record's keys). */
    public final Map<String, String> seats = new LinkedHashMap<>();
    public int turns, ruleTurns, correctedTurns, corrections, rollsUsed, rollsTotal;
    public final List<String> notes = new ArrayList<>();
    public Side winner; public int topBanners, bottomBanners;
    /** Rolls the players made and then ignored within the same combat (no new attacker or target marked): their own
     *  correction, left out of the film without a slip (Mark, 30 Nov 2026). */
    public int rollsSetAside;
    /** Live reading (the bridge): what the reading stopped at, the log's evidence or the UE player's answers having run out
     *  ("ue ORDER", "v4 MOVE", "refused"; null when the log was read to its end), and how many of UE's queued steps it used. */
    public String waiting; public int queueUsed;
    /** Live reading: the turn the log ends in is still being played (its End Turn not yet in the log). */
    public boolean open;
    /** The log has dealt both opening hands in full (live: the deal may still be going on). */
    public boolean dealt;
    public String summary() {
      return turns + " turns: " + ruleTurns + " played by the rules as logged, " + correctedTurns + " with " + corrections
          + " corrections; " + rollsUsed + " of " + rollsTotal + " dice rolls used" + (rollsSetAside > 0 ? " (" + rollsSetAside + " more set aside as the players' own corrections)" : "");
    }
  }

  // ------------------------------------------------------------ v4 names

  /** The classic module's unit names ("Byzantine Medium Bow Cavalry"), by their last words, as UE unit kinds (longest
   *  first). A unit with bows is the same kind (its bows come from the scenario). */
  static final String[][] UNIT = {
      { "Light Bow Infantry", "LB" }, { "Light Bows", "LB" }, { "Auxilia Bow Infantry", "AB" }, { "Auxilia Infantry", "A" },
      { "Warrior Infantry", "W" }, { "Medium Crossbow Infantry", "MXB" }, { "Medium Infantry", "M" }, { "Heavy Infantry", "H" },
      { "Templar Foot Knight Infantry", "TK" }, { "Hospitaller Foot Knight Infantry", "HK" }, { "Foot Knight Infantry", "K" }, { "Foot Knights", "K" },
      { "Turcopole Light Bow Cavalry", "TLBC" }, { "Light Bow Cavalry", "LBC" }, { "Light Cavalry", "LC" },
      { "Medium Crossbow Cavalry", "MXBC" }, { "Medium Bow Cavalry", "MC" }, { "Medium Cavalry", "MC" }, { "Medium Sassanid", "MC" },
      { "Templar Heavy Knight Cavalry", "THKC" }, { "Hospitaller Heavy Knight Cavalry", "HHKC" }, { "Heavy Knight Cavalry", "HKC" }, { "Knight Cavalry", "HKC" },
      { "Super Heavy Bow Cavalry", "SHC" }, { "Super Heavy Cavalry", "SHC" }, { "Super Heavy Cataphract Cavalry", "SHC" },
      { "Heavy Bow Cavalry", "HC" }, { "Heavy Cavalry", "HC" }, { "Elephant", "EL" }, { "Artillery", "ART" }, { "Light Hand Gunners", "LHG" } };
  /** A v4 piece name as a UE unit kind code ("LI"), "LEADER", or null. */
  static String kindOf(ClassicLog.Piece p) {
    String n = p.name;
    if ("leader".equals(p.kind()) || n.equals("Alexander") || n.equals("Caesar") || n.endsWith(" Leader")) return "LEADER";
    if (!"unit".equals(p.kind())) return null;
    return unitCode(n);
  }
  /** A v4 unit's name ("Carthaginian Heavy Infantry") as a UE unit kind code ("HI"), or null (also V4Play's). */
  public static String unitCode(String n) {
    for (String[] u : UNIT) if (n.equals(u[0]) || n.endsWith(" " + u[0])) return u[1];
    return null;
  }
  /** A v4 card name as a UE card ("Order 2 Center" ORDER_2_CENTER, "Order Mounted" ORDER_MOUNTED...), or null. */
  public static Card card(String v4) {
    switch (v4.trim().toLowerCase(Locale.ROOT)) {   // the classic module's own names
      case "command left": return Card.LEFT_COMMAND;
      case "command center": return Card.CENTER_COMMAND;
      case "command right": return Card.RIGHT_COMMAND;
      default: break;
    }
    String k = norm(v4);
    for (Card c : Card.values()) if (!c.isHidden() && norm(c.title).equals(k)) return c;
    for (Card c : Card.values()) if (!c.isHidden() && norm(c.title).startsWith(k) || k.startsWith(norm(c.title))) return c;
    return null;
  }
  static String norm(String s) {
    s = s.toLowerCase(Locale.ROOT).replaceAll("\\(.*\\)", "").replace("one", "1").replace("two", "2").replace("three", "3").replace("four", "4");
    s = s.replaceAll("\\b(units?|troops|and pass through)\\b", "").replaceAll("[^a-z0-9]", "");
    return s;
  }
  static Face face(String code) {
    switch (code) {
      case "LIT": return Face.LIGHT; case "MED": return Face.MEDIUM; case "HVY": return Face.HEAVY;
      case "LDR": return Face.LEADER; case "BAN": return Face.FLAG; case "XSW": return Face.SWORD; default: return null;
    }
  }

  // ------------------------------------------------------------ the log, turn by turn

  /** The classic module's chat: "* Mark (Player 1) plays "Forward" card *", "Mark rolls 2 dice : BAN, LIT",
   *  "(Mark) Player 1 - Ends Turn", "Mark (Player 1): top Inspired Action tokens reduced from 3 to 2". */
  static final Pattern ENDS = Pattern.compile("^\\*?\\s*\\((.+?)\\) (Player \\d) - Ends Turn\\s*\\*?$");
  static final Pattern PLAYS = Pattern.compile("^\\*?\\s*(.+?) \\((Player \\d)\\) plays \"(.+?)\" card\\s*\\*?$");
  static final Pattern ROLLS = Pattern.compile("^\\*?\\s*(.+?) rolls \\d+ dic?e? ?: (.+?)\\s*\\*?$");
  static final Pattern SIDES = Pattern.compile("\\((Player \\d)\\): (top|bottom) Inspired Action");
  static final Pattern DAMAGES = Pattern.compile(" damages (.+?) \\S \\((?:\\d|Destroyed)");
  /** "Mark (Player 1) joins CARTHAGINIAN side", "~Mark joined the game as Player 1.": who sits where, before any card. */
  static final Pattern JOINS = Pattern.compile("^~?(.+?) (?:\\((Player [12])\\) joins .*|joined the game as (Player [12])\\.)$");
  static final Pattern SAYS = Pattern.compile("^\u2039([^\u203a]+)\u203a - (.*)$");
  static final Pattern EVADES = Pattern.compile("^(.+?) evades (.+)$");

  /** A roll of the log: who rolled, the faces, and the units marked attacker and target when it was made. */
  static final class Roll {
    final int at; Side side; String who; final List<Face> faces = new ArrayList<>(); final String attacker, target;
    /** The marker was put on since the side's last roll (a marker left where it was may belong to an earlier attack). */
    boolean freshAttacker, freshTarget, stray;
    String marked;   // the unit last marked ordered by hand (no move in its step) before the roll: a Counter Attack copy whose shooters were marked by hand, not with the attacker marker (Raphia 11-2026, T9)
    String damagedId;   // ... and that unit's id (the first whose blocks went down after the roll)
    String damaged;   // the unit the log says the roll damaged ("damages Greek Auxilia Infantry")
    boolean used, card, leaderCheck;   // leaderCheck: rolled for a Leader Casualty Check (v4 says so just before)   // card: the played card's own dice (I Am Spartacus, Rally)
    Roll(int at, Side side, String attacker, String target) { this.at = at; this.side = side; this.attacker = attacker; this.target = target; }
    @Override public String toString() { return side + " " + faces + " " + attacker + ">" + target; }
  }
  /** One player's turn of the log: from its "Turn n" line to the next. */
  static final class Turn {
    int from, to, cardAt = -1; Side side; int number; String army;
    Card card; String cardText = "";
    final List<Card> draws = new ArrayList<>(), allDraws = new ArrayList<>();
    final List<Roll> rolls = new ArrayList<>();
    final List<Integer> evades = new ArrayList<>();
    final Set<String> ordered = new LinkedHashSet<>(), attackers = new LinkedHashSet<>();
    final List<Card> passivePlays = new ArrayList<>();
    /** Its player's End Turn is in the log ("ends turn"), or another turn follows it. */
    boolean ended;
    /** Live: the attacker and target the log marked last with no roll after them yet (an attack declared, its dice to come). */
    String pendAttacker, pendTarget;
    /** The players' own chat lines in it: the event index and who wrote it (a unit that holds under flags is said so). */
    final List<Integer> chatAt = new ArrayList<>(); final List<String> chatBy = new ArrayList<>();
  }

  final ClassicLog log;
  final Map<String, Side> playerSide = new HashMap<>();   // a player's name or "Player 1" -> side
  final List<Turn> turns = new ArrayList<>();
  final List<Card> dealTop = new ArrayList<>(), dealBottom = new ArrayList<>();
  final List<String> earlyDraws = new ArrayList<>();
  /** Where each piece is after each event (-1: before the first): the positions as the log moves them. */
  final Map<String, int[]> startPos = new HashMap<>();
  final Map<String, List<int[]>> moves = new HashMap<>();   // id -> [event index, hex c, hex r, figs] (c = 0: off the battlefield)

  ClassicReplay(ClassicLog log) { this.log = log; }

  /** Which side each seat of the classic module played ("Player 1" -> TOP), from its Inspired Action lines ("Mark
   *  (Player 1): top Inspired Action tokens…"); else Player 1 the top side. */
  final Map<String, Side> seatSide = new HashMap<>();
  Side sideOfPlayer(String p) {
    Side s = seatSide.get(p); if (s != null) return s;
    return "Player 1".equals(p) ? Side.TOP : "Player 2".equals(p) ? Side.BOTTOM : null;
  }

  /** The log read into turns. */
  void read() {
    for (ClassicLog.Ev e : log.events) if (e.kind == ClassicLog.Kind.CHAT) {   // the seats' sides first
      Matcher sm = SIDES.matcher(e.text);
      if (sm.find()) { Side s = "top".equals(sm.group(2)) ? Side.TOP : Side.BOTTOM; seatSide.putIfAbsent(sm.group(1), s); seatSide.putIfAbsent(sm.group(1).equals("Player 1") ? "Player 2" : "Player 1", s == Side.TOP ? Side.BOTTOM : Side.TOP); }
    }
    for (ClassicLog.Piece p : log.start.values()) {   // the hands the log began with (a log begun after the deal)
      if (p.map == null || !p.map.endsWith("'s Hand") || kindOf(p) != null) continue;
      Card c = card(p.name); Side s = sideOfPlayer(p.map.substring(0, p.map.indexOf("'s Hand")));
      if (c != null && s != null) (s == Side.TOP ? dealTop : dealBottom).add(c);
    }
    // the positions: start, then each move / change of strength
    for (ClassicLog.Piece p : log.start.values()) {
      if (kindOf(p) == null) continue;
      int[] h = log.hexOf(p.map, p.x, p.y);
      startPos.put(p.id, new int[] { -1, h == null ? 0 : h[0], h == null ? 0 : h[1], p.figures() });
    }
    Map<String, Integer> figs = new HashMap<>(); for (Map.Entry<String, int[]> e : startPos.entrySet()) figs.put(e.getKey(), e.getValue()[3]);
    Map<String, int[]> where = new HashMap<>(); for (Map.Entry<String, int[]> e : startPos.entrySet()) where.put(e.getKey(), new int[] { e.getValue()[1], e.getValue()[2] });
    String attacker = null, target = null; boolean attFresh = false, tgtFresh = false, checkNext = false;
    Turn t = null; boolean dealt = false; String marked = null;
    Map<String, ClassicLog.Piece> ps = log.pieces;
    for (int i = 0; i < log.events.size(); i++) {
      ClassicLog.Ev e = log.events.get(i);
      ClassicLog.Piece p = e.id == null ? null : ps.get(e.id);
      if (e.kind == ClassicLog.Kind.MOVE && p != null && where.containsKey(p.id)) {
        int[] h = log.hexOf(e.map, e.x, e.y); int[] w = h == null ? new int[] { 0, 0 } : h;
        where.put(p.id, w); moves.computeIfAbsent(p.id, k -> new ArrayList<>()).add(new int[] { i, w[0], w[1], figs.getOrDefault(p.id, -1) });
      }
      if (e.kind == ClassicLog.Kind.STATE && p != null) {
        int mb = ClassicLog.num(ccue.vlog.Traits.get(p.type, e.before, "PROP;MarkerLevel")), ma = ClassicLog.num(ccue.vlog.Traits.get(p.type, e.after, "PROP;MarkerLevel"));
        if (ma == 2 && mb != 2) { attacker = p.id; attFresh = true; checkNext = false; if (t != null) t.attackers.add(p.id); }
        if (ma == 1 && mb != 1) { target = p.id; tgtFresh = true; checkNext = false; }   // a fresh attack's markers after a Leader Check prompt: the prompt was left open
        if (ma != 2 && mb == 2 && p.id.equals(attacker)) attacker = null;
        // the target answers by standing (4) or evading (5): still the target of the roll to come (Ilerda 09-2026, T9/T10:
        // "Jim evades Roman Light Bows" came before the roll, and the roll lost its target)
        if (ma != 1 && mb == 1 && p.id.equals(target) && ma != 4 && ma != 5) target = null;
        if ((mb == 4 || mb == 5) && ma != mb && ma != 1 && p.id.equals(target)) target = null;
        String ob = ccue.vlog.Traits.get(p.type, e.before, "markmoved;"), oa = ccue.vlog.Traits.get(p.type, e.after, "markmoved;");
        if (t != null && ob != null && ob.startsWith("true") && (oa == null || !oa.startsWith("true")) && undoStep(i)) { t.ordered.remove(p.id); if (p.id.equals(marked)) marked = null; }   // an order mark undone: no longer ordered (not the marks cleared at the turn's end)
        if (t != null && oa != null && oa.startsWith("true") && (ob == null || !ob.startsWith("true"))) { t.ordered.add(p.id); boolean mv = false; for (int k = Math.max(0, i - 6); k < Math.min(log.events.size(), i + 7); k++) { ClassicLog.Ev x = log.events.get(k); if (x.step == e.step && x.kind == ClassicLog.Kind.MOVE && p.id.equals(x.id)) mv = true; } if (!mv && kindOf(p) != null) marked = p.id; }
        if (where.containsKey(p.id)) {
          int fb = figs.getOrDefault(p.id, -1), fa = ClassicLog.num(ccue.vlog.Traits.get(p.type, e.after, "PROP;Figures"));
          if (fa >= 0 && fa < fb && t != null && !t.rolls.isEmpty() && t.rolls.get(t.rolls.size() - 1).damagedId == null) t.rolls.get(t.rolls.size() - 1).damagedId = p.id;
          if (fa >= 0 && fa != fb) { figs.put(p.id, fa); int[] w = where.get(p.id); moves.computeIfAbsent(p.id, k -> new ArrayList<>()).add(new int[] { i, w[0], w[1], fa }); }
        }
      }
      if (e.kind == ClassicLog.Kind.MOVE && p != null && kindOf(p) == null && e.map.endsWith("'s Hand") && ClassicLog.MAIN.equals(e.fromMap)) {
        Card c = card(p.name); Side s = sideOfPlayer(e.map.substring(0, e.map.indexOf("'s Hand")));
        if (c != null && s != null && drawStep(e.step)) {
          if (t == null) (s == Side.TOP ? dealTop : dealBottom).add(c);
          else { if (s == t.side) t.draws.add(c); t.allDraws.add(c); }   // the other side's too (a First Strike played draws a card)
        }
      }
      if (e.kind != ClassicLog.Kind.CHAT) continue;
      Matcher m;
      if ((m = SAYS.matcher(e.text)).matches() && t != null) { t.chatAt.add(i); t.chatBy.add(m.group(1)); continue; }
      if ((m = JOINS.matcher(e.text)).matches()) { Side js = sideOfPlayer(m.group(2) != null ? m.group(2) : m.group(3)); if (js != null) playerSide.putIfAbsent(m.group(1).trim(), js); }
      if ((m = ENDS.matcher(e.text)).matches()) {   // the turn's end (its draw may come after it, still the same turn's)
        if (t != null && sideOfPlayer(m.group(2)) == t.side) t.ended = true;
        playerSide.putIfAbsent(m.group(1).trim(), sideOfPlayer(m.group(2)));
        continue;
      }
      if (e.text.startsWith("UNDO: ") && t != null && (m = PLAYS.matcher(e.text.substring(6))).matches()) {   // a card play taken back
        if (sideOfPlayer(m.group(2)) == t.side && m.group(3).equals(t.cardText)) { t.card = null; t.cardText = ""; t.cardAt = -1; }
        continue;
      }
      if ((m = PLAYS.matcher(e.text)).matches()) {
        Side s = sideOfPlayer(m.group(2)); playerSide.put(m.group(1).trim(), s);
        Card c = card(m.group(3));
        boolean passive = t != null && !t.ended && s != t.side && (c == Card.FIRST_STRIKE || c == Card.AMBUSH);   // the other side's answer in the turn
        // a turn begins with its card (the classic log has no turn line): after the last turn's end, or a card the other
        // side plays that is no answer (the last player forgot to end his turn)
        // the same player's second card before any dice or end of turn: the first was taken back (the classic module's
        // Undo leaves no line in the chat)
        if (t != null && !t.ended && s == t.side && t.card != null && c != null && t.rolls.isEmpty()) { t.card = c; t.cardText = m.group(3); t.cardAt = i; checkNext = false; continue; }
        if (s != null && c != null && (t == null || t.ended || s != t.side && !passive || s == t.side && t.card != null)) {
          if (t != null) t.to = i;
          t = new Turn(); t.from = i; t.number = turns.size() / 2 + 1; t.side = s; turns.add(t); attacker = target = null; attFresh = tgtFresh = false; marked = null;
        }
        if (t != null && s == t.side && t.card == null) { t.card = c; t.cardText = m.group(3); t.cardAt = i; }
        else if (t != null && s != t.side && c != null) t.passivePlays.add(c);
        checkNext = false;   // a card played: any Leader Check prompt before it was left open
        continue;
      }
      if (e.text.startsWith("Leader Casualty Check (")) { checkNext = true; continue; }   // not the tip "Leader Casualty Checks are prompted by the module…"
      if ((m = DAMAGES.matcher(e.text)).find() && t != null && !t.rolls.isEmpty()) { Roll last = t.rolls.get(t.rolls.size() - 1); if (last.damaged == null) last.damaged = m.group(1); continue; }
      if ((m = ROLLS.matcher(e.text)).matches() && t != null) {
        Side s = playerSide.get(m.group(1));
        Roll r = new Roll(i, s, attacker, target); r.who = m.group(1); r.freshAttacker = attFresh; r.freshTarget = tgtFresh;
        r.leaderCheck = checkNext; checkNext = false; r.marked = marked;
        if (s == null || t.side == null || s == t.side) attFresh = tgtFresh = false;   // the next attack's markers must be put on again to count as fresh
        for (String f : m.group(2).trim().split("[,\\s]+")) { String[] q = f.split("x"); Face fc = face(q[0]); int n = q.length > 1 ? ClassicLog.num(q[1]) : 1; for (int k = 0; k < n && fc != null; k++) r.faces.add(fc); }
        t.rolls.add(r); continue;
      }
      if ((m = EVADES.matcher(e.text)).matches() && t != null) t.evades.add(i);
      if (e.text.endsWith(" ends turn") && t != null) t.ended = true;
    }
    if (t != null) t.to = log.events.size();
    if (t != null && attFresh && tgtFresh && attacker != null && target != null) { t.pendAttacker = attacker; t.pendTarget = target; }
    if (!log.epic) for (int k = 0; k < turns.size(); k++) {   // Ilerda 09-2026: Jim drew twice in turn 4 and not at all in turn 5
      Turn x = turns.get(k), nx = null;
      for (int j = k + 1; j < turns.size(); j++) if (turns.get(j).side == x.side) { nx = turns.get(j); break; }
      if (nx == null || x.draws.size() != 2 || !nx.draws.isEmpty() || x.passivePlays.contains(Card.FIRST_STRIKE)) continue;
      Card c = x.draws.remove(1); x.allDraws.remove(x.allDraws.lastIndexOf(c)); nx.draws.add(c); nx.allDraws.add(0, c);
      earlyDraws.add("T" + x.number + " " + x.side + ": drew two cards (" + c + " early) and none the turn after");
    }
    lateActions();
    for (Turn x : turns) for (Roll r : x.rolls) if (r.side == null) r.side = playerSide.get(r.who);   // a player named before he played a card
    for (Turn x : turns) for (Roll r : x.rolls) if (r.side == null) r.side = x.side == Side.TOP ? Side.BOTTOM : Side.TOP;   // never named: the other player
  }
  /** A player who ended his turn and then fought an attack he had forgotten, before the other played his card (Raphia,
   *  turn 8): those steps belong to his turn, so the turn's end moves to the step the card was played in. */
  void lateActions() {
    for (int k = 1; k < turns.size(); k++) {
      Turn t = turns.get(k), prev = turns.get(k - 1);
      if (t.cardAt < 0 || prev.side == t.side) continue;
      boolean late = false;
      for (Roll r : t.rolls) if (r.at < t.cardAt && r.side == prev.side) late = true;
      if (!late) continue;
      int step = log.events.get(t.cardAt).step, b = t.cardAt;
      while (b > t.from && log.events.get(b - 1).step == step) b--;
      for (Iterator<Roll> it = t.rolls.iterator(); it.hasNext(); ) { Roll r = it.next(); if (r.at < b) { prev.rolls.add(r); it.remove(); } }
      for (Iterator<Integer> it = t.evades.iterator(); it.hasNext(); ) { int e = it.next(); if (e < b) { prev.evades.add(e); it.remove(); } }
      prev.to = b; t.from = b;
      note("T" + t.number + " " + t.side + ": the " + prev.side + " player's attack made after his turn ended counted in his turn");
    }
  }
  /** A card moved to a hand by a draw (the step's own chat says so), not a card taken back. */
  boolean drawStep(int step) {
    for (ClassicLog.Ev e : log.events) if (e.step == step && e.kind == ClassicLog.Kind.CHAT && (e.text.contains(" draws ") || e.text.contains("deals starting hands"))) return true;
    return false;
  }
  /** A piece's hex and blocks just before event i ({c, r, figs}; c = 0 off the battlefield). */
  int[] at(String id, int i) {
    int[] s = startPos.get(id); if (s == null) return null;
    int[] r = { s[1], s[2], s[3] };
    List<int[]> l = moves.get(id); if (l != null) for (int[] m : l) { if (m[0] >= i) break; r[0] = m[1]; r[1] = m[2]; r[2] = m[3]; }
    return r;
  }

  // ------------------------------------------------------------ the UE game

  Game g; Result res = new Result();
  final Map<String, Integer> ue = new HashMap<>();   // v4 id -> UE piece id
  final Map<Integer, String> v4 = new HashMap<>();
  /** The rule each unit's illegal logged move broke (Moves.whyNot), carried on to the correction that puts it where the log has it. */
  final Map<Integer, String> why = new HashMap<>();
  /** The units whose logged move this turn the rules did not allow (until the turn's corrections): a roll they then make
   *  from the log's hex is part of the same slip, not a second one (Fable, 30 Nov 2026: Ilerda T1 counted twice). */
  final Set<Integer> misplaced = new HashSet<>();
  /** The correction that puts a unit whose move the rules refused where the log has it, made as soon as its move is done. */
  Action pendingPlace;
  /** Hexes a lone leader left when attacked this turn, and where the turn's messages start (for a slip's reason). */
  final Map<Hex, Integer> leaderFled = new HashMap<>(); int msgFrom;
  final Deque<Face> dice = new ArrayDeque<>();
  final Deque<Card> wantCards = new ArrayDeque<>();

  /** Pair the log's pieces with the scenario's: the same kind on the same starting hex. */
  int pair() {
    int n = 0;
    for (Piece p : g.pieces()) {
      if (p.hex == null) continue;
      String want = p.isLeader() ? "LEADER" : p.kind.name();
      for (ClassicLog.Piece q : log.start.values()) {
        if (ue.containsKey(q.id)) continue;
        int[] s = startPos.get(q.id); if (s == null || s[1] != p.hex.c || s[2] != p.hex.r) continue;
        if (!want.equals(kindOf(q))) continue;
        ue.put(q.id, p.id); v4.put(p.id, q.id); n++; break;
      }
    }
    // a log that starts later in the battle (Mark's "Raphia DS log", 3 Dec 2026: begun from a save, its pieces already
    // moved): the rest are paired with the log's nearest piece of the same army and kind, and put where the log has them
    // (an opening position, never a rules note)
    if (n == 0) return n;
    Map<String, Side> army = new HashMap<>();
    for (Map.Entry<String, Integer> e : ue.entrySet()) { ClassicLog.Piece q = log.start.get(e.getKey()); Piece p = g.piece(e.getValue()); if (q != null && p != null) army.putIfAbsent(armyOf(q), p.side); }
    List<Object[]> cands = new ArrayList<>();
    for (Piece p : g.pieces()) {
      if (p.hex == null || v4.containsKey(p.id)) continue;
      String want = p.isLeader() ? "LEADER" : p.kind.name();
      for (ClassicLog.Piece q : log.start.values()) {
        if (ue.containsKey(q.id) || !want.equals(kindOf(q)) || army.get(armyOf(q)) != p.side) continue;
        int[] s = startPos.get(q.id); if (s == null) continue;
        int d = s[1] > 0 ? Board.distance(p.hex, Board.hex(s[1], s[2])) : 99;   // one the log has off the battlefield: last
        cands.add(new Object[] { d, p, q });
      }
    }
    cands.sort(Comparator.comparingInt(c -> (Integer) c[0]));
    for (Object[] c : cands) {
      Piece p = (Piece) c[1]; ClassicLog.Piece q = (ClassicLog.Piece) c[2];
      if (v4.containsKey(p.id) || ue.containsKey(q.id)) continue;
      ue.put(q.id, p.id); v4.put(p.id, q.id); later++;
    }
    return n;
  }
  /** Pieces paired by the nearest of their army and kind (a log that starts later in the battle). */
  int later;
  /** The army of a log piece: the first word of its name ("Greek Light Infantry", "Spartan Leader"). */
  static String armyOf(ClassicLog.Piece q) { String n = q.name == null ? "" : q.name.trim(); int i = n.indexOf(' '); return i < 0 ? n : n.substring(0, i); }
  /** How well a scenario fits the log's opening position: the share of its pieces with a log piece of the same kind on their hex. */
  static double fit(ClassicLog log, Scenario sc) {
    ClassicReplay r = new ClassicReplay(log); r.read();
    Game g = new Game(sc, new Random(0)); r.g = g;
    int pieces = 0; for (Piece p : g.pieces()) if (p.hex != null) pieces++;
    int logPieces = 0; for (int[] s : r.startPos.values()) if (s[1] > 0) logPieces++;
    int n = r.pair();
    return pieces == 0 ? 0 : 2.0 * n / (pieces + logPieces);
  }

  /** The scenario of the log among the module's (code -> text): the title's code first, else the best fit. */
  public static String identify(ClassicLog log, Map<String, String> scenarios) {
    String code = log.title.replaceAll("^\\s*([A-Za-z]*\\d+[A-Za-z]?)\\b.*$", "$1");
    String best = null; double bf = -1;
    if (!code.equals(log.title)) for (String k : scenarios.keySet()) if (k.equalsIgnoreCase(code) || k.equalsIgnoreCase(code.replaceFirst("^0+", ""))) {
      try { double f = fit(log, Scenario.parse(scenarios.get(k))); if (f > 0.8) return k; if (f > bf) { bf = f; best = k; } } catch (RuntimeException e) { }
    }
    for (Map.Entry<String, String> e : scenarios.entrySet()) {
      try { Scenario sc = Scenario.parse(e.getValue()); if (sc.cols != (log.epic ? 26 : 13)) continue; double f = fit(log, sc); if (f > bf) { bf = f; best = e.getKey(); } } catch (RuntimeException x) { }
    }
    return bf >= 0.6 ? best : null;
  }

  /** Play the log as a UE game of the scenario (its text). */
  /** Development: the turns as read (side, card, rolls with who rolled, the seats). */
  public static void debugTurns(ClassicLog log) {
    ClassicReplay r = new ClassicReplay(log); r.read();
    System.out.println("seats " + r.seatSide + " players " + r.playerSide + " deal " + r.dealTop + " / " + r.dealBottom);
    for (Turn t : r.turns) System.out.println("T" + t.number + " " + t.side + " " + t.card + " [" + t.from + "-" + t.to + "] ended " + t.ended + " draws " + t.draws + " passive " + t.passivePlays + " rolls " + t.rolls);
  }
  public static Result run(ClassicLog log, String code, String scenarioText) {
    ClassicReplay r = new ClassicReplay(log); r.read();
    r.res.scenario = Scenario.parse(scenarioText); r.res.scenarioCode = code;
    r.play();
    return r.res;
  }

  /** Live reading (the bridge, CCA UE vs v4.3): the room's log as it stands, the UE player holding ueSide. The UE player's
   *  own steps (and "*"-marked answers they gave for the v4 player) are taken from the queue, in order, with their own
   *  dice and draws; the v4 player's from the log, and only as far as the log shows them: the reading stops where its
   *  evidence or the queue runs out (Result.waiting). */
  public static Result live(ClassicLog log, String code, String scenarioText, Side ueSide, List<String> queue) {
    ClassicReplay r = new ClassicReplay(log); r.live = true; r.ueSide = ueSide; if (queue != null) r.ueQueue.addAll(queue);
    r.read();
    r.res.scenario = Scenario.parse(scenarioText); r.res.scenarioCode = code;
    r.play();
    return r.res;
  }
  boolean live; Side ueSide; final Deque<String> ueQueue = new ArrayDeque<>();
  /** Live: the reading stopped (see Result.waiting). */
  boolean stopped;
  void stop(String why) { if (!stopped) { stopped = true; res.waiting = why; } }

  void apply(Action a) { g.applyRecorded(a); res.history.add(a.encode()); }
  boolean tryApply(Action a) {
    try { apply(a); return true; }
    catch (RuntimeException e) { note("refused " + a.encode() + ": " + e.getMessage()); return false; }
  }
  void note(String s) { if (res.notes.size() < 400) res.notes.add((cur == null ? "" : "T" + cur.number + " " + cur.side + ": ") + s); }
  Turn cur;

  void play() {
    g = new Game(res.scenario, new Random(0));
    g.steering = true;
    g.steerCard = () -> wantCards.pollFirst();
    g.steerDie = () -> { if (realLeft > 0) realLeft--; return dice.pollFirst(); };
    // a roll the log has short (the players rolled fewer dice than the rules give): the roll stops after the log's dice,
    // so the film shows what they rolled (Mark, 29 Nov 2026: "I thought I saw 3 in that clip")
    g.steerNone = () -> { if (realLeft == 0 && padLeft > 0) { padLeft--; return true; } return false; };
    for (Map.Entry<String, Side> e : playerSide.entrySet()) if (e.getKey() != null && e.getValue() != null) res.seats.putIfAbsent(e.getValue() == Side.TOP ? "Top" : "Bottom", e.getKey());
    int paired = pair();
    note("pieces paired: " + paired + (later > 0 ? " (and " + later + " moved before the log began)" : ""));
    for (String s : earlyDraws) note(s);
    // the deal, as the log dealt it (the engine deals each side in turn, TOP first)
    for (Side s : Side.values()) wantCards.addAll(s == Side.TOP ? dealTop : dealBottom);
    apply(Game.startAction(Collections.<String>emptySet()));
    res.dealt = dealTop.size() >= g.hand(Side.TOP).size() && dealBottom.size() >= g.hand(Side.BOTTOM).size() && !g.hand(Side.TOP).isEmpty();
    wantCards.clear();
    startCorrections();
    for (Turn t : turns) {
      if (g.phase() == Game.Phase.OVER || stopped) break;
      cur = t; res.turns++; untookBack.clear(); movesDone = false;
      res.open = live && t == turns.get(turns.size() - 1) && !t.ended;
      playTurn(t);
    }
    if (live && !stopped && g.phase() != Game.Phase.OVER) {   // the log read to its end: the UE player's steps still queued go on from there
      while (!stopped && !ueQueue.isEmpty()) { Decision d = g.decision(); if (d == null || !fromQueue(d)) break; }
    }
    res.winner = g.winner(); res.topBanners = g.banners(Side.TOP); res.bottomBanners = g.banners(Side.BOTTOM);
    for (Turn t : turns) { res.rollsTotal += t.rolls.size(); for (Roll r : t.rolls) if (r.used) res.rollsUsed++; }
  }

  /** The log may start from a position other than the scenario's: put the battlefield as the log has it. */
  void startCorrections() {
    int before = res.corrections;
    sync(0);
    if (res.corrections > before) note("opening position corrected (" + (res.corrections - before) + ")");
  }

  void playTurn(Turn t) {
    int corrBefore = res.corrections; leaderFled.clear(); msgFrom = g.logMsgs().size();
    Decision d = g.decision();
    if (d == null || g.active() != t.side || d.kind != Decision.Kind.PLAY_CARD) {
      note("the game waits for " + (d == null ? "nothing" : d.kind + " by " + d.side) + ", not " + t.side + "'s card: turn skipped");
      sync(t.to); res.correctedTurns++; return;
    }
    wantCards.clear(); wantCards.addAll(t.allDraws);
    if (Boolean.getBoolean("v4.why")) note("hand " + g.hand(t.side) + " draws " + t.draws);
    boolean byRules = true;
    if (live && ueSide != null && t.side == ueSide) {   // the UE player's own turn: as UE played it, the card first
      if (!fromQueue(d)) return;
    }
    else if (t.card == null && res.open) { stop("v4 PLAY_CARD"); return; }
    else if (t.card == null) { note("no card played in the log"); byRules = false; }
    else {
      if (!g.hand(t.side).contains(t.card)) swapIn(t.side, t.card);
      // the other side's First Strike, from a hand the log never showed (a log begun later in the battle: Raphia DS log,
      // 3 Dec 2026, its turn 7 First Strike was not offered and its roll was lost)
      Side other = t.side == Side.TOP ? Side.BOTTOM : Side.TOP;
      if (t.passivePlays.contains(Card.FIRST_STRIKE) && !g.hand(other).contains(Card.FIRST_STRIKE)) swapIn(other, Card.FIRST_STRIKE);
      boolean rolls = (t.card == Card.CRY_HAVOC || t.card == Card.RALLY) && !t.rolls.isEmpty() && t.rolls.get(0).side == t.side;
      if (rolls) streamFrom(t, 0);   // the card's own dice: the turn's first roll
      boolean played = tryApply(new Action(Action.Type.PLAY_CARD, t.card.name()));
      if (rolls) { settle(t, played); for (Roll r : t.rolls) if (r.used) r.card = true; }
      if (!played) byRules = false;
    }
    if (byRules) byRules = drive(t);
    if (stopped) return;   // live: the turn still being played (or waiting on the UE player): no turn end, no corrections
    if (!byRules || g.active() == t.side && g.phase() != Game.Phase.OVER) finishTurn(t);
    wantCards.clear(); dice.clear();
    // live: the UE player's own turn is as UE played it (the v4 player takes their own hits in v4 as it goes on: the log
    // can be behind), so only the v4 player's turns are put right by the log
    if (!(live && ueSide != null && t.side == ueSide)) sync(t.to);
    if (res.corrections == corrBefore && byRules) res.ruleTurns++; else res.correctedTurns++;
    int[] lost = new int[2];
    for (Map.Entry<String, int[]> e : startPos.entrySet()) { Integer id = ue.get(e.getKey()); if (id == null || e.getValue()[1] == 0) continue; int[] a = at(e.getKey(), t.to); if (a[0] == 0 || a[2] == 0 && !g.piece(id).isLeader()) lost[g.piece(id).side == Side.TOP ? 0 : 1]++; }
    note("end: banners " + g.banners(Side.TOP) + "-" + g.banners(Side.BOTTOM) + ", log's losses " + lost[0] + "-" + lost[1]);
  }

  /** A card the log played that the UE hand does not hold: one of the hand's cards (one the log's hand lacks, if any) goes back to the deck for it. */
  void swapIn(Side s, Card c) {
    List<Card> h = new ArrayList<>(g.hand(s)); if (h.isEmpty()) return;
    Card give = h.get(h.size() - 1);
    if (tryApply(new Action(Action.Type.OVERRIDE, "SWAPC", s.name(), give.name(), c.name(), "v4"))) { res.corrections++; note("hand: " + give + " swapped for " + c); }
  }

  /** End the turn by the rules when the log's steps ran out or were refused: every remaining phase passed. */
  void finishTurn(Turn t) {
    for (int k = 0; k < 60 && g.active() == t.side && g.phase() != Game.Phase.OVER; k++) {
      Decision d = g.decision(); if (d == null) break;
      Action a = passive(d);
      if (a == null || !tryApply(a)) { Action r = new ccmue.engine.RandomPlayer(new Random(k)).choose(g); if (r == null || !tryApply(r)) break; }
    }
  }
  /** Scout: the card the log's player kept (the next card of theirs played or still in hand), or null. */
  Card wantKeep;
  /** The step that lets a phase go by without doing anything. */
  Action passive(Decision d) {
    switch (d.kind) {
      case ORDER: return new Action(Action.Type.ORDERS_DONE);
      case MOVE: return new Action(Action.Type.MOVES_DONE);
      case COMBAT: return new Action(Action.Type.COMBAT_DONE);
      case ADVANCE: case BONUS_ATTACK: return new Action(Action.Type.DECLINE);
      case LEADER_CHECK: return new Action(Action.Type.ROLL);
      case IGNORE_FLAGS: return new Action(Action.Type.IGNORE_FLAGS, "0");
      case RETREAT: case EVADE: return d.hexes.isEmpty() ? null : new Action(Action.Type.RETREAT, d.hexes.get(0).toString());
      case RESPOND: return new Action(Action.Type.RESPOND, d.options.contains("STAND") ? "STAND" : d.options.get(0));
      // Medieval's own: an Inspired Action, a token's bonus die, the other side's Ambush, the end-of-turn leader move
      // are left unused unless the log shows them (the classic module only reports what a player did by hand)
      case INSPIRE: case BONUS_DIE: case AMBUSH: case END_ACTIONS: case SELECT_PIECE: return d.canDecline ? new Action(Action.Type.DECLINE) : null;
      case SCOUT_PICK: return d.cards.isEmpty() ? null : new Action(Action.Type.PLAY_CARD, (wantKeep != null && d.cards.contains(wantKeep) ? wantKeep : d.cards.get(0)).name());
      default: return null;
    }
  }

  // ------------------------------------------------------------ the turn, step by step

  int rollIx;           // the next roll of the turn not yet used
  Roll lastAttack;      // the roll of the attack being fought
  final Set<Integer> movedNow = new HashSet<>();
  final Map<Integer, Integer> rallied = new HashMap<>();

  /** Answer the engine's decisions from the log until the turn is over. False when the log's steps could not all be taken. */
  static final String TRACE = System.getProperty("v4.trace");   // e.g. TOP3: every decision of that turn
  boolean drive(Turn t) {
    rollIx = 0; lastAttack = null; movedNow.clear(); rallied.clear(); lastAttacker = 0; fsHeld = null; fsPending = false;
    boolean ok = true; int guard = 0;
    Set<String> refused = new HashSet<>();
    while (g.phase() != Game.Phase.OVER && g.active() == t.side && guard++ < 400) {
      Decision d = g.decision(); if (d == null) break;
      if (live && ueSide != null) {
        String head = ueQueue.peekFirst();
        if (d.side == ueSide) { if (!fromQueue(d)) return ok; continue; }
        if (head != null && head.startsWith("*") && fitsThem(head)) { fromQueue(d); continue; }   // the UE player answered for the v4 player
      }
      Action a = choose(t, d, refused);
      if (a == null) a = passive(d);
      if (res.open && !evidence(t, d, a)) { stop("v4 " + d.kind); dice.clear(); streamRolls = null; return ok; }
      if (streamRolls == null) dice.clear();
      if (fsPending && streamRolls == null) heldAttack(t);   // after a First Strike: the attack's own dice, if it goes on
      // live, the turn still open: dice the log does not have yet are never made up here (they would be the reader's own,
      // not the v4.3 player's): the reading waits for the roll (a v4.3 attacker after a First Strike, 22 Dec 2026)
      if (res.open && streamRolls == null && needsDice(a, null)) { stop("v4 ROLL"); return ok; }
      // ... and the v4.3 player's turn is theirs to end: a step of theirs that would end it (an order with nothing
      // ordered, as an I Am Spartacus that rolled no symbol) waits for their End Turn in the log, which brings their draw
      // too (a UE turn begun before it, 22 Dec 2026 bridge test: v4.3 then read the UE player's moves into their turn)
      if (res.open && t.side != ueSide && d.side != ueSide && endsTurn(a)) { stop("v4 END_TURN"); dice.clear(); streamRolls = null; return ok; }
      if (a == null) { a = new ccmue.engine.RandomPlayer(new Random(guard)).choose(g); ok = false; }
      if (a == null) return false;
      boolean applied = tryApply(a);
      if (TRACE != null && TRACE.equals(t.side + "" + t.number)) System.out.println("    " + d.kind + " " + d.pieces + " " + d.options + " -> " + a.encode() + (applied ? "" : " REFUSED") + " | rollIx " + rollIx + " dice left " + dice.size());
      settle(t, applied);
      if (!applied) {
        ok = false; refused.add(a.encode());
        dice.clear();
        Action p = passive(d);
        if (p != null && !refused.contains(p.encode()) && tryApply(p)) continue;
        Action r = new ccmue.engine.RandomPlayer(new Random(guard)).choose(g);
        if (r == null || !tryApply(r)) return false;
      }
    }
    // every roll of the turn the replay did not use is named, and the turn is not "played by the rules as logged" (Fable's
    // review, 30 Nov 2026: dropped rolls of either side were only counted in "x of y dice rolls used")
    for (Roll r : t.rolls) if (!r.used && !r.stray) { ok = false; note("roll not used: " + (r.who == null ? "" : r.who + " ") + r.faces + (r.leaderCheck ? " (leader check)" : "")); }
    return ok;
  }

  /** Live: the UE player's next queued step, for this decision ("*": an answer for the v4 player). False (and the reading
   *  stopped) when none is queued or the game refuses it. Its dice are its own: the log's rolls of that side it made are
   *  counted as used. */
  boolean fromQueue(Decision d) {
    String head = ueQueue.peekFirst();
    if (head == null) { stop("ue " + d.kind); return false; }
    if (head.startsWith("*") && d.side == ueSide) { stop("ue " + d.kind); return false; }
    if (!head.startsWith("*") && d.side != ueSide) { stop("v4 " + d.kind); return false; }
    Action q;
    String enc = head.startsWith("*") ? head.substring(1) : head;
    // "...#CARD,CARD": the cards the step drew in the UE player's game (the room's deck is not theirs: steered to them)
    Deque<Card> drew = new ArrayDeque<>();
    if (enc.indexOf('#') >= 0) { for (String c : enc.substring(enc.indexOf('#') + 1).split(",")) if (!c.isEmpty()) try { drew.add(Card.valueOf(c)); } catch (IllegalArgumentException e) { } enc = enc.substring(0, enc.indexOf('#')); }
    try { q = Action.decode(enc); }
    catch (RuntimeException e) { note("bridge: unreadable UE step " + head); stop("refused"); return false; }
    int rollsBefore = g.rolls.size();
    // the UE player lets the v4 player's attack go by (stands): the attack is the v4 player's, rolled in v4, so its dice are
    // the log's attack roll, once the log has it (CCN's rule 4, 21 Dec 2026)
    boolean theirRoll = d.kind == Decision.Kind.RESPOND && g.active() != ueSide && !head.startsWith("*")
        && q.type == Action.Type.RESPOND && ("STAND".equals(q.arg(0)) || "NONE".equals(q.arg(0)) || "EVADE".equals(q.arg(0)));
    if (theirRoll) {
      if (lastAttack == null || lastAttack.used) { stop("v4 ROLL"); return false; }
      attackDice(cur);
      try { apply(q); } catch (RuntimeException e) { note("bridge: UE step " + q.encode() + " refused: " + e.getMessage()); settle(cur, false); stop("refused"); return false; }
      settle(cur, true);
      ueQueue.pollFirst(); res.queueUsed++;
      return true;
    }
    // the UE player's First Strike against the v4.3 player's attack: its dice were rolled in v4.3 by the hidden player
    // (UE's side, after the attack was marked), and the attack's, if it goes on, are the v4.3 player's roll, whether they
    // rolled it at once (before the First Strike was said) or waited (22 Dec 2026, Mark: "fix the FS")
    boolean fs = d.kind == Decision.Kind.RESPOND && g.active() != ueSide && !head.startsWith("*")
        && q.type == Action.Type.RESPOND && "FIRST_STRIKE".equals(q.arg(0));
    if (fs) {
      Roll fr = null;
      int from = lastAttack != null && !lastAttack.used ? cur.rolls.indexOf(lastAttack) : rollIx;
      for (int i = Math.max(0, from); i < cur.rolls.size(); i++) { Roll r = cur.rolls.get(i); if (!r.used && !r.leaderCheck && r.side == ueSide) { fr = r; break; } }
      if (fr == null) { stop("ue ROLL"); return false; }
      dice.clear(); streamRolls = new ArrayList<>(); streamStart = cur.rolls.indexOf(fr); realLeft = 0; padLeft = 0;
      streamRolls.add(fr); dice.addAll(fr.faces);
      Roll ar = lastAttack != null && !lastAttack.used ? lastAttack : nextOwn(cur, cur.rolls.indexOf(fr) + 1);
      if (ar != null) { streamRolls.add(ar); dice.addAll(ar.faces); }
      streamTotal = dice.size();
      if (needsDice(q, new ArrayDeque<>(dice))) { settle(cur, false); stop("v4 ROLL"); return false; }
      try { apply(q); } catch (RuntimeException e) { note("bridge: UE step " + q.encode() + " refused: " + e.getMessage()); settle(cur, false); stop("refused"); return false; }
      settle(cur, true);
      if (ar != null && !ar.used) fsHeld = ar;   // the attack still to be fought (its attacker's flags first): its dice wait
      fsPending = ar == null || !ar.used;
      ueQueue.pollFirst(); res.queueUsed++;
      return true;
    }
    // its own dice (its seed) and the cards it drew, not the log's
    java.util.function.Supplier<Face> sd = g.steerDie; java.util.function.Supplier<Card> sc = g.steerCard; java.util.function.BooleanSupplier sn = g.steerNone;
    g.steerDie = () -> null; g.steerCard = drew::pollFirst; g.steerNone = () -> false;
    try { apply(q); }
    catch (RuntimeException e) { note("bridge: UE step " + q.encode() + " refused: " + e.getMessage()); stop("refused"); return false; }
    finally { g.steerDie = sd; g.steerCard = sc; g.steerNone = sn; }
    ueQueue.pollFirst(); res.queueUsed++;
    Side by = head.startsWith("*") ? (ueSide == Side.TOP ? Side.BOTTOM : Side.TOP) : ueSide;
    int made = g.rolls.size() - rollsBefore;
    if (cur != null) for (Roll r : cur.rolls) { if (made <= 0) break; if (!r.used && r.side == by) { r.used = true; made--; } }
    return true;
  }
  /** After the UE player's First Strike: the v4.3 attacker's roll (made before it, or since), kept for the attack. */
  Roll fsHeld; boolean fsPending;
  /** The attacker's own next roll from index i: not a leader check, not used. */
  Roll nextOwn(Turn t, int i) {
    for (; i < t.rolls.size(); i++) { Roll r = t.rolls.get(i); if (!r.used && !r.leaderCheck && r.side == t.side) return r; }
    return null;
  }
  /** The attack after a First Strike: its dice are the roll held back, else the attacker's next roll. */
  void heldAttack(Turn t) {
    Roll ar = fsHeld != null && !fsHeld.used ? fsHeld : nextOwn(t, rollIx);
    if (ar == null) return;
    dice.clear(); streamRolls = new ArrayList<>(); streamStart = t.rolls.indexOf(ar); realLeft = 0; padLeft = 0;
    streamRolls.add(ar); dice.addAll(ar.faces); streamTotal = dice.size();
    fsHeld = ar;
  }
  /** Whether step a, made now, would roll more dice than have: the stream given (null: none). Tried on a copy. */
  boolean needsDice(Action a, Deque<Face> have) {
    Game c = g.copy(); if (c == null) return false;
    c.steering = true; c.steerCard = () -> null; c.steerNone = () -> false;
    c.steerDie = () -> { Face f = have == null ? null : have.pollFirst(); if (f == null) throw new NeedDice(); return f; };
    try { c.applyRecorded(a); return false; }
    catch (RuntimeException e) { return e instanceof NeedDice || e.getCause() instanceof NeedDice; }   // else refused: the step itself says so
  }
  /** Whether step a, made now, would end the turn (tried on a copy, its dice made up: only whose turn follows matters). */
  boolean endsTurn(Action a) {
    if (ueSide == null) return false;
    Game c = g.copy(); if (c == null) return false;
    Deque<Face> have = new ArrayDeque<>(dice);
    c.steering = true; c.steerCard = () -> null; c.steerNone = () -> false; c.steerDie = have::pollFirst;
    Side before = c.active(); int turn = c.turn();
    try { c.applyRecorded(a); } catch (RuntimeException e) { return false; }
    return c.active() != before || c.turn() != turn;
  }
  static final class NeedDice extends RuntimeException { NeedDice() { super(null, null, false, false); } }
  /** Whether a queued "*" answer is one the game can take now. */
  boolean fitsThem(String head) {
    Game c = g.copy(); if (c == null) return false;
    try { c.applyRecorded(Action.decode(head.substring(1))); return true; } catch (RuntimeException e) { return false; }
  }
  /** Live, the turn the log ends in: whether the log shows this step of the v4 player's already (a step that only lets
   *  something go by is taken once the log has gone past it). */
  boolean evidence(Turn t, Decision d, Action a) {
    if (t.ended) return true;
    boolean ownRoll = false, laterRoll = false;
    for (Roll r : t.rolls) { if (r.side == d.side && !r.leaderCheck) ownRoll = true; if (!r.used && r.side == d.side && !r.leaderCheck) laterRoll = true; }
    switch (a.type) {
      // (the orders are read once the moves begin: which units a card ordered is only clear from what moved)
      case ORDER: case UNORDER: case ORDERS_DONE: return ownRoll || !t.attackers.isEmpty() || ownMoved(t, d.side);
      case MOVES_DONE: return ownRoll || !t.attackers.isEmpty();
      case COMBAT_DONE: return false;
      case DECLINE: return laterRoll;
      case RESPOND: return a.arg(0) != null && !"STAND".equals(a.arg(0)) && !"NONE".equals(a.arg(0)) && !a.arg(0).startsWith("NO_");
      // (a unit that holds under its flags does not move: its player says so in the chat)
      case IGNORE_FLAGS: case RETREAT: return movedSince(t, d.side) || saidSince(t, d.side);
      case ROLL: { for (Roll r : t.rolls) if (!r.used && r.leaderCheck) return true; return false; }
      default: return true;
    }
  }
  /** Anything in the log after the last roll used: a later roll, or a piece of that side moved (a retreat, flags taken). */
  boolean movedSince(Turn t, Side s) {
    int last = t.from;
    for (Roll r : t.rolls) if (r.used) last = Math.max(last, r.at);
    for (Roll r : t.rolls) if (r.at > last) return true;
    for (Piece p : g.pieces()) {
      if (p.side != s || p.hex == null) continue; String v = v4.get(p.id); if (v == null) continue;
      Hex a = logHex(p, last + 1), b = logHex(p, t.to);
      if (a != null && b != null && !a.equals(b) || a != null && b == null) return true;
      // (a retreat that cannot be made costs blocks instead: the unit's strength changed since, or it is gone)
      List<int[]> mv = moves.get(v); if (mv != null) for (int[] x : mv) if (x[0] > last && x[0] <= t.to) return true;
    }
    return false;
  }
  /** That side's player wrote in the chat since the last roll used. */
  boolean saidSince(Turn t, Side s) {
    int last = t.from;
    for (Roll r : t.rolls) if (r.used) last = Math.max(last, r.at);
    for (int k = 0; k < t.chatAt.size(); k++) if (t.chatAt.get(k) > last && playerSide.get(t.chatBy.get(k)) == s) return true;
    return false;
  }
  /** A piece of that side moved in the turn so far (by the log). */
  boolean ownMoved(Turn t, Side s) {
    for (Piece p : g.pieces()) {
      if (p.side != s || p.hex == null) continue; String v = v4.get(p.id); if (v == null) continue;
      Hex from = logHex(p, t.from), now = logHex(p, t.to);
      if (from != null && now != null && !from.equals(now)) return true;
    }
    return false;
  }

  /** Whether event i belongs to a step that is an Undo (Vassal logs "UNDO: ..." in it). */
  boolean undoStep(int i) {
    int st = log.events.get(i).step;
    for (int k = Math.max(0, i - 40); k < Math.min(log.events.size(), i + 40); k++) { ClassicLog.Ev x = log.events.get(k); if (x.step == st && x.text != null && x.text.startsWith("UNDO")) return true; }
    return false;
  }
  /** The unit a marker means: a marked leader stands for the unit he is with. */
  Piece unitOf(String v4id) {
    Piece p = uePiece(v4id); if (p == null || !p.isLeader() || p.hex == null) return p;
    Piece u = g.unitAt(p.hex); return u != null && u.side == p.side ? u : p;
  }
  Piece uePiece(String v4id) { Integer id = v4id == null ? null : ue.get(v4id); if (id == null) return null; try { return g.piece(id); } catch (RuntimeException e) { return null; } }
  /** The last hex the log dragged a unit to before event "until" that the rules let it reach now (null: none). */
  Hex stepOnTheWay(Turn t, Piece p, int until) {
    String v = v4.get(p.id); if (v == null) return null;
    Hex best = null; Set<Hex> can = g.destinations(p).keySet();
    for (int i = Math.max(0, t.from); i < until && i < log.events.size(); i++) {
      ClassicLog.Ev e = log.events.get(i); if (e.kind != ClassicLog.Kind.MOVE || !v.equals(e.id)) continue;
      Hex h = hex(at(v, i + 1)); if (h != null && can.contains(h)) best = h;
    }
    return best;
  }
  static Hex hex(int[] h) { return h == null || h[0] <= 0 ? null : Board.hex(h[0], h[1]); }
  /** The log's position of a UE piece just before event i (null: off the battlefield, or not paired). */
  Hex logHex(Piece p, int i) { String id = v4.get(p.id); return id == null ? null : hex(at(id, i)); }
  /** The event index of the next active roll still to come (or the turn's end). */
  /** The event index of the next combat's roll (a roll with a fresh attacker or target marker), or the turn's end. A
   *  retreat, an advance or a flag choice is read from the log's position there, not at a roll the players made and then
   *  ignored within the same combat (Mark, 30 Nov 2026: corrections within a phase are corrections, not slips; Raphia
   *  ds_mb 26a, T7: a stray die before the elephant's advance). */
  int nextCombat(Turn t) { for (int i = rollIx; i < t.rolls.size(); i++) { Roll r = t.rolls.get(i); if (r.side == t.side && !r.used && !r.leaderCheck && !r.card && (r.freshAttacker || r.freshTarget)) return r.at; } return t.to; }
  int nextActive(Turn t) {
    boolean fs = t.passivePlays.contains(Card.FIRST_STRIKE);   // a First Strike to come: its roll, by the other side, is the first of the fight (the attacker can be forced back before rolling)
    for (int i = rollIx; i < t.rolls.size(); i++) { Roll r = t.rolls.get(i); if ((r.side == t.side || fs) && !r.used && !r.leaderCheck) return r.at; }
    return t.to;
  }

  /** The log marked exactly one piece ordered, a unit: a Leadership card used to order one unit of the player's choice,
   *  no leader (UE-made logs mark every order; CCA UE vs v4.3, 21 Dec 2026). */
  /** An order the log left idle while it moved another piece (orders the rules gave at once, a card for exactly the units
   *  there are; or one given before the moves): taken back so the orders are given again (CCA UE vs v4.3, 22 Dec 2026).
   *  Early (before any move): only when the moved piece can then be ordered at once. */
  Action takeBackIdle(Turn t, boolean early, Set<String> refused) {
    if (t.side != g.active()) return null;
    Integer idle = null; List<Integer> others = new ArrayList<>();
    for (Piece p : g.pieces()) {
      if (p.side != t.side || p.gone || p.hex == null) continue; String v = v4.get(p.id); if (v == null) continue;
      Hex from = logHex(p, t.from), end = logHex(p, t.to);
      boolean moved = from != null && end != null && !from.equals(end) && !retreated(t, v);
      if (p.ordered && !moved && !rolledIn(t, v) && !t.attackers.contains(v) && !untookBack.contains(p.id)) { if (idle == null) idle = p.id; }
      else if (!p.ordered && moved && !(p.isLeader() && movesWithUnit(t, p, from, end))) others.add(p.id);
    }
    if (idle == null || others.isEmpty()) return null;
    Action x = new Action(Action.Type.UNORDER, String.valueOf(idle));
    if (refused.contains(x.encode())) return null;
    if (early) {
      Game c = g.copy(); if (c == null) return null;
      try { c.apply(x); } catch (RuntimeException e) { return null; }
      Decision cd = c.decision(); boolean frees = false;
      if (cd != null && cd.kind == Decision.Kind.ORDER) for (int o : others) if (cd.pieces.contains(o)) frees = true;
      if (!frees) return null;
    }
    untookBack.add(idle);
    return x;
  }
  final Set<Integer> untookBack = new HashSet<>();
  boolean movesDone;
  boolean oneUnitMarked(Turn t) {
    Piece one = null;   // the player's own pieces only: Vassal marks an enemy unit that retreated too
    for (Piece p : g.pieces()) { String v = v4.get(p.id); if (p.side != t.side || v == null || !t.ordered.contains(v)) continue; if (one != null) return false; one = p; }
    return one != null && !one.isLeader();
  }
  Action choose(Turn t, Decision d, Set<String> refused) {
    switch (d.kind) {
      case ORDER: {
        // the units the log marked ordered or attacker first, then those it moved before the first roll, then any it moved
        // in the turn (an occupant that left a hex another unit moved into), as many as the card allows
        // (Vassal marks any piece moved, a retreat too, so a unit that rolled comes before one only marked)
        Card eff = g.effectiveCard();
        if (eff != null && eff.group == Card.Group.LEADERSHIP && !anyOrdered(t.side) && !oneUnitMarked(t)) {   // a Leadership card: first the leader nearest the units that fought or moved
          Piece lead = null; int bd = Integer.MAX_VALUE;
          for (int id : d.pieces) {
            Piece p = g.piece(id); if (!p.isLeader() || p.hex == null) continue;
            int dist = 0, n = 0;
            for (Piece u : g.pieces()) { if (u.side != t.side || u.isLeader() || u.hex == null) continue; String v = v4.get(u.id);
              if (v == null || !(rolledIn(t, v) || firstMove(t, u.id) < Integer.MAX_VALUE)) continue;
              int dd = Board.distance(p.hex, u.hex); if (dd > eff.linkedHexes()) { n = -1; break; } dist += dd; n++; }
            // a leader whose command (his hex and the linked hexes) cannot reach a unit that fought or moved is not the
            // card's choice: the card ordered one unit of the player's choice instead (Raphia ds_mb 26a, T14: the Spartan
            // Heavy Infantry, far from Echecratus)
            if (n > 0 && dist < bd) { bd = dist; lead = p; }
          }
          if (lead != null) { Action x = new Action(Action.Type.ORDER, String.valueOf(lead.id)); if (!refused.contains(x.encode())) return x; }
        }
        // (a unit marked but neither moved nor rolled comes last: the marker can be left from an earlier turn)
        List<Action> picks = new ArrayList<>(); Set<Integer> wantedIds = new LinkedHashSet<>(), pickIds = new HashSet<>();
        for (int pass = 0; pass < 5; pass++) for (int id : d.pieces) {
          Piece p = g.piece(id); if (p.ordered || untookBack.contains(id)) continue;
          String v = v4.get(id); if (v == null) continue;
          boolean wanted;
          Hex from = logHex(p, t.from), end = logHex(p, t.to);
          boolean moved = from != null && end != null && !from.equals(end) && !retreated(t, v);
          if (pass == 0) wanted = rolledIn(t, v);
          else if (pass == 1) wanted = (t.ordered.contains(v) || t.attackers.contains(v)) && moved;
          else if (pass == 4) wanted = t.ordered.contains(v) || t.attackers.contains(v);
          else { Hex b = logHex(p, pass == 2 ? firstRoll(t) : t.to); wanted = from != null && b != null && !from.equals(b) && !retreated(t, v); }
          if (!wanted) continue;
          if (p.isLeader() && movesWithUnit(t, p, from, end)) continue;   // a leader that went with his unit needs no order of his own (I Am Spartacus, turn 11)
          if (TRACE != null && TRACE.equals(t.side + "" + t.number)) System.out.println("      pass " + pass + " #" + id + " " + p + " from " + from + " to " + end);
          Action x = new Action(Action.Type.ORDER, String.valueOf(id));
          if (!refused.contains(x.encode()) && pickIds.add(id)) picks.add(x);
          if (pass < 4) wantedIds.add(id);
        }
        if (picks.isEmpty()) return new Action(Action.Type.ORDERS_DONE);
        // a card whose first order narrows the rest (Double Time: one section; a unit on a section line counts for both):
        // the order that leaves the most of the units the log used still to be ordered goes first
        Action best = picks.get(0);
        if (wantedIds.size() > 1) {
          int bestLeft = -1;
          for (Action x : picks) {
            if (!wantedIds.contains(x.intArg(0))) continue;
            Game c = g.copy(); if (c == null) break;
            try { c.apply(x); } catch (RuntimeException e) { continue; }
            int left = 0; Decision cd = c.decision();
            if (cd != null && cd.kind == d.kind) for (int id : wantedIds) if (id != x.intArg(0) && cd.pieces.contains(id)) left++;
            if (left > bestLeft) { bestLeft = left; best = x; }
            if (left == wantedIds.size() - 1) break;
          }
        }
        return best;
      }
      case MOVE: {
        if (movesDone) { movedNow.clear(); movesDone = false; }   // a second move phase with no fight between (Move-Fire-Move, nothing in range)
        int until = nextActive(t);
        // a move the rules refused: the unit is put where the log has it at once, before anything else moves or fires, so
        // the slip is shown where it happens and its unit's later rolls are made from the log's hex (Mark, 30 Nov 2026:
        // "keep the attack applied to a consistent unit"; Ilerda T1: the Light Bows' shot from 9,4)
        if (pendingPlace != null) {
          Action pp = pendingPlace; pendingPlace = null; Piece p0 = g.piece(pp.intArg(1)); Hex to = Board.parse(pp.arg(2));
          if (g.unitAt(to) == null && (p0.isLeader() || g.leaderAt(to) == null || g.leaderAt(to).side == p0.side)) {
            String what = describe(pp);
            if (tryApply(pp)) { res.corrections++; why.remove(p0.id); note("  corrected at once: " + what); }
          }
        }
        if (movedNow.isEmpty()) { Action x = takeBackIdle(t, true, refused); if (x != null) return x; }   // before any move, when that frees the moved piece's order
        // first the moves the rules allow as logged, in the order the log made them (a unit whose hex or path another must
        // leave first waits for it)
        List<Integer> inOrder = new ArrayList<>(d.pieces);
        inOrder.sort(Comparator.comparingInt(id -> firstMove(t, id)));
        for (int id : inOrder) {
          if (movedNow.contains(id)) continue;
          Piece p = g.piece(id); Hex want = logHex(p, until);
          if (want == null || want.equals(p.hex)) { movedNow.add(id); continue; }
          if (!g.destinations(p).containsKey(want)) continue;
          Action x = new Action(Action.Type.MOVE, String.valueOf(id), want.toString());
          movedNow.add(id);
          if (!refused.contains(x.encode())) return x;
        }
        // Move-Fire-Move with no shot between its two moves: a unit's first drag on the way is its first move
        if (g.effectiveCard() == Card.MOVE_FIRE_MOVE) for (int id : inOrder) {
          if (movedNow.contains(id)) continue;
          Piece p = g.piece(id); Hex want = stepOnTheWay(t, p, until);
          if (want == null || want.equals(p.hex)) continue;
          Action x = new Action(Action.Type.MOVE, String.valueOf(id), want.toString());
          movedNow.add(id);
          if (!refused.contains(x.encode())) return x;
        }
        { Action x = takeBackIdle(t, false, refused); if (x != null) return x; }   // once the logged moves are made
        // then the others as near the logged hex as the rules allow
        for (int id : d.pieces) {
          if (movedNow.contains(id)) continue;
          Piece p = g.piece(id); Hex want = logHex(p, until); movedNow.add(id);
          if (want == null) continue;
          Hex best = nearest(new ArrayList<>(g.destinations(p).keySet()), want);
          String w = g.whyNot(p, want); if (w != null) { w = w + "@" + p.hex; why.put(id, w); } else why.remove(id); misplaced.add(id);   // with the hex its move began on: the film rings it (Mark, 30 Nov 2026: T7 looked adjacent from the rules' hex)
          note("move " + p + " to " + want + ": not a legal move" + (w != null ? " [" + w + "]" : "") + (best != null && Board.distance(best, want) < Board.distance(p.hex, want) ? ", to " + best + " instead" : "")
              + (Boolean.getBoolean("v4.why") ? " | ordered " + p.ordered + " | at " + want + ": " + g.unitAt(want) + " | can reach " + g.destinations(p).keySet() + " | card " + t.card : ""));
          Action place = w == null ? new Action(Action.Type.OVERRIDE, "PLACE", String.valueOf(id), want.toString(), "v4")
              : new Action(Action.Type.OVERRIDE, "PLACE", String.valueOf(id), want.toString(), w, "v4");
          if (best == null || Board.distance(best, want) >= Board.distance(p.hex, want)) {   // it cannot move nearer: put there now
            if (g.unitAt(want) == null && g.leaderAt(want) == null) { String what = describe(place); if (tryApply(place)) { res.corrections++; why.remove(id); note("  corrected at once: " + what); } }
            continue;
          }
          Action x = new Action(Action.Type.MOVE, String.valueOf(id), best.toString());
          if (!refused.contains(x.encode())) { pendingPlace = place; return x; }
        }
        movesDone = true; return new Action(Action.Type.MOVES_DONE);
      }
      case COMBAT: {
        movedNow.clear();   // a later move phase (Move-Fire-Move) moves again
        if (fsHeld != null && !fsHeld.used) {   // rolled before the UE player's First Strike, and the attack did not go on: it does not count
          fsHeld.used = true; fsHeld.stray = true; rollIx = Math.max(rollIx, t.rolls.indexOf(fsHeld) + 1);
          note("the attack's roll " + fsHeld.faces + ", made before the First Strike, did not count: the attacker did not stay");
        }
        fsHeld = null; fsPending = false;
        while (rollIx < t.rolls.size()) {
          Roll r = t.rolls.get(rollIx);
          // a roll of the other side no attack took; a leader check's roll is no attack. A First Strike's roll comes first,
          // right after the attack's markers, and can force the attacker back before it rolls: its markers name the attack
          boolean fsRoll = r.side != t.side && t.passivePlays.contains(Card.FIRST_STRIKE) && (r.freshAttacker || r.freshTarget);
          if ((r.side != t.side && !fsRoll) || r.used || r.leaderCheck) { rollIx++; continue; }
          if (fsRoll) {   // the attacker's own roll after it, if it was not forced back first: the attack is read from that
            for (int j = rollIx + 1; j < t.rolls.size(); j++) { Roll q = t.rolls.get(j);
              if (q.side != t.side || q.used || q.leaderCheck) continue;
              if (!q.freshAttacker && !q.freshTarget) { rollIx = j; r = q; fsRoll = false; }
              break; }
          }
          Piece[] at = attackOf(t, d, r);
          if (at == null && !r.freshAttacker && !r.freshTarget && !t.rolls.isEmpty() && t.rolls.indexOf(r) > 0) {
            // more dice in the combat just fought that the rules did not need: the players rolled them and went on (a
            // correction within the phase, not a slip: Mark, 30 Nov 2026). Left out of the film, said only in the report.
            r.stray = true; res.rollsSetAside++; note("roll " + r + ": set aside, the players' own correction within the combat" + (Boolean.getBoolean("v4.why") ? why(t, d, r) : ""));
            rollIx++; continue;
          }
          if (at == null) {
            note("roll " + r + ": no attack the rules allow" + (Boolean.getBoolean("v4.why") ? why(t, d, r) : ""));
            Piece tg = unitOf(r.target); if (tg == null) tg = uePiece(r.target);   // said in the film and report as a log slip (Mark, 29 Nov 2026: slips in red), not dropped unseen
            Piece ua = unitOf(r.attacker);
            if (ua != null && misplaced.contains(ua.id))   // fired from where the log has it after a move the rules refused: the same slip
              tryApply(new Action(Action.Type.OVERRIDE, "UNUSED", t.side.name(), String.valueOf(r.faces.size()), String.valueOf(tg == null ? 0 : tg.id), String.valueOf(ua.id), "move", "v4"));
            else tryApply(new Action(Action.Type.OVERRIDE, "UNUSED", t.side.name(), String.valueOf(r.faces.size()), String.valueOf(tg == null ? 0 : tg.id), "v4"));
            rollIx++; continue;
          }
          Action x = new Action(Action.Type.ATTACK, String.valueOf(at[0].id), at[1].hex.toString());
          if (refused.contains(x.encode())) { rollIx++; continue; }
          if (Boolean.getBoolean("v4.why")) { int want = g.diceByRules(at[0], at[1]); if (want != r.faces.size()) note("dice: " + at[0] + " at " + at[1] + ": UE rolls " + want + ", the log " + r.faces.size() + " " + r.faces); }
          shortRoll = null; streamFrom(t, rollIx); lastAttack = r; lastAttacker = at[0].id;
          int want = g.diceByRules(at[0], at[1]), have = r.faces.size();
          if (have < want && !fsRoll) {   // short: unless the side's next roll makes the count up (Raphia T9: 4 dice, then 1)
            Roll next = null; for (int i = rollIx + 1; i < t.rolls.size(); i++) { Roll q = t.rolls.get(i); if (!q.used && q.side == t.side) { next = q; break; } }
            if (next == null || have + next.faces.size() != want) { realLeft = have; padLeft = shortPad = want - have; shortRoll = r; res.corrections++; note("short roll: " + at[0] + " at " + at[1] + ": the log " + have + " dice, the rules " + want); }
          }
          return x;
        }
        // live: an attack marked with no roll yet (a v4.3 player who waits for the answer): read from its markers, so the
        // UE player can answer it (First Strike, evade) before its dice; they come with the roll
        if (res.open && t.pendAttacker != null && t.pendTarget != null) {
          Roll pr = new Roll(t.to, t.side, t.pendAttacker, t.pendTarget); pr.freshAttacker = pr.freshTarget = true;
          Piece[] at = attackOf(t, d, pr);
          if (at != null) {
            Action x = new Action(Action.Type.ATTACK, String.valueOf(at[0].id), at[1].hex.toString());
            if (!refused.contains(x.encode())) { lastAttack = null; lastAttacker = at[0].id; t.pendAttacker = null; return x; }
          }
        }
        return new Action(Action.Type.COMBAT_DONE);
      }
      case RESPOND: {
        if (lastAttack != null && d.options.contains("EVADE")) {   // v4 logs the evade between the target being marked and the attack's roll
          int prev = t.from; for (Roll r : t.rolls) if (r.at < lastAttack.at) prev = r.at;
          for (int i : t.evades) if (i > prev && i < lastAttack.at) { attackDice(t); return new Action(Action.Type.RESPOND, "EVADE"); }
        }
        if (d.options.contains("FIRST_STRIKE") && t.passivePlays.contains(Card.FIRST_STRIKE)) { t.passivePlays.remove(Card.FIRST_STRIKE); passiveRoll(t, true); return new Action(Action.Type.RESPOND, "FIRST_STRIKE"); }
        attackDice(t);   // the attack is rolled once the target has answered: its dice are the log's attack roll
        return new Action(Action.Type.RESPOND, d.options.contains("STAND") ? "STAND" : d.options.get(0));
      }
      case LEADER_CHECK: { anyRoll(t, d.msg != null && d.msg.key.endsWith("1") ? 1 : 2); return new Action(Action.Type.ROLL); }
      case SELECT_PIECE: {   // Rally: a block to each unit the log shows recovering one (Ilerda 09-2026, T12: none was given and the turn ended there)
        if (g.effectiveCard() != Card.RALLY) return null;
        for (int id : d.pieces) {
          String v = v4.get(id); if (v == null) continue;
          int[] s = at(v, t.from); List<int[]> l = moves.get(v); if (s == null || l == null) continue;
          int prev = s[2], up = 0;
          for (int[] m : l) { if (m[0] < t.from) continue; if (m[0] >= t.to) break; if (m[3] > prev) up += m[3] - prev; prev = m[3]; }
          if (up > rallied.getOrDefault(id, 0)) { rallied.merge(id, 1, Integer::sum); return new Action(Action.Type.SELECT_PIECE, String.valueOf(id)); }
        }
        return d.canDecline ? new Action(Action.Type.DECLINE) : null;
      }
      case IGNORE_FLAGS: {
        Piece u = d.subject > 0 ? g.piece(d.subject) : null;
        int flags = 0; if (lastAttack != null) for (Face f : lastAttack.faces) if (f == Face.FLAG) flags++;
        if (d.msg != null && d.msg.args.length > 1 && d.msg.args[1] instanceof Integer) flags = (Integer) d.msg.args[1];   // the engine's own count: a battle back's flags are not the attack's (Raphia Tony R v Mike, turn 8)
        int moved = 0;
        if (u != null && u.hex != null) { Hex to = logHex(u, nextCombat(t)); moved = to == null ? flags : Board.distance(u.hex, to); }
        int per = u == null ? 1 : Math.max(1, g.retreatHexes(u));   // a flag moves it that many hexes (light cavalry 4: Mark, 28 Nov 2026)
        int ign = Math.max(0, Math.min(d.max, flags - (moved + per - 1) / per));
        if (moved == 0 && ign > 0 && u != null && !u.isLeader() && v4.get(u.id) != null) {   // it stayed, and lost more blocks than the hits: flags it could not retreat for (CCA UE vs v4.3, 22 Dec 2026)
          int[] at = at(v4.get(u.id), nextCombat(t)); int logBlocks = at == null || at[0] <= 0 ? 0 : at[2];
          if (logBlocks < u.blocks) {   // taking every flag: its retreat blocked, the blocks it loses are the log's
            Game c = g.copy();
            if (c != null) try {
              c.apply(new Action(Action.Type.IGNORE_FLAGS, "0"));
              Piece cu = c.piece(u.id); Decision cd = c.decision();
              boolean stays = cu.gone || cu.hex == null || u.hex.equals(cu.hex);
              boolean retreatAsked = cd != null && (cd.kind == Decision.Kind.RETREAT) && cd.subject == u.id;
              if (stays && !retreatAsked && (cu.gone || cu.hex == null ? 0 : cu.blocks) == logBlocks) ign = 0;
            } catch (RuntimeException ignored) { }
          }
        }
        return new Action(Action.Type.IGNORE_FLAGS, String.valueOf(ign));
      }
      case RETREAT: case EVADE: {
        Piece u = d.subject > 0 ? g.piece(d.subject) : null;
        Hex to = u == null ? null : logHex(u, nextCombat(t));
        Hex best = d.kind == Decision.Kind.RETREAT ? reaching(g, d, to, 0) : null;
        if (best == null) best = nearest(d.hexes, to);
        return best == null ? null : new Action(Action.Type.RETREAT, best.toString());
      }
      case LEADER_RETREAT: {
        Piece u = d.subject > 0 ? g.piece(d.subject) : null;
        if (u != null && u.hex != null && g.unitAt(u.hex) == null) leaderFled.put(u.hex, u.id);   // a lone leader's hex: no Momentum Advance onto it
        Hex to = u == null ? null : logHex(u, nextCombat(t));
        if (to == null && d.options.contains("OFF")) return new Action(Action.Type.LEADER_RETREAT, "OFF");
        Hex best = nearest(d.hexes, to);
        return best != null ? new Action(Action.Type.LEADER_RETREAT, best.toString()) : d.options.isEmpty() ? null : new Action(Action.Type.LEADER_RETREAT, d.options.get(0));
      }
      case ADVANCE: {
        Piece u = d.subject > 0 ? g.piece(d.subject) : null;
        Hex to = u == null ? null : logHex(u, nextCombat(t));
        if (to != null && !to.equals(u.hex)) { Hex best = nearest(d.hexes, to); if (best != null && Board.distance(best, to) < Board.distance(u.hex, to)) return new Action(Action.Type.ADVANCE, best.toString()); }
        if (to != null && lastAttack != null) {   // Ilerda 09-2026, T9: 5,6 -> 4,6 -> 5,6, then the bonus attack
          List<int[]> l = moves.get(v4.get(u.id)); int until = nextCombat(t);
          if (l != null) for (int[] m : l) if (m[0] > lastAttack.at && m[0] < until && m[1] > 0) { Hex h = Board.hex(m[1], m[2]); if (!h.equals(u.hex) && d.hexes.contains(h)) return new Action(Action.Type.ADVANCE, h.toString()); }
        }
        return new Action(Action.Type.DECLINE);
      }
      case BONUS_ATTACK: {
        Piece u = d.subject > 0 ? g.piece(d.subject) : null;
        for (int i = rollIx; i < t.rolls.size(); i++) {
          Roll r = t.rolls.get(i); if (r.side != t.side || r.used || r.leaderCheck) continue;
          Piece a = unitOf(r.attacker), tg = unitOf(r.target);
          if (tg == null && r.damaged != null && (a == null || a.id == u.id)) {   // its target marker gone (an evade): the unit the log says it damaged
            List<Integer> there = new ArrayList<>(); for (Hex h : d.hexes) { Piece q = g.unitAt(h); if (q != null) there.add(q.id); }
            tg = kindNamed(there, r.damaged);
          }
          if (u != null && tg != null && tg.hex != null && d.hexes.contains(tg.hex) && (a == null || a.id == u.id || !r.freshAttacker)) {   // the advancing unit's marker stays on it
            streamFrom(t, i); lastAttack = r; lastAttacker = u.id;
            return new Action(Action.Type.BONUS_ATTACK, tg.hex.toString());
          }
          break;
        }
        return new Action(Action.Type.DECLINE);
      }
      default: return null;
    }
  }
  /** The dice for the next step: the faces of roll i and of the rolls after it, in the log's order, as the engine asks for them
   *  (an attack, its battle back, a leader check, Darken the Sky's second round...). settle() then counts which rolls it used. */
  List<Roll> streamRolls; int streamStart;
  /** A short roll: the log's dice still to come, then the dice the players left unrolled. */
  int realLeft, padLeft, shortPad; Roll shortRoll;
  void streamFrom(Turn t, int i) {
    realLeft = 0; padLeft = 0;
    if (shortRoll != null && t.rolls.get(i) == shortRoll && !shortRoll.used) { realLeft = shortRoll.faces.size(); padLeft = shortPad; }
    dice.clear(); streamRolls = new ArrayList<>(); streamStart = i;
    boolean check = t.rolls.get(i).leaderCheck;   // a leader check's own roll, or the combat's rolls without the checks between them
    for (int k = i; k < t.rolls.size(); k++) { Roll r = t.rolls.get(k); if (r.used || (r.leaderCheck != check && k > i && !check)) continue; streamRolls.add(r); dice.addAll(r.faces); if (check) break; }
    streamTotal = dice.size();
  }
  int streamTotal;
  void streamRampage(Turn t, int i, int victims) {
    realLeft = 0; padLeft = 0; dice.clear(); streamRolls = new ArrayList<>(); streamStart = i; int n = 0;
    for (int k = i; k < t.rolls.size() && n < victims; k++) { Roll r = t.rolls.get(k); if (r.used || r.leaderCheck) continue; if (r.faces.size() != 2 || (k > i && r.freshAttacker && r.freshTarget)) break; streamRolls.add(r); dice.addAll(r.faces); n++; }
    streamTotal = dice.size(); realLeft = dice.size(); padLeft = 2 * (victims - n);
    if (n < victims && rampNoted != t) { rampNoted = t; note("rampage: the log rolled against " + n + " of " + victims + " units"); }   // once a Rampage
  }
  Turn rampNoted;
  void settle(Turn t, boolean applied) {
    if (streamRolls == null) return;
    if (applied) {
      int used = streamTotal - dice.size(), n = 0;
      for (Roll r : streamRolls) {
        if (n >= used) break;
        r.used = true; n += r.faces.size();
        // a leader check's roll, a battle back or a die rolled late further on must not carry rollIx past rolls not yet played
        if (r.side == t.side && !r.leaderCheck) rollIx = Math.max(rollIx, t.rolls.indexOf(r) + 1);
      }
      if (used == 0 && !streamRolls.isEmpty() && streamRolls.get(0).side == t.side) rollIx = Math.max(rollIx, t.rolls.indexOf(streamRolls.get(0)) + 1);   // an attack that rolled nothing (evaded, or no dice)
    }
    if (applied && backRoll != null && g.shortDice > backShort) { res.corrections++; note("short battle back: the log " + backRoll.faces.size() + " dice, the rules " + (backRoll.faces.size() + g.shortDice - backShort)); }
    backRoll = null;
    streamRolls = null; dice.clear(); realLeft = 0; padLeft = 0;
  }
  /** The attacker and defender of an attack roll: the units the log marked if the rules allow it, else the ordered unit the
   *  rules give that many dice against the marked target (or against the unit the marked attacker can reach). */
  Piece[] attackOf(Turn t, Decision d, Roll r) {
    Piece a = unitOf(r.attacker), tg = unitOf(r.target);
    int n = r.faces.size();
    if (a != null && tg != null && r.freshAttacker && d.pieces.contains(a.id) && tg.hex != null && g.targets(a).contains(tg.hex)) return new Piece[] { a, tg };
    // a roll with neither marker new, its marked attacker done: more dice of the combat just fought (a die rolled again, a
    // check), not a new attack by another unit (Raphia ds_mb 26a, T2: a die after the elephant's attack on an evading
    // leader was taken as the Light Infantry's shot, and its own shot then had no attack left)
    if (!r.freshAttacker && !r.freshTarget && a != null && !d.pieces.contains(a.id) && (a.isLeader() || a.ordered)) return null;
    Piece best = null; int bs = -1;
    for (int id : d.pieces) {
      Piece p = g.piece(id); if (p.isLeader() || p.hex == null) continue;
      if ((a == null || p.id != a.id) && attacksLater(t, r, p)) continue;   // Ilerda 09-2026, T1: its own roll is still to come
      for (Hex h : g.targets(p)) {
        Piece q = g.unitAt(h); if (q == null) continue;
        int sc = (tg != null && q.id == tg.id ? (r.freshTarget ? 4 : 3) : 0) + (a != null && p.id == a.id ? (r.freshAttacker ? 3 : 1) : 0)
            + (g.diceByRules(p, q) == n ? 3 : 0) + (t.attackers.contains(v4.get(p.id)) ? 1 : 0) + (a == null && r.marked != null && r.marked.equals(v4.get(p.id)) ? 3 : 0)
            + (h.equals(logHex(q, r.at)) && p.hex.equals(logHex(p, r.at)) ? 1 : 0);   // where the log has them at the roll
        if (tg == null && r.damaged != null && kindNamed(Collections.singletonList(q.id), r.damaged) != null) sc += 3;   // no target marker: the unit the log says it damaged
        if (tg == null && a == null) sc -= 2;
        if (sc > bs) { bs = sc; best = p; tgBest = q; }
      }
    }
    return best != null && bs >= 5 ? new Piece[] { best, tgBest } : null;
  }
  Piece tgBest;
  boolean attacksLater(Turn t, Roll r, Piece p) {
    for (int i = t.rolls.indexOf(r) + 1; i < t.rolls.size(); i++) { Roll q = t.rolls.get(i); if (q.side != t.side || q.used || q.leaderCheck || !q.freshAttacker) continue; Piece u = unitOf(q.attacker); if (u != null && u.id == p.id) return true; }
    return false;
  }
  int lastAttacker; Roll backRoll; int backShort;
  /** Why a roll found no attack (-Dv4.why=true): the pieces as UE and the log have them. */
  String why(Turn t, Decision d, Roll r) {
    Piece a = unitOf(r.attacker), tg = unitOf(r.target);
    StringBuilder b = new StringBuilder();
    if (a != null) b.append(" | att ").append(a).append(" ue@").append(a.hex).append(" log@").append(logHex(a, r.at)).append(a.ordered ? " ordered" : " NOT ordered").append(d.pieces.contains(a.id) ? " can attack" : " cannot attack (now)").append(" dice ").append(tg == null || a.hex == null || tg.hex == null ? "?" : String.valueOf(g.diceByRules(a, tg)));
    else b.append(" | att ?");
    if (tg != null) b.append(" | tgt ").append(tg).append(" ue@").append(tg.hex).append(" log@").append(logHex(tg, r.at)).append(a != null && a.hex != null && tg.hex != null ? " dist " + Board.distance(a.hex, tg.hex) : "");
    else b.append(" | tgt ?");
    if (a != null && a.hex != null) b.append(" | targets ").append(g.targets(a));
    b.append(" | can attack: "); for (int id : d.pieces) b.append(g.piece(id)).append(' ');
    return b.toString();
  }
  /** The unit's position changed only after the other side's roll in the turn (a retreat from a battle back), not by an order. */
  boolean retreated(Turn t, String v) {
    int fr = firstRoll(t); int[] before = at(v, fr); int[] after = at(v, t.to);
    if (before == null || after == null || (before[0] == after[0] && before[1] == after[1])) return false;
    List<int[]> l = moves.get(v); if (l == null) return false;
    for (int[] m : l) if (m[0] >= fr && m[0] < t.to && (m[1] != before[0] || m[2] != before[1])) {
      for (Roll r : t.rolls) if (r.side != t.side && r.at < m[0] && r.at >= fr) return true;   // a battle back came first
      return false;
    }
    return false;
  }
  boolean anyOrdered(Side s) { for (Piece p : g.pieces()) if (p.side == s && p.ordered) return true; return false; }
  /** When the log first moved a UE piece in the turn (its event index; MAX if it did not). */
  int firstMove(Turn t, int ueId) {
    String v = v4.get(ueId); List<int[]> l = v == null ? null : moves.get(v); if (l == null) return Integer.MAX_VALUE;
    int[] p = at(v, t.from);
    for (int[] m : l) if (m[0] >= t.from && m[0] < t.to && p != null && (m[1] != p[0] || m[2] != p[1])) return m[0];
    return Integer.MAX_VALUE;
  }
  /** The unit (or the leader with it) rolled as the marked attacker in the turn. */
  boolean rolledIn(Turn t, String v) {
    for (Roll r : t.rolls) if (r.side == t.side && r.attacker != null) {
      if (r.attacker.equals(v)) { Piece l = uePiece(v); if (l == null || !l.isLeader() || unitWith(l, r.at) == null) return true; continue; }
      Piece u = unitOf(r.attacker); if (u != null && v.equals(this.v4.get(u.id))) return true;
      Piece l = uePiece(r.attacker); u = l != null && l.isLeader() ? unitWith(l, r.at) : null; if (u != null && v.equals(this.v4.get(u.id))) return true;
    }
    return false;
  }
  /** The unit of his side the log has in a leader's hex at event i: the unit that rolled when the log names the leader on
   *  top of its stack (Raphia ds_mb 26a, T7: the Warriors moved onto Echecratus' hex, then "attacks from Echecratus"). */
  Piece unitWith(Piece l, int i) {
    Hex h = logHex(l, i); if (h == null) return null;
    for (Piece u : g.pieces()) if (u.side == l.side && !u.isLeader() && !u.gone && h.equals(logHex(u, i))) return u;
    return null;
  }
  int firstRoll(Turn t) { for (Roll r : t.rolls) if (r.side == t.side && !r.card) return r.at; return t.to; }
  /** The next roll by the side not playing, before the next attack: its dice for the engine (a battle back, a First Strike). */
  /** The dice of the attack under way (lastAttack) for a step that rolls them after the target's answer. */
  void attackDice(Turn t) { if (lastAttack != null && !lastAttack.used) streamFrom(t, t.rolls.indexOf(lastAttack)); }
  boolean passiveRoll(Turn t, boolean firstStrike) {
    // the other side's rolls that belong to this attack: after the side's previous roll (a First Strike is rolled before
    // the attack's own dice) and before its next one (a battle back after them)
    int a = lastAttack == null ? rollIx : t.rolls.indexOf(lastAttack), lo = 0;
    for (int i = a - 1; i >= 0; i--) if (t.rolls.get(i).side == t.side) { lo = i + 1; break; }
    for (int i = lo; i < t.rolls.size(); i++) {
      Roll r = t.rolls.get(i);
      // the attacker's own later roll ends the search, unless the attack already took it (a die rolled on its own to
      // make up the attack's count, e.g. Raphia's elephant: 4 dice, then 1: Mark, 29 Nov 2026)
      if (r.side == t.side) { if (i > a && !r.used && !r.leaderCheck) return false; continue; }
      if (r.used || r.leaderCheck) continue;
      streamFrom(t, i);
      // the battle back's dice are this roll's and no one else's: the dice the rules give beyond them stay unrolled (a
      // short roll), unless the player rolled them late (Ilerda 09-2026, T11: 2 dice uphill, Caesar's third die after the
      // next combat, "Jim damages Roman Heavy Infantry" - the unit battled back at)
      dice.clear(); streamRolls = new ArrayList<>(); streamRolls.add(r); dice.addAll(r.faces);
      // ... and the same side's rolls straight after it, before the attacker's next roll: dice rolled to make up the count
      // (Raphia, Mike vs Tony 2, T5: a First Strike rolled 3 dice, then 1)
      int k0 = i + 1;
      for (; k0 < t.rolls.size(); k0++) { Roll q = t.rolls.get(k0); if (q.used || q.leaderCheck) continue;
        if (q.side == t.side && !(!firstStrike && ownDie(q))) break;
        streamRolls.add(q); dice.addAll(q.faces); }
      if (firstStrike) {   // the attack, if it survives, is rolled after the First Strike: its dice follow in the same stream
        boolean first = true;
        for (; k0 < t.rolls.size(); k0++) { Roll q = t.rolls.get(k0); if (q.used || q.leaderCheck) continue;
          if (q.side != t.side || (!first && (q.freshAttacker || q.freshTarget))) break;
          // the attack's roll, then any dice it rolls again with no new marker (an elephant's swords: Raphia DS log, turn 7,
          // "rolls 1 die" after the elephant's attack was taken as a correction and the engine rolled its own dice)
          streamRolls.add(q); dice.addAll(q.faces); first = false; }
        streamTotal = dice.size(); return true;
      }
      if (lastAttack != null && i > a && !t.passivePlays.contains(Card.FIRST_STRIKE)) for (int k = i + 1; k < t.rolls.size(); k++) {
        Roll q = t.rolls.get(k); if (q.side == t.side || q.used || q.leaderCheck || q.damagedId == null || lastAttacker == 0 || streamRolls.contains(q)) continue;
        boolean second = false;   // not the first roll of its side after an attack (that one is the attack's battle back)
        for (int j = k - 1; j > i; j--) { Roll b = t.rolls.get(j); if (b.leaderCheck) continue; if (b.side == t.side) break; second = true; break; }
        Piece hit = unitOf(q.damagedId);
        if (second && hit != null && hit.id == lastAttacker) { streamRolls.add(q); dice.addAll(q.faces); note("battle back: " + q.faces.size() + " of its dice rolled late " + q.faces); }
      }
      streamTotal = dice.size(); realLeft = dice.size(); padLeft = 6; backRoll = r; backShort = g.shortDice;
      return true;
    }
    return false;
  }

  /** A die the attacking player rolled for the defender's battle back, to make up its count: no new marker, and the hit it
   *  scored is on the attacker (Raphia ds_mb 26, T7: the elephant's battle back, 2 dice and then 1 more by the other player). */
  boolean ownDie(Roll q) {
    if (q.freshAttacker || q.freshTarget || q.damagedId == null || lastAttacker == 0) return false;
    Piece hit = unitOf(q.damagedId); return hit != null && hit.id == lastAttacker;
  }
  /** The next roll still unused, by either side (a leader check). */
  /** A leader whose start and end hexes in the turn are those of a unit of his side (he moved with it, or stayed with it). */
  boolean movesWithUnit(Turn t, Piece l, Hex from, Hex end) {
    if (from == null || end == null || from.equals(end)) return false;
    for (Piece u : g.pieces()) { if (u.side != l.side || u.isLeader() || u.gone) continue;
      if (from.equals(logHex(u, t.from)) && end.equals(logHex(u, t.to))) return true; }
    return false;
  }
  /** Of the pieces given, the one whose unit type the v4 name ends with ("Greek Auxilia Infantry": AX), the longest type name winning. */
  /** A Rampage roll the log does not tie to a unit (no target marker, nothing damaged): v4 left the order to the players
   *  and the log only shows where hits landed (Mark, 28 Nov 2026: "working out from the end which rolls can be safely
   *  applied to the other units"). The units the later rolls of this Rampage name are kept for them; of the rest, one this
   *  roll's faces would not have hit (a roll that did no damage), else the first. */
  Piece rampageGuess(Turn t, int i, Decision d) {
    Set<Integer> claimed = new HashSet<>();
    int left = d.pieces.size() - 1;
    for (int k = i + 1; k < t.rolls.size() && left > 0; k++) {
      Roll r = t.rolls.get(k); if (r.used || r.faces.size() != 2) continue;   // a Rampage rolls two dice against each
      left--;
      Piece q = unitOf(r.target); if (q == null && r.target != null) q = uePiece(r.target);
      if (q == null && r.damaged != null) q = kindNamed(d.pieces, r.damaged);
      if (q != null && d.pieces.contains(q.id)) claimed.add(q.id);
    }
    Roll me = t.rolls.get(i); Piece first = null;
    for (int id : d.pieces) {
      if (claimed.contains(id)) continue;
      Piece p = g.piece(id); if (first == null) first = p;
      boolean hits = false;
      for (Face f : me.faces) if (p.isLeader() ? f == Face.LEADER : f == Face.of(p.kind.weight)) hits = true;
      if (!hits) return p;
    }
    return first != null ? first : g.piece(d.pieces.get(0));
  }
  Piece kindNamed(List<Integer> ids, String v4name) {
    Piece best = null; int len = 0;
    for (int id : ids) { Piece p = g.piece(id); String k = p.kind.name; String n = k.endsWith(" Infantry") && !v4name.contains(k) && k.indexOf(' ') < k.length() - 9 ? k.substring(0, k.length() - 9) : k;   // "Light Bow Infantry" is v4's "Light Bows"; "Light Infantry" stays whole
      if (v4name.contains(n) && n.length() > len) { best = p; len = n.length(); } }
    return best;
  }
  void anyRoll(Turn t) { anyRoll(t, 0); }
  /** A roll for a leader check of n dice (0: any roll): the log's check roll of as many dice (v4 checks after each hit,
   *  UE once the combat is over: a 2-dice check v4 made before the unit was destroyed is not UE's 1-die check). */
  void anyRoll(Turn t, int n) {
    int from = lastAttack == null ? rollIx : Math.min(rollIx, t.rolls.indexOf(lastAttack));
    for (int pass = n > 0 ? 0 : 1; pass < 2; pass++)
      for (int i = from; i < t.rolls.size(); i++) {
        Roll r = t.rolls.get(i);
        // not past the next attack: its checks are its own (Ilerda 09-2026, T12: a 2-dice check four rolls on was taken for a 1-die check, and the bonus attack between them was lost)
        if (i > from && i >= rollIx && r.side == t.side && !r.used && !r.leaderCheck && r.freshTarget) break;
        if (!r.used && r.leaderCheck && (pass == 1 || r.faces.size() == n)) { streamFrom(t, i); return; }   // the log's check roll
      }
    for (int i = rollIx; i < t.rolls.size(); i++) {
      Roll r = t.rolls.get(i); if (r.used) continue;
      if (r.side == t.side && r.attacker != null && i > rollIx) break;
      streamFrom(t, i); return;
    }
  }
  /** An attacker the log did not mark: an ordered unit that can reach the marked target (or, with no target either, the one whose position the log changed least). */
  Piece guessAttacker(Turn t, Decision d, Roll r, Piece tg) {
    Piece best = null;
    for (int id : d.pieces) {
      Piece p = g.piece(id); if (p.isLeader()) continue;
      if (tg != null && tg.hex != null && g.targets(p).contains(tg.hex)) { if (best == null) best = p; }
    }
    return best;
  }
  Piece guessTarget(Piece a, Roll r) {
    List<Hex> ts = g.targets(a); return ts.size() == 1 ? g.unitAt(ts.get(0)) : null;
  }
  /** The first step of a retreat from which its later steps can end on the log's hex (tried on copies of the game), or
   *  null. The log's path is the players' own choice: any legal retreat ending where they put the unit is theirs (Mark,
   *  30 Nov 2026; Raphia ds_mb 26a, T5: 11,5 to 11,2 by 11,4, the nearer-looking 10,4 led to 10,2). */
  static Hex reaching(Game g, Decision d, Hex to, int depth) {
    if (to == null || depth > 6 || d.hexes.size() < 2) return null;
    for (Hex h : d.hexes) {
      Game c = g.copyOrReplay(); if (c == null) return null;
      try { c.applyRecorded(new Action(Action.Type.RETREAT, h.toString())); } catch (RuntimeException e) { continue; }
      for (int k = 0; k < 8; k++) {   // its single-choice steps are taken by the engine; a choice is tried in turn
        Decision n = c.decision(); Piece u = c.piece(d.subject);
        if (n == null || n.kind != Decision.Kind.RETREAT || n.subject != d.subject) { if (to.equals(u.hex)) return h; break; }
        Hex next = reaching(c, n, to, depth + 1); if (next == null) break;
        try { c.applyRecorded(new Action(Action.Type.RETREAT, next.toString())); } catch (RuntimeException e) { break; }
      }
    }
    return null;
  }
  static Hex nearest(List<Hex> hs, Hex to) {
    Hex best = null; int bd = Integer.MAX_VALUE;
    for (Hex h : hs) { int dd = to == null ? 0 : Board.distance(h, to); if (dd < bd) { bd = dd; best = h; } }
    return best;
  }

  // ------------------------------------------------------------ the battlefield put right

  String describe(Action a) {
    String[] f = a.encode().split("\\|"); Piece p = g.piece(Integer.parseInt(f[2]));
    return f[1] + " " + p + " (UE " + (p.gone ? "gone" : p.hex + " " + p.blocks + " blocks") + ") -> " + (f.length > 3 ? f[3] : "off");
  }
  /** Make the UE battlefield the log's as it stands just before event i: positions, strength, losses (logged corrections). */
  void sync(int i) {
    List<Action> fixes = new ArrayList<>(); Map<Side, Integer> lost = new EnumMap<>(Side.class);
    // first those that leave a hex (removed, or moved), so that a piece moving in finds its hex free
    List<Piece> order = new ArrayList<>(g.pieces());
    order.sort(Comparator.comparingInt(p -> p.isLeader() ? 1 : 0));
    List<Action> moves = new ArrayList<>();
    for (Piece p : order) {
      String id = v4.get(p.id); if (id == null) continue;
      int[] s = at(id, i); if (s == null) continue;
      Hex want = s[0] > 0 && (p.isLeader() || s[2] != 0) ? Board.hex(s[0], s[1]) : null;
      if (want == null && !p.gone && p.hex != null) { fixes.add(new Action(Action.Type.OVERRIDE, "REMOVE", String.valueOf(p.id), "v4")); lost.merge(p.side, 1, Integer::sum); continue; }
      if (want != null && p.gone) {   // with why the rules removed it, for the slip (Mark, 30 Nov 2026: always the reason)
        String w = cause(p, true);
        moves.add(w == null ? new Action(Action.Type.OVERRIDE, "BACK", String.valueOf(p.id), want.toString(), "v4") : new Action(Action.Type.OVERRIDE, "BACK", String.valueOf(p.id), want.toString(), w, "v4"));
        lost.merge(p.side, -1, Integer::sum);
        if (!p.isLeader() && s[2] > 0 && s[2] != Math.max(p.kind.blocks, p.startBlocks)) moves.add(new Action(Action.Type.OVERRIDE, "BLOCKS", String.valueOf(p.id), String.valueOf(s[2]), "v4"));   // (not "3 blocks; by the rules 3")
        continue;
      }
      if (want != null && !want.equals(p.hex)) {   // with the rule its move broke, for the slip (Mark, 30 Nov 2026)
        String w = why.remove(p.id);
        if (w == null && leaderFled.containsKey(want)) w = "why.leaderAlone:" + leaderFled.get(want);
        if (w == null) w = cause(p, false);
        moves.add(w == null ? new Action(Action.Type.OVERRIDE, "PLACE", String.valueOf(p.id), want.toString(), "v4")
            : new Action(Action.Type.OVERRIDE, "PLACE", String.valueOf(p.id), want.toString(), w, "v4"));
      }
      if (want != null && !p.isLeader() && s[2] > 0 && s[2] != p.blocks) fixes.add(new Action(Action.Type.OVERRIDE, "BLOCKS", String.valueOf(p.id), String.valueOf(s[2]), "v4"));
    }
    fixes.addAll(moves); misplaced.clear();
    for (Action a : fixes) {
      String what = describe(a);   // always named: which piece and what (Fable's review: "corrected: 1" alone said nothing)
      if (tryApply(a)) { res.corrections++; if (what != null) note("  corrected: " + what); }
    }
    for (Map.Entry<Side, Integer> e : lost.entrySet()) {
      if (e.getValue() == 0) continue;
      Side to = e.getKey() == Side.TOP ? Side.BOTTOM : Side.TOP;
      int n = Math.max(0, g.banners(to) + e.getValue());
      if (g.phase() != Game.Phase.OVER && tryApply(new Action(Action.Type.OVERRIDE, "BANNERS", to.name(), String.valueOf(n), "follows", "v4"))) res.corrections++;   // the score that follows from the slip above
    }
  }

  /** Why the rules have a piece elsewhere (or gone) at the turn's end, from the engine's own messages this turn: the
   *  retreat it had to make and the hexes it could not ("why.retreatBlocked:8:4"), or null. */
  String cause(Piece p, boolean gone) {
    int total = 0, blocked = 0; List<Msg> m = g.logMsgs();
    for (int i = msgFrom; i < m.size(); i++) {
      Msg x = m.get(i); if (x.args.length < 2 || !(x.args[0] instanceof Msg.P) || ((Msg.P) x.args[0]).id != p.id || !(x.args[1] instanceof Integer)) continue;
      if (x.key.equals("log.mustRetreat")) { total = (Integer) x.args[1]; blocked = 0; }
      else if (x.key.equals("log.retreatBlocked")) blocked = (Integer) x.args[1];
    }
    if (total == 0) return null;
    return blocked > 0 ? "why.retreatBlocked:" + total + ":" + (total - blocked) : "why.retreat:" + total;
  }
  /** Dump: the log's turns, then the UE replay's report. */
  public static void main(String[] a) throws Exception {
    ClassicLog l = ClassicLog.read(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])));
    String text = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[1])), java.nio.charset.StandardCharsets.UTF_8);
    ClassicReplay r = new ClassicReplay(l); r.read();
    for (Turn t : r.turns) System.out.println("T" + t.number + " " + t.side + " " + t.card + " (" + t.cardText + ") draws " + t.draws + " rolls " + t.rolls + " ordered " + t.ordered.size());
    Result res = run(l, Scenario.parse(text).code, text);
    for (String n : res.notes) System.out.println("  " + n);
    System.out.println(res.summary() + "; winner " + res.winner + " " + res.topBanners + "-" + res.bottomBanners);
    if (a.length > 2) java.nio.file.Files.write(java.nio.file.Paths.get(a[2]), res.history);
  }
}
