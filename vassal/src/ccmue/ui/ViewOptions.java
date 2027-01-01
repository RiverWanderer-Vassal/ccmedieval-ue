// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.util.*;
import java.util.function.BiConsumer;

/** Optional display aids. The host may persist them (VASSAL: File > Preferences > CCM Ultimate Edition). */
public final class ViewOptions {
  public enum Opt {
    QUICK_START(true),
    STRENGTH(true),
    ORDER_HINTS(true),
    DICE_PREVIEW(true),
    /** Click to Roll (Mark, 7 Dec 2026; core RollPreview v0.82.0): before an attack is sent, the dice and the symbols that
     *  hit are shown by the target, with Roll and Cancel. The player's own: nothing changes in the game. On at Hands on. */
    CLICK_TO_ROLL(false),
    COMBAT_WINDOW(true),
    /** The dice thrown onto the battlefield, true to size, instead of the dice tray (as CCA UE and CCSB UE; Mark, 30 Nov 2026). */
    DICE_ON_BOARD(true),
    /** The dice that took effect ringed, a hit red and a flag yellow (core DiceEffect; standard "Ring only the dice that
     *  took effect", as CCN, off by default). */
    RING_DICE(false),
    /** Victory Banners along the board's edge, between each army's baseline and its band (core EdgeBanners, v0.134.0;
     *  standard "Victory Banners along the board's edge", as CCN): a block for each unit or leader won, the banner for
     *  any other; a click opens that side's banner track, a hover says what and when. */
    EDGE_BANNERS(true),
    /** Under EDGE_BANNERS: each block won shows its unit's strength. */
    EDGE_BANNER_STRENGTH(true),
    ARROWS(true),
    /** Stop and No Battle signs on the hexes a picked unit may reach (core standards "Movement signs"; CCA, CCN). */
    MOVE_SIGNS(true),
    MOVE_ANIM(true),
    /** Clicks move on to the next step (core PlayFlow, v0.143.0; standard, as CCN): with every order given a click on an
     *  ordered unit starts movement with it (on an unordered one, a swap); in movement a click on an enemy ends movement
     *  and battles it, the units still to move outlined first. */
    CLICK_THROUGH(true),
    /** Choices beside the unit: a decision about one unit (a reaction, flags, a bonus attack, taking ground, a Leader
     *  check) shows its buttons in a bubble beside it on the battlefield (core ChoiceBubble, v0.140.0; as CCN, off by default). */
    CHOICE_BUBBLE(false),
    /** The battlefield tilted, as seen from the player's chair, the pieces standing up (core TiltView; as CCN and CCA). */
    TILT(false),
    /** Battle close-up: each attack zoomed in on, held, then back (core CloseUpCamera; as CCA and CCN). */
    BATTLE_CLOSEUP(false),
    SOLO_SHOW_HANDS(false),
    /** Pass and play (core HandOver; standards "Pass and play", as CCA): two people, both sides, one computer. Off: solo as before. */
    PASS_AND_PLAY(false),
    SOLO_RANDOM_FIRST_STRIKE(false),
    /** Only ask when I hold a reaction card (core standards "Reactions: asked only when there is a real choice", as BGA's
     *  Memoir '44 Ambush; Mark, 31 Dec 2026): off, a reaction pause comes whenever a card could be held, so the pause tells
     *  nothing; on, a player without a fitting card is never asked and one holding it always is. Also a tick on the prompt. */
    ASK_ONLY_HOLDING(false),
    /** Leader names on a cream plate above his piece (core LeaderName, v0.199.0), off by default (Mark, 30 Dec 2026,
     *  19:24); kept under a new preference name since it was on by default before ({@link #pref}). */
    LEADER_NAMES(false),
    /** Leaders shown as a standard (a pennant with his head) in every view, in place of his block (Mark, 30 Dec 2026,
     *  19:39: "The pennants are an optional leader display method through out"). */
    LEADER_STANDARD(false),
    /** Leaders on full-size blocks, the size of a unit's block (Mark, 29 Dec 2026: "leaders on full blocks is more
     *  immersive too", as CCN); off: the 2.2 module's smaller Leader blocks. */
    LEADER_BLOCKS(true),
    AUTO_LOG(true),
    PLACE_LABELS(true),
    TOOLTIPS(true),
    /** Under TOOLTIPS: the hover over pieces gives only the army, the unit type and its strength (core HoverLevel SUMMARY,
     *  v0.139.0; standard "Hover: Full, Summary or None", as CCN's HOVER_MINIMAL). */
    HOVER_SUMMARY(false),
    /** A hover over an objective (a hold objective's hex): what it is worth and who holds it, whatever the pieces' hover. */
    HOVER_OBJECTIVES(true),
    SOUND(true),
    ANIMATION(true),
    WHEEL_ZOOM(true),
    /** The other players' pointer flashes shown while a log is stepped through (Pointer.java; from CCN UE, Mark 17 Nov 2026). */
    LOG_POINTERS(true),
    /** Alpha testing: a test report offered when a game is closed or crashes (core TestReportPrompt; Mark, 6 Dec 2026). */
    TEST_REPORTS(true),
    ACCESSIBLE_TEXT(HighContrast.on());
    public final boolean def;
    Opt(boolean d) { def = d; }
    /** The preference's name: a new one where the default changed. */
    public String pref() { return this == LEADER_NAMES ? "LEADER_NAME_PLATE" : name(); }
    /** The label in the UI language. */
    public String text() { return I18n.t("ui.opt." + name()); }
  }
  private static final EnumMap<Opt, Boolean> vals = new EnumMap<>(Opt.class);
  private static BiConsumer<Opt, Boolean> saver;
  private static final List<Runnable> listeners = new ArrayList<>();
  private ViewOptions() {}

