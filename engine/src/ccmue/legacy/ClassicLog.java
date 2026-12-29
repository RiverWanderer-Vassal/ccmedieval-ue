// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.legacy;

import ccue.vlog.LegacyPiece;
import ccue.vlog.OffsetGrid;
import ccue.vlog.SavedGame;
import ccue.vlog.Seq;
import ccue.vlog.Traits;
import java.util.*;
import java.util.regex.*;

/**
 * A log of the classic Commands &amp; Colors: Medieval Vassal module (1.9 to 2.2; core "classic logs import and film",
 * ported from CCA's V4Log: the classic Medieval module is built as CCA's v4.3, with the same markers, block counts and
 * reports), read without that module: the battlefield at the start of the
 * log, then every logged step as a list of events (a piece moved, a piece's state changed, a piece added or removed,
 * a chat line), in the order the log made them. Each logged step keeps its number ({@link Ev#step}): the events of one
 * player's click belong together. ClassicReplay turns these into a Medieval UE game.
 */
public final class ClassicLog {
  /** The classic module's battlefield (1.9 to 2.2): 13 x 11 hexes, odd rows from x 96, even rows from x 164, 133.5
   *  apart; row 1 at y 145, rows 115.5 apart (read from the pieces' places in six real logs, 29 Dec 2026). */
  public static final OffsetGrid STANDARD = new OffsetGrid(96, 164, 133.5, 145, 115.5);
  /** The v4 module's EPIC battlefield: 26 x 9 (the same hex size, its own origin). */
  public static final OffsetGrid EPIC = new OffsetGrid(111, 177, 132.5, 299, 116.5);
  public static final String MAIN = "Main Map";

