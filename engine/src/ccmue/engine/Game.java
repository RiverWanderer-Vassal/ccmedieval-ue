// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Msg;
import ccue.engine.GameError;
import ccue.engine.Fair;

import ccmue.engine.Board.*;
import ccmue.engine.Decision.Kind;
import ccmue.engine.Types.*;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Consumer;

/**
 * The rules engine for Commands & Colors: Medieval. A game is fully determined by its scenario text plus the list of
 * encoded actions (each carrying its own recorded randomness), so saves, network play, logs and undo all reduce to replay.
 * Turn sequence (rule book, Game Turn): play a Command card, order units and leaders, move, battle, draw a new card.
 */
public final class Game {
  static {   // core's shared pieces, set for this module (cc-ue-core engine split, v0.2.0)
    ccue.engine.Fair.SERVICE_MODULE = "CCMue";
    ccue.engine.Fair.addKey(System.getProperty("ccmue.diceKey"));   // the module's own test-key setting
    ccue.engine.Msg.english = m -> Text.EN.render(null, m);
  }
  public enum Phase { CARD, ORDER, FIRE, MOVE, COMBAT, MOVE2, END, OVER }

  public final Scenario scenario;
  public final Board board;
  final List<Piece> pieces = new ArrayList<>();
  final EnumMap<Side, List<Card>> hands = new EnumMap<>(Side.class);
  final List<Card> deck = new ArrayList<>(), discard = new ArrayList<>();
  final EnumMap<Side, Integer> banners = new EnumMap<>(Side.class);
  final EnumMap<Side, List<Msg>> bannerLog = new EnumMap<>(Side.class);
  /** The turn each banner in {@link #bannerLog} was won (the Victory Banner track shows it under the banner). */
  final EnumMap<Side, List<Integer>> bannerTurns = new EnumMap<>(Side.class);
  /** The card each side played last (as it took effect), and the section a Leadership Any Section leader was in. */
  final EnumMap<Side, Card> lastPlayed = new EnumMap<>(Side.class);
  final EnumMap<Side, Set<Section>> lastLeadershipSections = new EnumMap<>(Side.class);
  /** Sides that played First Strike this turn: they draw first at the end of the turn. */
  final List<Side> firstStrikeDraws = new ArrayList<>();
  /** Wars of the Roses (Wakefield): an extra card drawn at the end of the turn a reserve was called by a discard. */
  final List<Side> extraDraws = new ArrayList<>();
  /** Solo card systems (SOLO:CDG, SOLO:PO3), or null. */
  public Solo solo;
  final Deque<Proc> procs = new ArrayDeque<>();
  final List<Action> history = new ArrayList<>();
  final List<String> log = new ArrayList<>();       // English (tests, logs on disk)
  final List<Msg> logMsgs = new ArrayList<>();      // rendered by each client in its own language
  /** The history step that wrote each log line (-1: none) and the side whose action each step was (from CCN/CCA UE,
   *  for the log's bands): display only, never in a save. */
  final List<Integer> logStep = new ArrayList<>();
  final List<Side> stepActor = new ArrayList<>();
  final List<Integer> stepTurn = new ArrayList<>();   // the turn and phase each step was taken in (Reset: core standards "Back and Reset")
  final List<Phase> stepPhase = new ArrayList<>();
  /** For each log line: ' ' no randomness, 'S' from a secured roll or draw, 'U' from an unsecured one, 'R' a re-roll. */
  final List<Character> logMark = new ArrayList<>();
  static final String SEEDED = "SEEDED";
  /** Start marker (games from 0.0.30; Mark, 7 Dec 2026: "optimise the path, to maximum benefit of the retreating
   *  player"): of a leader's evade paths to one hex, the one he is least likely to be lost on (escapes and marsh checks
   *  weighed as chances). Older games keep fewest escapes, then fewest dice. */
  public static final String LR1 = "LR1";
  /** Games from 0.0.74: End turn before the draw (core PlayFlow.askEndTurn, v0.143.0; standard, as CCN 0.1.476): when a
   *  turn's play is over its player presses End turn before the card is drawn, so Back can still take back the last step.
   *  The Move-a-Leader window is that press; games saved before go on without it. */
  public static final String END_DRAW = "END_DRAW";
  final Map<String, String> chainHeads = new TreeMap<>();
  public final List<Roll> rolls = new ArrayList<>(); // dice shown to the UI, newest last
  public int turnRollStart, battleRollStart;
  /** Optional rules in force (travel with the START action). */
  final Set<String> options = new TreeSet<>();
  /** Turns each side has completed (scenario rules that start after a side's first turn). */
  final EnumMap<Side, Integer> sideTurns = new EnumMap<>(Side.class);
  /** Scenario objectives already scored (camps captured, extra cards drawn). */
  final Set<String> scored = new TreeSet<>();
  /** Inspired Action tokens held, and spent in the current turn (one per side per turn; two with a relic). */
  final EnumMap<Side, Integer> tokens = new EnumMap<>(Side.class), spentThisTurn = new EnumMap<>(Side.class);
  /** The Inspired Leadership Action the Leadership card took this turn (null: none). */
  Inspired.Leadership ila;
  /** The card was played as a Scout (Ambush, Clash of Shields). */
  boolean asScout;
  /** Sides whose relic was lost (Expansion #1). */
  final Set<Side> relicLost = EnumSet.noneOf(Side.class);
  /** Cry Havoc: the symbol each ordered piece took (to give it back when the order is taken back). */
  final Map<Integer, Integer> cryUse = new TreeMap<>();
  /** Recall: units still to recall with the token spent this turn. */
  int recallLeft;
  /** JB06, the running skirmish: this turn only one unit may start a Close Combat (skirmishUnit: that unit, once chosen). */
  boolean skirmishLimited; int skirmishUnit;
  /** JB06: the off-map box's token has been paid this turn. */
  boolean boxTokenPaid;
  /** The path of the latest retreat (a feigned retreat's pursuit follows it). */
  final List<Hex> lastRetreatPath = new ArrayList<>();
  /** The way each piece went this turn, hex by hex from where it started: moves along the legal route the engine found,
   *  then any retreat, evade or advance (core standard "Moves along a legal route"; the board's arrows and animations). */
  final Map<Integer, List<Hex>> routes = new HashMap<>();
  /** The way a piece went this turn, or null. */
  public List<Hex> route(int id) { List<Hex> r = routes.get(id); return r == null ? null : Collections.unmodifiableList(r); }
  /** A piece went along {@code way} (its first hex where it was): added to its way this turn. */
  void noteWay(Piece p, List<Hex> way) {
    if (p == null || way == null || way.size() < 2) return;
    List<Hex> r = routes.get(p.id);
    if (r != null && r.get(r.size() - 1).equals(way.get(0))) r.addAll(way.subList(1, way.size()));
    else routes.put(p.id, new ArrayList<>(way));
  }
  void noteStep(Piece p, Hex from, Hex to) { if (from != null && to != null && !from.equals(to)) noteWay(p, Arrays.asList(from, to)); }
  public int sideTurns(Side s) { return sideTurns.getOrDefault(s, 0); }

  Side active; int turn; Phase phase = Phase.CARD; Side winner; boolean draw;
  /** Catch-up (CatchUp): the last turn as it ended, whether a catch-up is under way, the pieces it may not order or
   *  un-order, and the banners before the current turn's start (null: its start scored or brought an event). */
  CatchUp.TurnRecord lastTurn; boolean catchUp; final Set<Integer> catchUpLocked = new TreeSet<>(); int[] turnStartMark;
  /** A catch-up is in progress (the side catching up is the active side). */
  public boolean catchingUp() { return catchUp; }
  /** The side that may catch up now, or null. */
  public Side catchUpSide() { return CatchUp.available(this) ? lastTurn.side : null; }
  /** A catch-up now would leave something to do: a unit to order, move or battle (tried on a copy of the game). */
  public boolean catchUpUseful() {
    if (!CatchUp.available(this)) return false;
    try {
      Game g = copyOrReplay(); g.apply(new Action(Action.Type.OVERRIDE, "CATCHUP", "?"));
      return g.catchUp && g.decision != null && (!g.decision.pieces.isEmpty() || !g.decision.options.isEmpty());
    } catch (RuntimeException e) { return false; }
  }
  /** The side that would catch up (its last turn), whether or not it may now; null with Catch-up off or no turn ended. */
  public Side catchUpCandidate() { return option(CatchUp.OPTION) && lastTurn != null && solo == null && phase != Phase.OVER ? lastTurn.side : null; }
  /** Why the game ended (results summary; shared words banners, sudden-death, surrender, concession, draw); null while it goes on. */
  String endReason;
  public String endReason() { return endReason; }
  /** The card played, the card it acts as (Counter Attack), the side's Command when it was played. */
  Card played, effective; int command;
  Decision decision;
  int overrides;
  /** The sides playing in Manual (the rules off; core RulesOff, from CCA UE #32 and CCN UE #282), and those of them
   *  Supervised (the rules monitor says in the log whether each change could have been made by the rules). */
  final EnumSet<Side> manual = EnumSet.noneOf(Side.class), supervised = EnumSet.noneOf(Side.class);
  /** Is side s playing in Manual? */
  public boolean manual(Side s) { return s != null && manual.contains(s); }
  /** Is any side in Manual (the computer does not play then)? */
  public boolean anyManual() { return !manual.isEmpty(); }
  /** The whole table in Manual (every army). */
  public boolean allManual() { return manual.size() == Side.values().length; }
  public boolean supervised(Side s) { return s != null && supervised.contains(s); }
  /** When each side went into Manual (its first action, 1-based). */
  final Map<Side, Integer> manualFrom = new EnumMap<>(Side.class);
  /** The spans of actions played with the rules off, [first, last] (1-based), for the log and the results. */
  final List<int[]> manualSpans = new ArrayList<>();
  public List<int[]> manualSpans() { List<int[]> l = new ArrayList<>(); for (int[] x : manualSpans) l.add(x.clone()); if (!manual.isEmpty()) { int f = Integer.MAX_VALUE; for (int v : manualFrom.values()) f = Math.min(f, v); l.add(new int[] { f, history.size() }); } return l; }
  /** A battle (or other procedure) is part-way through: turning the rules on then resumes from the start of the active side's turn. */
  public boolean halfFought() { return !procs.isEmpty(); }
  /** Back to the rules: what must be put right first (empty when the position is sound): one unit and one Leader a hex,
   *  blocks within strength, and the hand the Command gives (less the card in play on the side's own turn). */
  public List<Msg> returnCheck(Side s) {
    List<Msg> l = new ArrayList<>(); Map<Hex, Integer> units = new HashMap<>(), leaders = new HashMap<>();
    for (Piece p : pieces) {
      if (p.gone || p.hex == null) continue;
      if (p.isLeader() || p.kind != Types.Kind.WAGON) (p.isLeader() ? leaders : units).merge(p.hex, 1, Integer::sum);   // 2C05: a wagon shares a hex
      if (!p.isLeader() && (p.blocks < 1 || p.blocks > Math.max(p.kind.blocks, p.startBlocks))) l.add(Msg.of("check.blocks", Msg.p(p), p.blocks));
    }
    for (Map.Entry<Hex, Integer> e : units.entrySet()) if (e.getValue() > 1) l.add(Msg.of("check.stackUnits", e.getKey()));
    for (Map.Entry<Hex, Integer> e : leaders.entrySet()) if (e.getValue() > 1) l.add(Msg.of("check.stackLeaders", e.getKey()));
    if (hh == null && solo == null) {   // hidden hands: the service holds the cards, the count is its own (solo: the system's own hands)
      int n = hands.get(s).size(), want = scenario.cards.get(s) - (s == active && played != null && !hands.get(s).contains(played) ? 1 : 0);
      if (n != want) l.add(Msg.of("check.cardsCommand", s, n, want));
    }
    return l;
  }
  /** Play resumes at the start of a side's turn: the card in play goes back to its hand, the turn begins again. */
  void resumeTurn(Side s) {
    if (played != null && active != null && !hands.get(active).contains(played) && !discard.contains(played)) hands.get(active).add(played);
    procs.clear(); active = s;
    log("log.resumeTurn", s);
    turnStart();
  }
  /** Leadership: the leader the card was issued to (0: none chosen yet; -1: the one-unit alternative). */
  int leadershipLeader;
  /** Cry Havoc and Rally: the dice rolled, and those still to use (light, medium, heavy, leader, flag). */
  int[] symbolsLeft; List<Face> cardDice = new ArrayList<>();
  /** The "order 1 unit of your choice" alternative is in force for this card. */
  boolean oneUnitChoice;
  /** Rolls made when the orders were given: an order can be taken back until anything more is rolled. */
  int rollsAtOrders;

  private Random rng;   // not final: a game rebuilt from its record for play rolls afresh (liveDice)
  Action current;   // package: GameCopy reads it
  private Consumer<String> logListener;

