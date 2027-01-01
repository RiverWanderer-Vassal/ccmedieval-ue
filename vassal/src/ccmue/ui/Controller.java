// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;
import ccue.engine.Side;

import ccmue.engine.Action;
import ccmue.engine.Game;

/** What the view needs from its host (VASSAL, or the stand-alone window). */
public interface Controller {
  Game game();
  /** May the local user act for this side? (Solo/hot-seat: both; observers: neither.) */
  boolean canAct(Side s);
  /** The side drawn at the bottom of the screen, whose hand is shown. */
  Side viewSide();
  /** Apply a local action and send it to the other players. Throws IllegalArgumentException if illegal. */
  void act(Action a);
  /** Ask to undo the last step (the host decides whether the opponent must agree). */
  void requestUndo();
  /** Redo (core UndoRedo, from CCN): whether an undone step can be put back now, how many, and put the next one back. */
  default boolean canRedo() { return false; }
  default int redoSteps() { return canRedo() ? 1 : 0; }
  default void requestRedo() { }
  /** May this player change that army's pieces by hand now (it plays in Manual, the rules off, and is this player's)? */
  default boolean canCorrect(Side s) { Game g = game(); return g != null && g.manual(s) && canAct(s); }
  /** Propose an umpire override (the host gets the opponent's agreement when one is present). */
  void requestOverride(Action overrideAction);
  /** Whether this player's request to turn the rules off waits for the other player's answer (core RulesOffButton). */
  default boolean manualAsked() { return false; }
  /** Takes that request back (a later yes from the other player is then ignored). */
  default void withdrawManual() { }
  /** Take back this turn's card play (core standard "Card activation": Cancel returns the card to the hand). */
  default void cancelPlay() { }
  /** Before the panel draws the game: hidden hands' view of this computer's own cards brought up to date. */
  default void beforeRefresh() { }
  /** Display name of the player on a side, if known. */
  default String playerName(Side s) { return null; }
  /** Offer a change of side (VASSAL: player roster). */
  default void changeSide() { }
  /** Label for the local player's current side. */
  default String sideLabel() { return I18n.t("ui.browser.side.solo"); }
  /** The game was set out but not started (the scenario tour runs first): deal, set up and start it now. */
  default void startGame() { }
  /** Whether the scenario tour should be shown before this game starts (the tour setting). */
  default boolean tourWanted() { return true; }
  /** The tour card's "Don't show these in future games" (core standards, "Tours on for everyone, off in one click"). */
  default void setToursOff(boolean off) { }
  /** True when the local player controls both sides. */
  default boolean isHotSeat() { return true; }
  /** A person on the other side is at this table online (hand corrections then ask them in a competitive game). */
  default boolean opponentPresent() { return false; }
  /** Watching, not playing (the only case where the battlefield may be turned by hand). */
  default boolean isObserver() { return false; }
  /** Save scenario (Full module only; core standards): may this player save the battle as it stands? */
  default boolean canSaveScenario() { return false; }
  /** Save scenario: asks for a name and writes the battle as a scenario of the player's own. */
  default void saveScenario() { }
  /** Is a Vassal log being stepped through (no live decisions)? */
  default boolean replayingLog() { return false; }
  /** The photo of the battlefield as it stands now (the map's camera button), or null when there is none to take. */
  default java.io.File photoFile() { return null; }
  /** Takes that photo. */
  default void takePhoto() { }
  /** Open the dice service's record of a game in the browser. */
  default void openDiceAudit(String game) { }
  /** Player clocks (core PlayerClocks; standards "Player clocks"): a side's thinking time, or null (no clocks in this game). */
  default String clockText(ccue.engine.Side s) { return null; }
  default boolean clocksPaused() { return false; }
  default String clocksPausedBy() { return null; }
  /** Pause or resume both clocks (a click on a clock). */
  default void toggleClocks() { }
  /** Each second while a game shows, and after every refresh: the clocks follow the game. */
  default void afterClockTick() { }
  default void afterRefresh() { }
  /** A line of sight thread drawn with Cmd / Ctrl held: to the other players online (core LosThread). */
  default void shareLos(ccmue.engine.Board.Hex from, ccmue.engine.Board.Hex to) { }
  /** The computer player's step bar (core BotStepBar: Pause, Next move, Auto, speed), or null with no computer player. */
  default ccue.ui.BotStepBar.Host botSteps() { return null; }
  /** The badge of this side's player, or null (the computer opponent's, beside the army's emblem on its bar; as Ancients). */
  default java.awt.image.BufferedImage avatar(Side s) { return null; }
}
