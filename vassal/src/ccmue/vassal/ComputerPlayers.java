// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.Action;
import ccmue.engine.Game;
import ccmue.engine.TurnPlanner;
import ccmue.ui.I18n;
import ccue.ai.Bot;
import ccue.seat.SeatPlayer;
import ccue.seat.SeatPlayers;
import java.util.LinkedHashMap;
import java.util.function.Supplier;

/**
 * CCM's computer player, Varrobot, offered through core's computer seat ({@code ccue.seat}): one level, Standard, played
 * by {@link TurnPlanner} (card and style of the turn chosen by playing three turns out, the rest by the first-level bot). Loaded by reflection, so a build that leaves this class out (the Guest) shows no Opponent
 * choice. As CCA UE's ComputerPlayers.
 */
final class ComputerPlayers {
  private ComputerPlayers() { }
  static final String ID = "ccmue-bots", VERSION = "1";
  static final String STANDARD = "STANDARD";

  static SeatPlayer<Game, Action> player(String moduleVersion) {
    LinkedHashMap<String, Supplier<Bot<Game, Action>>> levels = new LinkedHashMap<>();
    levels.put(STANDARD, TurnPlanner::new);
    return SeatPlayer.of(ID, VERSION, moduleVersion, levels, l -> I18n.t("ui.ai.level." + l));
  }
  /** Register the built-in players (once; a second call keeps the first). */
  static void registerBuiltIn(String moduleVersion) { SeatPlayers.register(player(moduleVersion), null); }
}
