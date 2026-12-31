// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.engine.*;
import ccmue.ui.*;
import ccue.vassal.DiceService;
import java.util.*;
import javax.swing.*;

/**
 * Setting out and starting a battle (the full module only). The Guest Module is built without this class (as CCA, CCN
 * and CCSB UE; Mark, 3 Dec 2026): it has no code to set out or start a game, so it cannot be turned into a full module
 * by changing a file; the module finds this class by name and, without it, is the Guest Module (Edition.GUEST).
 */
final class Setup implements CCMUEModule.SetupHook {
  private final CCMUEModule m;
  Setup(CCMUEModule m) { this.m = m; }

  /** A battle set out on the battlefield, with its tour if wanted; nothing is dealt or rolled until "Start game". */
  @Override public void startNew(String code, Set<String> options) {
    String text = code == null ? null : Scenarios.text(code);
    if (text == null) return;
    m.scenarioName = code; m.carried.put(code, text); m.madeWith = CCMUEModule.VERSION;   // this game is made here (Versions)
    m.game = new Game(Scenario.parse(text));
    m.pendingOptions = new TreeSet<>(options);
    m.startManual = m.pendingOptions.remove(ccmue.ui.ScenarioBrowser.PLAY_MANUAL);   // Manual start: set out by the rules, then the rules off
    if (m.panel != null) m.panel.resetTour();
    m.showGame();
  }

  /** "Start game" on the set-out battlefield or at the end of the tour. */
  @Override public void startGame() {
    Game game = m.game;
    if (game == null || game.historySize() > 0 || m.pendingOptions == null) return;
    Set<String> o = m.pendingOptions; m.pendingOptions = null;
    beginGame(game, o);
  }

  void beginGame(Game g, Set<String> options) {
    final boolean solo = m.mySide() == null || ccue.seat.SeatPlayers.choice(options) != null || m.computerGame();
    // two players: both sign in with Discord (Mark, 31 Dec 2026: "make it mandatory", solo aside)
    if (!solo && !options.contains(ccue.vassal.FairPlaySignIn.OPTION)) {
      Set<String> so = new TreeSet<>(options); so.add(ccue.vassal.FairPlaySignIn.OPTION);
      ccue.vassal.FairPlaySignIn.gate(m.holder, I18n::t, () -> beginGame(g, so), () -> { m.pendingOptions = options; if (m.panel != null) m.panel.refresh(); });
      return;
    }
    if (options.contains("SECURE_DICE")) {   // secure dice from the UE dice service: register the game; the opening deal comes from it too
      Set<String> o = new TreeSet<>(options); o.remove("SECURE_DICE");
      m.serviceBusy = true; m.panelFlash(I18n.t("ui.module.serviceWaiting"));
      String label = m.logName();   // the scenario and its date only: never GameModule.getUserId(), the VASSAL password (core docs/fair-play.md)
      final boolean hide = HiddenPlay.wanted(g.scenario, o, m.mySide() != null);   // hidden hands (Mark, 22 Nov 2026): with the service's dice, two players, never against the computer
      final ccue.engine.Side me = m.mySide(); final ccue.engine.Hands.SeatKey[] handKey = new ccue.engine.Hands.SeatKey[1];
      new Thread(() -> {
        String gid = null; Exception err = null; boolean dealt = false;
        try { gid = DiceService.newGame(label, solo); } catch (Exception e) { err = e; }
        if (gid != null && hide) {   // the service deals the Command cards: registered with the deck and both seats
          Set<String> ho = new TreeSet<>(o); ho.add("DICE:" + gid); ho.add(HiddenHands.OPTION);
          try { HiddenPlay.register(gid, g.scenario, ho); handKey[0] = m.hidden.claimNew(gid, me); dealt = true; } catch (Exception e) { System.err.println("CCMUE: hidden hands not used (" + e + ")"); }
        }
        final String id = gid; final Exception fail = err; final boolean hid = dealt;
        SwingUtilities.invokeLater(() -> {
          m.serviceBusy = false;
          if (id == null && o.contains(Game.COMPETITIVE)) {   // a competitive game never starts without the online dice (as CCN UE)
            JOptionPane.showMessageDialog(m.holder, I18n.t("ui.module.competitiveSecureOnly"), I18n.t("ui.module.secureTitle"), JOptionPane.WARNING_MESSAGE);
            m.pendingOptions = options; return;
          }
          if (id == null) {
            // sign-in needed (offered once a session) or banned (said plainly): the game starts without Fair Play dice (core v0.95.0)
            if (ccue.vassal.FairPlaySignIn.signIn(fail) || ccue.vassal.FairPlaySignIn.banned(fail)) {
              m.panelFlash(ccue.vassal.FairPlaySignIn.why(I18n::t, fail));
              beginGame(g, o);
              SwingUtilities.invokeLater(() -> ccue.vassal.FairPlaySignIn.refused(fail, m.holder, I18n::t, null));
              return;
            }
            String why = fail == null ? "" : (fail instanceof DiceService.Refused ? ((DiceService.Refused) fail).status + ": " : "") + fail.getMessage();
            int ok = JOptionPane.showConfirmDialog(m.holder, I18n.t("ui.module.serviceDown", why), I18n.t("ui.module.secureTitle"), JOptionPane.YES_NO_OPTION);
            if (ok == JOptionPane.YES_OPTION) beginGame(g, o); else m.pendingOptions = options;
            return;
          }
          o.add("DICE:" + id);
          o.remove(HiddenPlay.NO_OPTION); if (hid) { o.add(HiddenHands.OPTION); o.add(HiddenHands.PROOF); if (HiddenPlay.tied(id)) o.add(HiddenHands.ROLLS); m.hidden.starting(id, me, handKey[0]); } else if (hide) m.panelFlash(I18n.t("ui.hidden.notUsed"));
          m.serviceRoll(Game.startAction(o), o);
        });
      }, "ccmue-dice").start();
      return;
    }
    Set<String> plain = new TreeSet<>(options); plain.remove(HiddenPlay.NO_OPTION);
    g.start(plain);
    m.startedHere = true;
    m.afterStart();
  }
}