  /** Dice shown to the players: who rolled, why, the faces, and the result once known. */
  public static final class Roll implements java.io.Serializable {
    public final Side side; public final Msg title; public final List<Face> faces; public final int targetId; public Msg result;
    /**
     * For the results summary (cc-ue-core results): the faces that would have scored for this roll, as the rules
     * decided at the time (null: not a roll for hits), the dice that scored before armour, stature or capped losses
     * (-1: not a hit roll) and the flags rolled that count (-1: flags don't apply). Recordings only: no rule reads them.
     */
    public Set<Face> hitFaces; public int hits = -1, flags = -1;
    Roll hitsOn(Set<Face> faceSet) { hitFaces = faceSet; int n = 0; for (Face f : faces) if (faceSet.contains(f)) n++; hits = n; return this; }
    Roll(Side s, Msg t, List<Face> f, int target) { side = s; title = t; faces = new ArrayList<>(f); targetId = target; }
    @Override public String toString() { return title + ": " + faces + (result == null ? "" : " — " + result); }
  }

  // ------------------------------------------------------------------ construction / replay

  public Game(Scenario s) { this(s, new SecureRandom()); }
  public Game(Scenario s, Random rng) {
    this.scenario = s; this.board = s.buildBoard(); this.rng = rng;
    for (Side sd : Side.values()) { hands.put(sd, new ArrayList<>()); banners.put(sd, 0); bannerLog.put(sd, new ArrayList<>()); bannerTurns.put(sd, new ArrayList<>()); }
    int id = 1;
    for (Scenario.UnitDef u : s.units) {
      Piece p = new Piece(id++, u.side, u.kind, null, u.art, u.hex);
      p.blocks = u.blocks; p.startBlocks = u.blocks;   // a scenario may field a unit above or below the normal strength
      p.noRanged = u.noRanged; p.bow = u.bow; p.special = u.special; p.reserve = u.reserve; p.relic = u.relic;
      p.mark = u.mark; p.worth = u.worth;
      p.francisca = s.option("FRANCISCA", u.side) && (u.kind == Types.Kind.W || u.kind == Types.Kind.M || u.kind == Types.Kind.H);   // Tours: the francisca
      if (s.option("WOTR") && u.kind == Types.Kind.A) { p.noRanged = true; p.retreatPerFlag = 1; }   // Wars of the Roses auxilia: 1 hex a flag, no ranged attack
      if ("AMBUSH".equals(u.mark) && s.option("AMBUSH_HIDDEN", u.side)) p.hidden = true;     // Towton: may not be attacked until ordered
      if (u.mark != null && s.option("LOW_MORALE_" + u.mark)) { p.retreatPerFlag = p.retreat() + 1; p.panicky = true; }   // Hedgeley Moor: low morale, 1 extra hex a flag and panic
      if (u.mark != null && s.noble(u.mark) != null) p.noble = u.mark;   // Bosworth: waits for its noble to declare
      pieces.add(p);
    }
    for (Scenario.LeaderDef l : s.leaders) { Piece p = new Piece(id++, l.side, null, l.name, l.art, l.hex); p.reserve = l.reserve; p.royal = l.royal; p.queen = l.queen; p.mark = l.mark; p.worth = l.worth; p.family = l.family; p.cardLoss = l.cardLoss; if (l.mark != null && s.noble(l.mark) != null) p.noble = l.mark; pieces.add(p); }
    for (Card c : Card.values()) if (!s.noCards.contains(c)) for (int i = 0; i < c.count; i++) deck.add(c);   // nocards: (BYZ07, night)
    for (Side sd : Side.values()) { tokens.put(sd, s.tokens.getOrDefault(sd, 0)); spentThisTurn.put(sd, 0); }
    for (Side sd : Side.values()) for (int i = 0; i < s.startBanners.getOrDefault(sd, 0); i++) { banners.merge(sd, 1, Integer::sum); bannerLog.get(sd).add(Msg.of("banner.start")); bannerTurns.get(sd).add(0); }   // VIK14
  }

  // ------------------------------------------------------------------ Inspired Action tokens

  public int tokens(Side s) { return tokens.get(s); }
  public Inspired.Sheet sheet(Side s) { return Inspired.sheet(scenario.sheet.get(s)); }
  public Inspired.Leadership inspiredLeadership() { return ila; }
  public boolean playedAsScout() { return asScout; }
  /** A unit of this side carries a relic: it may spend two tokens a turn (Expansion #1, Relic). */
  public boolean hasRelic(Side s) { for (Piece p : pieces) if (!p.gone && p.relic && p.side == s && p.hex != null) return true; return false; }
  int tokenBudget(Side s) { return hasRelic(s) ? 2 : 1; }
  /** May this side spend an Inspired Action token now? */
  /** canSpend ignores the turn's allowance while set (waived): what would be offered with a token still to spend. */
  boolean waiveBudget;
  /** The side holds a token it may otherwise spend, but the turn's allowance is used. */
  public boolean budgetSpent(Side s) { return tokens.get(s) > 0 && spentThisTurn.get(s) >= tokenBudget(s) && (solo == null || solo.tokenAllowed(this, s)); }
  /** Would test pass with the turn's allowance not yet used? Only when the allowance is all that stops a spend. */
  public boolean waived(Side s, java.util.function.BooleanSupplier test) {
    if (!budgetSpent(s) || waiveBudget) return false;
    waiveBudget = true;
    try { return test.getAsBoolean(); } finally { waiveBudget = false; }
  }
  public boolean canSpend(Side s) { return tokens.get(s) > 0 && (waiveBudget || spentThisTurn.get(s) < tokenBudget(s)) && (solo == null || solo.tokenAllowed(this, s)); }   // CDG solo (Medieval): the inactive side only after a !!
  /** Battle Bonus ("BB") or Shower Shooting ("SHOWER") can add dice to a battle now (for the unit given, if any): Combat.bonusApplies. */
  public boolean bonusApplies(Side s, String bonus, Integer only) { return Combat.bonusApplies(this, s, bonus, only); }
  public boolean canBattlefield(Side s, Inspired.Battlefield b) { return canSpend(s) && sheet(s).has(b) && Inspired.BATTLEFIELD_DONE.contains(b) && !(b == Inspired.Battlefield.LIGHT_CAVALRY_SWARM && scenario.option("NO_SWARM", s)); }   // JB06: no swarm
  void spend(Side s, Object what) {
    need(canSpend(s), "err.noToken");
    tokens.put(s, tokens.get(s) - 1); spentThisTurn.merge(s, 1, Integer::sum);
    log("log.spendsToken", s, what, tokens.get(s));
    if (solo != null) solo.tokenSpent(this, s);
  }
  void gainToken(Side s, String why) { tokens.merge(s, 1, Integer::sum); log("log.gainsToken", s, Msg.k(why), tokens.get(s)); }

  /** Deals the opening hands. Recorded as the first history entry. */
  public void start() { start(Collections.emptySet()); }
  public void start(Set<String> opts) { apply(startAction(opts)); }
  public static Action startAction(Set<String> opts) {
    Set<String> o = new TreeSet<>(opts); o.add(SEEDED);
    o.add("FS_PAUSE");   // games from 0.0.6: the First Strike pause keeps hands hidden
    o.add(Combat.FEWEST_IGNORE);   // games from 0.0.98: the fewest free flags that save blocks (Mark's ruling; was AUTO_IGNORE from 0.0.69)
    o.add(END_DRAW);     // games from 0.0.74: End turn before the draw
    o.add("FS_SEEN");    // games from 0.0.149: the First Strike pause counts only the copies the defender can see (core standards, v0.202.3)
    o.add("BB_ASK");     // games from 0.0.155: every Battle Back is asked, with a Decline (Mark, 31 Dec 2026; rule book "may Battle Back")
    o.add(Combat.DARKEN_PAIRS);   // games from 0.0.174: Darken the Sky's two shots one unit at a time (Mark, issue 231)
    o.add("COMBAT_ENDS");   // games from 0.0.156: a combat phase with nothing left ends without a Finish combat press (Mark, 31 Dec 2026; core combat.endsItself)
    o.add("AMB_PAUSE");  // games from 0.0.150: the Ambush pause whenever an Ambush could be held, not only when it is (core standards, v0.203.0)
    o.add(CatchUp.OPTION);   // games from 0.0.167: Catch-up in More… (provisional picks, CatchUp)
    o.add(CARD_OR);      // games from 0.0.140: a card's printed "Or order one unit of your choice" may be taken at any time (Mark, 30 Dec 2026)
    o.add(ROYAL_ALONE);  // games from 0.0.119: no other leader in King Henry VI's hex (Mark, 30 Dec 2026)
    o.add(LR1);          // games from 0.0.30: a leader evades by the way he is least likely to be lost (Mark, 7 Dec 2026)
    List<String> a = new ArrayList<>(); a.add("START"); a.addAll(o);
    return new Action(Action.Type.CONCEDE, a.toArray(new String[0]));
  }
  public boolean option(String o) { return options.contains(o) || scenario.option(o); }
  /** Touch move (core PlayFlow.undoAllowed, v0.143.0; standard "Touch move", as CCN): a game option chosen at the start;
   *  nothing can be taken back, a Command card's play included. */
  public static final String TOUCH_MOVE = "TOUCH_MOVE";
  /** A competitive game (as CCN UE): settings fixed at the start and logged, every roll and draw made by the online dice. */
  public static final String COMPETITIVE = "COMPETITIVE";
  public boolean competitive() { return options.contains(COMPETITIVE); }
  /** Confirmed rolls (as CCN UE): before each roll the side about to roll presses Ready, and the other side sees each
   *  roll coming (the defender stands, or confirms a fire, a First Strike or a Battle Back) before the dice fall. */
  public static final String CONFIRM_ROLLS = "CONFIRM_ROLLS";
  public boolean confirmRolls() { return options.contains(CONFIRM_ROLLS); }
  public boolean touchMove() { return !ccue.engine.PlayFlow.undoAllowed(options.contains(TOUCH_MOVE)); }
  public Set<String> options() { return Collections.unmodifiableSet(options); }
  public String diceGame() { for (String o : options) if (o.startsWith("DICE:")) return o.substring(5); return null; }
  /** Dice service numbers only go up; numbers taken by actions later undone stay used (the redo shows as a re-roll). */
  public int nextServiceSeq() { return lastServiceN() + 1; }
  public int lastServiceN() { int n = 0; for (Action a : history) n = Math.max(n, a.serviceN()); return n; }
  transient boolean serviceReroll;

