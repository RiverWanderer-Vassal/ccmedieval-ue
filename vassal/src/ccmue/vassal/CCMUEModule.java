// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;
import ccue.vassal.ServerPlay;
import ccue.engine.Side;
import ccue.engine.Fair;
import ccue.vassal.DiceService;

import ccmue.engine.Action;
import ccmue.engine.*;
import ccmue.engine.Types.*;
import ccmue.ui.*;
import java.awt.*;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.*;
import java.util.List;
import javax.swing.*;
import VASSAL.build.AbstractConfigurable;
import VASSAL.build.Buildable;
import VASSAL.build.GameModule;
import VASSAL.build.module.GameComponent;
import VASSAL.build.module.PlayerRoster;
import VASSAL.build.module.documentation.HelpFile;
import VASSAL.command.Command;
import VASSAL.command.CommandEncoder;
import VASSAL.command.NullCommand;

/**
 * Commands & Colors: Medieval - Ultimate Edition for Vassal — the rules-enforced game, hosted in VASSAL.
 *
 * VASSAL provides the window, chat, server play, PBEM logs and save files; the rules engine (ccmue.engine) holds the
 * game. Every player input is one engine Action, carried in an {@link ActionCmd} with the dice and draws its
 * originating client generated, so all clients, logs and saves replay to the same state. Saves store the scenario
 * code and the action history ({@link StateCmd}).
 *
 * Sides: VASSAL's player roster has "Top", "Bottom" and "Solo". CCM armies change with every scenario (Byzantine,
 * Roman, Greek…), so the roster names the scenario's two positions, as its set-up map does: Top is the army whose
 * baseline is the top edge in the published scenario, Bottom the other. The module shows them with the army's name
 * ("Top: Sassanid").
 */
