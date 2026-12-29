// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;

import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * A scenario in a small line-based text format (converted from the CCMedieval 2.2.0 module's set-ups), e.g.
 * <pre>
 * code: 001
 * collection: Core Game
 * name: Akragas
 * date: 406 BC
 * board: 13 9
 * side: TOP Carthaginian cards=5 commander=Himilco colour=brown art=car
 * side: BOTTOM Syracusan cards=6 first commander=Daphnaeus colour=gray art=rom
 * banners: 5
 * terrain: HILL 3,4 5,4
 * river: 4,5 river 2
 * rampart: 6,8 NE NW
 * unit: TOP HI 4,2 art=car_inf_hv blocks=3 special=Sacred_Band
 * leader: TOP Himilco 5,2 art=car_leader
 * rule: The rivers are impassable.
 * </pre>
 * Rules that change play are separate keys (option:, objective:) so the text of the published rule stays as printed.
 */
public final class Scenario {
  public String name = "", date = "", code = "", collection = "Other", campaign = "", designer = "";
  public boolean official = true;
  public int cols = 13, rows = 9, banners = 5;
  public final EnumMap<Side, String> sideName = new EnumMap<>(Side.class);
  public final EnumMap<Side, Integer> cards = new EnumMap<>(Side.class);
  /** Inspired Action tokens at the start, and the army's Inspired Action Reference Sheet (BYZ, SAS, CRUSADER, ...). */
  public final EnumMap<Side, Integer> tokens = new EnumMap<>(Side.class);
  public final EnumMap<Side, String> sheet = new EnumMap<>(Side.class);
  /** Camps and city gates: the side they belong to. */
  public final Map<Hex, Side> owners = new LinkedHashMap<>();
  public final EnumMap<Side, String> commander = new EnumMap<>(Side.class);
  /** Block colour per side (gray, brown, blue, tan, purple, green, red, orange) and the army's art prefix. */
  public final EnumMap<Side, String> colour = new EnumMap<>(Side.class), art = new EnumMap<>(Side.class);
  public Side first = Side.TOP;
  public final Map<Hex, Terrain> terrain = new LinkedHashMap<>();
  public final Map<Hex, String> labels = new LinkedHashMap<>();
  /** River and coast tiles as drawn: hex -> {image, rotation}. */
  public final Map<Hex, String[]> riverTiles = new LinkedHashMap<>();
  /** Other tiles as drawn (city walls and gates, ramparts): hex -> {image, rotation k = k x 60 degrees clockwise}. */
  public final Map<Hex, String[]> tiles = new LinkedHashMap<>();
  /** Ramparts: hex -> forward-facing hexsides (screen directions E, NE, NW, W, SW, SE). */
  public final Map<Hex, List<String>> ramparts = new LinkedHashMap<>();
  public static final class UnitDef { public Side side; public Kind kind; public Hex hex; public String art = "", special, reserve, mark; public int blocks, worth = 1; public boolean noRanged, bow, relic; }
  public static final class LeaderDef { public Side side; public String name, art = "", reserve, mark; public Hex hex; public boolean royal, queen, family, cardLoss; public int worth = 1; }
  /** Scenario rules: impassable hexes; hand growth (draw 2 a turn up to N cards); extra cards at a banner count;
   *  the leader whose loss loses the battle; exits for banners; captures for banners; reserves entering by a card. */
  public final Set<Hex> impassable = new LinkedHashSet<>();
  public final EnumMap<Side, Integer> handGrow = new EnumMap<>(Side.class);
  /** VIK07: the hand grows only from the end of this round of the side's ("after the first 2 Viking turns, draw to 4"): all at once. */
  public final EnumMap<Side, Integer> handGrowAfter = new EnumMap<>(Side.class);
  /** handloss: SIDE N after=K - the side loses N random Command cards at the end of its Kth turn (MS01: fatigue). */
  public final EnumMap<Side, int[]> handLoss = new EnumMap<>(Side.class);
  /** startcard: SIDE CARD... - cards the side takes into its opening hand before drawing the rest (MK02, MS02, MS03). */
  public final EnumMap<Side, List<Card>> startCards = new EnumMap<>(Side.class);
  /** nocards: CARD... - Command cards taken out of the deck for this battle (BYZ07: night). */
  public final Set<Card> noCards = EnumSet.noneOf(Card.class);
  /** VIK14: Victory Banners a side holds at the start. */
  public final EnumMap<Side, Integer> startBanners = new EnumMap<>(Side.class);
  /** VIK14: banner markers of a side on the battlefield (each one of its starting banners); an enemy unit ordered onto one takes it. */
  public final Map<Hex, Side> bannerMarkers = new LinkedHashMap<>();
  /** 120: the fewest Command cards a side can be brought down to by losses. */
  public final EnumMap<Side, Integer> handMin = new EnumMap<>(Side.class);
  public final EnumMap<Side, int[]> bannerCards = new EnumMap<>(Side.class);
  public final EnumMap<Side, String> loseWith = new EnumMap<>(Side.class);
  /**
   * Exits for banners: units of a side leaving over a baseline. Words: banners=N; a section list (seen from the baseline's
   * owner); kinds=HC,SHC; start (the unit must start its turn on that baseline hex, and is ordered off it); own (its own
   * baseline, not the enemy's); clear (from a clear hex only); leaders (leaders count too); relic (only the relic unit).
   */
  public static final class Exit { public Side side; public Set<Flank> flanks = EnumSet.noneOf(Flank.class); public int banners = 1;
    public Set<Kind> kinds = EnumSet.noneOf(Kind.class); public boolean start, own, clear, leaders, relic;
    /** Exit only from these hexes (any edge), and only a unit with this leader attached (114). */
    public final List<Hex> hexes = new ArrayList<>(); public String with;
    /** JB01: a single banner when this many units have left by this rule (0: the banners for each). */
    public int once; }
  public final List<Exit> exits = new ArrayList<>();
  public static final class Capture { public Side side; public Terrain terrain; public int banners = 1; }
  public final List<Capture> captures = new ArrayList<>();
  /**
   * Reserves off the battlefield. Called in by one of its cards (after its side's first turns): the whole force at once
   * onto the enemy baseline, or (single) one order per unit or leader, onto the hexes listed (enter=), counting as orders
   * in the section named (flank=). Reinforcements (reinforce:) arrive by themselves once their side has N banners.
   */
  public static final class Reserve { public String group; public Side side; public int afterTurns = 1; public Set<Card> cards = EnumSet.noneOf(Card.class);
    public boolean single, discard, token, sectioned, free; public Flank flank; public final List<Hex> enter = new ArrayList<>(); public int atBanners; public int turn; public boolean reverse;
    /** reinforce lead=N: the force arrives once its side leads by N banners (GI03: the Heruli). */
    public int lead; }
  public final List<Reserve> reserves = new ArrayList<>();
  /** Hexes where a side's units may ignore 1 flag (017: inside the walls of Onoguris). */
  public final Map<Hex, Side> flagZone = new LinkedHashMap<>();
  public Reserve reserve(String group) { for (Reserve r : reserves) if (r.group.equals(group)) return r; return null; }
  public final List<UnitDef> units = new ArrayList<>();
  public final List<LeaderDef> leaders = new ArrayList<>();
  /** Scenario rule switches, e.g. MARIAN_LEGIONS:BOTTOM, SACRED_BAND, FORDABLE_RIVERS. */
  public final Set<String> options = new TreeSet<>();
  public final List<String> specialRules = new ArrayList<>();
  /** commandsandcolors.net's special-rule tags ("Special Rule: Temporary VB; Special Rule: Reinforcements"), or null
   *  (core RuleTags, v0.144.0: shown at the end of the rule each covers, or in the lead-in). */
  public String ruleTags;
  /** The scenario's FAQ rulings: {author, date, text} (core RuleTags.faqHtml, after the special rules). */
  public final List<String[]> faqs = new ArrayList<>();
  /** What still needs encoding by hand before the scenario plays as published (TODO lines, odd set-ups). */
  public final List<String> problems = new ArrayList<>();
  /** The scenario plays as published: no TODO left in its conversion, a set-up the rules engine accepts. */
  public boolean ready() { return problems.isEmpty(); }
  /**
   * GMT's boxes (Mark, 24 Dec 2026, as CCN UE: GMT asks that one player in each game owns the game): 0 the Base Game, 1
   * Expansion #1: Crusades Mid-Eastern Battles I. Read from what the battle puts on the table, not from its book: the
   * Crusades box's blocks (its own unit types: Auxilia Bow, Crossbow Infantry, the Foot Knights, Turcopoles, the Heavy
   * Knight Cavalry and the Military Orders), its Relic marker and its Inspired Action sheets (Crusader, Ayyubid, Fatimid,
   * Seljuk Turk), and every battle of the expansion's own book. Units no GMT box holds (the Community battles' elephants,
   * artillery, hand gunners, mounted crossbows) ask for no box; nor do more units of a type than the boxes hold.
   */
  public static final Set<Kind> CRUSADES_KINDS = EnumSet.of(Kind.AB, Kind.MXB, Kind.K, Kind.TK, Kind.HK, Kind.TLBC, Kind.HKC, Kind.THKC, Kind.HHKC);
  public static final Set<String> CRUSADES_SHEETS = new TreeSet<>(Arrays.asList("CRUSADER", "AYYUBID", "FATIMID", "TURK"));
  public SortedSet<Integer> boxesNeeded() {
    SortedSet<Integer> b = new TreeSet<>(); b.add(0);
    boolean cru = collection.startsWith("Expansion #1");
    for (UnitDef u : units) if (CRUSADES_KINDS.contains(u.kind) || u.relic) cru = true;
    for (String sh : sheet.values()) if (sh != null && CRUSADES_SHEETS.contains(sh)) cru = true;
    if (cru) b.add(1);
    return b;
  }
  /** The boxes this battle needs that {@code owned} lacks. */
  public SortedSet<Integer> boxesMissing(Set<Integer> owned) { SortedSet<Integer> m = boxesNeeded(); m.removeAll(owned); return m; }
  public final String source;

  private Scenario(String src) { source = src; }

  public static Scenario parse(String text) {
    Scenario s = new Scenario(text);
    for (String raw : text.split("\n")) {
      String line = raw.trim();
      if (line.startsWith("# TODO")) { s.problems.add(line.substring(7).trim()); continue; }
      if (line.isEmpty() || line.startsWith("#")) continue;
      int k = line.indexOf(':');
      if (k < 0) throw new IllegalArgumentException("Bad scenario line: " + line);
      String key = line.substring(0, k).trim().toLowerCase(Locale.ROOT), val = line.substring(k + 1).trim();
      String[] w = val.split("\\s+");
      switch (key) {
        case "name": s.name = val; break;
        case "date": s.date = val; break;
        case "code": s.code = val; break;
        case "collection": s.collection = val; break;
        case "campaign": s.campaign = val; break;
        case "designer": s.designer = val; break;
        case "official": s.official = !val.equalsIgnoreCase("no"); break;
        case "board": s.cols = Integer.parseInt(w[0]); s.rows = Integer.parseInt(w[1]); break;
        case "banners": { java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)").matcher(w[0]); if (m.find()) s.banners = Integer.parseInt(m.group(1)); else { s.banners = 6; s.problems.add("banners: " + val); } break; }
        case "side": {
          Side sd = Side.valueOf(w[0]);
          s.sideName.put(sd, w[1].replace('_', ' '));
          for (int i = 2; i < w.length; i++) {
            if (w[i].startsWith("cards=")) s.cards.put(sd, Integer.parseInt(w[i].substring(6)));
            else if (w[i].equals("first")) s.first = sd;
            else if (w[i].startsWith("commander=")) s.commander.put(sd, w[i].substring(10).replace('_', ' '));
            else if (w[i].startsWith("colour=")) s.colour.put(sd, w[i].substring(7));
            else if (w[i].startsWith("art=")) s.art.put(sd, w[i].substring(4));
            else if (w[i].startsWith("tokens=")) s.tokens.put(sd, Integer.parseInt(w[i].substring(7)));
            else if (w[i].startsWith("sheet=")) s.sheet.put(sd, w[i].substring(6));
          }
          break;
        }
        case "terrain": {
          Terrain t = Terrain.valueOf(w[0]);
          for (int i = 1; i < w.length; i++) s.terrain.put(Board.parse(w[i]), t);
          break;
        }
        case "river": s.riverTiles.put(Board.parse(w[0]), new String[] { w[1], w.length > 2 ? w[2] : "0" }); break;
        case "tile": s.tiles.put(Board.parse(w[0]), new String[] { w[1], w.length > 2 ? w[2] : "0" }); break;
        case "rampart": s.ramparts.put(Board.parse(w[0]), new ArrayList<>(Arrays.asList(w).subList(1, w.length))); break;
        case "label": { int sp = val.indexOf(' '); s.labels.put(Board.parse(val.substring(0, sp)), val.substring(sp + 1).trim()); break; }
        case "unit": {
          UnitDef u = new UnitDef(); u.side = Side.valueOf(w[0]); u.kind = Kind.valueOf(w[1]); u.hex = w[2].equals("off") ? null : Board.parse(w[2]); u.blocks = u.kind.blocks;
          for (int i = 3; i < w.length; i++) {
            if (w[i].startsWith("art=")) u.art = w[i].substring(4);
            else if (w[i].startsWith("blocks=")) u.blocks = Integer.parseInt(w[i].substring(7));
            else if (w[i].startsWith("special=")) u.special = w[i].substring(8).replace('_', ' ');
            else if (w[i].equals("nr")) u.noRanged = true;
            else if (w[i].equals("bow")) u.bow = true;
            else if (w[i].equals("relic")) { u.relic = true; if (u.blocks == u.kind.blocks) u.blocks = 5; }
            else if (w[i].startsWith("reserve=")) u.reserve = w[i].substring(8);
            else if (w[i].startsWith("mark=")) u.mark = w[i].substring(5);
            else if (w[i].startsWith("worth=")) u.worth = Integer.parseInt(w[i].substring(6));
          }
          s.units.add(u);
          break;
        }
        case "leader": {
          LeaderDef l = new LeaderDef(); l.side = Side.valueOf(w[0]); l.name = w[1].replace('_', ' '); l.hex = w[2].equals("off") ? null : Board.parse(w[2]);
          for (int i = 3; i < w.length; i++) { if (w[i].startsWith("art=")) l.art = w[i].substring(4); else if (w[i].startsWith("reserve=")) l.reserve = w[i].substring(8); else if (w[i].equals("royal")) l.royal = true; else if (w[i].equals("queen")) l.queen = true; else if (w[i].startsWith("mark=")) l.mark = w[i].substring(5); else if (w[i].startsWith("worth=")) l.worth = Integer.parseInt(w[i].substring(6)); else if (w[i].equals("family")) l.family = true; else if (w[i].equals("cardloss")) l.cardLoss = true; }
          s.leaders.add(l);
          break;
        }
        case "option": s.options.addAll(Arrays.asList(w)); break;
        case "impassable": for (String x : w) s.impassable.add(Board.parse(x)); break;
        case "handgrow": s.handGrow.put(Side.valueOf(w[0]), Integer.parseInt(w[1])); if (w.length > 2 && w[2].startsWith("after=")) s.handGrowAfter.put(Side.valueOf(w[0]), Integer.parseInt(w[2].substring(6))); break;
        case "handloss": s.handLoss.put(Side.valueOf(w[0]), new int[] { Integer.parseInt(w[1]), w.length > 2 && w[2].startsWith("after=") ? Integer.parseInt(w[2].substring(6)) : 1 }); break;
        case "startcard": { List<Card> l = s.startCards.computeIfAbsent(Side.valueOf(w[0]), kk -> new ArrayList<>()); for (int i = 1; i < w.length; i++) l.add(Card.valueOf(w[i])); break; }
        case "nocards": for (String x : w) s.noCards.add(Card.valueOf(x)); break;
        case "startbanners": s.startBanners.put(Side.valueOf(w[0]), Integer.parseInt(w[1])); break;
        case "bannermarker": { Side sd = Side.valueOf(w[0]); for (int i = 1; i < w.length; i++) s.bannerMarkers.put(Board.parse(w[i]), sd); break; }
        case "handmin": s.handMin.put(Side.valueOf(w[0]), Integer.parseInt(w[1])); break;
        case "bannercards": s.bannerCards.put(Side.valueOf(w[0]), new int[] { Integer.parseInt(w[1]), Integer.parseInt(w[2]) }); break;
        case "losewith": s.loseWith.put(Side.valueOf(w[0]), val.substring(val.indexOf(' ') + 1).replace('_', ' ')); break;
        case "exit": {
          Exit x = new Exit(); x.side = Side.valueOf(w[0]);
          for (int i = 1; i < w.length; i++) {
            if (w[i].startsWith("banners=")) x.banners = Integer.parseInt(w[i].substring(8));
            else if (w[i].startsWith("kinds=")) for (String kk : w[i].substring(6).split(",")) x.kinds.add(Kind.valueOf(kk));
            else if (w[i].equals("start")) x.start = true; else if (w[i].equals("own")) x.own = true; else if (w[i].equals("clear")) x.clear = true;
            else if (w[i].equals("leaders")) x.leaders = true; else if (w[i].equals("relic")) x.relic = true;
            else if (w[i].startsWith("hexes=")) { for (String h : w[i].substring(6).split(";")) x.hexes.add(Board.parse(h)); }
            else if (w[i].startsWith("with=")) x.with = w[i].substring(5);
            else if (w[i].startsWith("once=")) x.once = Integer.parseInt(w[i].substring(5));   // JB01: one banner, once, when N units have left this way
            else for (String f : w[i].split(",")) x.flanks.add(Flank.valueOf(f));
          }
          s.exits.add(x); break;
        }
        case "capture": { Capture c = new Capture(); c.side = Side.valueOf(w[0]); c.terrain = Terrain.valueOf(w[1]); if (w.length > 2) c.banners = Integer.parseInt(w[2]); s.captures.add(c); break; }
        case "reserve": case "reinforce": {
          Reserve r = new Reserve(); r.group = w[0]; r.side = Side.valueOf(w[1]);
          for (int i = 2; i < w.length; i++) {
            if (w[i].startsWith("after=")) r.afterTurns = Integer.parseInt(w[i].substring(6));
            else if (w[i].startsWith("banners=")) r.atBanners = Integer.parseInt(w[i].substring(8));
            else if (w[i].startsWith("lead=")) r.lead = Integer.parseInt(w[i].substring(5));
            else if (w[i].startsWith("flank=")) r.flank = Flank.valueOf(w[i].substring(6));
            else if (w[i].startsWith("enter=")) for (String h : w[i].substring(6).split(";")) r.enter.add(Board.parse(h));
            else if (w[i].startsWith("turn=")) r.turn = Integer.parseInt(w[i].substring(5));   // MS02: placed at the start of the side's turn N
            else if (w[i].equals("reverse")) r.reverse = true;   // MS02: retreats toward the enemy baseline
            else if (w[i].equals("single")) r.single = true;
            else if (w[i].equals("discard")) r.discard = true;
            else if (w[i].equals("token")) r.token = true;   // JB06: calling it costs an Inspired Action token
            else if (w[i].equals("sectioned")) r.sectioned = true;   // JB06: only onto entry hexes in the card's sections
            else if (w[i].equals("free")) r.free = true;   // JB06: placing it costs no movement
            else if (w[i].equals("section")) { for (Card c : Card.values()) if (c.section()) r.cards.add(c); }   // Wakefield: called once by discarding one of its cards with the card played
            else for (String c : w[i].split(",")) r.cards.add(Card.valueOf(c));
          }
          if (key.equals("reinforce") && r.atBanners == 0 && r.lead == 0) r.atBanners = 1;
          s.reserves.add(r); break;
        }
        case "flagzone": { Side sd = Side.valueOf(w[0]); for (int i = 1; i < w.length; i++) s.flagZone.put(Board.parse(w[i]), sd); break; }
        case "rule": s.specialRules.add(val); break;
        case "tags": s.ruleTags = val; break;   // tags: commandsandcolors.net's special-rule tags, as its catalogue lists them
        case "faq": {   // faq: author | date | text (the date may be empty): a ruling on this scenario, shown after its special rules
          String[] p = val.split("\\|", 3);
          if (p.length == 3) s.faqs.add(new String[] { p[0].trim(), p[1].trim(), p[2].trim() }); else s.faqs.add(new String[] { "", "", val.trim() });
          break;
        }
        case "skirmish": s.skirmish.put(Side.valueOf(w[0]), w[1]); break;   // JB06: the running skirmish die (faces LMHEFS that free Close Combat)
        case "onceat": {   // JB06: a banner, once, when the side starts its turn with N units (mounted) in (or next to) the hexes, none next to an enemy (clear)
          Once o = new Once(); o.side = Side.valueOf(w[0]); o.n = Integer.parseInt(w[1]);
          for (int i = 2; i < w.length; i++) {
            if (w[i].startsWith("hexes=")) { for (String h : w[i].substring(6).split(";")) o.hexes.add(Board.parse(h)); }
            else if (w[i].startsWith("rows=")) { for (String r : w[i].substring(5).split(",")) o.rows.add(Integer.parseInt(r)); }
            else if (w[i].startsWith("name=")) o.name = w[i].substring(5).replace('_', ' ');
            else if (w[i].equals("adj")) o.adj = true; else if (w[i].equals("mounted")) o.mounted = true; else if (w[i].equals("clear")) o.clear = true;
            else if (w[i].equals("moved")) o.moved = true;   // JB04: scored when an ordered unit ends its move there
          }
          s.onces.add(o); break;
        }
        case "panicat": s.panicAt.put(Side.valueOf(w[0]), Integer.parseInt(w[1])); break;   // JB02
        case "panicwhile": s.panicWhile.put(Side.valueOf(w[0]), w[1]); break;   // JB04: Retreat & Panic while the enemy leader with that mark lives
        case "zone": { Set<Hex> z = s.zones.computeIfAbsent(w[0], x -> new LinkedHashSet<>()); for (int i = 1; i < w.length; i++) z.add(Board.parse(w[i])); break; }   // JB04: named hex groups
        case "enforcer": { Enforcer e = new Enforcer(); e.side = Side.valueOf(w[0]); e.faces = w[1]; e.mark = w[2];
          for (int i = 3; i < w.length; i++) if (w[i].startsWith("exclude=")) e.exclude = w[i].substring(8);
          s.enforcer = e; break; }   // JB04: the Sudanese
        case "sailors": { Sailors x = new Sailors(); x.side = Side.valueOf(w[0]); x.group = w[1]; x.mark = w[2]; x.faces = w[3]; s.sailors = x; break; }   // JB04: the Genoese
        case "rally": { Side rs = Side.valueOf(w[0]); for (int i = 1; i < w.length; i++) s.rally.computeIfAbsent(rs, x -> new ArrayList<>()).add(Board.parse(w[i])); break; }   // 2C04
        case "caltrops": { Side cs = Side.valueOf(w[0]); for (int i = 1; i < w.length; i++) s.caltrops.put(Board.parse(w[i]), cs); break; }   // MS07: the Wadi stream
        case "hold": { Hold h = new Hold(); h.banners = Integer.parseInt(w[0]); for (int i = 1; i < w.length; i++) { if (w[i].startsWith("side=")) h.side = Side.valueOf(w[i].substring(5)); else if (w[i].equals("instant")) h.instant = true; else if (w[i].equals("keep")) h.keep = true; else if (w[i].equals("all")) h.all = true; else h.hexes.add(Board.parse(w[i])); } s.holds.add(h); break; }
        case "treachery": {   // Wars of the Roses: treachery A remove|switch trigger=...; see Treachery
          Treachery t = new Treachery(); t.group = w[0]; t.effect = w[1];
          for (int i = 2; i < w.length; i++) {
            String x = w[i];
            if (x.startsWith("move=")) { t.trigger = "move"; t.by = Side.valueOf(x.substring(5)); }
            else if (x.startsWith("elim=")) { t.trigger = "elim"; t.by = Side.valueOf(x.substring(5)); }
            else if (x.startsWith("camp=")) { t.trigger = "camp"; t.by = Side.valueOf(x.substring(5)); }
            else if (x.startsWith("hexes=")) for (String h : x.substring(6).split(";")) t.hexes.add(Board.parse(h));
            else if (x.startsWith("dice=")) t.dice = Integer.parseInt(x.substring(5));
            else if (x.startsWith("on=")) t.on = x.substring(3);
            else if (x.startsWith("name=")) t.name = x.substring(5).replace('_', ' ');
          }
          s.treacheries.add(t); break;
        }
        case "noble": {   // Wars of the Roses (Bosworth): noble A dice=3,1 (TOP's dice, BOTTOM's dice) name=T._Stanley
          Noble n = new Noble(); n.group = w[0];
          for (int i = 1; i < w.length; i++) {
            if (w[i].startsWith("dice=")) { String[] d = w[i].substring(5).split(","); n.dice.put(Side.TOP, Integer.parseInt(d[0])); n.dice.put(Side.BOTTOM, Integer.parseInt(d[1])); }
            else if (w[i].startsWith("name=")) n.name = w[i].substring(5).replace('_', ' ');
          }
          s.nobles.add(n); break;
        }
        case "owner": { Side sd = Side.valueOf(w[0]); for (int i = 1; i < w.length; i++) s.owners.put(Board.parse(w[i]), sd); break; }
        default: break;   // unknown keys are kept in the source only (forward compatible)
      }
    }
    for (Side sd : Side.values()) { s.cards.putIfAbsent(sd, 5); s.sideName.putIfAbsent(sd, sd.name()); s.tokens.putIfAbsent(sd, 0); s.sheet.putIfAbsent(sd, sd == Side.TOP ? "SAS" : "BYZ"); }
    Set<Hex> seen = new HashSet<>(), wagons = new HashSet<>();
    for (UnitDef u : s.units) {
      if (u.hex == null) { if ((u.reserve == null || s.reserve(u.reserve) == null) && !("WOODS".equals(u.reserve) && s.options.contains("WOODS_AMBUSH:" + u.side))) s.problems.add("unit off the battlefield without a reserve rule"); continue; }
      Terrain t = s.terrain.get(u.hex);
      if (t != null && t.impassable() && !(t == Terrain.CITY_WALL && (s.options.contains("WALLS_AS_FORDABLE") || s.options.contains("SCALABLE_WALLS"))) && !(t == Terrain.RIVER && u.kind == Kind.ART && (s.options.contains("FLEET:" + u.side) || s.options.contains("FLEET:BOTH")))) s.problems.add("unit on " + t + " at " + u.hex);
      if (s.impassable.contains(u.hex)) s.problems.add("unit on an impassable hex at " + u.hex);
      if (!(u.kind == Kind.WAGON ? wagons : seen).add(u.hex)) s.problems.add("two units at " + u.hex);   // 2C05: a wagon shares a unit's hex
    }
    return s;
  }

  /** Hold objectives: a group of hexes worth banners to the side holding it at the start of a turn (008, 011); with a
   *  side, only that side scores it (Wars of the Roses temporary objectives: "while a Lancastrian unit remains on it"). */
  /** MS07 Horse Caltrops: hexes where that side's cavalry rolls 2 dice on entering, a block lost per sword. */
  public final Map<Hex, Side> caltrops = new HashMap<>();
  /** 2C04 Rally Points: that side retreats, feigns and evades toward its closest rally point (each step nearer to it). */
  public final Map<Side, List<Hex>> rally = new EnumMap<>(Side.class);
  /** JB02 (panicat: SIDE N): that side is under Retreat & Panic once the enemy holds N banners. */
  public final Map<Side, Integer> panicAt = new EnumMap<>(Side.class);
  /** JB06 (skirmish: SIDE faces): at the start of the side's turn one die; any other face and only one of its units may
   *  start a Close Combat that turn. */
  public final Map<Side, String> skirmish = new EnumMap<>(Side.class);
  /** JB06 (onceat:): special banners scored once. */
  public static final class Once { public Side side; public int n; public final Set<Hex> hexes = new LinkedHashSet<>(); public final Set<Integer> rows = new TreeSet<>(); public boolean adj, mounted, clear, moved; public String name = ""; }
  public final List<Once> onces = new ArrayList<>();
  /** JB04 (panicwhile: SIDE MARK): that side is under Retreat & Panic while the enemy leader with that mark is not eliminated. */
  public final Map<Side, String> panicWhile = new EnumMap<>(Side.class);
  /** JB04 (zone: NAME hexes): named groups of hexes the scenario's special rules speak of (TOWN, CITADEL, GAP, JAFFA). */
  public final Map<String, Set<Hex>> zones = new LinkedHashMap<>();
  /** JB04 (enforcer: SIDE faces MARK [exclude=MARK]): at the end of the side's turn a die; on those faces it takes one enemy
   *  unit with that mark, moves it a hex and makes it strike a neighbouring unit of its own army (Jaffa.Enforcer). */
  public static final class Enforcer { public Side side; public String faces, mark, exclude; }
  public Enforcer enforcer;
  /** JB04 (sailors: SIDE GROUP MARK faces): the leader with that mark may rally the reserve group (Jaffa.sailors). */
  public static final class Sailors { public Side side; public String group, mark, faces; }
  public Sailors sailors;
  public static final class Hold { public int banners; public Side side; public boolean instant, keep, all; public final List<Hex> hexes = new ArrayList<>(); }
  /**
   * Wars of the Roses treachery: the units with marker {@code group} leave the battle (remove; no banners) or change sides
   * (switch), when a roll of {@code dice} dice shows {@code on} (COLOUR: any coloured symbol; FLAG; SWORD). Triggers:
   * move=SIDE a unit of that side ends a move next to one of the hexes (Northampton, Lord Grey); elim=SIDE a unit of that
   * side is eliminated (Mortimer's Cross, the mercenaries); camp=SIDE a unit of that side enters a camp hex (Second St
   * Albans, Lovelace). It happens once.
   */
  public static final class Treachery { public String group, effect, trigger, name, on = "COLOUR"; public Side by; public int dice = 1; public final List<Hex> hexes = new ArrayList<>(); }
  public final List<Treachery> treacheries = new ArrayList<>();
  /** Wars of the Roses (Bosworth): a noble whose marked troops wait until a roll makes him declare for one side. */
  public static final class Noble { public String group, name; public final EnumMap<Side, Integer> dice = new EnumMap<>(Side.class); }
  public final List<Noble> nobles = new ArrayList<>();
  public Noble noble(String g) { for (Noble n : nobles) if (n.group.equals(g)) return n; return null; }
  public final List<Hold> holds = new ArrayList<>();
  public Board buildBoard() {
    Board b = new Board(cols, rows);
    boolean ford = options.contains("FORDABLE_RIVERS"), rugged = options.contains("HILLS_AS_BROKEN"), walls = options.contains("WALLS_AS_FORDABLE");
    for (Map.Entry<Hex, Terrain> e : terrain.entrySet()) {
      Terrain t = ford && e.getValue() == Terrain.RIVER ? Terrain.FORDABLE_RIVER : e.getValue();
      if (walls && t == Terrain.CITY_WALL) t = Terrain.FORDABLE_RIVER;   // WotR01: the town's buildings play as fordable river
      if (rugged && t == Terrain.HILL) { t = Terrain.BROKEN; b.blockSight(e.getKey()); }   // 117-120: rugged hills are broken ground that blocks sight
      b.setTerrain(e.getKey(), t);
    }
    for (Map.Entry<Hex, String> e : labels.entrySet()) b.setLabel(e.getKey(), e.getValue());
    for (Hex h : impassable) b.block(h);
    for (Map.Entry<Hex, Side> e : owners.entrySet()) b.setOwner(e.getKey(), e.getValue());
    for (Map.Entry<Hex, List<String>> e : ramparts.entrySet()) for (String d : e.getValue()) { Hex n = Board.step(e.getKey(), d); if (n != null) b.addRampart(e.getKey(), n); }
    return b;
  }
  public boolean option(String o) { return options.contains(o); }
  /** A per-side scenario rule, written "NAME:SIDE" (e.g. PANIC:TOP, FEIGN:BOTTOM). */
  public boolean option(String o, Side s) { return options.contains(o + ":" + s) || options.contains(o + ":BOTH"); }
  /** Expansion #1 era rules: light cavalry hit on swords, no cavalry superior stature. */
  public boolean crusadesEra() { return options.contains("CRUSADES"); }
}
