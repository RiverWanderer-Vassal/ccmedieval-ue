// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccue.results.GameLog;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * A finished game as a film (Mark, 11 Nov 2026: "output the game as a video"). Reads a CCM UE log or save, replays it
 * one action at a time through the engine, and draws the game screen after each one as a frame: what the players saw,
 * the battle dice included. Writes the frames, an ffmpeg concat list (each frame held for as long as its step needs:
 * a roll longer than a move) and the battle log as subtitles timed to the frames, then runs ffmpeg when it is there.
 *   java -Djava.awt.headless=true -Dccmue.art=art -cp build/mod:<VASSAL lib>/* ccmue.ui.GameFilm <log.vlog|.vsav> <out dir>
 *   (-Dw=1920 -Dh=1080; -Dfrom=<action> -Dto=<action> for part of a game; -Dfast=1 halves the holds)
 * Possibly core (cc-ue-core docs/seeding.md): the frame list, holds, subtitles and ffmpeg step know no CCA rules; only
 * {@link #frame} (the screen) and {@link #hold} (what a step is) are the game's.
 */
public final class GameFilm {
  final int w, h; final double speed;
  final Standalone s; final GamePanel p;
  /** The film's scale (1 at 1080 lines) and its parts: the sides' bars, the strip below the battlefield, the cards in it. */
  final double u; final int bar, caption, cards;
  /** The strip drawn dark, with no lines (under the titles and the result). */
  boolean dark;

  GameFilm(Game g, int w, int h, double speed) {
    this.w = w; this.h = h; this.speed = speed;
    u = h / 1080.0; bar = (int) Math.round(BAR * u); caption = (int) Math.round(CAPTION * u); cards = (int) Math.round(CARDS * u);
    s = new Standalone(g); p = s.panel = new GamePanel(new Watcher(g)); p.board.film = !SCREEN;
    p.setSize(w, h); Standalone.layout(p);
  }

  /** The film's host: it only watches. It never acts (a real player's screen may start a game or move on by itself),
   *  holds no seat, and keeps the battlefield the right way up (the bottom side at the bottom). */
  static final class Watcher implements Controller {
    final Game g; Watcher(Game g) { this.g = g; }
    @Override public Game game() { return g; }
    @Override public boolean canAct(ccue.engine.Side s) { return false; }
    @Override public ccue.engine.Side viewSide() { return ccue.engine.Side.BOTTOM; }
    @Override public void act(Action a) { }
    @Override public void requestUndo() { }
    @Override public void requestOverride(Action a) { }
    @Override public boolean tourWanted() { return false; }
    @Override public boolean isHotSeat() { return false; }
    @Override public boolean isObserver() { return true; }
  }

  /** -Dscreen=1: the whole game screen as a player sees it, instead of the film layout. */
  static final boolean SCREEN = "1".equals(System.getProperty("screen"));
  static final int BAR = 56, CAPTION = 250, CARDS = 300;

  /** The frame: the two sides' bars along the top, the battlefield across the full width, and below it this step's
   *  lines of the battle log with the cards in play beside them (no buttons, hands or prompts: a film, not a screen). */
  BufferedImage frame(List<String> caption) { return frame(caption, true); }
  /** As above; {@code refresh}: the game has moved on (its animations start), else the same position drawn again at
   *  the film clock's now. */
  BufferedImage frame(List<String> caption, boolean refresh) {
    final int BAR = bar, CAPTION = this.caption, CARDS = cards;
    if (refresh) p.refresh(); p.setSize(w, h); Standalone.layout(p); p.doLayout(); p.validate();
    BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D gr = im.createGraphics();
    if (SCREEN) { p.printAll(gr); gr.dispose(); return im; }
    gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    gr.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    gr.setColor(GamePanel.DARK); gr.fillRect(0, 0, w, h);
    paint(gr, p.leftBar, 0, 0, w / 2, BAR);
    paint(gr, p.rightBar, w / 2, 0, w - w / 2, BAR);
    paint(gr, p.board, 0, BAR, w, h - BAR - CAPTION);
    paintHeadline(gr, BAR);
    int cy = h - CAPTION;
    if (dark) { gr.setColor(GamePanel.DARK); gr.fillRect(0, cy, w, CAPTION); gr.dispose(); return im; }
    gr.setColor(GamePanel.PARCH); gr.fillRect(0, cy, w - CARDS, CAPTION);
    paint(gr, p.table, w - CARDS, cy, CARDS, CAPTION);
    gr.setColor(new Color(0x2b2a33)); int size = (int) Math.round(30 * u);
    List<String> lines = new ArrayList<>();
    while (true) {   // the step's lines, wrapped, in the largest type that fits
      Font font = new Font(Font.SERIF, Font.PLAIN, size); FontMetrics fm = gr.getFontMetrics(font);
      lines.clear();
      for (String c : caption) lines.addAll(wrap(c, fm, w - CARDS - 60));
      if (lines.size() * fm.getHeight() <= CAPTION - 30 * u || size <= 16 * u) { gr.setFont(font); break; }
      size -= 2;
    }
    FontMetrics fm = gr.getFontMetrics(); int max = (CAPTION - 30) / fm.getHeight();
    if (lines.size() > max) lines = lines.subList(lines.size() - max, lines.size());   // the latest lines when a step says a lot
    int y = cy + 15 + fm.getAscent();
    for (String l : lines) { gr.drawString(l, 30, y); y += fm.getHeight(); }
    gr.dispose();
    return im;
  }

