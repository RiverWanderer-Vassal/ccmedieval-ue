// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccue.engine.RuleVersions;
import java.util.*;

/**
 * The oldest module that can play a game (core standards "Module versions: joining and opening", as CCN UE): each rule
 * option a game was started with, by the first release that knew it, on core's one checked list ({@link RuleVersions},
 * v0.249.0). A game records the module it was made with and this version; an older module that opens or joins it says
 * so in plain words instead of failing part-way. Add each new start option here: test ccmue.vassal.VersionsCheck fails
 * on any option a new game can have that this list does not know.
 */
final class Versions {
  private Versions() {}
  /** Games that use nothing listed below: any module with these records can play them. */
  static final String BASELINE = "0.0.30";
  static final RuleVersions LIST = new RuleVersions(BASELINE)
      .old("SEEDED", "FS_PAUSE", "SECURE_DICE", "DICE", "MATCH", "AI")   // before the list began (the code snapshot of 0.0.32 has them; the computer seat from 0.0.15)
      .option("LR1", "0.0.33")             // a leader evades by the way he is least likely to be lost
      .option("TOURNAMENT", "0.0.42")      // a tournament game (core ccue.tournament)
      .option("NO_HIDDEN_HANDS", "0.0.54") // hidden hands offered and not taken
      .option("END_DRAW", "0.0.74")        // End turn before the draw
      .option("TOUCH_MOVE", "0.0.74")
      .option("COMPETITIVE", "0.0.82")
      .option("PLAY_MANUAL", "0.0.84")     // Manual play (the rules off)
      .option("CONFIRM_ROLLS", "0.0.85")
      .option("FEWEST_IGNORE", "0.0.99")   // the fewest free flags that save blocks
      .option("ROYAL_ALONE", "0.0.119")    // no other leader in King Henry VI's hex
      .option("SOLO", "0.0.119")           // the CDG Solo System and Power of Three ("SOLO:CDG", "SOLO:PO3")
      .option("CARD_OR", "0.0.140")        // a card's printed "Or order one unit of your choice" at any time
      .option("FS_SEEN", "0.0.149")        // the First Strike pause counts only the copies the defender can see
      .option("AMB_PAUSE", "0.0.150")      // the Ambush pause whenever an Ambush could be held
      .option("BB_ASK", "0.0.155")         // every Battle Back asked, with a Decline
      .option("COMBAT_ENDS", "0.0.156")    // a combat phase with nothing left ends by itself
      .option("HANDS_PROOF", "0.0.54")     // hidden hands: the deal proved by the service
      .option("HIDDEN_HANDS", "0.0.160")   // hidden hands: the joining computer takes up its seat (two-copy test)
      .option("SIGNIN", "0.0.161")         // two players signed in with Discord (core FairPlaySignIn)
      .option("HANDS_ROLLS", "0.0.162")    // hidden hands: each card tied to the dice rolled so far
      .option("CATCH_UP", "0.0.167")       // More… › Catch-up (engine CatchUp)
      .option("DARKEN_PAIRS", "0.0.174");  // Darken the Sky: each unit's two shots in turn
  /** The oldest version that can play a game started with these options, never above this module's own. */
  static String needs(Set<String> options) { return LIST.needs(options, null, CCMUEModule.VERSION); }
  static int compare(String a, String b) { return RuleVersions.compare(a, b); }
}
