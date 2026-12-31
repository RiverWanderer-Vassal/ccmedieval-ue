// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import VASSAL.build.GameModule;
import ccmue.engine.Action;
import ccmue.engine.Board;
import ccmue.engine.Game;
import ccmue.engine.Piece;
import ccmue.engine.Text;
import ccmue.results.GameFigures;
import ccmue.ui.Edition;
import ccmue.ui.I18n;
import ccue.engine.Msg;
import ccue.engine.Side;
import ccue.results.MatchScore;
import ccue.ui.GameOver;
import ccue.vassal.GameFiles;
import java.awt.Component;
import java.io.File;
import java.util.*;

/**
 * The end of a game (core GameOver and GameFiles, v0.121.0; Fable's review of Mark's first Medieval game, 29 Dec 2026:
 * "Nothing happens when the game ends" and "The game folder is missing three files"): the game-over window once the
 * board has shown the deciding step, with Play again, Swap sides (a Match of two games) and Save and exit, the Match
 * window after the return game, and the diagnostic files beside the log (battle.txt, .why, .undo).
 */
final class EndOfGame implements GameOver.Host {
  final CCMUEModule m;
  final GameOver over = new GameOver(this);
  /** The four Match tie-breaks, ticked in the module's settings (as CCN's Game Setup). */
  final Map<MatchScore.Tie, VASSAL.configure.BooleanConfigurer> ties = new EnumMap<>(MatchScore.Tie.class);
  /** An action was made or received since the game was loaded: a game that is over now has just ended here. */
  boolean acted;

  EndOfGame(CCMUEModule m) { this.m = m; }

  void prefs(GameModule gm, String tab) {
    for (MatchScore.Tie t : MatchScore.Tie.values()) {
      VASSAL.configure.BooleanConfigurer b = new VASSAL.configure.BooleanConfigurer("ccmue.MATCH_BY_" + t.name(), GameOver.tieLabel(I18n::t, t, false), t.standard());   // Mark, 30 Dec 2026: total banners over both games, then blocks lost, are the accepted defaults; the others offered, off, under review. MATCH_BY_ (MATCH_TIE_ before): Vassal saves every setting at its first save, so new defaults need a new name
      gm.getPrefs().addOption(tab, b); ties.put(t, b);
    }
    GameFiles.log = () -> AutoLog.current;
  }

  /** After each refresh: the game has just ended here (not loaded finished, not a log stepped through). */
  void afterRefresh() {
    Game g = m.game;
    if (g != null && g.phase() != Game.Phase.OVER && g.historySize() > 0 && !m.replayingLog()) over.matchBegins();
    if (g == null || g.phase() != Game.Phase.OVER || !acted || m.replayingLog()) return;
    if (over.gameEnded(key(g))) battleLog();
  }

  static String key(Game g) { return g.historySize() == 0 ? null : g.scenario.code + "/" + Integer.toHexString(g.encodedHistory().get(0).hashCode()); }

  /** The game's battle log in English, each line with its action index, beside the game's log (core GameFiles). */
  void battleLog() {
    Game g = m.game; File log = AutoLog.current;
    if (g == null || log == null) return;
    Text en = Text.of("en"); StringBuilder b = new StringBuilder();
    List<Msg> ms = g.logMsgs();
    for (int i = 0; i < ms.size(); i++) {
      String line; try { line = en.render(g, ms.get(i)).replaceAll("<[^>]+>", "").trim(); } catch (RuntimeException e) { continue; }
      b.append('[').append(g.logStep(i)).append("] ").append(line).append('\n');
    }
    GameFiles.battleLog(log, b.toString());
  }

  // ---------------------------------------------------------------- GameOver.Host