  /** This game, rolling from now on with fresh randomness (SecureRandom), never a replay's fixed new Random(0): for a game
   *  rebuilt from its record to be played on (a save opened, Back, Reset, a state received) and for trial copies. Without
   *  it every roll made here after a rebuild came from the same fixed sequence (Medieval up to 0.0.172). */
  public Game liveDice() { rng = new SecureRandom(); return this; }
  public static Game replay(Scenario s, List<String> encoded) {
    java.util.function.IntFunction<String[]> pub = HiddenHands.publishedIn(encoded);   // hidden hands, published: every card shown
    if (pub == null) return replay(s, encoded, null);
    HiddenHands v = new HiddenHands("", "", true); v.opener = pub; v.omniscient = true;
    return replay(s, encoded, v);
  }
  static Game replay(Scenario s, List<String> encoded, HiddenHands view) {
    Game g = new Game(s, new Random(0)); g.hhBefore = view;
    for (String e : encoded) g.applyRecorded(Action.decode(e));
    return g;
  }
  // ------------------------------------------------------------------ hidden hands (HiddenHands; as CCN, CCA and Neptune UE)
  /** Hidden hands (option HiddenHands.OPTION with service dice), or null. */
  HiddenHands hh;
  /** The hidden-hands view a replay into this game starts with (restore, replayHidden). */
  transient HiddenHands hhBefore;
  /** Hidden hands are in use: cards nobody has shown are held as stand-ins (HiddenHands). */
  public boolean hiddenHands() { return hh != null; }
  /** Hidden hands: this computer's own cards (k to {card, salt}, or null) and its side, so its own hand shows the cards
   *  they are; omniscient once the game's cards are published. */
  public void hiddenView(java.util.function.IntFunction<String[]> opener, Side viewer, boolean omniscient) {
    HiddenHands v = new HiddenHands("", "", true); v.opener = opener; v.viewer = viewer; v.omniscient = omniscient; hhBefore = v;
    if (hh != null) hh.keep(v);
  }
  public List<ccue.engine.Hands.Slot> hiddenHeld(Side s) { return hh == null ? Collections.emptyList() : hh.held(s); }
  public ccue.engine.Hands.Slot hiddenSlot(int k) { return hh == null ? null : hh.slots.get(k); }
  public Side hiddenOwner(int k) { return hh == null ? null : hh.owner.get(k); }
  /** Hidden hands: whether the deals are signed with their place in the game (every CCM game with hidden hands), and that place. */
  public boolean hiddenProof() { return hh != null && hh.proof; }
  public String hiddenPlace() { return hh == null ? ccue.engine.Hands.OPENING : hh.place; }
  /** Whether the game has shown card k (played, discarded), or published every card. */
  public boolean hiddenWasShown(int k) { return hh != null && (hh.published || hh.shown.containsKey(k)); }
  public int hiddenLastDeal() { return hh == null ? 0 : hh.lastDeal; }
  /** Hidden hands: the deals asked for so far that this game never used (a turn taken back, or a card asked for early). */
  public int hiddenUnused() { return hh == null ? 0 : hh.unused(); }
  public int hiddenK(Card standIn) { return hh == null ? -1 : hh.kOf(standIn); }
  public Map<Integer, String[]> hiddenShown() { return hh == null ? Collections.emptyMap() : hh.shownCards(); }
  public String hiddenGame() { return hh == null ? null : hh.gameId; }
  public String hiddenModule() { return hh == null ? null : hh.module; }
  public static String hiddenSeat(Side s) { return HiddenHands.seat(s); }
  /** Hidden hands: the card a stand-in is, as this computer knows it (its own cards), else the card as given. */
  public Card seen(Card c) { return hh == null ? c : hh.seen(c); }
  /** Whether side s may hold card c as every computer sees it: in hand, or (hidden hands) among its hidden cards while
   *  not every copy has been seen. The rules ask on this, never on a hidden card itself. */
  boolean mayHold(Side s, Card c) {
    if (solo != null) return solo.mayPlayOutOfTurn(this, s, c);   // CDG: face up on the display only
    List<Card> h = hands.get(s);
    if (h.contains(c)) return true;
    if (hh == null) return false;
    boolean hidden = false; for (Card x : h) if (x.isHidden()) { hidden = true; break; }
    if (!hidden) return false;
    int seen = Collections.frequency(discard, c) + (played == c ? 1 : 0);
    for (Side sd : Side.values()) seen += Collections.frequency(hands.get(sd), c);
    return seen < c.count;
  }
  /** Hidden hands: a stand-in is turned into the card it is wherever it lies (every computer, as the action reveals it). */
  void swapCard(Card ph, Card c) {
    for (Side sd : Side.values()) Collections.replaceAll(hands.get(sd), ph, c);
    if (decision != null) Collections.replaceAll(decision.cards, ph, c);
  }
  /** Replays a history with hidden hands seen by this computer (opener: its own cards, or every card once published). */
  public static Game replayHidden(Scenario s, List<String> encoded, java.util.function.IntFunction<String[]> opener, Side viewer, boolean omniscient) {
    HiddenHands v = new HiddenHands("", "", true); v.opener = opener; v.viewer = viewer; v.omniscient = omniscient;
    return replay(s, encoded, v);
  }
  /** Hidden hands: the game's cards have been published into it (the game is over). */
  public boolean hiddenPublished() { return hh != null && hh.published; }
  /** The first step (the opening deal) encoded: names this game for once-per-game counts (core PromptAttention). */
  public String firstStepCode() { return history.isEmpty() ? "" : history.get(0).encode(); }
  public List<String> encodedHistory() { List<String> l = new ArrayList<>(); for (Action a : history) l.add(a.encode()); return l; }
  public void setLogListener(Consumer<String> l) { logListener = l; }

  // ------------------------------------------------------------------ public queries

  /** The history step that wrote log line i, or -1 (from CCN/CCA UE). */
  public int logStep(int i) { return i < logStep.size() ? logStep.get(i) : -1; }
  /** The side whose action a history step was, or null. */
  public int stepTurn(int step) { return step >= 0 && step < stepTurn.size() ? stepTurn.get(step) : -1; }
  public Phase stepPhase(int step) { return step >= 0 && step < stepPhase.size() ? stepPhase.get(step) : null; }
  /** Did step i roll dice or draw cards? */
  /** A history step's index as the Dice record shows it ("t4.57": turn 4, step 57; core standards "Dice record"), or null. */
  public String stepIndex(int step) { return step < 0 || step >= stepTurn.size() ? null : "t" + stepTurn.get(step) + "." + step; }
  /** The online dice's roll number of a history step, or 0 (not rolled there). */
  public int serviceNAt(int step) { if (step < 0 || step >= history.size()) return 0; Action a = history.get(step); return a.prov == 'S' ? a.serviceN() : 0; }
  /** How a history step's dice or draw were made: ' ' none, 'S' secured (online dice or both players), 'L' on one computer. */
  public char randomAt(int step) { if (!stepRevealed(step)) return ' '; return history.get(step).secured() ? 'S' : 'L'; }
  /** A step Back and Reset never take back: dice rolled, cards drawn, or hidden cards dealt or shown; a card play that
   *  only shows the played card is taken back, the card hidden again (core v0.237.0). */
  public boolean stepRevealed(int i) { if (i < 0 || i >= history.size()) return false; Action a = history.get(i); return !a.rolls.isEmpty() || a.seed != null || a.hiddenParts() && !a.onlyPlayedCardShown(); }
  public Side stepActor(int step) { return step >= 0 && step < stepActor.size() ? stepActor.get(step) : null; }
  Side actorOf(Action a) {
    if (a.type == Action.Type.OVERRIDE && !a.args.isEmpty()) { try { return Side.valueOf(a.args.get(0)); } catch (RuntimeException e) { } }
    return decision != null ? decision.side : null;
  }
  public Decision decision() {
    if (hh != null && decision != null && hh.viewer != null && hh.viewer == decision.side) {
      if (decision.kind == Kind.RESPOND) {   // hidden hands: a First Strike only with the card in the seen hand
        List<Card> mine = hh.seen(hands.get(decision.side));
        if (!mine.contains(Card.FIRST_STRIKE)) { Decision d = decision.copyWithCards(decision.cards); d.options.removeIf(o -> o.startsWith("FIRST_STRIKE")); return d; }
      }
      if (decision.kind == Kind.AMBUSH && !hh.seen(hands.get(decision.side)).contains(Card.AMBUSH)) {   // an Ambush only with the card: decline only
        Decision d = decision.copyWithCards(decision.cards); d.pieces.clear(); return d;
      }
    }
    if (hh == null && decision != null && decision.kind == Kind.AMBUSH && options.contains("AMB_PAUSE") && solo == null && !hands.get(decision.side).contains(Card.AMBUSH)) {
      Decision d = decision.copyWithCards(decision.cards); d.pieces.clear(); return d;   // open hands: asked, but only "No ambush" without the card
    }
    if (hh == null || decision == null || hh.seen(decision.cards) == decision.cards) return decision;
    Decision d = decision.copyWithCards(hh.seen(decision.cards));   // hidden hands: this computer's own cards as they are
    if (d.kind == Kind.PLAY_CARD && d.side != null) {   // First Strike is offered only when the seen hand has nothing else
      boolean other = false; for (Card c : d.cards) if (!c.isHidden() && c != Card.FIRST_STRIKE) other = true;
      if (other) d.cards.removeIf(c -> c == Card.FIRST_STRIKE);
    }
    return d;
  }
  /** Hexes of the battle(s) under way (attacker, target, defender, ambusher, vacated hex), for keeping the combat window clear. */
  public Set<Hex> battleHexes() { return Combat.battleHexes(this); }
  /** Battle markers by hex: attacker, target, evade, retreat (display only). */
  public Map<Hex, String> battleMarks() { return Combat.battleMarks(this); }
  public Side active() { return active != null ? active : scenario.first; }
  public int turn() { return turn; }
  public Phase phase() { return phase; }
  public Side winner() { return winner; }
  public boolean isDraw() { return draw; }
  public Card played() { return played; }
  /** The card in play has gone onto the discard pile (it stays shown until the next card is played); the card manifest counts it once. */
  public boolean playedOut() { return playedOut; }
  boolean playedOut;
  public Card effectiveCard() { return effective; }
  public int command(Side s) { return solo != null ? solo.level.get(s) : hands.get(s).size(); }
  /** The side's Command, as the army bar's card icon shows it (Mark, issue 231): the cards in hand with the card in play
   *  counted until the turn's draw (the card's "including this card"), and any First Strike or Ambush played out of turn
   *  until its replacement is drawn. Solo: the system's level. */
  public int commandSize(Side s) {
    if (solo != null) return solo.level.get(s);
    int n = hands.get(s).size();
    if (s == active && played != null && phase != Phase.CARD && phase != Phase.OVER && !playedOut) n++;
    for (Side f : firstStrikeDraws) if (f == s) n++;
    return n;
  }
  /** The unit part-way through its Darken the Sky pair (its second shot comes next), or null. */
  public Piece darkenPending() { return phase == Phase.COMBAT ? Combat.darkenPending(this) : null; }
  /** A reaction pause no card could answer (Combat.noReactionCard): the screen answers it at once. */
  public boolean noReactionCard(Decision d) { return Combat.noReactionCard(this, d); }
  public List<Card> hand(Side s) { return Collections.unmodifiableList(hh == null ? hands.get(s) : hh.seen(hands.get(s))); }   // (hidden hands: this computer's own cards as they are)
  public int deckSize() { return deck.size(); }
  public int discardSize() { return discard.size(); }
  public List<Card> discardPile() { return Collections.unmodifiableList(discard); }
  public int banners(Side s) { return banners.get(s); }
  /** An ordered unit or Leader of the side to act with nothing left to do this turn, from the board and the units' own
   *  state only (core standard: its outline goes grey; as CCN's Game.isSpent): from the combat phase on, a unit that can
   *  no longer battle (fought, or no target) and is not asked to act; a Leader with the unit he is with, or alone. */
  public boolean isSpent(Piece p) {
    if (p == null || p.gone || !(p.ordered || p.detached) || p.side != active) return false;
    if (phase == Phase.END || phase == Phase.OVER) return true;
    if (phase != Phase.COMBAT && phase != Phase.MOVE2) return false;
    if (decision != null && decision.side == p.side && decision.pieces.contains(p.id)) return false;
    if (p.isLeader()) { Piece u = p.hex == null ? null : unitAt(p.hex); return u == null || u.side != p.side || !u.ordered || isSpent(u); }
    if (phase == Phase.MOVE2) return true;
    return !Combat.canBattle(this, p) || Combat.targets(this, p).isEmpty();
  }
  public List<Msg> bannerLog(Side s) { return Collections.unmodifiableList(bannerLog.get(s)); }
  /** The turn (as {@link #turnLabel}) each banner of {@link #bannerLog} was won. */
  public List<Integer> bannerTurns(Side s) { return Collections.unmodifiableList(bannerTurns.get(s)); }
  public int bannersNeeded() { return scenario.banners; }
  public List<String> log() { return Collections.unmodifiableList(log); }
  public List<Msg> logMsgs() { return Collections.unmodifiableList(logMsgs); }
  public int overrideCount() { return overrides; }
  public String sideName(Side s) { return scenario.sideName.get(s); }
  public List<Piece> pieces() { return Collections.unmodifiableList(pieces); }
  public Piece piece(int id) { for (Piece p : pieces) if (p.id == id) return p; throw new IllegalArgumentException("No piece " + id); }
  public int historySize() { return history.size(); }
  /** No Command card played yet in this battle (Save scenario is offered until then; core standards, as CCA UE). */
  public boolean beforeFirstCard() {
    if (phase() == Phase.OVER) return false;
    for (Action a : history) if (a.type == Action.Type.PLAY_CARD) return false;
    return true;
  }
  public List<Face> cardDice() { return Collections.unmodifiableList(cardDice); }
  /** I Am Spartacus and Rally: the symbols rolled and not yet used (light, medium, heavy, leader), or null. */
  public int[] symbolsLeft() { return symbolsLeft == null ? null : symbolsLeft.clone(); }
  /** Card activation (core standard, Mark 1 Dec 2026): the index in the history of this turn's Command card play while
   *  that play can still be taken back (orders under way or no unit moved yet, nothing rolled or drawn since), else -1. */
  public int cancellablePlay() { if (touchMove()) return -1;   // touch move: a card played stays played
    if (phase != Phase.ORDER && phase != Phase.MOVE || played == null) return -1;   // orders, or before the first move
    for (int i = history.size() - 1; i >= 0; i--) {
      Action a = history.get(i);
      if (!a.rolls.isEmpty() || a.seed != null) return -1;
      if (a.type == Action.Type.PLAY_CARD) return i;
      if (a.type == Action.Type.OVERRIDE || a.type == Action.Type.MOVE) return -1;
    }
    return -1;
  }
  /** The hexes of the last retreat made (for the board's point-and-click retreat and forced-retreat notice). */
  public List<Hex> lastRetreatPath() { return Collections.unmodifiableList(lastRetreatPath); }
  public boolean lastStepRevealed() { return stepRevealed(history.size() - 1); }   // (hidden hands: a deal or a shown card counts too, a card play that only shows its card not; core v0.237.0)

