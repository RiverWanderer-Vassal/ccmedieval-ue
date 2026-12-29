// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

/**
 * How even a scenario plays, judged by the games played on commandsandcolors.net, for the scenario browser's Balance
 * filter (as CCN UE; Mark, 13 Dec 2026: "Balance in bands Indeterminate, High (10%), medium (30%), low (the rest)").
 * High: each side wins 40-60% of the games; Medium: 20-80%; Low: one side wins more than 80%. Indeterminate: fewer than
 * {@link #MIN_GAMES} games (Mark chose 30 for CCN, 13 Dec 2026).
 */
public final class Balance {
  private Balance() {}
  /** The fewest games played on commandsandcolors.net for a band to be given. */
  public static final int MIN_GAMES = 30;
  /** The bands, in the order the browser's filter lists them after "Any". */
  public enum Band { HIGH, MEDIUM, LOW, INDETERMINATE }
  /** The band of a scenario played {@code games} times whose top side won {@code topPct}% of them. */
  public static Band band(int games, int topPct) {
    if (games < MIN_GAMES || topPct < 0 || topPct > 100) return Band.INDETERMINATE;
    int off = Math.abs(topPct - 50);
    return off <= 10 ? Band.HIGH : off <= 30 ? Band.MEDIUM : Band.LOW;
  }
  public static int num(String t) {
    try { return Integer.parseInt(t.trim()); } catch (RuntimeException e) { return -1; }
  }
}