  /** A piece of the log: a unit, a leader, a card, a marker or a terrain tile. */
  public static final class Piece {
    public final String id, type, name;
    public String state, map; public int x, y;
    Piece(LegacyPiece p) { id = p.id; type = p.type; name = p.name; state = p.state; map = p.map; x = p.x; y = p.y; }
    Piece(String id, String type, String state) { this(new LegacyPiece0(id, type, state).p); }
    /** A trait's state (the first trait whose type starts with prefix), or null. */
    public String trait(String prefix) { return Traits.get(type, state, prefix); }
    public String mark(String name) { return trait("mark;" + name); }
    /** Unit, leader, terrain..., the module's own "Type" marker. */
    public String kind() { String k = mark("Type"); return k == null ? "" : k; }
    /** The unit's blocks (its Figures property), or -1. */
    public int figures() { return num(trait("PROP;Figures")); }
    /** The combat marker: 0 none, 1 target, 2 attacker, 3 no battle (battled), 4 stand, 5 evade. */
    public int marker() { return num(trait("PROP;MarkerLevel")); }
    /** Marked as ordered ("Mark piece as moved"). */
    public boolean ordered() { String s = trait("markmoved;"); return s != null && s.startsWith("true"); }
    void place(String map, int x, int y) { this.map = map; this.x = x; this.y = y; }
    void restate(String s) {
      state = s; String[] b = Traits.base(type, s); String[] f = b[1].split(";", -1);
      if (f.length > 2) { try { map = f[0]; x = Integer.parseInt(f[1].trim()); y = Integer.parseInt(f[2].trim()); } catch (NumberFormatException e) { } }
    }
    @Override public String toString() { return name + "#" + id; }
  }
  /** LegacyPiece's constructor is package-private: one made through its reader. */
  private static final class LegacyPiece0 {
    final LegacyPiece p;
    LegacyPiece0(String id, String type, String state) { p = LegacyPiece.all(Collections.singletonList(Seq.join('/', "+", id, type, state))).get(0); }
  }
  static int num(String s) { if (s == null) return -1; try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return -1; } }

  public enum Kind { CHAT, MOVE, STATE, ADD, REMOVE, PROP }
  /** One event of the log. */
  public static final class Ev {
    public final Kind kind; public final int step; public final String id, text;
    public String map, fromMap; public int x, y, fx, fy;
    /** STATE: the piece's state before and after. */
    public String before, after;
    Ev(Kind k, int step, String id, String text) { this.kind = k; this.step = step; this.id = id; this.text = text; }
    @Override public String toString() {
      switch (kind) {
        case CHAT: return step + " CHAT " + text;
        case MOVE: return step + " MOVE " + id + " " + fromMap + "(" + fx + "," + fy + ") -> " + map + "(" + x + "," + y + ")";
        case PROP: return step + " PROP " + id + " = " + text;
        default: return step + " " + kind + " " + id + (text == null ? "" : " " + text);
      }
    }
  }

  public final Map<String, Piece> pieces = new LinkedHashMap<>();
  /** The pieces at the start of the log (their state then). */
  public final Map<String, Piece> start = new LinkedHashMap<>();
  public final List<Ev> events = new ArrayList<>();
  public String moduleName = "", moduleVersion = "", title = "";
  public boolean epic;

  /** A v4 log (or save: no events then). */
  public static ClassicLog read(byte[] file) throws java.io.IOException {
    ClassicLog l = new ClassicLog();
    byte[] md = SavedGame.entry(file, "moduledata");
    if (md != null) {
      String m = new String(md, java.nio.charset.StandardCharsets.UTF_8);
      l.moduleName = tag(m, "name"); l.moduleVersion = tag(m, "version");
    }
    List<String> top = SavedGame.entries(SavedGame.text(file));
    List<String> setup = new ArrayList<>(); int i = 0;
    for (; i < top.size(); i++) { String e = top.get(i); SavedGame.flatten(e, setup); if (e.equals("end_save")) { i++; break; } }
    for (LegacyPiece p : LegacyPiece.all(setup)) { Piece q = new Piece(p); l.pieces.put(q.id, q); l.start.put(q.id, new Piece(p)); }
    for (Piece p : l.pieces.values()) if (p.name.equals("Scenario")) for (String s : labels(p)) if (!s.isEmpty() && l.title.isEmpty()) l.title = clean(s);
    l.epic = false;   // the classic Medieval module has no Epic battlefield
    int step = 0;
    for (; i < top.size(); i++) {
      String e = top.get(i); if (!e.startsWith("LOG\t")) continue;
      step++;
      List<String> sub = new ArrayList<>(); SavedGame.flatten(e.substring(4), sub);
      for (String c : sub) l.event(step, c);
    }
    return l;
  }
  static String tag(String xml, String t) { Matcher m = Pattern.compile("<" + t + ">([^<]*)</" + t + ">").matcher(xml); return m.find() ? m.group(1).replace("&amp;", "&") : ""; }
  static List<String> labels(Piece p) {
    List<String> out = new ArrayList<>(); List<String> t = Traits.chain(p.type), s = Traits.chain(p.state);
    for (int k = 0; k < t.size(); k++) if (t.get(k).startsWith("label;") && k < s.size()) out.add(s.get(k));
    return out;
  }
  static boolean isEpic(ClassicLog l) {
    int std = 0, epic = 0;
    for (Piece p : l.pieces.values()) {
      if (!MAIN.equals(p.map) || !"unit".equals(p.kind())) continue;
      if (Math.abs((p.y - 141) - 116 * Math.round((p.y - 141) / 116.0)) <= 3) std++;
      if (Math.abs((p.y - 299) - 116.5 * Math.round((p.y - 299) / 116.5)) <= 4) epic++;
    }
    return epic > std;
  }

  void event(int step, String c) {
    if (c.startsWith("LOG\t")) { List<String> sub = new ArrayList<>(); SavedGame.flatten(c.substring(4), sub); for (String x : sub) event(step, x); return; }   // a compound step's own steps are logged again inside it
    if (c.startsWith("CHAT")) {
      String raw = c.substring(4);
      // a player's own line ("<Mark> - hello"): its writer kept as "‹Mark› - hello" (the tags are stripped below)
      java.util.regex.Matcher said = java.util.regex.Pattern.compile("^<([^<>]+)> - ").matcher(raw);
      String t = said.find() ? "\u2039" + said.group(1) + "\u203a - " + clean(raw.substring(said.end())) : clean(raw);
      if (!t.isEmpty()) events.add(new Ev(Kind.CHAT, step, null, t)); return;
    }
    if (c.startsWith("M/")) {
      List<String> f = Seq.split(c, '/'); if (f.size() < 9) return;
      Ev v = new Ev(Kind.MOVE, step, f.get(1), null);
      v.map = f.get(2); v.x = num(f.get(3)); v.y = num(f.get(4)); v.fromMap = f.get(6); v.fx = num(f.get(7)); v.fy = num(f.get(8));
      Piece p = pieces.get(v.id); if (p != null) p.place(v.map, v.x, v.y);
      events.add(v); return;
    }
    if (c.startsWith("D/")) {
      List<String> f = Seq.split(c, '/'); if (f.size() < 3) return;
      Piece p = pieces.get(f.get(1)); if (p == null) return;
      Ev v = new Ev(Kind.STATE, step, p.id, null); v.before = p.state; v.after = f.get(2);
      p.restate(f.get(2)); events.add(v); return;
    }
    if (c.startsWith("+/")) {
      List<String> f = Seq.split(c, '/'); if (f.size() < 4) return;
      String type = f.get(2); if (type.startsWith("deck;") || type.startsWith("stack")) return;
      Piece p = new Piece(f.get(1), type, f.get(3)); pieces.put(p.id, p);
      events.add(new Ev(Kind.ADD, step, p.id, p.name)); return;
    }
    if (c.startsWith("-/")) { List<String> f = Seq.split(c, '/'); if (f.size() > 1) events.add(new Ev(Kind.REMOVE, step, f.get(1), null)); return; }
    if (c.startsWith("MutableProperty\t")) { String[] f = c.split("\t"); if (f.length > 2) events.add(new Ev(Kind.PROP, step, f[1], f[2])); }
  }

  /** A chat line as text: tags gone, entities read, spaces collapsed, the trailing "*" and escapes gone. */
  public static String clean(String s) {
    s = s.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("<[^>]*>", "");
    s = s.replace("&nbsp;", " ").replace("&darr;", "↓").replace("&rarr;", "→").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&#x2325;", "⌥");
    s = s.replace("\\", "").replaceAll("\\s+", " ").trim();
    if (s.startsWith("* ")) s = s.substring(2);
    if (s.endsWith(" *")) s = s.substring(0, s.length() - 2);
    return s.trim();
  }

  /** A position on the main map as a hex (column, row from 1), or null when off the battlefield. */
  public int[] hexOf(String map, int x, int y) {
    if (!MAIN.equals(map)) return null;
    OffsetGrid g = epic ? EPIC : STANDARD;
    int[] h = g.hex(x, y); int[] c = g.pixel(h[0], h[1]);
    if (Math.hypot(c[0] - x, c[1] - y) > 45) return null;
    int cols = epic ? 26 : 13, rows = 11;
    if (h[1] < 1 || h[1] > rows || h[0] < 1 || h[0] > (h[1] % 2 == 1 ? cols : cols - 1)) return null;
    return h;
  }

  /** Dump: the start position and the events, for working out a log. */
  public static void main(String[] a) throws Exception {
    ClassicLog l = read(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])));
    System.out.println(l.moduleName + " " + l.moduleVersion + " | " + l.title + (l.epic ? " (EPIC)" : ""));
    for (Piece p : l.start.values()) {
      int[] h = l.hexOf(p.map, p.x, p.y);
      if (h != null && ("unit".equals(p.kind()) || "leader".equals(p.kind()))) System.out.println("  " + p.id + " " + p.name + " @" + h[0] + "," + h[1] + " figs " + p.figures());
    }
    for (Ev e : l.events) System.out.println(e);
  }
}