  public Piece unitAt(Hex h) { if (h == null) return null; for (Piece p : pieces) if (!p.gone && !p.isLeader() && p.kind != Types.Kind.WAGON && h.equals(p.hex)) return p; return null; }
  /** 2C05: the baggage wagon in this hex (it may share the hex with a unit), or null. */
  public Piece wagonAt(Hex h) { if (h == null) return null; for (Piece p : pieces) if (!p.gone && p.kind == Types.Kind.WAGON && h.equals(p.hex)) return p; return null; }
  public Piece leaderAt(Hex h) { if (h == null) return null; for (Piece p : pieces) if (!p.gone && p.isLeader() && !p.royal && h.equals(p.hex)) return p; return null; }
  /** Wars of the Roses: the royal (King Henry VI) in this hex, or null. He is never ordered, attacked or removed, and
   *  either side's units may stand in his hex; he blocks sight and bolsters his own side's unit there like a leader. */
  /** Wars of the Roses, games from 0.0.119: King Henry VI is "otherwise treated as a normal leader", so no other leader
   *  may share his hex, Lancastrian or Yorkist (Mark, 30 Dec 2026: "sauce for the goose"): not by moving, joining,
   *  evading, retreating or entering, nor with a unit he is attached to. A unit without a leader may enter. */
  public static final String ROYAL_ALONE = "ROYAL_ALONE";
  /** Games from 0.0.140 (Mark, 30 Dec 2026: each card follows its own printed wording): a card that prints a plain
   *  "Or order one unit of your choice" (the four Leadership cards, Fire and Close) offers it at any time; cards that print
   *  "If you do not have any ..." offer it only when the side has none on the board; cards that print neither offer none. */
  public static final String CARD_OR = "CARD_OR";
  public boolean royalBars(Piece p, Hex h) {
    if (h == null || h.equals(p.hex) || !option(ROYAL_ALONE)) return false;
    Piece k = royalAt(h);
    return k != null && k != p && (p.isLeader() || attachedLeader(p) != null);
  }
  public Piece royalAt(Hex h) { if (h == null) return null; for (Piece p : pieces) if (!p.gone && p.royal && h.equals(p.hex)) return p; return null; }
  public boolean occupied(Hex h) { return unitAt(h) != null || leaderAt(h) != null; }
  public Piece attachedLeader(Piece unit) { return unit.hex == null || unit.isLeader() ? null : leaderAt(unit.hex); }
  public boolean isLoneLeader(Piece p) { return p.isLeader() && !p.royal && !p.gone && unitAt(p.hex) == null; }
  /** A side's pieces on the battlefield. */
  List<Piece> own(Side s) { List<Piece> l = new ArrayList<>(); for (Piece p : pieces) if (!p.gone && !p.royal && p.hex != null && p.side == s) l.add(p); return l; }
  List<Piece> units(Side s) { List<Piece> l = new ArrayList<>(); for (Piece p : pieces) if (!p.gone && p.hex != null && p.side == s && !p.isLeader() && p.kind != Types.Kind.WAGON) l.add(p); return l; }
  /** Pieces waiting off the battlefield to enter (e.g. an ambush force). */
  public List<Piece> reserves(Side s) { List<Piece> l = new ArrayList<>(); for (Piece p : pieces) if (!p.gone && !p.royal && p.hex == null && p.side == s) l.add(p); return l; }
  /** An enemy unit (not a lone leader) next to this hex. */
  boolean adjacentEnemyUnit(Hex h, Side s) { for (Hex n : board.neighbours(h)) { Piece u = unitAt(n); if (u != null && u.side != s && !Walaja.waiting(this, u)) return true; } return false; }
  /** Any enemy piece (unit or lone leader) next to this hex. */
  boolean adjacentEnemy(Hex h, Side s) { for (Hex n : board.neighbours(h)) { Piece u = unitAt(n), l = leaderAt(n); if ((u != null && u.side != s && !Walaja.waiting(this, u)) || (u == null && l != null && l.side != s && !Walaja.waiting(this, l))) return true; } return false; }

  /** Where an ordered piece may move now (destination -> hexes moved). */
  /** Movement signs for moving n hexes to {@code to}: {stop, no battle} (core MoveSigns). */
  public boolean[] moveSigns(Piece p, Hex to, int n) { return Moves.signs(this, p, to, n); }
  public Map<Hex, Integer> destinations(Piece p) { return Moves.canMove(this, p) ? Moves.destinations(this, p) : Collections.emptyMap(); }
  /** Recall (Crusader Battlefield Action): may the unit be recalled now, and where to. */
  /** Wars of the Roses: may this cavalry unit dismount now (instead of battling). */
  public boolean canDismount(Piece p) { return Wotr.canDismount(this, p); }
  /** Wars of the Roses: a cavalry unit that may dismount when ordered (for the unit aid). */
  public boolean behindStakes(Piece p) { return p.hex != null && Combat.stakes(this, p); }
  /** Fire range on this battlefield (Barnet's fog shortens it). */
  public int fireRange(Piece p) { return Combat.range(this, p); }
  /** JB01: the side's army has left the marching formation. */
  public boolean marchReleased(Side s) { return scored.contains("released:" + s); }
  public boolean canDismountKind(Piece p) { return (scenario.option("WOTR") && p.kind != null && Wotr.footOf(p.kind) != null) || Jaffa.footOf(this, p) != null || (p.mountedKind != null && p.kind != Types.Kind.K); }
  public boolean canRecall(Piece p) { return phase == Phase.MOVE && (canBattlefield(active, Inspired.Battlefield.RECALL) || recallLeft > 0) && Moves.canRecall(this, p); }
  public Map<Hex, Integer> recallDestinations(Piece p) { return Moves.recallDestinations(this, p); }
  /** Move a Leader (end of turn): where the leader may go. */
  public Map<Hex, Integer> leaderMoves(Piece l) { return Moves.leaderDestinations(this, l, 5); }
  /** Rally on Leader: the leaders with under-strength units by them. */
  public List<Piece> rallyLeaders() { return Battlefield.rallyLeaders(this); }
  /** The order on this piece may still be taken back (UNORDER), re-opening the orders if need be. */
  public boolean canUnorder(Piece p) { return Orders.canUnorder(this, p); }
  /** The unit may leave the battlefield now for banners (MOVE|id|OFF). */
  /** The hexes blocking the line of sight between two hexes, or null when it is clear (the line of sight thread). */
  public java.util.Set<Hex> losBlockers(Hex from, Hex to) { return Combat.losBlockers(this, from, to); }
  public boolean canExit(Piece p) { return Moves.canExit(this, p); }
  /** What an ordered unit may battle now. */
  /** Why the rules refuse this unit a move there ("rule.far:2"), or null (core RulesNote). */
  public String whyNot(Piece p, Hex h) { return phase == Phase.MOVE || phase == Phase.MOVE2 ? Moves.whyNot(this, p, h) : null; }
  /** Why the rules refuse this unit a battle against that hex ("rule.range:3"), or null (core RulesNote). */
  public String whyNoBattle(Piece p) { return phase == Phase.COMBAT || phase == Phase.FIRE ? Combat.whyNoBattle(this, p) : null; }
  public boolean noDiceAnywhere(Piece p) { return (phase == Phase.COMBAT || phase == Phase.FIRE) && Combat.noDiceAnywhere(this, p); }
  public String whyNoAttack(Piece p, Hex h) { return phase == Phase.COMBAT || phase == Phase.FIRE ? Combat.whyNoAttack(this, p, h) : null; }
  public List<Hex> targets(Piece p) { return phase == Phase.COMBAT || phase == Phase.FIRE ? Combat.targets(this, p) : Collections.emptyList(); }
  /** Battle dice the unit would roll against this target now (before any Evade or First Strike), for the UI. */
  public int previewDice(Piece a, Hex t) {
    Piece d = Combat.enemyAt(this, t, a.side); if (d == null) return 0;
    Combat.Strike s = new Combat.Strike(new Combat.Seq(), a, d, Board.distance(a.hex, t) > 1 ? Combat.Strike.Type.RANGED : Combat.Strike.Type.CLOSE);
    return Math.max(0, s.dice(this, a, d));
  }
  /** The die faces that would hit this target now (Click to Roll's preview). */
  public List<Types.Face> previewHits(Piece a, Hex t) {
    Piece d = Combat.enemyAt(this, t, a.side); if (d == null) return new ArrayList<>();
    return new Combat.Strike(new Combat.Seq(), a, d, Board.distance(a.hex, t) > 1 ? Combat.Strike.Type.RANGED : Combat.Strike.Type.CLOSE).hitFaces(this);
  }

  // ------------------------------------------------------------------ action entry

  /** Apply a fresh local action (randomness is generated and recorded). Throws IllegalArgumentException if illegal. */
  public void apply(Action a) {
    if (!a.rolls.isEmpty()) throw new IllegalArgumentException("Fresh actions carry no randomness");
    applyRecorded(a);
  }

  /** Apply an action that may carry recorded randomness (from the network, a log or a save). */
  public void applyRecorded(Action a) {
    List<String> before = encodedHistory();
    try {
      current = a; a.resetDraws();
      if (a.prov == 'P') {
        String[] f = a.proof == null ? new String[0] : a.proof.split(":");
        if (f.length != 3 || !Fair.seed(f[0], f[1], a.core()).equals(a.seed)) throw new IllegalArgumentException("Secure roll does not check out");
        String head = chainHeads.getOrDefault(f[2], f[2]);
        if (Fair.stepsTo(f[1], head, Fair.CHAIN) < 0) throw new IllegalArgumentException("Secure roll does not check out");
        chainHeads.put(f[2], f[1]);
      }
      serviceReroll = false;
      if (a.prov == 'S') {   // from the dice service (core Fair Play): proof "n:signature" over this game's id, n, the action's own fingerprint and the seed
        String gid = diceGame();
        if (gid == null && a.type == Action.Type.CONCEDE && "START".equals(a.arg(0))) for (String o : a.args) if (o.startsWith("DICE:")) gid = o.substring(5);
        int n = a.serviceN(), last = lastServiceN();
        String sig = a.proof == null || a.proof.indexOf(':') < 0 ? "" : a.proof.substring(a.proof.indexOf(':') + 1);
        boolean ok = gid != null && n > last && (last > 0 || n == 1) && Fair.serviceSigned(Fair.serviceMessage(gid, n, Fair.actionHash(a.core()), a.seed), sig);
        if (!ok) throw new IllegalArgumentException("Dice service roll does not check out");
        serviceReroll = n > last + 1;
      }
      Side actor = actorOf(a); int atTurn = turn; Phase atPhase = phase;
      if (hh != null) hh.begin(this, a);   // hidden hands: the service's deals checked, revealed cards turned up
      dispatch(a);
      pump();
      if (phase != Phase.OVER && liveHoldsUsed()) { liveHolds(); if (phase == Phase.OVER) pump(); }   // MM01, MS07
      if (phase != Phase.OVER && (scenario.option("WAGON_CAMP", Side.TOP) || scenario.option("WAGON_CAMP", Side.BOTTOM))) { Arsuf.afterAction(this); if (phase == Phase.OVER) pump(); }   // JB01: the camp taken
      if (hh != null) { hh.end(this); if (hh.unusedNow > 0) log("log.handsUnused", hh.unusedNow); hh.moved(a); }   // hidden hands: every deal used, every card that left its owner's hand shown
      history.add(a); stepActor.add(actor); stepTurn.add(atTurn); stepPhase.add(atPhase);
    } catch (RuntimeException ex) {
      restore(before);
      throw ex instanceof IllegalArgumentException ? ex : new IllegalArgumentException(ex.toString(), ex);
    } finally { current = null; }
  }

  /** Put the game back as it was (after a rejected action): replay, then take every field of the replayed game. */
  private void restore(List<String> enc) {
    HiddenHands oldHh = hh != null ? hh : hhBefore;
    Game g = replay(scenario, enc, oldHh);
    try {
      for (Field f : Game.class.getDeclaredFields()) {
        int m = f.getModifiers();
        if (Modifier.isStatic(m)) continue;
        String n = f.getName();
        if (n.equals("scenario") || n.equals("board") || n.equals("rng") || n.equals("current") || n.equals("logListener") || n.startsWith("steer")) continue;
        if (n.equals("this$0")) continue;
        Object v = f.get(g);
        if (!Modifier.isFinal(m)) { f.set(this, v); continue; }
        Object mine = f.get(this);
        if (mine instanceof Collection) { ((Collection<Object>) mine).clear(); ((Collection<Object>) mine).addAll((Collection<?>) v); }
        else if (mine instanceof Map) { ((Map<Object, Object>) mine).clear(); ((Map<Object, Object>) mine).putAll((Map<?, ?>) v); }
      }
    } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    board.copyFrom(g.board);   // gates stormed open change the terrain
    // the end of turn is the one procedure bound to its game: the replayed game's own is rebuilt for this one (an action
    // refused part-way through the end of a turn, as a draw refused for its deal is, would otherwise go on in the replay)
    List<Proc> ps = new ArrayList<>(procs); procs.clear();
    for (int i = ps.size() - 1; i >= 0; i--) { Proc p = ps.get(i); if (p instanceof EndTurn) { EndTurn o = (EndTurn) p, n = new EndTurn(); n.stage = o.stage; n.a = o.a; n.b = o.b; n.endWorkDone = o.endWorkDone; p = n; } procs.push(p); }
    if (hh != null) hh.keep(oldHh);   // hidden hands: this computer's key and side stay
  }