  @Override public String text(String key, Object... args) { return I18n.has(key) ? I18n.t(key, args) : null; }
  @Override public Component owner() { return m.holder; }
  static Side side(int i) { return i == 0 ? Side.TOP : Side.BOTTOM; }
  @Override public String sideName(int s) { return m.game == null ? "" : I18n.side(m.game, side(s)); }
  @Override public String player(int s) { String p = m.playerName(side(s)); return p == null || p.isEmpty() ? null : p; }
  /** The side as the lead-in's sentences name it (core v0.177.2): Medieval's side names are adjectives ("Byzantine"), so
   *  English reads "the Byzantine army"; other languages keep the side's name as their sentences are written for it. */
  @Override public String armyName(int s) {
    String n = sideName(s), low = n.toLowerCase(Locale.ROOT).trim();
    boolean en = I18n.language() == null || I18n.language().startsWith("en");
    // already a plural or an army ("Crusaders", "Mongol Army Vanguard (...)"): as it is; an adjective ("Byzantine"): "Byzantine army"
    return !en || low.endsWith("s") || low.contains("army") || low.endsWith(")") ? n : n + " army";
  }
  @Override public String winsLine(int s) { return I18n.t("ui.greport.wins", sideName(s)); }
  @Override public String endLine() {
    Game g = m.game; if (g == null) return null;
    List<Msg> ms = g.logMsgs();
    for (int i = ms.size() - 1; i >= 0; i--) if (ccmue.results.BattleReport.END.contains(ms.get(i).key)) return I18n.r(g, ms.get(i)).replaceAll("<[^>]+>", "");
    return null;
  }
  /** How the last banner came (core GameOver.finish, v0.199.8; as Napoleonics' GameFlow.finish): three or more banners in
   *  the winner's last round, or an enemy Leader taken; otherwise the log's closing line. */
  @Override public GameOver.Finish finish() { return m.game == null ? null : finish(m.game); }
  /** Ranged attacks; any other attack roll is close combat. */
  static final Set<String> RANGED = new HashSet<>(Arrays.asList("roll.ranged", "roll.parthian", "roll.arrows", "roll.wagonFire"));
  /** How the last banner came, for the game-over window's first line (core GameOver.Host#finish; as Ancients' GameFlow.finish,
   *  core v0.201.0: "what fell?"): several banners in the winner's last turn, a Leader lost, a unit that could not retreat,
   *  a unit down to its last block picked off, or an objective taken or held; the unit lost and the deciding attack with
   *  its chance. Null when the last banner did not come in the game's final turn. */
  static GameOver.Finish finish(Game g) {
    Side w = g.winner(); if (w == null) return null;
    List<Msg> bl = g.bannerLog(w); List<Integer> bt = g.bannerTurns(w);
    if (bl.isEmpty() || bt.size() != bl.size()) return null;
    int lastT = bt.get(bt.size() - 1), inTurn = 0;
    if (lastT != (g.turn() + 1) / 2) return null;
    for (int i = bt.size() - 1; i >= 0 && bt.get(i) == lastT; i--) if (!"banner.start".equals(bl.get(i).key)) inTurn++;
    Msg last = bl.get(bl.size() - 1);
    GameOver.Finish f;
    if ("banner.capture".equals(last.key) || "banner.hold".equals(last.key)) {
      f = new GameOver.Finish(inTurn >= 3 ? GameOver.Finish.Kind.STORM : GameOver.Finish.Kind.OBJECTIVE);
      f.banners = inTurn; Board.Hex h = last.args.length > 0 && last.args[0] instanceof Board.Hex ? (Board.Hex) last.args[0] : heldHex(g, w);
      f.place = h == null ? null : I18n.place(g, h);
      return f.kind == GameOver.Finish.Kind.OBJECTIVE && f.place == null ? null : f;
    }
    Piece lost = null;
    if ("banner.piece".equals(last.key) && last.args.length > 0 && last.args[0] instanceof Msg.P) {
      try { lost = g.piece(((Msg.P) last.args[0]).id); } catch (RuntimeException e) { lost = null; }
    }
    int before = 0; boolean noRetreat = false;
    if (lost != null) {   // the blocks it had before the last hit, and whether that hit was a retreat it could not make
      List<Msg> l = g.logMsgs(); int e = -1;
      for (int i = l.size() - 1; i >= 0; i--) if (("log.eliminated".equals(l.get(i).key) || "log.leaderEliminated".equals(l.get(i).key)) && isP(l.get(i), lost)) { e = i; break; }
      before = lost.startBlocks;
      for (int i = e - 1; i >= 0; i--) {
        Msg x = l.get(i); if (!isP(x, lost)) continue;
        if ("log.retreatBlocked".equals(x.key) && i > e - 4) noRetreat = true;
        if ("log.loses".equals(x.key) && x.args.length > 2 && x.args[2] instanceof Integer) { before = (Integer) x.args[2]; break; }
      }
    }
    GameOver.Finish.Kind k = inTurn >= 3 ? GameOver.Finish.Kind.STORM
        : lost == null ? GameOver.Finish.Kind.OTHER
        : lost.isLeader() ? GameOver.Finish.Kind.LEADER
        : noRetreat ? GameOver.Finish.Kind.NO_RETREAT
        : before == 1 ? GameOver.Finish.Kind.PICKED_OFF : GameOver.Finish.Kind.OTHER;
    f = new GameOver.Finish(k); f.banners = inTurn;
    if (lost != null) {
      f.unit = lost.isLeader() ? I18n.piece(g, lost) : unitPhrase(g, lost);
      for (int i = g.rolls.size() - 1; i >= 0; i--) {   // the deciding attack: the winner's last roll at that unit
        Game.Roll r = g.rolls.get(i);
        if (r.side != w || r.targetId != lost.id || r.title == null || !r.title.key.startsWith("roll.") || r.title.args.length < 1 || !(r.title.args[0] instanceof Msg.P)) continue;
        Piece a; try { a = g.piece(((Msg.P) r.title.args[0]).id); } catch (RuntimeException ex) { break; }
        if (a.isLeader() || a.kind == null) break;
        f.attackers = I18n.t(RANGED.contains(r.title.key) ? "ui.flow.lead.byFire" : "ui.flow.lead.byMelee", unitPhrase(g, a));
        if (!noRetreat && !lost.isLeader() && r.hitFaces != null && !r.hitFaces.isEmpty() && !r.faces.isEmpty()) {
          double[] d = new double[r.faces.size()]; Arrays.fill(d, r.hitFaces.size() / 6.0);
          f.chance = ccue.results.LuckShare.atLeast(d, Math.max(1, before));
        }
        break;
      }
    }
    return f;
  }
  static boolean isP(Msg x, Piece p) { return x.args.length > 0 && x.args[0] instanceof Msg.P && ((Msg.P) x.args[0]).id == p.id; }
  /** A hex of an objective the winner holds now (hold banners name no hex). */
  static Board.Hex heldHex(Game g, Side w) {
    for (ccmue.engine.Scenario.Hold hd : g.scenario.holds)
      for (Board.Hex h : hd.hexes) for (Piece p : g.pieces()) if (!p.gone && p.side == w && h.equals(p.hex)) return h;
    return null;
  }
  /** "a Byzantine Heavy Infantry unit": the game's formal unit name with its article (Mark, 30 Dec 2026). */
  static String unitPhrase(Game g, Piece p) {
    String n = I18n.piece(g, p);   // the formal name, wagons and named units as the log has them
    boolean vowel = !n.isEmpty() && "AEIOUaeiou".indexOf(n.charAt(0)) >= 0;
    return I18n.t(vowel ? "ui.flow.lead.unitAn" : "ui.flow.lead.unit", n);
  }
  @Override public int turns() { return m.game == null ? 0 : m.game.turn(); }
  @Override public int actions() { return m.game == null ? 0 : m.game.historySize(); }
  @Override public MatchScore.Figures figures() { return GameFigures.of(m.game); }
  /** Orders used (as CCN and CCA UE; Mark, 2 Dec 2026: "Add Orders used ... to the game over summary"): units ordered
   *  that then moved or battled, out of the units ordered. */
  @Override public List<ccue.ui.EndDialog.Row> extraRows() {
    Game g = m.game; if (g == null) return Collections.emptyList();
    int[][] ou = g.ordersSoFar();
    int[] bonus = bonusDice(g);
    return Arrays.asList(new ccue.ui.EndDialog.Row(flow("ui.flow.row.bonus"), String.valueOf(bonus[0]), String.valueOf(bonus[1])), new ccue.ui.EndDialog.Row(I18n.t("ui.flow.row.ordersUsed"), I18n.t("ui.flow.row.ordersUsedVal", ou[0][0], ou[0][1]),
        I18n.t("ui.flow.row.ordersUsedVal", ou[1][0], ou[1][1]), null, false, I18n.t("ui.flow.row.ordersUsedTip")));
  }
  /** Core's English for a ui.flow key the module has no words for yet (core v0.177.0; translated once for all games). */
  String flow(String key, Object... args) { String s = text(key, args); return s != null ? s : java.text.MessageFormat.format(GameOver.EN.getOrDefault(key, key), args); }
  /** Bonus combat dice each side added: Battle Bonus (its army sheet's dice) and Shower Shooting (2), from the tokens spent. */
  static int[] bonusDice(Game g) {
    int[] n = new int[2];
    for (Msg x : g.logMsgs()) {
      if (!"log.spendsToken".equals(x.key) || x.args.length < 2 || !(x.args[0] instanceof Side) || !(x.args[1] instanceof Msg.K)) continue;
      Side s = (Side) x.args[0]; String what = ((Msg.K) x.args[1]).key;
      int d = "bfa.BATTLE_BONUS".equals(what) ? g.sheet(s).battleBonus : "bfa.SHOWER_SHOOTING".equals(what) ? 2 : 0;
      n[s == Side.TOP ? 0 : 1] += d;
    }
    return n;
  }