  /** Is the option in effect now: the player's choice, unless light graphics has it off ({@link #heavyOff}). */
  public static boolean on(Opt o) { return !heavyOff(o) && raw(o); }
  /** The player's own choice (saved, or the default), whatever light graphics says. */
  public static boolean raw(Opt o) { return vals.getOrDefault(o, o.def); }
  public static void set(Opt o, boolean v) { setQuiet(o, v); if (saver != null) saver.accept(o, v); }
  /** Set without saving (used when the host's own preference changes). */
  public static void setQuiet(Opt o, boolean v) { if (raw(o) == v && vals.containsKey(o)) return; vals.put(o, v); for (Runnable r : new ArrayList<>(listeners)) r.run(); }

  // ---- light graphics on slow computers (core v0.97.0 GraphicsPower; standard "Light graphics on slow computers")

  /** The heavy options (Mark, 17 Dec 2026: "not just allow - actually turn off and grey out the option to switch it on"):
   *  off and greyed while this computer is judged too slow, or Settings › Graphics is Light. The lighter way takes their
   *  place: dice in the tray, no combat animation, moves straight there. The player's saved choice is kept. Never in a
   *  film, which is drawn off the screen at its own pace. */
  public static final Set<Opt> HEAVY = EnumSet.of(Opt.DICE_ON_BOARD, Opt.MOVE_ANIM, Opt.ANIMATION);
  /** Is this heavy option off for light graphics just now (greyed, with {@link #lightTip()} as its hover)? */
  public static boolean heavyOff(Opt o) { return HEAVY.contains(o) && ccue.ui.GraphicsPower.light() && !ccue.show.Clock.filming(); }
  /** The hover of an option greyed for light graphics. */
  public static String lightTip() { return I18n.t(ccue.ui.GraphicsPower.mode() == ccue.ui.GraphicsPower.Mode.LIGHT ? "ui.light.tipSet" : "ui.light.tipSlow"); }
  /** Tell the listeners (menus, the battlefield) that light graphics came or went. */
  public static void lightChanged() { for (Runnable r : new ArrayList<>(listeners)) r.run(); }

  // ---- sub-options under their parent (core standard of 14 Dec 2026, "Sub-options are marked under their parent; no
  // contradictory ticks"; Mark: "make it core"). No preference key changes.