  /** Steering for a game rebuilt from a classic module's log (ccmue.legacy.ClassicReplay, from CCA's V4Replay; null in
   *  play): the card the next draw should take and the face the next die should show, as that log has them. A steered
   *  draw is recorded as the action's roll, so the game replays without the steering (and without any seed). */
  public transient java.util.function.Supplier<Card> steerCard;
  public transient java.util.function.Supplier<Face> steerDie;
  /** An import: the roll stops short here (the log's players rolled fewer dice than the rules give). */
  public transient java.util.function.BooleanSupplier steerNone;
  /** The dice an imported log's players left unrolled, so far, and the rules' count of the last such roll. */
  public transient int shortDice, shortOf;
  /** While steering, every draw is recorded (the wish or, without one, the game's own generator). */
  public transient boolean steering;
  /** The dice the rules give a attacking d (ranged when not adjacent): an import's check of the log's rolls. */
  public int diceByRules(Piece a, Piece d) { return Combat.diceByRules(this, a, d); }
  /** Hexes a unit retreats for each flag. */
  public int retreatHexes(Piece u) { return u.retreat(); }
  /** A copy of the game as it stands (null while a step is applied). */
  public Game copy() { return GameCopy.of(this); }
  /** A copy, else a replay of the record. */
  public Game copyOrReplay() { Game c = copy(); return c != null ? c : replay(scenario, encodedHistory()); }
  /** A copy to try actions on, as this computer sees the game (hidden hands: its own cards known), else a replay so. */
  public Game trial() {
    Game c = copy(); if (c != null) return c;
    return (hh == null ? replay(scenario, encodedHistory()) : replayHidden(scenario, encodedHistory(), hh.opener, hh.viewer, hh.omniscient)).liveDice();
  }
  int rand(int n) { return rand(n, null, false); }
  int rand(int n, java.util.function.IntSupplier wish) { return rand(n, wish, false); }
  /** none: the value n may stand for "no die" (an imported log whose players rolled fewer dice than the rules give). */
  int rand(int n, java.util.function.IntSupplier wish, boolean none) {
    if (steering && current != null && current.rollCursor >= current.rolls.size()) {
      if (none && steerNone != null && steerNone.getAsBoolean()) { current.rolls.add(n); current.rollCursor++; return n; }
      int w = wish == null ? -1 : wish.getAsInt();
      int v = w >= 0 && w < n ? w : current.seed != null ? current.next(n) : rng.nextInt(n);
      current.rolls.add(v); current.rollCursor++;
      return v;
    }
    int v;
    if (current != null && current.rollCursor < current.rolls.size()) {
      v = current.rolls.get(current.rollCursor++);
      if (none && v == n) return v;
      if (v < 0 || v >= n) throw new IllegalArgumentException("Recorded random value out of range");
    } else if (current != null && (current.seed != null || options.contains(SEEDED))) {
      if (current.seed == null) { byte[] b = new byte[32]; for (int i = 0; i < 32; i++) b[i] = (byte) rng.nextInt(256); current.withSeed('L', Fair.hex(b), null); }
      current.drew = true;
      v = current.next(n);
    } else {
      v = rng.nextInt(n);
      if (current != null) { current.rolls.add(v); current.rollCursor++; }
    }
    return v;
  }
  Face rollDie() { return Face.DIE[rand(6, () -> { Face f = steerDie == null ? null : steerDie.get(); return f == null ? -1 : f.ordinal(); })]; }
  /** A roll of n dice; an imported log's short roll has fewer (rand's none). */
  List<Face> rollDice(int n) {
    List<Face> l = new ArrayList<>();
    for (int i = 0; i < n; i++) { int v = rand(6, () -> { Face f = steerDie == null ? null : steerDie.get(); return f == null ? -1 : f.ordinal(); }, true); if (v < 6) l.add(Face.DIE[v]); else { shortDice++; shortOf = n; } }
    return l;
  }
  Roll showRoll(Side s, Msg title, List<Face> f, int target) { Roll r = new Roll(s, title, f, target); rolls.add(r); return r; }

  void log(String key, Object... args) { log(new Msg(key, args)); }
  void log(Msg m) {
    String s = Text.EN.render(this, m); logMsgs.add(m); log.add(s); logStep.add(current != null ? history.size() : -1);
    logMark.add(current != null && current.drew ? (current.secured() ? (current.prov == 'S' && serviceReroll ? 'R' : 'S') : 'U') : ' ');
    if (logListener != null) logListener.accept(s);
  }
  public char logMark(int i) { return i < logMark.size() ? logMark.get(i) : ' '; }
  public boolean secureGame() { for (Action a : history) if (a.secured()) return true; return false; }
  public String en(Msg m) { return Text.EN.render(this, m); }
  Decision dec(Kind k, Side s, String key, Object... args) { Msg m = new Msg(key, args); return new Decision(k, s, m, en(m)); }
  GameError err(String key, Object... args) { Msg m = new Msg(key, args); return new GameError(m, en(m)); }
  void need(boolean ok, String key, Object... args) { if (!ok) throw err(key, args); }

  // ------------------------------------------------------------------ dispatch

  private void dispatch(Action a) {
    if (a.type == Action.Type.CONCEDE && "START".equals(a.arg(0))) {
      for (int i = 1; i < a.args.size(); i++) options.add(a.args.get(i));
      doStart(); return;
    }
    if (a.type == Action.Type.OVERRIDE) { Overrides.apply(this, a); return; }
    if (a.type == Action.Type.NOTE) {   // table notes: hidden hands' published cards (either computer may record them, the game over)
      need(a.args.size() >= 3 && HiddenHands.PUBLISH.equals(a.arg(0)), "err.notLegalNow");
      Side.valueOf(a.arg(1));
      need(hh != null && phase == Phase.OVER, "err.notLegalNow");
      if (!hh.published) { hh.publish(this, a.arg(2)); log("log.handsPublished"); }
      return;
    }
    if (a.type == Action.Type.CONCEDE) {
      Side s = Side.valueOf(a.arg(0)); winner = s.other(); phase = Phase.OVER; endReason = "concession";
      log("log.concedes", s, winner); decision = dec(Kind.GAME_OVER, null, "prompt.gameOver"); procs.clear();
      return;
    }
    need(decision != null && phase != Phase.OVER, "err.gameOver");
    if (!procs.isEmpty()) { need(procs.peek().accept(this, a), "err.notLegalNow"); return; }
    switch (decision.kind) {
      case PLAY_CARD: need(a.type == Action.Type.PLAY_CARD, "err.playCard"); playCard(Card.valueOf(a.arg(0)), "SCOUT".equals(a.arg(1))); break;
      case SOLO_FLIP: solo.acceptFlip(this, a); break;
      case ORDER: Orders.accept(this, a); break;
      case MOVE:
        if (a.type == Action.Type.MOVES_DONE) { Moves.done(this); break; }
        if (a.type == Action.Type.UNORDER) { Orders.reopen(this, a); break; }
        need(a.type == Action.Type.MOVE, "err.moveOrFinish");
        if ("OFF".equals(a.arg(1))) { Moves.exit(this, piece(a.intArg(0))); if (phase != Phase.OVER) Moves.decision(this); break; }
        Moves.move(this, piece(a.intArg(0)), Board.parse(a.arg(1)), "RECALL".equals(a.arg(2)));
        break;
      case COMBAT:
        if (a.type == Action.Type.SPEND && "SWARM".equals(a.arg(0))) { Combat.swarm(this, a); break; }
        if (a.type == Action.Type.SPEND && "DISMOUNT".equals(a.arg(0))) { Piece dp = piece(a.intArg(1)); if (Jaffa.canDismount(this, dp)) Jaffa.dismount(this, dp); else Wotr.dismount(this, dp); Combat.decision(this); break; }
        if (a.type == Action.Type.SPEND && "MOUNT".equals(a.arg(0))) { Jaffa.mount(this, piece(a.intArg(1))); Combat.decision(this); break; }   // JB04
        if (a.type == Action.Type.SPEND && "WAGONCAMP".equals(a.arg(0))) { Arsuf.formCamp(this, piece(a.intArg(1))); if (phase != Phase.OVER) Combat.decision(this); break; }   // JB01
        if (a.type == Action.Type.COMBAT_DONE) { Combat.finish(this); break; }
        if (a.type == Action.Type.DECLINE && options.contains(Combat.DARKEN_PAIRS)) { Combat.forgoSecond(this); break; }   // Darken the Sky: the second shot given up
        if (a.type == Action.Type.UNORDER) { Orders.reopen(this, a); break; }
        need(a.type == Action.Type.ATTACK, "err.battleOrFinish");
        Combat.declare(this, piece(a.intArg(0)), Board.parse(a.arg(1)), a.args.subList(Math.min(2, a.args.size()), a.args.size()));
        break;
      default: throw new IllegalArgumentException("Unexpected action " + a);
    }
  }

  /** Run pending procedures until one needs input; then fall back to the phase decision. */
  void pump() {
    for (int guard = 0; guard < 1000; guard++) {
      while (!procs.isEmpty() && phase != Phase.OVER) {
        Proc p = procs.peek();
        Decision d = p.run(this);
        if (phase == Phase.OVER) break;
        if (procs.peek() != p) continue;          // a child procedure was pushed: run it first
        if (d != null) { decision = d; return; }
        procs.pop();
      }
      if (phase == Phase.OVER) { procs.clear(); decision = draw ? dec(Kind.GAME_OVER, null, "prompt.draw") : dec(Kind.GAME_OVER, null, "prompt.wins", winner); return; }
      if (!procs.isEmpty()) continue;
      phaseDecision();
      if (procs.isEmpty()) return;               // the phase decision may itself end the turn (a procedure to run)
    }
    throw new IllegalStateException("procedures did not settle");
  }

  // ------------------------------------------------------------------ turn sequence

  private void doStart() {
    need(turn == 0, "err.alreadyStarted");
    heldFromSetUp.addAll(heldView().keySet());
    solo = Solo.of(this);
    if (options.contains(HiddenHands.OPTION) && hh == null && solo == null) {   // hidden hands: the service deals from here on
      need(diceGame() != null && HiddenHands.supported(this), "err.notLegalNow");
      hh = new HiddenHands(Fair.SERVICE_MODULE, diceGame(), true); if (options.contains(HiddenHands.ROLLS)) hh.rolls = 0; hh.keep(hhBefore); hh.begin(this, current);
    }
    if (solo != null) solo.deal(this);
    else for (Side s : Side.values()) {   // startcard: those cards first (MK02: the Franks begin with Line Command), the rest drawn
      List<Card> first = scenario.startCards.getOrDefault(s, Collections.emptyList());
      for (Card c : first) if (deck.remove(c)) hands.get(s).add(c);
      int n = scenario.cards.get(s) - hands.get(s).size(); for (int i = 0; i < n; i++) hands.get(s).add(drawCard(s, n - i));
    }
    if (scenario.date.isEmpty()) log("log.scenarioName", Msg.k("@scen.name")); else log("log.scenario", Msg.k("@scen.name"), Msg.k("@scen.date"));
    for (int i = 0; i < scenario.specialRules.size(); i++) log("log.specialRule", Msg.k("@scen.rule." + (i + 1)));
    if (competitive()) log("log.optCompetitive");
    if (confirmRolls()) log("log.optConfirmRolls");
    if (touchMove()) log("log.touchMove");
    active = scenario.first; turn = 1;
    if (scenario.option("ROLL_FIRST")) {   // 009: both roll dice equal to their command; the most helmets moves first
      for (int round = 0; round < 50; round++) {
        int[] n = new int[2];
        for (Side s : Side.values()) {
          List<Face> f = rollDice(command(s));
          for (Face x : f) if (x == Face.LEADER) n[s.ordinal()]++;
          Roll fr = showRoll(s, Msg.of("roll.first", s), f, -1); fr.result = Msg.of("result.helmets", n[s.ordinal()]);
          log("log.rollFirst", s, Msg.dice(f));
        }
        if (n[0] != n[1]) { active = n[0] > n[1] ? Side.TOP : Side.BOTTOM; break; }
      }
      log("log.movesFirst", active);
    }
    // the objectives held at the start of a turn are held from the set-up on (core standard, Mark, 1 Dec 2026): scored
    // as the battle begins, before the first side's turn, so neither side waits for its own first turn
    setUpHolds = true;
    scoreHolds();
    setUpHolds = false;
    if (phase == Phase.OVER) { decision = draw ? dec(Kind.GAME_OVER, null, "prompt.draw") : dec(Kind.GAME_OVER, null, "prompt.wins", winner); return; }
    turnStart();
    for (Side s : Side.values()) if (scenario.option("CAMEL_CIRCLE", s)) push(new Byzantine.CamelCircle(this, s));   // PR01: before the first card
  }