  // ---- commandsandcolors.net: Log result (core v0.177.0; Mark, 30 Dec 2026, "go with this")
  @Override public boolean sitePages() { return true; }
  @Override public String scenarioPage() { return m.game == null ? null : ccmue.ui.BattleNotes.scenarioUrl(m.game.scenario); }
  @Override public java.time.LocalDate endDate() { return ccue.results.GameEnd.live(0).date(); }
  @Override public String botName() { return m.game != null && ccue.seat.SeatPlayers.choice(m.game.options()) != null ? "Varrobot" : null; }
  /** Each die a side threw for hits, as its chance (the faces that would have scored over the die's six), Leader checks
   *  and other rolls not for hits left out. */
  @Override public double[] dieChances(int side) {
    Game g = m.game; if (g == null) return null;
    List<Double> l = new ArrayList<>();
    for (Game.Roll r : g.rolls) if (r.side == side(side) && r.hitFaces != null) for (int i = 0; i < r.faces.size(); i++) l.add(r.hitFaces.size() / 6.0);
    double[] out = new double[l.size()]; for (int i = 0; i < out.length; i++) out[i] = l.get(i);
    return out;
  }
  /** The site's figures as the module carries them (scenarios/cnet.tsv): games logged, Top Army wins, Bottom Army wins. */
  @Override public int[] siteFigures() {
    if (m.game == null) return null;
    String[] c = ccmue.ui.Scenarios.cnet(m.game.scenario.code);
    if (c == null) return null;
    try {
      int games = Integer.parseInt(c[3].trim());
      double top = c[5].trim().isEmpty() ? 0 : Double.parseDouble(c[5].trim()), bottom = c[7].trim().isEmpty() ? 0 : Double.parseDouble(c[7].trim());
      return new int[] { games, (int) Math.round(games * top / 100), (int) Math.round(games * bottom / 100) };
    } catch (RuntimeException e) { return null; }
  }
  @Override public String gameKey() { String k = m.game == null ? null : key(m.game); return k == null ? "" : k; }
  @Override public int bannersNeeded() { return m.game == null ? 0 : m.game.scenario.banners; }
  @Override public Collection<String> options() { return m.game == null ? Collections.emptySet() : m.game.options(); }
  @Override public boolean canStart() { return !Edition.GUEST; }
  @Override public boolean busy() { return m.panel != null && m.panel.board().busy(); }
  @Override public boolean tie(MatchScore.Tie t) { VASSAL.configure.BooleanConfigurer b = ties.get(t); return b == null ? t.standard() : Boolean.TRUE.equals(b.booleanValue()); }
  @Override public void setTie(MatchScore.Tie t, boolean on) { VASSAL.configure.BooleanConfigurer b = ties.get(t); if (b != null) b.setValue(on); }

