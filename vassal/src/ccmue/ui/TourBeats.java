// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.Board;
import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;
import ccmue.engine.Game;
import java.util.*;
import java.util.regex.*;

/**
 * A tour step's terrain lit in step with its words (Mark, 29 Dec 2026: "the tour should be highlighting terrain features
 * in sync with the tour text - not all at once"): the features a rule names, in the order it names them, each lit on its
 * own for {@link #BEAT_MS}, then the next; after the last a short pause and round again while the step is shown. With
 * animation off, each feature in turn as Next is pressed. Possibly core (seeding.md "Tour in step with its words"): the
 * beat timing is game-neutral, the words-to-terrain list is the game's.
 */
final class TourBeats {
  static final int BEAT_MS = 1800, PAUSE_MS = 900;
  /** A feature the rule names: where its word starts in the English text, the word, and its hexes. */
  static final class Beat { final int at; final String word; final List<Hex> hexes; Beat(int at, String word, List<Hex> hexes) { this.at = at; this.word = word; this.hexes = hexes; } }

  /** Words for each kind of terrain (English rule text). */
  static final Object[][] WORDS = {
    { "fordable rivers?|fords?", EnumSet.of(Terrain.FORDABLE_RIVER) },
    { "bridges?", EnumSet.of(Terrain.BRIDGE) },
    { "rivers?|streams?|brooks?|ditch(?:es)?", EnumSet.of(Terrain.RIVER, Terrain.FORDABLE_RIVER) },
    { "city walls?|walls?|buildings?", EnumSet.of(Terrain.CITY_WALL) },
    { "gates?", EnumSet.of(Terrain.CITY_GATE) },
    { "camps?|castle", EnumSet.of(Terrain.CAMP) },
    { "hills?|ridges?", EnumSet.of(Terrain.HILL) },
    { "forests?|woods?", EnumSet.of(Terrain.FOREST) },
    { "marsh(?:es)?|bogs?", EnumSet.of(Terrain.MARSH) },
    { "lakes?|sea|water", EnumSet.of(Terrain.WATER) },
    { "broken ground|rough", EnumSet.of(Terrain.BROKEN) } };

  /** The features named in the text, in order; a word for terrain the battlefield lacks is left out. */
  @SuppressWarnings("unchecked")
  static List<Beat> beats(Game g, String english) {
    List<Beat> l = new ArrayList<>(); if (english == null) return l;
    // the battlefield's own place names first: a named river lights that whole river, not every river (from Ancients)
    Map<String, List<Hex>> places = new LinkedHashMap<>();
    for (Hex h : g.board.allHexes()) { String n = g.board.label(h); if (n != null && !n.isEmpty()) places.computeIfAbsent(n, k -> new ArrayList<>()).add(h); }
    List<int[]> taken = new ArrayList<>();
    List<Beat> named = new ArrayList<>();
    for (Map.Entry<String, List<Hex>> e : places.entrySet()) {
      String n = e.getKey().trim(); String core = n.replaceAll("(?i)^(the\\s+)?(river\\s+)?", "").replaceAll("(?i)\\s+(river|stream|brook)$", "");
      if (core.length() < 3) continue;
      Matcher pm = Pattern.compile("\\b" + Pattern.quote(core) + "(\\s+(river|stream|brook))?\\b", Pattern.CASE_INSENSITIVE).matcher(english);
      if (!pm.find()) continue;
      List<Hex> hs = new ArrayList<>(e.getValue());
      boolean river = false; for (Hex h : hs) river |= isRiver(g.board.terrain(h));
      if (river) hs = riverFrom(g.board, hs);
      named.add(new Beat(pm.start(), pm.group(), hs)); taken.add(new int[] { pm.start(), pm.end() });
    }
    StringBuilder alt = new StringBuilder(); for (Object[] w : WORDS) { if (alt.length() > 0) alt.append('|'); alt.append('(').append(w[0]).append(')'); }
    Matcher m = Pattern.compile("\\b(?:" + alt + ")\\b", Pattern.CASE_INSENSITIVE).matcher(english);
    while (m.find()) {
      boolean inName = false; for (int[] t : taken) if (m.start() < t[1] && m.end() > t[0]) inName = true;
      if (inName) continue;   // "the Utus River": the named river, already a beat
      int k = 0; for (int i = 1; i <= WORDS.length; i++) if (m.group(i) != null) { k = i - 1; break; }
      Set<Terrain> ts = (Set<Terrain>) WORDS[k][1];
      List<Hex> hs = new ArrayList<>(); for (Hex h : g.board.allHexes()) if (ts.contains(g.board.terrain(h))) hs.add(h);
      if (hs.isEmpty()) continue;
      l.add(new Beat(m.start(), m.group(), hs));
    }
    l.addAll(named);
    l.sort(Comparator.comparingInt(x -> x.at));
    List<Beat> out = new ArrayList<>();
    for (Beat x : l) if (out.isEmpty() || !out.get(out.size() - 1).hexes.equals(x.hexes)) out.add(x);   // the same feature named again straight after
    return out;
  }
  static boolean isRiver(Terrain t) { return t == Terrain.RIVER || t == Terrain.FORDABLE_RIVER; }
  /** The river hexes joined to these. */
  static List<Hex> riverFrom(Board b, List<Hex> start) {
    LinkedHashSet<Hex> seen = new LinkedHashSet<>(); Deque<Hex> q = new ArrayDeque<>();
    for (Hex h : start) if (isRiver(b.terrain(h)) && seen.add(h)) q.add(h);
    // the river runs on under its bridges (they join it, but are lit only when a rule names them)
    while (!q.isEmpty()) { Hex h = q.poll(); for (Hex n : b.neighbours(h)) if ((isRiver(b.terrain(n)) || b.terrain(n) == Terrain.BRIDGE) && seen.add(n)) q.add(n); }
    for (Hex h : start) seen.add(h);
    List<Hex> out = new ArrayList<>(); for (Hex h : seen) if (b.terrain(h) != Terrain.BRIDGE || start.contains(h)) out.add(h);
    return out;
  }