  /** A card drawn into side s's hand; want: how many this draw is the first of (hidden hands: one deal for them all). */
  Card drawCard(Side s, int want) {
    if (deck.isEmpty()) reshuffleDiscards("log.deckExhausted");
    if (deck.isEmpty()) throw new IllegalStateException("No cards left");
    if (hh != null) {   // the service picks the card: the deck here only counts
      Card c = hh.draw(this, s, Math.min(want, deck.size()));
      deck.remove(deck.size() - 1);
      return c;
    }
    return deck.remove(rand(deck.size(), () -> { Card c = steerCard == null ? null : steerCard.get(); return c == null ? -1 : deck.indexOf(c); }));
  }
  Card drawCard(Side s) { return drawCard(s, 1); }
  /** The discards go back into the Command deck (hidden hands: back to the service's deck first). */
  void reshuffleDiscards(String logKey) { if (hh != null) hh.reshuffle(this); deck.addAll(discard); discard.clear(); if (logKey != null) log(logKey); if (solo != null && !reshuffling) { reshuffling = true; try { solo.reshuffle(this); } finally { reshuffling = false; } } }
  transient boolean reshuffling;

  /** Results recording (as CCA UE, "Orders used"): units ordered in the turns finished, and those of them that then
   *  moved or battled, by side (TOP 0, BOTTOM 1). A recording only: replays are unchanged. */
  public int[] ordersGiven = new int[2], ordersUsed = new int[2];
  /** The orders of the turn so far: {given, used} by side; ordersTally adds them to the record as the turn ends. */
  public int[][] ordersNow() {
    int[][] n = new int[2][2];
    for (Piece p : pieces) if (p.ordered && !p.isLeader() && p.side != null) { int i = p.side == Side.TOP ? 0 : 1; n[i][0]++; if (p.moved > 0 || p.battled || p.fires > 0) n[i][1]++; }
    return n;
  }
  /** Orders used so far, by side: {used, given}, the turn in progress included. */
  public int[][] ordersSoFar() { int[][] n = ordersNow(); return new int[][] { { ordersUsed[0] + n[0][1], ordersGiven[0] + n[0][0] }, { ordersUsed[1] + n[1][1], ordersGiven[1] + n[1][0] } }; }
  void ordersTally() { int[][] n = ordersNow(); for (int i = 0; i < 2; i++) { ordersGiven[i] += n[i][0]; ordersUsed[i] += n[i][1]; } }

  void turnStart() {
    turnRollStart = battleRollStart = rolls.size();
    ordersTally();
    for (Piece p : pieces) p.resetTurn();
    phase = Phase.CARD; played = effective = null; playedOut = false; leadershipLeader = 0; symbolsLeft = null; cardDice.clear(); oneUnitChoice = false;
    ila = null; asScout = false; recallLeft = 0; shieldWall.clear();
    skirmishLimited = false; skirmishUnit = 0; boxTokenPaid = false;
    for (Side s : Side.values()) spentThisTurn.put(s, 0);
    log("log.turn", active, turnLabel());
    int[] mark = CatchUp.startMark(this);
    turnStartRules();
    if (phase == Phase.OVER) { decision = draw ? dec(Kind.GAME_OVER, null, "prompt.draw") : dec(Kind.GAME_OVER, null, "prompt.wins", winner); return; }
    cardDecision();
    if (Byzantine.diceReinforce(this)) push(new Byzantine.DiceReinforce());
    if (Walaja.arrivalDue(this)) push(new Walaja.Arrive());   // MS02: the Arab cavalry come round behind the Sassanids
    if (Byzantine.woodsAmbush(this)) push(new Byzantine.WoodsAmbush());   // BYZ04: the hidden horsemen may come out of the woods   // BYZ06: the Sassanid die before the card
    turnStartMark = procs.isEmpty() && Arrays.equals(mark, CatchUp.startMark(this)) ? mark : null;   // a catch-up only after a quiet start (CatchUp pick 6)
  }
  void cardDecision() {
    if (solo != null) { solo.cardDecision(this); return; }
    decision = dec(Kind.PLAY_CARD, active, "prompt.playCard", active);
    for (Card c : hands.get(active)) if (playable(c)) decision.cards.add(c);
  }
  public String turnLabel() { return String.valueOf((turn + 1) / 2); }
  /** First Strike is played only in answer to a Close Combat, unless only First Strikes are left (then it orders nothing). */
  boolean playable(Card c) {
    if (c != Card.FIRST_STRIKE) return true;
    for (Card o : hands.get(active)) if (o != Card.FIRST_STRIKE && !o.isHidden()) return false;   // (hidden hands: a hidden card may be a First Strike too)
    return true;
  }
  /** On its own turn Ambush is only a Scout; Clash of Shields may be played as either. */
  public boolean scoutOnly(Card c) { return c == Card.AMBUSH; }

  private void playCard(Card c, boolean scout) {
    List<Card> hand = hands.get(active);
    need(hand.contains(c), "err.cardNotInHand");
    need(playable(c), "err.firstStrikeOnlyDefending");
    if (scoutOnly(c)) scout = true;
    need(!scout || c.scoutAlternative(), "err.notScout");
    if (solo != null) { need(decision.cards.contains(c), "err.soloNotAllowed"); command = solo.level.get(active); solo.played(this, c); }
    else { command = hand.size(); hand.remove(c); }
    played = c; playedOut = false; effective = scout ? Card.SCOUT : c; asScout = scout; phase = Phase.ORDER;
    log(scout ? "log.playsAsScout" : "log.plays", active, c);
    if (c == Card.FIRST_STRIKE) { log("log.firstStrikeNoOrders", active); endTurn(); return; }
    if (c == Card.COUNTER_ATTACK) {
      Card opp = lastPlayed.get(active.other());
      if (opp == null || opp.reaction() || opp == Card.COUNTER_ATTACK) { log("log.counterNoCopy"); noOrdersPossible(); return; }
      effective = opp.mirrored();
      log("log.counterBecomes", effective);
    }
    if (ShieldWall.offered(this)) { push(new ShieldWall()); return; }
    Orders.begin(this);
  }

  /** Sides that played Shield Wall this turn (Norse invasions Battlefield Action): their supported foot units ignore one symbol hit an attack. */
  final EnumSet<Side> shieldWall = EnumSet.noneOf(Side.class);
  public boolean shieldWall(Side s) { return shieldWall.contains(s); }
  /**
   * Shield Wall (Saxon and Viking Inspired Action sheets): played in response to the opponent's Command card, one token; this
   * turn every supported foot unit of that side may ignore 1 colour symbol per attack against it.
   */
  static final class ShieldWall implements Proc {
    boolean asked;
    static boolean offered(Game g) {
      Side o = g.active.other();
      if (!g.canBattlefield(o, Inspired.Battlefield.SHIELD_WALL)) return false;
      for (Piece u : g.units(o)) if (u.kind.foot && Combat.supported(g, u)) return true;
      return false;
    }
    @Override public Decision run(Game g) {
      if (asked) return null;
      Decision d = g.dec(Kind.BONUS_DIE, g.active.other(), "prompt.shieldWall", g.active.other(), g.played);
      d.options.add("SHIELD_WALL"); d.canDecline = true;
      return d;
    }
    @Override public boolean accept(Game g, Action a) {
      Side o = g.active.other();
      if (a.type == Action.Type.SPEND && "SHIELD_WALL".equals(a.arg(0))) {
        if (!g.canBattlefield(o, Inspired.Battlefield.SHIELD_WALL)) return false;
        g.spend(o, Msg.k("bfa.SHIELD_WALL")); g.shieldWall.add(o);
      } else if (a.type != Action.Type.DECLINE) return false;
      asked = true; g.procs.pop(); Orders.begin(g);
      return true;
    }
  }

  void noOrdersPossible() { log("log.noOrders", active); endTurn(); }

  void phaseDecision() {
    if (phase == Phase.MOVE || phase == Phase.MOVE2) Moves.decision(this);
    else if (phase == Phase.COMBAT || phase == Phase.FIRE) Combat.decision(this);
    else if (phase == Phase.ORDER) Orders.orderDecision(this);
    else if (phase == Phase.CARD) cardDecision();   // after a procedure before the card (BYZ06)
  }