  /** Play again, Swap sides, or the next game of a Match: the same battle with the same choices, started at once. */
  @Override public void restart(boolean swap, boolean asMatch) {
    m.showAll();
    Game g = m.game; if (g == null || m.scenarioName == null) return;
    if (Edition.GUEST) { m.panelFlash(I18n.t("ui.guest.cannotStart")); return; }
    if (swap && m.opponentPresent()) { m.panelFlash(I18n.t("ui.flow.swapOnline")); return; }   // online: the players change seats themselves first
    if (asMatch) over.matchTag();   // the starter's tie-breaks, for both players (Mark, 30 Dec 2026)
    Set<String> o = new TreeSet<>();
    for (String x : g.options()) if (!x.startsWith("DICE:") && !x.startsWith(MatchScore.OPTION) && !x.equals(ccmue.engine.HiddenHands.OPTION)) o.add(x);
    ccue.seat.SeatPlayers.Choice ai = ccue.seat.SeatPlayers.choice(g.options());
    if (swap && ai != null) {   // the computer takes the side the player leaves
      o.removeIf(x -> x.startsWith("AI:"));
      for (String x : g.options()) if (x.startsWith("AI:")) o.add("AI:" + Side.valueOf(ai.side).other().name() + x.substring(3 + ai.side.length()));
    }
    if (asMatch) {
      o.removeIf(x -> x.startsWith(MatchScore.OPTION));
      o.add(over.nextMatchOption(Integer.toHexString(g.encodedHistory().get(0).hashCode() & 0x7fffffff), GameFigures.of(g)));
    }
    if (g.diceGame() != null) o.add("SECURE_DICE");   // the new game gets its own dice from the service, as this one did
    Side mine = m.mySide();
    over.close();
    AutoLog.flush(); battleLog();
    if (swap && mine != null && !m.isHotSeat()) m.claimSide(CCMUEModule.toChoice(CCMUEModule.rosterName(mine.other())));
    acted = false;
    m.startNew(m.scenarioName, o);
    m.startGame();
  }

  /** Save and exit: Vassal's own Save As (a .vsav beside the log by default), then the game closes. */
  @Override public void saveAndExit() {
    over.close();
    AutoLog.flush(); battleLog();
    try {
      VASSAL.build.module.GameState gs = GameModule.getGameModule().getGameState();
      javax.swing.Action save = (javax.swing.Action) ccue.vassal.VassalHooks.field("VASSAL.build.module.GameState", "saveGameAs").get(gs);
      javax.swing.Action close = (javax.swing.Action) ccue.vassal.VassalHooks.field("VASSAL.build.module.GameState", "closeGame").get(gs);
      if (save != null) save.actionPerformed(new java.awt.event.ActionEvent(m.holder, 0, "save"));
      if (close != null) close.actionPerformed(new java.awt.event.ActionEvent(m.holder, 0, "close"));
    } catch (Exception | LinkageError e) { m.panelFlash(String.valueOf(e.getMessage())); }
  }
}
