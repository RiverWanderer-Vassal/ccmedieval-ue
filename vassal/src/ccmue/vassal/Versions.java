// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import java.util.*;

/**
 * The oldest module that can play a game (core standards "Module versions: joining and opening", as CCN UE): each rule
 * option a game was started with, by the first release that knew it. A game records the module it was made with and
 * this version; an older module that opens or joins it says so in plain words instead of failing part-way.
 */
final class Versions {
  private Versions() {}
  /** Games that use nothing listed below: any module with these records can play them. */
  static final String BASELINE = "0.0.30";
  /** Rule options (the START action's options) by the first release that had them. Add each new option here. */
  static final Map<String, String> OPTION = new HashMap<>();
  static {
    OPTION.put("LR1", "0.0.33");             // a leader evades by the way he is least likely to be lost
    OPTION.put("END_DRAW", "0.0.74");        // End turn before the draw
    OPTION.put("TOUCH_MOVE", "0.0.74");
    OPTION.put("COMPETITIVE", "0.0.82");
    OPTION.put("CONFIRM_ROLLS", "0.0.85");
    OPTION.put("FEWEST_IGNORE", "0.0.99");   // the fewest free flags that save blocks
    OPTION.put("ROYAL_ALONE", "0.0.119");    // no other leader in King Henry VI's hex
    OPTION.put("HIDDEN_HANDS", "0.0.160");   // hidden hands: the joining computer takes up its seat (two-copy test)
    OPTION.put("HANDS_ROLLS", "0.0.162");
    OPTION.put("CATCH_UP", "0.0.167");   // More… › Catch-up (engine CatchUp)   // hidden hands: each card tied to the dice rolled so far
  }
  /** The oldest version that can play a game started with these options. */
  static String needs(Set<String> options) {
    String v = BASELINE;
    if (options != null) for (String o : options) v = max(v, OPTION.get(o));
    return v;
  }
  static String max(String a, String b) { return b == null || compare(a, b) >= 0 ? a : b; }
  static int compare(String a, String b) {
    String[] x = a.trim().split("\\."), y = b.trim().split("\\.");
    for (int i = 0; i < Math.max(x.length, y.length); i++) {
      int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
      if (p != q) return Integer.compare(p, q);
    }
    return 0;
  }
  static int num(String s) { try { return Integer.parseInt(s.replaceAll("[^0-9].*$", "")); } catch (NumberFormatException e) { return 0; } }
}