  // ---------------------------------------------------------------- headlines over the battlefield
  /** The action's headlines (StoryReader.headlines, as CCN's and CCA's films; Mark, 24 Nov 2026: "Main headlines of the
   *  action should appear over the board"): one or two lines across the top of the battlefield, the main one large, the
   *  score under it, shown once the step's dice and moves have played out and faded after {@link #HEAD_MS}. */
  static final long HEAD_MS = 3200, HEAD_FADE_MS = 450;
  static final Color GOLD = new Color(0xd9b45a);
  List<String> head = Collections.emptyList(); long headFrom = -1, headMs = HEAD_MS;
  void showHeadline(List<String> lines, long ms) { head = lines == null ? Collections.emptyList() : lines; headFrom = ccue.show.Clock.now(); headMs = ms; }
  boolean headlineShowing() { return !head.isEmpty() && headFrom >= 0 && ccue.show.Clock.now() - headFrom < headMs; }
  void paintHeadline(Graphics2D gr, int top) {
    if (!headlineShowing()) return;
    long t = ccue.show.Clock.now() - headFrom;
    double a = Math.min(1, Math.min(t / (double) HEAD_FADE_MS, (headMs - t) / (double) HEAD_FADE_MS)); if (a <= 0) return;
    Font mf = new Font(Font.SERIF, Font.BOLD, (int) Math.round(46 * u)), sf = new Font(Font.SERIF, Font.BOLD, (int) Math.round(30 * u));
    FontMetrics mm = gr.getFontMetrics(mf), sm = gr.getFontMetrics(sf);
    int padX = (int) Math.round(28 * u), maxW = w - 2 * padX - (int) Math.round(120 * u);
    List<String[]> rows = new ArrayList<>();   // {text, "m"|"s"}: wrapped, never cut
    for (int i = 0; i < head.size(); i++) for (String l : wrap(head.get(i), i == 0 ? mm : sm, maxW)) rows.add(new String[] { l, i == 0 ? "m" : "s" });
    int tw = 0, th = 0; for (String[] r : rows) { FontMetrics fm = r[1].equals("m") ? mm : sm; tw = Math.max(tw, fm.stringWidth(r[0])); th += fm.getHeight(); }
    int padY = (int) Math.round(12 * u), boxW = tw + 2 * padX, boxH = th + 2 * padY;
    int x = (w - boxW) / 2, y = top + (int) Math.round(16 * u);
    Graphics2D g2 = (Graphics2D) gr.create();
    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) a));
    int arc = (int) Math.round(16 * u);
    g2.setColor(new Color(18, 16, 22, 215)); g2.fillRoundRect(x, y, boxW, boxH, arc, arc);
    g2.setColor(GOLD); g2.setStroke(new BasicStroke((float) (2.2 * u))); g2.drawRoundRect(x, y, boxW, boxH, arc, arc);
    int ly = y + padY;
    for (String[] r : rows) {
      boolean m = r[1].equals("m"); FontMetrics fm = m ? mm : sm; g2.setFont(m ? mf : sf);
      g2.setColor(m ? new Color(0xf3e7c4) : GOLD); g2.drawString(r[0], x + (boxW - fm.stringWidth(r[0])) / 2, ly + fm.getAscent()); ly += fm.getHeight();
    }
    g2.dispose();
  }
  static void paint(Graphics2D g, JComponent c, int x, int y, int cw, int ch) {
    c.setSize(cw, ch); c.doLayout(); Standalone.layout(c);
    Graphics2D sub = (Graphics2D) g.create(x, y, cw, ch); c.printAll(sub); sub.dispose();
  }
  static List<String> wrap(String text, FontMetrics fm, int width) {
    List<String> out = new ArrayList<>(); StringBuilder line = new StringBuilder();
    for (String word : text.split(" ")) {
      if (line.length() > 0 && fm.stringWidth(line + " " + word) > width) { out.add(line.toString()); line.setLength(0); }
      if (line.length() > 0) line.append(' ');
      line.append(word);
    }
    if (line.length() > 0) out.add(line.toString());
    return out;
  }

  /** Seconds a step stays on screen: long enough to read its dice, short for a plain move. */
  double hold(Action a, int newRolls, int newLines) {
    double t;
    if (newRolls > 0) t = 2.2 + 0.9 * (newRolls - 1);
    else if (a.type == Action.Type.MOVE || a.type == Action.Type.ORDER) t = 0.7;
    else t = 1.1;
    return Math.max(t, Math.min(4.0, 0.6 * newLines)) * speed;
  }

  static String srtTime(double t) {
    long ms = Math.round(t * 1000);
    return String.format("%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000);
  }

  private static Boolean have;
  /** ffmpeg is installed (checked once per session). */
  public static synchronized boolean available() { if (have == null) have = ffmpeg() != null; return have; }
  /** ffmpeg on this computer, or null: the PATH, then the usual install places (Homebrew, /usr/local, Windows). */
  static String ffmpeg() {
    String exe = System.getProperty("os.name", "").toLowerCase().contains("win") ? "ffmpeg.exe" : "ffmpeg";
    List<String> dirs = new ArrayList<>(Arrays.asList(System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)));
    dirs.addAll(Arrays.asList("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin", "C:\\ffmpeg\\bin", "C:\\Program Files\\ffmpeg\\bin"));
    String own = System.getProperty("ccmue.ffmpeg"); if (own != null && new File(own).canExecute()) return own;
    for (String d : dirs) { File f = new File(d, exe); if (!d.isEmpty() && f.canExecute()) return f.getPath(); }
    return null;
  }

  /** Art and scenarios read from the module file (when filming for a module's own Record video). */
  static void useModule(File vmod) throws IOException {
    java.util.zip.ZipFile z = new java.util.zip.ZipFile(vmod);
    Art.setLoader(n -> { try { java.util.zip.ZipEntry e = z.getEntry("images/" + n); if (e == null) e = z.getEntry("sounds/" + n); return e == null ? null : z.getInputStream(e); } catch (IOException ex) { return null; } });
    Scenarios.setLoader(n -> { try { java.util.zip.ZipEntry e = z.getEntry(n); return e == null ? null : z.getInputStream(e); } catch (IOException ex) { return null; } });
  }

  /** "a-b,c-d": the recorded stretches of the game, by action number (from inclusive, to exclusive); none: all of it. */
  static List<int[]> segments(String spec, int size) {
    List<int[]> l = new ArrayList<>();
    if (spec == null || spec.trim().isEmpty()) { l.add(new int[] { 0, size }); return l; }
    for (String part : spec.split(",")) {
      String[] ab = part.trim().split("-");
      int from = Math.max(0, Math.min(size, Integer.parseInt(ab[0]))), to = ab.length > 1 && !ab[1].isEmpty() ? Math.min(size, Integer.parseInt(ab[1])) : size;
      if (to > from) l.add(new int[] { from, to });
    }
    return l;
  }

  // ---------------------------------------------------------------- the film (core FilmRun)

  static final String GAME = "Commands & Colors: Medieval", GAME_PROSE = "Commands & Colors Medieval", GAME_DESIGNER = "Richard Borg", PUBLISHER = "GMT Games";
  /** The film clock's start (any fixed time: the film's own clock, core ccue.show.Clock). */
  static final long FILM_T0 = 1_000_000_000_000L;
  static final ccue.film.FilmStyle STYLE = ccue.film.FilmStyle.ccn().withProperties();
  /** The film's watermark (core "A film carries its module and version"). */
  static String watermark() { String v = System.getProperty("version", ""); return "ccm-ue for Vassal" + (v.isEmpty() ? "" : " " + v); }
  static void watermark(BufferedImage im, double alpha) {
    Graphics2D g = im.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    int fs = (int) Math.round(im.getHeight() / 77.0); g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fs));
    FontMetrics fm = g.getFontMetrics(); String t = watermark();
    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, alpha))));
    g.setColor(new Color(120, 116, 108));
    g.drawString(t, im.getWidth() - fm.stringWidth(t) - (int) Math.round(12 * im.getHeight() / 1080.0), im.getHeight() - Math.max(3, fm.getDescent() + 4));
    g.dispose();
  }

  /** Who held each side, from -Dplayers ("TOP=Jim|BOTTOM=Mark"). */
  static final Map<ccue.engine.Side, String> PLAYERS = new EnumMap<>(ccue.engine.Side.class);
  static void readPlayers(String spec) {
    if (spec == null) return;
    for (String kv : spec.split("\\|")) { int i = kv.indexOf('='); if (i <= 0) continue;
      try { String n = kv.substring(i + 1).trim(); if (!n.isEmpty()) PLAYERS.put(ccue.engine.Side.valueOf(kv.substring(0, i).trim()), n); } catch (IllegalArgumentException e) { } }
  }
  static String designer(Scenario sc) { return sc.designer.isEmpty() ? GAME_DESIGNER : sc.designer; }
  /** The scenario's collection line: a GMT box by its title, else where a Community battle comes from (Mark, 2 Dec
   *  2026: "\"community\" need to be explicit commandsandcolors.net"). */
  static String collectionLine(Scenario sc) {
    if (sc.official) { java.util.Set<Integer> b = sc.boxesNeeded(); int top = 0; for (int x : b) top = Math.max(top, x); return GmtBoxes.title(top); }
    String c = sc.collection == null ? "" : sc.collection.trim();
    if (c.isEmpty() || c.equalsIgnoreCase("Community") || c.equalsIgnoreCase("Other")) return "commandsandcolors.net";
    if (!sc.designer.isEmpty() && c.endsWith(sc.designer)) c = c.substring(0, c.length() - sc.designer.length()).replaceAll("[,\\s\u2013-]+$", "");
    return c;
  }
  static final String LATE = ccue.film.FilmCards.LATE;
  /** The title card (core "Battle film title card"). */
  static List<String[]> openingLines(Game g) {
    Scenario sc = g.scenario; List<String[]> l = new ArrayList<>();
    l.add(new String[] { "T", sc.name.isEmpty() ? sc.code : sc.name });
    if (!sc.date.isEmpty()) l.add(new String[] { "D", sc.date });
    l.add(new String[] { "B", I18n.t("ui.film.armies", I18n.side(g, ccue.engine.Side.TOP), I18n.side(g, ccue.engine.Side.BOTTOM)) });
    if (g.bannersNeeded() > 0) l.add(new String[] { "V", I18n.t("ui.film.target", g.bannersNeeded()) });
    l.add(new String[] { "B", I18n.t("ui.film.scenarioBy", GAME_PROSE, designer(sc)) });
    String coll = collectionLine(sc); if (!coll.isEmpty()) l.add(new String[] { "S", coll });
    long played = Long.getLong("played", 0L);
    if (played > 0) l.add(new String[] { "B", I18n.t("ui.film.played", new java.text.SimpleDateFormat("d MMMM yyyy", Locale.UK).format(new Date(played))), LATE });
    if (PLAYERS.containsKey(ccue.engine.Side.TOP) && PLAYERS.containsKey(ccue.engine.Side.BOTTOM)) l.add(new String[] { "B", I18n.t("ui.film.playersVs", PLAYERS.get(ccue.engine.Side.TOP), PLAYERS.get(ccue.engine.Side.BOTTOM)), LATE });
    return l;
  }
  /** The result, the battle in figures and the special rules as they played out (core film standards). */
  static List<String[]> resultLines(Game g) {
    Scenario sc = g.scenario; List<String[]> l = new ArrayList<>();
    l.add(new String[] { "T", sc.name.isEmpty() ? sc.code : sc.name });
    if (!sc.date.isEmpty()) l.add(new String[] { "D", sc.date });
    ccue.engine.Side top = ccue.engine.Side.TOP, bot = ccue.engine.Side.BOTTOM;
    String result;
    if (g.phase() == Game.Phase.OVER && g.winner() != null && !g.isDraw()) { ccue.engine.Side w = g.winner(); result = I18n.t("ui.film.won", I18n.side(g, w), g.banners(w), g.banners(w.other())); }
    else if (g.phase() == Game.Phase.OVER) result = I18n.t("ui.film.draw", g.banners(top), g.banners(bot));
    else result = I18n.t("ui.film.unfinished", I18n.side(g, top), g.banners(top), I18n.side(g, bot), g.banners(bot));
    l.add(new String[] { "R", result });
    l.add(new String[] { "G", "" });
    l.addAll(FilmEnd.figures(g));
    List<String[]> rules = FilmEnd.rules(g);
    if (!rules.isEmpty()) { l.add(new String[] { "G", "" }); l.addAll(rules); }
    return l;
  }
  /** The credits: the players, the game, the software. */
  static List<String[]> creditLines(Game g) {
    Scenario sc = g.scenario; List<String[]> l = new ArrayList<>();
    if (!PLAYERS.isEmpty()) {
      l.add(new String[] { "H", I18n.t("ui.film.players") });
      for (ccue.engine.Side s : new ccue.engine.Side[] { ccue.engine.Side.TOP, ccue.engine.Side.BOTTOM }) if (PLAYERS.containsKey(s)) l.add(new String[] { "B", I18n.side(g, s) + ": " + PLAYERS.get(s) });
      l.add(new String[] { "G", "" });
    }
    l.add(new String[] { "H", I18n.t("ui.film.creditsGame") });
    l.add(new String[] { "B", I18n.t("ui.film.gameBy", GAME, GAME_DESIGNER, PUBLISHER) });
    l.add(new String[] { "B", I18n.t("ui.film.scenarioCredit", sc.name.isEmpty() ? sc.code : sc.name, designer(sc)) });
    l.add(new String[] { "G", "" });
    l.add(new String[] { "H", I18n.t("ui.film.creditsSoftware") });
    l.add(new String[] { "B", I18n.t("ui.film.softwareCcm") });
    l.add(new String[] { "S", I18n.t("ui.film.softwareTools") });
    return l;
  }

  /**
   * java ... ccmue.ui.GameFilm <log or save> <video file, without extension>
   *   -Dccmue.vmod=<module> (art and scenarios from it) or -Dccmue.art=<folder>; -Dw -Dh (default 1920 x 1080);
   *   -Dplayers=TOP=a|BOTTOM=b; -Dplayed=<ms>; -Dversion; -Dscreen=1. Prints PROGRESS, TURN and STAGE lines as it goes
   *   (core FilmProgress reads them) and "VIDEO <file> <seconds> s" at the end.
   * The running order is core's ccue.film.FilmRun (the same for every module: Mark, 2 Dec 2026): the title card, the
   * battle step by step, each step's moves, dice and lost blocks played out at their true speed on the film clock, the
   * result with the battle in figures and the special rules as they played out, then the credits; the battle log as a
   * subtitle track and the module's sounds on the sound track. Needs ffmpeg.
   */
  public static void main(String[] a) {
    try { run(a); }
    catch (Throwable t) { System.out.println("ERROR " + t); t.printStackTrace(System.out); System.exit(1); }   // never left hanging (Swing threads)
  }
  static void run(String[] a) throws Exception {
    if (System.getProperty("ccmue.vmod") != null) useModule(new File(System.getProperty("ccmue.vmod")));
    else Standalone.setArt(System.getProperty("ccmue.art", "art"));
    readPlayers(System.getProperty("players"));
    if (System.getProperty("played") == null) System.setProperty("played", String.valueOf(new File(a[0]).lastModified()));   // when it was played: the file's last save
    GameLog log = GameLog.read(Paths.get(a[0]), "CCMUES", "CCMUEA");
    if (log == null) { System.out.println("ERROR no CCM UE game in " + a[0]); System.exit(2); }
    String text = Scenarios.text(log.scenarioRef);
    if (text == null) { System.out.println("ERROR unknown scenario " + log.scenarioRef); System.exit(2); }
    String ff = ffmpeg();
    if (ff == null) { System.out.println("ERROR ffmpeg is not installed"); System.exit(1); }
    int w = Integer.getInteger("w", 1920) & ~1, h = Integer.getInteger("h", 1080) & ~1;
    Scenario sc = Scenario.parse(text);
    List<String> hist = new ArrayList<>(log.history);
    List<Object[]> heard = new ArrayList<>(); Sounds.heardInFilm = heard;
    ccue.show.Clock.startFilm(FILM_T0); ccue.ui.CloseUpCamera.clock = ccue.show.Clock::now;
    Game g = new Game(sc, new Random(0));
    final GameFilm[] f = new GameFilm[1];
    SwingUtilities.invokeAndWait(() -> f[0] = new GameFilm(g, w, h, 1));
    StoryReader story = new StoryReader(sc, hist);   // read once, before filming: headlines, highlights, interludes
    ccue.film.FilmRun run = new ccue.film.FilmRun(new Host(f[0], sc, hist, story, heard), STYLE, ff);
    double length;
    try { length = run.run(new File(a[1])); }
    catch (ccue.film.FilmRun.Failed e) { System.out.println("ERROR " + e.getMessage()); System.exit(1); return; }
    Sounds.heardInFilm = null;
    System.out.println("SOUNDS " + heard.size());
    System.out.println("VIDEO " + new File(a[1] + ".mp4").getAbsolutePath() + " " + Math.round(length) + " s");
    System.exit(0);
  }

  // ---------------------------------------------------------------- music (tools/make_film_music.py: medieval tunes, all
  // out of copyright, played on the CC0 VSCO-2 CE samples; core film standard: period tunes, real instruments, never chiptune)
  /** The opening's pieces: L'homme armé (15th century) for the later Middle Ages, Dies irae (13th-century chant) for the
   *  earlier; Ce fut en mai (Moniot d'Arras, 13th century) under the tour and the turns told in brief. */
  public static final String[] MUSIC = { "lhomme_arme", "dies_irae", "ce_fut_en_mai" };
  /** -Dmusic=none (or 0, off): no music. */
  static boolean musicOn() { String m = System.getProperty("music", "auto").trim().toLowerCase(Locale.ROOT); return !(m.equals("none") || m.equals("0") || m.equals("off")); }
  /** The opening's piece: -Dmusic=&lt;a piece&gt;, else by the battle's year: L'homme armé from 1300, Dies irae before. */
  static String intro(Scenario sc) {
    String m = System.getProperty("music", "auto").trim().toLowerCase(Locale.ROOT);
    if (Arrays.asList(MUSIC).contains(m)) return m;
    java.util.regex.Matcher y = java.util.regex.Pattern.compile("(\\d{3,4})").matcher(sc.date == null ? "" : sc.date);
    int year = 0; while (y.find()) year = Integer.parseInt(y.group(1));
    return year >= 1300 ? "lhomme_arme" : "dies_irae";
  }

  /** The strip's lines of a step: the log lines it added, as the player reads them (no blank or setup lines). */
  static List<String> captionLines(Game g, int lines0) {
    List<String> out = new ArrayList<>();
    for (int k = lines0; k < g.logMsgs().size(); k++) {
      ccue.engine.Msg m = g.logMsgs().get(k);
      if ("log.specialRule".equals(m.key) || "log.scenario".equals(m.key) || "log.scenarioName".equals(m.key)) continue;
      String line; try { line = I18n.text().render(g, m).replaceAll("\\s+", " ").trim(); } catch (RuntimeException e) { continue; }
      if (!line.isEmpty()) out.add(line);
    }
    return out;
  }
  /** Whether the step at {@code i} repeats one of the three before it (an action the table sent twice). */
  static boolean repeatsRecent(List<String> hist, int i) {
    for (int k = i - 1; k >= Math.max(0, i - 3); k--) if (hist.get(k).equals(hist.get(i))) return true;
    return false;
  }

  /** What this game gives core's film run: its board as filmed, the film clock, what a step is, its lines and sounds. */
  static final class Host implements ccue.film.FilmRun.Host {
    final GameFilm f; final Game g; final Scenario sc; final List<String> hist; final StoryReader story; final List<Object[]> heard;
    final Map<Integer, Integer> turnAt = new HashMap<>(); int turns;
    Map<Integer, Board.Hex> was = new HashMap<>();
    Host(GameFilm f, Scenario sc, List<String> hist, StoryReader story, List<Object[]> heard) {
      this.f = f; this.g = f.s.game; this.sc = sc; this.hist = hist; this.story = story; this.heard = heard;
      try {   // each step's turn, for the progress window's "Turn 12 of 14" (core FilmRun.Host.turn)
        Game r = new Game(sc, new Random(0));
        for (int i = 0; i < hist.size(); i++) { try { r.applyRecorded(Action.decode(hist.get(i))); } catch (RuntimeException e) { } turnAt.put(i, r.turn()); turns = Math.max(turns, r.turn()); }
      } catch (RuntimeException e) { turnAt.clear(); turns = 0; }
    }
    final class CStep extends ccue.film.FilmRun.Step {
      Action act; int newRolls, step0; List<String> hl;
      CStep(int next, List<String> caption) { super(next, caption); }
    }
    @Override public int width() { return f.w; }
    @Override public int height() { return f.h; }
    @Override public double u() { return f.u; }
    @Override public int boardTop() { return f.bar; }
    @Override public int stripY() { return f.h - f.caption; }
    @Override public long t0() { return FILM_T0; }
    @Override public long now() { return ccue.show.Clock.now(); }
    @Override public void advance(long ms) { ccue.show.Clock.advance(ms); }
    @Override public boolean tick() { return f.p.board.filmTick(); }
    @Override public boolean pending() { return ccue.show.Clock.pending(); }
    @Override public boolean drawingOn() { return f.p.board.busy() || f.p.board.diceMoving || f.headlineShowing() || f.p.board.filmMarks(); }
    @Override public void held() { }
    @Override public boolean reading() { return false; }
    @Override public BufferedImage frame(List<String> caption, boolean first) { return f.frame(caption, first); }
    @Override public BufferedImage openingFrame() { f.dark = true; BufferedImage im = f.frame(Collections.emptyList(), true); f.dark = false; f.p.board.filmTick(); return im; }
    @Override public BufferedImage endFrame() { f.dark = true; return f.frame(Collections.emptyList(), false); }
    @Override public void battleBegins() { }
    /** The battlefield tour after the titles (CCN's and CCA's FilmTour): each army's forces lit, then each special rule;
     *  the title goes straight into its first stop. */
    @Override public ccue.film.FilmRun.Tour tour() throws Exception {
      List<FilmTour.Stop> stops = FilmTour.wanted() ? FilmTour.stops(f) : Collections.<FilmTour.Stop>emptyList();
      if (stops.isEmpty()) return null;
      BufferedImage[][] pics = FilmTour.prepare(f, stops);
      return new ccue.film.FilmRun.Tour() {
        @Override public double seconds() { return FilmTour.seconds(stops); }
        @Override public BufferedImage first() { return pics[1][0]; }
        @Override public void play(ccue.film.Frames out) throws Exception { FilmTour.play(f, stops, pics, out); }
      };
    }
    @Override public int size() { return hist.size(); }
    @Override public int turn(int at) { Integer t = story.turnAt.get(at); return t == null ? 0 : t; }
    @Override public int turns() { int n = 0; for (int t : story.turnAt.values()) n = Math.max(n, t); return n; }
    /** The scenario set out: the steps before the first card played, applied unseen. */
    @Override public int opening() {
      int applied = 0;
      while (applied < hist.size() && Action.decode(hist.get(applied)).type != Action.Type.PLAY_CARD) {
        try { g.applyRecorded(Action.decode(hist.get(applied))); } catch (RuntimeException e) { if (!repeatsRecent(hist, applied)) throw e; }
        applied++;
      }
      return applied;
    }
    /** The whole game, or its highlights (-Dmode=highlights; -Dlevel=overview for the shorter one): whole turns, each
     *  from its card, the rest told in brief between them. */
    @Override public List<int[]> stretches() {
      return "highlights".equals(System.getProperty("mode")) ? story.stretches("overview".equals(System.getProperty("level"))) : Collections.singletonList(new int[] { 0, hist.size() });
    }
    @Override public ccue.film.FilmRun.Interlude skip(int at, int to) {
      was = new HashMap<>(); for (Piece pc : g.pieces()) if (!pc.gone && pc.hex != null) was.put(pc.id, pc.hex);
      for (int i = at; i < to; i++) try { g.applyRecorded(Action.decode(hist.get(i))); } catch (RuntimeException e) { if (!repeatsRecent(hist, i)) throw e; }
      List<List<String>> told = story.interlude(at, to, g);
      return new ccue.film.FilmRun.Interlude(told.get(0), told.get(1));
    }
    /** The segue (CCN's and CCA's): the board jumps to the position after the stretch left out, an arrow in its army's
     *  colour from where each unit stood (one thick arrow for two or more of an army's units from the same part of the
     *  line), a red cross where each unit fell, and the headline says which turns were left out and the score now. */
    @Override public void beginInterlude(ccue.film.FilmRun.Interlude told, long ms) {
      BoardCanvas b = f.p.board;
      b.filmJump();
      f.frame(told.tale, true);   // the new position, with no slide
      long t0 = ccue.show.Clock.now() + 400, end = ccue.show.Clock.now() + ms - 500; int k = 0;
      Map<String, List<Piece>> bySection = new LinkedHashMap<>();
      for (Piece pc : g.pieces()) {
        Board.Hex h0 = was.get(pc.id); if (h0 == null || pc.gone || pc.hex == null || h0.equals(pc.hex)) continue;
        EnumSet<Board.Section> sec = g.board.screenSections(h0);
        bySection.computeIfAbsent(pc.side + "/" + (sec.isEmpty() ? "" : sec.iterator().next()), x -> new ArrayList<>()).add(pc);
      }
      long step = bySection.isEmpty() ? 0 : Math.min(400, 1600 / bySection.size());
      for (List<Piece> grp : bySection.values()) {
        double fx = 0, fy = 0, tx = 0, ty = 0;
        for (Piece pc : grp) { java.awt.geom.Point2D a = b.centre(was.get(pc.id)), z = b.centre(pc.hex); fx += a.getX(); fy += a.getY(); tx += z.getX(); ty += z.getY(); }
        int n = grp.size(); Color col = b.sideColor(grp.get(0).side);
        b.filmArrows.add(new Object[] { new java.awt.geom.Point2D.Double(fx / n, fy / n), new java.awt.geom.Point2D.Double(tx / n, ty / n), t0 + step * k++, end, col, n == 1 ? 1.0 : Math.min(3.0, 1.6 + 0.2 * n) });
      }
      long cross = t0 + step * k + 300;
      for (Piece pc : g.pieces()) { Board.Hex h0 = was.get(pc.id); if (h0 != null && (pc.gone || pc.hex == null)) b.filmCrosses.add(new Object[] { b.centre(h0), cross, end }); }
      f.showHeadline(told.head, ms);
    }
    @Override public void endInterlude() { f.p.board.filmArrows.clear(); f.p.board.filmCrosses.clear(); }
    @Override public ccue.film.FilmRun.Step play(int at) {
      int applied = at, lines0 = g.logMsgs().size(), rolls0 = g.rolls.size();
      Action act = Action.decode(hist.get(applied++));
      try { g.applyRecorded(act); }
      catch (RuntimeException e) { if (repeatsRecent(hist, at)) return null; throw e; }   // an action sent twice is dropped, as the table dropped it
      // the units ordered one after another: one step, one hold
      while ((act.type == Action.Type.ORDER || act.type == Action.Type.UNORDER) && applied < hist.size()) {
        Action nx = Action.decode(hist.get(applied)); if (nx.type != Action.Type.ORDER && nx.type != Action.Type.UNORDER) break;
        try { g.applyRecorded(nx); } catch (RuntimeException e) { if (!repeatsRecent(hist, applied)) throw e; }
        applied++;
      }
      // a correction made with the rules off (OVERRIDE) is the end result of the step before it, never a step of its own
      // (core "Classic-log films": end results, not corrections)
      while (applied < hist.size() && Action.decode(hist.get(applied)).type == Action.Type.OVERRIDE) {
        try { g.applyRecorded(Action.decode(hist.get(applied))); } catch (RuntimeException e) { if (!repeatsRecent(hist, applied)) throw e; }
        applied++;
      }
      CStep s = new CStep(applied, captionLines(g, lines0)); s.act = act; s.newRolls = g.rolls.size() - rolls0; s.step0 = at;
      return s;
    }
    @Override public void begin(ccue.film.FilmRun.Step st) { }
    /** The step's headline, once its dice and moves have played out (never "falls" before the roll that decides it). */
    @Override public void settle(ccue.film.FilmRun.Step st) {
      CStep s = (CStep) st;
      List<String> hl = null; for (int k = s.step0; k < s.next; k++) if (story.headlines.containsKey(k)) hl = story.headlines.get(k);
      s.hl = hl; if (hl != null) f.showHeadline(hl, HEAD_MS);
    }
    @Override public double hold(ccue.film.FilmRun.Step st, double played) {
      CStep s = (CStep) st;
      return Math.max(0.4, f.hold(s.act, s.newRolls, s.caption.size()) - (s.newRolls > 0 ? Math.min(1.5, played) : 0)) + (s.hl != null ? 1.2 : 0);   // the dice's flight already watched; a headline read
    }
    @Override public List<String[]> openingLines() { return GameFilm.openingLines(g); }
    @Override public List<String[]> resultLines() { return GameFilm.resultLines(g); }
    @Override public List<String[]> creditLines() { return GameFilm.creditLines(g); }
    /** The battle's tune for the opening, the other one for the tour and the turns told in brief, the last cadence at the end. */
    @Override public String music(String kind, String not) {
      if (!musicOn()) return null;
      switch (kind) {
        case "intro": return "film_intro_" + intro(sc) + ".wav";
        case "interlude": { String m = "film_intro_ce_fut_en_mai.wav"; return m.equals(not) ? "film_intro_" + intro(sc) + ".wav" : m; }
        case "end": return "0".equals(System.getProperty("endsound")) ? null : "film_end.wav";
        default: return null;
      }
    }
    @Override public float musicDb() { return -14f; }
    @Override public List<Object[]> heard() { return heard; }
    @Override public float[] decode(String name, int rate) { byte[] b = Sounds.data(name); return b == null ? null : ccue.film.SoundMix.decode(b, rate); }
    @Override public void mark(BufferedImage im, double alpha, double scale) { watermark(im, alpha); }
    @Override public String title() { return sc.name.isEmpty() ? sc.code : sc.name + (sc.date.isEmpty() ? "" : " - " + sc.date); }
  }
}