public final class CCMUEModule extends AbstractConfigurable implements GameComponent, CommandEncoder, Controller {
  static final String P_ACTION = "CCMUEA\t", P_STATE = "CCMUES\t", P_REQUEST = "CCMUEQ\t", P_REPLY = "CCMUEY\t", P_SEATS = "CCMUEP\t";
  /** The pointer (Pointer.java), live: who, where, x, y, flashing, on; never logged. Its flashes in the log (by email).
   *  Older modules skip both. */
  static final String P_POINTER = "CCMUEX\t", P_POINTMARK = "CCMUEM\t";
  /** A shared line of sight thread (never logged; core LosThread). */
  static final String P_LOS = "CCMUEH\t";
  /** The scenario's own text (and battle notes) sent and saved just before the state line: the Guest Module has no
   *  scenario library, so a game it joins or opens carries its scenario (from 0.0.26; older modules skip it). */
  static final String P_TEXT = "CCMUET\t";
  static final String P_VERSION = "CCMUEV\t";   // the module a game was made with and the oldest that can play it (Versions)
  static final String P_CLOCKS = "CCMUEC\t";
  /** The game's wall-clock times (core GameTimes; core standard "Every action's time in the game's files", as CCN's CCN6T,
   *  CCA's CCAUEI, CCSB's CCSB6T): the whole record in every save and online state, and in the starting state of the log
   *  being written, kept current, so one log holds the whole game with its times. Older modules skip it and the actions are
   *  untouched. Never rename it. */
  static final String P_TIMES = "CCMUEI\t";
  public static final String VERSION = "0.0.172";
  /** The module's full name, as the version messages give it. */
  static final String MODULE_NAME = "Commands & Colors: Medieval - Ultimate Edition for Vassal";
  /** Names the module had before (Vassal keeps each module's preferences in a file named after it), newest first. */
  static final String[] OLD_NAMES = { "Commands & Colors: Medieval UE", "Commands & Colors: Medieval - UE" };
  /**
   * The module was renamed "Commands & Colors: Medieval - Ultimate Edition for Vassal" (Mark, 30 Dec 2026: "preserve
   * settings please"): on the first start under the new name, the preferences saved under the old one (player name and
   * password, Quick setup answers, display settings) are carried over, so nothing has to be set again. The old file is
   * left as it is, so an older build still finds its settings. As CCA UE's and CCN UE's migratePrefs.
   */
  static void migratePrefs(GameModule gm) {
    try {
      VASSAL.preferences.Prefs prefs = gm.getPrefs();
      File now = prefs.getFile();
      if (now == null) return;
      Properties mine = new Properties();   // what is saved under the module's name now; an empty value (a default Vassal
      // may already have written, such as SecretName=) is no setting, so it never hides the player's old one
      if (now.exists()) {
        Properties onDisk = new Properties();
        try (FileInputStream in = new FileInputStream(now)) { onDisk.load(in); }
        for (String k : onDisk.stringPropertyNames()) if (!onDisk.getProperty(k).isEmpty()) mine.setProperty(k, onDisk.getProperty(k));
      }
      for (String k : mine.stringPropertyNames()) if (k.startsWith("ccmue.")) return;   // already has this module's settings
      for (String old : OLD_NAMES) {
        File f = new File(now.getParentFile(), VASSAL.preferences.Prefs.sanitize(old));
        if (!f.exists() || f.equals(now)) continue;
        Properties p = new Properties();
        try (FileInputStream in = new FileInputStream(f)) { p.load(in); }
        // written to the new file at once: Vassal's Prefs.save() reads the file again and keeps only what is in it or
        // registered by then, so values held only in memory would be lost; anything already saved under the new name wins
        Properties merged = new Properties(); merged.putAll(p); merged.putAll(mine);
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(now)) { merged.store(out, null); }
        Properties stored = ccue.vassal.VassalHooks.storedPrefs(prefs);
        for (String k : p.stringPropertyNames()) {
          if (mine.containsKey(k)) continue;
          VASSAL.configure.Configurer c = prefs.getOption(k);
          if (c != null) c.setValue(p.getProperty(k)); else if (stored != null) stored.setProperty(k, p.getProperty(k));
        }
        return;   // the old file is left as it was, so an older build still finds its settings
      }
    } catch (Exception | LinkageError e) { /* the settings start afresh */ }
  }
  /** Turn-based games held on the server, with Discord notes and game channels (ServerPlay, from CCN UE; Mark,
   *  29 Dec 2026: "the same level of integration as 12 days"). */
  final ccue.vassal.ServerPlay server = new ccue.vassal.ServerPlay(new ServerHost(this));
  /** Why the last action received failed this computer's rules check, or null; and why the last loadState could not
   *  rebuild its history. A turn-based game reports another seat's refused move to the server's audit page. */
  volatile String refusedWhy, rebuildWhy;
  /** A computer player holds a side (bot games never go on the server: core principle). */
  /** Varrobot's small robot head, before its name in the player's place on its side's army bar. */
  @Override public java.awt.image.BufferedImage avatar(Side s) {
    if (game == null || s == null) return null;
    ccue.seat.SeatPlayers.Choice c = ccue.seat.SeatPlayers.choice(game.options());
    return c != null && s.name().equals(c.side) ? ccmue.ui.BotBadge.get() : null;
  }
  boolean computerGame() { return game != null && ccue.seat.SeatPlayers.choice(game.options()) != null; }
  /** "0.0.39" against "0.0.40": negative when a is older. */
  static int compareVersions(String a, String b) {
    String[] x = a.split("\\."), y = b.split("\\.");
    for (int i = 0; i < Math.max(x.length, y.length); i++) {
      int p = i < x.length ? verPart(x[i]) : 0, q = i < y.length ? verPart(y[i]) : 0;
      if (p != q) return Integer.compare(p, q);
    }
    return 0;
  }
  private static int verPart(String s) { try { return Integer.parseInt(s.replaceAll("[^0-9].*$", "")); } catch (NumberFormatException e) { return 0; } }
  /** The name shown in games: signed in with Discord, the account's player name; else the Quick setup's name, else Vassal's. */
  static String localName() {
    try { String an = ccue.vassal.AccountIdentity.get().name(); if (an != null && !an.isEmpty()) return an; } catch (RuntimeException e) { /* not yet */ }
    String n = quickSetup != null ? quickSetup.displayName() : null;
    if (n == null || n.isEmpty()) { Object rn = GameModule.getGameModule().getPrefs().getValue(GameModule.REAL_NAME); n = rn == null ? "" : rn.toString(); }
    return n.isEmpty() ? "Player" : n;
  }
  /** Turn-based games waiting for this player: asked when the Start Screen shows (at most every two minutes) and every
   *  five minutes while the module runs; the Start Screen is redrawn with the count, the Dock icon shows it, and the
   *  first time a session the chat says so too (as CCN UE). */
  boolean waitingAnnounced; javax.swing.Timer waitingTimer;
  void checkServerGames() {
    if (java.awt.GraphicsEnvironment.isHeadless()) return;
    if (waitingTimer == null) {
      waitingTimer = new javax.swing.Timer(300_000, e -> { ServerPlay.checkedAt = 0; checkServerGames(); });
      waitingTimer.start();
    }
    if (System.currentTimeMillis() - ServerPlay.checkedAt < 120_000) return;
    ServerPlay.checkedAt = System.currentTimeMillis();
    ServerPlay.checkWaiting(() -> {
      java.util.List<String> w = ServerPlay.waiting; int n = w == null ? 0 : w.size();
      ServerPlay.badge(GameModule.getGameModule().getPlayerWindow());   // the count on the Dock icon, as Mail's
      if (StartScreen.showing() && StartScreen.shownWaiting != n) StartScreen.show(this);
      if (n == 0 || waitingAnnounced) return;
      waitingAnnounced = true; GameModule.getGameModule().warn(I18n.t(n == 1 ? "ui.server.waitingChat1" : "ui.server.waitingChat", n));
    });
  }
  /** A turn-based game that could not be held on the server goes on with log files: where the log is. */
  void byEmailNote() {
    java.io.File f = AutoLog.current;
    JOptionPane.showMessageDialog(holder, I18n.t("ui.email.note", f == null ? I18n.t("ui.email.noLog") : f.getName(), f == null ? AutoLog.base().getPath() : f.getParent()), I18n.t("ui.where.EMAIL"), JOptionPane.INFORMATION_MESSAGE);
  }
  /** GMT's published rule books (gmtgames.com, Commands & Colors: Medieval 2nd printing and Expansion 1 pages, read
   *  12 Dec 2026). */
  /** The solo systems' rules (GMT's own copies): CDG Solo System Pack 2 rules and playsheets (C&C Medieval's), Power of Three (published for C&C Napoleonics). */
  static final String CDG_RULES_URL = "https://gmtwebsiteassets.s3.us-west-2.amazonaws.com/CDG_Solo_Pack2/CDG_Solo_Pack2_Final_Rules.pdf",
      CDG_SHEET_URL = "https://gmtwebsiteassets.s3.us-west-2.amazonaws.com/CDG_Solo_Pack2/CDG_Solo_System_Pack2_Playsheets.pdf",
      PO3_URL = "https://gmtwebsiteassets.s3-us-west-2.amazonaws.com/ccn/2-1-21UpdatedSoloNapoleonicsupdate.pdf";
  static final String RULES_BASE_URL = "https://gmtwebsiteassets.s3.us-west-2.amazonaws.com/CCMedieval/CCMedieval_RULES-2023+web.pdf",
      RULES_CRUSADES_URL = "https://gmtwebsiteassets.s3.us-west-2.amazonaws.com/CCMedieval_Crusades1/CC_CRUSADER_RULES-2024-Final.pdf";
  /** GMT Games' Fan Creation Policy notice (Mark, 12 Dec 2026): these three lines, in Help › About (wrapped, never cut
   *  off), LICENSE.txt and the README. */
  public static final String[] GMT_NOTICE = {
      "Vassal module produced under GMT Games' Fan Creation Policy (gmtgames.com/t-licensing.aspx).",
      "All original game content for Commands & Colors: Medieval is copyright and TM GMT Games, LLC, and may be used only under that policy.",
      "An unofficial community project; not an official GMT Games release." };
  /** About's last line in place of the notice's third (Mark, 12 Dec 2026: "let's not keep repeating 'unofficial'"; the
   *  About picture's old wording, "nice and succinct"). LICENSE.txt and the README keep the notice's three lines. */
  static final String ABOUT_UNOFFICIAL = "Unofficial: not a GMT product, and not endorsed by GMT Games or Richard Borg.";
  /** GMT's notice as About shows it (an HTML line, which wraps; Mark, 12 Dec 2026): "Produced under GMT Games' Fan
   *  Creation Policy", the policy's name a link ({@link ccmue.ui.AboutLinks}), the copyright line, and
   *  {@link #ABOUT_UNOFFICIAL}. */
  static String gmtNoticeHtml() {
    return "Produced under GMT Games' " + ccmue.ui.AboutLinks.POLICY_LINK + ".<br>"
        + GMT_NOTICE[1].replace("&", "&amp;").replace("<", "&lt;") + "<br>" + ABOUT_UNOFFICIAL;
  }
  static final String ROSTER_TOP = "Top", ROSTER_BOTTOM = "Bottom";

  static CCMUEModule instance;
  /** The scenario's code (the key saves and logs carry). */
  String scenarioName;
  Game game;
  GamePanel panel;
  JPanel holder;
  JPanel startCard;
  int requestSeq;
  /** This session's prefix for request ids: random, never GameModule.getUserId(), which is the player's VASSAL password
   *  (cc-ue-core docs/fair-play.md, "The player's password"; CCA 0.1.84). */
  static final String REQ = Fair.nonce().substring(0, 12);
  final Map<String, Action> pendingOverrides = new HashMap<>();

  // ---------------------------------------------------------------- secure dice between the two clients (see Fair)
  /** This client's chain for this session: its secret, its published commitment and the links used so far. */
  String mySecret, myCommit; int myUsed;
  /** The opponent's commitment and the furthest link of it seen this session (later answers must go further down). */
  String peerCommit, peerMax;
  /** Actions waiting for the opponent's answer: request id -> action (with the value sent). */
  final Map<String, Action> rollPending = new HashMap<>();
  final Map<String, String> rollValue = new HashMap<>(), rollPin = new HashMap<>();
  /** Actions waiting for the opponent's commitment before they can be sent as requests. */
  final List<Action> awaitingCommit = new ArrayList<>();
  javax.swing.Timer rollTimer;
  static final int ROLL_WAIT_MS = 20000;

  void resetSecure() { mySecret = myCommit = peerCommit = peerMax = null; myUsed = 0; rollPending.clear(); rollValue.clear(); awaitingCommit.clear(); if (rollTimer != null) rollTimer.stop(); }
  void sendCommit() {
    if (mySide() == null || GameModule.getGameModule().getServer() == null) return;
    if (mySecret == null) { mySecret = Fair.secret(); myCommit = Fair.link(mySecret, 0); myUsed = 0; }
    GameModule.getGameModule().getServer().sendToOthers(new RequestCmd("c" + (++requestSeq), "COMMIT", mySide().name(), myCommit));
  }
  /** Both players online with sides: rolls and draws are agreed between the two clients. */
  boolean securePlay() { return game != null && game.options().contains("SEEDED") && opponentPresent(); }
  /** Would this action roll dice or draw cards? (tried on a copy of the game) */
  boolean needsRandom(Action a) {
    try { Game copy = game.trial(); copy.applyRecorded(Action.decode(a.core())); return copy.lastStepRevealed(); }
    catch (RuntimeException ex) { return false; }
  }
  void requestRoll(Action a) {
    if (peerCommit == null) { awaitingCommit.add(a); sendCommit(); startRollTimer(); return; }
    String id = REQ + "-r" + (++requestSeq), value = Fair.nonce();
    rollPending.put(id, a); rollValue.put(id, value); rollPin.put(id, peerCommit);
    GameModule.getGameModule().getServer().sendToOthers(new RequestCmd(id, "ROLL", mySide().name(), a.core() + "\u0001" + value + "\u0001" + peerCommit));
    panelFlash(I18n.t("ui.module.secureWaiting"));
    startRollTimer();
  }
  void startRollTimer() {
    if (rollTimer == null) { rollTimer = new javax.swing.Timer(ROLL_WAIT_MS, e -> rollTimeout()); rollTimer.setRepeats(false); }
    rollTimer.restart();
  }
  /** No answer from the opponent's client: the player may roll here instead (marked unsecured). */
  void rollTimeout() {
    if (rollPending.isEmpty() && awaitingCommit.isEmpty()) return;
    List<Action> waiting = new ArrayList<>(rollPending.values()); waiting.addAll(awaitingCommit);
    int ok = JOptionPane.showConfirmDialog(holder, I18n.t("ui.module.secureNoAnswer"), I18n.t("ui.module.secureTitle"), JOptionPane.YES_NO_OPTION);
    if (ok != JOptionPane.YES_OPTION) { startRollTimer(); return; }
    rollPending.clear(); rollValue.clear(); awaitingCommit.clear();
    for (Action a : waiting) { try { actLocal(Action.decode(a.core())); } catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); } }
  }
  /** The opponent's client asks for our answer: check it, make the seed, apply the action and send it to everyone. */
  void answerRoll(RequestCmd r) {
    String[] p = r.payload.split("\u0001");
    if (p.length != 3 || myCommit == null || !p[2].equals(myCommit)) { GameModule.getGameModule().getServer().sendToOthers(new ReplyCmd(r.id, false)); sendCommit(); return; }
    Action x;
    try {
      x = Action.decode(p[0]);
      Decision d = game.decision();
      if (x.type != Action.Type.OVERRIDE && x.type != Action.Type.CONCEDE && (d == null || d.side == null || !d.side.name().equals(r.from))) throw new IllegalArgumentException("not their decision");
      String link = Fair.link(mySecret, myUsed + 1);
      x.withSeed('P', Fair.seed(p[1], link, x.core()), p[1] + ":" + link + ":" + myCommit);
      game.applyRecorded(x);
      myUsed++;
      timelineAction(false);
    } catch (RuntimeException ex) { GameModule.getGameModule().getServer().sendToOthers(new ReplyCmd(r.id, false)); return; }
    GameModule.getGameModule().sendAndLog(new ActionCmd(r.from, x.encode()));
    AutoLog.flushSoon();
    if (panel != null) panel.refresh();
  }
  /** A secured action arrived: if it answers one of ours, its link must be a fresh one of the opponent's chain. */
  void checkSecured(Action a) {
    if (a.provenance() != 'P' || a.proof() == null) return;
    String[] f = a.proof().split(":");
    if (f.length != 3) return;
    String core = a.core();
    String done = null; for (Map.Entry<String, Action> e : rollPending.entrySet()) if (e.getValue().core().equals(core)) done = e.getKey();
    if (done == null) return;
    boolean ok = f[0].equals(rollValue.get(done)) && f[2].equals(peerCommit) && Fair.stepsTo(f[1], peerMax == null ? peerCommit : peerMax, Fair.CHAIN) > 0;
    rollPending.remove(done); rollValue.remove(done);
    if (ok) peerMax = f[1];
    else GameModule.getGameModule().warn(I18n.t("ui.module.secureFailed"));
    if (rollPending.isEmpty() && rollTimer != null) rollTimer.stop();
  }

  public static CCMUEModule getInstance() { return instance; }

  // ---------------------------------------------------------------- Buildable / Configurable

  @Override public String[] getAttributeNames() { return new String[0]; }
  @Override public String[] getAttributeDescriptions() { return new String[0]; }
  @Override public Class<?>[] getAttributeTypes() { return new Class<?>[0]; }
  @Override public void setAttribute(String key, Object value) { }
  @Override public String getAttributeValueString(String key) { return null; }
  @Override public Class<?>[] getAllowableConfigureComponents() { return new Class<?>[0]; }
  @Override public HelpFile getHelpFile() { return null; }
  public static String getConfigureTypeName() { return "CCM Ultimate Edition rules engine"; }
  @Override public void removeFrom(Buildable parent) { ccue.vassal.UeDiscordStatus.stop(); }

  /** The module's tab in VASSAL's Preferences. */
  /** The four Settings tabs, the same in every UE game (core SettingsTabs; Mark, 30 Dec 2026): PREFS_TAB is Game Setup. */
  static String PREFS_TAB = "Game Setup", UI_TAB = "Game Display", SYSTEM_TAB = "Game System", MANUAL_TAB = "Game Manual";

  @Override public void addTo(Buildable parent) {
    instance = this;
    Fair.SERVICE_MODULE = "CCMue";   // this module's label on the Fair Play dice service (core docs/fair-play.md)
    ccue.vassal.HangWatch.start("CCM UE " + VERSION, AutoLog::base);   // a stuck event thread: every thread's stack written to the logs folder (core HangWatch)
    ccue.ui.WindowRules.install();   // no window of the module above another program's (core WindowRules)
    ccmue.ui.BoardCanvas.stepsWaiting = this::stepsWaiting;   // the board is busy while received steps wait their turn
    BugReports.install(); BugReports.installFeedback();   // errors in this module's code come to its own issue form first (VASSAL 3.8 bug handlers)
    GameModule gm = GameModule.getGameModule();
    ccue.vassal.VassalHooks.guard("old settings", () -> migratePrefs(gm));   // settings saved under the module's old name carried over, before any is read (Mark, 30 Dec 2026)
    // text bundles and scenarios live in the module archive (VASSAL's class loader does not serve them as resources)
    Text.setResourceLoader(name -> { try { return gm.getDataArchive().getInputStream(name); } catch (IOException e) { return null; } });
    Scenarios.setLoader(name -> { try { return gm.getDataArchive().getInputStream(name); } catch (IOException e) { return null; } });
    if (!Edition.GUEST) Scenarios.setUserTexts(UserScenarios::texts);   // My scenarios (Save scenario): the Full module only
    Text.setOverrides(lang -> {   // reviewers' corrections: <VASSAL conf dir>/ccmue/ccmue_<lang>.properties
      File f = new File(VASSAL.Info.getConfDir(), "ccmue/ccmue_" + lang + ".properties");
      try { return f.exists() ? new FileInputStream(f) : null; } catch (IOException e) { return null; }
    });
    I18n.setLanguage(VASSAL.i18n.Resources.getLocale().getLanguage());
    PREFS_TAB = ccue.ui.SettingsTabs.name(ccue.ui.SettingsTabs.Tab.SETUP, I18n::t); UI_TAB = ccue.ui.SettingsTabs.name(ccue.ui.SettingsTabs.Tab.DISPLAY, I18n::t);
    SYSTEM_TAB = ccue.ui.SettingsTabs.name(ccue.ui.SettingsTabs.Tab.SYSTEM, I18n::t); MANUAL_TAB = ccue.ui.SettingsTabs.name(ccue.ui.SettingsTabs.Tab.MANUAL, I18n::t);
    // the tabs in the standard order before any setting (core SettingsOrder, v0.226.0): Medieval has no Manual play, so no Manual tab
    ccue.vassal.SettingsOrder.open(gm.getPrefs(), I18n::t, ccue.ui.SettingsTabs.Tab.DISPLAY, ccue.ui.SettingsTabs.Tab.SETUP, ccue.ui.SettingsTabs.Tab.SYSTEM);
    end.prefs(gm, PREFS_TAB);   // the Match tie-breaks; the diagnostic files follow the log (core GameOver, GameFiles)
    gm.addCommandEncoder(this);
    gm.getGameState().addGameComponent(this);
    // pictures from art/ and sounds from sounds/, never images/: Vassal slices every picture in images/ into tiles on a
    // new version's first opening, and nothing here draws from its tiles (core standards, "Art outside images/"; 0.0.98).
    // A module built before keeps them in images/, which is read too.
    Art.setLoader(name -> {
      boolean sound = name.matches("(?i).+\\.(wav|mp3|ogg|aiff?)");
      for (String dir : sound ? new String[] { "sounds/", "images/" } : new String[] { "art/", "images/" })
        try { return gm.getDataArchive().getInputStream(dir + name); } catch (IOException e) { }
      return null;
    });
    holder = new JPanel(new CardLayout());
    holder.setMinimumSize(new Dimension(300, 200));
    holder.add(new JPanel(), "empty");
    // VASSAL's chat (server play, PBEM messages) where the player chose: below the game, beside it, in its own window or
    // folded to the typing line (core ChatPlace, standard "Where the chat sits", as CCN and CCA)
    JComponent chat = gm.getChatter();
    gm.getPlayerWindow().getControlPanel().add(ccue.vassal.ChatPlaceLink.install("ccmue", UI_TAB, I18n::t, holder), BorderLayout.CENTER);
    ScreenLayoutsCcm.install(gm);   // a layout for each set of screens (core ScreenLayouts)
    // the chat indexed with the game's position ([t3.2.57]) and saved beside the game's log (core ChatLog, v0.10.0)
    ccue.vassal.ChatLog.position = () -> game == null || game.historySize() == 0 ? null : "t" + game.turn() + "." + game.phase().ordinal() + "." + (game.historySize() - 1);
    if (chat != null) ccue.vassal.ChatLog.install(chat);
    AutoLog.names = () -> game == null ? null : new String[] { game.scenario.code, logPlayer(Side.TOP), logPlayer(Side.BOTTOM), gameKey(game), ccmue.ui.Tournaments.logName(game) };
    if (!Edition.GUEST) {   // tournament schedules (core ccue.tournament): the approved ones fetched at most once a day, off the event thread
      ccmue.ui.Tournaments.init(VERSION, new File(VASSAL.Info.getConfDir(), "ccmue/tournaments").toPath());
      Thread tf = new Thread(ccmue.ui.Tournaments::refresh, "CCM tournaments"); tf.setDaemon(true); tf.start();
      // who the player is in a tournament: their Discord sign-in, the commandsandcolors.net name kept with it (Mark, 29 Dec
      // 2026) and the secret their tournament codes come from (core TournamentSignIn)
      ccue.vassal.TournamentSignIn.wire(ccmue.ui.Tournaments.P, holder, I18n::t);
    }
    computerSeatSetUp(gm);   // Varrobot, the computer opponent (core computer seat; not in a Guest build)
    StartScreen.installPrefs(gm, SYSTEM_TAB);
    if (updatesPublished()) {   // a check for a new version at start-up (core ModuleUpdate; on by default)
      updateCheckPref = new VASSAL.configure.BooleanConfigurer("ccmue.UPDATE_CHECK", StartScreen.st("update.checkPref"), Boolean.TRUE);
      addOpt(gm, SYSTEM_TAB, updateCheckPref);
    }
    // core Quick setup (play levels): the answers, and the name shown in games; a new install sees it first
    newInstall = gm.getPrefs().getValue("ccmue.QUICK_SETUP") == null;
    quickSetup = ccue.vassal.QuickSetupLink.install("ccmue", SYSTEM_TAB, I18n::t);
    ccue.vassal.VassalHooks.guard("Discord status", this::startDiscord);
    hoverStays();
    // display options in File > Preferences > CCM Ultimate Edition (persisted by VASSAL)
    java.util.Map<ViewOptions.Opt, VASSAL.configure.Configurer> optCfgs = new java.util.EnumMap<>(ViewOptions.Opt.class);
    final String[] diceNames = { I18n.t("ui.diceAnim.TABLE"), I18n.t("ui.diceAnim.TRAY") };
    for (ViewOptions.Opt o : ViewOptions.Opt.values()) {
      if (o == ViewOptions.Opt.DICE_ON_BOARD) {   // "Dice animation: To the table / To the dice tray", a choice (core standard "The same option, the same words")
        Object old = gm.getPrefs().getStoredValue("ccmue.DICE_ON_BOARD");   // the old tick carries over once
        VASSAL.configure.StringEnumConfigurer dc = new VASSAL.configure.StringEnumConfigurer("ccmue.DICE_ANIMATION", PREF_SUB_MARK + I18n.t("ui.diceAnim"), diceNames);
        dc.setValue(diceNames["false".equals(String.valueOf(old)) ? 1 : 0]);
        addOpt(gm, UI_TAB, dc);
        Runnable ap = () -> ViewOptions.setQuiet(o, diceNames[0].equals(dc.getValueString()));
        ap.run(); dc.addPropertyChangeListener(e -> ap.run());
        optCfgs.put(o, dc);
        continue;
      }
      // a sub-option directly under its parent with the branch mark (core standard of 14 Dec 2026); keys unchanged
      VASSAL.configure.BooleanConfigurer cfg = new VASSAL.configure.BooleanConfigurer("ccmue." + o.pref(), (ViewOptions.PARENT.containsKey(o) ? PREF_SUB_MARK : "") + o.text(), o.def);
      // the two hover ticks are kept unseen: Unit details (below) takes their place (core v0.208.0)
      addOpt(gm, o == ViewOptions.Opt.TOOLTIPS || o == ViewOptions.Opt.HOVER_SUMMARY ? null : optTab(o), cfg);
      ViewOptions.setQuiet(o, Boolean.TRUE.equals(cfg.booleanValue()));
      cfg.addPropertyChangeListener(e -> ViewOptions.setQuiet(o, Boolean.TRUE.equals(cfg.booleanValue())));
      optCfgs.put(o, cfg);
    }
    for (java.util.Map.Entry<ViewOptions.Opt, ViewOptions.Opt> e : ViewOptions.PARENT.entrySet()) {   // greyed while the parent is off
      VASSAL.configure.Configurer child = optCfgs.get(e.getKey()), up = optCfgs.get(e.getValue());
      if (child == null || !(up instanceof VASSAL.configure.BooleanConfigurer)) continue;
      VASSAL.configure.BooleanConfigurer pc = (VASSAL.configure.BooleanConfigurer) up;
      subOf(child, () -> Boolean.TRUE.equals(pc.booleanValue()), pc);
    }
    { VASSAL.configure.Configurer tc = optCfgs.get(ViewOptions.Opt.TILT);   // the tilted board: greyed while Labels is chosen (core PieceSizes.tiltFor, v0.237.0)
      if (tc != null) {
        Runnable grey = () -> SwingUtilities.invokeLater(() -> { boolean ok = ViewOptions.tiltView(); for (java.awt.Component x : all(tc.getControls())) if (x instanceof JComponent) { ((JComponent) x).setEnabled(ok); ((JComponent) x).setToolTipText(ok ? null : I18n.t("ui.tilt.notThisView")); } });
        grey.run(); ViewOptions.addListener(grey);
      }
    }
    // ---- Graphics (core v0.97.0 GraphicsPower; standard "Light graphics on slow computers"; Mark, 17 Dec 2026: "not just
    // allow - actually turn off and grey out the option to switch it on"): Automatic (light on a computer measured as
    // slow) / Full / Light; the heavy options greyed with the reason while light, the saved choices kept
    { final String[] gk = { "AUTO", "FULL", "LIGHT" }; final String[] gn = new String[3];
      for (int i = 0; i < 3; i++) gn[i] = I18n.t("ui.light." + gk[i]);
      VASSAL.configure.StringEnumConfigurer gc = new VASSAL.configure.StringEnumConfigurer("ccmue.GRAPHICS", I18n.t("ui.light.pref"), gn);
      gc.setValue(gn[0]); addOpt(gm, UI_TAB, gc);
      Runnable ap = () -> ccue.ui.GraphicsPower.setMode(ccue.ui.GraphicsPower.Mode.valueOf(gk[Math.max(0, java.util.Arrays.asList(gn).indexOf(gc.getValueString()))]));
      ap.run(); gc.addPropertyChangeListener(e -> ap.run());
      // hidden: the real frames found this computer too slow in an earlier session (cleared by choosing Full)
      final VASSAL.configure.BooleanConfigurer slow = new VASSAL.configure.BooleanConfigurer("ccmue.GRAPHICS_SLOW", null, false);
      addOpt(gm, null, slow);
      ccue.ui.GraphicsPower.restore(Boolean.TRUE.equals(slow.booleanValue()));
      ccue.ui.GraphicsPower.setSaver(v -> SwingUtilities.invokeLater(() -> { slow.setValue(v); try { gm.getPrefs().save(); } catch (IOException ignored) { } }));
      gc.addPropertyChangeListener(e -> { if (gn[1].equals(gc.getValueString()) && Boolean.TRUE.equals(slow.booleanValue())) slow.setValue(false); });
      ccue.ui.GraphicsPower.addListener(() -> SwingUtilities.invokeLater(() -> {
        java.util.logging.Logger.getLogger("ccmue").info("CCMue: " + ccue.ui.GraphicsPower.summary());
        ViewOptions.lightChanged(); lightPrefs(optCfgs);
        if (ccue.ui.GraphicsPower.light() && panel != null && game != null) gm.warn(I18n.t("ui.light.now"));
      }));
      lightPrefs(optCfgs);
    }
    measureGraphics();   // light graphics on a slow computer: a battlefield-like drawing timed a few seconds after opening
    ViewOptions.setSaver((o, v) -> {
      if (o == ViewOptions.Opt.DICE_ON_BOARD) gm.getPrefs().setValue("ccmue.DICE_ANIMATION", diceNames[v ? 0 : 1]);
      else gm.getPrefs().setValue("ccmue." + o.pref(), v);
      try { gm.getPrefs().save(); } catch (IOException ignored) { }
    });
    ccue.vassal.VassalHooks.guard("tours", () -> Tours.register(gm));
    FirstBattle.register(gm);   // Start here (core v0.146.0)
    { // the UE dice service's address (for testing another copy of the service; normally left as it is)
      VASSAL.configure.StringConfigurer du = new VASSAL.configure.StringConfigurer("ccmue.DICE_URL", I18n.t("ui.module.diceUrl"), DiceService.url);
      addOpt(gm, SYSTEM_TAB, du);
      if (System.getProperty("ccmue.diceUrl") == null && du.getValueString() != null && !du.getValueString().trim().isEmpty()) DiceService.url = du.getValueString().trim();
      du.addPropertyChangeListener(e -> { String v = du.getValueString(); if (v != null && !v.trim().isEmpty()) DiceService.url = v.trim(); });
      ccue.vassal.FairPlaySignIn.checkAtStart();   // signed in with Discord? new games then tell Fair Play who started them (core v0.95.0)
    }
    { // hover delay: VASSAL's own module-wide setting (General tab), registered here since the battlefield is the module's own
      String label, tab; try { label = VASSAL.i18n.Resources.getString("CounterDetailViewer.delay_prompt"); tab = VASSAL.i18n.Resources.getString("Prefs.general_tab"); }
      catch (RuntimeException e) { label = "Delay before automatic stack display (ms)"; tab = "General"; }
      VASSAL.configure.IntConfigurer hd = new VASSAL.configure.IntConfigurer(VASSAL.build.module.map.CounterDetailViewer.PREFERRED_DELAY, label, ViewOptions.hoverDelay());
      addOpt(gm, tab, hd);
      ViewOptions.setHoverDelay(hd.getIntValue(ViewOptions.hoverDelay()));
      hd.addPropertyChangeListener(e -> ViewOptions.setHoverDelay(hd.getIntValue(ViewOptions.hoverDelay())));
    }
    SwingUtilities.invokeLater(() -> syncMute(gm));   // after VASSAL's own options are registered
    { // Pieces (core PieceLook): one block with its number / with block icons / a block for each / labels
      ViewOptions.Pieces[] ps = ViewOptions.PIECE_CHOICES; String[] labels = new String[ps.length];
      for (int i = 0; i < ps.length; i++) labels[i] = I18n.t("ui.pieces." + ps[i].name());
      VASSAL.configure.StringEnumConfigurer pc = new VASSAL.configure.StringEnumConfigurer("ccmue.PIECES", I18n.t("ui.pieces"), labels);
      pc.setValue(labels[0]);
      addOpt(gm, UI_TAB, pc);
      java.util.function.Consumer<String> apply = v -> { for (int i = 0; i < ps.length; i++) if (labels[i].equals(v) || ps[i].name().equals(v)) ViewOptions.setPieces(ps[i], false); };
      apply.accept(pc.getValueString());
      pc.addPropertyChangeListener(ev -> apply.accept(pc.getValueString()));
      ViewOptions.setPiecesSaver(p -> { pc.setValue(labels[java.util.Arrays.asList(ps).indexOf(p)]); try { gm.getPrefs().save(); } catch (IOException ignored) { } });
    }
    { // Unit summary on hover: on (default) / off, one setting under a new name so no older choice is read; holding Shift
      // always gives the full details (core v0.224.0 UnitDetails; Mark, 1 Jan 2027: "leave on/off for the simple summary
      // (on by default), Shift for the full popup is always on")
      VASSAL.configure.BooleanConfigurer us = new VASSAL.configure.BooleanConfigurer("ccmue." + ccue.ui.UnitDetails.SUMMARY_PREF, I18n.t("ui.unitDetails.summary"), Boolean.TRUE);
      addOpt(gm, UI_TAB, us);
      if (us.getControls() instanceof javax.swing.JComponent) ((javax.swing.JComponent) us.getControls()).setToolTipText(I18n.t("ui.unitDetails.summaryTip"));
      Runnable apply = () -> ccue.ui.UnitDetails.setSummary(!Boolean.FALSE.equals(us.getValue()));
      apply.run();
      us.addPropertyChangeListener(ev -> apply.run());
      ViewOptions.setUnitSummarySaver(on -> { us.setValue(on); try { gm.getPrefs().save(); } catch (IOException ignored) { } });
    }
    { // Enlarge cards on hover: Automatic / Always / Never (core v0.205.0 CardZoom; Mark, 31 Dec 2026: "zoom - yes happy"),
      // in place of the old tick; everyone moved to Automatic once
      String[] modes = ccue.ui.CardZoom.MODES, labels = new String[modes.length];
      for (int i = 0; i < modes.length; i++) labels[i] = I18n.t("ui.cardZoom." + modes[i]);
      VASSAL.configure.StringConfigurer moved = new VASSAL.configure.StringConfigurer("ccmue." + ccue.ui.CardZoom.MOVED, null, "");
      addOpt(gm, null, moved);
      VASSAL.configure.StringEnumConfigurer zc = new VASSAL.configure.StringEnumConfigurer("ccmue." + ccue.ui.CardZoom.PREF, I18n.t("ui.cardZoom.label"), labels);
      zc.setValue(labels[0]);
      addOpt(gm, UI_TAB, zc);
      java.util.function.Function<String, String> code = v -> { for (int i = 0; i < modes.length; i++) if (labels[i].equals(v) || modes[i].equals(v)) return modes[i]; return modes[0]; };
      ccue.ui.CardZoom.migrateOnce(k -> k.equals(ccue.ui.CardZoom.MOVED) ? moved.getValueString() : code.apply(zc.getValueString()),
          (k, v) -> { if (k.equals(ccue.ui.CardZoom.MOVED)) moved.setValue(v); else zc.setValue(labels[java.util.Arrays.asList(modes).indexOf(v)]); try { gm.getPrefs().save(); } catch (IOException ignored) { } });
      zc.addPropertyChangeListener(ev -> ccue.ui.CardZoom.set(ccue.ui.CardZoom.parse(code.apply(zc.getValueString()))));
    }
    { // Played card: how to put it away: On hover (default) / Always / Off (core v0.207.0 CardLanding.Hint; Mark, 31 Dec 2026);
      // Medieval had no hint setting before; the count of cards seen with their hint is kept across sessions
      String[] modes = ccue.ui.CardLanding.HINT_MODES, labels = new String[modes.length];
      for (int i = 0; i < modes.length; i++) labels[i] = I18n.t("ui.cardHint." + modes[i]);
      VASSAL.configure.StringEnumConfigurer hc = new VASSAL.configure.StringEnumConfigurer("ccmue." + ccue.ui.CardLanding.HINT_PREF, I18n.t("ui.cardHint.label"), labels);
      hc.setValue(labels[0]);
      addOpt(gm, UI_TAB, hc);
      Runnable ap = () -> { String v = hc.getValueString(); for (int i = 0; i < modes.length; i++) if (labels[i].equals(v) || modes[i].equals(v)) ccue.ui.CardLanding.hint = ccue.ui.CardLanding.parseHint(modes[i]); };
      ap.run(); hc.addPropertyChangeListener(ev -> ap.run());
      VASSAL.configure.IntConfigurer seen = new VASSAL.configure.IntConfigurer("ccmue." + ccue.ui.CardLanding.HINT_SEEN_PREF, null, 0);
      addOpt(gm, null, seen);
      ccue.ui.CardLanding.hintSeen = () -> seen.getIntValue(0);
      ccue.ui.CardLanding.hintSeenSet = n -> { seen.setValue(n); try { gm.getPrefs().save(); } catch (IOException ignored) { } };
    }
    { // answer buttons at the strip's left end (core standard "Answer buttons on the left or right", v0.140.0; as CCN)
      VASSAL.configure.BooleanConfigurer al = new VASSAL.configure.BooleanConfigurer("ccmue.ANSWERS_LEFT", I18n.t("ui.answersLeft"), false);
      addOpt(gm, UI_TAB, al);
      ccmue.ui.GamePanel.setAnswersLeft(Boolean.TRUE.equals(al.getValue()));
      al.addPropertyChangeListener(ev -> ccmue.ui.GamePanel.setAnswersLeft(Boolean.TRUE.equals(al.getValue())));
    }
    { // Double-click: no effect / skip to the next phase (always) / only if it can be undone
      String[] modes = ViewOptions.DOUBLE_CLICK_MODES, labels = new String[modes.length];
      for (int i = 0; i < modes.length; i++) labels[i] = I18n.t("ui.dblclick." + modes[i]);
      VASSAL.configure.StringEnumConfigurer dc = new VASSAL.configure.StringEnumConfigurer("ccmue.DOUBLE_CLICK", I18n.t("ui.dblclick"), labels);
      dc.setValue(labels[2]);
      addOpt(gm, UI_TAB, dc);
      java.util.function.Consumer<String> apply = v -> { for (int i = 0; i < modes.length; i++) if (labels[i].equals(v) || modes[i].equals(v)) ViewOptions.setDoubleClick(modes[i], false); };
      apply.accept(dc.getValueString());
      dc.addPropertyChangeListener(ev -> apply.accept(dc.getValueString()));
      ViewOptions.setDoubleClickSaver(m -> { for (int i = 0; i < modes.length; i++) if (modes[i].equals(m)) { dc.setValue(labels[i]); try { gm.getPrefs().save(); } catch (IOException ignored) { } } });
    }
    { // the solo card system last chosen (scenario chooser, Quick setup): kept, not shown among the preferences
      VASSAL.configure.StringConfigurer sc = new VASSAL.configure.StringConfigurer("ccmue.SOLO_SYSTEM", "", "OPEN");
      addOpt(gm, null, sc);
      ViewOptions.setSoloSystem(sc.getValueString(), false);
      ViewOptions.setSoloSaver(m -> { sc.setValue(m); try { gm.getPrefs().save(); } catch (IOException ignored) { } });
    }
    // ---- The game's question is hard to miss (core v0.112.0 PromptAttention; Mark, 22 Dec 2026): the prompt strip's gold
    // edge while the game waits for this screen's answer, strongly in the first games / always / never
    { final String[] ak = { "FIRST_GAMES", "ALWAYS", "NEVER" }; final String[] an = new String[3];
      for (int i = 0; i < 3; i++) an[i] = I18n.t("ui.attention." + ak[i]);
      VASSAL.configure.StringEnumConfigurer ac = new VASSAL.configure.StringEnumConfigurer("ccmue.PROMPT_ATTENTION", I18n.t("ui.attention.pref"), an);
      ac.setValue(an[0]); addOpt(gm, UI_TAB, ac);
      Runnable ap = () -> ccue.ui.PromptAttention.setMode(ccue.ui.PromptAttention.Mode.valueOf(ak[Math.max(0, java.util.Arrays.asList(an).indexOf(ac.getValueString()))]));
      ap.run(); ac.addPropertyChangeListener(e -> ap.run());
    }
    AutoLog.quietPrompts();   // games are logged automatically: no "Start new logfile?" question
    if (!Edition.GUEST) quickStart(gm);   // the Guest opens on its welcome and Start Screen, never on a new game
    SwingUtilities.invokeLater(() -> {
      ccue.vassal.RetireHidden.keep();   // Vassal's Retire stays hidden, also after a game starts (core v0.225.0): the module's own side button does its job
      hookOnline();
    });
    ccue.ui.GraphicsCards.start();   // the graphics card(s) for reports, read in the background (core v0.141.0)
    ccue.vassal.VassalHooks.guard("Help menu", this::addHelpMenu);   // optional start-up steps never stop the module loading (core v0.91.0)
    SwingUtilities.invokeLater(TestReports::startUp);   // a game Vassal closed under last time: its report offered (once a session)
    SwingUtilities.invokeLater(() -> { if (game == null && !GameModule.getGameModule().getGameState().isGameStarted()) { if (StartScreen.startAtBrowser() && !Edition.GUEST) newGame(); else StartScreen.show(this); } });   // the Start Screen first (core standard)
    SwingUtilities.invokeLater(this::checkServerGames);   // turn-based games waiting: the Dock count and the chat, even when the browser opens first
    if (Edition.GUEST) SwingUtilities.invokeLater(() -> showGuestWelcome(null));   // the Guest welcome, each time the module opens (core GuestIntro)
    JButton aids = new ccue.ui.ReadableButton(I18n.t("ui.panel.playerAids"));
    aids.setToolTipText(I18n.t("ui.module.playerAidsTip"));
    PlayerAids.game = () -> game;
    aids.addActionListener(e -> PlayerAids.show(gm.getPlayerWindow()));
    gm.getToolBar().add(aids);
    // Play online… and Resync live in Tools, not on the game's toolbar (as CCA and Neptune; Mark, 29 Dec 2026)
    if (quickSetup != null && !quickSetup.answered() && !Edition.GUEST && !GraphicsEnvironment.isHeadless()) EARLIER.start();   // the classic module looked for while the module opens (Quick setup's classic look)
    aidsButton = aids;
    ccue.vassal.VassalHooks.guard("Classic Vassal look", () -> lookSettings(gm));   // the classic module's toolbar in its place (its Charts are the player aids)
  }

  // ---- the Classic Vassal look (core v0.209.0 ClassicLook, as Samurai Battles 0.0.94 and Ancients; Mark, 31 Dec 2026: "work
  // out a core approach, based on how CCNue handles this requirement"): the classic Medieval module's toolbar (2.2.2) for a
  // player who came from it, and only a short list of settings, unless "Ultimate Edition features" is on
  /** The settings shown in the Classic Vassal look besides the look's own: the few that stand for the classic module's own
   *  preferences (march sound, block letters/numbers/icons) and habits; every other setting keeps its value and works as
   *  before, unseen. */
  static final java.util.Set<String> CLASSIC_PREFS = new java.util.HashSet<>(Arrays.asList(
      "ccmue.SOUND", "ccmue.PIECES", "ccmue.STRENGTH", "ccmue." + ccue.ui.UnitDetails.SUMMARY_PREF, "ccmue." + ccue.ui.CardZoom.PREF,
      "ccmue.DOUBLE_CLICK", "ccmue.AUTO_LOG"));
  /** The Classic Vassal look (core ClassicLook): the look setting, the settings filter, the Quick setup bridge. */
  ccue.vassal.ClassicLook look;
  ccue.vassal.ClassicLook look(GameModule gm) {
    if (look == null) look = new ccue.vassal.ClassicLook(gm, new ccue.vassal.ClassicLook.Host() {
      public String prefix() { return "ccmue."; }
      public String text(String key, Object... args) { return I18n.has(key) ? I18n.t(key, args) : null; }
      public String classicModule() { return I18n.t("setup.look.classicModule"); }
      public java.util.Set<String> classicKeys() { return CLASSIC_PREFS; }
      public boolean guest() { return Edition.GUEST; }
      public void applied(boolean classic) { applyLook(classic); }
      public void subOf(VASSAL.configure.Configurer child, java.util.function.BooleanSupplier parentOn, VASSAL.configure.Configurer parent) { CCMUEModule.subOf(child, parentOn, parent); }
    });
    return look;
  }
  /** A setting in its tab, or kept unseen in the Classic Vassal look when it is not one of the classic few. */
  void addOpt(GameModule gm, String tab, VASSAL.configure.Configurer c) { look(gm).add(tab, c); }
  /** The Settings tab of one of the game's ticks (core SettingsTabs.SHARED, v0.226.0; overnight review, 1 Jan 2027):
   *  start-up, hands and reactions on Game Setup, the automatic log on Game System, the rest on Game Display. */
  static String optTab(ViewOptions.Opt o) {
    switch (o) {
      case QUICK_START: case SOLO_SHOW_HANDS: case PASS_AND_PLAY: case SOLO_RANDOM_FIRST_STRIKE: case ASK_ONLY_HOLDING: case TEST_REPORTS: return PREFS_TAB;
      case AUTO_LOG: return SYSTEM_TAB;
      default: return UI_TAB;
    }
  }
  /** The Classic Vassal look this session: the classic toolbar, unless "Ultimate Edition features" is on. */
  static boolean CLASSIC;
  JButton aidsButton;
  /** The classic module looked for on this computer (core EarlierModules), for Quick setup's classic answer. */
  static final ccue.vassal.EarlierModules EARLIER = new ccue.vassal.EarlierModules(
      new String[] { "Commands & Colors Medieval", "Commands & Colors: Medieval", "Commands and Colors Medieval", "C&C Medieval", "C&C: Medieval" },
      new String[] { "medieval", "ccmedieval" }, "ccmue/vassal/CCMUEModule.class");
  /** Settings: the look (core ClassicLook), starting from the Quick setup's answer. */
  void lookSettings(GameModule gm) {
    ccue.setup.Profile p = null;
    try { p = quickSetup == null || !quickSetup.answered() ? null : quickSetup.stored(); } catch (RuntimeException e) { p = null; }
    look(gm).settings(UI_TAB, ccue.vassal.ClassicLook.cameFromClassic(p));
  }
  /** Lays the toolbar out for the look: the classic buttons (made once) or this module's Player Aids button. */
  void applyLook(boolean want) {
    CLASSIC = want;
    GameModule gm = GameModule.getGameModule(); if (gm == null) return;
    ccue.vassal.VassalHooks.guard("Classic Vassal toolbar", () -> {
      if (want && ClassicToolbar.made.isEmpty()) { ClassicToolbar.install(this, gm.getToolBar()); PreGameBar.game.addAll(ClassicToolbar.made); }
      if (aidsButton != null && !PreGameBar.game.contains(aidsButton)) PreGameBar.game.add(aidsButton);   // hidden in the classic look (its Charts are the player aids)
      PreGameBar.wanted = c -> ClassicToolbar.made.contains(c) ? CLASSIC : c != aidsButton || !CLASSIC;   // on the battlefield only, as every game button
      PreGameBar.apply();
      gm.getToolBar().revalidate(); gm.getToolBar().repaint();
    });
  }
  /** The Quick setup's answer changed where the player came from: the look follows. */
  void lookFromQuickSetup(boolean fromClassic) { if (look != null) look.fromQuickSetup(fromClassic); }

  static final int CHAT_SLIM = 58, CHAT_ONLINE = 130;
  /** Open a chat strip below the game to at least h pixels (core ChatPlace: a column, window or folded line stays). */
  void openChat(int h) { ccue.ui.ChatPlace.openAtLeast(h); }

  /** One button for online play: shows VASSAL's server panel beside the game, connects, and says what to do next. */
  void playOnline() {
    GameModule gm = GameModule.getGameModule();
    openChat(CHAT_ONLINE);
    boolean shown = showServerPanel();
    VASSAL.build.module.ServerConnection server = gm.getServer();
    boolean was = server != null && server.isConnected();
    if (server != null && !was) server.setConnected(true);
    String msg = I18n.t(was ? "ui.module.onlineAlready" : "ui.module.onlineSteps");
    if (!shown) msg = msg.replace("</html>", "<br><br>" + I18n.t("ui.module.serverButton") + "</html>");
    JOptionPane.showMessageDialog(gm.getPlayerWindow(), msg, I18n.t("ui.module.playOnline"), JOptionPane.INFORMATION_MESSAGE);
  }
  boolean showServerPanel() {
    GameModule gm = GameModule.getGameModule();
    VASSAL.chat.ui.ChatServerControls sc = gm.getServerControls();
    if (sc == null) return false;
    JPanel cp = sc.getControls();
    try {
      if (cp.getTopLevelAncestor() == null) sc.toggleVisible();
      VASSAL.tools.swing.SplitPane sp = null;
      { javax.swing.JSplitPane js = ccue.vassal.VassalHooks.chatSplit(sc); if (js instanceof VASSAL.tools.swing.SplitPane) sp = (VASSAL.tools.swing.SplitPane) js; }   // core's one door to Vassal's internals (v0.91.0)
      if (sp != null) {
        sp.showRight();
        final VASSAL.tools.swing.SplitPane split = sp;
        SwingUtilities.invokeLater(() -> {
          split.revalidate();
          int w = split.getWidth();
          if (w > 900 && (split.getDividerLocation() > w - 300 || split.getDividerLocation() < 300)) split.setDividerLocation(w - 520);
        });
      } else {
        java.awt.Window w = SwingUtilities.getWindowAncestor(cp);
        if (w != null && w != gm.getPlayerWindow()) { w.setVisible(true); w.toFront(); }
      }
      return cp.getTopLevelAncestor() != null && (cp.isVisible() || (sp != null && sp.isRightVisible()));
    } catch (RuntimeException e) { return false; }
  }

  /** Help menu entries (after the buildFile's links): player aids and this scenario's page. */
  static final String CNET_HOME = "https://www.commandsandcolors.net/medieval";
  void addHelpMenu() {
    // Help built by core (ModuleMenus, v0.164.0; standards "Help menu"): what Medieval has for each place, in core's order,
    // then About where the system puts it (core ModuleAbout: the macOS application menu's; elsewhere Help's last item)
    ccue.vassal.ModuleMenus.Help help = new ccue.vassal.ModuleMenus.Help();
    help.about(Edition.GUEST ? I18n.t("ui.guest.aboutTitle") : I18n.t("ui.about.menu", "Commands & Colors: Medieval - Ultimate Edition for Vassal"), () -> StartScreen.showAbout(this));
    // the module's own Dock icon (core DockIcon, standards "The module's own Dock icon"; Mark, 8 Dec 2026): images/ue_tile.png
    ccue.vassal.VassalHooks.guard("Dock icon", ccue.vassal.DockIcon::install);
    SwingUtilities.invokeLater(() -> ccue.vassal.VassalHooks.guard("Tools menu", this::addToolsMenu));   // Tools, once Vassal has built its menus
    // Rules › (core RuleBooks): GMT's own published rule books, opened in the browser; the module carries none (GMT's Fan
    // Creation Policy; Mark, 12 Dec 2026)
    help.menu(ccue.vassal.ModuleMenus.Place.RULES, new ccue.vassal.RuleBooks("ccmue", k -> I18n.t(k))
        .add("ui.rules.base", "-", RULES_BASE_URL).add("ui.rules.crusades", "-", RULES_CRUSADES_URL)
        .add("ui.rules.cdgSolo", "-", CDG_RULES_URL).add("ui.rules.cdgSheet", "-", CDG_SHEET_URL).add("ui.rules.po3", "-", PO3_URL)   // the solo systems (GMT's own copies)
        .menu("ui.rules.menu", GameModule.getGameModule().getPlayerWindow()));
    // this scenario's page on commandsandcolors.net (Mark, 30 Dec 2026); with no game, the game's own page there
    if (!Edition.GUEST) help.item(ccue.vassal.ModuleMenus.Place.SCENARIO_PAGE, I18n.t("ui.module.menuScenarioPage"), () -> {
      String u = game == null ? null : ccmue.ui.BattleNotes.scenarioUrl(game.scenario);
      VASSAL.tools.BrowserSupport.openURL(u != null ? u : CNET_HOME);
    });
    // Ask AI › (core AiNotebooks): links from vassal-module-issues ai/notebooks.json ("ccm")
    help.menu(ccue.vassal.ModuleMenus.Place.ASK_AI, AI_NOTEBOOKS.menu(k -> I18n.t("ui." + k), () -> null, this::aiContext));
    help.item(ccue.vassal.ModuleMenus.Place.PLAYER_AIDS, I18n.t("ui.module.menuPlayerAids"), () -> PlayerAids.show(GameModule.getGameModule().getPlayerWindow()));
    help.item(ccue.vassal.ModuleMenus.Place.OWN_AIDS, I18n.t("ui.module.menuBattleNotes"), () -> { if (game != null) BattleNotes.show(GameModule.getGameModule().getPlayerWindow(), game); });
    if (Edition.GUEST) help.item(ccue.vassal.ModuleMenus.Place.GUEST, ccue.ui.GuestIntro.t((k, a) -> I18n.has(k) ? I18n.t(k, a) : null, "intro.menu"), () -> showGuestWelcome(null));   // the Guest welcome again (core GuestIntro)
    if (!Edition.GUEST) {   // Community › and Submit ›
      help.links(ccue.vassal.ModuleMenus.Place.COMMUNITY, I18n.t("ui.module.menuCommunity"), new String[][] { { "commandsandcolors.net", CNET_HOME },
          { "Rules FAQ", "https://www.commandsandcolors.net/medieval/the-game/main/faqs.html" },
          { "BGG Game Page", "https://boardgamegeek.com/boardgame/209003/commands-colors-medieval/forums/66" },
          { "Vassal Module Support forum", "https://forum.vassalengine.org/c/module-support/11" } });
      java.util.List<String> labels = new java.util.ArrayList<>(); java.util.List<Runnable> runs = new java.util.ArrayList<>();
      for (String kind : new String[] { "scenario", "variation", "feature" }) {   // core's report window as a request, through the relay (v0.93.0)
        labels.add(I18n.t("ui.submit." + kind));
        runs.add(() -> ccue.vassal.IssueReporter.openRequest(BugReports.HOST, kind.equals("scenario") ? "[Scenario] " : kind.equals("variation") ? "[Variation] " : "[Feature] "));
      }
      help.submenu(ccue.vassal.ModuleMenus.Place.SUBMIT, I18n.t("ui.submit.menu"), labels, runs);
    }
    help.item(ccue.vassal.ModuleMenus.Place.REPORT, I18n.t("ui.module.menuReportIssue"), BugReports::reportManually);
    help.item(ccue.vassal.ModuleMenus.Place.PRIVACY, I18n.t("ui.privacy.menu"), () -> ccue.ui.PrivacyNotice.show(GameModule.getGameModule().getPlayerWindow(), I18n::t));   // core PrivacyNotice
    if (updatesPublished()) help.item(ccue.vassal.ModuleMenus.Place.UPDATE, StartScreen.st("update.menu"), this::showUpdate);   // core ModuleUpdate, released builds only
    ccue.vassal.VassalHooks.guard("Help menu", help::install);
    ccmue.ui.GamePanel.copyDebug = BugReports::copyDebug;
    ccmue.ui.GamePanel.reportIssue = BugReports::reportManually;
    ccmue.ui.GamePanel.comment = () -> MapTools.comment(this);   // the map's speech bubble and More… (core CommentWindow)
  }

  /** Hover text stays up while the mouse is on the control (core standard "Hover text"): the shared ToolTipManager's
   *  dismiss delay is raised as the mouse enters a control that has hover text, and put back as it leaves. */
  static int dismissWas = -1;
  static void hoverStays() {
    try {
      java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(ev -> {
        if (!(ev instanceof java.awt.event.MouseEvent) || !(ev.getSource() instanceof JComponent)) return;
        javax.swing.ToolTipManager tm = javax.swing.ToolTipManager.sharedInstance();
        int id = ev.getID();
        if (id == java.awt.event.MouseEvent.MOUSE_ENTERED && ((JComponent) ev.getSource()).getToolTipText() != null) {
          if (dismissWas < 0) dismissWas = tm.getDismissDelay();
          tm.setDismissDelay(600_000);
        } else if (id == java.awt.event.MouseEvent.MOUSE_EXITED && dismissWas >= 0) {
          tm.setDismissDelay(dismissWas); dismissWas = -1;
        }
      }, java.awt.AWTEvent.MOUSE_EVENT_MASK);
    } catch (SecurityException | java.awt.HeadlessException e) { /* no hover text to keep */ }
  }

  /** VASSAL's "Mute module sounds" and the module's own "Sound effects" setting are kept in step both ways. */
  void syncMute(GameModule gm) {
    try {
      VASSAL.configure.Configurer mute = gm.getPrefs().getOption(VASSAL.build.module.GlobalOptions.SOUND_GLOBAL_MUTE);
      if (mute == null) return;
      boolean[] busy = { false };
      Runnable fromVassal = () -> { if (busy[0]) return; busy[0] = true; try { boolean m = Boolean.TRUE.equals(mute.getValue()); if (ViewOptions.on(ViewOptions.Opt.SOUND) == m) ViewOptions.set(ViewOptions.Opt.SOUND, !m); } finally { busy[0] = false; } };
      mute.addPropertyChangeListener(e -> fromVassal.run());
      ViewOptions.addListener(() -> { if (busy[0]) return; busy[0] = true; try { boolean m = !ViewOptions.on(ViewOptions.Opt.SOUND); if (!Boolean.valueOf(m).equals(mute.getValue())) mute.setValue(m); } finally { busy[0] = false; } });
      if (Boolean.TRUE.equals(mute.getValue())) ViewOptions.setQuiet(ViewOptions.Opt.SOUND, false);
    } catch (Exception | LinkageError e) { }
  }

  /**
   * Straight to the scenario chooser: when the module opens, a new game is started at once instead of VASSAL's welcome
   * wizard (setting, on by default). A player who has not yet given VASSAL a name is asked for it first.
   */
  void quickStart(GameModule gm) {
    try {
      ccue.vassal.VassalHooks.set(gm, "VASSAL.build.GameModule", "wizardSupport", new VASSAL.build.module.WizardSupport() {
        @Override public void showWelcomeWizard() {
          if (!ViewOptions.on(ViewOptions.Opt.QUICK_START)) { super.showWelcomeWizard(); return; }
          gm.getPlayerWindow().setVisible(true);
          if (!gm.isRealName()) try { new VASSAL.tools.UsernameAndPasswordDialog(gm.getPlayerWindow()).setVisible(true); } catch (Exception | LinkageError e) { }
          SwingUtilities.invokeLater(() -> { if (game == null && !gm.getGameState().isGameStarted()) gm.getGameState().setup(true); });
        }
      });
    } catch (Exception | LinkageError e) { /* another VASSAL version: its wizard as usual */ }
    javax.swing.Timer t = new javax.swing.Timer(1200, null);
    t.addActionListener(e -> {
      if (!gm.getPlayerWindow().isShowing()) return;
      t.stop();
      if (!ViewOptions.on(ViewOptions.Opt.QUICK_START) || game != null || gm.getGameState().isGameStarted()) return;
      if (gm.getGameFileMode() == GameModule.GameFileMode.LOADED_GAME || (gm.getGameFile() != null && !gm.getGameFile().isEmpty())) return;
      for (java.awt.Window w : java.awt.Window.getWindows()) if (w instanceof java.awt.Dialog && w.isShowing()) return;
      gm.getGameState().setup(true);
    });
    t.start();
  }

  /** The toolbar's Online button is core's (ccue.vassal.OnlineButton, v0.225.0, as Napoleonics and Ancients), in place of
   *  Vassal's server panel button: connect or disconnect, Join a game…, leave this game's room, and the rooms and players
   *  in a window of their own. Tried again until Vassal's button exists. */
  void hookOnline() {
    ccue.vassal.OnlineButton.pinToolbar();
    boolean done = ccue.vassal.OnlineButton.hook(new ccue.vassal.OnlineButton.Host() {
      @Override public String t(String key, Object... args) { return I18n.t(key, args); }
      @Override public String joinLabel() { return I18n.t("ui.browser.joinGame"); }
      @Override public void joinGame() { playOnline(); }
    });
    if (!done && ++onlineTries < 20) { javax.swing.Timer t = new javax.swing.Timer(500, e -> hookOnline()); t.setRepeats(false); t.start(); }
  }
  private int onlineTries;

  // ---------------------------------------------------------------- GameComponent

  @Override public void setup(boolean gameStarting) {
    if (gameStarting) SwingUtilities.invokeLater(ccue.vassal.RetireHidden::keep);   // Vassal shows Retire again as a game starts (core v0.225.0)
    resetSecure();
    if (!gameStarting) {
      ccue.ui.BannerTrack.closeAll(); ccue.ui.CardManifest.closeAll();   // the card manifest too (core v0.214.0)
      // the Victory Banner track windows go with the game
      if (panel != null) panel.closeWindows();   // the dice tray and the hand's own window too
      end.battleLog();   // <log> battle.txt (core GameFiles), at close as at the game's end
      AutoLog.flush();   // the game closed: its log written at once, as CCA (the last action's background write may not have landed)
      // its test report offered, over or not, when actions were taken in it here (Mark, 6 Dec 2026: "Wait for the close of
      // the game or the module itself"); modal: Vassal waits for it, quitting too
      try { if (game != null) TestReports.closed(this, AutoLog.current); } catch (RuntimeException | LinkageError e) { e.printStackTrace(); }
      server.close();   // a turn-based game: stop following it
      game = null; scenarioName = null;
      SwingUtilities.invokeLater(() -> StartScreen.show(this));   // the game closed: the Start Screen
      return;
    }
    if (game == null) SwingUtilities.invokeLater(() -> { if (game == null) showStart(); });   // a new game: the scenario chooser (the Guest: its Start Screen)
  }

  @Override public Command getRestoreCommand() {
    if (game == null) return new NullCommand();
    Command c = withText(new StateCmd(scenarioName, historyWithQueued()));   // a save holds every step received, shown or not (without applying them)
    if (!seatNames.isEmpty()) c = c.append(new SeatsCmd(seatNames));   // the seat record travels with the game
    if (clocks != null && clocksGame != null) c = c.append(new ClocksCmd(clocksGame, clocks.encode(System.currentTimeMillis()), false));   // the clocks too
    c = c.append(timesAll());   // and the game's times
    return c;
  }
  /** The game's times (P_TIMES): merged into this computer's record when it is this game's. */
  public static final class TimesCmd extends Command {
    final String key, payload;
    TimesCmd(String key, String payload) { this.key = key == null ? "" : key; this.payload = payload == null ? "" : payload; }
    @Override protected void executeCommand() { ccue.results.GameTimes.merge(key, payload); }
    @Override protected Command myUndoCommand() { return null; }
  }
  /** The whole times record of the game in play (an empty command when there is none). */
  static Command timesAll() { String k = ccue.results.GameTimes.key(); return k.isEmpty() ? new NullCommand() : new TimesCmd(k, ccue.results.GameTimes.all()); }
  static String firstAction(Game g) { return g == null || g.historySize() == 0 ? "" : g.encodedHistory().get(0); }
  static boolean onServer() { GameModule gm = GameModule.getGameModule(); return gm != null && gm.getServer() != null && gm.getServer().isConnected(); }
  /** Time the game's new actions here, now (not while a log is stepped through: those carry their own times), and keep a
   *  hand-begun log's record current. received: an action that arrived; with no one else online it came from a log being
   *  stepped through (its steps may still be shown after Vassal's stepping ends), so it keeps the time the file carries. */
  void timesNow(boolean received) {
    if (game == null) return;
    boolean stepped = replayingLog() || received && !onServer();
    ccue.results.GameTimes.seen(firstAction(game), game.historySize(), stepped);
    timesIntoLog();
  }
  private String logBase; private Object logSet;
  /** A log begun by hand (play by email): its starting state gets the game's times as they are now, as the automatic log
   *  does at each save (AutoLog.flush), so the file holds every move's time when Vassal writes it. Through core VassalHooks. */
  void timesIntoLog() {
    if (AutoLog.current != null) return;   // the automatic log does this itself
    GameModule gm = GameModule.getGameModule(); VASSAL.build.module.BasicLogger bl = gm == null ? null : gm.getBasicLogger();
    if (bl == null || !bl.isLogging() || bl.isReplaying() || ccue.results.GameTimes.key().isEmpty()) return;
    try {
      Object cur = ccue.vassal.VassalHooks.get(bl, "VASSAL.build.module.BasicLogger", "beginningState");
      if (!(cur instanceof Command)) return;
      if (cur != logSet) logBase = gm.encode((Command) cur);   // a log begun since: its own starting state
      Command c = logBase == null ? null : gm.decode(logBase);
      if (c == null) return;
      c.append(timesAll());
      if (ccue.vassal.VassalHooks.set(bl, "VASSAL.build.module.BasicLogger", "beginningState", c)) logSet = c;
    } catch (RuntimeException e) { /* the times stay in the next save */ }
  }

  // ---------------------------------------------------------------- encoding

  @Override public String encode(Command c) {
    if (c instanceof ActionCmd) return P_ACTION + ((ActionCmd) c).side + "\t" + ((ActionCmd) c).action;
    if (c instanceof VersionCmd) { VersionCmd v = (VersionCmd) c; return P_VERSION + v.madeWith + "\t" + v.needs + "\t" + v.scenario; }
    if (c instanceof StateCmd) { StateCmd s = (StateCmd) c; return P_STATE + s.scenario + "\t" + String.join("\u0001", s.history); }
    if (c instanceof RequestCmd) { RequestCmd r = (RequestCmd) c; return P_REQUEST + r.id + "\t" + r.kind + "\t" + r.from + "\t" + r.payload; }
    if (c instanceof PointerCmd) { PointerCmd p = (PointerCmd) c; return P_POINTER + p.who + "\t" + p.where + "\t" + p.x + "\t" + p.y + "\t" + (p.flash ? 1 : 0) + "\t" + (p.on ? 1 : 0); }
    if (c instanceof PointMarkCmd) { PointMarkCmd p = (PointMarkCmd) c; return P_POINTMARK + p.who + "\t" + p.where + "\t" + p.x + "\t" + p.y; }
    if (c instanceof ReplyCmd) { ReplyCmd r = (ReplyCmd) c; return P_REPLY + r.id + "\t" + r.accepted; }
    if (c instanceof SeatsCmd) { List<String> e = new ArrayList<>(); for (Map.Entry<String, String> x : ((SeatsCmd) c).names.entrySet()) e.add(x.getKey() + "\u0001" + x.getValue()); return P_SEATS + String.join("\u0002", e); }
    if (c instanceof LosCmd) { LosCmd l = (LosCmd) c; return P_LOS + l.who + "\t" + l.from + "\t" + l.to; }
    if (c instanceof TimesCmd) return P_TIMES + ((TimesCmd) c).key + "\t" + ((TimesCmd) c).payload;
    if (c instanceof ClocksCmd) { ClocksCmd k = (ClocksCmd) c; return P_CLOCKS + k.game.replace('\t', ' ') + "\t" + k.record + "\t" + (k.said ? "1" : "0"); }
    if (c instanceof TextCmd) { TextCmd t = (TextCmd) c; Base64.Encoder b = Base64.getEncoder(); java.nio.charset.Charset u = java.nio.charset.StandardCharsets.UTF_8;
      return P_TEXT + t.scenario + "\t" + b.encodeToString(t.text.getBytes(u)) + (t.notes == null || t.notes.isEmpty() ? "" : "\t" + b.encodeToString(t.notes.getBytes(u))); }
    return null;
  }

  @Override public Command decode(String s) {
    if (s.startsWith(P_ACTION)) { String[] p = s.substring(P_ACTION.length()).split("\t", 2); return new ActionCmd(p[0], p[1]); }
    if (s.startsWith(P_STATE)) {
      String[] p = s.substring(P_STATE.length()).split("\t", 2);
      List<String> h = p.length < 2 || p[1].isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(p[1].split("\u0001")));
      return new StateCmd(p[0], h);
    }
    if (s.startsWith(P_REQUEST)) { String[] p = s.substring(P_REQUEST.length()).split("\t", 4); return new RequestCmd(p[0], p[1], p[2], p.length > 3 ? p[3] : ""); }
    if (s.startsWith(P_POINTER)) { String[] p = s.substring(P_POINTER.length()).split("\t", -1); if (p.length < 6) return null;
      try { return new PointerCmd(p[0], p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3]), p[4].equals("1"), p[5].equals("1")); } catch (NumberFormatException e) { return null; } }
    if (s.startsWith(P_POINTMARK)) { String[] p = s.substring(P_POINTMARK.length()).split("\t", -1); if (p.length < 4) return null;
      try { return new PointMarkCmd(p[0], p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3])); } catch (NumberFormatException e) { return null; } }
    if (s.startsWith(P_LOS)) { String[] p = s.substring(P_LOS.length()).split("\t", -1); return p.length < 3 ? null : new LosCmd(p[0], p[1], p[2]); }
    if (s.startsWith(P_TIMES)) { String[] p = s.substring(P_TIMES.length()).split("\t", 2); return new TimesCmd(p[0], p.length > 1 ? p[1] : ""); }
    if (s.startsWith(P_CLOCKS)) { String[] p = s.substring(P_CLOCKS.length()).split("\t", -1); return p.length < 3 ? null : new ClocksCmd(p[0], p[1], "1".equals(p[2])); }
    if (s.startsWith(P_VERSION)) { String[] p = s.substring(P_VERSION.length()).split("\t", -1); return p.length < 3 ? null : new VersionCmd(p[0], p[1], p[2]); }
    if (s.startsWith(P_TEXT)) {
      String[] p = s.substring(P_TEXT.length()).split("\t", 3);
      Base64.Decoder d = Base64.getDecoder(); java.nio.charset.Charset u = java.nio.charset.StandardCharsets.UTF_8;
      try { return new TextCmd(p[0], new String(d.decode(p.length > 1 ? p[1].trim() : ""), u), p.length > 2 ? new String(d.decode(p[2].trim()), u) : null); }
      catch (IllegalArgumentException e) { return null; }
    }
    if (s.startsWith(P_SEATS)) {
      Map<String, String> m = new TreeMap<>();
      for (String e : s.substring(P_SEATS.length()).split("\u0002")) { int i = e.indexOf('\u0001'); if (i > 0) m.put(e.substring(0, i), e.substring(i + 1)); }
      return new SeatsCmd(m);
    }
    if (s.startsWith(P_REPLY)) { String[] p = s.substring(P_REPLY.length()).split("\t", 2); return new ReplyCmd(p[0], Boolean.parseBoolean(p[1])); }
    return null;
  }

  // ---------------------------------------------------------------- commands

  /** One player input. Executed on receiving clients and on log replay; the sender has already applied it. */
  /** Another player's pointer (P_POINTER): shown here as a pointing finger. Never logged. */
  public static final class PointerCmd extends Command {
    final String who, where; final double x, y; final boolean flash, on;
    PointerCmd(String who, String where, double x, double y, boolean flash, boolean on) { this.who = who; this.where = where; this.x = x; this.y = y; this.flash = flash; this.on = on; }
    @Override protected void executeCommand() { if (instance != null && !instance.replayingLog()) ccmue.ui.Pointer.show(who, where, x, y, flash, on); }
    @Override protected Command myUndoCommand() { return null; }
    @Override public boolean isLoggable() { return false; }
  }
  /** A pointer flash in the log (P_POINTMARK): shown while the log is stepped through, when the display option is on. */
  public static final class PointMarkCmd extends Command {
    final String who, where; final double x, y;
    PointMarkCmd(String who, String where, double x, double y) { this.who = who; this.where = where; this.x = x; this.y = y; }
    @Override protected void executeCommand() { if (instance != null && instance.replayingLog() && ccmue.ui.ViewOptions.on(ccmue.ui.ViewOptions.Opt.LOG_POINTERS)) ccmue.ui.Pointer.markFromLog(who, where, x, y); }
    @Override protected Command myUndoCommand() { return null; }
  }
  @Override public boolean replayingLog() { GameModule gm = GameModule.getGameModule(); return gm != null && gm.getBasicLogger() != null && gm.getBasicLogger().isReplaying(); }
  static String pointerName() { Object rn = GameModule.getGameModule().getPrefs().getValue(GameModule.REAL_NAME); return rn == null || rn.toString().isEmpty() ? "Player" : rn.toString(); }
  /** The pointer (Pointer.java, from CCN/CCA UE): live to the other players online, and its flashes into the log (by email). */
  void installPointer() {
    ccmue.ui.Pointer.install(new ccmue.ui.Pointer.Link() {
      public void send(String where, double x, double y, boolean flash, boolean on) {
        try { VASSAL.build.module.ServerConnection sv = GameModule.getGameModule().getServer(); if (sv != null && sv.isConnected()) sv.sendToOthers(new PointerCmd(me(), where, x, y, flash, on)); } catch (RuntimeException e) { }
      }
      public void mark(String where, double x, double y) {
        if (game == null || game.historySize() == 0 || replayingLog() || observer()) return;
        try { GameModule.getGameModule().sendAndLog(new PointMarkCmd(me(), where, x, y)); } catch (RuntimeException e) { }
      }
      public String me() { return pointerName(); }
    });
  }
  public static final class ActionCmd extends Command {
    final String side, action;
    ActionCmd(String side, String action) { this.side = side; this.action = action; }
    @Override protected void executeCommand() { if (instance != null) instance.receive(this); }
    @Override protected Command myUndoCommand() { return null; }
    @Override public String getDetails() { return action; }
  }
  /** Whole-game state: scenario code + action history (saves, joins, resync, undo). */
  public static final class StateCmd extends Command {
    final String scenario; final List<String> history;
    StateCmd(String scenario, List<String> history) { this.scenario = scenario; this.history = history; }
    @Override protected void executeCommand() { if (instance != null) instance.loadState(scenario, history, true); }
    @Override protected Command myUndoCommand() { return null; }
  }
  /** The scenario's own text, sent and saved just before the state line (P_TEXT). A game carrying its text replays from
   *  it (a scenario changed since replays exactly as played); the Guest Module needs it to open or join a game. */
  public static final class TextCmd extends Command {
    final String scenario, text, notes;   // notes: the battle notes it was played with, or null
    TextCmd(String scenario, String text, String notes) { this.scenario = scenario; this.text = text; this.notes = notes; }
    @Override protected void executeCommand() { if (instance != null) { instance.carried.put(scenario, text); if (notes != null) Scenarios.carryNotes(scenario, notes); } }
    @Override protected Command myUndoCommand() { return null; }
  }
  /** Scenario texts carried by the game being received or loaded (TextCmd), by code. */
  final Map<String, String> carried = new HashMap<>();
  /** The scenario's text: the one the game carried, else the module's own. */
  String textFor(String scen) { String t = carried.get(scen); return t != null ? t : Scenarios.text(scen); }
  /** A state line with the game's versions and the scenario's text (and notes) ahead of it. */
  Command withText(StateCmd c) {
    String t = textFor(c.scenario);
    Command v = new VersionCmd(madeWith == null ? VERSION : madeWith, Versions.needs(game == null ? null : game.options()), c.scenario);
    return t == null ? v.append(c) : v.append(new TextCmd(c.scenario, t, Scenarios.notes(c.scenario))).append(c);
  }
  /**
   * The module a game was made with and the oldest that can play it (core standards "Module versions: joining and
   * opening"; P_VERSION, sent and saved just ahead of the state line). An older module opening or joining a game that
   * needs a newer one says so plainly and leaves it unopened.
   */
  public static final class VersionCmd extends Command {
    final String madeWith, needs, scenario;
    VersionCmd(String madeWith, String needs, String scenario) { this.madeWith = madeWith; this.needs = needs; this.scenario = scenario; }
    @Override protected void executeCommand() { if (instance != null) instance.pendingVersion = this; }
    @Override protected Command myUndoCommand() { return null; }
  }
  VersionCmd pendingVersion;
  /** The module this game was made with (null: made here, or recorded before 0.0.121). */
  String madeWith;
  /** The game needs a newer module than this one: said plainly, and the game is not opened. */
  boolean tooNew(VersionCmd v) {
    if (v == null || v.needs.isEmpty() || Versions.compare(v.needs, VERSION) <= 0) return false;
    GameModule.getGameModule().warn(I18n.t("ui.module.needsNewerShort", v.needs, VERSION));
    SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(GameModule.getGameModule().getPlayerWindow(), "<html>" + I18n.t("ui.module.needsNewer", MODULE_NAME, v.needs, VERSION) + "</html>", I18n.t("ui.module.needsNewerTitle"), JOptionPane.WARNING_MESSAGE));
    return true;
  }
  /** Ask the opponent's client (an override's agreement, a secure roll). Sent to others only (never logged). */
  public static final class RequestCmd extends Command {
    final String id, kind, from, payload;
    RequestCmd(String id, String kind, String from, String payload) { this.id = id; this.kind = kind; this.from = from; this.payload = payload; }
    @Override protected void executeCommand() { if (instance != null) instance.onRequest(this); }
    @Override protected Command myUndoCommand() { return null; }
    @Override public boolean isLoggable() { return false; }
  }
  public static final class ReplyCmd extends Command {
    final String id; final boolean accepted;
    ReplyCmd(String id, boolean accepted) { this.id = id; this.accepted = accepted; }
    @Override protected void executeCommand() { if (instance != null) instance.onReply(this); }
    @Override protected Command myUndoCommand() { return null; }
    @Override public boolean isLoggable() { return false; }
  }

  // ---------------------------------------------------------------- state handling

  /** The name a scenario's logs are filed under: "Akragas - 406 BC". */
  String logName() { return game == null ? scenarioName : game.scenario.name + (game.scenario.date.isEmpty() ? "" : " - " + game.scenario.date); }

  /** The game to play on, rebuilt from its record: it rolls afresh from here (Game.liveDice), never the replay's fixed dice. */
  static Game rebuilt(Scenario sc, List<String> history) { return Game.replay(sc, history).liveDice(); }
  void loadState(String scen, List<String> history) { loadState(scen, history, false); }
  /** seatCheck: a game arriving as a save, a log or a join (not a turn-based room's, whose seat is the room's): the seat
   *  Vassal gives this screen by its password is checked against who took it (same-password guard, as Ancients). */
  void loadState(String scen, List<String> history, boolean seatCheck) {
    rebuildWhy = null;
    boolean opened = false;
    showQueue.clear();   // the whole game comes with the state: steps still waiting are in it or replaced
    if (!undoing) { clearRedo(); end.acted = false; }   // a save, a resync, the other player's undo: nothing can be redone
    VersionCmd v = pendingVersion; pendingVersion = null;
    if (v != null && !v.scenario.equals(scen)) v = null;
    if (tooNew(v)) return;
    if (v != null) madeWith = v.madeWith.isEmpty() ? null : v.madeWith;
    else if (game == null || !scen.equals(scenarioName)) madeWith = null;   // a game from before these records
    String text = textFor(scen);
    if (text == null) { GameModule.getGameModule().warn(I18n.t(Edition.GUEST ? "ui.guest.noText" : "ui.module.unknownScenario", scen)); return; }
    try {
      Game ng = rebuilt(Scenario.parse(text), history);
      if (Edition.GUEST && ccue.seat.SeatPlayers.choice(ng.options()) != null) {   // core standard "The Guest Module": no computer player
        GameModule.getGameModule().warn(I18n.t("ui.guest.computerGame")); return;
      }
      boolean another = game == null || !scen.equals(scenarioName) || (ng.historySize() > 0 && game.historySize() > 0 && !game.encodedHistory().get(0).equals(ng.encodedHistory().get(0)));
      if (another) { seatNames.clear(); seatClash = null; seatPending = seatCheck; }   // another game: its own record follows, if it has one
      game = ng;
      if (game.historySize() > 0) ccue.results.GameTimes.game(firstAction(game));   // its times (the record read with it merges in)
      scenarioName = scen;
      opened = another;
    } catch (RuntimeException ex) {
      rebuildWhy = I18n.err(game, ex);
      GameModule.getGameModule().warn(I18n.t("ui.module.rebuildFailed", rebuildWhy));
      return;
    }
    final boolean openedHere = opened && seatCheck;
    SwingUtilities.invokeLater(() -> {
      showGame(); if (game != null && game.historySize() > 0) { AutoLog.begin(logName()); AutoLog.flushSoon(); }
      if (openedHere && game != null && game.historySize() > 0 && !onServer()) ccue.results.GameTimes.resumed(firstAction(game), game.historySize());   // a save or log opened to play on: a new session from the next move here
    });
    if (seatCheck && seatPending) seatCheckSoon();
  }

  // ---------------------------------------------------------------- steps shown in turn (cause before effect)
  /**
   * Steps from the other player and from a log being stepped through wait their turn: each is applied only once the board
   * has taken in and shown the one before (its dice landed, hits fallen, moves made, sounds heard), as the game rooms'
   * steps already were (ServerPlay.startPlayer). Core's ccue.show.StepQueue (standards "A cause is seen before its
   * effect"), with this board as the gate: a step not yet taken in is given 1.5 s, more than 24 waiting are applied at
   * once, a step never waits more than 9 s. On the event thread.
   */
  final ccue.show.StepQueue<ActionCmd> showQueue = stepQueue();
  ccue.show.StepQueue<ActionCmd> stepQueue() {
    long[] notTakenSince = { 0 };
    ccue.show.StepQueue.Gate gate = () -> {
      if (panel == null || game == null) return false;
      ccmue.ui.BoardCanvas b = panel.board();
      if (!b.caughtUp()) {
        long now = System.currentTimeMillis();
        if (notTakenSince[0] == 0) notTakenSince[0] = now;
        return now - notTakenSince[0] < 1500;
      }
      notTakenSince[0] = 0;
      return b.animating() || ccmue.ui.Sounds.pending();
    };
    return new ccue.show.StepQueue<ActionCmd>(gate, c -> { notTakenSince[0] = 0; if (game != null) applyReceived(c); }, 24, 300, System::currentTimeMillis).maxWait(9000);
  }
  /** Steps are waiting their turn (the board counts as busy meanwhile: BoardCanvas.stepsWaiting). */
  boolean stepsWaiting() { return showQueue.waiting(); }
  /** Every step waiting applied now, in order: before a save, an undo, a restart or this player's own step. */
  void showAll() { if (SwingUtilities.isEventDispatchThread()) showQueue.flush(); }
  /** The game's steps with those still waiting their turn (core StepQueue.pending, v0.126.0): a save or a log written
   *  meanwhile holds them without applying them (Vassal asks for the state on every log write, GameState.setModified, so
   *  flushing there emptied the queue at once). */
  List<String> historyWithQueued() {
    List<ActionCmd> q = showQueue.pending();
    List<String> h = game.encodedHistory();
    if (q.isEmpty()) return h;
    h = new ArrayList<>(h); for (ActionCmd c : q) h.add(c.action);
    return h;
  }

  void receive(ActionCmd c) {
    if (game == null) { GameModule.getGameModule().warn(I18n.t("ui.module.actionBeforeSetup")); return; }
    if (panel != null && SwingUtilities.isEventDispatchThread() && ccmue.ui.ViewOptions.on(ccmue.ui.ViewOptions.Opt.ANIMATION)) { showQueue.offer(c); return; }
    showAll();
    applyReceived(c);
  }
  /** One step from the other player or a log, applied here. */
  void applyReceived(ActionCmd c) {
    refusedWhy = null;
    clearRedo();   // another player's step: nothing here can be redone
    end.acted = true;
    try {
      Action a = Action.decode(c.action);
      game.applyRecorded(a);
      timelineAction(false);
      checkSecured(a);
    } catch (RuntimeException ex) {
      refusedWhy = I18n.err(game, ex);
      GameModule.getGameModule().warn(I18n.t("ui.module.outOfStep", refusedWhy));
    }
    SwingUtilities.invokeLater(() -> { if (panel != null) panel.refresh(); AutoLog.flushSoon(); });
  }

  /** Options chosen in the browser for a game set out and not yet started. */
  Set<String> pendingOptions;
  /** The set-up code (ccmue.vassal.Setup), found by name: the Guest Module is built without it (Edition.GUEST). */
  interface SetupHook { void startNew(String code, Set<String> options); void startGame(); }
  final SetupHook setupHook = findSetup();
  SetupHook findSetup() {
    try { return (SetupHook) Class.forName("ccmue.vassal.Setup").getDeclaredConstructor(CCMUEModule.class).newInstance(this); }
    catch (ReflectiveOperationException | LinkageError | ClassCastException e) { return null; }
  }
  void startNew(String code, Set<String> options) {
    if (setupHook == null) { panelFlash(I18n.t("ui.guest.cannotStart")); return; }
    setupHook.startNew(code, options);
  }
  @Override public boolean tourWanted() { return !Edition.GUEST && scenarioName != null && Tours.wanted(scenarioName); }
  @Override public void setToursOff(boolean off) { Tours.setOff(off); }
  /** "Start game" on the set-out battlefield or at the end of the tour. */
  @Override public void startGame() {
    if (setupHook == null) { panelFlash(I18n.t("ui.guest.cannotStart")); return; }
    setupHook.startGame();
  }
  void startWith(Action start) {
    if (start.args.contains(HiddenHands.OPTION)) {   // hidden hands: the opening deal from the service
      try { game.applyRecorded(start); }
      catch (HiddenHands.Need n) {
        String gid = null; for (String o : start.args) if (o.startsWith("DICE:")) gid = o.substring(5);
        hidden.resolve(game, gid, start, n, () -> { try { startWith(start); } catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); } }, ex -> panelFlash(I18n.t("ui.hidden.serviceDown", String.valueOf(ex.getMessage()))));
        return;
      }
    } else game.applyRecorded(start);
    startedHere = true; afterStart();
  }
  /** Manual start (the browser's tick): once the game has begun, the whole table plays with the rules off. */
  boolean startManual;
  void afterStart() {
    if (startManual) { startManual = false; SwingUtilities.invokeLater(() -> {
      if (game != null && !game.allManual()) try { requestOverride(new Action(Action.Type.OVERRIDE, "MANUAL", "ALL", "1", I18n.t("ui.manual.startedIn"))); } catch (IllegalArgumentException e) { }
      if (panel != null) panel.refresh();
    }); }
    Tours.played(scenarioName);
    ccue.results.GameTimes.game(firstAction(game)); timesNow(false);   // timed from the start
    sendAndLogEach(withText(new StateCmd(scenarioName, game.encodedHistory())));   // the opening deal travels with it, and the scenario's text
    showGame();
    String ln = logName();
    SwingUtilities.invokeLater(() -> AutoLog.begin(ln));
    SwingUtilities.invokeLater(() -> FirstBattle.gameStarted(this));
    if (realTimeWanted && !computerGame()) { realTimeWanted = false; Side me = mySide(); SwingUtilities.invokeLater(() -> { if (game != null) OnlineOffer.open(GameModule.getGameModule().getPlayerWindow(), game.scenario, me == Side.TOP ? 1 : 0); }); }   // Where › Real-time: a room of its own   // Start here's battle: its hint window (core StartHere)   // every game is logged (Documents/C&C Ultimate Edition for Vassal/Medieval)
    server.afterStart();   // New game › Turn-based: the game is held on the server from here
  }

  // ---------------------------------------------------------------- results: when each action happened, who held which side

  /** The timeline beside this game's auto-log (Game NNN.times / .seats; cc-ue-core results). Never stops a game. */
  ccue.results.TimelineRecorder rec;
  boolean startedHere;
  /** The auto-log for this game has begun (AutoLog.begin): a new game, or a saved game or log continued. */
  void timelineBegin(java.io.File vlog) {
    if (game == null || vlog == null) return;
    rec = new ccue.results.TimelineRecorder(vlog.toPath());
    int n = game.historySize();
    if (n > 1) rec.resume(n); else rec.action(0, startedHere);
    startedHere = false;
    seatsNow(n > 1 ? n : 0);
  }
  void timelineAction(boolean local) {
    if (rec != null && game != null && AutoLog.current != null) rec.action(game.historySize() - 1, local);
    timesNow(!local);   // and in the game's own files (core GameTimes)
  }
  /** The side or sides this computer's player holds from action number from on ("*": the whole side; solo: both). */
  /** The game's key for its log name: 6 hex digits of its scenario and first action (the START with its seed). */
  static String gameKey(Game g) {
    java.util.List<String> h = g == null ? null : g.encodedHistory();
    return h == null || h.isEmpty() ? "" : ccue.vassal.TestReport.key(g.scenario.code, h.subList(0, 1));
  }
  /** A side's player for the log name: Varrobot where it holds the side, its roster name, this player in a solo game, else "Open". */
  String logPlayer(Side s) {
    if (game != null && s != null) { ccue.seat.SeatPlayers.Choice c = ccue.seat.SeatPlayers.choice(game.options()); if (c != null && s.name().equals(c.side)) return BOT_NAME; }   // review 30 Dec 2026: "The log file names the computer's seat 'Open'"
    String n = playerName(s); if (n != null && !n.trim().isEmpty()) return n;
    if (mySide() == null && !observer()) { Object rn = GameModule.getGameModule().getPrefs().getValue(GameModule.REAL_NAME); return rn == null || rn.toString().isEmpty() ? "Player" : rn.toString(); }
    return "Open";
  }
  void seatsNow(int from) {
    if (rec == null || observer()) return;
    Side m = mySide();
    if (m != null) rec.seats(from, m.name(), "*");
    else for (Side s : Side.values()) rec.seats(from, s.name(), "*");
  }

  /** Send our full state to everyone (recovery if clients drift). */
  public void resync() {
    if (game == null) return;
    sendAndLogEach(withText(new StateCmd(scenarioName, game.encodedHistory())));
    GameModule.getGameModule().warn(I18n.t("ui.module.resyncSent"));
  }

  // ---------------------------------------------------------------- UI

  void show(String card) {
    if (PreGameBar.toolbar == null) PreGameBar.toolbar = GameModule.getGameModule().getToolBar();
    PreGameBar.card(card);   // no toolbar, no Vassal buttons and no chat off the battlefield (core standards, "Pre-game bar")
    SwingUtilities.invokeLater(ccue.vassal.UeDiscordStatus::changed); ((CardLayout) holder.getLayout()).show(holder, card); holder.revalidate(); holder.repaint();
    shownCard = card; SwingUtilities.invokeLater(() -> fitWindow(card)); }
  /**
   * The window fits the page it shows (core standards "The window fits the page at launch", as CCN): the Start Screen
   * and the browser get the room they ask for, no more than the screen's usable area, the window centred on its screen.
   * At launch this is the size, whatever size the window had last time; later the window only grows to fit a page (it
   * never shrinks what the player made bigger). The battlefield asks for the whole screen (maximised once).
   */
  void fitWindow(String card) {
    if (!ScreenLayoutsCcm.started || GraphicsEnvironment.isHeadless()) return;   // ScreenLayoutsCcm calls again once the kept layouts are back
    if ("game".equals(card)) { maximiseOnce(); return; }
    JFrame w = GameModule.getGameModule().getPlayerWindow();
    if (w == null || !w.isShowing() || (w.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0 && launchFitted) return;
    Component page = null;
    for (Component c : holder.getComponents()) if (c.isVisible()) page = c;
    if (page == null || holder.getWidth() <= 0) return;
    Dimension want = page.getPreferredSize(), now = w.getSize();
    int ww = now.width - holder.getWidth() + want.width, wh = now.height - holder.getHeight() + want.height;
    GraphicsConfiguration gc = w.getGraphicsConfiguration();
    Rectangle scr = gc.getBounds(); Insets si = Toolkit.getDefaultToolkit().getScreenInsets(gc);
    Rectangle use = new Rectangle(scr.x + si.left, scr.y + si.top, scr.width - si.left - si.right, scr.height - si.top - si.bottom);
    ww = Math.min(ww, use.width); wh = Math.min(wh, use.height);
    if (launchFitted) { ww = Math.max(ww, now.width); wh = Math.max(wh, now.height); if (ww == now.width && wh == now.height) return; }
    launchFitted = true;
    if ((w.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0) w.setExtendedState(Frame.NORMAL);
    w.setBounds(use.x + (use.width - ww) / 2, use.y + (use.height - wh) / 2, ww, wh);
    w.validate();
  }
  boolean launchFitted; volatile String shownCard;

  ScenarioBrowser browser;
  static { ScenarioBrowser.hiddenHandsOffered = HiddenPlay.OFFERED; }   // hidden hands: built in, offered once switched on
  /** A newer released version, once the start-up check has found one (core ModuleUpdate). */
  ccue.vassal.ModuleUpdate.Release newerRelease;
  boolean updateChecked;
  VASSAL.configure.BooleanConfigurer updateCheckPref;
  static String updateBuild() { return Edition.GUEST ? "guest" : "full"; }
  /** Whether this build is released to the public, so Update this module and the start-up check are offered: the Guest only,
   *  as CCN (the full build goes to testers by hand). */
  static boolean updatesPublished() { return Edition.GUEST; }
  /** The start-up check for a newer version (on by default, in the module's settings), once a session. */
  void checkForUpdate() {
    if (updateChecked || java.awt.GraphicsEnvironment.isHeadless() || !updatesPublished()) return;
    updateChecked = true;
    if (updateCheckPref != null && !Boolean.TRUE.equals(updateCheckPref.getValue())) return;
    ccue.vassal.ModuleUpdate.checkAtStart("ccm", updateBuild(), VERSION, r -> { newerRelease = r; if (StartScreen.showing()) StartScreen.show(this); });
  }
  /** Help › Update this module… (core ModuleUpdate). */
  void showUpdate() {
    ccue.vassal.ModuleUpdate.showDialog(GameModule.getGameModule().getPlayerWindow(), "ccm", updateBuild(), VERSION, newerRelease, (k, x) -> StartScreen.st(k, x));
  }
  @Override public boolean canSaveScenario() { return !Edition.GUEST && game != null; }
  /** Save scenario (core standards, as CCA UE): asks for its name and designer, writes Documents/CCMUE Scenarios/<code>.txt
   *  (ScenarioWriter) and lists it in the scenario browser under My scenarios. Nothing is sent to the other players: it is
   *  the player's own file. */
  @Override public void saveScenario() {
    Game g = game; if (g == null || !g.beforeFirstCard() || Edition.GUEST) return;
    JTextField nameF = new JTextField(I18n.t("ui.scenario.copyOf", g.scenario.name), 28), byF = new JTextField(myName(), 28);
    int ok = JOptionPane.showConfirmDialog(holder, new Object[] { I18n.t("ui.scenario.name"), nameF, I18n.t("ui.scenario.designer"), byF, I18n.t("ui.scenario.saveNote") },
        I18n.t("ui.scenario.save"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
    if (ok != JOptionPane.OK_OPTION || nameF.getText().trim().isEmpty()) return;
    String code = ccmue.engine.ScenarioWriter.newCode(java.time.LocalDateTime.now());
    try {
      File f = UserScenarios.save(code, ccmue.engine.ScenarioWriter.write(g, code, nameF.getText(), byF.getText()));
      Scenarios.reload();
      JOptionPane.showMessageDialog(holder, I18n.t("ui.scenario.saved", nameF.getText().trim(), f.getPath()), I18n.t("ui.scenario.save"), JOptionPane.INFORMATION_MESSAGE);
    } catch (Exception e) {
      JOptionPane.showMessageDialog(holder, I18n.t("ui.scenario.saveFailed", String.valueOf(e.getMessage())), I18n.t("ui.scenario.save"), JOptionPane.ERROR_MESSAGE);
    }
  }
  /** Where › Real-time was chosen for the battle being set up. */
  boolean realTimeWanted;
  void showStart() {
    if (Edition.GUEST) { StartScreen.show(this); return; }   // the Guest sets up nothing: its Start Screen (Join, Open)
    if (startCard != null) holder.remove(startCard);
    startCard = new JPanel(new GridBagLayout());
    startCard.setBackground(new Color(0x2b2a33));
    ScenarioBrowser[] ref = new ScenarioBrowser[1];
    ScenarioBrowser.openFile = () -> GameModule.getGameModule().getGameState().loadGame();   // Open a file… (as CCN UE)
    ScenarioBrowser.joinGame = this::playOnline;   // Join an open game…: the server's rooms
    ScenarioBrowser.onNewScenario = text -> ccmue.ui.ScenarioEditor.open(holder, text, myName(),   // New scenario (Full module only; showStart is never the Guest's)
        (code, t) -> { File f = UserScenarios.save(code, t); Scenarios.reload(); SwingUtilities.invokeLater(() -> { if (browser != null && browser.isShowing()) showStart(); }); return f.getPath(); });   // the browser lists it at once
    ScenarioBrowser b = new ScenarioBrowser(Scenarios.all().values(), currentChoice(), takenChoices(), VERSION,
        (code, side) -> { claimSide(side); realTimeWanted = ScenarioBrowser.ONLINE.equals(ref[0].where()); startNew(code, ref[0].chosenOptions()); server.wanted = ref[0].turnBased() && !computerGame(); });
    ref[0] = b; browser = b;
    b.mayStart = sc -> ownsBoxesFor(sc, ref[0]);   // GMT's boxes (as CCN UE)

    b.addBack(StartScreen.backButton(this));   // ‹ Start Screen, top left
    GridBagConstraints gc = new GridBagConstraints(); gc.fill = GridBagConstraints.BOTH; gc.weightx = gc.weighty = 1; gc.insets = new Insets(10, 10, 10, 10);
    b.setPreferredSize(new Dimension(960, 640));
    startCard.add(b, gc);
    holder.add(startCard, "start");
    show("start");   // the window fits the browser (fitWindow), no longer maximised
  }
  void maximiseOnce() {
    if (windowSized) return;
    windowSized = true;
    JFrame w = GameModule.getGameModule().getPlayerWindow();
    if ((w.getExtendedState() & Frame.MAXIMIZED_BOTH) == 0) w.setExtendedState(w.getExtendedState() | Frame.MAXIMIZED_BOTH);
  }
  boolean windowSized;

  // ---------------------------------------------------------------- sides (VASSAL player roster)

  PlayerRoster roster() { List<PlayerRoster> l = GameModule.getGameModule().getComponentsOf(PlayerRoster.class); return l.isEmpty() ? null : l.get(0); }
  static String toRoster(String choice) {
    switch (choice) { case ScenarioBrowser.TOP: return ROSTER_TOP; case ScenarioBrowser.BOTTOM: return ROSTER_BOTTOM; case ScenarioBrowser.SOLO: return PlayerRoster.SOLO; default: return PlayerRoster.OBSERVER; }
  }
  static String toChoice(String rosterSide) {
    if (rosterSide == null) return null;
    if (rosterSide.equalsIgnoreCase(ROSTER_TOP)) return ScenarioBrowser.TOP;
    if (rosterSide.equalsIgnoreCase(ROSTER_BOTTOM)) return ScenarioBrowser.BOTTOM;
    if (rosterSide.equals(PlayerRoster.OBSERVER)) return ScenarioBrowser.OBSERVER;
    return ScenarioBrowser.SOLO;
  }
  String currentChoice() { return toChoice(PlayerRoster.getMySide()); }
  Set<String> takenChoices() {
    Set<String> t = new HashSet<>(); PlayerRoster pr = roster(); if (pr == null) return t;
    String me = GameModule.getUserId();
    for (PlayerRoster.PlayerInfo pi : pr.getPlayers()) if (!me.equals(pi.playerId) && pi.getSide() != null) {
      String c = toChoice(pi.getSide()); if (ScenarioBrowser.TOP.equals(c) || ScenarioBrowser.BOTTOM.equals(c)) t.add(c);
    }
    return t;
  }
  /** Take a side in the player roster (sent to the other players and logged). */
  void claimSide(String choice) {
    PlayerRoster pr = roster(); if (pr == null || choice == null || seatClash != null) return;
    if (choice.equals(currentChoice())) return;
    GameModule gm = GameModule.getGameModule();
    String uid = GameModule.getUserId();
    Object rn = gm.getPrefs().getValue(GameModule.REAL_NAME);
    Command c = new PlayerRoster.Remove(pr, uid);
    c = c.append(new PlayerRoster.Add(pr, uid, rn == null ? "Player" : rn.toString(), toRoster(choice)));
    // the seat record: who took the seat, by name (Vassal's roster gives a seat to any screen whose password matches)
    Map<String, String> seats = new TreeMap<>(seatNames); String name = myName();
    String was = PlayerRoster.getMySide(); if (was != null && name.equals(seats.get(was))) seats.remove(was);
    if (ScenarioBrowser.TOP.equals(choice) || ScenarioBrowser.BOTTOM.equals(choice)) seats.put(toRoster(choice), name);
    if (!seats.equals(seatNames)) c = c.append(new SeatsCmd(seats));
    c.execute();
    sendAndLogEach(c);
    if (game != null && game.hiddenHands()) { hidden.attach(game, mySide()); if (panel != null) panel.refresh(); }   // hidden hands: the new seat claimed at once
  }
  /**
   * Sends and logs a compound command one part at a time. Core's LogSaver (v0.119.0) keeps only the first part of a
   * compound command from the log's second write on, so a seat change (roster Remove + Add) or a resync (text + state)
   * lost its second part from the .vlog (found in CCSB 0.0.45; harness LOGCHECK). Until the core fix, each part goes alone.
   */
  static void sendAndLogEach(Command c) {
    if (c == null) return;
    Command[] subs = c.getSubCommands();
    c.stripSubCommands();
    GameModule.getGameModule().sendAndLog(c);
    for (Command x : subs) sendAndLogEach(x);
  }
  @Override public void changeSide() {
    if (seatClash != null) { clashNote(!roomOthers().isEmpty()); return; }
    Set<String> taken = takenChoices(); String cur = currentChoice();
    List<String> opts = new ArrayList<>();
    for (String o : new String[] { ScenarioBrowser.TOP, ScenarioBrowser.BOTTOM, ScenarioBrowser.SOLO, ScenarioBrowser.OBSERVER }) if (!taken.contains(o)) opts.add(o);
    List<String> labels = new ArrayList<>();
    for (String o : opts) labels.add(ScenarioBrowser.sideText(o, game == null ? null : game.scenario));
    String initial = labels.get(cur != null && opts.contains(cur) ? opts.indexOf(cur) : 0);
    Object pick = JOptionPane.showInputDialog(holder, I18n.t("ui.module.playAs"), I18n.t("ui.panel.changeSide"), JOptionPane.QUESTION_MESSAGE, null, labels.toArray(), initial);
    if (pick == null) return;
    Runnable left = hidden.leaving(); claimSide(opts.get(labels.indexOf(pick.toString()))); left.run();   // hidden hands: the seat left is free for another player
    if (rec != null && game != null) seatsNow(game.historySize());
    if (panel != null) { Side m = mySide(); panel.board().setFlipped(m == Side.TOP); panel.refresh(); }
  }
  @Override public boolean isHotSeat() { return mySide() == null && !observer(); }
  @Override public boolean isObserver() { return observer(); }
  @Override public java.io.File photoFile() { return MapTools.photoFile(this); }
  @Override public void takePhoto() { MapTools.takePhoto(this); }
  @Override public void openDiceAudit(String g) { VASSAL.tools.BrowserSupport.openURL(DiceService.auditUrl(g)); }
  @Override public String sideLabel() { String c = currentChoice(); return ScenarioBrowser.sideText(c == null ? ScenarioBrowser.SOLO : c, game == null ? null : game.scenario); }

  void showGame() {
    if (game == null) return;
    if (panel == null) { panel = new GamePanel(this); holder.add(panel, "game"); installPointer(); }
    Side mine = mySide();
    panel.board().setFlipped(mine == Side.TOP);
    panel.refresh();
    show("game");
    maximiseOnce();
  }

  // ---------------------------------------------------------------- Controller

  @Override public Game game() { return game; }
  /** Hidden hands: this computer's seat, key and own cards (HiddenPlay). */
  final HiddenPlay hidden = new HiddenPlay(HiddenPlay.of(this));
  @Override public void beforeRefresh() { if (game != null && game.hiddenHands()) hidden.attach(game, mySide()); }

  /** The engine side this client plays, or null for solo/hot-seat (both) or observer. */
  Side mySide() {
    String s = PlayerRoster.getMySide();
    if (s == null) return null;
    if (s.equalsIgnoreCase(ROSTER_TOP)) return Side.TOP;
    if (s.equalsIgnoreCase(ROSTER_BOTTOM)) return Side.BOTTOM;
    return null;
  }
  static String rosterName(Side s) { return s == Side.TOP ? ROSTER_TOP : ROSTER_BOTTOM; }
  boolean observer() {
    String s = PlayerRoster.getMySide();
    return s != null && mySide() == null && !s.toLowerCase(Locale.ROOT).startsWith("solo") && !s.toLowerCase(Locale.ROOT).startsWith("referee") && !s.toLowerCase(Locale.ROOT).startsWith("moderator");
  }

  @Override public boolean canAct(Side s) {
    if (game == null || s == null || observer() || seatClash != null) return false;
    Side m = mySide();
    return m == null || m == s;
  }
  @Override public Side viewSide() {
    Side m = mySide();
    if (m != null) return m;
    Decision d = game.decision();
    return d != null && d.side != null ? d.side : game.active();
  }
  @Override public String playerName(Side s) {
    for (PlayerRoster pr : GameModule.getGameModule().getComponentsOf(PlayerRoster.class))
      for (PlayerRoster.PlayerInfo pi : pr.getPlayers()) if (rosterName(s).equalsIgnoreCase(pi.getSide())) return pi.playerName;
    return null;
  }

  @Override public void act(Action a) {
    // by email: the opponent's moves since the last visit are still being played back (receive(), not here); an action
    // now would land on a half-replayed game, the next move would fall out of step and resync would drop it (Neptune's
    // two-copy test, 31 Dec 2026)
    if (server.playingBack()) { panelFlash(I18n.t("ui.server.playBackWait")); return; }
    Decision d = game.decision();
    boolean concede = a.type == Action.Type.CONCEDE && canAct(Side.valueOf(a.arg(0)));
    if (a.type != Action.Type.OVERRIDE && !concede && (d == null || !canAct(d.side))) throw new IllegalArgumentException(I18n.t("ui.module.notYourDecision"));
    if (!rollPending.isEmpty() || !awaitingCommit.isEmpty() || serviceBusy) { panelFlash(I18n.t("ui.module.secureWaiting")); return; }
    if (game.hiddenHands()) {   // hidden hands: checked as this computer sees it (own cards named shown); a roll, a draw or a reshuffle goes to the service
      hidden.attach(game, mySide());
      Game r = game.trial(); Action t = Action.decode(a.core()); HiddenHands.prepare(r, t);
      boolean rolls;
      try { r.applyRecorded(t); rolls = t.random(); }
      catch (HiddenHands.NeedDeal | HiddenHands.NeedBack n) { rolls = true; }
      catch (HiddenHands.NeedReveal n) { rolls = t.random(); }
      if (rolls) serviceRoll(Action.decode(a.core()), null); else actLocal(a);
      return;
    }
    // a game with secure dice from the UE dice service (email and offline play): the service makes the seed
    if (game.diceGame() != null && needsRandom(a)) {
      Game copy = game.trial(); copy.applyRecorded(Action.decode(a.core()));   // legal? (throws if not)
      serviceRoll(Action.decode(a.core()), null); return;
    }
    // online against a connected opponent: an action that rolls or draws is agreed with the opponent's client
    if (securePlay() && needsRandom(a)) {
      Game copy = game.trial(); copy.applyRecorded(Action.decode(a.core()));
      requestRoll(Action.decode(a.core())); return;
    }
    actLocal(a);
  }
  /** Waiting for the dice service. */
  boolean serviceBusy;
  /** The highest dice-service number this client has been given (numbers used by undone actions stay used). */
  int serviceHigh;
  /** Ask the dice service for this action's seed (in the background), then apply it as usual. start: the options of a
   *  game being started (the opening deal), or null. If the service cannot be reached, the player may roll here instead. */
  void serviceRoll(Action x, Set<String> start) {
    String gid = start != null ? null : game.diceGame();
    if (start != null) for (String o : start) if (o.startsWith("DICE:")) gid = o.substring(5);
    final String g = gid; final int seq = start != null ? 1 : Math.max(game.nextServiceSeq(), serviceHigh + 1); final String hash = Fair.actionHash(x.core());
    serviceBusy = true; panelFlash(I18n.t("ui.module.serviceWaiting"));
    new Thread(() -> {
      DiceService.Roll r = null; Exception err = null;
      for (int attempt = 0; attempt < 2 && r == null; attempt++) {   // a network failure is tried once more (core Fair Play)
        try { r = DiceService.roll(g, seq, hash); err = null; }
        catch (DiceService.Refused e) { err = e; break; }
        catch (Exception e) { err = e; }
      }
      final DiceService.Roll res = r; final Exception fail = err;
      SwingUtilities.invokeLater(() -> {
        serviceBusy = false;
        if (res != null) {
          serviceHigh = Math.max(serviceHigh, res.n);
          x.withSeed('S', res.seed, res.n + ":" + res.sig);
          try { if (start != null) startWith(x); else actLocal(x); return; }
          catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); return; }
        }
        String why = fail == null ? "" : (fail instanceof DiceService.Refused ? ((DiceService.Refused) fail).status + ": " : "") + fail.getMessage();
        boolean comp = start != null ? start.contains(Game.COMPETITIVE) : game != null && game.competitive();
        if (comp) { JOptionPane.showMessageDialog(holder, I18n.t("ui.module.competitiveSecureOnly"), I18n.t("ui.module.secureTitle"), JOptionPane.WARNING_MESSAGE); return; }   // a competitive game: never a roll on one computer alone (as CCN UE)
        // banned (core v0.95.0): said plainly once in the chat, and rolled here, marked not secured; no question
        int ok = ccue.vassal.FairPlaySignIn.refused(fail, holder, I18n::t, null) ? JOptionPane.YES_OPTION : JOptionPane.showConfirmDialog(holder, I18n.t("ui.module.serviceDown", why), I18n.t("ui.module.secureTitle"), JOptionPane.YES_NO_OPTION);
        if (ok != JOptionPane.YES_OPTION) return;
        Action local = Action.decode(x.core());
        try { if (start != null) startWith(local); else actLocal(local); } catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); }
      });
    }, "ccmue-dice").start();
  }
  /** A game between two players begun with sign-in required (FairPlaySignIn.OPTION; Mark, 31 Dec 2026: "make it
   *  mandatory", solo aside): nobody acts in it without signing in with Discord; the action is made once they have. */
  private boolean signInFirst(Action a) {
    if (game == null || !game.option(ccue.vassal.FairPlaySignIn.OPTION) || mySide() == null || a.type == Action.Type.CONCEDE || a.type == Action.Type.NOTE
        || ccue.vassal.AccountIdentity.get().signedIn()) return false;
    SwingUtilities.invokeLater(() -> ccue.vassal.FairPlaySignIn.gate(holder, I18n::t, () -> { try { actLocal(a); } catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); } }, null));
    return true;
  }

  /** Apply here and send to everyone (randomness, if any, made by this client: unsecured). */
  void actLocal(Action a) {
    if (signInFirst(a)) return;
    showAll();   // never on a position missing a step already received
    Decision d = game.decision();
    if (game.hiddenHands()) {   // hidden hands: own cards named are shown; what the service must do first is asked, then the action is made again
      hidden.attach(game, mySide());
      HiddenHands.prepare(game, a);
      try { game.applyRecorded(a); }
      catch (HiddenHands.Need n) { hidden.resolve(game, game.hiddenGame(), a, n, () -> { try { actLocal(a); } catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); } }, ex -> panelFlash(I18n.t("ui.hidden.serviceDown", String.valueOf(ex.getMessage())))); return; }
    } else
    game.apply(a);   // throws if illegal; on success a carries its recorded dice and draws
    end.acted = true;
    clearRedo();   // a new step: what was undone can't be redone
    timelineAction(true);
    GameModule.getGameModule().sendAndLog(new ActionCmd(d == null || d.side == null ? "" : d.side.name(), a.encode()));
    server.sent(d == null || d.side == null ? "" : d.side.name());   // a turn-based game: the server gets it too
    AutoLog.flushSoon();
    TestReports.acted(this);   // played here: its report is offered at its close or after a crash (Mark, 6 Dec 2026)
    if (panel != null) { if (SwingUtilities.isEventDispatchThread()) panel.refresh(); else SwingUtilities.invokeLater(panel::refresh); }
  }

  // ---------------------------------------------------------------- player clocks (core PlayerClocks; standards "Player clocks", as CCA)
  /** The clocks, or null: online games only, from their start (an email, file, hot-seat or solo game has none, nor one
   *  that goes online part-way). They travel beside the record (ClocksCmd), never in it. */
  ccue.engine.PlayerClocks clocks;
  /** The game the clocks (or their absence) belong to: its first step; and the step they last saw. */
  String clocksGame; int clocksStep = -1;
  @Override public void afterRefresh() { tickClocks(); end.afterRefresh(); }
  /** The game-over window, the Match and the files beside the log (core GameOver and GameFiles, v0.121.0). */
  final EndOfGame end = new EndOfGame(this);
  void tickClocks() {
    if (game == null || game.historySize() == 0) return;
    String key = game.scenario.code + "/" + game.encodedHistory().get(0);
    if (!key.equals(clocksGame)) {   // a new game: clocks when it starts online
      clocksGame = key; clocksStep = -1;
      clocks = opponentPresent() && game.historySize() <= 3 ? new ccue.engine.PlayerClocks(Side.TOP.name(), Side.BOTTOM.name()) : null;
    }
    if (clocks == null) return;
    long now = System.currentTimeMillis();
    clocks.hold(game.phase() == Game.Phase.OVER || panel != null && panel.board().busy(), now);
    if (game.historySize() != clocksStep) {   // a step: the clock flips to the side the game now waits on (and a pause ends)
      clocksStep = game.historySize();
      Decision d = game.decision();
      clocks.waitOn(d == null || d.side == null ? null : d.side.name(), now);
    }
  }
  @Override public void afterClockTick() { if (clocks != null && game != null) clocks.hold(game.phase() == Game.Phase.OVER || panel != null && panel.board().busy(), System.currentTimeMillis()); }
  @Override public String clockText(Side s) { return clocks == null ? null : ccue.engine.PlayerClocks.format(clocks.ms(s.name(), System.currentTimeMillis())); }
  @Override public boolean clocksPaused() { return clocks != null && clocks.paused(); }
  @Override public String clocksPausedBy() { return clocks == null ? null : clocks.pausedBy(); }
  @Override public void toggleClocks() {
    if (clocks == null || observer()) return;
    long now = System.currentTimeMillis();
    if (clocks.paused()) { clocks.resume(now); panelFlash(I18n.t("ui.clock.resumedBy", myName())); } else { clocks.pause(myName(), now); panelFlash(I18n.t("ui.clock.pausedBy", myName())); }
    GameModule gm = GameModule.getGameModule();
    if (gm.getServer() != null && gm.getServer().isConnected()) gm.getServer().sendToOthers(new ClocksCmd(clocksGame, clocks.encode(now), true));   // the table pauses together
  }
  /** The clocks beside the game: in saves and logs (restore), and to the table on Pause / Resume. */
  public static final class ClocksCmd extends Command {
    final String game, record; final boolean said;
    ClocksCmd(String game, String record, boolean said) { this.game = game; this.record = record; this.said = said; }
    @Override protected void executeCommand() {
      CCMUEModule m = instance; if (m == null) return;
      ccue.engine.PlayerClocks c = ccue.engine.PlayerClocks.decode(record, System.currentTimeMillis()); if (c == null) return;
      boolean wasPaused = m.clocks != null && m.clocks.paused();
      m.clocks = c; m.clocksGame = game; if (m.game != null) m.clocksStep = m.game.historySize();
      if (said && c.paused() != wasPaused) m.panelFlash(I18n.t(c.paused() ? "ui.clock.pausedBy" : "ui.clock.resumedBy", c.pausedBy() == null || c.pausedBy().isEmpty() ? "?" : c.pausedBy()));
      if (m.panel != null) m.panel.repaint();
    }
    @Override protected Command myUndoCommand() { return null; }
  }

  /** Mark's CCM notebooks once he makes them public: none built in, so the links come only from ai/notebooks.json. */
  static final ccue.vassal.AiNotebooks AI_NOTEBOOKS = new ccue.vassal.AiNotebooks("ccm", java.util.Map.of()).refresh();
  /** The line Ask AI copies: game, scenario, and whose turn and phase it is. */
  String aiContext() {
    Game g = game;
    if (g == null || g.scenario == null) return I18n.t("ui.askNb.contextNone");
    String sc = g.scenario.name + (g.scenario.date == null || g.scenario.date.isEmpty() ? "" : " (" + g.scenario.date + ")");
    if (g.phase() == Game.Phase.OVER) return I18n.t("ui.askNb.contextOver", sc);
    String side = g.sideName(g.active());
    return I18n.t("ui.askNb.context", sc, side == null ? "" : side, g.turn(), ccmue.ui.GamePanel.phaseText(g));
  }

  @Override public boolean opponentPresent() {
    Side m = mySide();
    if (m == null || GameModule.getGameModule().getServer() == null || !GameModule.getGameModule().getServer().isConnected()) return false;
    for (PlayerRoster pr : GameModule.getGameModule().getComponentsOf(PlayerRoster.class))
      for (PlayerRoster.PlayerInfo pi : pr.getPlayers()) if (rosterName(m.other()).equalsIgnoreCase(pi.getSide())) return true;
    return false;
  }

  @Override public void requestUndo() {
    showAll();   // Back takes back the last step received too, never one still waiting its turn
    if (game == null || game.historySize() <= 1) return;
    if (game.touchMove()) { panelFlash(I18n.t("ui.module.touchMove")); return; }   // touch move: nothing taken back
    if (game.lastStepRevealed()) { panelFlash(I18n.t("ui.module.undoRevealed")); return; }
    List<String> h = game.encodedHistory();
    List<String> back = new ArrayList<>(h.subList(0, h.size() - 1));
    Decision bd = Game.replay(game.scenario, back).decision();
    if (bd == null || bd.side == null || !canAct(bd.side)) { panelFlash(I18n.t("ui.module.undoOwnOnly")); return; }
    String first = h.get(0);
    redo.undone(h.get(h.size() - 1), h.size());
    ccue.vassal.GameFiles.undone(back.size(), Collections.singletonList(h.get(h.size() - 1)), bd.side.name());   // <log>.undo (core GameFiles)
    undoing = true;
    try { loadState(scenarioName, back); } finally { undoing = false; }
    redoGame = first;
    GameModule.getGameModule().sendAndLog(new StateCmd(scenarioName, back));
    server.undone(back.size());
    GameModule.getGameModule().warn(I18n.t("ui.module.undone"));
  }

  // ---------------------------------------------------------------- redo (core Undo.Redo and UndoRedo; from CCN)
  /** The steps undone in this game, for Redo (never in a save; cleared by any other change to the game). */
  final ccue.engine.Undo.Redo redo = new ccue.engine.Undo.Redo();
  /** The game the redo list belongs to (its first action); set while this player's own undo is being loaded. */
  String redoGame; boolean undoing;
  void clearRedo() { redo.clear(); redoGame = null; }
  @Override public boolean canRedo() {
    return game != null && !replayingLog() && !game.hiddenHands() && redoGame != null && game.historySize() > 0
        && redoGame.equals(game.encodedHistory().get(0)) && redo.canRedo(game.historySize());
  }
  @Override public int redoSteps() { return canRedo() ? redo.size() : 0; }
  /** Redo: the next undone step put back as it was played, with its recorded results (nothing new is rolled or drawn). */
  @Override public void requestRedo() {
    showAll();
    if (!canRedo()) return;
    if (!rollPending.isEmpty() || !awaitingCommit.isEmpty() || serviceBusy) { panelFlash(I18n.t("ui.module.secureWaiting")); return; }
    String step = redo.redo(game.historySize());
    if (step == null) return;
    Decision d = game.decision();
    try { game.applyRecorded(Action.decode(step)); }
    catch (IllegalArgumentException ex) { clearRedo(); panelFlash(I18n.err(game, ex)); return; }
    end.acted = true;
    Side actor = game.stepActor(game.historySize() - 1);
    String sd = actor != null ? actor.name() : d == null || d.side == null ? "" : d.side.name();
    timelineAction(true);
    GameModule.getGameModule().sendAndLog(new ActionCmd(sd, step));   // logged again: the log shows the game as finally played
    server.sent(sd);
    GameModule.getGameModule().warn(I18n.t("ui.module.redone"));
    AutoLog.flushSoon();
    if (panel != null) panel.refresh();
  }

  /** Card activation's Cancel: back to before this turn's card play (the card returns to the hand), as an undo. */
  @Override public void cancelPlay() {
    if (game == null) return;
    int i = game.cancellablePlay(); if (i < 0) return;
    List<String> back = new ArrayList<>(game.encodedHistory().subList(0, i));
    Decision bd = Game.replay(game.scenario, back).decision();
    if (bd == null || bd.side == null || !canAct(bd.side)) { panelFlash(I18n.t("ui.module.undoOwnOnly")); return; }
    loadState(scenarioName, back);
    GameModule.getGameModule().sendAndLog(new StateCmd(scenarioName, back));
    server.undone(back.size());
    GameModule.getGameModule().warn(I18n.t("ui.module.playCancelled"));
  }

  @Override public void requestOverride(Action a) {
    // going back to the rules (tighter) needs no one's agreement (as CCN UE #282)
    if (a.args.size() > 2 && "MANUAL".equals(a.arg(0)) && "0".equals(a.arg(2))) { act(a); return; }
    // a competitive game: a hand correction only by the opponent's agreement, so only with them connected (as CCN UE)
    if (game != null && game.competitive() && a.args.size() > 0 && ("DRAW".equals(a.arg(0)) || "DISCARD".equals(a.arg(0))) && !opponentPresent()
        && !(canAct(Side.TOP) && canAct(Side.BOTTOM))) { panelFlash(I18n.t("ui.module.competitiveHandFix")); return; }
    if (!opponentPresent()) { act(a); return; }
    Game copy = game.trial();   // legal? (throws if not)
    copy.apply(Action.decode(a.encode()));
    String id = REQ + "-" + (++requestSeq);
    pendingOverrides.put(id, a);
    GameModule.getGameModule().getServer().sendToOthers(new RequestCmd(id, "OVERRIDE", mySide().name(), a.encode()));
    panelFlash(I18n.t("ui.module.overrideProposed"));
    if (panel != null) panel.refresh();   // Turn rules off… now says whom it waits for
  }

  /** A request to turn the rules off for the whole battle is waiting for the other player (core RulesOffButton's "Waiting for…"). */
  @Override public boolean manualAsked() { for (Action a : pendingOverrides.values()) if (a.args.size() > 2 && "MANUAL".equals(a.arg(0)) && !"0".equals(a.arg(2))) return true; return false; }
  @Override public void withdrawManual() {
    pendingOverrides.values().removeIf(a -> a.args.size() > 2 && "MANUAL".equals(a.arg(0)) && !"0".equals(a.arg(2)));
    if (panel != null) panel.refresh();
  }

  void onRequest(RequestCmd r) {
    if (game == null || mySide() == null || mySide().name().equals(r.from)) return;
    if (r.kind.equals("COMMIT")) {   // the opponent's commitment: keep it, and send ours if they do not have it yet
      boolean fresh = !r.payload.equals(peerCommit);
      peerCommit = r.payload; peerMax = r.payload;
      if (fresh) sendCommit();
      if (!awaitingCommit.isEmpty()) { List<Action> w = new ArrayList<>(awaitingCommit); awaitingCommit.clear(); SwingUtilities.invokeLater(() -> { for (Action a : w) requestRoll(a); }); }
      return;
    }
    if (r.kind.equals("ROLL")) { SwingUtilities.invokeLater(() -> answerRoll(r)); return; }
    SwingUtilities.invokeLater(() -> {
      String who = I18n.side(game, Side.valueOf(r.from));
      int ok = JOptionPane.showConfirmDialog(holder, I18n.t("ui.module.askOverride", who, describeOverride(r.payload)), I18n.t("ui.module.requestTitle"), JOptionPane.YES_NO_OPTION);
      GameModule.getGameModule().getServer().sendToOthers(new ReplyCmd(r.id, ok == JOptionPane.YES_OPTION));
    });
  }
  String describeOverride(String enc) {
    Action a = Action.decode(enc);
    if ("MANUAL".equals(a.arg(0)) && "ALL".equals(a.arg(1)) && game != null) return I18n.t("ui.manual.askAll", a.args.size() > 3 ? a.arg(3) : "");
    if ("CATCHUP".equals(a.arg(0)) && game != null && game.catchUpSide() != null) return I18n.t("ui.panel.catchUp", I18n.side(game, game.catchUpSide())) + " (" + a.args.get(a.args.size() - 1) + ")";
    if ("MANUAL".equals(a.arg(0)) && game != null) return I18n.t("ui.manual.ask", I18n.side(game, Side.valueOf(a.arg(1))), a.args.size() > 3 ? a.arg(3) : "");
    return I18n.t("ui.module.overrideDetail", String.join(" ", a.args.subList(0, Math.max(0, a.args.size() - 1))), a.args.isEmpty() ? "" : a.args.get(a.args.size() - 1));
  }
  void onReply(ReplyCmd r) {
    if (rollPending.containsKey(r.id)) {   // the opponent's client could not answer (e.g. it restarted): ask again with its new commitment
      Action a = rollPending.remove(r.id); rollValue.remove(r.id); String pin = rollPin.remove(r.id);
      SwingUtilities.invokeLater(() -> {
        if (peerCommit != null && !peerCommit.equals(pin)) requestRoll(a);
        else { peerCommit = null; awaitingCommit.add(a); }
      });
      return;
    }
    if (!pendingOverrides.containsKey(r.id)) return;
    Action a = pendingOverrides.remove(r.id);
    SwingUtilities.invokeLater(() -> {
      if (!r.accepted) { panelFlash(I18n.t("ui.module.declined")); if (panel != null) panel.refresh(); return; }
      try { act(Action.decode(a.encode())); } catch (IllegalArgumentException ex) { panelFlash(I18n.err(game, ex)); }
      if (panel != null) panel.refresh();
    });
  }
  void panelFlash(String s) { GameModule.getGameModule().warn(I18n.t("ui.module.flash", s)); }

  // ---------------------------------------------------------------- the computer opponent, Varrobot (core computer seat; as CCA UE)
  public static final String BOT_NAME = "Varrobot";
  ccue.ui.ComputerSeatTimer<Game, Action> computer;
  ccue.seat.SeatPlayer.Seat<Game, Action> computerSeat; Game computerSeatFor; String computerSeatLevel;
  /** The pace preference (Slow, Normal, Fast), set from the step bar too. */
  VASSAL.configure.StringEnumConfigurer aiPacePref; String[] aiPaces;
  /** Stepping through the computer's turn (core v0.82.0 BotStepBar): Pause, Next move, Auto and the pace. */
  final ccue.ui.BotStepBar.Host botStepHost = new ccue.ui.BotStepBar.Host() {
    public String botName() { return BOT_NAME; }
    public boolean botToPlay() { return computer != null && game != null && !replayingLog() && computerSeatNow(game) != null; }
    public boolean thinking() { return computer != null && computer.thinking(); }
    public boolean holding() { return computer != null && computer.loop().holding(); }
    public void setPace(int i) { if (aiPacePref != null && i >= 0 && i < aiPaces.length) aiPacePref.setValue(aiPaces[i]); }
    public String text(String key, Object... args) { return I18n.has(key) ? I18n.t(key, args) : null; }
  };
  @Override public ccue.ui.BotStepBar.Host botSteps() { return computer == null ? null : botStepHost; }
  boolean computerUnavailableSaid;
  VASSAL.configure.BooleanConfigurer aiWhyPref;
  void computerSeatSetUp(GameModule gm) {
    try { Class.forName("ccmue.vassal.ComputerPlayers").getDeclaredMethod("registerBuiltIn", String.class).invoke(null, VERSION); }   // a Guest build carries no computer players
    catch (ReflectiveOperationException | LinkageError e) { return; }
    if (!ccue.seat.SeatPlayers.available()) return;
    String[] paces = { I18n.t("ui.prefs.aiPace.slow"), I18n.t("ui.prefs.aiPace.normal"), I18n.t("ui.prefs.aiPace.fast") };
    VASSAL.configure.StringEnumConfigurer pc = new VASSAL.configure.StringEnumConfigurer("ccmue.AI_PACE", I18n.t("ui.prefs.aiPace"), paces);
    pc.setValue(paces[1]);
    addOpt(gm, PREFS_TAB, pc);
    aiPacePref = pc; aiPaces = paces;
    Runnable ap = () -> { int i = Arrays.asList(paces).indexOf(pc.getValueString()); ccue.seat.SeatPlayers.paceMs = ccue.seat.SeatPlayers.PACE_MS[i < 0 ? 1 : i]; };
    ap.run(); pc.addPropertyChangeListener(e -> ap.run());
    VASSAL.configure.BooleanConfigurer why = new VASSAL.configure.BooleanConfigurer("ccmue.AI_WHY", I18n.t("ui.prefs.aiWhy"), Boolean.FALSE);
    addOpt(gm, PREFS_TAB, why);
    ccue.seat.SeatPlayers.sayWhy = () -> Boolean.TRUE.equals(why.booleanValue());   // the chat has the reasons when ticked; <log>.why always (reasoned)
    aiWhyPref = why;
    computer = new ccue.ui.ComputerSeatTimer<>(new ccue.seat.ComputerSeat.Host<Game, Action>() {
      public Game game() { return game; }
      public ccue.seat.SeatPlayer.Seat<Game, Action> seatFor(Game g) { return computerSeatNow(g); }
      public List<String> history(Game g) { return g.encodedHistory(); }
      public Game copy(Game g, List<String> h) { return Game.replay(g.scenario, h); }
      public void apply(Action a) { computerAct(a); }
      public boolean busy() { return panel != null && panel.board().busy(); }
      public boolean revealed(Game g, Action a) { return g.lastStepRevealed() || a.type == Action.Type.PLAY_CARD; }
      public void changed() { if (panel != null) panel.refresh(); }
      // before the step that ends its turn, the computer waits up to 5 s while its card still shows (core v0.204.0; Mark,
      // 31 Dec 2026: "the bot should pause for 5 seconds before ending a turn if a card is still displayed")
      public boolean cardShown(Game g) {
        ccue.seat.SeatPlayers.Choice c = g == null ? null : ccue.seat.SeatPlayers.choice(g.options());
        if (c == null || panel == null) return false;
        try { return panel.board().cardShowing(Side.valueOf(c.side)); } catch (RuntimeException e) { return false; }
      }
      public boolean endsTurn(Game g, Action a) {   // on a copy, and only while its card shows
        if (g == null || g.decision() == null || !cardShown(g)) return false;
        try {
          return endsTurnOn(g, a);
        } catch (RuntimeException e) { return false; }
      }
      public void reasoned(Game g, Action a, int index, String reason) {   // every move's reason in <log>.why (core GameFiles, v0.123.0)
        if (g == null || index < 0 || index >= g.historySize()) return;
        ccue.seat.SeatPlayers.Choice c = ccue.seat.SeatPlayers.choice(g.options());
        ccue.vassal.GameFiles.why(EndOfGame.key(g), index, c == null ? "" : c.side, g.encodedHistory().get(index), reason);
      }
      public void said(String reason) { GameModule.getGameModule().warn(I18n.t("ui.ai.why", BOT_NAME, reason)); }
      public void failed(Throwable x) { panelFlash(I18n.t("ui.ai.failed", String.valueOf(x))); }
    }, "ccmue-ai");
    computer.start();
  }
  /** Would this step end the turn? Tried on a copy with a fresh copy of the step: what the try rolls stays on the copy,
   *  never on the step the game then plays (Napoleonics 0.1.545's fixed bot dice; core ComputerSeat.Host.endsTurn). */
  static boolean endsTurnOn(Game g, Action a) {
    Game k = g.trial(); Side was = k.active(); int t = k.turn();
    k.apply(a.fresh()); return k.turn() != t || k.active() != was || k.phase() == Game.Phase.OVER;
  }
  /** The computer's seat when the decision in hand is its to answer here, else null: only the side named in the game's
   *  start option, only on the computer of the person playing the other side, never while a person holds that side, and
   *  never while a start, roll or request is still being settled. */
  ccue.seat.SeatPlayer.Seat<Game, Action> computerSeatNow(Game g) {
    if (g == null || pendingOptions != null || serviceBusy || !rollPending.isEmpty() || !awaitingCommit.isEmpty() || observer()) return null;
    ccue.seat.SeatPlayers.Choice c = ccue.seat.SeatPlayers.choice(g.options());
    if (c == null) return null;
    Side ai; try { ai = Side.valueOf(c.side); } catch (RuntimeException e) { return null; }
    Decision d = g.decision();
    if (d == null || d.side != ai || d.kind == Decision.Kind.GAME_OVER || g.phase() == Game.Phase.OVER) return null;
    if (mySide() != ai.other() || opponentPresent()) return null;   // a person holds the computer's side: never play for them
    if (g.manual(ai)) return null;   // the rules off for the computer's army (Manual): it waits until they are back on (CCA #32)
    if (computerSeatFor != g || computerSeat == null || !c.level.equals(computerSeatLevel)) {
      ccue.seat.SeatPlayer<Game, Action> p = c.player();
      if (p == null) {
        if (!computerUnavailableSaid) { computerUnavailableSaid = true; panelFlash(I18n.t("ui.ai.unavailable", c.playerId.isEmpty() ? c.level : c.playerId)); }
        return null;
      }
      if (computerSeatFor != g) ccue.seat.BotSteps.SHARED.reset();   // a new game: the computer plays on (Auto)
      computerSeat = p.seat(c.level); computerSeatFor = g; computerSeatLevel = c.level;
    }
    return computerSeat;
  }
  /** The computer's choice, applied as a player's own action: with secure dice its roll comes from the service. */
  void computerAct(Action a) {
    if (game.diceGame() != null && needsRandom(a)) {
      Game copy = game.trial(); copy.applyRecorded(Action.decode(a.core()));   // legal? (throws if not)
      serviceRoll(Action.decode(a.core()), null); return;
    }
    actLocal(a);
  }

  /** New game (the Start Screen): the scenario chooser, starting Vassal's game state first when none is open. */
  boolean newGameNow;
  void newGame() {
    if (Edition.GUEST) { panelFlash(I18n.t("ui.guest.cannotStart")); return; }
    if (game == null && GameModule.getGameModule().getGameState().isGameStarted()) { showStart(); return; }
    if (game != null && game.phase() != Game.Phase.OVER) { show("game"); return; }
    newGameNow = true; GameModule.getGameModule().getGameState().setup(true);
    SwingUtilities.invokeLater(() -> { if (newGameNow && game == null) { newGameNow = false; showStart(); } });
  }

  /**
   * The Guest welcome (core GuestIntro v0.75.0; Mark, 3 Dec 2026: "an intro to the module for the guest users. fire it
   * every time with an option to skip"): welcome and the data note, the game window, Good to know. One look (blocks), so
   * the look page is left out. Shown each time the Guest opens, over its Start Screen; Help › Welcome… again.
   */
  void showGuestWelcome(Runnable after) {
    ccue.ui.GuestIntro.Spec s = new ccue.ui.GuestIntro.Spec();
    s.words = (k, a) -> I18n.has(k) ? I18n.t(k, a) : null;
    s.privacy = k -> I18n.t(k);
    s.game = StartScreen.NAME; s.version = VERSION; s.picture = StartScreen.picture();
    s.parts.addAll(ccue.ui.GuestIntro.standardWindow(s, I18n.has("intro.buttons") ? I18n.t("intro.buttons") : "Back and Reset (take back an action, or the phase), Player Aids, Battle notes (the scenario's special rules), Display… (how the battlefield looks) and More… (comments, the battlefield turned, conceding)"));
    s.tips.addAll(ccue.ui.GuestIntro.standardTips(s, true));
    if (after != null) s.after = after;
    ccue.ui.GuestIntro.show(GameModule.getGameModule().getPlayerWindow(), s);
  }

  /** Tools › Start Screen below the dividing line (core standard "Module utilities in Tools", as CCA UE). */
  static final String PREF_SUB_MARK = "    \u2514 ";
  /** A sub-option's control greyed while its parent does not call for it; follows the parent's control as it is changed
   *  in the dialog (Vassal holds back the preference's own change events until OK). As CCA. */
  static void subOf(VASSAL.configure.Configurer child, java.util.function.BooleanSupplier parentOn, VASSAL.configure.Configurer parent) {
    Runnable ap = () -> SwingUtilities.invokeLater(() -> setControlsEnabled(child, parentOn.getAsBoolean() && !lightOff(child)));
    parent.addPropertyChangeListener(e -> ap.run());
    for (java.awt.Component x : all(parent.getControls())) {   // the dialog's own control, before OK
      if (x instanceof javax.swing.AbstractButton) ((javax.swing.AbstractButton) x).addActionListener(e -> ap.run());
      if (x instanceof javax.swing.JComboBox) ((javax.swing.JComboBox<?>) x).addActionListener(e -> ap.run());
    }
    ap.run();
  }
  static final String LIGHT_OFF = "ccmue.lightOff";
  static boolean lightOff(VASSAL.configure.Configurer c) { return c.getControls() instanceof JComponent && Boolean.TRUE.equals(((JComponent) c.getControls()).getClientProperty(LIGHT_OFF)); }
  static void setControlsEnabled(VASSAL.configure.Configurer c, boolean on) { for (java.awt.Component x : all(c.getControls())) x.setEnabled(on); }
  static java.util.List<java.awt.Component> all(java.awt.Component c) {
    java.util.List<java.awt.Component> out = new java.util.ArrayList<>(); if (c == null) return out; out.add(c);
    if (c instanceof java.awt.Container) for (java.awt.Component k : ((java.awt.Container) c).getComponents()) out.addAll(all(k));
    return out;
  }
  /** Light graphics (core GraphicsPower): each heavy option's control greyed, with the reason as its hover, while the
   *  computer is judged too slow (its sub-options greyed with it); back as its parent says once it is not. The saved
   *  values stay. As CCA. */
  static void lightPrefs(java.util.Map<ViewOptions.Opt, VASSAL.configure.Configurer> cfgs) {
    String tip = "<html><body style='width:340px'>" + ViewOptions.lightTip() + "</body></html>";
    for (java.util.Map.Entry<ViewOptions.Opt, VASSAL.configure.Configurer> e : cfgs.entrySet()) {
      ViewOptions.Opt o = e.getKey(), p = ViewOptions.PARENT.get(o);
      boolean off = ViewOptions.heavyOff(o) || p != null && ViewOptions.heavyOff(p);
      boolean byParent = p == null || !(cfgs.get(p) instanceof VASSAL.configure.BooleanConfigurer) || Boolean.TRUE.equals(((VASSAL.configure.BooleanConfigurer) cfgs.get(p)).booleanValue());
      VASSAL.configure.Configurer c = e.getValue();
      if (c.getControls() instanceof JComponent) ((JComponent) c.getControls()).putClientProperty(LIGHT_OFF, off);
      for (java.awt.Component x : all(c.getControls())) {
        if (!(x instanceof JComponent)) continue;
        JComponent j = (JComponent) x;
        if (off) { j.setEnabled(false); j.setToolTipText(tip); }
        else { if (tip.equals(j.getToolTipText())) j.setToolTipText(null); j.setEnabled(byParent); }
      }
    }
  }
  /** Light graphics (core GraphicsPower; as CCN 0.1.420 and CCA): a few seconds after the module opens, a battlefield-like
   *  drawing at the benchmark size (1440x875) is timed on a background thread. Once per session; never in a film. */
  static boolean graphicsMeasured;
  void measureGraphics() {
    if (graphicsMeasured || Boolean.getBoolean("ccmue.noGraphicsMeasure") || java.awt.GraphicsEnvironment.isHeadless()) return;
    graphicsMeasured = true;
    javax.swing.Timer d = new javax.swing.Timer(4000, e -> {
      int w = 1440, h = 875;
      ccue.ui.GraphicsPower.measure(w, h, ccue.ui.GraphicsPower.typicalFrame(w, h), () -> java.util.logging.Logger.getLogger("ccmue").info("CCMue: " + ccue.ui.GraphicsPower.summary() + " (" + w + "x" + h + ")"));
    });
    d.setRepeats(false); d.start();
  }
  void addToolsMenu() {
    try {
      javax.swing.JMenuBar mb = GameModule.getGameModule().getPlayerWindow().getJMenuBar();
      if (mb == null) return;
      // Tools built by core (ModuleMenus, v0.164.0; standards "Module utilities in Tools"): after Vassal's last dividing
      // line, once, with Vassal's unused entries hidden. No Play online… or Resync (as Napoleonics): the browser's Join an
      // open game… and Find an opponent… cover playing online
      ccue.vassal.ModuleMenus.Tools tl = new ccue.vassal.ModuleMenus.Tools();
      if (!Edition.GUEST) tl.startHereAsNew(I18n::t, () -> FirstBattle.preview(this));   // core v0.225.0: the Start Screen as a new player sees it, this session only
      tl.item(StartScreen.st("start.title"), null, () -> StartScreen.show(this));
      // Find an opponent… (core v0.145.0 Offer and Join): the battle on the board in a room of its own on the Vassal server
      javax.swing.JMenuItem offer = tl.item(I18n.t("ui.offer.menu"), ccue.ui.BrowserLook.tip(I18n.t("ui.offer.menuTip")),
          () -> { if (game != null) OnlineOffer.open(GameModule.getGameModule().getPlayerWindow(), game.scenario, mySide() == Side.TOP ? 1 : 0); });
      // Turn-based games…, Claim, Sign in with Discord… (Discord notes, as CCN UE; Mark, 13 and 29 Dec 2026). The Guest too.
      tl.item(I18n.t("ui.server.menu"), ccue.ui.BrowserLook.tip(I18n.t("ui.server.menuTip")), () -> server.choose(GameModule.getGameModule().getPlayerWindow()));
      javax.swing.JMenuItem claim = tl.item(I18n.t("ui.server.claim"), null, () -> server.claim(GameModule.getGameModule().getPlayerWindow()));
      tl.item(I18n.t("ui.discord.menu"), ccue.ui.BrowserLook.tip(I18n.t("ui.discord.menuTip")), () -> server.discordNotes(GameModule.getGameModule().getPlayerWindow()));
      claim.setEnabled(false);   // greyed, not hidden, until the opponent runs out of time (core standards, "Unavailable menu items are greyed")
      if (!Edition.GUEST) {   // the Guest makes no reports
        tl.gameReport(k -> StartScreen.st(k), () -> showReportDialog(null));   // Make a Game Report… (core words, Mark 30 Dec 2026)
        tl.item(I18n.t("ui.classic.menu"), ccue.ui.BrowserLook.tip(I18n.t("ui.classic.menuTip")), this::importClassic);
      }
      javax.swing.JMenu tools = tl.install(mb);
      if (tools != null) tools.addMenuListener(new javax.swing.event.MenuListener() {   // Claim only when the opponent ran out of time
        @Override public void menuSelected(javax.swing.event.MenuEvent e) { claim.setEnabled(server.mayClaim()); offer.setEnabled(game != null && game.winner() == null && !OnlineOffer.channels().isEmpty()); }
        @Override public void menuDeselected(javax.swing.event.MenuEvent e) { }
        @Override public void menuCanceled(javax.swing.event.MenuEvent e) { }
      });
      // Window, before Help: every open window by name (core WindowMenu, v0.140.0; standard "Window menu", from CCN)
      { String help = null; try { help = VASSAL.i18n.Resources.getString("General.help"); } catch (RuntimeException e) { }
        ccue.vassal.WindowMenu.install(mb, I18n.t("ui.window.menu"), I18n.t("ui.window.none"), help); }
    } catch (RuntimeException e) { /* the browser's ‹ Start Screen button has it too */ }
  }
  /** Tools › Import a classic game log… (core: classic logs import and film; as CCA's v4.3 import): a log of the classic
   *  Medieval module is played again as a UE game (ClassicImport) off the Swing thread, saved as a UE .vsav beside it,
   *  then made into a report and video, or opened in the module. */
  void importClassic() {
    java.awt.Component owner = GameModule.getGameModule().getPlayerWindow();
    java.util.prefs.Preferences fp = java.util.prefs.Preferences.userRoot().node("ccmue/classicimport");
    File log = ccue.ui.FilePicker.openOne(owner, I18n.t("ui.classic.menu"), new File(fp.get("dir", System.getProperty("user.home"))), I18n.t("ui.classic.filter"), "vlog");
    if (log == null) return;
    fp.put("dir", log.getAbsoluteFile().getParent());
    javax.swing.JProgressBar bar = new javax.swing.JProgressBar(); bar.setIndeterminate(true); bar.setString(I18n.t("ui.classic.working", log.getName())); bar.setStringPainted(true);
    bar.setPreferredSize(new java.awt.Dimension(420, 24));
    javax.swing.JDialog dlg = new javax.swing.JDialog(SwingUtilities.getWindowAncestor(owner), I18n.t("ui.classic.title"), java.awt.Dialog.ModalityType.MODELESS);
    javax.swing.JPanel pp = new javax.swing.JPanel(new java.awt.BorderLayout()); pp.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 12, 12)); pp.add(bar); dlg.setContentPane(pp);
    dlg.pack(); dlg.setLocationRelativeTo(owner); dlg.setVisible(true);
    String vmod = GameModule.getGameModule().getDataArchive().getName();
    Thread t = new Thread(() -> {
      ClassicImport.Made m = null; String err = null;
      try {
        String md = null;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(vmod)) { java.util.zip.ZipEntry e = z.getEntry("moduledata"); if (e != null) md = new String(z.getInputStream(e).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); } catch (IOException e) { }
        m = ClassicImport.convert(log, null, md);
      } catch (Exception | Error e) { err = e.getMessage() == null ? e.toString() : e.getMessage(); }
      final ClassicImport.Made made = m; final String error = err;
      SwingUtilities.invokeLater(() -> {
        dlg.dispose();
        if (made == null) { JOptionPane.showMessageDialog(owner, "<html><body style='width:380px'>" + esc(I18n.t("ui.classic.failed", error)) + "</body></html>", I18n.t("ui.classic.title"), JOptionPane.WARNING_MESSAGE); return; }
        String scen = made.result.scenario == null || made.result.scenario.name.isEmpty() ? made.code : made.code + " " + made.result.scenario.name;
        String msg = I18n.t("ui.classic.done", scen, made.result.turns, made.result.ruleTurns, made.result.correctedTurns, made.result.corrections, made.save.getName());
        Object[] opts = { I18n.t("ui.classic.video"), I18n.t("ui.classic.open"), I18n.t("ui.classic.close") };
        int k = JOptionPane.showOptionDialog(owner, "<html><body style='width:420px'>" + esc(msg).replace("\n", "<br>") + "</body></html>", I18n.t("ui.classic.title"),
            JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, opts, opts[0]);
        if (k == 0) runReport(made.save, made.save, made.save.getName().replaceAll("\\.vsav$", ""), "overview", GameFilm.available(), null, ClassicImport.players(made.result), null, false);
        else if (k == 1) GameModule.getGameModule().getGameState().loadGameInBackground(made.save);
      });
    }, "CCMUE classic import"); t.setDaemon(true); t.start();
  }
  static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }


  // ---------------------------------------------------------------- Quick setup and play levels (core QuickSetupGame)
  static ccue.vassal.QuickSetupLink quickSetup;
  boolean newInstall;
  CcmQuickSetup quickSetupGame() { return new CcmQuickSetup(() -> quickSetup.stored(), ccue.seat.SeatPlayers.available()); }
  JDialog openQuickSetup() {
    if (quickSetup == null || ccue.ui.OneWindow.front("ccm.quicksetup")) return null;
    JDialog d = quickSetup.open(GameModule.getGameModule().getPlayerWindow(), quickSetupGame(), I18n::t, StartScreen.picture(),
        p -> { try { GameModule.getGameModule().getPrefs().save(); } catch (IOException ignored) { } if (StartScreen.card != null && StartScreen.card.isShowing()) StartScreen.show(this); });
    if (d != null) ccue.ui.OneWindow.track("ccm.quicksetup", d);
    return d;
  }

  // ---------------------------------------------------------------- GMT's boxes (as CCN UE; Mark, 24 Dec 2026)
  /**
   * What a battle started from the browser may do: "play", "ask" (no boxes answer yet: ask, then start) or "lock". Only a
   * battle played alone (both sides, or against the computer) needs its boxes owned; with another person one owner at the
   * table is enough, which the module takes on trust (Mark, 24 Dec 2026). Community battles follow the same rule.
   */
  static String boxesDecision(boolean alone, Scenario sc, java.util.Set<Integer> owned) {
    if (!alone) return "play";
    if (sc.boxesMissing(owned == null ? java.util.Collections.singleton(0) : owned).isEmpty()) return "play";
    return owned == null ? "ask" : "lock";
  }
  boolean ownsBoxesFor(Scenario sc, ScenarioBrowser b) {
    if (Edition.GUEST || GraphicsEnvironment.isHeadless() || quickSetup == null || b == null || sc == null) return true;
    java.util.Set<Integer> owned = quickSetup.owned();
    String how = boxesDecision(b.playsSolo(), sc, owned);
    if ("play".equals(how)) return true;
    java.awt.Window w = GameModule.getGameModule().getPlayerWindow();
    if ("ask".equals(how)) {   // never asked: ask now, then try the battle again
      quickSetup.askBoxes(w, quickSetupGame(), o -> { savePrefs(); if (o != null) SwingUtilities.invokeLater(b::pressStart); });
      return false;
    }
    java.util.SortedSet<Integer> miss = sc.boxesMissing(owned);
    StringBuilder html = new StringBuilder("<html><body style='width:420px'><p>").append(I18n.t("ui.boxes.lockIntro")).append("</p><ul>");
    for (int i : miss) html.append("<li>").append(ccmue.ui.GmtBoxes.title(i).replace("&", "&amp;").replace("<", "&lt;")).append("</li>");
    html.append("</ul><p>").append(I18n.t("ui.boxes.lockPerson")).append("</p></body></html>");
    JDialog d = new JDialog(w, I18n.t("ui.boxes.lockTitle"), java.awt.Dialog.ModalityType.APPLICATION_MODAL);
    JPanel p = new JPanel(new BorderLayout(10, 10)); p.setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));
    p.add(new JLabel(html.toString()), BorderLayout.CENTER);
    JPanel bs = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    int[] pick = { 0 };
    JButton find = new ccue.ui.ReadableButton(I18n.t("ui.boxes.find")), change = new ccue.ui.ReadableButton(I18n.t("ui.boxes.change")), close = new ccue.ui.ReadableButton(I18n.t("ui.boxes.close"));
    find.addActionListener(e -> ccmue.ui.GmtBoxes.show(find));
    change.addActionListener(e -> { pick[0] = 1; d.dispose(); }); close.addActionListener(e -> d.dispose());
    bs.add(find); bs.add(change); bs.add(close);
    p.add(bs, BorderLayout.SOUTH); d.setContentPane(p); d.getRootPane().setDefaultButton(close);
    d.pack(); d.setLocationRelativeTo(w); d.setVisible(true);
    if (pick[0] == 1) quickSetup.askBoxes(w, quickSetupGame(), o -> { savePrefs(); if (o != null && sc.boxesMissing(o).isEmpty()) SwingUtilities.invokeLater(b::pressStart); });
    return false;
  }
  static void savePrefs() { try { GameModule.getGameModule().getPrefs().save(); } catch (IOException ignored) { } }

  // ---------------------------------------------------------------- Discord status (core UeDiscordStatus, as CCN, CCA and CCSB UE)
  /** The Discord asset key of this module's box art in the shared "Vassal" Discord application. */
  static final String DISCORD_ASSET = "ccm";
  void startDiscord() {
    try {
      ccue.vassal.UeDiscordStatus.Config c = new ccue.vassal.UeDiscordStatus.Config();
      c.name = "C&C Medieval";
      c.discordAsset = DISCORD_ASSET;
      c.libraryProject = null;
      c.moduleUrl = ccue.vassal.UeDiscordStatus.releasesPage("ccm");
      c.prefsTab = SYSTEM_TAB;
      c.strings = I18n::t;
      c.game = new ccue.vassal.UeDiscordStatus.Game() {
        boolean inBattle() { return game != null && panel != null && panel.isShowing(); }
        @Override public String scenario() {
          if (!inBattle()) return null;
          Scenario sc = game.scenario;
          String name = sc == null || sc.name == null || sc.name.isEmpty() ? scenarioName : sc.name;
          String date = sc == null || sc.date == null ? "" : sc.date.trim();
          return name == null ? null : !date.isEmpty() && !name.contains(date) ? name + " (" + date + ")" : name;
        }
        @Override public String progress() {
          if (!inBattle()) return null;
          Game g = game;
          return I18n.t("ui.discord.turn", g.turn()) + " · " + I18n.t("ui.discord.score", I18n.side(g, Side.TOP), g.banners(Side.TOP), g.banners(Side.BOTTOM), I18n.side(g, Side.BOTTOM));
        }
        @Override public String bot() { return inBattle() && ccue.seat.SeatPlayers.choice(game.options()) != null ? BOT_NAME : null; }
        /** The box the battle needs (as CCN's Scenario.box(); Mark, 30 Nov 2026): "ccm1" for The Crusades, else the module's "ccm". */
        boolean crusades() { Scenario sc = inBattle() ? game.scenario : null; return sc != null && sc.collection != null && sc.collection.startsWith("Expansion #1"); }
        @Override public String picture() { return crusades() ? DISCORD_ASSET + "1" : null; }
        @Override public String pictureText() { return crusades() ? "C&C Medieval: " + ccue.ui.ScenarioGroups.boxName(game.scenario.collection) : null; }
      };
      ccue.vassal.UeDiscordStatus.start(c);
    } catch (RuntimeException | LinkageError e) { /* no Discord status: the game goes on */ }
  }

  // ---------------------------------------------------------------- the shared line of sight thread (core LosThread; as CCSB UE)
  /** A line of sight thread from another player (P_LOS): shown on this board for a while. Never logged. */
  public static final class LosCmd extends Command {
    final String who, from, to;
    LosCmd(String who, String from, String to) { this.who = who == null ? "" : who; this.from = from; this.to = to; }
    @Override protected void executeCommand() {
      if (instance == null || instance.panel == null || instance.replayingLog()) return;
      try { Board.Hex a = Board.parse(from), b = Board.parse(to); SwingUtilities.invokeLater(() -> { if (instance.panel != null) instance.panel.board().losFrom(who, a, b); }); } catch (RuntimeException e) { }
    }
    @Override protected Command myUndoCommand() { return null; }
    @Override public boolean isLoggable() { return false; }
  }
  /** A line of sight thread drawn with Cmd / Ctrl held: to the other players online. */
  @Override public void shareLos(Board.Hex from, Board.Hex to) {
    if (from == null || to == null) return;
    try { VASSAL.build.module.ServerConnection sv = GameModule.getGameModule().getServer(); if (sv != null && sv.isConnected()) sv.sendToOthers(new LosCmd(myName(), from.toString(), to.toString())); } catch (RuntimeException e) { }
  }
  /** The name shown to others: the Quick setup's "Name to show in games", else Vassal's name. */
  String myName() {
    String n = quickSetup == null ? "" : quickSetup.displayName();
    if (n != null && !n.isEmpty()) return n;
    return pointerName();
  }
  /** The report or film running in a JVM of its own, or null. */
  Process filming;
  // ---------------------------------------------------------------- Report a game (core ReportDialog; ccmue.ui.GameReport)
  /** Report a game: the open game, one log, several logs of one game joined in play order, or a match. */
  void showReportDialog(ccue.ui.ReportDialog.Source pre) {
    if (ccue.ui.OneWindow.front("ccm.report")) return;   // a report is being made: its window comes to the front
    ccue.ui.ReportDialog.Spec s = new ccue.ui.ReportDialog.Spec();
    s.t = (k, x) -> I18n.has(k) ? I18n.t(k, x) : null;
    s.openGame = game == null ? null : logName();
    s.folder = AutoLog.current != null && AutoLog.current.getParentFile() != null ? AutoLog.current.getParentFile() : AutoLog.folder("x").getParentFile();
    s.videoOffered = true;   // without ffmpeg the report is made and the video left out (said in the result)
    s.source = pre != null ? pre : game != null ? ccue.ui.ReportDialog.Source.OPEN : ccue.ui.ReportDialog.Source.ONE;
    s.make = this::makeReport;
    ccue.ui.ReportDialog.show(GameModule.getGameModule().getPlayerWindow(), s);
  }
  void makeReport(ccue.ui.ReportDialog.Request r) {
    String level = r.level.name().toLowerCase(Locale.ROOT);
    try {
      switch (r.source) {
        case OPEN: {
          if (game == null) return;
          File tmp = File.createTempFile("ccmue-report", ".game");
          java.nio.file.Files.write(tmp.toPath(), (P_STATE + scenarioName + "\t" + String.join("\u0001", game.encodedHistory())).getBytes(java.nio.charset.StandardCharsets.UTF_8));
          runReport(tmp, AutoLog.current, logName(), level, r.video, null, "TOP=" + playerName(Side.TOP) + "|BOTTOM=" + playerName(Side.BOTTOM), null, true); return;
        }
        case MATCH: case ONE: {
          File f = r.game.toFile(); File ret = r.source == ccue.ui.ReportDialog.Source.MATCH && r.returnGame != null ? r.returnGame.toFile() : null;
          runReport(f, f, f.getName().replaceAll("\\.(vlog|vsav)$", ""), level, r.video, ret, null, null, false); return;
        }
        case CHAIN: {
          File first = r.logs.get(0).toFile();
          String base = first.getName().replaceAll("\\.(vlog|vsav)$", "") + " " + I18n.t("ui.greport.joinedName");
          if (r.saveJoined) {   // the joined log beside the first, to replay the whole game in one file
            File j = new File(first.getAbsoluteFile().getParentFile(), base + ".vlog");
            for (int n = 2; j.exists(); n++) j = new File(first.getAbsoluteFile().getParentFile(), base + " (" + n + ").vlog");
            java.nio.file.Files.copy(r.game, j.toPath());
            runReport(j, j, j.getName().replaceAll("\\.vlog$", ""), level, r.video, null, null, null, false);
          } else runReport(r.game.toFile(), r.game.toFile(), base, level, r.video, null, null, first.getAbsoluteFile().getParentFile(), false);
          return;
        }
      }
    } catch (IOException e) { JOptionPane.showMessageDialog(GameModule.getGameModule().getPlayerWindow(), I18n.t("ui.greport.failed", e.getMessage())); }
  }
  /** GameReport in a JVM of its own, with a progress window and a Stop button; the report set goes to a folder of its own
   *  under the log's folder ("Reports"), its text onto the clipboard. */
  void runReport(File gameFile, File log, String name, String level, boolean video, File ret, String players, File into, boolean deleteAfter) {
    java.awt.Component owner = panel != null && panel.isShowing() ? panel : GameModule.getGameModule().getPlayerWindow();
    if (filming != null && filming.isAlive()) { JOptionPane.showMessageDialog(owner, I18n.t("ui.greport.busy"), I18n.t("ui.greport.title"), JOptionPane.INFORMATION_MESSAGE); if (deleteAfter) gameFile.delete(); return; }
    File logDir = into != null ? into : log != null && log.getAbsoluteFile().getParentFile() != null ? log.getAbsoluteFile().getParentFile() : AutoLog.folder(name.replaceAll(" Game \\d+$", ""));
    String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm").format(new java.util.Date());
    File dir = new File(new File(logDir, "Reports"), (name + " " + level + " " + stamp).replaceAll("[\\\\/:*?\"<>|]", "-"));
    String vmod = GameModule.getGameModule().getDataArchive().getName();
    List<String> cmd = new ArrayList<>(Arrays.asList(new File(new File(System.getProperty("java.home"), "bin"), "java").getPath(),
        "-Xmx1500m", "-Djava.awt.headless=true", "-Dccmue.vmod=" + vmod, "-Dreport=" + level, "-Dvideo=" + (video && GameFilm.available() ? "full" : "none"), "-Dversion=" + VERSION));
    if (players != null) cmd.add("-Dplayers=" + players);
    if (video && GameFilm.available()) {   // Animation and sound, each on or off and kept for the next film (as Ancients and Napoleonics)
      java.util.prefs.Preferences fp = java.util.prefs.Preferences.userRoot().node("ccmue/film");
      JCheckBox fxMoves = new JCheckBox(I18n.t("ui.film.fx.moves"), fp.getBoolean("fxMoves", true));
      JCheckBox fxArrows = new JCheckBox(I18n.t("ui.film.fx.arrows"), fp.getBoolean("fxArrows", true));
      JCheckBox fxSound = new JCheckBox(I18n.t("ui.film.fx.sound"), fp.getBoolean("fxSound", true));
      JPanel op = new JPanel(); op.setLayout(new BoxLayout(op, BoxLayout.Y_AXIS));
      op.add(new JLabel(I18n.t("ui.film.fx.head"))); op.add(fxMoves); op.add(fxArrows); op.add(fxSound);
      if (JOptionPane.showConfirmDialog(owner, op, I18n.t("ui.greport.title"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) { if (deleteAfter) gameFile.delete(); return; }
      fp.putBoolean("fxMoves", fxMoves.isSelected()); fp.putBoolean("fxArrows", fxArrows.isSelected()); fp.putBoolean("fxSound", fxSound.isSelected());
      cmd.add("-DfxMoves=" + (fxMoves.isSelected() ? 1 : 0)); cmd.add("-DfxArrows=" + (fxArrows.isSelected() ? 1 : 0)); cmd.add("-DfxSound=" + (fxSound.isSelected() ? 1 : 0));
    }
    if (log != null && log.isFile()) cmd.add("-Dvlog=" + log.getPath());
    if (ret != null) cmd.add("-Dreturn=" + ret.getPath());
    cmd.addAll(Arrays.asList("-cp", System.getProperty("java.class.path") + File.pathSeparator + vmod, "ccmue.ui.GameReport", gameFile.getPath(), dir.getPath()));
    JProgressBar bar = new JProgressBar(0, 1); bar.setStringPainted(true); bar.setIndeterminate(true);
    JButton stop = new ccue.ui.ReadableButton(I18n.t("ui.film.cancel"));
    JDialog dlg = new JDialog(SwingUtilities.getWindowAncestor(owner), I18n.t("ui.greport.title"), java.awt.Dialog.ModalityType.MODELESS);
    ccue.ui.OneWindow.track("ccm.report", dlg); dlg.getRootPane().putClientProperty("ccmue.keep", true);
    JPanel pp = new JPanel(new BorderLayout(8, 8)); pp.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
    bar.setPreferredSize(new Dimension(360, 24)); pp.add(bar, BorderLayout.CENTER); pp.add(stop, BorderLayout.EAST);
    JLabel where = new JLabel("<html><div style='width:420px'>" + I18n.t("ui.greport.where", dir.getPath()).replace("&", "&amp;").replace("<", "&lt;") + "</div></html>");
    where.setFont(where.getFont().deriveFont(11.5f)); pp.add(where, BorderLayout.SOUTH);
    dlg.setContentPane(pp); dlg.pack(); dlg.setLocationRelativeTo(owner);
    boolean noFfmpeg = video && !GameFilm.available();
    // a film: core's film progress window (core v0.100.0, standards "The film's progress window") in place of the report's bar
    final ccue.film.FilmProgress fp = video && !noFfmpeg ? new ccue.film.FilmProgress(SwingUtilities.getWindowAncestor(owner),
        name.replaceAll(" Game \\d+$", ""), (k, a) -> I18n.t(k, a), () -> { Process f = filming; if (f != null) f.destroy(); }) : null;
    if (fp != null) { ccue.ui.OneWindow.track("ccm.report", fp.window()); fp.show(); } else dlg.setVisible(true);
    Thread t = new Thread(() -> {
      String folder = null, error = null, report = null, page = null, vid = null;
      try {
        filming = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        stop.addActionListener(e -> filming.destroy());
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(filming.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
          String l;
          while ((l = r.readLine()) != null) {
            if (fp != null && (l.startsWith("PROGRESS ") || l.startsWith("VPROGRESS ") || l.startsWith("VTURN ") || l.startsWith("VSTAGE "))) { if (l.startsWith("V")) fp.feed(l.substring(1)); continue; }   // the film's steps, turns and stages
            if (l.startsWith("PROGRESS ") || l.startsWith("VPROGRESS ")) { String[] p = l.split(" "); int d = Integer.parseInt(p[1]), n = Integer.parseInt(p[2]); String key = l.startsWith("V") ? "ui.greport.makingVideo" : "ui.greport.making";
              SwingUtilities.invokeLater(() -> { bar.setIndeterminate(false); bar.setMaximum(Math.max(1, n)); bar.setValue(d); bar.setString(I18n.t(key, d, n)); }); }
            else if (l.startsWith("FOLDER ")) folder = l.substring(7);
            else if (l.startsWith("REPORT ")) report = l.substring(7);
            else if (l.startsWith("PAGE ")) page = l.substring(5);
            else if (l.startsWith("VIDEO ")) vid = l.substring(6);
            else if (l.startsWith("ERROR ")) error = l.substring(6);
            else if (l.contains("Exception") && error == null) error = l;
          }
        }
        filming.waitFor();
      } catch (Exception e) { error = String.valueOf(e.getMessage()); }
      finally { if (deleteAfter) gameFile.delete(); }
      final String fo = folder, err = error, rep = report, pg = page;
      if (fp != null) fp.close();
      SwingUtilities.invokeLater(() -> {
        dlg.dispose();
        if (fo == null || rep == null) { if (err != null) JOptionPane.showMessageDialog(owner, I18n.t("ui.greport.failed", err), I18n.t("ui.greport.title"), JOptionPane.WARNING_MESSAGE); return; }
        String msg = I18n.t("ui.greport.done", new File(fo).getName());
        try {
          String text = new String(java.nio.file.Files.readAllBytes(new File(rep).toPath()), java.nio.charset.StandardCharsets.UTF_8);
          java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
          msg += "\n" + I18n.t("ui.greport.copied");
        } catch (Exception | Error ignored) { }
        if (noFfmpeg) msg += "\n" + I18n.t("ui.film.noFfmpeg");
        Object[] opts = { I18n.t("ui.greport.openPage"), I18n.t("ui.greport.open"), I18n.t("ui.greport.close") };
        int ch = JOptionPane.showOptionDialog(owner, msg, I18n.t("ui.greport.title"), JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, opts, opts[0]);
        try { if (ch == 0 && pg != null) java.awt.Desktop.getDesktop().open(new File(pg)); else if (ch == 1) java.awt.Desktop.getDesktop().open(new File(fo)); } catch (Exception ex) { /* the path is in the message */ }
      });
    }, "CCMUE report"); t.setDaemon(true); t.start();
  }


  // ---------------------------------------------------------------- same-password seat guard (from Ancients)
  /** The seat record (roster side to the name of who took it), saved and sent with the game. */
  public static final class SeatsCmd extends Command {
    final Map<String, String> names;
    SeatsCmd(Map<String, String> names) { this.names = new TreeMap<>(names); }
    @Override protected void executeCommand() { if (instance != null) { instance.seatNames.clear(); instance.seatNames.putAll(names); } }
    @Override protected Command myUndoCommand() { return null; }
  }
  final Map<String, String> seatNames = new TreeMap<>();
  /** A screen whose password matches another player's seat: it watches (named here), and takes no seat. */
  String seatClash;
  boolean seatPending;
  /** The other players in this Vassal room (none in the Main Room or offline). */
  static List<VASSAL.chat.Player> roomOthers() {
    List<VASSAL.chat.Player> l = new ArrayList<>();
    try {
      VASSAL.build.module.ServerConnection sc = GameModule.getGameModule().getServer();
      if (!(sc instanceof VASSAL.chat.ChatServerConnection) || !sc.isConnected()) return l;
      VASSAL.chat.ChatServerConnection s = (VASSAL.chat.ChatServerConnection) sc;
      VASSAL.chat.Room here = s.getRoom(); if (here == null || (s instanceof VASSAL.chat.node.NodeClient && ((VASSAL.chat.node.NodeClient) s).isDefaultRoom(here))) return l;
      VASSAL.chat.Player me = s.getUserInfo();
      for (VASSAL.chat.Player p : here.getPlayerList()) if (me == null || !p.getId().equals(me.getId())) l.add(p);
    } catch (RuntimeException | LinkageError e) { }
    return l;
  }
  /** The recorded holder of the seat Vassal's roster gives this screen (by its password), when that is another name. */
  String recordedHolder() {
    String side = PlayerRoster.getMySide(); if (side == null || side.equals(PlayerRoster.OBSERVER)) return null;
    String n = seatNames.get(side); return n == null || n.equals(myName()) ? null : n;
  }
  String seatText(String rosterSide) { return ScenarioBrowser.sideText(toChoice(rosterSide), game == null ? null : game.scenario); }
  /** "This game's <side> seat was taken by <name>, and your Vassal password matches theirs. Are you <name>?" Yes: the seat
   *  is recorded under this name (logged). No: this screen watches. */
  boolean askHolder(String rec) {
    String side = PlayerRoster.getMySide();
    int a = JOptionPane.showConfirmDialog(holder, I18n.t("ui.seat.areYou", rec, seatText(side)), I18n.t("ui.join.samePasswordTitle"), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
    if (a == JOptionPane.YES_OPTION) {
      Map<String, String> seats = new TreeMap<>(seatNames); seats.put(side, myName());
      Command c = new SeatsCmd(seats); c.execute(); GameModule.getGameModule().sendAndLog(c);
      return true;
    }
    seatClash = rec; if (panel != null) panel.refresh(); clashNote(false);
    return false;
  }
  void clashNote(boolean atTable) {
    String side = PlayerRoster.getMySide();
    JOptionPane.showMessageDialog(holder, I18n.t(atTable ? "ui.join.samePassword" : "ui.seat.notYours", seatClash, side == null ? "" : seatText(side)), I18n.t("ui.join.samePasswordTitle"), JOptionPane.WARNING_MESSAGE);
  }
  /** A game arrived (joined, or a save or log opened): once Vassal has seated this screen, its seat is checked against the
   *  record. A seat recorded under another name whose holder is in the room makes this screen a watcher; one whose holder
   *  is not here asks "Are you ...?". Your own name on a seat is a rejoin, from any computer. */
  void seatCheckSoon() {
    javax.swing.Timer t = new javax.swing.Timer(1500, e -> {
      seatPending = false;
      if (game == null || seatClash != null) return;
      String rec = recordedHolder(); if (rec == null) return;
      boolean there = false; for (VASSAL.chat.Player p : roomOthers()) if (rec.equals(p.getName())) there = true;
      if (there) { seatClash = rec; if (panel != null) panel.refresh(); clashNote(true); }
      else askHolder(rec);
    });
    t.setRepeats(false); t.start();
  }
}