  /** End of turn: a Battlefield Action to move a leader, then the card is discarded and new cards drawn. */
  void endTurn() {
    phase = Phase.END; procs.clear();
    if (catchUp) { CatchUp.end(this); return; }   // a catch-up's turn: no end actions, no draw, the other side's turn again
    if (option(CatchUp.OPTION) && solo == null) lastTurn = new CatchUp.TurnRecord(this);
    push(new EndTurn());
  }
  final class EndTurn implements Proc {
    int stage; Card a, b; boolean askOnly, endWorkDone, scoutDrawn;
    @Override public Decision run(Game g) {
      if (stage == 0) {
        stage = 1;
        boolean window = played != null && phase != Phase.OVER && canBattlefield(active, Inspired.Battlefield.MOVE_A_LEADER) && !Battlefield.movableLeaders(g).isEmpty();
        if (window) {
          Decision d = dec(Kind.END_ACTIONS, active, "prompt.moveALeader", active);
          d.pieces.addAll(Battlefield.movableLeaders(g)); d.canDecline = true;
          return d;
        }
        // End turn before the draw: the player (or the computer, at once) presses End turn; the draw comes after
        if (phase != Phase.OVER && ccue.engine.PlayFlow.askEndTurn(false, window, !options.contains(END_DRAW))) {
          askOnly = true;
          Decision d = dec(Kind.END_ACTIONS, active, "prompt.endTurn", active); d.canDecline = true;
          return d;
        }
      }
      if (stage == 1 && !endWorkDone) { endWorkDone = true; if (Jaffa.endOfTurn(g)) return null; }   // JB04: the Sudanese, Richard back from the sea
      if (stage == 1) {
        stage = 2;
        if (played != null) {
          discard.add(played); playedOut = true;
          lastPlayed.put(active, asScout ? played : effective != null ? effective : played);
          if (effective != Card.LEADERSHIP_ANY) lastLeadershipSections.remove(active);
          // tokens gained at the end of the turn
          if (effective == Card.SCOUT) gainToken(active, "why.scout");
          else if (effective == Card.LEADERS) gainToken(active, "why.leaders");
          else if (effective.group == Card.Group.LEADERSHIP && ila == null) gainToken(active, "why.leadership");
          if (effective == Card.CRY_HAVOC) { gainToken(active, "why.cryHavoc"); gainToken(active.other(), "why.cryHavoc"); reshuffleDiscards("log.cryHavocReshuffle"); }
        }
        for (Side s : new ArrayList<>(firstStrikeDraws)) { hands.get(s).add(drawCard(s)); log("log.firstStrikeDraw", s); }
        firstStrikeDraws.clear();
        for (Side s : new ArrayList<>(extraDraws)) { if (solo != null) solo.levelChanged(g, s, solo.level.get(s) + 1); else hands.get(s).add(drawCard(s)); log("log.extraDraw", s); }
        extraDraws.clear();
        if (solo != null && solo.needsKeep(g)) { stage = 3; return solo.askKeep(g); }   // Power of Three: keep one card
        return draws(g);
      }
      if (stage == 4) return draws(g);
      return null;
    }
    /** The end-of-turn draw: Scout (two drawn, one kept), the scenario's no-draw rule, else one card (solo: the system's draw). */
    private Decision draws(Game g) {
      stage = 2;
      {
        if (solo != null && solo.mode == Solo.Mode.PO3 && effective == Card.SCOUT && played != null && !scoutBanner()) {   // Power of Three: three drawn, four to choose from next turn
          solo.po3Draw(g, active, true); log("log.po3ScoutDraw", active);
          finish(); return null;
        }
        if (effective == Card.SCOUT && played != null) {   // draw two, keep one, discard the other
          a = drawCard(active, 2); b = drawCard(active, 1);
          Decision d = dec(Kind.SCOUT_PICK, active, "prompt.scoutPick", active);
          d.cards.add(a); if (b != a) d.cards.add(b);
          if ((scenario.option("SCOUT_BANNER", active) || scenario.option("SCOUT_BANNER_TOKEN", active)) && banners.get(active) + 1 < scenario.banners) d.options.add("BANNER");
          return d;
        }
        if (solo != null) { soloDraw(g, null); return null; }
        if (scenario.option("NO_DRAW", active)) {   // 019: no new card at the end of the turn (except by a Scout)
          log("log.noDraw", active);
          if (hands.get(active).isEmpty()) { winner = active.other(); phase = Phase.OVER; endReason = "surrender"; log("log.outOfCards", active, winner); return null; }
        } else hands.get(active).add(drawCard(active));
        finish(); return null;
      }
    }
    private boolean scoutBanner() { return (scenario.option("SCOUT_BANNER", active) || scenario.option("SCOUT_BANNER_TOKEN", active)) && banners.get(active) + 1 < scenario.banners; }
    /** Solo: the end-of-turn draw (CDG: the played slot refilled, with the Scout card kept; PO3: back up to three). */
    private void soloDraw(Game g, Card scoutKept) {
      if (solo.mode == Solo.Mode.CDG) {
        if (!solo.refill(g, scoutKept)) { winner = active.other(); phase = Phase.OVER; endReason = "surrender"; log("log.outOfCards", active, winner); return; }
      } else {
        if (scoutKept != null) hands.get(active).add(scoutKept);
        if (scenario.option("NO_DRAW", active) && scoutKept == null) {
          log("log.noDraw", active);
          if (hands.get(active).isEmpty()) { winner = active.other(); phase = Phase.OVER; endReason = "surrender"; log("log.outOfCards", active, winner); return; }
        } else solo.po3Draw(g, active, false);
      }
      finish();
    }
    @Override public boolean accept(Game g, Action x) {
      if (stage == 3 && x.type == Action.Type.CHOOSE_CARD && decision.kind == Kind.SOLO_KEEP) {   // Power of Three: the card kept
        Card k = Card.valueOf(x.arg(0));
        if (!decision.cards.contains(k)) return false;
        solo.acceptKeep(g, k); stage = 4;
        return true;
      }
      if (stage == 1 && (x.type == Action.Type.DECLINE || x.type == Action.Type.SELECT_PIECE || x.type == Action.Type.MOVE)) {
        if (x.type == Action.Type.DECLINE) return true;
        if (askOnly) return false;   // End turn before the draw: only End turn
        return Battlefield.moveALeader(g, x);
      }
      if (stage == 2 && hh != null && decision.kind == Kind.SCOUT_PICK) { a = decision.cards.get(0); b = decision.cards.size() > 1 ? decision.cards.get(1) : a; }   // hidden hands: as revealed by this action
      if (stage == 2 && x.type == Action.Type.SPEND && "BANNER".equals(x.arg(0)) && g.decision.options.contains("BANNER")) {
        // 005, 019: instead of keeping one of two cards, draw one and take a Victory Banner (and a token in 005)
        deck.add(b);
        if (solo == null) hands.get(active).add(a); else deck.add(a);   // solo: the one card is the system's own refill (CDG: face down)
        log("log.scoutBanner", active);
        if (scenario.option("SCOUT_BANNER_TOKEN", active)) gainToken(active, "why.scout");
        gainBanner(active, Msg.of("banner.scout"));
        procs.pop();
        if (phase != Phase.OVER) { if (solo != null) soloDraw(g, null); else finish(); }
        return true;
      }
      if (stage == 2 && x.type == Action.Type.PLAY_CARD) {
        Card c = Card.valueOf(x.arg(0));
        if (c != a && c != b) return false;
        Card other = c == a ? b : a;
        discard.add(other);
        log("log.scoutKeeps", active);
        procs.pop();
        if (solo != null) soloDraw(g, c); else { hands.get(active).add(c); finish(); }
        return true;
      }
      return false;
    }
    private void finish() {
      // VIK09: that side's medium cavalry ending any turn next to an enemy unit (not a lone leader) become medium infantry
      for (Side s : Side.values()) if (scenario.option("DISMOUNT_NEAR", s)) for (Piece u : units(s)) {
        if (u.kind != Types.Kind.MC || !adjacentEnemyUnit(u.hex, s)) continue;
        u.kind = Types.Kind.M; if (u.art != null) u.art = u.art.replace("_cav_mc", "_inf_mi");
        log("log.dismountedNear", Msg.p(u));
      }
      int[] hl = scenario.handLoss.get(active);   // MS01: fatigued, a card lost at the end of the side's Kth turn
      if (hl != null && sideTurns.getOrDefault(active, 0) + 1 == hl[1]) cardsToLose.merge(active, hl[0], Integer::sum);
      for (Side s : Side.values()) {
        int n = cardsToLose.getOrDefault(s, 0); cardsToLose.remove(s);
        int min = scenario.handMin.getOrDefault(s, 0);
        if (solo != null) { for (int i = 0; i < n && solo.level.get(s) > Math.max(1, min); i++) { solo.levelChanged(Game.this, s, solo.level.get(s) - 1); log("log.cardFewer", s, solo.level.get(s)); } continue; }   // solo: the Max Hand Size marker
        for (int i = 0; i < n && hands.get(s).size() > min; i++) { Card c = hands.get(s).remove(rand(hands.get(s).size())); discard.add(c); log("log.cardLost", s); }
      }
      Integer grow = scenario.handGrow.get(active);
      Integer after = scenario.handGrowAfter.get(active);
      if (solo != null) {   // solo: the Command grows (Decimum's Vandals: only the Command, the displays as set up)
        boolean now = grow != null && (after == null || sideTurns.getOrDefault(active, 0) + 1 >= after);
        if (now && solo.level.get(active) < grow) {
          if (after != null) solo.levelChanged(Game.this, active, grow); else solo.levelChanged(Game.this, active, solo.level.get(active) + 1);
          log("log.handGrows", active, solo.level.get(active));
        }
      } else if (after != null) {   // VIK07: from the end of the side's Nth turn, the hand is drawn up to the number at once
        if (grow != null && sideTurns.getOrDefault(active, 0) + 1 >= after && hands.get(active).size() < grow) { while (hands.get(active).size() < grow && !deck.isEmpty()) hands.get(active).add(drawCard(active, grow - hands.get(active).size())); log("log.handGrows", active, hands.get(active).size()); }
      } else if (grow != null && hands.get(active).size() < grow) { hands.get(active).add(drawCard(active)); log("log.handGrows", active, hands.get(active).size()); }
      log("log.draws", active);
      sideTurns.merge(active, 1, Integer::sum);
      active = active.other(); turn++; routes.clear();
      procs.clear();
      turnStart();
    }
  }

  /** Scenario rules checked at the start of a player's turn: camps raided, hill groups held. */
  final Map<Integer, Side> holdOwner = new TreeMap<>();
  void turnStartRules() {
    // reinforcements: once the side has the banners, its reinforcements are placed at the start of its next turn (013)
    for (Scenario.Reserve r : scenario.reserves) {
      if (r.lead > 0) continue;
      if (r.atBanners <= 0 || r.side != active || banners.get(active) < r.atBanners || !scored.add("reinforce:" + r.group)) continue;
      List<Hex> free = new ArrayList<>(); for (Hex h : r.enter) if (!occupied(h) && !board.impassable(h)) free.add(h);
      for (Piece p : pieces) if (!p.gone && p.hex == null && r.group.equals(p.reserve) && !free.isEmpty()) { p.hex = free.remove(0); p.reserve = null; log("log.reinforces", Msg.p(p), p.hex); }
    }
    leadReinforcements();
    // HILL_MAJORITY:SIDE - sudden death: at the start of its turn the side has more units on the hills than the enemy (019)
    if (scenario.option("HILL_MAJORITY", active)) {
      int mine = 0, theirs = 0;
      for (Piece u : pieces) if (!u.gone && !u.isLeader() && u.hex != null && board.terrain(u.hex) == Terrain.HILL) { if (u.side == active) mine++; else theirs++; }
      if (mine > theirs) { winner = active; phase = Phase.OVER; endReason = "sudden-death"; log("log.holdsHills", active); return; }
    }
    // CAMP_VICTORY:SIDE - a unit of that side on the enemy camp at the start of its turn wins the battle (120)
    if (scenario.option("CAMP_VICTORY", active)) for (Piece u : units(active))
      if (board.terrain(u.hex) == Terrain.CAMP && board.owner(u.hex) != null && board.owner(u.hex) != active) { winner = active; phase = Phase.OVER; endReason = "sudden-death"; log("log.campVictory", Msg.p(u)); return; }
    // CAMP_RAID_ALL:SIDE - enemy camps occupied at the start of its turn are removed; a banner when all are gone (112)
    if (scenario.option("CAMP_RAID_ALL", active)) {
      boolean removed = false;
      for (Piece u : units(active)) { Hex h = u.hex; if (board.terrain(h) == Terrain.CAMP && board.owner(h) != null && board.owner(h) != active) { board.setTerrain(h, Terrain.CLEAR); board.setOwner(h, null); log("log.campRemoved", Msg.p(u), h); removed = true; } }
      boolean any = false; for (Hex h : board.allHexes()) if (board.terrain(h) == Terrain.CAMP && board.owner(h) == active.other()) any = true;
      if (removed && !any && scored.add("allcamps")) { gainBanner(active, Msg.of("banner.camp", Msg.k("ui.allCamps"))); if (phase == Phase.OVER) return; }
    }
    // CAMP_RAID:SIDE - a unit of that side on an enemy camp at the start of its turn: the camp is removed for a banner
    if (scenario.option("CAMP_RAID", active)) for (Piece u : units(active)) {
      Hex h = u.hex;
      if (board.terrain(h) == Terrain.CAMP && board.owner(h) != null && board.owner(h) != active) {
        board.setTerrain(h, Terrain.CLEAR); board.setOwner(h, null);
        log("log.campTaken", Msg.p(u), h);
        if (placedCamps.remove(h)) { Side o = active.other(); banners.put(o, banners.get(o) - 1); log("log.holdLost", o, 1); }   // 102: the camp's banner is lost
        gainBanner(active, Msg.of("banner.camp", h));
        if (phase == Phase.OVER) return;
      }
    }
    // CAMP_ONCE:SIDE (GI06) - the first time a unit of that side is on an enemy camp at the start of its turn: one banner, kept
    if (scenario.option("CAMP_ONCE", active) && !scored.contains("campOnce")) for (Piece u : units(active)) {
      Hex h = u.hex;
      if (board.terrain(h) == Terrain.CAMP && board.owner(h) != null && board.owner(h) != active) {
        scored.add("campOnce"); log("log.campOnce", Msg.p(u), h);
        gainBanner(active, Msg.of("banner.camp", h));
        if (phase == Phase.OVER) return;
        break;
      }
    }
    // JB06: special banners, once each
    for (int i = 0; i < scenario.onces.size(); i++) {
      Scenario.Once o = scenario.onces.get(i);
      if (o.side != active || o.moved || scored.contains("once:" + i)) continue;
      int n = 0;
      for (Piece u : units(active)) {
        if (o.mounted && !u.kind.mounted()) continue;
        boolean in = o.rows.contains(u.hex.r) || o.hexes.contains(u.hex);
        if (!in && o.adj) for (Hex x : o.hexes) if (board.adjacent(u.hex, x)) in = true;
        if (!in || (o.clear && adjacentEnemyUnit(u.hex, active))) continue;
        n++;
      }
      if (n < o.n) continue;
      scored.add("once:" + i); log("log.onceBanner", active, o.name);
      gainBanner(active, Msg.of("banner.once", o.name));
      if (phase == Phase.OVER) return;
    }
    // JB06: the running skirmish die
    String sk = scenario.skirmish.get(active);
    if (sk != null) {
      List<Face> f = rollDice(1);
      boolean free = sk.indexOf("LMHEFS".charAt(f.get(0).ordinal())) >= 0;
      Roll r = showRoll(active, Msg.of("roll.skirmish", active), f, -1);
      EnumSet<Face> ok = EnumSet.noneOf(Face.class); for (char ch : sk.toCharArray()) ok.add(Face.values()["LMHEFS".indexOf(ch)]);
      r.hitsOn(ok); r.result = Msg.of(free ? "result.skirmishFree" : "result.skirmishOne");
      skirmishLimited = !free; skirmishUnit = 0;
      log(free ? "log.skirmishFree" : "log.skirmishOne", active);
    }
    // 2C05: an enemy baggage wagon sharing a hex with one of the side's units, no enemy unit next to it, is destroyed: a banner, kept
    for (Piece w : new ArrayList<>(pieces)) {
      if (w.gone || w.hex == null || w.kind != Types.Kind.WAGON || w.side == active) continue;
      Piece u = unitAt(w.hex);
      if (u == null || u.side != active || adjacentEnemyUnit(w.hex, active)) continue;
      w.gone = true; Hex h = w.hex; w.hex = null;
      log("log.wagonDestroyed", Msg.p(w), Msg.p(u), h);
      if (scenario.option("WAGON_LOSS", w.side)) loseBanner(w.side, Msg.of("banner.wagon"));   // JB01: the Crusaders lose a banner too
      gainBanner(active, Msg.of("banner.wagon"));
      if (phase == Phase.OVER) return;
    }
    scoreHolds();
  }
  /** reinforce lead=N (GI03, the Heruli): the moment the side leads by N banners, its force is placed on its own baseline
   *  in the section named (flank=), or on the hexes listed (enter=); a leader joins the first unit placed. Checked after
   *  every banner and at each turn's start. */
  void leadReinforcements() {
    if (phase == Phase.OVER) return;
    for (Scenario.Reserve r : scenario.reserves) {
      if (r.lead <= 0 || banners.get(r.side) - banners.get(r.side.other()) < r.lead || !scored.add("reinforce:" + r.group)) continue;
      List<Hex> free = new ArrayList<>();
      if (!r.enter.isEmpty()) { for (Hex h : r.enter) if (!occupied(h) && !board.impassable(h)) free.add(h); }
      else for (Hex h : board.allHexes()) if (board.isBaseline(h, r.side) && !occupied(h) && !board.impassable(h) && (r.flank == null || board.flanks(h, r.side).contains(r.flank))) free.add(h);
      if (r.flank == Board.Flank.CENTER && free.size() > 1) {   // the middle of the section first
        double mid = 0; for (Hex h : free) mid += h.x(); final double m = mid / free.size();
        free.sort(Comparator.comparingDouble(h -> Math.abs(h.x() - m)));
      }
      Hex first = null;
      for (Piece p : pieces) if (!p.gone && p.hex == null && !p.isLeader() && r.group.equals(p.reserve) && !free.isEmpty()) { p.hex = free.remove(0); if (first == null) first = p.hex; p.reserve = null; log("log.reinforces", Msg.p(p), p.hex); }
      for (Piece p : pieces) if (!p.gone && p.hex == null && p.isLeader() && r.group.equals(p.reserve)) {
        Hex h = first != null && leaderAt(first) == null ? first : null;
        if (h == null) for (Hex x : free) if (leaderAt(x) == null) { h = x; break; }
        if (h == null) continue;
        p.hex = h; p.reserve = null; log("log.reinforces", Msg.p(p), p.hex);
      }
    }
  }
  /** Hold objectives ("at the start of a player's turn"): the banners go to the side holding the group (units there,
   *  none of the opponent's); they can be lost again. Also run as the battle begins, on the set-up itself. */
  void scoreHolds() {
    for (int i = 0; i < scenario.holds.size(); i++) {
      Scenario.Hold hd = scenario.holds.get(i);
      Side holder = groupHolder(hd);
      Side was = holdOwner.get(i);
      if (hd.side != null) {   // a temporary objective for one side (Wars of the Roses): held only while its unit is there
        if (holder != hd.side) holder = null;
        if (holder == null && was != null) { banners.put(was, banners.get(was) - hd.banners); log("log.holdLost", was, hd.banners); holdOwner.remove(i); continue; }
      }
      if (holder == null || holder == was) continue;
      if (hd.keep && holder != active && !setUpHolds) continue;   // MS07: gained only at the start of that side's own turn
      if (was != null) { banners.put(was, banners.get(was) - hd.banners); log("log.holdLost", was, hd.banners); }
      holdOwner.put(i, holder);
      if (setUpHolds) log("log.heldFromSetUp", holder, hd.banners);
      for (int k = 0; k < hd.banners && phase != Phase.OVER; k++) gainBanner(holder, Msg.of("banner.hold"));
      if (phase == Phase.OVER) return;
    }
  }
  boolean setUpHolds;
  /** Holds lost the instant their unit leaves (side= with instant or keep), and instant holds also gained at once (MM01):
   *  checked after every action. */
  void liveHolds() {
    for (int i = 0; i < scenario.holds.size() && phase != Phase.OVER; i++) {
      Scenario.Hold hd = scenario.holds.get(i);
      if (hd.side == null || !(hd.instant || hd.keep)) continue;
      boolean held = groupHolder(hd) == hd.side; Side was = holdOwner.get(i);
      if (!held && was != null) { banners.put(was, banners.get(was) - hd.banners); log("log.holdLost", was, hd.banners); holdOwner.remove(i); }
      else if (held && was == null && hd.instant) { holdOwner.put(i, hd.side); for (int k = 0; k < hd.banners && phase != Phase.OVER; k++) gainBanner(hd.side, Msg.of("banner.hold")); }
    }
  }
  boolean liveHoldsUsed() { for (Scenario.Hold hd : scenario.holds) if (hd.side != null && (hd.instant || hd.keep)) return true; return false; }
  /** The side holding a hold objective on the board as it stands (units there, none of the opponent's), or null. */
  public Side groupHolder(Scenario.Hold hd) {
    boolean top = false, bottom = false;
    if (hd.all) {   // JB04: every hex held by one side's units at once
      Side s = null;
      for (Hex h : hd.hexes) { Piece u = unitAt(h); if (u == null || (s != null && u.side != s)) return null; s = u.side; }
      return s;
    }
    for (Hex h : hd.hexes) { Piece u = unitAt(h); if (u != null) { if (u.side == Side.TOP) top = true; else bottom = true; } }
    return top && !bottom ? Side.TOP : bottom && !top ? Side.BOTTOM : null;
  }
  /** Who holds each hold objective (by its index in scenario.holds) as the board shows it. Before the battle begins it
   *  is evaluated on the set-up itself (core standard "The set-up shows the banners held at the start", Mark,
   *  1 Dec 2026); afterwards, the objectives held. */
  public Map<Integer, Side> heldView() {
    if (turn > 0) return new TreeMap<>(holdOwner);
    Map<Integer, Side> m = new TreeMap<>();
    for (int i = 0; i < scenario.holds.size(); i++) { Scenario.Hold hd = scenario.holds.get(i); Side s = groupHolder(hd); if (s != null && (hd.side == null || hd.side == s)) m.put(i, s); }
    return m;
  }
  /** True when the hold objective was already held on the set-up (so the hover can say so). */
  public boolean alreadyHeld(int hold) { return heldFromSetUp.contains(hold) || turn == 0 && heldView().containsKey(hold); }
  final Set<Integer> heldFromSetUp = new TreeSet<>();
  /** The banners the side's bar shows: before the battle begins, those it already holds on the set-up. */
  public int bannersShown(Side s) {
    int n = banners.get(s);
    if (turn == 0) for (Map.Entry<Integer, Side> e : heldView().entrySet()) if (e.getValue() == s) n += scenario.holds.get(e.getKey()).banners;
    return n;
  }

