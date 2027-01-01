// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.Action;
import ccmue.engine.Decision;
import ccmue.engine.Game;
import ccmue.engine.Scenario;
import ccmue.ui.I18n;
import ccue.engine.Side;
import ccue.vassal.RoomLink;
import ccue.vassal.ServerPlay;
import java.awt.Component;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Medieval's side of turn-based games on the server (core {@link ServerPlay}, v0.240.0, armyName v0.241.1; shared services, step 2): its
 * words, the game open now and its window. The core class is the same lineage as Medieval's old copy (from CCN UE);
 * these are the parts it asks the game for. The rooms know a scenario by its code (the scenario name here), as before.
 */
final class ServerHost implements ServerPlay.Host {
  final CCMUEModule m;
  ServerHost(CCMUEModule m) { this.m = m; }

  @Override public String prefix() { return "ccmue"; }
  @Override public ccue.ui.Strings words() { return I18n::t; }
  @Override public Component holder() { return m.holder; }
  @Override public String version() { return CCMUEModule.VERSION; }
  @Override public String moduleName() { return CCMUEModule.MODULE_NAME; }
  @Override public String localName() { return CCMUEModule.localName(); }
  @Override public boolean gameOpen() { return m.game != null; }
  @Override public List<String> history() { return m.game.encodedHistory(); }
  @Override public int historySize() { return m.game.historySize(); }
  @Override public boolean lastStepRevealed() { return m.game.lastStepRevealed(); }
  @Override public RoomLink.Awaiting awaiting(String mover) { return awaiting(m.game, mover); }
  /** Whose decision comes next in g: the seat, the kind and the turn; null when the game is over. */
  static RoomLink.Awaiting awaiting(Game g, String mover) {
    if (g.winner() != null) return null;
    Decision d = g.decision();
    if (d == null || d.side == null) return new RoomLink.Awaiting(mover, "continue", String.valueOf(g.turn()));
    return new RoomLink.Awaiting(d.side.name(), d.kind.name().toLowerCase(), String.valueOf(g.turn()));
  }
  @Override public ServerPlay.Step replayed(String text, List<String> actions, String mover) {
    Game at = Game.replay(Scenario.parse(text), actions);
    return new ServerPlay.Step(at.lastStepRevealed(), awaiting(at, mover));
  }
  @Override public String firstSeat(String text) {
    Decision d0 = Game.replay(Scenario.parse(text), java.util.Collections.emptyList()).decision();
    return d0 == null || d0.side == null ? null : d0.side.name();
  }
  /** A hidden-hands game's cards once it is over (NOTE|HANDS): each computer records them itself. */
  @Override public boolean keptHere(String action) { return action.startsWith("NOTE|" + ccmue.engine.HiddenHands.PUBLISH + "|"); }
  @Override public String actionKind(String action) { return Action.decode(action).type.name(); }
  @Override public String[] firstRefused(String text, List<String> actions) {
    Game g;
    try { g = new Game(Scenario.parse(text)); } catch (RuntimeException e) { return null; }
    for (int i = 0; i < actions.size(); i++) {
      Action x;
      try { x = Action.decode(actions.get(i)); } catch (RuntimeException e) { return null; }   // a newer module's move: not flagged
      try { g.applyRecorded(x); } catch (RuntimeException e) { return new String[] { String.valueOf(i), I18n.err(g, e) }; }
    }
    return null;
  }
  @Override public boolean busy() { return m.panel != null && m.panel.board().busy() || ccmue.ui.Sounds.pending(); }
  @Override public void refresh() { if (m.panel != null) m.panel.refresh(); }
  @Override public String mySeat() { Side s = m.mySide(); return s == null ? null : s.name(); }
  @Override public boolean botGame() { return m.computerGame(); }
  @Override public void notOpened(Exception e) { m.byEmailNote(); ccue.vassal.FairPlaySignIn.refused(e, m.holder, I18n::t, null); }
  /** The room's scenario: its code, which a joining computer looks its text up by. */
  @Override public String serviceLabel() { return m.scenarioName; }
  @Override public String diceGame() { return m.game.diceGame(); }
  /** Medieval's armies as the scenario names them ("House of York"). */
  @Override public Map<String, String> seatArmies() {
    Map<String, String> seats = new LinkedHashMap<>();
    for (Side s : Side.values()) seats.put(s.name(), m.game.scenario.sideName.get(s));
    return seats;
  }
  /** Medieval's armies read as the scenario names them ("Sassanid Persian"), never re-cased (core v0.241.1). */
  @Override public String armyName(String army) { return army; }
  @Override public String rosterName(String seat) { return CCMUEModule.rosterName(Side.valueOf(seat)); }
  @Override public String scenarioName() { return m.scenarioName; }
  @Override public String scenarioText(String scenario) { return m.textFor(scenario); }
  @Override public void carry(String scenario, String text) { m.carried.put(scenario, text); }
  @Override public String receive(String sd, String action) { m.receive(new CCMUEModule.ActionCmd(sd, action)); return m.refusedWhy; }
  @Override public void flash(String text) { m.panelFlash(text); }
  @Override public String load(String scenario, List<String> actions, boolean keepCarried) {
    m.loadState(scenario, actions);   // Medieval's loadState asks no side question and keeps the carried texts
    return m.rebuildWhy;
  }
  @Override public void claimSide(String seat) { m.claimSide(CCMUEModule.toChoice(CCMUEModule.rosterName(Side.valueOf(seat)))); }
  @Override public String refusalWhy(Exception e) {
    return ccue.vassal.FairPlaySignIn.signIn(e) || ccue.vassal.FairPlaySignIn.banned(e) ? ccue.vassal.FairPlaySignIn.why(I18n::t, e) : null;
  }
}
