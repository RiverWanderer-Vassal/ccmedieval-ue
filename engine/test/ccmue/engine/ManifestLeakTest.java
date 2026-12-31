// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;

/**
 * The card manifest tells a viewer nothing they cannot see (Mark 31 Dec 2026, 18:40; core v0.212.1 ManifestPrivacy, register
 * manifest.private). Bot games in every ready scenario, and solo games (Command Display and Power of Three); every few
 * steps, for every viewer, core's {@link ccue.ui.ManifestPrivacy#check}: no card in more places than the viewer knows of
 * (worked out here from the game's state by the rule on known cards, not by the manifest's code), and the same list to
 * the character when the cards the viewer can't know (the draw deck, the hands it can't see, face-down display cards)
 * are dealt differently. The manifest lists hands by the screen's own face-up rule (GamePanel.faceUp).
 *
 * Viewers: either player alone (an online or by-email seat), an observer, one person playing both sides with hands hidden
 * and with both hands shown, and pass and play (only the side to decide). Reshuffles happen in these games (counted).
 *
 *   java -cp <classes> ccmue.engine.ManifestLeakTest [--every 3] [--scen all|code,...]
 */
public final class ManifestLeakTest {
  /** A viewer: the seats played here, the pass-and-play and solo-show settings. */
  static final class Viewer {
    final String name; final Predicate<Side> canAct; final boolean passPlay, soloShow;
    Viewer(String n, Predicate<Side> c, boolean pp, boolean ss) { name = n; canAct = c; passPlay = pp; soloShow = ss; }
    /** The side whose turn it is, or that has to decide now. */
    static Side toDecide(Game g) { Decision d = g.decision(); return d != null && d.side != null ? d.side : g.active(); }
    Predicate<Side> seen(Game g) { return s -> ccmue.ui.GamePanel.faceUp(g, s, null, canAct, passPlay, passPlay && s == toDecide(g), soloShow); }
    /** The hands this viewer knows, by the rule on known cards (not by the screen's code). */
    boolean knows(Game g, Side s) {
      if (!canAct.test(s)) return false;
      if (passPlay) return s == toDecide(g);
      if (!(canAct.test(Side.TOP) && canAct.test(Side.BOTTOM)) || soloShow) return true;
      Decision d = g.decision();
      if (d != null && d.side != null) return d.side == s && d.kind != Decision.Kind.RESPOND;
      return g.active() == s;
    }
  }
  static final List<Viewer> VIEWERS = Arrays.asList(
      new Viewer("bottom player", s -> s == Side.BOTTOM, false, false), new Viewer("top player", s -> s == Side.TOP, false, false),
      new Viewer("observer", s -> false, false, false), new Viewer("both sides, hands hidden", s -> true, false, false),
      new Viewer("both sides, hands shown", s -> true, false, true), new Viewer("pass and play", s -> true, true, false));

