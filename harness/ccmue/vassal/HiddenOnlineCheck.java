// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import VASSAL.build.GameModule;
import VASSAL.chat.ChatServerConnection;
import VASSAL.chat.Room;
import VASSAL.chat.SimpleRoom;
import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.ui.ScenarioBrowser;
import ccue.engine.Hands;
import ccue.engine.Side;
import ccue.vassal.HandService;
import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/**
 * Hidden hands between two real copies of the module, ported from Napoleonics' harness/HiddenOnlineCheck (31 Dec 2026):
 * two Vassal players, each with its own home (so its own identity and hand keys), in one game room on a local Vassal
 * server, the cards dealt by the fair play service's local dev server. Varrobot plays each side on its own computer
 * through the module's own act(), from that computer's copy of the game only, without waiting for anything a player
 * could not see (so a click can land while a card is being dealt).
 *   java -cp "$V/*" VASSAL.chat.node.Server -port 5070 -URL null
 *   xvfb-run -a java -Duser.home=H1 -Dccmue.hiddenHands=true -Dccue.diceUrl=.. -Dccmue.diceUrl=.. -Dccue.diceKey=..
 *     -cp "build/harness:build/mod:$V/*" ccmue.vassal.HiddenOnlineCheck host <vmod> <out> 5070 <code> <stop>
 *   xvfb-run -a java -Duser.home=H2 ... join <vmod> <out> 5070 <code> <stop>
 * stop > 0: after so many actions each writes what its memory holds (a heap dump), saves the game and quits. Run again
 * with stop 0 and -Dresume=true: the host opens its save in the room, the other joins, and they play to the end, where
 * both must show every card; then every card a player could not see at the stop is looked for, by its salt, in that
 * player's memory and save of that moment: none may be there, while the player's own cards must be.
 * -Dmail=true: by email, one visit of one player at a time (run host and join in turn with the same out); with
 * -Dconcede=N the side to move once N actions are in the game concedes, and the next visits must show every card.
 */