  private List<Beat> beats = Collections.emptyList(); private String key; private long at; private int manual;
  private final Runnable repaint; private final javax.swing.Timer timer;
  TourBeats(Runnable repaint) { this.repaint = repaint; timer = new javax.swing.Timer(60, e -> tick()); }
  static boolean animated() { return ViewOptions.on(ViewOptions.Opt.ANIMATION); }

  /** The step on show (each refresh): a new one starts at its first feature. */
  void show(String stepKey, List<Beat> b) {
    if (stepKey.equals(key)) return;
    key = stepKey; beats = b; at = ccue.show.Clock.now(); manual = 0;
    if (b.size() > 1 && animated()) timer.start(); else timer.stop();
  }
  void stop() { key = null; beats = Collections.emptyList(); timer.stop(); forced = -1; }
  /** A film's frame: the step's features with the i-th lit (no timer). */
  private int forced = -1;
  void force(String stepKey, List<Beat> b, int i) { timer.stop(); key = stepKey; beats = b; forced = i; }
  /** The feature lit now (-1: none, in the pause between rounds). */
  int current() {
    if (beats.isEmpty()) return -1;
    if (forced >= 0) return Math.min(forced, beats.size() - 1);
    if (beats.size() == 1) return 0;
    if (!animated()) return Math.min(manual, beats.size() - 1);
    long t = (ccue.show.Clock.now() - at) % ((long) BEAT_MS * beats.size() + PAUSE_MS);
    return t >= (long) BEAT_MS * beats.size() ? -1 : (int) (t / BEAT_MS);
  }
  /** Without animation: Next shows the step's next feature first; false when there is none left. */
  boolean nextBeat() { if (animated() || manual >= beats.size() - 1) return false; manual++; repaint.run(); return true; }
  List<Hex> hexes() { int i = current(); return i < 0 ? Collections.emptyList() : beats.get(i).hexes; }
  /** The word being lit, for the text's emphasis (null: none). */
  String word() { int i = current(); return i < 0 || beats.size() < 2 ? null : beats.get(i).word; }
  private int last = -2;
  private void tick() { int c = current(); if (c != last) { last = c; repaint.run(); } }
}