  // ------------------------------------------------------------------ banners and victory

  /** A unit or leader of side s.other()'s enemy was eliminated: side s gains a Victory Banner. */
  /** JB01: a banner taken away (a baggage train lost, the camp destroyed). */
  void loseBanner(Side s, Msg why) {
    if (banners.get(s) <= 0) return;
    banners.put(s, banners.get(s) - 1);
    log("log.bannerLost", s, why, banners.get(s));
  }
  void gainBanner(Side s, Msg why) {
    banners.put(s, banners.get(s) + 1); bannerLog.get(s).add(why); bannerTurns.get(s).add((turn + 1) / 2);
    log("log.banner", s, banners.get(s), scenario.banners);
    bannerCards(s);
    checkVictory();
    leadReinforcements();   // GI03: the Heruli arrive the moment the lead is reached
  }
  /** VIK14: banner markers taken (each was one of its side's starting banners). */
  final Set<Hex> takenMarkers = new HashSet<>();
  /** The banner markers still on the battlefield, with their side (the board draws them). */
  public Map<Hex, Side> bannerMarkers() { Map<Hex, Side> m = new LinkedHashMap<>(scenario.bannerMarkers); m.keySet().removeAll(takenMarkers); return m; }
  /** VIK14: an enemy unit ordered onto a banner marker takes it: the marker's side loses that banner and the unit's side gains it. */
  void takeBannerMarker(Piece p, Hex h) {
    Side o = scenario.bannerMarkers.get(h);
    if (o == null || o == p.side || p.isLeader() || !takenMarkers.add(h)) return;
    banners.put(o, Math.max(0, banners.get(o) - 1));
    int k = bannerLog.get(o).size() - 1; if (k >= 0) { bannerLog.get(o).remove(k); bannerTurns.get(o).remove(k); }
    log("log.markerTaken", Msg.p(p), h, o);
    gainBanner(p.side, Msg.of("banner.marker", h));
  }
  /** Scenario rule: at a number of banners a side draws extra Command cards (its Command grows). */
  void bannerCards(Side s) {
    int[] bc = scenario.bannerCards.get(s);
    if (bc != null && banners.get(s) >= bc[0] && scored.add("cards:" + s)) { if (solo != null) solo.levelChanged(this, s, solo.level.get(s) + bc[1]); else for (int i = 0; i < bc[1]; i++) hands.get(s).add(drawCard(s, bc[1] - i)); log("log.bannerCards", s, bc[1]); }
  }
  /** Scenario rule: losing this leader loses the battle at once. */
  void leaderLost(Piece p) {
    if (p.isLeader() && p.name != null && p.name.equals(scenario.loseWith.get(p.side)) && phase != Phase.OVER) { winner = p.side.other(); phase = Phase.OVER; endReason = "sudden-death"; log("log.leaderLostBattle", Msg.p(p), winner); }
  }
  void checkVictory() {
    if (phase == Phase.OVER) return;
    if (scenario.option("WIN_BY_2")) {   // JB06: at the target, a lead of 2 wins; both sides at one more than the target is a draw
      int t = banners.get(Side.TOP), b = banners.get(Side.BOTTOM), n = scenario.banners;
      if (t > n && b > n) { draw = true; phase = Phase.OVER; endReason = "draw"; log("log.draw"); }
      else if (t >= n && t - b >= 2) { winner = Side.TOP; phase = Phase.OVER; endReason = "banners"; log("log.wins", winner); }
      else if (b >= n && b - t >= 2) { winner = Side.BOTTOM; phase = Phase.OVER; endReason = "banners"; log("log.wins", winner); }
      return;
    }
    boolean top = banners.get(Side.TOP) >= scenario.banners, bottom = banners.get(Side.BOTTOM) >= scenario.banners;
    if (top && bottom) { draw = true; phase = Phase.OVER; endReason = "draw"; log("log.draw"); }
    else if (top || bottom) { winner = top ? Side.TOP : Side.BOTTOM; phase = Phase.OVER; endReason = "banners"; log("log.wins", winner); }
  }
  /** Simultaneous losses (an elephant's blocked retreat): banners are counted together, so both sides may reach victory. */
  boolean holdVictory;

  /** Remove a unit's blocks; returns the blocks actually removed. Gives the banner when the last block goes. */
  int removeBlocks(Piece u, int n, Msg why) {
    if (n <= 0 || u.gone) return 0;
    int k = Math.min(n, u.blocks);
    u.blocks -= k;
    if (u.blocks <= 0) eliminate(u, why); else log("log.loses", Msg.p(u), k, u.blocks);
    return k;
  }
  void eliminate(Piece p, Msg why) {
    p.gone = true; p.blocks = 0;
    log(p.isLeader() ? "log.leaderEliminated" : "log.eliminated", Msg.p(p));
    leaderLost(p);
    if (holdVictory) { banners.put(p.side.other(), banners.get(p.side.other()) + 1); bannerLog.get(p.side.other()).add(Msg.of("banner.piece", Msg.p(p))); bannerTurns.get(p.side.other()).add((turn + 1) / 2); log("log.banner", p.side.other(), banners.get(p.side.other()), scenario.banners); }
    else if (scenario.option("OBJECTIVES_ONLY")) log("log.noBannerObjectives");   // MS05: banners only for objectives
    else {
      gainBanner(p.side.other(), Msg.of("banner.piece", Msg.p(p)));
      for (int i = 1; i < p.worth && phase != Phase.OVER; i++) gainBanner(p.side.other(), Msg.of("banner.piece", Msg.p(p)));   // Norse invasions: worth 2 banners
      if (p.isLeader() && scenario.option("LEADER_BANNERS2", p.side) && phase != Phase.OVER) gainBanner(p.side.other(), Msg.of("banner.piece", Msg.p(p)));   // 109
    }
    if (scenario.option("CARD_LOSS", p.side)) cardsToLose.merge(p.side, 1, Integer::sum);   // 120
    if (p.cardLoss) cardsToLose.merge(p.side, 1, Integer::sum);   // BYZ05: Khosrow eliminated
    Hex at = p.hex;
    p.hex = null;
    if (scenario.option("WOTR")) Wotr.afterElimination(this, p);   // Mortimer's Cross: the mercenaries may leave; Tewkesbury: Prince Edward
    if (!p.isLeader() && at != null && phase != Phase.OVER) { Piece l = leaderAt(at); if (l != null && l.bound && l.side == p.side) eliminate(l, why); }   // BYZ04: the leader falls with his unit
  }
  /** Taken off without a banner (a leader evading off the battlefield, a war machine crew that escaped). */
  void removeNoBanner(Piece p, String key) {
    p.gone = true; p.hex = null; log(key, Msg.p(p)); leaderLost(p);
    if (p.isLeader() && key.equals("log.leaderOff") && scenario.option("LEADER_OFF_BANNER", p.side)) gainBanner(p.side.other(), Msg.of("banner.piece", Msg.p(p)));   // 109
  }
  /** 120: Command cards to lose at the end of the turn (one per unit or leader eliminated, down to the minimum). */
  final EnumMap<Side, Integer> cardsToLose = new EnumMap<>(Side.class);
  /** 102: the turn a camp was last placed, and the camps placed (each worth a banner while it stands). */
  int campTurn = -1;
  final Set<Hex> placedCamps = new HashSet<>();
  public List<Piece> campHosts() { return decision != null && decision.kind == Decision.Kind.ORDER ? Orders.campHosts(this) : new ArrayList<>(); }

  // ------------------------------------------------------------------ procedures

  interface Proc extends java.io.Serializable {   // GameCopy copies a half-fought battle by serialization
    /** Advance; return a Decision when input is needed, or null when finished. */
    Decision run(Game g);
    /** Accept input for the current decision; return false if it is not valid. */
    boolean accept(Game g, Action a);
  }
  void push(Proc p) { procs.push(p); }
  Action currentAction() { return current; }
}