  /** Sub-options and the option they hang under: shown directly under it with the branch mark, greyed while it is off.
   *  Where the dice land needs the dice shown at all (the combat window). */
  public static final Map<Opt, Opt> PARENT = new EnumMap<>(Opt.class);
  static { PARENT.put(Opt.DICE_ON_BOARD, Opt.COMBAT_WINDOW); PARENT.put(Opt.RING_DICE, Opt.COMBAT_WINDOW); PARENT.put(Opt.EDGE_BANNER_STRENGTH, Opt.EDGE_BANNERS); PARENT.put(Opt.HOVER_SUMMARY, Opt.TOOLTIPS); }
  /** The hover over pieces now: Full, Summary or None (core HoverLevel; the two ticks TOOLTIPS and HOVER_SUMMARY). */
  public static ccue.ui.HoverLevel hoverLevel() { return ccue.ui.HoverLevel.of(on(Opt.TOOLTIPS), on(Opt.TOOLTIPS) && on(Opt.HOVER_SUMMARY)); }
  /** Unit summary on hover (core UnitDetails, v0.224.0) set from Quick setup, kept in the module's settings. */
  static java.util.function.Consumer<Boolean> unitSummarySaver;
  public static void setUnitSummarySaver(java.util.function.Consumer<Boolean> s) { unitSummarySaver = s; }
  public static void setUnitSummary(boolean on) { ccue.ui.UnitDetails.setSummary(on); if (unitSummarySaver != null) unitSummarySaver.accept(on); }
  /** The branch mark in front of a sub-option's label (as Vassal's own Preferences). */
  public static final String SUB_MARK = "\u2514 ";
  /** Is the option's parent (if it has one) on? */
  public static boolean parentOn(Opt o) { Opt p = PARENT.get(o); return p == null || raw(p); }
  public static void setSaver(BiConsumer<Opt, Boolean> s) { saver = s; }
  /** Hover delay before the enlarged piece and details appear (ms); the host may set it (VASSAL: its stack-viewer delay setting). */
  private static int hoverDelay = 450;
  public static int hoverDelay() { return hoverDelay; }
  public static void setHoverDelay(int ms) { hoverDelay = Math.max(0, Math.min(5000, ms)); }
  /** Double-click on a piece: NONE (no effect), ALWAYS (skip to the next phase) or UNDOABLE (skip only when the skip can
   *  be undone, i.e. nothing hidden is revealed: no dice, no cards drawn). */
  public static final String[] DOUBLE_CLICK_MODES = { "NONE", "ALWAYS", "UNDOABLE" };
  private static String doubleClick = "UNDOABLE";
  private static java.util.function.Consumer<String> dcSaver;
  public static String doubleClick() { return doubleClick; }
  public static void setDoubleClick(String m, boolean save) { doubleClick = m; if (save && dcSaver != null) dcSaver.accept(m); }
  public static void setDoubleClickSaver(java.util.function.Consumer<String> s) { dcSaver = s; }
  /** The solo card system last chosen (OPEN, CDG or PO3): the scenario chooser's Solo cards, and the Quick setup's answer. */
  private static String soloSystem = "OPEN";
  private static java.util.function.Consumer<String> soloSaver;
  public static String soloSystem() { return soloSystem; }
  public static void setSoloSystem(String m, boolean save) { soloSystem = m == null ? "OPEN" : m; if (save && soloSaver != null) soloSaver.accept(soloSystem); }
  public static void setSoloSaver(java.util.function.Consumer<String> s) { soloSaver = s; }
  public static void addListener(Runnable r) { listeners.add(r); }

  // ---- Pieces (core PieceLook, standard "Piece display options"; Mark, 29 Dec 2026, on 0.0.70: "I would like the label
  // and multi block options too ... your strength count on the single block is excellent ... Block icons up the side of
  // a single block should also be an option")

  /** How units are shown: one block with the 2.2 module's strength number (0.0.70's look); one block with a small block
   *  icon up its side for each block of strength; a block for each block of strength; the classic module's labels. */
  public enum Pieces { BLOCK_NUMBER, BLOCK_ICONS, BLOCKS, LABELS, FIGURES }
  /** The Pieces choices in the order of core's row "Pieces choices" (v0.210.0; Mark, 31 Dec 2026). */
  public static final Pieces[] PIECE_CHOICES = { Pieces.BLOCKS, Pieces.FIGURES, Pieces.BLOCK_NUMBER, Pieces.BLOCK_ICONS, Pieces.LABELS };
  private static Pieces pieces = Pieces.BLOCK_NUMBER;
  private static java.util.function.Consumer<Pieces> pcSaver;
  public static Pieces pieces() { return pieces; }
  public static void setPieces(Pieces p, boolean save) {
    if (p == null || p == pieces) return;
    pieces = p; if (save && pcSaver != null) pcSaver.accept(p);
    for (Runnable r : new ArrayList<>(listeners)) r.run();
  }
  /** Whether the chosen Pieces view has the tilted board (core PieceSizes.tiltFor; Mark, 1 Jan 2027, 11:34 and 12:06):
   *  Blocks, Figures and One block; Labels are always on the flat board. */
  public static boolean tiltView() { return ccue.ui.PieceSizes.tiltFor(pieces.name()); }
  public static void setPiecesSaver(java.util.function.Consumer<Pieces> s) { pcSaver = s; }

  /** Accessibility defaults follow the operating system's high-contrast setting. */
  static final class HighContrast {
    static boolean on() {
      try { return Boolean.TRUE.equals(java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("win.highContrast.on")); } catch (Throwable t) { return false; }
    }
  }
}