  public static void main(String[] a) throws Exception {
    int every = 3; String scen = "all";
    for (int i = 0; i < a.length; i++) { if (a[i].equals("--every")) every = Integer.parseInt(a[++i]); else if (a[i].equals("--scen")) scen = a[++i]; }
    Set<String> want = scen.equals("all") ? null : new HashSet<>(Arrays.asList(scen.split(",")));
    List<Path> files = new ArrayList<>();
    try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get("engine/src/ccmue/scenarios"), "*.txt")) { for (Path p : ds) if (!p.getFileName().toString().contains(".notes")) files.add(p); }
    Collections.sort(files);
    int[] tally = new int[4];   // games, checks, reshuffles, problems
    int solo = 0;
    for (Path f : files) {
      Scenario sc; try { sc = Scenario.parse(new String(Files.readAllBytes(f), "UTF-8")); } catch (RuntimeException e) { continue; }
      if (want != null && !want.contains(sc.code)) continue;
      if (!sc.ready()) continue;
      play(sc, new TreeSet<>(), every, tally);
      if (solo < 12) for (String mode : new String[] { "SOLO:CDG", "SOLO:PO3" }) { play(sc, new TreeSet<>(Collections.singleton(mode)), every, tally); solo++; }
    }
    System.out.println("games " + tally[0] + " (solo " + solo + "), checks " + tally[1] + ", reshuffles " + tally[2] + ", problems " + tally[3]);
    if (tally[0] == 0 || tally[1] == 0 || tally[3] > 0) { System.out.println("FAIL"); System.exit(1); }
    System.out.println("ALL OK");
  }

  static void play(Scenario sc, Set<String> opts, int every, int[] tally) {
    long seed = 91L + sc.code.hashCode() + opts.hashCode();
    Game g = new Game(sc, new Random(seed));
    try { g.start(opts); } catch (RuntimeException e) { return; }
    tally[0]++;
    HeuristicBot b = new HeuristicBot(); Random r = new Random(seed * 3 + 1); RandomPlayer rp = new RandomPlayer(r);
    int step = 0, lastDisc = 0; String lastKey = null; int lastH = -1;
    while (g.phase() != Game.Phase.OVER && step++ < 4000) {
      Decision d = g.decision(); if (d == null) break;
      if (g.discard.size() < lastDisc) tally[2]++;
      lastDisc = g.discard.size();
      if (step % every == 0) for (int v = 0; v < VIEWERS.size(); v++) {
        Viewer vw = VIEWERS.get(v); final int vv = v, st = step;
        List<String> problems = ccue.ui.ManifestPrivacy.check(sc.code + (opts.isEmpty() ? "" : " " + opts) + " step " + step + " " + vw.name,
            () -> Collections.singletonList(ccmue.ui.CardManifest.deck(g, vw.seen(g))), known(g, vw),
            () -> redeal(g, vw, new Random(st * 31L + vv)), () -> undo(g));
        tally[1]++;
        for (String p : problems) { tally[3]++; if (tally[3] <= 12) System.out.println(p); }
      }
      String key = String.valueOf(d); int h = g.historySize();
      boolean again = key.equals(lastKey) && h == lastH; lastKey = key; lastH = h;
      try { g.apply(again ? rp.choose(g) : b.choose(g, r)); } catch (RuntimeException e) { }
    }
  }

  /** Card name to the copies this viewer knows of: the discard pile, the card in play, the hands (or face-up display
   *  cards) it knows. */
  static Map<String, Integer> known(Game g, Viewer vw) {
    Map<String, Integer> k = new HashMap<>();
    for (Card c : g.discard) k.merge(ccmue.ui.I18n.card(c), 1, Integer::sum);
    if (g.played() != null) k.merge(ccmue.ui.I18n.card(g.played()), 1, Integer::sum);
    for (Side s : Side.values()) {
      if (!vw.knows(g, s)) continue;
      if (cdg(g, s)) { for (List<Solo.Slotted> sl : g.solo.display.get(s)) for (Solo.Slotted x : sl) if (x.up) k.merge(ccmue.ui.I18n.card(x.card), 1, Integer::sum); }
      else for (Card c : g.hands.get(s)) k.merge(ccmue.ui.I18n.card(c), 1, Integer::sum);
    }
    return k;
  }
  static boolean cdg(Game g, Side s) { return g.solo != null && g.solo.mode == Solo.Mode.CDG && g.solo.display.get(s) != null; }

  static List<Card> deck0; static Map<Side, List<Card>> hands0; static Map<Side, List<List<Solo.Slotted>>> disp0;
  /** The cards this viewer can't know, dealt afresh (each place keeps its size). */
  static void redeal(Game g, Viewer vw, Random r) {
    deck0 = new ArrayList<>(g.deck); hands0 = new EnumMap<>(Side.class); disp0 = new EnumMap<>(Side.class);
    List<Card> pool = new ArrayList<>(g.deck);
    for (Side s : Side.values()) {
      hands0.put(s, new ArrayList<>(g.hands.get(s)));
      boolean k = vw.knows(g, s);
      if (!k) pool.addAll(g.hands.get(s));
      if (cdg(g, s)) {
        List<List<Solo.Slotted>> copy = new ArrayList<>(); for (List<Solo.Slotted> sl : g.solo.display.get(s)) copy.add(new ArrayList<>(sl)); disp0.put(s, copy);
        for (List<Solo.Slotted> sl : g.solo.display.get(s)) for (Solo.Slotted x : sl) if (!x.up || !k) pool.add(x.card);
      }
    }
    Collections.shuffle(pool, r);
    int i = 0;
    for (Side s : Side.values()) {
      boolean k = vw.knows(g, s);
      if (!k) { List<Card> h = g.hands.get(s); for (int j = 0; j < h.size(); j++) h.set(j, pool.get(i++)); }
      if (cdg(g, s)) for (List<Solo.Slotted> sl : g.solo.display.get(s)) for (int j = 0; j < sl.size(); j++) if (!sl.get(j).up || !k) sl.set(j, new Solo.Slotted(pool.get(i++), sl.get(j).up));
    }
    for (int j = 0; j < g.deck.size(); j++) g.deck.set(j, pool.get(i++));
  }
  static void undo(Game g) {
    g.deck.clear(); g.deck.addAll(deck0);
    for (Side s : Side.values()) { g.hands.get(s).clear(); g.hands.get(s).addAll(hands0.get(s)); }
    for (Map.Entry<Side, List<List<Solo.Slotted>>> e : disp0.entrySet()) { List<List<Solo.Slotted>> d = g.solo.display.get(e.getKey()); for (int j = 0; j < d.size(); j++) { d.get(j).clear(); d.get(j).addAll(e.getValue().get(j)); } }
  }
}
