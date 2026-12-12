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
    ARROWS(true),
    MOVE_ANIM(true),
    SOLO_SHOW_HANDS(false),
    SOLO_RANDOM_FIRST_STRIKE(false),
    LEADER_NAMES(true),
    AUTO_LOG(true),
    PLACE_LABELS(true),
    TOOLTIPS(true),
    CARD_ZOOM(true),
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
    /** The label in the UI language. */
    public String text() { return I18n.t("ui.opt." + name()); }
  }
  private static final EnumMap<Opt, Boolean> vals = new EnumMap<>(Opt.class);
  private static BiConsumer<Opt, Boolean> saver;
  private static final List<Runnable> listeners = new ArrayList<>();
  private ViewOptions() {}

  public static boolean on(Opt o) { return vals.getOrDefault(o, o.def); }
  public static void set(Opt o, boolean v) { setQuiet(o, v); if (saver != null) saver.accept(o, v); }
  /** Set without saving (used when the host's own preference changes). */
  public static void setQuiet(Opt o, boolean v) { if (on(o) == v && vals.containsKey(o)) return; vals.put(o, v); for (Runnable r : listeners) r.run(); }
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
  public static void addListener(Runnable r) { listeners.add(r); }

  /** Accessibility defaults follow the operating system's high-contrast setting. */
  static final class HighContrast {
    static boolean on() {
      try { return Boolean.TRUE.equals(java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("win.highContrast.on")); } catch (Throwable t) { return false; }
    }
  }
}
