// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A deep copy of a game as it stands, in a millisecond or so, instead of a replay of its whole record (Mark, 22 Nov
 * 2026: "did we fix the performance issues yet?"; the Fable review of 0.1.129: every click in a dice game still replayed
 * the whole game). The copy is the caller's own: it shares only what never changes (the scenario, hexes, messages,
 * recorded actions, enums, strings), gets a fresh board with the same terrain and its own random source. A battle half
 * fought is copied too (its procedures, anonymous ones included); never while a step is being applied (then null, and
 * the caller replays as before).
 * Every field is copied by reflection, so a field added later is copied too; a type the copier does not know makes it
 * give up (null), never copy wrongly. Checked against replays by a replay (ClassicReplay's own checks).
 * Standard Java only (0.1.144: the first copier used sun.misc.Unsafe, which the Java bundled with VASSAL 3.8.2 refuses
 * a module; Mark's Marathon game could not finish movement): the game's own fields by reflection (its final fields are
 * containers, filled in place), everything they hold by Java serialization in one stream, so shared parts stay shared
 * (resolved back to the originals) and the engine's objects need no constructor. A class that is not Serializable
 * (a lambda, say) makes it give up, as before.
 */
final class GameCopy {
  private GameCopy() {}
  /** Fields of Game that are not copied: set by the constructor, or per computer. */
  private static final Set<String> SKIP = new HashSet<>(Arrays.asList("scenario", "board", "rng", "current", "logListener", "hh", "hhBefore"));
  private static volatile List<Field> GAME_FIELDS;

  static Game of(Game g) { return of(g, new SecureRandom()); }
  /** A copy that rolls from {@code rng} (the turn planner's rollouts: the same seed gives the same dice). */
  static Game of(Game g, Random rng) {
    if (g.current != null) return null;   // a step is being applied
    try {
      List<Field> fs = gameFields();
      Object[] vals = new Object[fs.size()], flat = new Object[fs.size()];
      for (int i = 0; i < vals.length; i++) {   // what holds only unchanging things (the record, the log) is copied directly: quick
        Object v = fs.get(i).get(g), f = flat(v);
        if (f != null) { flat[i] = f; vals[i] = null; } else vals[i] = v;
      }
      Game c = new Game(g.scenario, rng);
      c.board.copyFrom(g.board);
      List<Object> shared = new ArrayList<>();
      java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(1 << 16);
      try (Out out = new Out(bytes, g, shared)) { out.writeObject(vals); }
      Object[] copied;
      try (In in = new In(new java.io.ByteArrayInputStream(bytes.toByteArray()), g, c, shared)) { copied = (Object[]) in.readObject(); }
      for (int i = 0; i < copied.length; i++) put(fs.get(i), c, flat[i] != null ? (flat[i] == NULL ? null : flat[i]) : copied[i]);
      // hidden hands: copied by their own copy (this computer's view kept), not by serialization; before 0.0.156 a hidden
      // game could never be copied and every check replayed the whole game (Napoleonics' bot test, 31 Dec 2026)
      c.hh = g.hh == null ? null : g.hh.copy(); c.hhBefore = g.hhBefore == null ? null : g.hhBefore.copy();
      return c;
    } catch (Exception | LinkageError e) { return null; }   // the caller replays instead
  }

  private static List<Field> gameFields() {
    List<Field> l = GAME_FIELDS;
    if (l != null) return l;
    l = new ArrayList<>();
    for (Field f : Game.class.getDeclaredFields()) {
      if (Modifier.isStatic(f.getModifiers()) || SKIP.contains(f.getName()) || f.getName().startsWith("steer")) continue;   // steering (log import, the Yuki relay): never the copy's
      l.add(f);   // Game's copied fields are package-private: no setAccessible (core S12, one door)
    }
    return GAME_FIELDS = l;
  }
  /** A field of the new game: a final one is a container made by the constructor, filled in place. */
  @SuppressWarnings({ "unchecked", "rawtypes" })
  private static void put(Field f, Game c, Object v) throws IllegalAccessException {
    if (!Modifier.isFinal(f.getModifiers())) { f.set(c, v); return; }
    Object mine = f.get(c);
    if (mine instanceof Collection && (v == null || v instanceof Collection)) { ((Collection) mine).clear(); if (v != null) ((Collection) mine).addAll((Collection) v); }
    else if (mine instanceof Map && (v == null || v instanceof Map)) { ((Map) mine).clear(); if (v != null) ((Map) mine).putAll((Map) v); }
    else if (!Objects.equals(mine, v)) throw new IllegalStateException("final " + f.getName());
  }
  private static final Object NULL = new Object();
  private static boolean fixed(Object o) {
    return o == null || o instanceof String || o instanceof Number || o instanceof Boolean || o instanceof Character || o instanceof Enum || shared(o);
  }
  /** A copy of a value that holds only unchanging things (NULL for an unchanging value itself), else null. */
  @SuppressWarnings({ "unchecked", "rawtypes" })
  private static Object flat(Object v) {
    if (v == null) return NULL;
    if (fixed(v)) return v;
    Class<?> k = v.getClass();
    if (v instanceof Collection) {
      for (Object x : (Collection) v) if (!fixed(x)) return null;
      if (k == ArrayList.class) return new ArrayList<>((Collection) v);
      if (k == ArrayDeque.class) return new ArrayDeque<>((Collection) v);
      if (k == HashSet.class) return new HashSet<>((Collection) v);
      if (k == LinkedHashSet.class) return new LinkedHashSet<>((Collection) v);
      if (k == TreeSet.class && ((TreeSet) v).comparator() == null) return new TreeSet<>((Collection) v);
      if (v instanceof EnumSet) return ((EnumSet) v).clone();
      return null;
    }
    if (v instanceof Map) {
      for (Map.Entry e : ((Map<?, ?>) v).entrySet()) if (!fixed(e.getKey()) || !fixed(e.getValue())) return null;
      if (k == HashMap.class) return new HashMap<>((Map) v);
      if (k == LinkedHashMap.class) return new LinkedHashMap<>((Map) v);
      if (k == TreeMap.class && ((TreeMap) v).comparator() == null) return new TreeMap<>((Map) v);
      if (k == EnumMap.class) return new EnumMap<>((EnumMap) v);
      return null;
    }
    return null;
  }
  /** Shared with the original, never copied: they do not change. */
  private static boolean shared(Object o) {
    return o instanceof Board.Hex || o instanceof ccue.engine.Msg || o instanceof ccue.engine.Msg.P || o instanceof ccue.engine.Msg.K
        || o instanceof ccue.engine.Msg.Join || o instanceof Scenario || o instanceof Action || o instanceof Board;
  }
  /** Stands for a shared object (by its place in the list), the game or its board in the stream. */
  private static final class Token implements java.io.Serializable { final int n; Token(int n) { this.n = n; } }
  private static final int GAME = -1, BOARD = -2;
  private static final class Out extends java.io.ObjectOutputStream {
    final Game g; final List<Object> shared; final IdentityHashMap<Object, Integer> seen = new IdentityHashMap<>();
    Out(java.io.OutputStream o, Game g, List<Object> shared) throws java.io.IOException { super(o); this.g = g; this.shared = shared; enableReplaceObject(true); }
    @Override protected Object replaceObject(Object o) {
      if (o == g) return new Token(GAME);
      if (o == g.board) return new Token(BOARD);
      if (o != null && shared(o)) { Integer n = seen.get(o); if (n == null) { n = shared.size(); shared.add(o); seen.put(o, n); } return new Token(n); }
      return o;
    }
  }
  private static final class In extends java.io.ObjectInputStream {
    final Game g, c; final List<Object> shared;
    In(java.io.InputStream i, Game g, Game c, List<Object> shared) throws java.io.IOException { super(i); this.g = g; this.c = c; this.shared = shared; enableResolveObject(true); }
    @Override protected Class<?> resolveClass(java.io.ObjectStreamClass d) throws java.io.IOException, ClassNotFoundException {
      try { return Class.forName(d.getName(), false, GameCopy.class.getClassLoader()); }   // the module's own loader (VASSAL)
      catch (ClassNotFoundException e) { return super.resolveClass(d); }
    }
    @Override protected Object resolveObject(Object o) {
      if (!(o instanceof Token)) return o;
      int n = ((Token) o).n;
      return n == GAME ? c : n == BOARD ? c.board : shared.get(n);
    }
  }
}