public final class HiddenOnlineCheck {
  static PrintStream log; static String out, role; static int fails;
  static final String ROOM = "Hidden hands check";
  static void check(boolean ok, String what) { log.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) fails++; }
  static boolean on(String f) { return new File(out, f).exists(); }
  static void mark(String f) throws IOException { new File(out, f).createNewFile(); }
  static void both(String f, int secs) throws Exception { mark(f + "-" + role); for (int i = 0; i < secs * 4 && !(on(f + "-host") && on(f + "-join")); i++) Thread.sleep(250); }
  static void idle() throws Exception { for (int i = 0; i < 6; i++) { SwingUtilities.invokeAndWait(() -> { }); Thread.sleep(200); } }

  public static void main(String[] a) throws Exception {
    role = a[0]; String vmod = a[1]; out = a[2]; int port = Integer.parseInt(a[3]); String code = a[4]; int stop = Integer.parseInt(a[5]);
    boolean resume = Boolean.getBoolean("resume"), host = role.equals("host"), mail = Boolean.getBoolean("mail");
    new File(out).mkdirs(); log = new PrintStream(new FileOutputStream(out + "/" + role + (mail ? "-mail" : resume ? "-2" : "-1") + ".log", mail), true, "UTF-8"); HiddenPlay.WATCH_MS = 3000;
    try { run(vmod, port, code, stop, resume, host, mail); } catch (Throwable t) { t.printStackTrace(log); fails++; }
    log.println(fails == 0 ? "ALL OK" : "FAILURES " + fails); Thread.sleep(500); Runtime.getRuntime().halt(fails == 0 ? 0 : 1);
  }

  static ChatServerConnection server() { return OnlineOffer.server(); }

  /** Signed in with Discord, the service's stand-in for it (-Ddiscord=its code), as if in the browser (as Samurai Battles). */
  static void signIn() throws Exception {
    String url = ccue.vassal.DiceService.url, state = ccue.vassal.RoomLink.Notes.linkUrl(url, ccue.vassal.ServerPlay.playerSecret()).replaceAll(".*[?&]state=([0-9a-f]+).*", "$1");
    int sc = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + "/discord/callback?code=" + System.getProperty("discord") + "&state=" + state)).build(), java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode();
    ccue.vassal.AccountIdentity.get().refresh(url);
    check(sc == 200 && ccue.vassal.AccountIdentity.get().signedIn(), "signed in with Discord");
  }
  static void run(String vmod, int port, String code, int stop, boolean resume, boolean host, boolean mail) throws Exception {
    dialogs();
    new Thread(() -> { try { VASSAL.launch.Player.main(new String[] { "--load", vmod }); } catch (Throwable t) { t.printStackTrace(log); } }).start();
    long t0 = System.currentTimeMillis();
    while (GameModule.getGameModule() == null || GameModule.getGameModule().getPlayerWindow() == null || !GameModule.getGameModule().getPlayerWindow().isVisible() || CCMUEModule.getInstance() == null) {
      Thread.sleep(300); if (System.currentTimeMillis() - t0 > 180000) throw new IllegalStateException("Vassal did not open");
    }
    GameModule gm = GameModule.getGameModule(); CCMUEModule m = CCMUEModule.getInstance();
    SwingUtilities.invokeAndWait(() -> { gm.getPrefs().setValue(GameModule.REAL_NAME, host ? "Mark" : "Nick"); gm.getPlayerWindow().setSize(1440, 875);
      Properties p = new Properties(); p.setProperty("type", "private"); p.setProperty("nodeHost", "localhost"); p.setProperty("nodePort", String.valueOf(port));
      VASSAL.chat.ServerAddressBook.getInstance().setCurrentServer(p); });
    idle();
    File save = new File(out, role + ".vsav");
    if (System.getProperty("discord") != null && !ccue.vassal.AccountIdentity.get().signedIn()) signIn();   // two-player games need Discord (0.0.161)
    if (mail) { mail(gm, m, code, host); return; }
    if (host) {
      if (resume) { SwingUtilities.invokeAndWait(() -> gm.getGameState().loadGameInBackground(save)); for (int i = 0; i < 240 && (m.game == null || m.game.historySize() == 0); i++) Thread.sleep(250); }
      else {
        setOut(gm, m, code);
        SwingUtilities.invokeAndWait(m::startGame);
        for (int i = 0; i < 240 && (m.game == null || m.game.historySize() == 0); i++) Thread.sleep(250);
      }
      SwingUtilities.invokeAndWait(() -> server().setConnected(true));
      for (int i = 0; i < 60 && !server().isConnected(); i++) Thread.sleep(500);
      Thread.sleep(2000); SwingUtilities.invokeAndWait(() -> server().setRoom(new SimpleRoom(ROOM)));
      Thread.sleep(2000); log.println("hosting: connected " + server().isConnected() + ", room " + server().getRoom() + ", rooms " + Arrays.toString(server().getAvailableRooms()));
      mark((resume ? "again-" : "") + "hosted");
      for (int i = 0; i < 360 && !on((resume ? "again-" : "") + "seated"); i++) Thread.sleep(500);
      Thread.sleep(2500);
    } else {
      for (int i = 0; i < 400 && !on((resume ? "again-" : "") + "hosted"); i++) Thread.sleep(500);
      Room[] found = new Room[1];
      for (int i = 0; i < 90 && found[0] == null; i++) {
        SwingUtilities.invokeAndWait(() -> { if (!server().isConnected()) server().setConnected(true); }); Thread.sleep(1000);
        SwingUtilities.invokeAndWait(() -> { for (Room r : server().getAvailableRooms()) if (r != null && ROOM.equals(r.getName())) found[0] = r; });
        if (i % 10 == 9) log.println("looking: connected " + server().isConnected() + ", rooms " + Arrays.toString(server().getAvailableRooms()));
      }
      check(found[0] != null, "the host's room is listed");
      if (found[0] == null) return;
      SwingUtilities.invokeAndWait(() -> server().setRoom(found[0]));
      for (int i = 0; i < 240 && (m.game == null || m.game.historySize() == 0); i++) Thread.sleep(250);
      Thread.sleep(3000); SwingUtilities.invokeAndWait(() -> { if (m.mySide() == null) m.claimSide(ScenarioBrowser.TOP); });
      Thread.sleep(1500); mark((resume ? "again-" : "") + "seated");
    }
    for (int i = 0; i < 240 && (m.game == null || m.game.historySize() == 0); i++) Thread.sleep(250);
    check(m.game != null && m.game.hiddenHands(), "the game uses hidden hands (" + (m.game == null ? null : m.game.historySize() + " actions, my side " + m.mySide()) + ")");
    if (m.game == null || !m.game.hiddenHands()) return;
    Side me = m.mySide(); check(me != null, "this computer holds a side");
    int[] n = play(m, me, stop, host);
    log.println("PLAYED " + n[0] + " actions here, " + n[1] + " refused, " + n[4] + " clicks turned away while busy, " + m.game.historySize() + " in the game, " + m.game.phase());
    check(n[1] == 0, "no step refused"); check(n[2] == 0, "the other side's hand never seen here (" + n[3] + " looks)");
    String gid = m.game.hiddenGame();
    if (stop > 0) {   // quit part-way: what this computer holds now
      StringBuilder un = new StringBuilder(), own = new StringBuilder();
      SwingUtilities.invokeAndWait(() -> { for (Side s : Side.values()) for (Hands.Slot x : m.game.hiddenHeld(s)) (s == me ? own : un).append(x.k).append('\n'); });
      write("unseen-" + role, un); write("own-" + role, own); write("game-" + role, new StringBuilder(HiddenServiceCheck.view(m.game) + "\n" + String.join("\n", m.game.encodedHistory())));
      File hp = new File(out, role + ".hprof"); hp.delete();
      java.lang.management.ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(hp.getPath(), false);
      SwingUtilities.invokeAndWait(() -> { try { gm.getGameState().saveGame(save); } catch (Exception e) { e.printStackTrace(log); } }); Thread.sleep(3000);
      check(save.length() > 1000, "saved (" + save.length() + " bytes)"); both("stopped", 60); String o = read("game-" + (host ? "join" : "host"));
      check(o.equals(read("game-" + role)), "both computers hold the same game"); return;
    }
    check(m.game.phase() == Game.Phase.OVER, "the game was played to its end");
    for (int i = 0; i < 160 && !m.game.hiddenPublished(); i++) { SwingUtilities.invokeAndWait(() -> { if (m.panel != null) m.panel.refresh(); }); Thread.sleep(250); }
    check(m.game.hiddenPublished(), "at the end every card is shown"); both("over", 90); Thread.sleep(1500);
    SwingUtilities.invokeAndWait(() -> { try { write("end-" + role, new StringBuilder(HiddenServiceCheck.view(m.game))); } catch (IOException e) { } }); both("ended", 60);
    check(read("end-host").equals(read("end-join")), "both computers end with the same game");
    if (!on(role + ".hprof")) return;
    Map<String, String> salt = new HashMap<>(); for (Hands.Card c : HandService.published(gid)) salt.put(String.valueOf(c.k), c.salt);
    Set<String> unseen = lines("unseen-" + role), mine = lines("own-" + role);
    Set<String> want = new HashSet<>(); for (String k : unseen) want.add(salt.get(k)); for (String k : mine) want.add(salt.get(k)); want.remove(null);
    Set<String> held = want.isEmpty() ? Collections.emptySet() : scan(new File(out, role + ".hprof"), want); int leaks = 0, own = 0;
    for (String k : unseen) if (held.contains(salt.get(k))) { leaks++; log.println("LEAK " + k); } for (String k : mine) if (held.contains(salt.get(k))) own++;
    check(leaks == 0, "none of the " + unseen.size() + " cards unseen at the stop was in this computer's memory"); check(own == mine.size(), "its own " + own + " of " + mine.size() + " were (the search works)");
    byte[] sv = Files.readAllBytes(save.toPath()); String saved = new String(sv, StandardCharsets.ISO_8859_1); int inSave = 0;
    for (String k : unseen) if (salt.get(k) != null && saved.contains(salt.get(k))) inSave++;
    check(inSave == 0, "no card unseen at the stop was in the saved game file (as written)");
  }

  /** Sets out the battle as the BOTTOM player, with the service's dice (so hidden hands). */
  static void setOut(GameModule gm, CCMUEModule m, String code) throws Exception {
    SwingUtilities.invokeAndWait(() -> gm.getGameState().setup(true)); idle();
    SwingUtilities.invokeAndWait(() -> { m.claimSide(ScenarioBrowser.BOTTOM); m.startNew(code, new TreeSet<>(Collections.singleton("SECURE_DICE"))); });
    idle(); Thread.sleep(1500);
    SwingUtilities.invokeAndWait(() -> { if (m.mySide() == null) m.claimSide(ScenarioBrowser.BOTTOM); });
    idle();
  }

  /** Varrobot plays this side here until the game ends, stop actions are in the game, or nothing moves for a minute.
   *  {played, refused, other hand seen, looks, clicks turned away while busy}. */
  static int[] play(CCMUEModule m, Side me, int stop, boolean host) throws Exception {
    HeuristicBot bot = new HeuristicBot(); Random r = new Random(host ? 1 : 2); RandomPlayer rp = new RandomPlayer(r); int[] n = new int[5]; long quiet = System.currentTimeMillis(); int seen = -1;
    long end = System.currentTimeMillis() + Integer.getInteger("secs", 900) * 1000L;
    while (System.currentTimeMillis() < end) {
      int[] st = { 0 };
      SwingUtilities.invokeAndWait(() -> {
        Game g = m.game; if (g.phase() == Game.Phase.OVER || stop > 0 && g.historySize() >= stop) { st[0] = 9; return; }
        for (Card c : g.hand(me.other())) if (!c.isHidden() && g.hiddenShown().values().stream().noneMatch(x -> x[0].equals(c.name()))) n[2]++;
        n[3]++;
        Decision d = g.decision(); if (d == null || !m.canAct(d.side) || !m.rollPending.isEmpty() || !m.awaitingCommit.isEmpty()) return;
        for (Card c : g.hand(me)) if (c.isHidden()) return;   // still being opened
        Action x = null; for (int i = 0; i < 20 && x == null; i++) { Action y = i < 3 ? bot.choose(g, r) : rp.choose(g); if (y != null && y.type != Action.Type.CONCEDE && y.type != Action.Type.OVERRIDE) x = y; }
        if (x == null) return;
        boolean busy = m.serviceBusy; int h0 = g.historySize();
        try { m.act(x); if (busy) n[4]++; else n[0]++; st[0] = 1; } catch (IllegalArgumentException e) { n[1]++; log.println("REFUSED " + x.core() + " at " + d + ": " + e.getMessage()); }
      });
      if (st[0] == 9) break;
      int h = m.game.historySize(); if (h != seen) { if (h / 50 != seen / 50) log.println("at " + h + " actions, " + m.game.phase() + " " + new java.util.Date()); seen = h; quiet = System.currentTimeMillis(); }
      if (System.currentTimeMillis() - quiet > 60000) {
        SwingUtilities.invokeAndWait(() -> { StringBuilder sb = new StringBuilder("HELD " + me + " mySide " + m.mySide() + ":");
          for (Hands.Slot x : m.game.hiddenHeld(me)) { String[] o = m.hidden.opener(x.k); sb.append(' ').append(x.k).append(x.locked == null ? "-unlocked" : "-locked").append('=').append(o == null ? "null" : o[0]); }
          sb.append(" hand ").append(m.game.hand(me));
          for (String f : new String[] { "gid", "side", "key", "claiming", "fetching", "claimRefused" }) try { java.lang.reflect.Field fl = HiddenPlay.class.getDeclaredField(f); fl.setAccessible(true); sb.append(' ').append(f).append('=').append(fl.get(m.hidden)); } catch (Exception e) { sb.append(' ').append(f).append("?"); }
          sb.append(" game=").append(m.game.hiddenGame());
          log.println(sb); });
        check(false, "stuck at " + h + " actions: " + m.game.decision() + ", busy " + m.serviceBusy + ", claim " + m.hidden.claimRefused); break; }
      Thread.sleep(st[0] == 1 ? 25 : 60);
    }
    Thread.sleep(3000);
    return n;
  }

  /** By email: one visit of one player, the other's copy shut. The host's first visit sets the game out; each visit opens
   *  it, plays while it is this side's move, and quits. "over" is written once a visit finds the game over. */
  static void mail(GameModule gm, CCMUEModule m, String code, boolean host) throws Exception {
    boolean first = !on("room");
    if (first) {
      setOut(gm, m, code); SwingUtilities.invokeAndWait(() -> m.server.wanted = true);
      SwingUtilities.invokeLater(m::startGame);
    } else { String id = read("room"); SwingUtilities.invokeLater(() -> m.server.open(id, gm.getPlayerWindow(), host ? "BOTTOM" : "TOP", false)); }
    for (int i = 0; i < 300 && (m.game == null || m.game.historySize() == 0 || m.server.link() == null); i++) Thread.sleep(200);
    check(m.game != null && m.server.link() != null && m.game.hiddenHands(), "the by-email game is open, with hidden hands"); if (m.game == null || m.server.link() == null) return;
    if (first) write("room", new StringBuilder(m.server.link().game));
    for (int i = 0; i < 100 && m.server.playingBack(); i++) Thread.sleep(200);
    Thread.sleep(2500);
    Side me = m.mySide();
    HeuristicBot bot = new HeuristicBot(); Random r = new Random(m.game.historySize()); RandomPlayer rp = new RandomPlayer(r); int[] n = new int[3]; int from = m.game.historySize(); long quiet = System.currentTimeMillis();
    while (System.currentTimeMillis() - quiet < 8000 && m.game.phase() != Game.Phase.OVER) {
      boolean[] did = { false };
      SwingUtilities.invokeAndWait(() -> {
        Game g = m.game; for (Card c : g.hand(me.other())) if (!c.isHidden() && g.hiddenShown().values().stream().noneMatch(x -> x[0].equals(c.name()))) n[2]++;
        Decision d = g.decision(); if (d == null || !m.canAct(d.side) || m.serviceBusy || !m.rollPending.isEmpty() || !m.awaitingCommit.isEmpty()) return;
        for (Card c : g.hand(me)) if (c.isHidden()) return;
        Action x = null; for (int i = 0; i < 20 && x == null; i++) { Action y = i < 3 ? bot.choose(g, r) : rp.choose(g); if (y != null && y.type != Action.Type.CONCEDE && y.type != Action.Type.OVERRIDE) x = y; }
        int cAt = Integer.getInteger("concede", 0);   // -Dconcede=N: past N actions this side concedes at its next move (the by-email end, as Samurai Battles)
        if (cAt > 0 && g.historySize() >= cAt) x = new Action(Action.Type.CONCEDE, me.name());
        if (x != null) try { int h0 = g.historySize(); m.act(x); n[0]++; did[0] = true; } catch (IllegalArgumentException e) { n[1]++; log.println("REFUSED " + x.core() + " at " + d + ": " + e.getMessage()); }
      });
      if (did[0]) quiet = System.currentTimeMillis(); Thread.sleep(60);
    }
    Thread.sleep(3000); int size = m.game.historySize();
    log.println("VISIT me " + me + ", from " + from + " to " + size + ", " + n[0] + " played here, now " + m.game.decision() + " published " + m.game.hiddenPublished());
    check(n[1] == 0 && n[2] == 0, "nothing refused, the other hand never seen");
    boolean stuck = m.game.decision() != null && m.game.decision().side == me && m.game.phase() != Game.Phase.OVER; check(!stuck, "waiting for the other player, not stuck");
    if (m.game.phase() == Game.Phase.OVER) {
      for (int i = 0; i < 80 && !m.game.hiddenPublished(); i++) { SwingUtilities.invokeAndWait(() -> { if (m.panel != null) m.panel.refresh(); }); Thread.sleep(250); }
      if (on("over")) check(m.game.hiddenPublished(), "both have seen the end: every card shown"); mark("over");
    }
  }

  /** Answers Vassal's and the module's dialogs (name, logs, seats) so a run never waits. */
  static void dialogs() {
    Thread t = new Thread(() -> { while (true) { try { Thread.sleep(400);
      for (Window w : Window.getWindows()) if (w instanceof JDialog && w.isVisible() && ((JDialog) w).isModal()) { JDialog d = (JDialog) w;
        List<Component> all = new ArrayList<>(); walk(d.getContentPane(), all);
        StringBuilder sb = new StringBuilder(); for (Component c : all) { if (c instanceof JButton) sb.append('[').append(((JButton) c).getText()).append(']'); if (c instanceof JLabel) sb.append(((JLabel) c).getText()).append(' '); }
        log.println("DIALOG " + d.getTitle() + " " + sb);
        SwingUtilities.invokeLater(() -> {
          for (Component c : all) { if (c instanceof JPasswordField) ((JPasswordField) c).setText("pw-" + role); else if (c instanceof JTextField && ((JTextField) c).getText().isEmpty()) ((JTextField) c).setText(role.equals("host") ? "Mark" : "Nick"); }
          for (Component c : all) if (c instanceof JButton && String.valueOf(((JButton) c).getText()).matches("(?i)finish|ok|yes|accept|join|continue|close")) { ((JButton) c).doClick(); return; }
          d.dispose();
        });
        Thread.sleep(600);
      } } catch (Throwable e) { } } });
    t.setDaemon(true); t.start();
  }
  static void walk(Container c, List<Component> out) { for (Component k : c.getComponents()) { out.add(k); if (k instanceof Container) walk((Container) k, out); } }

  static Set<String> lines(String f) throws IOException { Set<String> s = new TreeSet<>(); for (String x : read(f).split("\n")) if (!x.trim().isEmpty()) s.add(x.trim()); return s; }
  static void write(String f, StringBuilder s) throws IOException { Files.write(Paths.get(out, f), s.toString().getBytes(StandardCharsets.UTF_8)); }
  static String read(String f) throws IOException { return new String(Files.readAllBytes(Paths.get(out, f)), StandardCharsets.UTF_8); }
  /** Which of the words (all of one length, plain ASCII) the file holds, as one-byte or two-byte text. */
  static Set<String> scan(File f, Set<String> words) throws IOException {
    Set<String> got = new HashSet<>(); int len = words.iterator().next().length(); Map<Integer, List<String>> first = new HashMap<>();
    for (String w : words) first.computeIfAbsent(w.charAt(0) << 16 | w.charAt(1) << 8 | w.charAt(2), k -> new ArrayList<>()).add(w);
    byte[] b = new byte[1 << 24]; int keep = 0, r; int over = len * 2;
    try (InputStream in = new FileInputStream(f)) {
      while ((r = in.read(b, keep, b.length - keep)) > 0) {
        int n = keep + r;
        for (int i = 0; i + over <= n; i++) for (int step = 1; step <= 2; step++) {
          List<String> l = first.get((b[i] & 255) << 16 | (b[i + step] & 255) << 8 | (b[i + 2 * step] & 255)); if (l == null) continue;
          for (String w : l) { boolean ok = true; for (int j = 3; j < len && ok; j++) ok = b[i + j * step] == w.charAt(j); if (ok) got.add(w); }
        }
        keep = Math.min(over, n); System.arraycopy(b, n - keep, b, 0, keep);
      }
    }
    return got;
  }
}
