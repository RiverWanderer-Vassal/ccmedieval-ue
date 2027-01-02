// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;
import ccue.ui.LosThread;
import ccue.engine.Side;

import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.engine.Board.*;
import ccmue.engine.Decision.Kind;
import ccmue.engine.Types.*;
import ccmue.ui.ViewOptions.Opt;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** The battlefield: the GMT board, terrain tiles, the blocks, highlights, arrows, dice and combat animation. */
public final class BoardCanvas extends JComponent {
  static final double R = 75, SQ3 = Math.sqrt(3);
  /** The CCMedieval 2.2.0 module's board (1800 × 1450, 13 × 11): hex centres x = 96 + 133.5 (c−1) on odd rows,
   *  162.75 + 133.5 (c−1) on even rows, y = 145 + 115.5 (r−1). In doubled x: x0 + x·xstep. */
  static final String BOARD_ART = "ccn_map_hq.jpg";
  static final double ART_W = 1800, ART_H = 1450, X0 = 29.25, XSTEP = 66.75, Y1 = 145, YSTEP = 115.5, S = R / (YSTEP / 1.5);
  /** Side-colour bands above and below the board art, with the army names. */
  static final double BAND = 28;
  /** Board units per art pixel for the blocks: foot 90 px, cavalry 100, elephants and chariots 110, leaders 57. */
  static final double BLOCK = 0.70;
  static final Color FRAME = new Color(0x2b2a33);

  /** A side's block colour (the scenario's colour=), toned for bands and text. */
  public static Color colour(String name) {
    if (name == null) return new Color(0x6f6f6f);
    switch (name) {
      case "gray": return new Color(0x77777a); case "brown": return new Color(0x7a4f33); case "blue": return new Color(0x3d64c4);
      case "tan": return new Color(0xa0804f); case "purple": return new Color(0x6a3f8f); case "green": return new Color(0x3f7a38);
      case "red": return new Color(0xa3282a); case "orange": return new Color(0xc0661a); default: return new Color(0x6f6f6f);
    }
  }
  /** The Victory Banner block of a side's army (its art prefix). */
  public static BufferedImage bannerImage(Game gm, Side s) {
    if (gm == null) return Art.get("byz_victory_banner.png");
    String sh = gm.scenario.sheet.get(s), col = gm.scenario.colour.get(s);
    String f;
    // Wars of the Roses: the red rose of Lancaster and the white rose of York (both sides use the Crusader sheet)
    if ("red".equals(col)) sh = "LANCASTER"; else if ("white".equals(col)) sh = "YORK";
    switch (sh == null ? "" : sh) {
      case "LANCASTER": f = "lan_marker.png"; break;
      case "YORK": f = "york_marker.png"; break;
      case "CRUSADER": f = "crus_banner.png"; break;
      case "TURK": case "FATIMID": case "AYYUBID": f = "mide_banner.png"; break;
      case "VIKING": f = "Viking banner.png"; break;
      case "SAXON": f = "Saxon banner.png"; break;
      default: f = "tan".equals(col) || (col == null && s == Side.TOP) ? "hun_victory_banner.png" : "byz_victory_banner.png";
    }
    BufferedImage im = Art.get(f);
    return im != null ? im : Art.get("byz_victory_banner.png");
  }

  final GamePanel panel;
  final Controller c;
  boolean flipped;
  public void setFlipped(boolean f) { flipped = f; repaint(); }
  Integer selected;            // piece selected to move or battle
  Hex hover;
  double scale = 1, ox, oy;
  final Map<Integer, Hex> turnStart = new HashMap<>();
  int turnSeen = -1;
  String overrideMovePiece;    // piece id awaiting an override destination click
  // Manual (the rules off; core RulesOff and OffBoardPalette, ported from CCA UE #32)
  String manualMovePiece;      // piece id awaiting its Manual destination click
  Integer manualDrag; Point manualDragAt; boolean manualDragMoved;   // a piece dragged in Manual (a unit; with Shift, its Leader)
  Integer manualAttacker;      // Attack… in Manual, waiting for the target's click
  /** The Rules OFF strip as last drawn (screen), or null. */
  Rectangle rulesStrip;
  boolean onRulesStrip(Point p) { return rulesStrip != null && rulesStrip.contains(p); }
  final Set<Integer> aids = new LinkedHashSet<>();   // units with a pinned aid
  Point lastMouse = new Point();
  final List<CombatAnim> anims = new ArrayList<>();
  final javax.swing.Timer animTimer = new javax.swing.Timer(33, e -> { anims.removeIf(CombatAnim::done); if (anims.isEmpty()) ((javax.swing.Timer) e.getSource()).stop(); repaint(); });
  private int rollsSeen = -1; private Game rollsGame;

  // ---------------------------------------------------------------- move animation (hex by hex)

  final Map<Integer, Hex> lastPos = new HashMap<>();
  int lastPosHistory = -1;
  /** pieceId -> {path of hex centres, start time} */
  final Map<Integer, Object[]> moving = new HashMap<>();
  static final int HEX_MS = 230;
  final javax.swing.Timer moveTimer = new javax.swing.Timer(30, e -> {
    long now = ccue.show.Clock.now();
    moving.values().removeIf(m -> now - (Long) m[1] > (long) HEX_MS * (((List<?>) m[0]).size() - 1));
    if (moving.isEmpty()) ((javax.swing.Timer) e.getSource()).stop();
    repaint();
  });
  // ---------------------------------------------------------------- lost blocks lift away and fade

  final Map<Integer, Integer> lastBlocks = new HashMap<>();
  /** {image, x, y, start ms, scale} */
  final List<Object[]> losses = new ArrayList<>();
  static final int LOSS_MS = 1100;
  final javax.swing.Timer lossTimer = new javax.swing.Timer(30, e -> {
    long now = ccue.show.Clock.now();
    losses.removeIf(o -> now - (Long) o[3] > LOSS_MS + 400);
    if (losses.isEmpty()) ((javax.swing.Timer) e.getSource()).stop();
    repaint();
  });
  void noteLosses(Game gm, boolean animate) {
    for (Piece p : gm.pieces()) {
      if (p.isLeader()) continue;
      int now = p.gone ? 0 : p.blocks; Integer was = lastBlocks.get(p.id);
      Hex at = p.hex != null ? p.hex : lastPos.get(p.id);
      if (animate && was != null && now < was && at != null && ViewOptions.on(Opt.ANIMATION)) {
        BufferedImage im = Art.get(p.art + ".png");
        if (im != null) {
          Point2D c = centre(at);
          for (int k = 0; k < was - now; k++) {
            double ox = (k - (was - now - 1) / 2.0) * R * 0.35;
            losses.add(new Object[] { im, c.getX() + ox, c.getY() + R * 0.1, ccue.show.Clock.now() + k * 180L, BLOCK });
          }
          lossTimer.start();
        }
      }
      lastBlocks.put(p.id, now);
    }
  }
  void paintLosses(Graphics2D g0) {
    long now = ccue.show.Clock.now();
    for (Object[] o : losses) {
      double t = (now - (Long) o[3]) / (double) LOSS_MS; if (t < 0) continue;
      t = Math.min(1, t);
      BufferedImage im = (BufferedImage) o[0]; double sc = (Double) o[4];
      double w = im.getWidth() * sc, h = im.getHeight() * sc, x = (Double) o[1], y = (Double) o[2];
      Graphics2D g = (Graphics2D) g0.create();
      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, 1 - Math.max(0, t - 0.35) / 0.65)));
      g.translate(x, y - 40 * t); double z = 1 + 0.25 * t;
      g.drawImage(im, (int) (-w * z / 2), (int) (-h * z / 2), (int) (w * z), (int) (h * z), null);
      g.dispose();
    }
  }

  // a forced retreat is announced (core standard, 1 Dec 2026): the unit ringed, its one way drawn, its end lit, and
  // "one way open. Retreating…" under NO CHOICE for about 1.5 s; then it moves hex by hex
  static final int NOTICE_MS = 1500;
  int noticeUnit = -1; List<Hex> noticeWay = Collections.emptyList(); long noticeUntil; int logSeen = -1;
  final javax.swing.Timer noticeTimer = new javax.swing.Timer(NOTICE_MS + 50, e -> noticeDone());
  void noticeDone() { repaint(); if (panel != null) panel.refresh(); }
  { noticeTimer.setRepeats(false); }
  boolean noticeOn() { return noticeUnit >= 0 && ccue.show.Clock.now() < noticeUntil; }
  void noteForcedRetreat(Game gm, boolean small) {
    List<ccue.engine.Msg> lm = gm.logMsgs();
    int from = logSeen; logSeen = lm.size();
    if (!small || from < 0 || from >= lm.size()) return;
    Set<Integer> forced = new LinkedHashSet<>(), chosen = new HashSet<>();
    for (int i = from; i < lm.size(); i++) {
      ccue.engine.Msg m = lm.get(i);
      if (m.args.length == 0 || !(m.args[0] instanceof ccue.engine.Msg.P)) continue;
      int id = ((ccue.engine.Msg.P) m.args[0]).id;
      if ("log.retreatsOnlyWay".equals(m.key)) forced.add(id); else if ("log.retreats".equals(m.key)) chosen.add(id);
    }
    forced.removeAll(chosen);
    if (forced.isEmpty()) return;
    int id = forced.iterator().next(); Hex was = lastPos.get(id);
    if (was == null) return;
    List<Hex> way = new ArrayList<>(); way.add(was); way.addAll(gm.lastRetreatPath());
    noticeUnit = id; noticeWay = way; noticeUntil = ccue.show.Clock.now() + NOTICE_MS; noticeTimer.restart();
  }
  /** The forced retreat's notice on the board: the unit's start ringed, the way drawn, the end lit. */
  void paintForcedNotice(Graphics2D g) {
    if (!noticeOn() || noticeWay.size() < 2) return;
    g.setColor(new Color(255, 230, 90, 230)); g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 12, 7 }, 0)); g.draw(hexPath(centre(noticeWay.get(0)), R - 6));
    Hex end = noticeWay.get(noticeWay.size() - 1);
    g.setColor(new Color(255, 160, 40, 110)); g.fill(hexPath(centre(end), R - 3));
    g.setColor(new Color(200, 110, 20, 230)); g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    for (int i = 1; i < noticeWay.size(); i++) drawArrow(g, centre(noticeWay.get(i - 1)), centre(noticeWay.get(i)), new Color(200, 110, 20, 230), 6f);
  }
  /** Called on refresh: pieces that changed hex since the last refresh slide there hex by hex. */
  void animateMoves() {
    Game gm = g(); if (gm == null) return;
    int hs = gm.historySize();
    boolean small = lastPosHistory >= 0 && hs > lastPosHistory && hs - lastPosHistory <= 3;
    noteForcedRetreat(gm, small);
    noteLosses(gm, small);
    if (small && ViewOptions.on(Opt.MOVE_ANIM)) {
      for (Piece p : gm.pieces()) {
        Hex was = lastPos.get(p.id);
        if (p.gone || p.hex == null || was == null || was.equals(p.hex)) continue;
        List<Hex> rec = arrowWay(gm, p, was, true);   // the way the engine recorded (core standard "Moves along a legal route")
        List<Point2D> pts = new ArrayList<>(); for (Hex h : rec != null ? rec : hexPath(gm, was, p.hex, p)) pts.add(centre(h));
        List<Hex> route = p.id == noticeUnit && noticeOn() && noticeWay.get(noticeWay.size() - 1).equals(p.hex) ? noticeWay : null;
        if (route != null) { pts.clear(); for (Hex h : route) pts.add(centre(h)); }
        moving.put(p.id, new Object[] { pts, ccue.show.Clock.now() + (route != null ? NOTICE_MS : 0) });   // a forced retreat moves after its notice
      }
      if (!moving.isEmpty()) moveTimer.start();
    }
    lastPos.clear(); for (Piece p : gm.pieces()) if (!p.gone && p.hex != null) lastPos.put(p.id, p.hex);
    lastPosHistory = hs;
  }
  /** A plausible route for the animation: shortest path over passable hexes not held by other units. */
  static List<Hex> hexPath(Game gm, Hex from, Hex to, Piece p) {
    Map<Hex, Hex> prev = new HashMap<>(); Deque<Hex> q = new ArrayDeque<>(); prev.put(from, from); q.add(from);
    while (!q.isEmpty()) {
      Hex h = q.poll(); if (h.equals(to)) break;
      for (Hex n : gm.board.neighbours(h)) {
        if (prev.containsKey(n)) continue;
        if (!n.equals(to) && (gm.board.terrain(n).impassable() || (gm.unitAt(n) != null && gm.unitAt(n) != p))) continue;
        prev.put(n, h); q.add(n);
      }
    }
    LinkedList<Hex> path = new LinkedList<>();
    if (!prev.containsKey(to)) { path.add(from); path.add(to); return path; }
    for (Hex h = to; ; h = prev.get(h)) { path.addFirst(h); if (h.equals(from)) break; }
    return path;
  }
  /** Where a moving piece is drawn now (null when it is not animating). */
  Point2D movingAt(int id) {
    Object[] m = moving.get(id); if (m == null) return null;
    @SuppressWarnings("unchecked") List<Point2D> pts = (List<Point2D>) m[0];
    if (pts.size() < 2) return null;
    double t = (ccue.show.Clock.now() - (Long) m[1]) / (double) HEX_MS;
    if (t <= 0) return pts.get(0);   // not started yet (a forced retreat waits for its notice)
    int i = Math.min(pts.size() - 2, (int) t); if (i < 0) return pts.get(0);
    double f = Math.min(1, t - i);
    f = f * f * (3 - 2 * f);
    Point2D a = pts.get(i), b = pts.get(i + 1);
    return new Point2D.Double(a.getX() + (b.getX() - a.getX()) * f, a.getY() + (b.getY() - a.getY()) * f);
  }

  /** A moving piece's stride (core ccue.ui.Stride, standard "Figures walk"; Mark, 3 Dec 2026): {hexes covered, eased as
   *  it is drawn; the route's hexes}, or null when it is not moving. */
  double[] strideAt(int id) {
    Object[] m = moving.get(id); if (m == null) return null;
    int hexes = Math.max(1, ((List<?>) m[0]).size() - 1);
    double t = (ccue.show.Clock.now() - (Long) m[1]) / (double) HEX_MS;
    if (t <= 0) return null;
    return new double[] { ccue.ui.Stride.travelled(t, hexes), hexes };
  }
  /** How a unit's figures go: foot, or horse (mounted units and Leaders). */
  static ccue.ui.Stride.Gait gait(Piece u) { return u.isLeader() || u.kind.mounted() ? ccue.ui.Stride.Gait.HORSE : ccue.ui.Stride.Gait.FOOT; }
  /** Delayed combat animations still to start. */
  int pendingAnims;
  /** Something is still being animated (moves, combat volleys, lost blocks): the battlefield must not be turned yet. */
  /** Cards played, landing on the battlefield (core CardLanding, v0.122.0). */
  final CardPlays cards = new CardPlays(this);
  /** A command card of side s still on show here (core CardLanding.showing; the computer waits for it, core v0.204.0). */
  public boolean cardShowing(Side s) { return cards.showing(x -> x == s); }
  public boolean busy() { return !film && stepsWaiting.getAsBoolean() || animating(); }
  /** What is still being animated (moves, combat volleys, lost blocks), received steps waiting aside. */
  public boolean animating() { return !anims.isEmpty() || !moving.isEmpty() || !losses.isEmpty() || pendingAnims > 0 || !film && diceFlight.inAir(); }
  /** What is being shown now, for the harness: anims, moving, losses, pending combat animations, dice. */
  public String showingWhy() { return "anims=" + anims.size() + " moving=" + moving.size() + " losses=" + losses.size() + " pending=" + pendingAnims + " dice=" + diceMoving + " sound=" + Sounds.pending(); }
  /** Received steps are waiting their turn (CCMUEModule.showQueue): the board counts as busy meanwhile. */
  public static java.util.function.BooleanSupplier stepsWaiting = () -> false;
  /** The board has taken in the game's last step (drawn it at least once). */
  public boolean caughtUp() { Game gm = g(); return gm == null || lastPosHistory == gm.historySize(); }
  /** Dice still flying or tumbling on the battlefield (as last drawn). */
  boolean diceMoving;
  /** Dice in the air from the throw's own times (core DiceFlight, v0.245.0), never from the dice being painted: light
   *  graphics coming on mid-throw, the dice clicked away or a hidden board cannot leave them "in the air" (Ancients,
   *  1 Jan 2027: every choice after dice waited its full hold). */
  final ccue.ui.DiceFlight diceFlight = new ccue.ui.DiceFlight();
  /** A film's frame (core FilmRun.Host.tick): the animations moved on to the film clock's now, what has ended let go, as
   *  the table's timers do; true while anything still moves (dice included). */
  public boolean filmTick() {
    long now = ccue.show.Clock.now();
    anims.removeIf(CombatAnim::done);
    moving.values().removeIf(m -> now - (Long) m[1] > (long) HEX_MS * (((List<?>) m[0]).size() - 1));
    losses.removeIf(o -> now - (Long) o[3] > LOSS_MS + 400);
    return busy() || diceMoving || noticeOn();
  }

  /** The battle close-up (core CloseUpCamera, standards "Combat zoom", as CCA and CCN): each attack zoomed in on, a moment
   *  held, then back to the player's own view. A wheel zoom, a drag or a zoom button ends it at once. Not tilted, not in
   *  the scenario browser's preview. */
  final ccue.ui.CloseUpCamera camera = new ccue.ui.CloseUpCamera(new ccue.ui.CloseUpCamera.View() {
    @Override public double zoom() { return userZoom; }
    @Override public double panX() { return panX; }
    @Override public double panY() { return panY; }
    @Override public void set(double z, double px, double py) { userZoom = z; panX = px; panY = py; layoutView(); }
    @Override public int width() { return getWidth(); }
    @Override public int height() { return getHeight(); }
    @Override public double boardW() { return BoardCanvas.this.boardW(); }
    @Override public double boardH() { return BoardCanvas.this.boardH(); }
    @Override public double hexR() { return R; }
    @Override public void repaint() { BoardCanvas.this.repaint(); }
  }, () -> !anims.isEmpty() || pendingAnims > 0 || !losses.isEmpty());
  boolean closeUpOn() { return panel != null && !film && !tilting() && ViewOptions.on(Opt.BATTLE_CLOSEUP) && isShowing(); }
  /** The player takes the view back: a close-up under way ends at once, on the player's own view. */
  void closeUpCancel() { if (camera.active()) camera.cancel(); }
  void animateNewRolls() {
    Game gm = g(); if (gm == null) return;
    int n = gm.rolls.size();
    if (gm != rollsGame || rollsSeen < 0 || n < rollsSeen || n - rollsSeen > 6 || !ViewOptions.on(Opt.ANIMATION)) { rollsGame = gm; rollsSeen = n; return; }
    long delay = 0;
    for (int i = rollsSeen; i < n; i++) {
      CombatAnim a = CombatAnim.of(gm, gm.rolls.get(i), this::centre);
      if (a == null) continue;
      if (closeUpOn()) camera.start(a.from, a.to, (int) delay + CombatAnim.DUR);   // the battle close-up: in on the fight, hold, back (core CloseUpCamera)
      if (delay == 0) anims.add(a);
      else { pendingAnims++; ccue.show.Clock.later((int) delay, () -> { pendingAnims--; anims.add(a.again()); if (!film) animTimer.start(); }); }   // the film clock in a film
      delay += 900;
    }
    rollsSeen = n;
    if (!anims.isEmpty()) animTimer.start();
  }
  final javax.swing.Timer hoverTimer = new javax.swing.Timer(450, e -> showHover());

  /** Render a scenario's opening position as a picture (scenario browser preview). */
  /** A sized battlefield that is never shown, to find the hex under a point of a preview picture of the same width
   *  (the scenario editor; from CCA UE). */
  public static BoardCanvas probe(Game g, int width) {
    Controller stub = new Controller() {
      public Game game() { return g; }
      public boolean canAct(Side s) { return false; }
      public Side viewSide() { return Side.BOTTOM; }
      public void act(Action a) { }
      public void requestUndo() { }
      public void requestOverride(Action a) { }
    };
    BoardCanvas bc = new BoardCanvas(null, stub);
    bc.setSize(width, (int) Math.round(width * bc.boardH() / bc.boardW()));
    return bc;
  }
  public static BufferedImage preview(Game g, int width) { return preview(g, width, false, false); }
  /** The battlefield as a picture for the scenario chooser: from either side (flip: the top side's view) and tilted or flat. */
  public static BufferedImage preview(Game g, int width, boolean flip, boolean tilted) {
    BoardCanvas bc = previewCanvas(g, flip, tilted);
    int h = (int) Math.round(width * bc.viewH() / bc.viewW());
    bc.setSize(width, h);
    BufferedImage im = new BufferedImage(width, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D gr = im.createGraphics(); bc.paintComponent(gr); gr.dispose();
    return im;
  }
  static BoardCanvas previewCanvas(Game g, boolean flip, boolean tilted) {
    Controller stub = new Controller() {
      public Game game() { return g; }
      public boolean canAct(Side s) { return false; }
      public Side viewSide() { return flip ? Side.TOP : Side.BOTTOM; }
      public void act(Action a) { }
      public void requestUndo() { }
      public void requestOverride(Action a) { }
    };
    BoardCanvas bc = new BoardCanvas(null, stub);
    bc.flipped = flip; bc.previewTilt = tilted;
    return bc;
  }

  /** The outlines of hexes in a {@link #preview} picture of this width (picture pixels), for the browser's tours. */
  public static List<Shape> previewHexes(Game g, int width, Collection<Hex> hexes) { return previewHexes(g, width, hexes, false, false); }
  public static List<Shape> previewHexes(Game g, int width, Collection<Hex> hexes, boolean flip, boolean tilted) {
    BoardCanvas bc = previewCanvas(g, flip, tilted);
    bc.setSize(width, (int) Math.round(width * bc.viewH() / bc.viewW()));
    bc.layoutView();
    List<Shape> l = new ArrayList<>();
    for (Hex h : hexes) {   // each corner through the view (tilted too)
      java.awt.geom.Path2D out = new java.awt.geom.Path2D.Double(); double[] c = new double[6];
      for (java.awt.geom.PathIterator it = hexPath(bc.centre(h), R - 3).getPathIterator(null); !it.isDone(); it.next()) {
        int t = it.currentSegment(c);
        if (t == java.awt.geom.PathIterator.SEG_CLOSE) { out.closePath(); continue; }
        Point2D q = bc.toScreen(c[0], c[1]);
        if (t == java.awt.geom.PathIterator.SEG_MOVETO) out.moveTo(q.getX(), q.getY()); else out.lineTo(q.getX(), q.getY());
      }
      l.add(out);
    }
    return l;
  }

  BoardCanvas(GamePanel panel, Controller c) {
    this.panel = panel; this.c = c;
    setOpaque(true);
    setTransferHandler(new TransferHandler() {   // a piece from the Off the battlefield palette (Manual)
      @Override public boolean canImport(TransferSupport ts) { return ts.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.stringFlavor); }
      @Override public boolean importData(TransferSupport ts) {
        try { return offBoardDrop((String) ts.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor), ts.getDropLocation().getDropPoint()); }
        catch (Exception e) { return false; }
      }
    });
    ccue.ui.UnitDetails.install();   // Unit details: Shift on its own shows the full details (core v0.208.0)
    if (panel != null) ccue.ui.UnitDetails.listen(() -> SwingUtilities.invokeLater(() -> { if (hover != null && isShowing()) { Magnifier.hide(); hoverTimer.stop(); showHover(); } }));
    MouseAdapter m = new MouseAdapter() {
      @Override public void mouseMoved(MouseEvent e) {
        cards.pointer(e.getPoint());   // the played card's put-away hint and its enlargement follow the pointer (core v0.207.0)
        lastMouse = e.getPoint();
        if (onRulesStrip(e.getPoint())) {   // the Rules OFF strip: a hand, and its hover
          setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); setToolTipText(I18n.t("ui.rulesOff.stripTip"));
          if (hover != null) { hover = null; hoverTimer.stop(); Magnifier.hide(); repaint(); }
          return;
        }
        if (manualDrag == null && getCursor().getType() == Cursor.HAND_CURSOR) setCursor(losMode ? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR) : Cursor.getDefaultCursor());
        String tip = panel == null ? null : buttonTip(e.getPoint());
        if (tip == null && panel != null) tip = edgeBannerTip(e.getPoint());   // an edge banner: what it was won for, and when
        if (tip == null && panel != null) tip = ruleNoteAt(hexAt(e.getPoint()));   // a picked unit over a hex the rules refuse it: why not (core RulesNote)
        if (tip == null && panel != null) tip = takeBackHint(hexAt(e.getPoint()), e);   // over an ordered piece: "Take back this order", or why not (core OrderedClick)
        if (!Objects.equals(tip, getToolTipText())) setToolTipText(tip);
        Hex h = hexAt(e.getPoint());
        if (!Objects.equals(h, hover)) { hover = h; Magnifier.hide(); hoverTimer.setInitialDelay(ViewOptions.hoverDelay()); hoverTimer.restart(); repaint(); }
      }
      @Override public void mouseExited(MouseEvent e) { cards.pointer(null); if (Magnifier.dodge()) return; hover = null; hoverTimer.stop(); Magnifier.hide(); repaint(); }
      @Override public void mousePressed(MouseEvent e) {
        if (e.isShiftDown()) ccue.ui.UnitDetails.used();   // Shift-click keeps its job: not the details
        hoverTimer.stop(); Magnifier.hide();
        cwPress = null;
        if (SwingUtilities.isLeftMouseButton(e) && panel != null && onRulesStrip(e.getPoint())) { pressAt = null; panel.offerRulesBack(); return; }   // the rules back on
        if (SwingUtilities.isLeftMouseButton(e) && !e.isAltDown() && cwHit(e.getPoint())) { cwPress = e.getPoint(); cwMoved = false; pressAt = null; return; }   // the combat window: drag it, or click to close
        if (SwingUtilities.isLeftMouseButton(e) && !e.isAltDown() && !cards.plays.isEmpty()) {   // a card played, landed here: click it away, or drag it aside (core CardLanding)
          Point2D b = toBoard(e.getX(), e.getY());
          if (cards.grab(b.getX(), b.getY(), e.getPoint())) { pressAt = null; return; }
        }
        Hex h = hexAt(e.getPoint());
        if (SwingUtilities.isMiddleMouseButton(e) || (e.isAltDown() && SwingUtilities.isLeftMouseButton(e))) return;   // pan
        if (SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger()) { contextMenu(e, h); return; }
        if (SwingUtilities.isLeftMouseButton(e) && zoomClick(e.getPoint())) { pressAt = null; return; }
        if (SwingUtilities.isLeftMouseButton(e) && !losMode && manualAttacker == null && manualMovePiece == null) {   // Manual: a piece of an army with the rules off is dragged where it goes
          Piece mp = manualPiece(h, e); if (mp != null) { manualDrag = mp.id; manualDragAt = e.getPoint(); pressAt = null; return; }
        }
        if (SwingUtilities.isLeftMouseButton(e) && !losMode && panel != null) {   // an edge banner: that side's banner track
          Side es = edgeBannerAt(e.getPoint());
          if (es != null) { BannerTrackCcm.toggle(BoardCanvas.this, panel, es); pressAt = null; return; }
        }
        if (losMode && SwingUtilities.isLeftMouseButton(e)) {   // the line of sight thread: from the hex pressed to the hex released on
          pressAt = null; losDragging = true; los = h == null ? null : new LosThread<>(h); losModifiers(e); repaint(); return;
        }
        pressAt = e.getPoint(); dragged = false;   // a left press acts on release, unless the map was dragged meanwhile
      }
      @Override public void mouseDragged(MouseEvent e) { if (cards.holding()) { Point2D b = toBoard(e.getX(), e.getY()); cards.drag(b.getX(), b.getY(), e.getPoint()); } }
      @Override public void mouseReleased(MouseEvent e) {
        if (cards.holding()) { cards.release(e.getPoint()); return; }
        if (manualDrag != null) {   // Manual: dropped on a hex, as one logged change; on its own hex, a click (its menu of orders)
          Piece p = g().piece(manualDrag); Hex to = hexAt(e.getPoint()); boolean moved = manualDragAt != null && manualDragMoved; manualDrag = null; manualDragAt = null; manualDragMoved = false; setCursor(Cursor.getDefaultCursor());
          if (moved && to != null && !to.equals(p.hex)) manual("PLACE", String.valueOf(p.id), to.toString());
          else { Hex h = hexAt(e.getPoint()); if (h != null && !moved) click(h, e); else repaint(); }
          return;
        }
        if (cwPress != null) { if (!cwMoved) { cwClosedAt = rollsKey(); diceFlight.landed(); } cwPress = null; setCursor(Cursor.getDefaultCursor()); repaint(); return; }
        if (losDragging) { losDragging = false; losReleased(e); return; }
        if (pressAt == null || !SwingUtilities.isLeftMouseButton(e) || e.isAltDown()) { pressAt = null; return; }
        boolean was = dragged; pressAt = null; dragged = false;
        if (was) return;
        Hex h = hexAt(e.getPoint());
        if (h != null) click(h, e);
      }
    };
    addMouseListener(m); addMouseMotionListener(m);
    MouseAdapter zoom = new MouseAdapter() {
      Point drag;
      boolean panButton(MouseEvent e) { return SwingUtilities.isMiddleMouseButton(e) || (e.isAltDown() && SwingUtilities.isLeftMouseButton(e)); }
      @Override public void mouseWheelMoved(MouseWheelEvent e) {
        if (e.isShiftDown()) ccue.ui.UnitDetails.used();   // Shift + wheel keeps its job: not the details
        if (g() != null && e.isAltDown() && tilting()) {   // Alt/Option + scroll turns the tilted view's camera (core TiltView)
          if (tilt.setElevation(tilt.elevation() - e.getPreciseWheelRotation() * 3)) { layoutView(); repaint(); }
          return;
        }
        closeUpCancel();
        if (!ViewOptions.on(Opt.WHEEL_ZOOM) || g() == null) return;
        // wheel / two-finger scroll moves the map (Shift: sideways); Ctrl or Cmd + wheel zooms about the pointer
        if (!(e.isControlDown() || e.isMetaDown())) {
          double d = e.getPreciseWheelRotation() * 36;
          if (e.isShiftDown()) panX -= d; else panY -= d;
          layoutView(); Magnifier.hide(); repaint(); return;
        }
        double old = scale, z = Math.max(1, Math.min(4, userZoom * Math.pow(1.12, -e.getPreciseWheelRotation())));
        if (z == userZoom) return;
        double bx = (e.getX() - ox) / old, by = (e.getY() - oy) / old;   // in view units (tilted or not)
        userZoom = z; layoutView();
        panX += e.getX() - (ox + bx * scale); panY += e.getY() - (oy + by * scale);
        layoutView(); Magnifier.hide(); repaint();
      }
      @Override public void mousePressed(MouseEvent e) {
        if (cwPress != null || manualDrag != null) return;
        if (panButton(e) || SwingUtilities.isLeftMouseButton(e)) drag = e.getPoint();
        if (SwingUtilities.isMiddleMouseButton(e) && e.getClickCount() == 2) { userZoom = 1; panX = panY = 0; repaint(); }
      }
      @Override public void mouseDragged(MouseEvent e) {
        if (cards.holding()) return;   // a played card is being moved, not the map
        if (manualDrag != null) {   // Manual: the piece follows the pointer
          if (!manualDragMoved && manualDragAt != null && manualDragAt.distance(e.getPoint()) < 5) return;
          manualDragMoved = true; manualDragAt = e.getPoint(); setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)); repaint(); return;
        }
        if (cwPress != null && cwBounds != null) {   // move the combat window (it stays where it is put)
          if (!cwMoved && cwPress.distance(e.getPoint()) < 4) return;
          cwMoved = true; setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
          cwPos = new Point2D.Double(cwBounds.getX() + (e.getX() - cwPress.x) / scale, cwBounds.getY() + (e.getY() - cwPress.y) / scale);
          { Game gm2 = g(); if (gm2 != null) cwPosBattle = gm2.battleRollStart + "@" + gm2.turnRollStart; }
          cwPress = e.getPoint(); repaint(); return;
        }
        if (losDragging) { if (los != null) { Hex h = hexAt(e.getPoint()); if (h != null) los.to = h.equals(los.from) ? null : h; losModifiers(e); } repaint(); return; }
        if (drag == null) return;
        if (SwingUtilities.isLeftMouseButton(e) && !e.isAltDown() && !dragged) {
          if (pressAt == null || pressAt.distance(e.getPoint()) < 6) return;
          dragged = true; Magnifier.hide(); setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
        }
        closeUpCancel();
        panX += e.getX() - drag.x; panY += e.getY() - drag.y; drag = e.getPoint(); layoutView(); repaint();
      }
      @Override public void mouseReleased(MouseEvent e) { drag = null; if (!losDragging) setCursor(losMode ? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR) : Cursor.getDefaultCursor()); }
    };
    addMouseWheelListener(zoom); addMouseListener(zoom); addMouseMotionListener(zoom);
    for (int mask : new int[] { InputEvent.CTRL_DOWN_MASK, InputEvent.META_DOWN_MASK })
      getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_0, mask), "ccmuefit");
    getActionMap().put("ccmuefit", new AbstractAction() {
      @Override public void actionPerformed(ActionEvent e) { userZoom = 1; panX = panY = 0; layoutView(); repaint(); }
    });
    hoverTimer.setRepeats(false);
  }

  Game g() { return c.game(); }

  /** Wheel zoom (1 = fit the window) and pan offsets in screen pixels. */
  double userZoom = 1, panX, panY;
  Point pressAt; boolean dragged;
  /** Fit the board to the window, apply the wheel zoom and keep the board in view when zoomed. */
  void layoutView() {
    if (!ViewOptions.on(Opt.WHEEL_ZOOM) && !camera.active()) { userZoom = 1; panX = panY = 0; }
    double fit = Math.min(getWidth() / viewW(), getHeight() / viewH());
    scale = fit * userZoom;
    double w = viewW() * scale, h = viewH() * scale;
    double cx = (getWidth() - w) / 2, cy = (getHeight() - h) / 2;
    panX = clampPan(panX, cx, w, getWidth()); panY = clampPan(panY, cy, h, getHeight());
    ox = cx + panX; oy = cy + panY;
  }
  static double clampPan(double pan, double centred, double size, double view) {
    double keep = Math.min(size, view) / 3;
    double lo = keep - size - centred, hi = view - keep - centred;
    return Math.max(lo, Math.min(hi, pan));
  }

  // ---------------------------------------------------------------- the tilted battlefield (core TiltView; standards "Tilted battlefield", as CCN and CCA)

  /** The tilted view's camera and board pictures. */
  final ccue.ui.TiltView tilt = new ccue.ui.TiltView();
  /** Drawing tilted now: the option is on, in a game window (never the scenario browser's preview or a film). */
  boolean tilting() { return g() != null && !film && ViewOptions.tiltView() && (previewTilt || panel != null && ViewOptions.on(Opt.TILT)); }   // Blocks, Figures and One block; Labels always flat (core PieceSizes.tiltFor, v0.237.0)
  /** A browser preview drawn tilted (the chooser's tilted / flat button), whatever the game's own setting. */
  boolean previewTilt;
  void tiltSetup() { tilt.setup(boardW(), boardH(), R * 1.3, R); }
  /** The width and height the view fits to the window: the board's, or the tilted board's. */
  double viewW() { if (!tilting()) return boardW(); tiltSetup(); return tilt.width(); }
  double viewH() { if (!tilting()) return boardH(); tiltSetup(); return tilt.height(); }
  /** A point on this canvas, in board units (on the board's plane when tilted). */
  Point2D toBoard(double sx, double sy) {
    double x = (sx - ox) / scale, y = (sy - oy) / scale;
    if (!tilting()) return new Point2D.Double(x, y);
    tiltSetup(); return tilt.toBoard(x, y);
  }
  /** A point in board units, on this canvas. */
  Point2D toScreen(double bx, double by) {
    if (tilting()) { tiltSetup(); Point2D t = tilt.toTilt(bx, by); bx = t.getX(); by = t.getY(); }
    return new Point2D.Double(ox + bx * scale, oy + by * scale);
  }
  /** Screen pixels per board unit at this board point. */
  double scaleAt(Point2D b) { if (!tilting()) return scale; tiltSetup(); return scale * tilt.scaleAt(b.getX(), b.getY()); }
  /** A click, in board units, on the upright picture drawn at board point a (pieces, the combat window). */
  Point2D toBoardUpright(double sx, double sy, Point2D a) {
    if (!tilting()) return toBoard(sx, sy);
    tiltSetup(); return tilt.toBoardUpright((sx - ox) / scale, (sy - oy) / scale, a);
  }
  /** Is the canvas point (sx, sy) over rectangle r, drawn in board units upright at its centre (a card played, landed)? */
  boolean hitsUpright(Rectangle2D r, double sx, double sy) {
    if (r == null) return false;
    return r.contains(toBoardUpright(sx, sy, new Point2D.Double(r.getCenterX(), r.getCenterY())));
  }
  /** What paintBoard reads that can change: the warped picture is made again when this does. */
  Object boardKey() {
    Game gm = g(); long sig = 1;
    for (Hex h : gm.board.allHexes()) sig = sig * 31 + gm.board.terrain(h).ordinal();
    return Arrays.asList(System.identityHashCode(gm.scenario), flipped, Art.get(BOARD_ART) != null, sig, I18n.side(gm, Side.TOP), I18n.side(gm, Side.BOTTOM));
  }
  /**
   * The battlefield tilted, as seen from the player's chair (g in tilt units): the board picture warped by TiltView;
   * what lies on the board drawn through a PLANE ProjectingGraphics; the pieces standing up (paintPieces); what is held
   * up to the player (signs, dice, the combat window) drawn UPRIGHT; the line of sight last, on the board.
   */
  void paintTilted(Graphics2D g) {
    tiltSetup();
    Rectangle2D view = new Rectangle2D.Double(-ox / scale, -oy / scale, getWidth() / scale, getHeight() / scale);
    tilt.paintBoard(g, boardKey(), this::paintBoard, -R, -R, boardW() + R, boardH() + R, view, this::repaint);
    ccue.ui.ProjectingGraphics pg = new ccue.ui.ProjectingGraphics((Graphics2D) g.create(), tilt, ccue.ui.ProjectingGraphics.Mode.PLANE);
    try {
      paintEdgeBanners(pg);
      paintHoldObjectives(pg, false);
      paintHighlights(pg);
      paintStillToMove(pg); paintOrderSwap(pg);
      paintRetreatEnds(pg);
      paintForcedNotice(pg);
      paintHoldObjectives(pg, true);
      if (ViewOptions.on(Opt.ARROWS)) paintArrows(pg);
      paintLabels(pg);
    } finally { pg.dispose(); }
    // the Royalty marker lies on the ground under the pieces, as Napoleonics' counters do (Mark, 31 Dec 2026)
    ccue.ui.ProjectingGraphics rg = new ccue.ui.ProjectingGraphics((Graphics2D) g.create(), tilt, ccue.ui.ProjectingGraphics.Mode.PLANE);
    try { paintRoyalMarkers(rg); } finally { rg.dispose(); }
    ccue.ui.ProjectingGraphics sg = new ccue.ui.ProjectingGraphics((Graphics2D) g.create(), tilt, ccue.ui.ProjectingGraphics.Mode.UPRIGHT);
    try { paintStandingPennants(sg, false); } finally { sg.dispose(); }   // the Viking markers stand up, behind the pieces
    paintPieces(g);
    ccue.ui.ProjectingGraphics sf = new ccue.ui.ProjectingGraphics((Graphics2D) g.create(), tilt, ccue.ui.ProjectingGraphics.Mode.UPRIGHT);
    try { paintStandingPennants(sf, true); } finally { sf.dispose(); }   // ... or in front of a block of their hex, whole
    ccue.ui.ProjectingGraphics ug = new ccue.ui.ProjectingGraphics((Graphics2D) g.create(), tilt, ccue.ui.ProjectingGraphics.Mode.UPRIGHT);
    try {
      if (ViewOptions.on(Opt.MOVE_SIGNS)) paintMoveSigns(ug);
      paintLosses(ug);
      if (film) paintFilmArrows(ug);
      if (ViewOptions.on(Opt.DICE_PREVIEW)) paintTargetsInfo(ug);
      for (CombatAnim a : anims) a.paint(ug, R);
      paintCombatWindow(ug);
      cards.paint(ug);
    } finally { ug.dispose(); }
    if (panel != null) {   // uppermost, lying on the board (core standard "The line of sight on top")
      ccue.ui.ProjectingGraphics lg = new ccue.ui.ProjectingGraphics((Graphics2D) g.create(), tilt, ccue.ui.ProjectingGraphics.Mode.PLANE);
      try { paintLosThreads(lg); } finally { lg.dispose(); }
    }
  }

  // ---------------------------------------------------------------- geometry

  double boardW() { return ART_W * S; }
  double boardH() { return ART_H * S + 2 * BAND; }
  /** The fraction of the battlefield under a point on this canvas, as the other players' screens can find it whatever
   *  their zoom, pan or view side (the pointer, Pointer.java); null when no game is shown. */
  double[] toBoardFraction(Point c) {
    if (g() == null || scale <= 0) return null;
    Point2D b0 = toBoard(c.x, c.y); double bx = b0.getX(), by = b0.getY(), w = boardW(), h = boardH();
    if (flipped) { bx = w - bx; by = h - by; }
    return new double[] { bx / w, by / h };
  }
  /** The point on this canvas for a fraction of the battlefield (the other players' pointers). */
  Point fromBoardFraction(double fx, double fy) {
    if (g() == null || scale <= 0) return null;
    double w = boardW(), h = boardH(), bx = fx * w, by = fy * h;
    if (flipped) { bx = w - bx; by = h - by; }
    Point2D q = toScreen(bx, by); return new Point((int) Math.round(q.getX()), (int) Math.round(q.getY()));
  }

  Point2D centre(Hex h) {
    double x = (X0 + h.x() * XSTEP) * S, y = BAND + (Y1 + (h.r - 1) * YSTEP) * S;
    if (flipped) { x = boardW() - x; y = boardH() - y; }
    return new Point2D.Double(x, y);
  }
  static Path2D hexPath(Point2D p, double rr) {
    Path2D path = new Path2D.Double();
    for (int i = 0; i < 6; i++) {
      double a = Math.toRadians(60 * i - 30);
      double x = p.getX() + rr * Math.cos(a), y = p.getY() + rr * Math.sin(a);
      if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
    }
    path.closePath();
    return path;
  }
  Hex hexAt(Point pt) {
    if (g() == null) return null;
    if (!hit.isEmpty()) { Piece hp = pieceHit(pt); if (hp != null && hp.hex != null) return hp.hex; }   // the piece drawn on top there (core PieceHit, v0.251.1): a block or Leader reaching over the next hex still means its own
    else { Hex lh = leaderHexAt(pt); if (lh != null) return lh; }   // before the first paint: the old test
    Point2D b0 = toBoard(pt.x, pt.y); double x = b0.getX(), y = b0.getY();
    Hex best = null; double bd = R * R * 0.85;
    for (Hex h : g().board.allHexes()) { Point2D p = centre(h); double d = p.distanceSq(x, y); if (d < bd) { bd = d; best = h; } }
    return best;
  }

  // ---------------------------------------------------------------- zoom buttons (top right of the battlefield)

  /** The zoom buttons' left edge on screen: hover cards keep clear of them (as CCN UE). */
  int buttonsLeft() { Point p = new Point(zoomButton(0).x - 6, 0); SwingUtilities.convertPointToScreen(p, this); return p.x; }
  Rectangle zoomButton(int i) { return ccue.ui.BoardButtons.at(getWidth(), i); }
  /**
   * The full set of map buttons (core BoardButtons, as CCN UE and CCA UE; Mark, 30 Nov 2026: "these should be core
   * already ... get them in!"): zoom in, out, the whole battlefield, the battlefield's own window (or back), the line of
   * sight thread's eye (lit while it is on), a comment on the last action (once there is one), and a photo of the
   * battlefield now (once the game has begun; faded once this moment's photo is taken). No report and video button
   * yet: CCM has no battle film.
   */
  ccue.ui.BoardButtons.State buttons() {
    ccue.ui.BoardButtons.State s = new ccue.ui.BoardButtons.State();
    s.windowOpen = ccue.ui.BattlefieldWindow.isOpen();
    s.los = panel != null && g() != null; s.losOn = losMode;
    s.comment = commentButton();
    java.io.File pf = photoFile();
    s.photo = pf == null ? ccue.ui.BoardButtons.PHOTO_NONE : pf.exists() ? ccue.ui.BoardButtons.PHOTO_TAKEN : ccue.ui.BoardButtons.PHOTO_READY;
    s.photoEnd = pf != null && pf.getName().endsWith(" end.jpg");
    s.dice = panel != null && !film && g() != null; s.diceOn = s.dice && panel.diceTray.isOpen();   // the dice tray's window (core v0.138.0)
    return s;
  }
  java.io.File photoFile() { return panel == null || c == null ? null : c.photoFile(); }
  /** The comment button shows once the game has an action to comment on. */
  public boolean commentButton() { return GamePanel.comment != null && panel != null && g() != null && g().historySize() > 0; }
  void paintZoomButtons(Graphics2D g) { ccue.ui.BoardButtons.paintAll(g, getWidth(), buttons()); }
  /** A brief explanation of the map button under the point, null for none (core standard "brief tooltips on the map buttons"). */
  String buttonTip(Point pt) {
    ccue.ui.BoardButtons.State s = buttons();
    int i = ccue.ui.BoardButtons.hitAll(getWidth(), pt, s);
    String k = i < 0 ? null : ccue.ui.BoardButtons.tipKey(i, s);
    return k == null ? null : I18n.t(k);
  }
  boolean zoomClick(Point pt) {
    ccue.ui.BoardButtons.State s = buttons();
    int hit = ccue.ui.BoardButtons.hitAll(getWidth(), pt, s);
    if (hit < 0) return false;
    Magnifier.hide();
    switch (hit) {
      case ccue.ui.BoardButtons.WINDOW: if (panel != null) panel.toggleBattleWindow(); return true;
      case ccue.ui.BoardButtons.SLOT_LOS: setLosMode(!losMode); return true;
      case ccue.ui.BoardButtons.SLOT_DICE: panel.diceTray.toggle(); repaint(); return true;
      case ccue.ui.BoardButtons.SLOT_COMMENT: SwingUtilities.invokeLater(GamePanel.comment); return true;
      case ccue.ui.BoardButtons.SLOT_PHOTO: { java.io.File f = photoFile(); if (f.exists()) panel.note(I18n.t("ui.photo.taken", f.getName())); else c.takePhoto(); return true; }
      default:
    }
    closeUpCancel();
    if (hit == ccue.ui.BoardButtons.FIT) { userZoom = 1; panX = panY = 0; }
    else {
      double old = scale, z = Math.max(1, Math.min(4, userZoom * (hit == ccue.ui.BoardButtons.ZOOM_IN ? 1.25 : 0.8)));
      double cx = getWidth() / 2.0, cy = getHeight() / 2.0, bx = (cx - ox) / old, by = (cy - oy) / old;
      userZoom = z; layoutView(); panX += cx - (ox + bx * scale); panY += cy - (oy + by * scale);
    }
    layoutView(); repaint(); return true;
  }

  // ---------------------------------------------------------------- the line of sight thread (LosThread; as CCA UE and CCN UE 0.1.214)

  /** The tool is on (the eye under the zoom buttons); the button again turns it off. */
  public boolean losMode;
  /** Drawn for a film or report still (GameFilm): no map buttons or hover marks. */
  public boolean film;
  /** This player's thread, and while it is being drawn. */
  LosThread<Hex> los; boolean losDragging;
  /** Other players' shared threads, by who drew them; each fades after LosThread.SHOWN_MS. */
  final Map<String, LosThread<Hex>> losShared = new LinkedHashMap<>();
  final javax.swing.Timer losTimer = new javax.swing.Timer(250, e -> {
    long now = ccue.show.Clock.now(); losShared.values().removeIf(t -> now - t.at > LosThread.SHOWN_MS);
    if (losShared.isEmpty()) ((javax.swing.Timer) e.getSource()).stop(); repaint();
  });
  /** Cmd (Mac) or Ctrl (others) held while drawing: the thread goes to the other players too. */
  void losModifiers(MouseEvent e) { if (los != null) los.shared = LosThread.shareDown(e); }
  /** Another player's thread (shared with Cmd / Ctrl): shown with their name for a while, then it fades. */
  public void losFrom(String who, Hex from, Hex to) {
    String k = who == null || who.isEmpty() ? "?" : who;
    losShared.remove(k);
    if (from != null && to != null) { losShared.put(k, new LosThread<>(from, to, true, k)); losTimer.start(); }
    repaint();
  }
  public void setLosMode(boolean on) {
    losMode = on; losDragging = false; if (!on) los = null;
    setCursor(on ? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR) : Cursor.getDefaultCursor());
    if (panel != null) panel.note(I18n.t(on ? "ui.los.on" : "ui.los.off", LosThread.shareKeyName()));
    repaint();
  }
  /** The drag ends: a thread from hex to hex stays shown; a click clears it. */
  void losReleased(MouseEvent e) {
    if (los == null) { repaint(); return; }
    Hex h = hexAt(e.getPoint()); if (h != null) los.to = h.equals(los.from) ? null : h;
    if (los.to == null) los = null;
    else if (los.shared && panel != null) panel.c.shareLos(los.from, los.to);
    repaint();
  }
  /** Movement signs (core standards "Movement signs", ccue.ui.MoveSigns; as CCA and CCN): while a picked unit's
   *  reachable hexes show, each carries at its upper right a Stop sign where the terrain stops its movement and a No
   *  Battle sign where it could not battle after moving there, as its move would work it out. */
  void paintMoveSigns(Graphics2D g) {
    Decision d = g().decision();
    if (d == null || d.kind != Kind.MOVE || selected == null || recallMode || !c.canAct(d.side)) return;
    Piece p = g().piece(selected); if (p == null) return;
    for (Map.Entry<Hex, Integer> e : g().destinations(p).entrySet()) {
      if (e.getValue() == 0) continue;
      boolean[] sg = g().moveSigns(p, e.getKey(), e.getValue());
      if (!sg[0] && !sg[1]) continue;
      Point2D ct = centre(e.getKey());
      ccue.ui.MoveSigns.paint(g, ct.getX(), ct.getY(), R, sg[0], sg[1]);
    }
  }
  void paintLosThreads(Graphics2D g) {
    long now = ccue.show.Clock.now();
    for (LosThread<Hex> t : new ArrayList<>(losShared.values())) paintLosThread(g, t, Math.min(1f, (LosThread.SHOWN_MS - (now - t.at)) / 1500f));
    if (los != null) paintLosThread(g, los, 1f);
  }
  void paintLosThread(Graphics2D g, LosThread<Hex> t, float alpha) {
    Game gm = g(); if (gm == null || t == null || t.from == null) return;
    Point2D a = centre(t.from), b = t.to == null ? null : centre(t.to);
    java.util.Set<Hex> bl = t.to == null ? null : gm.losBlockers(t.from, t.to);
    List<Shape> shapes = new ArrayList<>(); List<Point2D> crosses = new ArrayList<>();
    if (bl != null) for (Hex h : bl) {
      Point2D c0 = centre(h); shapes.add(hexPath(c0, R - 3));
      double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), u = ((c0.getX() - a.getX()) * dx + (c0.getY() - a.getY()) * dy) / (dx * dx + dy * dy);
      crosses.add(new Point2D.Double(a.getX() + u * dx, a.getY() + u * dy));   // an x where the line crosses that hex
    }
    String label = t.to == null ? null : I18n.t(bl == null ? "ui.los.clear" : "ui.los.blocked", ccmue.engine.Board.distance(t.from, t.to));
    if (label != null && t.who != null) label = I18n.t("ui.los.from", t.who) + "\n" + label;
    LosThread.paint(g, a, b, bl != null, shapes, crosses, hexPath(a, R - 4), b == null ? null : hexPath(b, R - 4), false, label, R, alpha);
  }

  // ---------------------------------------------------------------- painting

  /** Run after each paint (the choices bubble follows the view; core ChoiceBubble.place). */
  Runnable afterPaint;
  /** Checks paint into images and still want the pieces recorded for clicks (harness LeaderClickCheck). */
  boolean hitsOnImages;
  /** True only while Swing paints the board on screen (not a photo, film frame or preview). */
  private boolean livePaint;
  @Override protected void paintComponent(Graphics g0) {
    livePaint = g0 instanceof Graphics2D && ((Graphics2D) g0).getDeviceConfiguration().getDevice().getType() != GraphicsDevice.TYPE_IMAGE_BUFFER;
    try { paintTimed(g0); } finally { livePaint = false; }
    if (afterPaint != null && !film) afterPaint.run();
  }
  void paintTimed(Graphics g0) {
    // (no frame timing: core v0.246.0 checks the computer's speed once, the first time a module opens on it; Mark, 23:25,
    // 1 Jan 2027: "this decision was never intended to be a dynamic one")
    diceMoving = false;   // set by paintBoardDice while this paint draws dice in flight
    try { paintComponent0(g0); } finally {
      if (!diceMoving && !film) { diceFlight.landed(); diceTimer.stop(); }   // no dice drawn in flight (light graphics, clicked away, cleared): landed
    }
  }
  void paintComponent0(Graphics g0) {
    Graphics2D g = (Graphics2D) g0.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setColor(FRAME); g.fillRect(0, 0, getWidth(), getHeight());
    if (g() == null) { g.dispose(); return; }
    trackTurn();
    layoutView();
    g.translate(ox, oy); g.scale(scale, scale);
    hitBase = null;   // the pieces drawn at this paint, for clicks (core PieceHit): the live board only (a photo keeps them)
    if ((livePaint || hitsOnImages) && !film) try { hit.clear(); hitBase = ((Graphics2D) g0).getTransform().createInverse(); } catch (java.awt.geom.NoninvertibleTransformException ex) { hitBase = null; }
    try { paintBoardAndPieces(g, g0); } finally { hitBase = null; }
  }
  void paintBoardAndPieces(Graphics2D g, Graphics g0) {
    if (tilting()) { paintTilted(g); g.dispose(); paintScreenParts(g0); return; }
    paintBoard(g);
    paintEdgeBanners(g);
    paintHoldObjectives(g, false);
    paintHighlights(g);
    paintStillToMove(g); paintOrderSwap(g);
    paintRetreatEnds(g);
    paintForcedNotice(g);
    paintHoldObjectives(g, true);   // the pennants over the highlights (standard "Markers stand off highlights")
    if (ViewOptions.on(Opt.ARROWS)) paintArrows(g);
    paintRoyalMarkers(g);   // on the ground, under the pieces
    paintPieces(g);
    paintFrontPennants(g);   // a standing pennant in front of a block, whole
    if (ViewOptions.on(Opt.MOVE_SIGNS)) paintMoveSigns(g);
    paintLosses(g);
    if (film) paintFilmArrows(g);
    paintLabels(g);
    if (ViewOptions.on(Opt.DICE_PREVIEW)) paintTargetsInfo(g);
    for (CombatAnim a : anims) a.paint(g, R);
    paintCombatWindow(g);
    cards.paint(g);   // cards played, landed on the battlefield (core CardLanding)
    if (panel != null) paintLosThreads(g);   // last: the line of sight on top (core standard, Mark 17 Dec 2026)
    g.dispose();
    paintScreenParts(g0);
  }
  void paintScreenParts(Graphics g0) {
    Graphics2D sg = (Graphics2D) g0.create();   // pinned aids at screen scale, always readable
    sg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    paintAids(sg);
    if (panel != null && !film) paintZoomButtons(sg);   // not on the scenario browser's preview
    if (manualDrag != null && manualDragMoved && manualDragAt != null && g() != null) {   // Manual: the piece being dragged, under the pointer
      Piece p = g().piece(manualDrag); int r = (int) Math.max(14, 26 * scale);
      sg.setColor(new Color(255, 215, 90, 150)); sg.fillOval(manualDragAt.x - r, manualDragAt.y - r, 2 * r, 2 * r);
      sg.setColor(Color.BLACK); sg.setStroke(new BasicStroke(2f)); sg.drawOval(manualDragAt.x - r, manualDragAt.y - r, 2 * r, 2 * r);
      sg.setFont(new Font("SansSerif", Font.BOLD, 11)); String t = I18n.piece(g(), p); sg.drawString(t, manualDragAt.x - sg.getFontMetrics().stringWidth(t) / 2, manualDragAt.y + r + 13);
    }
    rulesStrip = null;
    if (panel != null && !film && g() != null && g().anyManual()) rulesStrip = ccue.ui.RulesOff.paint(sg, getWidth(), getHeight(), I18n.t("ui.rulesOff.strip"), null);   // Manual shown: red edge and the Rules OFF strip (core RulesOff)
    sg.dispose();
  }

  // dice the game moved past without this screen's own step stay seen (core standard, 1 Dec 2026): when a turn ends by
  // itself, or the computer or the other player acts, the last battle's dice hold, then fade
  int seenFrom, seenSize; long heldUntil; int heldFrom, heldTo;
  static volatile long ownStepAt;   // when a step was last taken at this screen
  static final int HOLD_MS = 3500, FADE_MS = 1000;
  final javax.swing.Timer heldFade = new javax.swing.Timer(80, e -> { repaint(); if (ccue.show.Clock.now() > heldUntil) ((javax.swing.Timer) e.getSource()).stop(); });
  void trackTurn() {
    Game gm = g();
    if (gm.turn() != turnSeen) {
      boolean own = ccue.show.Clock.now() - ownStepAt < 1200;
      if (!own && turnSeen >= 1 && seenSize > seenFrom && seenSize <= gm.rolls.size()) { heldFrom = Math.max(seenFrom, seenSize - 4); heldTo = seenSize; heldUntil = ccue.show.Clock.now() + HOLD_MS + FADE_MS; heldFade.restart(); }
      else heldUntil = 0;
      turnSeen = gm.turn(); turnStart.clear();
      for (Piece p : gm.pieces()) if (!p.gone && p.hex != null) turnStart.put(p.id, p.hex);
      selected = null;
    }
  }

  Color sideColor(Side s) {
    Game gm = g();
    if (gm == null) return s == Side.BOTTOM ? new Color(0x77777a) : new Color(0x7a4f33);
    return colour(gm.scenario.colour.get(s));
  }

  // ---------------------------------------------------------------- Victory Banners along the board's edge (core EdgeBanners)
  /** The banners drawn along the edges (board units), their hovers and sides, for clicks and tips. */
  final List<Rectangle2D> edgeRects = new ArrayList<>(); final List<String> edgeTips = new ArrayList<>(); final List<Side> edgeSide = new ArrayList<>();
  /**
   * Each army's banners won, in the margin between its baseline of hexes and its named band (core EdgeBanners layout, v0.134.0;
   * standard "Victory Banners along the board's edge", from CCN): a unit or leader won shows its block (with its strength,
   * EDGE_BANNER_STRENGTH), a held objective its banner with the hourglass, any other banner the army's banner. A click
   * opens that side's banner track (EdgeBanners.at, core v0.138.0); a hover says what it was won for and in which turn.
   */
  void paintEdgeBanners(Graphics2D g) {
    edgeRects.clear(); edgeTips.clear(); edgeSide.clear();
    Game gm = g(); if (gm == null || panel == null || !ViewOptions.on(Opt.EDGE_BANNERS)) return;
    double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
    for (Hex h : gm.board.allHexes()) { double y = centre(h).getY(); minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
    List<Double> topX = new ArrayList<>(), botX = new ArrayList<>();
    for (Hex h : gm.board.allHexes()) { Point2D c = centre(h); if (Math.abs(c.getY() - minY) < 1) topX.add(c.getX()); if (Math.abs(c.getY() - maxY) < 1) botX.add(c.getX()); }
    Collections.sort(topX); Collections.sort(botX);
    for (Side sd : Side.values()) {
      ccue.ui.BannerTrack.Host host = BannerTrackCcm.host(panel, sd);
      List<ccue.ui.BannerTrack.Slot> slots = new ArrayList<>(host.won()); slots.addAll(host.held());
      if (slots.isEmpty()) continue;
      boolean bottom = (sd == Side.BOTTOM) != flipped;
      double apex = bottom ? maxY + R : minY - R, edge = bottom ? boardH() - BAND : BAND;
      ccue.ui.EdgeBanners.Layout lay = ccue.ui.EdgeBanners.layout(bottom ? botX : topX, apex, edge, Math.max(gm.bannersNeeded(), slots.size()), R);
      if (lay == null) continue;
      BufferedImage vb = bannerImage(gm, sd);
      Font bf = lay.badgeFont();
      for (int i = 0; i < slots.size(); i++) {
        ccue.ui.BannerTrack.Slot s = slots.get(i);
        Rectangle2D r = lay.cell(i);
        Rectangle cell = new Rectangle((int) r.getX(), (int) r.getY(), (int) r.getWidth(), (int) r.getHeight());
        Graphics2D gi = (Graphics2D) g.create();
        gi.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (s.hourglass || s.corner) ccue.ui.EdgeBanners.objective(gi, s.art, vb, r, s.hourglass);
        else if (s.art != null) {   // a unit or leader won: its block, sitting on the cell's foot
          ccue.ui.BannerTrack.drawFit(gi, s.art, ccue.ui.BannerTrack.shrink(cell, 0.96));
          if (s.badge != null && ViewOptions.on(Opt.EDGE_BANNER_STRENGTH)) ccue.ui.BannerTrack.badge(gi, s.badge, cell, bf, !figures());   // as the board shows it (core v0.197.0)
        } else if (vb != null) ccue.ui.BannerTrack.drawFit(gi, vb, ccue.ui.BannerTrack.shrink(cell, 0.62));
        gi.dispose();
        edgeRects.add(r); edgeSide.add(sd);
        edgeTips.add(s.under == null ? s.tip : s.tip + " (" + s.under + ")");
      }
    }
  }
  /** The side whose edge banner lies under a screen point, or null. */
  Side edgeBannerAt(Point pt) { if (edgeRects.isEmpty()) return null; Point2D b = toBoard(pt.x, pt.y); int i = ccue.ui.EdgeBanners.at(edgeRects, b.getX(), b.getY()); return i < 0 ? null : edgeSide.get(i); }
  String edgeBannerTip(Point pt) { if (edgeRects.isEmpty()) return null; Point2D b = toBoard(pt.x, pt.y); int i = ccue.ui.EdgeBanners.at(edgeRects, b.getX(), b.getY()); return i < 0 ? null : edgeTips.get(i); }

  void paintBoard(Graphics2D g) {
    Game gm = g(); Board b = gm.board;
    for (Side sd : Side.values()) {   // side bands, named for the army whose baseline they border
      boolean top = (sd == Side.TOP) != flipped;
      double y = top ? 0 : boardH() - BAND;
      g.setColor(sideColor(sd)); g.fill(new Rectangle2D.Double(0, y, boardW(), BAND));
      g.setFont(new Font("Serif", Font.BOLD, 19)); g.setColor(new Color(255, 255, 255, 235));
      drawCentred(g, I18n.side(gm, sd).toUpperCase(Locale.ROOT), boardW() / 2, y + BAND / 2 + 7, 0);
    }
    BufferedImage art = boardArt();
    if (art != null) {
      AffineTransform at = new AffineTransform();
      if (flipped) { at.translate(boardW(), boardH() - BAND); at.rotate(Math.PI); } else at.translate(0, BAND);
      at.scale(ART_W * S / art.getWidth(), ART_H * S / art.getHeight());
      g.drawImage(art, at, null);
    } else {
      g.setColor(new Color(0xd8c48a)); g.fill(new Rectangle2D.Double(0, BAND, boardW(), ART_H * S));
      g.setColor(new Color(0x8a7a50)); g.setStroke(new BasicStroke(1.5f));
      for (Hex h : b.allHexes()) g.draw(hexPath(centre(h), R));
    }
    paintTerrain(g);
  }
  /** The painted board without its printed flank letters (the big L and R in the side borders, two each side; Mark,
   *  30 Dec 2026: "do without flank reminder letters"): each letter's patch of border is covered by the same border two hex
   *  rows away (the border repeats every two rows: 2 x YSTEP art pixels), so no seam shows. */
  static BufferedImage boardArt() {
    BufferedImage src = Art.get(BOARD_ART);
    if (src == null) return null;
    if (cleanFor == src) return clean;
    double k = src.getWidth() / ART_W;
    BufferedImage im = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
    Graphics2D g = im.createGraphics(); g.drawImage(src, 0, 0, null);
    int p = (int) Math.round(2 * YSTEP * k);
    int[][] boxes = { { 12, 212, 108, 314, p }, { 1700, 212, 1798, 314, p }, { 12, 1140, 108, 1242, -p }, { 1700, 1140, 1798, 1242, -p } };   // art pixels: x0, y0, x1, y1, source shift
    for (int[] b : boxes) {
      int x0 = (int) Math.round(b[0] * k), y0 = (int) Math.round(b[1] * k), x1 = (int) Math.round(b[2] * k), y1 = (int) Math.round(b[3] * k);
      g.drawImage(src.getSubimage(x0, y0 + b[4], x1 - x0, y1 - y0), x0, y0, null);
    }
    g.dispose();
    clean = im; cleanFor = src;
    return im;
  }
  private static BufferedImage clean, cleanFor;
  /** The scenario's terrain tiles over the battlefield (the painted board, or the white hexes of the setup sheet). */
  void paintTerrain(Graphics2D g) {
    Game gm = g(); Board b = gm.board;
    Scenario sc = gm.scenario;
    for (Hex h : b.allHexes()) {
      Terrain t = b.terrain(h);
      String[] rt = sc.riverTiles.get(h);
      if (rt != null) tile(g, h, rt[0] + ".png", Integer.parseInt(rt[1]));
      String[] ot = sc.tiles.get(h);
      String base = t == Terrain.BROKEN && b.blocksSight(h) ? "terrain-hill.png" : tileFor(t);   // rugged hills (117-120) keep their hill art
      if (base != null && ot == null) tile(g, h, base, 0);
      if (ot != null) tile(g, h, ot[0] + ".png", Integer.parseInt(ot[1]));
      else if (b.hasRamparts(h)) paintRampartSides(g, h);
      if (b.blocked(h) && t == Terrain.CLEAR && ot == null && rt == null) paintBlocked(g, h);   // MM01's baggage-train wall: an impassable open hex
      if (t == Terrain.WATER && ot == null) {   // JB05: the sea (no GMT tile): the hex washed blue
        Graphics2D w = (Graphics2D) g.create();
        w.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        w.setPaint(new Color(0x3d8fc4)); w.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
        w.fill(hexPath(centre(h), R * 0.98));
        w.dispose();
      }
    }
  }
  /** An open hex the scenario makes impassable (no tile of its own): shaded and hatched, so it reads as closed. */
  void paintBlocked(Graphics2D g, Hex h) {
    Path2D hp = hexPath(centre(h), R - 2);
    Shape clip = g.getClip(); Stroke st = g.getStroke();
    g.setColor(new Color(60, 40, 20, 110)); g.fill(hp);
    g.clip(hp); g.setStroke(new BasicStroke(5f)); g.setColor(new Color(40, 25, 10, 150));
    Point2D c = centre(h);
    for (double d = -2 * R; d <= 2 * R; d += 22) g.draw(new java.awt.geom.Line2D.Double(c.getX() + d - R, c.getY() + R, c.getX() + d + R, c.getY() - R));
    g.setClip(clip); g.setStroke(st);
  }
  static { ccue.ui.MarkerContrast.palette = new ccue.ui.MarkerContrast.Palette(new Color(0x2a1d0a), new Color(0, 0, 0, 100)); }   // dark brown on CCM's green and tan
  /** Each hold objective's pennant hex: the group's top-left hex. */
  Hex pennantHex(Scenario.Hold hd) {
    Hex flag = hd.hexes.get(0);
    for (Hex h : hd.hexes) { Point2D a = centre(h), b = centre(flag); if (a.getY() < b.getY() - 1 || Math.abs(a.getY() - b.getY()) <= 1 && a.getX() < b.getX()) flag = h; }
    return flag;
  }
  Set<Hex> pennantHexes() {
    Set<Hex> out = new HashSet<>();
    for (Scenario.Hold hd : g().scenario.holds) if (!hd.hexes.isEmpty()) out.add(pennantHex(hd));
    return out;
  }
  /** A Viking marker (VIK14) in the hex: a pennant on its pole in its owner's colour, worth 1. */
  void paintPennant(Graphics2D g, Hex h, Side side) {
    Game gm = g();
    Point2D p = centre(h);
    if (shared()) {   // Labels and One block: a flat 13 mm marker at the upper left, clear of the unit and its Leader (core PieceSizes, v0.195.0)
      Piece u = gm.unitAt(h);
      Point2D o = u == null && drawnLeader(h) == null ? new Point2D.Double() : places(u).marker(UPM);
      double mw = wMm(ccue.ui.PieceSizes.Kind.MARKER) * UPM, mh = mw * 96 / 88;
      Rectangle2D mr = new Rectangle2D.Double(p.getX() + o.getX() - mw / 2, p.getY() + o.getY() - mh / 2, mw, mh);
      if (tilting()) { standPennant(g, side, p.getX() + o.getX(), p.getY() + o.getY(), mw, mh); return; }   // its foot on the marker's place on the ground (core OneBlockLayout, tilted)
      g.drawImage(ccue.ui.Bevel.of(pennant(sideColor(side), false, 1)), (int) Math.round(mr.getX()), (int) Math.round(mr.getY()), (int) Math.round(mw), (int) Math.round(mh), null);   // the bevel (core Bevel; One block flat or on the tilted board, core v0.243.0)
      return;
    }
    ccue.ui.FlatBlocks.Layout lay = multi() && !tilting() ? flatLayout(gm.unitAt(h)) : null;
    if (lay != null && lay.marker != null) {   // the Blocks view: behind the blocks and the Leader (core FlatBlocks), bevelled (core Bevel)
      double mw = ccue.ui.PieceSizes.Kind.MARKER.wMm * UPM, mh = mw * 96 / 88;
      g.drawImage(ccue.ui.Bevel.of(pennant(sideColor(side), false, 1)), (int) Math.round(p.getX() + lay.marker[0] * UPM - mw / 2), (int) Math.round(p.getY() + lay.marker[1] * UPM - mh / 2), (int) Math.round(mw), (int) Math.round(mh), null);
      return;
    }
    double k = R / 40.0, x = p.getX() - R * 0.62, y = p.getY() - R * 0.85;
    if (tilting()) { standPennant(g, side, x - 2 * k + 22 * k, y - 2 * k + 48 * k, 44 * k, 48 * k); return; }   // standing where it lay: its foot at the picture's lower edge
    if (!tilting()) { g.drawImage(ccue.ui.Bevel.of(pennant(sideColor(side), false, 1)), (int) Math.round(x - 2 * k), (int) Math.round(y - 2 * k), (int) Math.round(44 * k), (int) Math.round(48 * k), null); return; }   // flat: the bevel, no shadow
    ccue.ui.MarkerContrast.draw(g, pennant(sideColor(side), false, 1), new Rectangle2D.Double(x - 2 * k, y - 2 * k, 44 * k, 48 * k));
  }
  /** The Viking marker's pennant stands up (it is not laid flat), so where it stands in front of a block of its hex it is
   *  drawn over the pieces, whole (Mark, 1 Jan 2027, 21:29, on the Blocks sheet: "this pennant marker - ie in front of
   *  block and 'flying' something (ie not laid down flat) needs to be shown in front"). Flat board, Blocks and One block. */
  /** The pennant standing upright on the tilted board, as a block stands: its foot (the pole's and the flag's lower edge)
   *  at (fx, fy) on the ground, w x h board units (coordinator, 1 Jan 2027, reading Mark's 21:29 "'flying' something (ie
   *  not laid down flat)"). g: the tilted board's upright graphics. */
  void standPennant(Graphics2D g, Side side, double fx, double fy, double w, double h) {
    Graphics2D gg = g instanceof ccue.ui.ProjectingGraphics ? ((ccue.ui.ProjectingGraphics) g).anchored(new Point2D.Double(fx, fy)) : g;
    gg.drawImage(ccue.ui.Bevel.of(pennant(sideColor(side), false, 1)), (int) Math.round(fx - w / 2), (int) Math.round(fy - h), (int) Math.round(w), (int) Math.round(h), null);
  }
  /** Tilted board: the pennants standing behind the pieces (front false) or in front of a block of their hex (true). */
  void paintStandingPennants(Graphics2D g, boolean front) {
    Game gm = g(); if (gm == null || !tilting()) return;
    for (Map.Entry<Hex, Side> e : gm.bannerMarkers().entrySet()) if (pennantInFront(e.getKey()) == front) paintPennant(g, e.getKey(), e.getValue());
  }
  boolean pennantInFront(Hex h) {
    Game gm = g(); if (gm == null) return false;
    if (labels()) return gm.unitAt(h) != null;   // Labels (core LabelLayout, v0.244.0): a standing marker stays in front of the labels, whole
    if (tilting()) {   // standing: in front where its foot is nearer the player than the block's and they overlap across
      Piece u = gm.unitAt(h); if (u == null || !shared()) return false;
      Spots sp = places(u); if (sp.marker == null) return false;
      ccue.ui.PieceSizes.Kind uk = sizeKind(u); double mw = ccue.ui.PieceSizes.Kind.MARKER.wMm, uFoot = sp.unit.getY() + uk.oneH() / 2;
      return sp.marker.getY() > uFoot && Math.abs(sp.marker.getX() - sp.unit.getX() - uk.oneD() / 2) < mw / 2 + uk.oneW() / 2 + uk.oneD() / 2;
    }
    Piece u = gm.unitAt(h); if (u == null) return false;
    double mw = ccue.ui.PieceSizes.Kind.MARKER.wMm, mh = mw * 96 / 88, mx, my; List<double[]> boxes = new ArrayList<>();   // mm: centre x, y, half w, half h
    if (multi()) {
      ccue.ui.FlatBlocks.Layout lay = flatLayout(u); if (lay == null || lay.marker == null) return false;
      BufferedImage im = relabelled(art(u), sizeKind(u)); double sc = blockScale(u, im), bw = im.getWidth() * sc / UPM / 2, bh = im.getHeight() * sc / UPM / 2;
      for (double[] b : lay.blocks) boxes.add(new double[] { b[0], b[1], bw, bh });
      mx = lay.marker[0]; my = lay.marker[1];
    } else if (shared()) {
      Spots sp = places(u); if (sp.marker == null) return false;
      ccue.ui.PieceSizes.Kind uk = sizeKind(u); double dep = uk.oneD();
      boxes.add(new double[] { sp.unit.getX() + dep / 2, sp.unit.getY() - dep / 2, uk.oneW() / 2 + dep / 2, uk.oneH() / 2 + dep / 2 });
      mx = sp.marker.getX(); my = sp.marker.getY();
    } else return false;
    for (double[] b : boxes)   // overlapping a block that stands behind it (the block's centre higher up the board)
      if (Math.abs(mx - b[0]) < mw / 2 + b[2] && Math.abs(my - b[1]) < mh / 2 + b[3] && my > b[1]) return true;
    return false;
  }
  /** The Viking markers standing in front of a block, over the pieces. */
  void paintFrontPennants(Graphics2D g) {
    Game gm = g(); if (gm == null) return;
    for (Map.Entry<Hex, Side> e : gm.bannerMarkers().entrySet()) if (pennantInFront(e.getKey())) paintPennant(g, e.getKey(), e.getValue());
  }
  /** Hold objectives (a group of hexes worth banners at the start of a turn): each hex ringed (under the highlights), and
   *  on the group's top-left hex a pennant in the holder's colour with the banners it is worth, pale while nobody holds
   *  it, drawn over the highlights with core MarkerContrast's outline and shadow. Before the battle begins the holder is
   *  the set-up's (core standard "The set-up shows the banners held at the start"). */
  void paintHoldObjectives(Graphics2D g, boolean pennants) {
    Game gm = g(); Scenario sc = gm.scenario;
    if (pennants) for (Map.Entry<Hex, Side> e : gm.bannerMarkers().entrySet()) {   // VIK14: a Viking marker, a pennant in its owner's colour worth 1
      if (tilting() || pennantInFront(e.getKey())) continue;   // drawn over the pieces (paintFrontPennants); tilted: standing (paintStandingPennants)
      paintPennant(g, e.getKey(), e.getValue());
    }
    if (sc.holds.isEmpty()) return;
    Map<Integer, Side> held = gm.heldView();
    for (int i = 0; i < sc.holds.size(); i++) {
      Scenario.Hold hd = sc.holds.get(i); if (hd.hexes.isEmpty()) continue;
      Side by = held.get(i);
      Color col = by == null ? new Color(0xe8dcb0) : sideColor(by);
      if (!pennants) {
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {14f, 10f}, 0f));
        for (Hex h : hd.hexes) { g.setColor(new Color(0, 0, 0, 120)); g.draw(hexPath(centre(h), R - 5)); g.setColor(col); g.draw(hexPath(centre(h), R - 7)); }
        continue;
      }
      // no pennant on the objective's hex: the dashed outline in the holder's colour, the army bar's objective icons
      // and the hex's hover already say it (Mark, 30 Dec 2026: "this flag icon is redunant")
    }
  }
  final Map<String, BufferedImage> pennants = new HashMap<>();
  /** The pennant (pole and swallow-tailed flag with the banners it is worth), drawn at 2x for sharp scaling. */
  BufferedImage pennant(Color col, boolean pale, int banners) {
    return pennants.computeIfAbsent(col.getRGB() + ":" + pale + ":" + banners, key -> {
      int W = 88, H = 96; double k = 2;
      BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = im.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      double x = 2 * k, y = 2 * k;
      g.setStroke(new BasicStroke((float) (2.5 * k))); g.setColor(new Color(0x3a2a14)); g.draw(new Line2D.Double(x, y, x, y + 44 * k));
      Path2D.Double f = new Path2D.Double();
      f.moveTo(x, y); f.lineTo(x + 40 * k, y + 2 * k); f.lineTo(x + 31 * k, y + 13 * k); f.lineTo(x + 40 * k, y + 24 * k); f.lineTo(x, y + 24 * k); f.closePath();
      g.setColor(col); g.fill(f); g.setColor(new Color(0, 0, 0, 170)); g.setStroke(new BasicStroke((float) (1.5 * k))); g.draw(f);
      g.setFont(new Font("SansSerif", Font.BOLD, (int) Math.round(17 * k))); g.setColor(pale ? new Color(0x3a2a14) : Color.WHITE);
      drawCentred(g, String.valueOf(banners), x + 15 * k, y + 19 * k, 0);
      g.dispose();
      return im;
    });
  }
  /** A terrain tile (130 × 150, pointy-topped) on a hex, turned k × 60° clockwise (half a turn more on a turned board). */
  void tile(Graphics2D g, Hex h, String file, int k) {
    BufferedImage im = Art.get(file);
    if (im == null) im = Art.get(file.replace('_', ' '));   // scenario names carry '_' for spaces ("Rampart_Inner")
    if (im == null) return;
    Point2D p = centre(h);
    Graphics2D g2 = (Graphics2D) g.create();
    int rot = Math.floorMod(k + (flipped ? 3 : 0), 6);
    if (rot != 0) g2.rotate(rot * Math.PI / 3, p.getX(), p.getY());
    double w = SQ3 * R * 1.005, hh = 2 * R * 1.005;   // the art's hex is a hair smaller than the board's
    if (im.getWidth() != 130) { w = im.getWidth() * S; hh = im.getHeight() * S; }   // laager, baggage: a block on the hex
    g2.drawImage(im, (int) Math.round(p.getX() - w / 2), (int) Math.round(p.getY() - hh / 2), (int) Math.round(w), (int) Math.round(hh), null);
    g2.dispose();
  }
  static String tileFor(Terrain t) {
    switch (t) {
      case HILL: return "terrain-hill.png"; case FOREST: return "terrain-forest.png"; case BROKEN: return "terrain-brokenground.png"; case MARSH: return "terrain-marsh.png";
      case CAMP: return "terrain-camp.png"; case RIVER: return "terrain-river.png"; case FORDABLE_RIVER: return "terrain-river-fordable.png"; case BRIDGE: return "terrain-bridge.png";
      case CITY_WALL: return "terrain-citywalls.png"; case CITY_GATE: return "terrain-citygate.png";
      default: return null;
    }
  }
  /** Ramparts without a tile of their own: an earth bank along each fortified hexside. */
  void paintRampartSides(Graphics2D g, Hex h) {
    Board b = g().board; Point2D p = centre(h);
    for (Hex n : b.ramparts(h)) {
      Point2D q = centre(n);
      double a = Math.atan2(q.getY() - p.getY(), q.getX() - p.getX()), rr = R - 8;
      Point2D c1 = new Point2D.Double(p.getX() + rr * Math.cos(a - Math.PI / 6), p.getY() + rr * Math.sin(a - Math.PI / 6));
      Point2D c2 = new Point2D.Double(p.getX() + rr * Math.cos(a + Math.PI / 6), p.getY() + rr * Math.sin(a + Math.PI / 6));
      g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.setColor(new Color(110, 60, 30, 230)); g.draw(new Line2D.Double(c1, c2));
      g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.setColor(new Color(176, 120, 70)); g.draw(new Line2D.Double(c1, c2));
    }
  }

  /** Place names, drawn above the pieces along the hex's lower edge. */
  void paintLabels(Graphics2D g) {
    if (!ViewOptions.on(Opt.PLACE_LABELS)) return;
    Game gm = g(); Board b = gm.board;
    g.setFont(new Font("Serif", Font.BOLD | Font.ITALIC, 14)); g.setColor(new Color(0x2a1d0a));
    for (Hex h : b.allHexes()) {
      String l = b.label(h); if (l == null || l.isEmpty()) continue;
      Point2D p = centre(h);
      drawCentred(g, I18n.text().scenarioText(gm, "label." + h, l), p.getX(), p.getY() + R * 0.92, 3);
    }
  }

  void paintHighlights(Graphics2D g) {
    List<Hex> tour = panel == null ? Collections.emptyList() : panel.tourHexes();
    if (!tour.isEmpty()) {
      for (Hex h : tour) {
        Path2D hp = hexPath(centre(h), R - 3);
        ccue.ui.TourHighlight.light(g, hp);   // the tour's medium blue (core TourHighlight)
      }
      return;
    }
    Decision d = g().decision(); if (d == null) return;
    boolean mine = c.canAct(d.side);
    Color col = null;
    List<Hex> hs = new ArrayList<>();
    if ((d.kind == Kind.MOVE) && selected != null && mine) { hs.addAll(recallMode ? g().recallDestinations(g().piece(selected)).keySet() : g().destinations(g().piece(selected)).keySet()); col = recallMode ? new Color(90, 150, 230, 120) : new Color(80, 200, 90, 110); }
    else if (d.kind == Kind.END_ACTIONS && selected != null && mine) { hs.addAll(g().leaderMoves(g().piece(selected)).keySet()); col = new Color(80, 200, 90, 110); }
    else if (d.kind == Kind.COMBAT && selected != null && mine) { hs.addAll(g().targets(g().piece(selected))); col = new Color(230, 60, 40, 120); }
    else if (!d.hexes.isEmpty() && mine) {
      hs.addAll(d.hexes);
      col = d.kind == Kind.RETREAT || d.kind == Kind.EVADE || d.kind == Kind.LEADER_RETREAT ? new Color(255, 160, 40, 130) : d.kind == Kind.BONUS_ATTACK ? new Color(230, 60, 40, 120) : new Color(80, 200, 90, 110);
    }
    Set<Hex> marked = pennantHexes();
    if (col != null) for (Hex h : hs) {
      Path2D hp = hexPath(centre(h), R - 3);
      if (marked.contains(h)) { ccue.ui.MarkerContrast.ring(g, hp, new Color(col.getRed(), col.getGreen(), col.getBlue()), 9f); continue; }   // a ring, so the marker reads
      g.setColor(col); g.fill(hp);
      g.setColor(col.darker()); g.setStroke(new BasicStroke(3f)); g.draw(hp);
    }
    if (d.subject > 0) {   // the unit the decision is about (the retreating unit, the defender…)
      Piece s = g().piece(d.subject);
      if (s.hex != null) { g.setColor(new Color(255, 230, 90, 220)); g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 10, 6 }, 0)); g.draw(hexPath(centre(s.hex), R - 5)); }
    }
    if (hover != null) { g.setColor(new Color(255, 255, 255, 120)); g.setStroke(new BasicStroke(3f)); g.draw(hexPath(centre(hover), R - 2)); }
  }

  void paintArrows(Graphics2D g) {
    Game gm = g();
    for (Piece p : gm.pieces()) {
      Hex s = turnStart.get(p.id);
      if (p.gone || p.hex == null || s == null || s.equals(p.hex) || p.side != gm.active() || moving.containsKey(p.id)) continue;
      if (p.isLeader() && gm.unitAt(p.hex) != null && s.equals(turnStart.get(gm.unitAt(p.hex).id))) continue;
      Color sc = sideColor(p.side), col = new Color(sc.getRed(), sc.getGreen(), sc.getBlue(), 90);
      List<Hex> way = arrowWay(gm, p, s);
      if (way == null) { drawArrow(g, centre(s), centre(p.hex), col, 5); continue; }
      drawRoute(g, way, col, 5);
    }
  }
  /** The way a piece went this turn from where it started, as the engine recorded it (the legal route of each move, then
   *  any retreat; core standard "Moves along a legal route"), or null when the record does not join start to end. */
  static List<Hex> arrowWay(Game gm, Piece p, Hex start) { return arrowWay(gm, p, start, false); }
  /** {@code last}: from the last time the piece was at start (an animation of its latest step), not the first. */
  static List<Hex> arrowWay(Game gm, Piece p, Hex start, boolean last) {
    List<Hex> r = gm.route(p.id);
    if (r == null || r.size() < 2 || !r.get(r.size() - 1).equals(p.hex)) return null;
    int i = last ? r.lastIndexOf(start) : r.indexOf(start);
    return i < 0 ? null : r.subList(i, r.size());
  }
  /** An arrow through each hex of a route, its head on the last. */
  void drawRoute(Graphics2D g, List<Hex> way, Color col, float w) {
    if (way.size() == 2) { drawArrow(g, centre(way.get(0)), centre(way.get(1)), col, w); return; }
    Path2D line = new Path2D.Double();
    Point2D a = centre(way.get(0)), b = centre(way.get(1));
    double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), len = Math.hypot(dx, dy);
    line.moveTo(a.getX() + dx / len * 20, a.getY() + dy / len * 20);
    for (int i = 1; i < way.size() - 1; i++) { Point2D q = centre(way.get(i)); line.lineTo(q.getX(), q.getY()); }
    g.setColor(col); g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(line);
    drawArrow(g, centre(way.get(way.size() - 2)), centre(way.get(way.size() - 1)), col, w, true);
  }
  static void drawArrow(Graphics2D g, Point2D a, Point2D b, Color col, float w) { drawArrow(g, a, b, col, w, false); }
  /** An arrow from a to b; {@code joined}: its line starts at a itself (the last leg of a route). */
  static void drawArrow(Graphics2D g, Point2D a, Point2D b, Color col, float w, boolean joined) {
    double dx = b.getX() - a.getX(), dy = b.getY() - a.getY(), len = Math.hypot(dx, dy);
    if (len < 1) return;
    double ux = dx / len, uy = dy / len, end = len - 34;
    double bx = a.getX() + ux * end, by = a.getY() + uy * end;
    g.setColor(col); g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    double st = joined ? 0 : 20;
    g.draw(new Line2D.Double(a.getX() + ux * st, a.getY() + uy * st, bx - ux * 10, by - uy * 10));
    Path2D head = new Path2D.Double();
    double hs = Math.max(6, w * 1.6);
    head.moveTo(bx + ux * hs, by + uy * hs); head.lineTo(bx - ux * hs - uy * hs, by - uy * hs + ux * hs); head.lineTo(bx - ux * hs + uy * hs, by - uy * hs - ux * hs); head.closePath();
    g.fill(head);
  }

  // ---------------------------------------------------------------- blocks

  /** The block picture of a piece (its sticker on a block of its army's colour). */
  static BufferedImage art(Piece p) { BufferedImage im = Art.get(p.art + ".png"); return im; }
  /** Blocks drawn for a unit: one, with its strength shown by the 2.2.0 module's number marker (Mark, 18 Nov 2026: the
   *  VASSAL module's own presentation and tokens). */
  static int shownBlocks(Piece u) { return ViewOptions.pieces() == ViewOptions.Pieces.BLOCKS ? Math.max(1, Math.min(u.blocks, 6)) : 1; }
  /** A block for each block of strength: one fixed size whatever the unit, about a third of the hex across as on the GMT
   *  board (core "True-scale blocks"), arranged to fit the hex, never shrunk (as CCN). */
  static final double MULTI_BLOCK = R * 0.60;
  /** Block places for 1 to 6 blocks (fractions of R), back row first (CCN's formations). */
  static final double[][][] FORM = {
    {}, { {0, 0} }, { {-.25, 0}, {.25, 0} }, { {0, -.24}, {-.27, .16}, {.27, .16} }, { {-.25, -.22}, {.25, -.22}, {-.25, .18}, {.25, .18} },
    { {-.25, -.24}, {.25, -.24}, {-.42, .17}, {0, .17}, {.42, .17} }, { {-.42, -.24}, {0, -.24}, {.42, -.24}, {-.42, .17}, {0, .17}, {.42, .17} } };
  static boolean multi() { return ViewOptions.pieces() == ViewOptions.Pieces.BLOCKS; }
  static boolean labels() { return ViewOptions.pieces() == ViewOptions.Pieces.LABELS; }
  /** The width (board units) a full-size Leader block is drawn at: a unit's block in the style shown. */
  static double fullBlockW() { return labels() ? R * 1.05 : LEADER_MM * UPM / FACE_SHARE; }
  /** True size (core TrueSize; Mark, 30 Dec 2026, "Make blocks true size in all four games?": "Yes, all three games"):
   *  every block at its printed face against the 54 mm GMT hex, the same whatever the unit's size, a bigger unit arranged
   *  to fit the hex, never shrunk. Medieval's blocks (commandsandcolors.net box contents): foot 16 mm, mounted 21 mm,
   *  Leader 21 x 26 mm. */
  static final double FOOT_MM = 16, MOUNTED_MM = 21, LEADER_MM = 21;
  static final double UPM = ccue.ui.TrueSize.unitsPerMm(R, ccue.ui.TrueSize.GMT_HEX_MM);
  /** The block's face in its sticker picture: 88 of 100 px, the rest its top and side as the classic art draws them. */
  static final double FACE_SHARE = 0.88;
  /** A unit's block face across, mm. */
  static double faceMm(Piece u) { return u.isLeader() ? LEADER_MM : u.kind == null || u.kind.foot ? FOOT_MM : MOUNTED_MM; }
  /** A Leader block's scale: full size (Opt.LEADER_BLOCKS) or the 2.2 module's smaller block. */
  static double leaderScale(BufferedImage im, boolean attached) {
    if (ViewOptions.on(Opt.LEADER_BLOCKS) && labels()) return fullBlockW() * (attached ? 0.92 : 1.0) / (im == null ? 57 : im.getWidth());
    return attached ? LEADER_ATTACHED : LEADER_ALONE;
  }
  /** Two files side by side: not with one block drawn. */
  static boolean twoUp(Piece u) { return false; }
  static final double FILE_DX = 0.27, FILE_DY = 0.21, TWO_UP_GAP = 0.98;
  /** The size (board units) a unit's blocks are drawn at: the art's own proportions, smaller if the formation would
   *  not fit the hex. */
  static double blockScale(Piece u, BufferedImage im) {
    if (shared() && !labels()) return ccue.ui.PieceSizes.scale(sizeKind(u), true, im.getWidth() * FACE_SHARE, UPM, 1.0);   // One block: shared size
    return ccue.ui.TrueSize.scale(faceMm(u), im.getWidth() * FACE_SHARE, UPM, 1.0);   // true size, never shrunk to fit
  }
  /** Block centres (board units, from the hex centre), back block first. */
  static double[][] formation(Piece u, double bw, double bh) {
    int n = shownBlocks(u);
    if (multi()) return flatForm(n, u.kind == null || u.kind.foot, bw, bh);   // Napoleonics' flat blocks (Mark, 30 Dec 2026)
    double dx = bw * FILE_DX, dy = bh * FILE_DY;
    if (twoUp(u)) {
      int deep = (n + 1) / 2; double gap = bw * TWO_UP_GAP;
      double cx = (gap + (deep - 1) * dx) / 2, cy = -(deep - 1) * dy / 2;
      List<double[]> l = new ArrayList<>();
      for (int k = deep - 1; k >= 0; k--) for (int col = 0; col < 2; col++) { int idx = k * 2 + col; if (idx >= n) continue; l.add(new double[] { col * gap + k * dx - cx, -k * dy - cy }); }
      return l.toArray(new double[0][]);
    }
    double[][] f = new double[n][];
    for (int i = 0; i < n; i++) { int j = n - 1 - i; f[i] = new double[] { (j - (n - 1) / 2.0) * dx, -(j - (n - 1) / 2.0) * dy }; }
    return f;
  }
  /**
   * The flat blocks view laid out as Napoleonics (Mark, 30 Dec 2026, on Medieval's four-block foot: "doesn't look very
   * much like the CCN layout"; block spacing is core, the same as Napoleonics, his 11:51 ruling): foot two up, two files
   * side by side with the left block's side face and 2.5 mm of open ground between them; mounted in one file; each block
   * stands its thickness and 2 mm behind the one in front, up and to the right in the art's 30 degree projection, up to
   * 2.2 times that while every block stays 1 mm inside the hex, never closer and never shrunk (CCN's twoUpForm,
   * fileForm and stagger). Centres in board units from the hex centre, back block first.
   */
  /** A row's step back in the flat blocks view, as a share of the block's face: the mounted file's 7 and 8 mm of 21. */
  static final double STEP_X = 7.0 / 21, STEP_Y = 8.0 / 21;
  static double[][] flatForm(int n, boolean twoUp, double bw, double bh) {
    n = Math.max(1, Math.min(n, 6));
    if (n == 1) return new double[][] { { 0, 0 } };
    double face = bw * FACE_SHARE;
    // each row back steps as a mounted file with its Leader does (core StandingBlocks.mountedFile: 7 mm right, 8 mm back
    // for a 21 mm block), in proportion to the face, so every block's shadow falls on open ground before the one behind
    // (Mark, 30 Dec 2026: "compare the spacing and shadowfall ... use the cavalry as the model and adjust the foot one")
    double sx = face * STEP_X, sy = face * STEP_Y;
    double gap = bw + 2.5 * UPM;   // centre to centre: face, side face, 2.5 mm
    double rr = R - 1 * UPM / Math.cos(Math.PI / 6), half = rr * Math.cos(Math.PI / 6);
    double[][] best = flatForm(n, twoUp, sx * 0.5, sy * 0.5, gap);
    for (double k = 1; k > 0.5; k -= 0.05) {
      double[][] f = flatForm(n, twoUp, sx * k, sy * k, gap);
      for (int t = 0; t <= 12; t++) {   // centred, else moved a little along the file's own slant (down-left/up-right) to fit
        double ox = (t % 2 == 0 ? 1 : -1) * ((t + 1) / 2) * 0.5 * UPM * STEP_X / Math.hypot(STEP_X, STEP_Y), oy = -ox * STEP_Y / STEP_X;
        boolean in = true;
        for (double[] o : f) for (int cx = 0; cx < 2 && in; cx++) for (int cy = 0; cy < 2 && in; cy++) {
          double x = o[0] + ox + (cx == 0 ? -bw / 2 : bw / 2), y = o[1] + oy + (cy == 0 ? -bh / 2 : bh / 2);
          in = Math.abs(x) <= half && Math.abs(x) / Math.sqrt(3) + Math.abs(y) <= rr;
        }
        if (in) { for (double[] o : f) { o[0] += ox; o[1] += oy; } return f; }
      }
    }
    return best;
  }
  static double[][] flatForm(int n, boolean twoUp, double dx, double dy, double gap) {
    List<double[]> l = new ArrayList<>();
    if (twoUp) {
      int deep = (n + 1) / 2; double cx = (gap + (deep - 1) * dx) / 2, cy = -(deep - 1) * dy / 2;
      for (int r = deep - 1; r >= 0; r--) for (int c = 0; c < 2; c++) { int idx = r * 2 + c; if (idx < n) l.add(new double[] { c * gap + r * dx - cx, -r * dy - cy }); }
    } else for (int i = 0; i < n; i++) { int j = n - 1 - i; l.add(new double[] { (j - (n - 1) / 2.0) * dx, -(j - (n - 1) / 2.0) * dy }); }
    return l.toArray(new double[0][]);
  }
  /** Where an attached leader stands (offset from the hex centre): tucked in behind the unit, its top showing. */
  Point2D leaderOffset(Piece u) {
    BufferedImage im = art(u);
    if (im == null) return new Point2D.Double(-R * 0.45, -R * 0.42);
    if (multi()) return new Point2D.Double(-R * 0.50, -R * 0.52);   // behind the back row, at its left (as CCN)
    if (labels()) return new Point2D.Double(-R * 0.50, -R * 0.55);
    double sc = blockScale(u, im), iw = im.getWidth() * sc, ih = im.getHeight() * sc;
    int n = shownBlocks(u);
    double dx = iw * FILE_DX, dy = ih * FILE_DY;
    if (ViewOptions.on(Opt.LEADER_BLOCKS)) return new Point2D.Double(-iw * 0.40, -ih * 0.42);   // a full-size Leader block, its top left showing behind the unit
    if (twoUp(u)) {
      int deep = (n + 1) / 2; double gap = iw * TWO_UP_GAP, cx = (gap + (deep - 1) * dx) / 2, cy = -(deep - 1) * dy / 2;
      return new Point2D.Double(deep * dx - cx - iw * 0.35, -deep * dy - cy - ih * 0.30);
    }
    return new Point2D.Double(-(n - 1) / 2.0 * dx - iw * 0.30, -(n - 1) / 2.0 * dy - ih * 0.46);
  }
  /** A foot unit's Leader in the flat blocks view stands behind its two files: his staff hidden by the back row, his head
   *  fully above it and his name to the side (Mark, 30 Dec 2026, picking "Behind, head above": "go proposed"; no room
   *  beside two files inside the hex). */
  boolean leaderBehind(Piece l, Piece u) { return multi() && u != null && (u.kind == null || u.kind.foot) && standard(l, u); }
  Point2D leaderSpot(Point2D p, Piece u) {
    if (u == null) {   // a Leader alone: One block stands him where core OneBlockLayout says (tilted: no further forward than a mounted block, core v0.243.4)
      if (!shared()) return p;
      ccue.ui.OneBlockLayout.Mix lm = new ccue.ui.OneBlockLayout.Mix(null, true, ccue.ui.OneBlockLayout.Marker.NONE, false, false, tilting());
      ccue.ui.OneBlockLayout.Places lp = labels() ? ccue.ui.LabelLayout.get(lm) : ccue.ui.OneBlockLayout.get(lm);   // Labels: core LabelLayout (v0.244.0)
      if (lp == null || lp.leader == null) return p;
      Point2D f = face(lp.leader, tilting() ? ccue.ui.PieceSizes.Kind.LEADER.oneH() : 0);
      return new Point2D.Double(p.getX() + f.getX() * UPM, p.getY() + f.getY() * UPM);
    }
    if (shared() && !standingNow) { Point2D o = places(u).leader(UPM); return new Point2D.Double(p.getX() + o.getX(), p.getY() + o.getY()); }   // behind his unit, upper right (core v0.195.0)
    if (leaderBlock() && art(u) != null) return multiLeaderAt(p, u);
    if (standards() && art(u) != null && multi() && (u.kind == null || u.kind.foot)) {   // behind the back row, the medal above it
      BufferedImage im = art(u); double sc = blockScale(u, im), bw = im.getWidth() * sc, bh = im.getHeight() * sc;
      double minX = 1e9, minY = 1e9;
      for (double[] o : formation(u, bw, bh)) { minX = Math.min(minX, o[0] - bw / 2); minY = Math.min(minY, o[1] - bh / 2); }
      Piece l = drawnLeader(u.hex); double dia = standardDia(l != null && art(l) != null ? art(l) : im, true);
      return new Point2D.Double(p.getX() + minX + bw * 0.45, p.getY() + minY - dia / 2 - 2);
    }
    if (figures() && art(u) != null) return new Point2D.Double(p.getX(), p.getY() - R * 0.58);   // figures: his standard in the centre, at the hex's apex behind his unit (as CCA; Mark, 30 Dec 2026: "centre for figures (in the apex)")
    if (standards() && art(u) != null) return new Point2D.Double(p.getX() - R * 0.58, p.getY() - R * 0.50);   // his standard above the unit, to the left (CCA UE)
    Point2D o = leaderOffset(u);
    return new Point2D.Double(p.getX() + o.getX(), p.getY() + o.getY());
  }
  static final double LEADER_ATTACHED = 0.85, LEADER_ALONE = 1.05;
  /** Multi-block: the point is on the part of the Leader's block that shows behind his unit's blocks. */
  boolean multiLeaderShows(Piece u, Point2D hex, Point2D b) {
    ccue.ui.PieceSizes.Kind lk = ccue.ui.PieceSizes.Kind.LEADER;
    Point2D lc = leaderSpot(hex, u);
    if (Math.abs(b.getX() - lc.getX()) > lk.wMm * UPM / 2 || Math.abs(b.getY() - lc.getY()) > lk.hMm * UPM / 2) return false;
    BufferedImage im = relabelled(art(u), sizeKind(u)); if (im == null) return true;
    double sc = blockScale(u, im), bw = im.getWidth() * sc, bh = im.getHeight() * sc;
    Point2D sh = multiUnitShift(u);
    for (double[] o : multiForm(u, bw, bh)) if (Math.abs(b.getX() - hex.getX() - sh.getX() - o[0]) <= bw / 2 && Math.abs(b.getY() - hex.getY() - sh.getY() - o[1]) <= bh / 2) return false;
    return true;
  }
  /** Labels and One block: the point is on the part of the Leader's tall block that shows behind his unit. */
  boolean leaderShows(Piece u, Point2D hex, Point2D b) {
    ccue.ui.PieceSizes.Kind lk = ccue.ui.PieceSizes.Kind.LEADER, uk = sizeKind(u);
    Point2D lc = leaderSpot(hex, u), uc = sharedUnitAt(u, hex);
    double lw = wMm(lk) * UPM / 2, lh = hMm(lk) * UPM / 2, uw = wMm(uk) * UPM / 2, uh = hMm(uk) * UPM / 2;
    if (!labels()) { lc = oneGround(lc, lh * 2, hex); uc = oneGround(uc, uh * 2, hex); }   // as drawn (tilted: standing on the ground)
    boolean onL = Math.abs(b.getX() - lc.getX()) <= lw && Math.abs(b.getY() - lc.getY()) <= lh;
    boolean onU = Math.abs(b.getX() - uc.getX()) <= uw && Math.abs(b.getY() - uc.getY()) <= uh;
    return onL && !onU;
  }
  /** The hex of an attached leader whose block is under the point, or null. */
  Hex leaderHexAt(Point pt) {
    for (Piece l : g().pieces()) {
      if (!l.isLeader() || l.gone || l.hex == null) continue;
      Piece u = g().unitAt(l.hex); if (u == null) continue;
      Point2D c0 = leaderSpot(centre(l.hex), u);
      Point2D b0 = toBoardUpright(pt.x, pt.y, centre(l.hex)); double x = b0.getX(), y = b0.getY();
      BufferedImage im = art(l); double half = (im == null ? 57 : im.getWidth()) * leaderScale(im, true) / 2;
      if (shared()) { if (leaderShows(u, centre(l.hex), b0)) return l.hex; continue; }
      if (leaderBlock() && !tilting()) { if (multiLeaderShows(u, centre(l.hex), b0)) return l.hex; continue; }
      if (standard(l, u)) { if (b0.distance(c0) < half * 1.25) return l.hex; continue; }   // figures: the whole standard shows
      if (Math.abs(x - c0.getX()) < half && y > c0.getY() - half && y < c0.getY() - half * 0.1) return l.hex;   // the leader's visible top only: the rest is the unit
    }
    return null;
  }
  /** True when a click lands on the attached leader's block rather than the unit. */
  boolean onLeader(Hex h, MouseEvent e) {
    Piece u = g().unitAt(h), l = g().leaderAt(h);
    if (l == null) return false;
    if (u == null) return true;
    if (!hit.isEmpty()) { Piece hp = pieceHit(e.getPoint()); return hp != null && hp.id == l.id; }   // the Leader drawn on top at the click (core PieceHit)
    Point2D c0 = leaderSpot(centre(h), u);
    BufferedImage im = art(l); double half = (im == null ? 57 : im.getWidth()) * leaderScale(im, true) / 2 + 3;
    Point2D b0 = toBoardUpright(e.getX(), e.getY(), centre(h)); double x = b0.getX(), y = b0.getY();
    if (shared()) return leaderShows(u, centre(h), b0);
    if (leaderBlock() && !tilting()) return multiLeaderShows(u, centre(h), b0);
    if (standard(l, u)) return b0.distance(c0) < half * 1.25;   // figures: the whole standard shows
    return Math.abs(x - c0.getX()) < half && y > c0.getY() - half && y < c0.getY() - half * 0.1;
  }

  /** What a click on the board means, from what was drawn at the last live paint (core PieceHit, v0.251.0/.1; Mark, 2 Jan
   *  2027: "by which drawn layer occurs first (highest) at the click point"). */
  final ccue.ui.PieceHit hit = new ccue.ui.PieceHit(3);
  /** Set only while the live board is painted: the inverse of the component's own transform (HiDPI), so outlines are kept
   *  in the coordinates clicks come in. Null for photos, films and previews. */
  private AffineTransform hitBase;
  /** The piece drawn at a point at the last live paint, or null (none there, or before the first paint). */
  Piece pieceHit(Point pt) {
    if (hit.isEmpty() || g() == null) return null;
    int id = hit.at(pt.x, pt.y); if (id < 0) return null;
    Piece p; try { p = g().piece(id); } catch (RuntimeException ex) { return null; }   // gone since the paint
    return p == null || p.gone || p.hex == null ? null : p;
  }
  private AffineTransform clickTransform(Graphics2D g) { AffineTransform t = new AffineTransform(hitBase); t.concatenate(g.getTransform()); return t; }
  private ccue.ui.PieceHit.Role hitRole(Piece p) { return p.isLeader() ? ccue.ui.PieceHit.Role.LEADER : p.kind != null && p.kind.wagon() ? ccue.ui.PieceHit.Role.OTHER : ccue.ui.PieceHit.Role.UNIT; }
  /** A piece drawn as a shape (a block, a label, a standard): the shape itself counts for clicks. */
  void noteShape(Graphics2D g, Piece p, Shape drawn) { if (hitBase != null && g != null && p != null && drawn != null) hit.add(p.id, hitRole(p), clickTransform(g).createTransformedShape(drawn)); }
  /** A piece drawn as a picture at (x, y), w by h (as drawImage): only its drawn pixels count (core PieceHit.addImage). */
  void noteArt(Graphics2D g, Piece p, BufferedImage im, double x, double y, double w, double h) {
    if (hitBase == null || g == null || p == null) return;
    if (im == null) { noteShape(g, p, new Rectangle2D.Double(x, y, w, h)); return; }
    AffineTransform t = clickTransform(g); t.translate(x, y); t.scale(w / im.getWidth(), h / im.getHeight());
    hit.addImage(p.id, hitRole(p), im, t);
  }
  /** A picture drawn through an image transform (drawImage(im, at, null)). */
  void noteArt(Graphics2D g, Piece p, BufferedImage im, AffineTransform at) {
    if (hitBase == null || g == null || p == null || im == null) return;
    AffineTransform t = clickTransform(g); t.concatenate(at); hit.addImage(p.id, hitRole(p), im, t);
  }
  /** A block as paintBlockFace draws it: its face (x, y, w, h) with the top and right side dep deep. */
  static Shape blockShape(double x, double y, double w, double h, double dep) {
    Path2D b = new Path2D.Double(); b.moveTo(x, y); b.lineTo(x + dep, y - dep); b.lineTo(x + w + dep, y - dep); b.lineTo(x + w + dep, y + h - dep); b.lineTo(x + w, y + h); b.lineTo(x, y + h); b.closePath();
    return b;
  }
  /** A Leader's standard as core LeaderMark.standard draws it (medal, staff, crossbar and ribbons; not its shadows). */
  static Shape standardShape(double x, double y, double dia, double staff) {
    double r = dia / 2, sw = Math.max(1.6, dia * 0.07), bar = dia * 0.62, by = y + r + dia * 0.12;
    Area a = new Area(new Ellipse2D.Double(x - r, y - r, dia, dia));
    a.add(new Area(new Rectangle2D.Double(x - sw * 0.9, y, sw * 1.8, r + staff + sw * 0.6)));
    a.add(new Area(new Rectangle2D.Double(x - bar / 2, by - sw * 0.7, bar, dia * 0.55 + sw * 0.7)));
    return a;
  }

  /** Wars of the Roses: the Royalty marker (King Henry VI, Queen Margaret) laid flat on the board in the lower left of
   *  his hex, wholly inside it, about the size of a Napoleonics square marker (Mark, 30 Dec 2026: "too big (x2 ?) and should
   *  be entirely within the hex ... sized and displayed much like a square marker in CCN"). Like the square marker it is
   *  drawn over the blocks' edge so it always shows; tilted it lies in the board's perspective. */
  static final double ROYAL_SHARE = 44.0 / 75;
  void paintRoyalMarkers(Graphics2D g) {
    Game gm = g(); BufferedImage im = Art.get("King.png");
    if (gm == null || im == null) return;
    for (Piece k : gm.pieces()) {
      if (k.gone || k.hex == null || !(k.royal || k.queen)) continue;
      Point2D c = movingAt(k.id); if (c == null) c = centre(k.hex);
      // the size of Napoleonics' square marker against its hex (44 on a hex of radius 75), at the hex's front apex as
      // Napoleonics lays its Mother Russia counter, wholly inside the hex (Mark, 31 Dec 2026)
      double box = R * ROYAL_SHARE, w = box, h = box * im.getHeight() / Math.max(1, im.getWidth());
      if (h > box) { w = box * box / h; h = box; }
      double cy = R - box / 2 - box / 2 / Math.sqrt(3) - 2;   // the box's lower corners on the hex's two lower sides
      double x = c.getX() - w / 2, y = c.getY() + cy - h / 2;
      Graphics2D gg = (Graphics2D) g.create();
      gg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      if (tilting()) {   // the tilted board keeps its shadow (under review)
        gg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
        gg.drawImage(shadowOf(im), (int) Math.round(x + 2.5), (int) Math.round(y + 2.5), (int) Math.round(w), (int) Math.round(h), null);
        gg.setComposite(AlphaComposite.SrcOver);
        gg.drawImage(im, (int) Math.round(x), (int) Math.round(y), (int) Math.round(w), (int) Math.round(h), null);
      } else gg.drawImage(ccue.ui.Bevel.of(im), (int) Math.round(x), (int) Math.round(y), (int) Math.round(w), (int) Math.round(h), null);   // flat: the bevel every marker wears, no shadow (core Bevel, v0.241.0)
      gg.dispose();
    }
  }
  /** A black copy of an image's shape, for its shadow (cached). */
  static final Map<BufferedImage, BufferedImage> SHADOWS = Collections.synchronizedMap(new WeakHashMap<>());
  static BufferedImage shadowOf(BufferedImage k) {
    return SHADOWS.computeIfAbsent(k, i -> {
      BufferedImage b = new BufferedImage(i.getWidth(), i.getHeight(), BufferedImage.TYPE_INT_ARGB);
      for (int yy = 0; yy < i.getHeight(); yy++) for (int xx = 0; xx < i.getWidth(); xx++) b.setRGB(xx, yy, ((i.getRGB(xx, yy) >>> 24) & 0xff) << 24);
      return b;
    });
  }

  void paintPieces(Graphics2D g0) {
    Game gm = g(); Decision d = gm.decision();
    List<Hex> hexes = new ArrayList<>(gm.board.allHexes());
    hexes.sort(Comparator.comparingDouble(h -> centre(h).getY()));
    boolean tilted = tilting();
    standingNow = tilted && multi();   // One block on the tilted board keeps its drawn block, its bottom edge on the ground (oneGround)
    Graphics2D g = g0;
    try {
    for (Hex h : hexes) {
      Piece u = gm.unitAt(h), l = gm.leaderAt(h), king = gm.royalAt(h), wg = gm.wagonAt(h);
      // Wars of the Roses: King Henry VI is a Leader block, placed and drawn as any Leader's, alone or with a unit of either
      // side (Mark, 31 Dec 2026), and the Royalty marker at the front apex of his hex (paintRoyalMarkers)
      if (l == null && king != null) { l = king; king = null; }
      if (tilted && (u != null || l != null || king != null || wg != null)) {   // tilted: this hex's pieces stand up, placed and sized as the board is where they stand
        if (g != g0) g.dispose();
        Piece who = u != null ? u : l != null ? l : king != null ? king : wg; Point2D mv0 = movingAt(who.id);
        g = (Graphics2D) g0.create(); g.transform(tilt.upright(uprightAt = mv0 != null ? mv0 : centre(h)));
      }
      boolean stand = standingNow && u != null && art(u) != null;   // tilted blocks: the unit's Leader stands with it (core StandingBlocks/LeaderMark)
      Piece withUnit = stand ? (l != null ? l : king) : null;
      if (king != null && king != withUnit) {
        Point2D kp = centre(h);
        if (u != null) kp = leaderSpot(kp, u);
        if (u != null && l != null) kp = shared() && !standingNow ? new Point2D.Double(centre(h).getX() + places(u).marker(UPM).getX(), centre(h).getY() + places(u).marker(UPM).getY()) : new Point2D.Double(kp.getX() - R * 0.45, kp.getY());
        paintLeader(g, king, kp, u != null, null);
      }
      if (wg != null) {   // 2C05: a baggage wagon, alone or behind the unit sharing its hex
        Point2D wp = movingAt(wg.id); if (wp == null) wp = centre(h);
        if (u != null || l != null) wp = new Point2D.Double(wp.getX() - R * 0.42, wp.getY() - R * 0.30);
        paintUnit(g, wg, wp, d);
      }
      if (u == null && l == null) continue;
      Point2D p = centre(h);
      Point2D mv = u != null ? movingAt(u.id) : movingAt(l.id);
      if (mv != null) p = mv;
      if (!stand && u != null && l != null && (shared() || !standard(l, u) || leaderBehind(l, u) || figures())) paintLeader(g, l, leaderSpot(p, u), true, d);   // behind the unit's blocks (figures: his standard at the apex, behind them; Mark, 31 Dec 2026: "figures in front of the standard/leader")
      if (u != null) {
        Point2D pu = p;
        for (CombatAnim a : anims) if (a.shooterId == u.id) { Point2D o = a.lunge(); pu = new Point2D.Double(p.getX() + o.getX(), p.getY() + o.getY()); }
        standLeader = withUnit;
        try { paintUnit(g, u, pu, d); } finally { standLeader = null; }
        if (!stand && l != null && !shared() && standard(l, u) && !leaderBehind(l, u) && !figures()) paintLeader(g, l, leaderSpot(p, u), true, d);   // his standard above the unit
      } else {
        if (l.royal && !standingNow && mv == null) p = new Point2D.Double(p.getX(), p.getY() - R * 0.2);   // King Henry alone: up a little, clear of the Royalty marker
        else if (mv == null) p = leaderSpot(p, null);   // One block: a Leader alone where core OneBlockLayout stands him
        paintLeader(g, l, p, false, d);
      }
    }
    // the battle markers of the 2.2.0 module (Attacker, Target, Evade, Retreat) on the hexes of the battle under way
    for (Map.Entry<Hex, String> e : gm.battleMarks().entrySet()) {
      BufferedImage m = Art.get("marker_" + e.getValue() + ".png");
      if (m == null) continue;
      Point2D p = centre(e.getKey());
      if (tilted) { if (g != g0) g.dispose(); g = (Graphics2D) g0.create(); g.transform(tilt.upright(p)); }
      g.drawImage(m, (int) (p.getX() + R * 0.40), (int) (p.getY() - R * 0.75), m.getWidth(), m.getHeight(), null);
    }
    } finally { if (g != g0) g.dispose(); uprightAt = null; standingNow = false; }
  }

  /** The pieces shown done for the turn (Game.isSpent), taken only while the board is not showing a step: a unit's ring
   *  never goes grey before its combat has been shown, dice, hits and moves included (core "The board never runs ahead
   *  of the game"). */
  private Set<Integer> spentShown = Collections.emptySet(); private int spentStep = -1; private Game spentGame;
  boolean spentShown(Piece p) {
    Game gm = g(); if (gm == null) return false;
    if ((gm != spentGame || gm.historySize() != spentStep) && !animating()) {
      Set<Integer> s = new HashSet<>(); for (Piece q : gm.pieces()) if (gm.isSpent(q)) s.add(q.id);
      spentShown = s; spentStep = gm.historySize(); spentGame = gm;
    }
    return spentShown.contains(p.id);
  }
  /** The base cue: the front half of an elliptical base, outlined by state (ordered, can act, selected). */
  void base(Graphics2D g, Piece p, Point2D c0, double w, double hgt, Decision d) {
    Arc2D front = new Arc2D.Double(c0.getX() - w / 2, c0.getY() - hgt / 2, w, hgt, 180, 180, Arc2D.OPEN);
    boolean cand = d != null && d.pieces.contains(p.id) && c.canAct(d.side) && ViewOptions.on(Opt.ORDER_HINTS);
    boolean sel = selected != null && selected == p.id;
    if (p.ordered || p.detached) {   // the unit's state in core UnitStates' colours: ordered mid-blue, moved light blue, done grey (Mark, 29 Dec 2026)
      ccue.ui.UnitStates.State st = ccue.ui.UnitStates.done(true, spentShown(p), false) ? ccue.ui.UnitStates.State.DONE : p.moved > 0 ? ccue.ui.UnitStates.State.MOVED : ccue.ui.UnitStates.State.ORDERED;
      float[] dash = ccue.ui.UnitStates.dash(st, false);
      Color sc = ccue.ui.UnitStates.colour(st);
      if (orderWait.waiting() && orderWait.piece() == p.id) sc = new Color(sc.getRed(), sc.getGreen(), sc.getBlue(), 80);   // its take-back waits the double-click time: shown at once, dimmed (core v0.251.1)
      g.setColor(sc);
      g.setStroke(dash == null ? new BasicStroke(ccue.ui.UnitStates.width(st, false), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND) : new BasicStroke(ccue.ui.UnitStates.width(st, false), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, dash, 0));
      g.draw(front);
    }
    if (cand && !p.ordered) { g.setColor(new Color(255, 255, 255, 230)); g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 8, 5 }, 0)); g.draw(front); }
    if (sel) { g.setColor(new Color(255, 250, 120)); g.setStroke(new BasicStroke(6.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(front); }
  }

  /** The strength shown on a unit (core v0.210.0 "Pieces choices"; Mark, 31 Dec 2026): Labels and One block always show
   *  it; the strength-numbers tick applies only to Blocks (and Figures, which check it themselves). */
  boolean strengthShown() { return labels() || shared() || ViewOptions.on(Opt.STRENGTH); }
  void paintUnit(Graphics2D g, Piece u, Point2D p, Decision d) {
    BufferedImage im = art(u), raw = im != null && im.getWidth() >= 40 ? im : null;
    int n = u.blocks;
    if (labels()) { paintLabel(g, u, p, d, im); return; }
    if (ViewOptions.pieces() == ViewOptions.Pieces.FIGURES) { BufferedImage fig = figure(u); if (fig != null) { paintFigures(g, u, p, d, fig); return; } }
    if (shared()) { paintOneBlock(g, u, sharedUnitAt(u, p), d, im); return; }   // One block (core v0.238.0)
    if (im != null && (multi() || tilting() && uprightAt != null)) im = relabelled(im, sizeKind(u));   // the label fills the face less 1 mm (core v0.198.1)
    if (im != null && tilting() && uprightAt != null) { paintStanding(g, u, p, d, im); return; }
    if (shared()) p = sharedUnitAt(u, p);   // One block: to the right and low beside its Leader (core PieceSizes)
    else if (multi()) { Point2D sh = multiUnitShift(u); p = new Point2D.Double(p.getX() + sh.getX(), p.getY() + sh.getY()); }   // room for his Leader's block
    double sc = im == null ? BLOCK : blockScale(u, im);
    double iw = im == null ? 50 : im.getWidth() * sc, ih = im == null ? 50 : im.getHeight() * sc;
    double[][] f = multi() ? multiForm(u, iw, ih) : formation(u, iw, ih);
    double minY = 0, maxY = 0; for (double[] o : f) { minY = Math.min(minY, o[1]); maxY = Math.max(maxY, o[1]); }
    base(g, u, new Point2D.Double(p.getX(), p.getY() + maxY + ih * 0.42), Math.min(R * 1.65, iw * (twoUp(u) ? 2.3 : 1.6)), R * 0.5, d);
    Composite old = g.getComposite();
    if (u.battled) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
    double frontX = Double.NaN, frontY = 0;
    for (double[] o : f) {
      double bx = p.getX() + o[0], by = p.getY() + o[1];
      // no shadow in the flat views (FLAT_SHADOWS off); the tilted view casts each block's from its back right corner
      if (raw != null && (multi() || shared()) && FLAT_SHADOWS) flatShadow(g, bx - iw / 2, by - ih / 2, iw);
      if (im != null && (shared() || raw != null && multi())) { double dep = iw * (1 - FACE_SHARE); noteShape(g, u, blockShape(bx - iw / 2, by - ih / 2 + dep, iw - dep, ih - dep, dep)); }   // each block as drawn (core PieceHit)
      else if (im != null) noteArt(g, u, im, bx - iw / 2, by - ih / 2, iw, ih);
      else noteShape(g, u, new Rectangle2D.Double(bx - iw / 2, by - ih / 2, iw, ih));
      if (im != null && shared()) { double dep = iw * (1 - FACE_SHARE); paintBlockFace(g, u.side, onBlock(im, sizeKind(u)), bx - iw / 2, by - ih / 2 + dep, iw - dep, ih - dep, dep); }
      else if (raw != null && multi()) { double dep = iw * (1 - FACE_SHARE); paintBlockFace(g, new Color(raw.getRGB(1, raw.getHeight() / 2)), onBlock(raw, sizeKind(u)), bx - iw / 2, by - ih / 2 + dep, iw - dep, ih - dep, dep); }   // a plain block in its colour, the label 1 mm inside, as the Leader's (Mark, 30 Dec 2026: "what's going on with the block on a flat label surround look")   // One block: the label fills the face less 1 mm (core v0.198.0)
      else if (im != null) g.drawImage(im, (int) (bx - iw / 2), (int) (by - ih / 2), (int) iw, (int) ih, null);
      else { g.setColor(sideColor(u.side)); g.fill(new Rectangle2D.Double(bx - iw / 2, by - ih / 2, iw, ih)); }
      if (Double.isNaN(frontX) || by > frontY + 1 || (Math.abs(by - frontY) <= 1 && bx > frontX)) { frontX = bx; frontY = by; }
    }
    g.setComposite(old);
    // markers on the front block: special unit (gold star), no ranged weapons, bows
    double mx = frontX - iw / 2 + 2, my = frontY - ih / 2 + 2;
    if (u.special != null) { star(g, mx + 9, my + 9, 9); mx += 18; }
    String wm = u.mark == null ? null : u.mark.length() == 1 ? "Treachery" + u.mark + ".png" : u.mark.equals("AMBUSH") ? "Ambush-Morale.png" : u.mark.equals("PRINCE") ? "King.png" : null;   // Wars of the Roses markers
    for (String mk : new String[] { u.relic ? "relic_sm.png" : null, u.bow ? "marker-bow-circle.png" : null, wm }) {
      BufferedImage m = mk == null ? null : Art.get(mk);
      if (m != null) { g.drawImage(m, (int) mx, (int) my, 18, 18, null); mx += 19; }
    }
    if (strengthShown() && !Double.isNaN(frontX) && ViewOptions.pieces() == ViewOptions.Pieces.BLOCK_ICONS) {
      // a small block up the block's side for each block of strength (core PieceLook.strengthIcons, as CCN's classic
      // blocks; Mark, 29 Dec 2026: "Block icons up the side of a single block should also be an option"); the sticker's
      // front face is its left 88% and lower 88%, its right side face the rest
      double faceW = iw * 0.88, faceH = ih * 0.88, dep = iw * 0.12;
      ccue.ui.PieceLook.strengthIcons(g, n, frontX - iw / 2 + faceW, frontY - ih / 2 + ih * 0.12, faceH, faceH, dep);
    } else if (strengthShown() && !Double.isNaN(frontX)) {   // the small black disc, every view (core v0.196.0; Mark, 30 Dec 2026: "let's make the existing small number icon standard")
      double faceW = iw * FACE_SHARE, faceH = ih * FACE_SHARE, fx = frontX - iw / 2, fy = frontY + ih / 2 - faceH;
      double[] r = ccue.ui.PieceSizes.labelOnBlock(fx, fy, faceW, faceH, UPM);   // Medieval's numeral at one size, on the front(-right) block (core v0.199.0; Mark 19:06, 19:25)
      ccue.ui.PieceSizes.numeralMm(g, n, r[0], r[1], r[2], r[3], UPM);
    }
  }
  // ---------------------------------------------------------------- blocks standing on the tilted ground (core StandingBlocks)

  /** While paintPieces draws a hex tilted: the board point its upright graphics stands at; else null. */
  Point2D uprightAt;
  /** The Leader standing with the unit paintStanding draws now (tilted blocks), or null. */
  Piece standLeader;
  /** Blocks are standing on the tilted ground now (paintPieces, tilted, a blocks view): standards size from them. */
  static volatile boolean standingNow;
  /** A Medieval block face (mm across): the GMT blocks on a 54 mm hex. */
  static final double BLOCK_FACE_MM = 22;
  /** The stickers redrawn to one 100 px picture (they come 88 to 101 px): face 88 px from the left and bottom, the
   *  block's top 12 px above it and its side face 12 px to its right, as the classic art draws them. */
  static final int STAND_PX = 100, STAND_PAD = 12;
  static final ccue.ui.StandingBlocks STANDING = new ccue.ui.StandingBlocks(standingSpec());
  static ccue.ui.StandingBlocks.Spec standingSpec() {
    ccue.ui.StandingBlocks.Spec s = new ccue.ui.StandingBlocks.Spec();
    s.hexR = R; s.unitsPerMm = 2 * R * Math.cos(Math.PI / 6) / 54;
    s.pxPerMm = (STAND_PX - STAND_PAD) / BLOCK_FACE_MM; s.depthMm = 8; s.depthX = STAND_PAD; s.depthY = STAND_PAD;
    s.clear = 0; s.padW = STAND_PAD; s.padH = STAND_PAD; s.leaderMm = 21;
    return s;
  }
  private static final Map<BufferedImage, BufferedImage> STAND_ART = Collections.synchronizedMap(new WeakHashMap<>());
  static BufferedImage standArt(BufferedImage im) {
    return STAND_ART.computeIfAbsent(im, k -> {
      BufferedImage o = new BufferedImage(STAND_PX, STAND_PX, BufferedImage.TYPE_INT_ARGB); Graphics2D q = o.createGraphics();
      q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      q.drawImage(k, 0, 0, STAND_PX, STAND_PX, null); q.dispose(); return o;
    });
  }
  /**
   * Tilted blocks views: each block stands on its own ground in its hex with a crisp shadow, smaller further back, as
   * Napoleonics (core StandingBlocks; Mark, 29 Dec 2026, of CCN's tilted view: "CCM etc: have we got this look yet?").
   * Foot in two files, mounted in one file spread in echelon (as CCN's infantry and cavalry); the block-and-number view
   * one block. The unit's markers sit on the front block as before.
   */
  void paintStanding(Graphics2D g, Piece u, Point2D p, Decision d, BufferedImage im0) {
    BufferedImage im = standArt(im0);
    int n = multi() ? Math.max(1, Math.min(u.blocks, 6)) : 1;
    boolean foot = u.kind == null || u.kind.foot;
    double w = faceMm(u);   // true size: foot 16 mm, mounted 21 mm
    Piece ld = standLeader; BufferedImage ldArt = ld == null ? null : art(ld);
    // a mounted file at the core spacing; beside it his standard takes no place on the ground, tucked in just in front of
    // the second block (core v0.181.0 StandingBlocks.mountedFile/standardAt; Mark, 30 Dec 2026: "the spacing of the
    // blocks should be core"; "tuck the pennant in closer to the unit blocks it can overlap the second block a little")
    // his own block unless the standard is chosen, in the tilted view too (core v0.199.3; Mark, 30 Dec 2026, 19:39)
    boolean lblock = ld != null && !standards(); double lmm = ccue.ui.PieceSizes.Kind.LEADER.wMm;
    boolean tuck = ld != null && !lblock && !foot && n > 1;
    double[][] ground = lblock ? (!foot && n > 1 ? STANDING.mountedFile(n, w, true, lmm) : STANDING.ground(n, foot && n > 1, w, true, 0, 1, lmm))
        : !foot && n > 1 ? STANDING.mountedFile(n, w, ld != null && !tuck) : STANDING.ground(n, foot && n > 1, w, ld != null, 0, 1);
    double sc0 = STANDING.spec.unitsPerMm / STANDING.spec.pxPerMm * w / BLOCK_FACE_MM;
    base(g, u, new Point2D.Double(p.getX(), p.getY() + R * 0.28), R * 1.5, R * 0.5, d);
    int nb = ld != null && !tuck ? ground.length - 1 : ground.length;
    double[] medal = null; double dia = 0; double tuckY = Double.NaN; Runnable standard = null; final double[] plateAt = { Double.NaN, 0 };
    if (lblock) {   // drawn among the blocks, just before the first one in front of his foot
      BufferedImage la = standLeaderArt(ld); tuckY = ground[ground.length - 1][1];
      double[] st = STANDING.standOn(tilt, uprightAt, p, ground[ground.length - 1], la, STANDING.spec.unitsPerMm / STANDING.spec.pxPerMm);
      double s = st[2], iw = la.getWidth() * s, ih = la.getHeight() * s, x = st[0] - iw / 2, y = st[1] - ih / 2;
      plateAt[0] = x + (iw - STAND_PAD * s) / 2; plateAt[1] = y;
      standard = () -> { STANDING.shadow(g, la, x, y, s); ccue.ui.StandingBlocks.drawArt(g, la, x, y, iw, ih); noteArt(g, ld, la, x, y, iw, ih); };
    } else if (tuck) {   // drawn among the blocks, just before the first one in front of its foot
      double[] sa = STANDING.standardAt(tilt, uprightAt, p, ground, nb, w, im, sc0);
      dia = sa[2]; medal = ccue.ui.LeaderMark.stand(sa[0], sa[1], dia, sa[3]); tuckY = sa[4];
      final double[] m = medal; final double dd = dia;
      if (ldArt != null) standard = () -> paintLeaderBadge(g, ld, ldArt, new Point2D.Double(m[0], m[1]), dd, m[2]);
    } else if (ld != null) {   // his standard: beside the blocks if his place is clear, else behind them with the medal whole above
      // their tops, drawn before the blocks (Mark, 30 Dec 2026: "in the background poking up above blocks ... icon fully
      // above, name to the side"); a Royalty marker laid on the ground below it ("on the board, laid down below the standard")
      double top = Double.NaN;
      for (int i = 0; i < nb; i++) { double[] st = STANDING.standOn(tilt, uprightAt, p, ground[i], im, sc0); double t = st[1] - im.getHeight() * st[2] / 2; if (Double.isNaN(top) || t < top) top = t; }
      double[] st = STANDING.standOn(tilt, uprightAt, p, ground[ground.length - 1], im, sc0);
      double s = st[2], fx = st[0] - im.getWidth() * s / 2 + (STAND_PX - STAND_PAD) * s / 2, fy = st[1] + im.getHeight() * s / 2;
      boolean beside = STANDING.leaderBeside(ground, nb, w);
      dia = ccue.ui.LeaderMark.medal(MOUNTED_MM * STANDING.spec.unitsPerMm * s / sc0, true);   // the standard as in the flat views (standardDia)
      medal = ccue.ui.LeaderMark.stand(fx, fy, dia, beside ? Double.NaN : top);
      if (ldArt != null) paintLeaderBadge(g, ld, ldArt, new Point2D.Double(medal[0], medal[1]), dia, medal[2]);
    }
    Composite old = g.getComposite();
    if (u.battled) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
    double frontX = Double.NaN, frontY = 0, frontW = 0, frontH = 0;
    for (int gi = 0; gi < nb; gi++) {
      double[] f = ground[gi];
      if (standard != null && f[1] > tuckY) { standard.run(); standard = null; }
      double[] st = STANDING.standOn(tilt, uprightAt, p, f, im, sc0);
      double s = st[2], iw = im.getWidth() * s, ih = im.getHeight() * s, x = st[0] - iw / 2, y = st[1] - ih / 2;
      STANDING.shadow(g, im, x, y, s);
      ccue.ui.StandingBlocks.drawArt(g, im, x, y, iw, ih);
      noteArt(g, u, im, x, y, iw, ih);
      if (Double.isNaN(frontX) || st[1] > frontY + 1 || (Math.abs(st[1] - frontY) <= 1 && st[0] > frontX)) { frontX = st[0]; frontY = st[1]; frontW = iw; frontH = ih; }
    }
    if (standard != null) standard.run();
    g.setComposite(old);
    if (!Double.isNaN(plateAt[0])) {   // his name plate, kept within his hex as it stands upright here
      Point2D tf = tilt.toTilt(p.getX(), p.getY()); Point2D hc = tilt.toBoardUpright(tf.getX(), tf.getY(), uprightAt);
      double hs = tilt.scaleAt(p.getX(), p.getY()) / tilt.scaleAt(uprightAt.getX(), uprightAt.getY());
      namePlate(g, ld, plateAt[0], plateAt[1], hexPath(hc, R * hs));
    }
    if (ld != null && medal != null && ViewOptions.on(Opt.LEADER_NAMES) && ld.name != null && !ld.name.isEmpty())
      ccue.ui.LeaderMark.name(g, I18n.piece(g(), ld), new Font("Serif", Font.BOLD | Font.ITALIC, 13), new Color(0x2a1d0a), medal[0], medal[1], dia);
    if (Double.isNaN(frontX)) return;
    double k = frontW / 100.0, mx = frontX - frontW / 2 + 2 * k, my = frontY - frontH / 2 + STAND_PAD * k + 2 * k, ms = Math.max(10, frontW * 0.2);
    if (u.special != null) { star(g, mx + ms / 2, my + ms / 2, ms / 2); mx += ms; }
    String wm = u.mark == null ? null : u.mark.length() == 1 ? "Treachery" + u.mark + ".png" : u.mark.equals("AMBUSH") ? "Ambush-Morale.png" : u.mark.equals("PRINCE") ? "King.png" : null;
    for (String mk : new String[] { u.relic ? "relic_sm.png" : null, u.bow ? "marker-bow-circle.png" : null, wm }) {
      BufferedImage m = mk == null ? null : Art.get(mk);
      if (m != null) { ccue.ui.StandingBlocks.drawArt(g, m, mx, my, ms, ms); mx += ms + 1; }
    }
    if (strengthShown() && ViewOptions.pieces() == ViewOptions.Pieces.BLOCK_ICONS) {
      double faceW = frontW * 0.88, faceH = frontH * 0.88, dep = frontW * 0.12;
      ccue.ui.PieceLook.strengthIcons(g, u.blocks, frontX - frontW / 2 + faceW, frontY - frontH / 2 + frontH * 0.12, faceH, faceH, dep);
    } else if (strengthShown()) {   // the small black disc at the front block's corner (core v0.196.0)
      double faceW = frontW * FACE_SHARE, faceH = frontH * FACE_SHARE;
      double upm = faceW / BLOCK_FACE_MM; double[] r = ccue.ui.PieceSizes.labelOnBlock(frontX - frontW / 2, frontY + frontH / 2 - faceH, faceW, faceH, upm);
      ccue.ui.PieceSizes.numeralMm(g, u.blocks, r[0], r[1], r[2], r[3], upm);   // the numeral at one size (core v0.199.0)
    }
  }

  /** The unit's figure (art-gmt fig_<art>.png, stored at twice the sticker's size, no shadow of its own), or null: no
   *  figure, or a weak cut that shows its block instead (the elephant). */
  static BufferedImage figure(Piece u) {
    if (u.art == null || u.art.startsWith("sas_el")) return null;
    return Art.get("fig_" + u.art + ".png");
  }
  static boolean figures() { return ViewOptions.pieces() == ViewOptions.Pieces.FIGURES; }
  /** Leaders as a standard with his head, in every view (CCA UE; Mark, 29 Dec 2026: "scaling for leaders is too big. Use the
   *  standard + icon (head) approach from CCAue"; "a standard with the head icon, sized as in Ancients", relative to the block). */
  static boolean standards() { return figures() || ViewOptions.on(Opt.LEADER_STANDARD); }   // a display option in every view; Figures: no Leader figures in the art, so the standard (Mark, 30 Dec 2026, 19:39)
  /** The multi-block view: an attached Leader on his own 21 x 26 mm block, on the left behind the unit and tucked in by
   *  its blocks, as Napoleonics (Mark, 30 Dec 2026, 19:39: "leaders with blocks approved"; core v0.199.0). */
  static boolean leaderBlock() { return multi() && !standards(); }
  /** The attached Leader's face centre in the Blocks view (core FlatBlocks: tucked in behind his unit at the left). */
  Point2D multiLeaderAt(Point2D p, Piece u) {
    ccue.ui.FlatBlocks.Layout lay = flatLayout(u);
    ccue.ui.PieceSizes.Kind k = ccue.ui.PieceSizes.Kind.LEADER; double dep;
    if (lay == null || lay.leader == null) return new Point2D.Double(p.getX() - R * 0.45, p.getY() - R * 0.42);
    dep = k.wMm * UPM * (1 - FACE_SHARE);   // his picture's centre to his face's: the block's top and side
    return new Point2D.Double(p.getX() + lay.leader[0] * UPM - dep / 2, p.getY() + lay.leader[1] * UPM + dep / 2);
  }
  /** The flat Blocks view's layout (core FlatBlocks, standards "Flat multi-block layout", v0.241.0; Mark, 1 Jan 2027:
   *  "the layout model here is core and intended to be used by all CCue modules") with Medieval's own spacing: a step back
   *  of 7 and 8 mm per 21 mm of face, as far as 2 steps while the hex allows; foot two up with 2.5 mm between the files,
   *  mounted in a single file; the Leader's block tucked in behind at the left; a banner marker behind them. */
  static final ccue.ui.FlatBlocks FLAT = new ccue.ui.FlatBlocks(flatSpec());
  static ccue.ui.FlatBlocks.Spec flatSpec() {
    ccue.ui.FlatBlocks.Spec s = new ccue.ui.FlatBlocks.Spec();
    s.stepXmm = 0; s.stepYmm = 0; s.stepXshare = FACE_SHARE * STEP_X / 2; s.stepYshare = FACE_SHARE * STEP_Y / 2;
    s.kMax = 2; s.kMaxMounted = 2;
    s.twoUpGapFace = 0; s.twoUpGapShare = 1; s.twoUpGapMm = 2.5;
    s.markerMm = ccue.ui.PieceSizes.Kind.MARKER.wMm; s.markerRefMm = s.markerMm; s.markerUp = 0.2;   // (a mounted file puts its Leader high: from 0.35 up the marker would start past the hex's top)
    s.markerShowShare = 0.8;   // a hidden marker: the group moves down and left, or the marker finds a clear spot (core v0.242.0; Mark, 1 Jan 2027, 18:35: "the unit should shift down to reveal more of the marker")
    return s;
  }
  /** The layout of u's hex in the Blocks view (mm from the hex centre, picture centres), or null (no art, not Blocks). */
  ccue.ui.FlatBlocks.Layout flatLayout(Piece u) {
    if (!multi() || u == null || art(u) == null) return null;
    BufferedImage im = relabelled(art(u), sizeKind(u)); double sc = blockScale(u, im);
    ccue.ui.FlatBlocks.Ask a = new ccue.ui.FlatBlocks.Ask();
    a.n = shownBlocks(u); a.picW = im.getWidth() * sc / UPM; a.picH = im.getHeight() * sc / UPM; a.faceW = faceMm(u); a.sideX = a.picW * (1 - FACE_SHARE);
    a.mounted = u.kind != null && !u.kind.foot; a.twoUp = !a.mounted && a.n >= 2;
    if (leaderBlock() && u.hex != null && drawnLeader(u.hex) != null) { ccue.ui.PieceSizes.Kind k = ccue.ui.PieceSizes.Kind.LEADER; double dep = k.wMm * (1 - FACE_SHARE); a.leaderW = k.wMm + dep; a.leaderH = k.hMm + dep; }
    a.marker = u.hex != null && g() != null && g().bannerMarkers().containsKey(u.hex);
    return FLAT.solve(a);
  }
  /** Multi-block with a Leader block: the unit's blocks move down and right as far as the hex allows (at most 9 mm), so
   *  more of him shows above and beside them. */
  Point2D multiUnitShift(Piece u) {
    if (flatLayout(u) != null || !leaderBlock() || u.hex == null || drawnLeader(u.hex) == null || art(u) == null) return new Point2D.Double();   // (core FlatBlocks places them)
    BufferedImage im = relabelled(art(u), sizeKind(u));
    double sc = blockScale(u, im), bw = im.getWidth() * sc, bh = im.getHeight() * sc;
    double[][] f = formation(u, bw, bh);
    double sx = 0, sy = 0;
    for (double t = 0.5; t <= 9; t += 0.5) {
      double dx = t * UPM * 0.55, dy = t * UPM * 0.85; boolean ok = true;
      for (double[] o : f) if (!inside(o[0] + dx - bw / 2, o[1] + dy - bh / 2, bw, bh, UPM * 0.5)) { ok = false; break; }
      if (!ok) break; sx = dx; sy = dy;
    }
    return new Point2D.Double(sx, sy);
  }
  /** Whether a box (board units from the hex centre) stands at least m inside the pointy-top hex. */
  static boolean inside(double x, double y, double w, double h, double m) {
    double ap = R * Math.cos(Math.PI / 6);
    for (double[] c : new double[][] { { x, y }, { x + w, y }, { x, y + h }, { x + w, y + h } }) {
      double ax = Math.abs(c[0]), ay = Math.abs(c[1]);
      if (ap - ax < m || (R - ay - ax * Math.tan(Math.PI / 6)) * Math.cos(Math.PI / 6) < m) return false;
    }
    return true;
  }
  /** The colour of the block a Leader stands on: in multi-block his unit's blocks', else his army's. */
  Color leaderBlockColour(Piece l) {
    Piece u = l.hex == null ? null : g().unitAt(l.hex);
    if (u != null && u.side != l.side) {   // King Henry with an enemy unit: his own army's block colour, never the unit's
      u = null; for (Piece q : g().pieces()) if (!q.gone && !q.isLeader() && q.side == l.side && art(q) != null && art(q).getWidth() >= 40) { u = q; break; }
    }
    BufferedImage a = u == null ? null : art(u);
    if (multi() && a != null && a.getWidth() >= 40) return new Color(a.getRGB(1, a.getHeight() / 2));
    return sideColor(l.side);
  }
  /** The in-game Leader name plate (core LeaderName, v0.199.0), when Leader names is on (off by default). */
  void namePlate(Graphics2D g, Piece l, double cx, double pieceTop) { namePlate(g, l, cx, pieceTop, standingNow || tilting() || l.hex == null ? null : hexPath(centre(l.hex), R)); }
  /** Kept inside room, his own hex, so it never reaches another hex's pieces (core v0.199.2; Mark, 30 Dec 2026, 19:56:
   *  "those leader label are too big. they should not impinge on other pieces"). */
  void namePlate(Graphics2D g, Piece l, double cx, double pieceTop, Shape room) {
    if (!ViewOptions.on(Opt.LEADER_NAMES) || l.name == null || l.name.isEmpty()) return;
    ccue.ui.LeaderName.plate(g, I18n.piece(g(), l), cx, pieceTop, UPM, null, room);
  }
  /** A flat block's shadow (iw wide, its picture's top left at x, y; the face 88% of it, its top and side the rest), cast
   *  from its back right corner as the standing blocks' (core StandingBlocks.shadow). */
  /** Flat views cast no block shadow: the tilted 3D view has them, with the same spacing (Mark, 30 Dec 2026, choosing on
   *  the shadow example: "bottom row shows the spacing and shadow desired for 3d mod"; 18 Dec: "no shadow in flat views"). */
  static final boolean FLAT_SHADOWS = Boolean.getBoolean("ccmue.flatShadows");
  private static final BufferedImage SHADOW_BLOCK = new BufferedImage(STAND_PX, STAND_PX, BufferedImage.TYPE_INT_ARGB);
  void flatShadow(Graphics2D g, double x, double y, double iw) { STANDING.shadow(g, SHADOW_BLOCK, x, y, iw / STAND_PX); }
  /** The Leader's block standing on the tilted ground: his portrait on a 21 x 26 mm block in the stickers' 4 px/mm, face
   *  from the left and bottom, its top and side STAND_PAD px (as standArt). */
  private final Map<String, BufferedImage> standLeaderArt = new java.util.concurrent.ConcurrentHashMap<>();
  BufferedImage standLeaderArt(Piece l) {
    BufferedImage im = art(l); Color c = leaderBlockColour(l);
    return standLeaderArt.computeIfAbsent(System.identityHashCode(im) + ":" + c.getRGB(), k0 -> {
      ccue.ui.PieceSizes.Kind lk = ccue.ui.PieceSizes.Kind.LEADER; double ppm = STANDING.spec.pxPerMm;
      int fw = (int) Math.round(lk.wMm * ppm), fh = (int) Math.round(lk.hMm * ppm);
      BufferedImage o = new BufferedImage(fw + STAND_PAD, fh + STAND_PAD, BufferedImage.TYPE_INT_ARGB); Graphics2D q = o.createGraphics();
      q.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      paintBlockFace(q, c, im == null ? null : onBlock(im, lk), 0, STAND_PAD, fw, fh, STAND_PAD, ppm);
      q.dispose(); return o;
    });
  }
  /** Multi-block: a mounted file of two to four with its Leader's block stands in Napoleonics' echelon (core v0.199.3
   *  StandingBlocks.mountedFile with the Leader's width): the Leader a row back at the left, the front blocks passing
   *  across his lower half, his head and upper body showing (Mark, 30 Dec 2026). The blocks' centres from the hex centre
   *  (board units), the Leader's face centre last; null: not this case. */
  double[][] echelon(Piece u) {
    if (!leaderBlock() || u == null || u.hex == null || u.kind == null || u.kind.foot || art(u) == null || drawnLeader(u.hex) == null) return null;
    int n = shownBlocks(u); if (n < 2) return null;
    BufferedImage im = relabelled(art(u), sizeKind(u)); double sc = blockScale(u, im), bw = im.getWidth() * sc, bh = im.getHeight() * sc;
    ccue.ui.PieceSizes.Kind lk = ccue.ui.PieceSizes.Kind.LEADER;
    double[][] gr = STANDING.mountedFile(n, faceMm(u), true, lk.wMm);
    double[][] o = new double[gr.length][];
    for (int i = 0; i < gr.length; i++)
      o[i] = i < n ? new double[] { gr[i][0] * UPM + bw * (1 - FACE_SHARE) / 2, gr[i][1] * UPM - bh / 2 } : new double[] { gr[i][0] * UPM, gr[i][1] * UPM - lk.hMm * UPM / 2 };
    return o;
  }
  /** The multi-block formation: the echelon with a mounted file's Leader, else formation. */
  double[][] multiForm(Piece u, double bw, double bh) {
    ccue.ui.FlatBlocks.Layout lay = flatLayout(u);
    if (lay == null) return formation(u, bw, bh);
    double[][] f = new double[lay.blocks.length][];
    for (int i = 0; i < f.length; i++) f[i] = new double[] { lay.blocks[i][0] * UPM, lay.blocks[i][1] * UPM };
    return f;
  }
  /** The Labels and One block views: every piece at core's shared size for its type, a Leader on a tall block in front of
   *  his unit at its upper left, never a pennant (core PieceSizes, v0.192.0; Mark, 30 Dec 2026: "we will apply the same
   *  label and single block scales across all games - per piece type"; "go with medium"). Multi-block and Figures keep
   *  true size. */
  static boolean shared() { return !multi() && !figures(); }
  static ccue.ui.PieceSizes.Kind sizeKind(Piece u) {
    return u.isLeader() ? ccue.ui.PieceSizes.Kind.LEADER : u.kind == null || u.kind.foot ? ccue.ui.PieceSizes.Kind.FOOT : ccue.ui.PieceSizes.Kind.MOUNTED;
  }
  /** The places of a unit, its Leader and a marker in the unit's hex, mm from the hex centre, scaled by unit(UPM) etc. */
  static final class Spots {
    final Point2D unit, leader, marker;
    Spots(Point2D u, Point2D l, Point2D m) { unit = u; leader = l; marker = m; }
    static Spots of(ccue.ui.PieceSizes.Places p) { return new Spots(p.unit, p.leader, p.marker); }
    static Point2D at(Point2D p, double upm) { return p == null ? new Point2D.Double() : new Point2D.Double(p.getX() * upm, p.getY() * upm); }
    Point2D unit(double upm) { return at(unit, upm); }
    Point2D leader(double upm) { return at(leader, upm); }
    Point2D marker(double upm) { return at(marker, upm); }
  }
  Spots places(Piece u) {
    if (labels()) { Spots o = onePlaces(u); if (o != null) return o; return Spots.of(ccue.ui.PieceSizes.labelPlaces(u == null ? null : sizeKind(u), ccue.ui.PieceSizes.Kind.LEADER)); }   // Labels: core LabelLayout (v0.244.0), else the older Labels places
    if (shared()) { Spots o = onePlaces(u); if (o != null) return o; return Spots.of(ccue.ui.PieceSizes.onePlaces(u == null ? null : sizeKind(u), ccue.ui.PieceSizes.Kind.LEADER)); }
    return Spots.of(ccue.ui.PieceSizes.places(u == null ? null : sizeKind(u), ccue.ui.PieceSizes.Kind.LEADER, true));
  }
  /** One block: the places core OneBlockLayout (v0.243.0; standards "One block layout", Mark approved 15:51 and 17:15,
   *  1 Jan 2027) gives the hex's mix: the unit, its Leader (or King Henry, drawn as a Leader) and a banner marker (the
   *  square marker; King Henry beside another Leader takes the marker's place). Flat: face centres; tilted: the places
   *  are a block's x and its foot on the ground, made face centres here (oneGround then stands each block on its foot).
   *  Null when the table has no answer (the older PieceSizes places then). */
  Spots onePlaces(Piece u) {
    if (u == null || u.hex == null || g() == null) return null;
    Game gm = g(); Piece l = drawnLeader(u.hex);
    boolean king2 = gm.leaderAt(u.hex) != null && gm.royalAt(u.hex) != null, mk = king2 || gm.bannerMarkers().containsKey(u.hex);
    boolean tl = tilting();
    ccue.ui.PieceSizes.Kind uk = sizeKind(u), lk = ccue.ui.PieceSizes.Kind.LEADER;
    ccue.ui.OneBlockLayout.Mix mix = new ccue.ui.OneBlockLayout.Mix(uk, l != null, mk ? ccue.ui.OneBlockLayout.Marker.SQUARE : ccue.ui.OneBlockLayout.Marker.NONE, false, false, tl);
    ccue.ui.OneBlockLayout.Places p = labels() ? ccue.ui.LabelLayout.get(mix) : ccue.ui.OneBlockLayout.get(mix);   // Labels: core LabelLayout, the same mix (v0.244.0; Mark 21:48 "Yes to the labels sheet")
    if (p == null || p.unit == null) return null;
    return new Spots(face(p.unit, tl ? uk.oneH() : 0), p.leader == null ? null : face(p.leader, tl ? lk.oneH() : 0), p.marker == null ? null : new Point2D.Double(p.marker[0], p.marker[1]));
  }
  private static Point2D face(double[] at, double h) { return new Point2D.Double(at[0], at[1] - h / 2); }
  /** A piece's width and height (mm) in the shared views: Labels at the Labels sizes (core PieceSizes.Kind.labelW,
   *  Mark 31 Dec 2026 22:29: foot 24 mm, mounted 25.5 mm, the rest in proportion), One block at GMT's block sizes. */
  static double wMm(ccue.ui.PieceSizes.Kind k) { return labels() ? k.labelW() : one(k) ? k.oneW() : k.wMm; }
  static double hMm(ccue.ui.PieceSizes.Kind k) { return labels() ? k.labelH() : one(k) ? k.oneH() : k.hMm; }
  /** A piece drawn at the One block sizes: every unit and Leader in the One block view (the marker keeps its size). */
  static boolean one(ccue.ui.PieceSizes.Kind k) { return shared() && !labels() && k != ccue.ui.PieceSizes.Kind.MARKER; }
  /** The face centre c (h high) of a One block piece as drawn: on the tilted board its bottom edge stands on the ground
   *  under it, in the upright picture drawn at anchor (core v0.237.0: "keeps its thickness and stands with its bottom
   *  edge on the board"); flat, c itself. */
  Point2D oneGround(Point2D c, double h, Point2D anchor) {
    if (anchor == null || !tilting()) return c;
    tiltSetup();
    Point2D ta = tilt.toTilt(anchor.getX(), anchor.getY()), tb = tilt.toTilt(c.getX(), c.getY() + h / 2);
    double k = tilt.scaleAt(anchor.getX(), anchor.getY());
    return new Point2D.Double(anchor.getX() + (tb.getX() - ta.getX()) / k, anchor.getY() + (tb.getY() - ta.getY()) / k - h / 2);
  }
  /** One block (core v0.238.0; Mark, 1 Jan 2027, 11:09-12:16): the unit's block at 85% of its Labels size, face
   *  {@code Kind.oneW x oneH}, its top and right side {@code Kind.oneD} deep, the face centred on p, its bottom edge on the
   *  board (no shadow), the label filling the face less 1 mm; the strength as a number or as icons up the side. */
  void paintOneBlock(Graphics2D g, Piece u, Point2D p, Decision d, BufferedImage im) {
    ccue.ui.PieceSizes.Kind k = sizeKind(u);
    double fw = k.oneW() * UPM, fh = k.oneH() * UPM, dep = k.oneD() * UPM;
    p = oneGround(p, fh, uprightAt);
    double fx = p.getX() - fw / 2, fy = p.getY() - fh / 2;
    base(g, u, new Point2D.Double(p.getX() + dep / 2, fy + fh), fw * 1.6, R * 0.5, d);
    Composite old = g.getComposite();
    if (u.battled) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
    if (im != null && im.getWidth() >= 40) paintBlockFace(g, sideColor(u.side), oneFace(im, k), fx, fy, fw, fh, dep);
    else paintBlockFace(g, sideColor(u.side), null, fx, fy, fw, fh, dep);
    noteShape(g, u, blockShape(fx, fy, fw, fh, dep));
    g.setComposite(old);
    double mx = fx + 2, my = fy + 2;   // markers on the face: special unit (gold star), relic, bows, Wars of the Roses
    if (u.special != null) { star(g, mx + 9, my + 9, 9); mx += 18; }
    String wm = u.mark == null ? null : u.mark.length() == 1 ? "Treachery" + u.mark + ".png" : u.mark.equals("AMBUSH") ? "Ambush-Morale.png" : u.mark.equals("PRINCE") ? "King.png" : null;
    for (String mk : new String[] { u.relic ? "relic_sm.png" : null, u.bow ? "marker-bow-circle.png" : null, wm }) {
      BufferedImage m = mk == null ? null : Art.get(mk);
      if (m != null) { g.drawImage(m, (int) mx, (int) my, 18, 18, null); mx += 19; }
    }
    if (ViewOptions.pieces() == ViewOptions.Pieces.BLOCK_ICONS) ccue.ui.PieceLook.strengthIcons(g, u.blocks, fx + fw, fy, fh, fh, dep);   // up the block's side (core PieceLook, the side oneD deep)
    else { double[] r = ccue.ui.PieceSizes.labelOnBlock(fx, fy, fw, fh, UPM); ccue.ui.PieceSizes.numeralMm(g, u.blocks, r[0], r[1], r[2], r[3], UPM); }
  }
  /** A sticker made ready for a One block face of its kind (core PieceSizes.onBlock at Kind.oneW x oneH), once per picture. */
  BufferedImage oneFace(BufferedImage art, ccue.ui.PieceSizes.Kind k) { return oneFaces.computeIfAbsent(art, i -> ccue.ui.PieceSizes.onBlock(stickerFace(i), k.oneW(), k.oneH())); }
  private final Map<BufferedImage, BufferedImage> oneFaces = new IdentityHashMap<>();
  /** The Leader block drawn in this hex: its Leader, or King Henry VI, whose block stands where any Leader's would
   *  (Mark, 31 Dec 2026: "Henry's block should be displayed in the same position as any other leader block"). */
  Piece drawnLeader(Hex h) { Game gm = g(); if (gm == null || h == null) return null; Piece l = gm.leaderAt(h); return l != null ? l : gm.royalAt(h); }
  /** Something else in the unit's hex: its Leader, King Henry or a banner marker (VIK14). */
  boolean crowded(Piece u) {
    Game gm = g(); if (u.hex == null || gm == null) return false;
    return gm.leaderAt(u.hex) != null || gm.royalAt(u.hex) != null || gm.bannerMarkers().containsKey(u.hex);
  }
  /** Where a unit stands in its hex in the shared-size views: in front of its Leader, low and left; alone, the middle
   *  (Mark, 30 Dec 2026: "put the leader behind the unit. and scale to match GMT relative dimensions"). */
  Point2D sharedUnitAt(Piece u, Point2D p) {
    if (!crowded(u) && onePlaces(u) == null) return p;   // (One block: core OneBlockLayout places a unit alone too)
    Point2D o = places(u).unit(UPM);
    return new Point2D.Double(p.getX() + o.getX(), p.getY() + o.getY());
  }
  /** A sticker's face: the classic art's lower-left 88% (its top and right side are the block's). */
  static BufferedImage face(BufferedImage im) {
    return im == null || im.getWidth() < 40 ? im : im.getSubimage(0, (int) (im.getHeight() * 0.12), (int) (im.getWidth() * 0.88), (int) (im.getHeight() * 0.88));
  }
  /** A sticker ready for a block's face (core PieceSizes.onBlock), made once per picture. */
  private final Map<BufferedImage, BufferedImage> onBlockFaces = new IdentityHashMap<>();
  BufferedImage onBlock(BufferedImage art, ccue.ui.PieceSizes.Kind k) { return onBlockFaces.computeIfAbsent(art, i -> ccue.ui.PieceSizes.onBlock(stickerFace(i), k.wMm, k.hMm)); }
  /** The sticker's picture alone: the classic art draws it inside a frame of the block's colour, with the block's top
   *  above and its side to the right in the same colour; the picture is where most of a row or column differs from that
   *  colour (core PieceSizes.onBlock then fits it on the face). Else the usual 88% crop. */
  /** The classic block art with its label refitted to the face less 1 mm of the block's colour on every side, no
   *  outline, the art's top and side kept (Mark, 30 Dec 2026, 19:04: multi-block "consistency with CCN"; core v0.198.1):
   *  the classic frames run 0.8 to 1.2 mm and some Crusader stickers sit off centre. */
  private static final Map<String, BufferedImage> RELABELLED = new java.util.concurrent.ConcurrentHashMap<>();
  static BufferedImage relabelled(BufferedImage im, ccue.ui.PieceSizes.Kind k) {
    if (im == null || im.getWidth() < 40) return im;
    return RELABELLED.computeIfAbsent(System.identityHashCode(im) + "/" + k, key -> relabel(im, k));
  }
  static BufferedImage relabel(BufferedImage im, ccue.ui.PieceSizes.Kind k) {
    int w = im.getWidth(), h = im.getHeight(), c = im.getRGB(1, h / 2);
    BufferedImage pic = stickerFace(im);
    if (pic == null || pic.getWidth() == w) return im;
    java.util.function.IntPredicate same = p -> ((p >>> 24) > 200) && Math.abs(((p >> 16) & 255) - ((c >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((c >> 8) & 255)) + Math.abs((p & 255) - (c & 255)) < 40;
    int px = pic.getMinX(), py = pic.getMinY();   // the picture's place in the art (a subimage of it)
    int pl = -1, pt = -1;
    java.awt.image.Raster rs = pic.getRaster(); pl = -rs.getSampleModelTranslateX(); pt = -rs.getSampleModelTranslateY();
    int pr = pl + pic.getWidth() - 1, pb = pt + pic.getHeight() - 1, cx = (pl + pr) / 2, cy = (pt + pb) / 2;
    int fl = pl, fr = pr, ft = pt, fb = pb;   // the face: the frame's colour runs out from the picture on each side
    while (fl > 0 && same.test(im.getRGB(fl - 1, cy))) fl--;
    while (fr < w - 1 && same.test(im.getRGB(fr + 1, cy))) fr++;
    while (ft > 0 && same.test(im.getRGB(cx, ft - 1))) ft--;
    while (fb < h - 1 && same.test(im.getRGB(cx, fb + 1))) fb++;
    int fw = fr - fl + 1, fh = fb - ft + 1;
    if (fw < w / 2 || fh < h / 2) return im;
    double m = fw / k.wMm;   // 1 mm in the art's pixels
    BufferedImage lab = ccue.ui.PieceSizes.onBlock(pic, k.wMm, k.wMm * fh / (double) fw);
    BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    Graphics2D q = out.createGraphics();
    q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    q.drawImage(im, 0, 0, null);
    q.setColor(new Color(c, true)); q.fillRect(fl, ft, fw, fh);
    q.drawImage(lab, (int) Math.round(fl + m), (int) Math.round(ft + m), (int) Math.round(fw - 2 * m), (int) Math.round(fh - 2 * m), null);
    q.dispose();
    return out;
  }
  static int dist(int p, int c) { return Math.abs(((p >> 16) & 255) - ((c >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((c >> 8) & 255)) + Math.abs((p & 255) - (c & 255)); }
  static BufferedImage stickerFace(BufferedImage im) {
    if (im == null || im.getWidth() < 40) return im;
    int w = im.getWidth(), h = im.getHeight(), c = im.getRGB(1, h / 2), t0 = im.getRGB(w / 2, 2);
    // the classic art's block top and side are a lighter band of the frame colour (the Leaders' stickers): frame too, so
    // the portrait alone fills his block (Mark, 30 Dec 2026: "label should be scaled to block and with no outline border of its own")
    final int t = dist(t0, c) < 120 ? t0 : c;
    java.util.function.IntPredicate pic = p -> ((p >>> 24) > 200) && dist(p, c) >= 40 && dist(p, t) >= 40;
    java.util.function.IntPredicate row = y -> { int n = 0, a0 = (int) (w * 0.15), a1 = (int) (w * 0.7); for (int x = a0; x < a1; x++) if (pic.test(im.getRGB(x, y))) n++; return n > (a1 - a0) / 2; };
    java.util.function.IntPredicate col = x -> { int n = 0, a0 = (int) (h * 0.3), a1 = (int) (h * 0.8); for (int y = a0; y < a1; y++) if (pic.test(im.getRGB(x, y))) n++; return n > (a1 - a0) / 2; };
    int top = 0, bot = h - 1, left = 0, right = w - 1;
    while (top < h / 2 && !row.test(top)) top++;
    while (bot > h / 2 && !row.test(bot)) bot--;
    while (left < w / 2 && !col.test(left)) left++;
    while (right > w / 2 && !col.test(right)) right--;
    if (top >= h / 2 || bot <= h / 2 || left >= w / 2 || right <= w / 2 || right - left < w / 2 || bot - top < h / 2) return face(im);
    return im.getSubimage(left, top, right - left + 1, bot - top + 1);
  }
  /** One block: a block in the army's colour, its top and right side showing, the label filling its face less 1 mm with
   *  no outline, the block's colour the margin (Mark, 30 Dec 2026, 18:30; core PieceSizes.labelOnBlock). */
  void paintBlockFace(Graphics2D g, Side s, BufferedImage pic, double x, double y, double w, double h, double dep) { paintBlockFace(g, sideColor(s), pic, x, y, w, h, dep); }
  void paintBlockFace(Graphics2D g, Color c, BufferedImage pic, double x, double y, double w, double h, double dep) { paintBlockFace(g, c, pic, x, y, w, h, dep, UPM); }
  static Color mix(Color a, Color b, double t) { return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t)); }
  void paintBlockFace(Graphics2D g, Color c, BufferedImage pic, double x, double y, double w, double h, double dep, double upm) {
    Path2D top = new Path2D.Double(); top.moveTo(x, y); top.lineTo(x + dep, y - dep); top.lineTo(x + w + dep, y - dep); top.lineTo(x + w, y); top.closePath();
    Path2D side = new Path2D.Double(); side.moveTo(x + w, y); side.lineTo(x + w + dep, y - dep); side.lineTo(x + w + dep, y + h - dep); side.lineTo(x + w, y + h); side.closePath();
    // top lit, side shaded, by mixing with white and black: Color.brighter() leaves a pure red as it is, so a red
    // army's blocks looked flat, like labels (Mark, 31 Dec 2026: "red units still labels??")
    g.setColor(mix(c, Color.WHITE, 0.45)); g.fill(top); g.setColor(mix(c, Color.BLACK, 0.40)); g.fill(side);
    g.setColor(c); g.fill(new Rectangle2D.Double(x, y, w, h));
    if (pic == null) return;
    double[] r = ccue.ui.PieceSizes.labelOnBlock(x, y, w, h, upm);
    AffineTransform at = new AffineTransform(); at.translate(r[0], r[1]); at.scale(r[2] / pic.getWidth(), r[3] / pic.getHeight());
    Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.drawImage(pic, at, null);
    if (hint != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
  }
  /** The frame width (mm) of this side's unit stickers, so a Leader's frame matches (core PieceSizes.frameMm). */
  private final Map<Side, Double> frameMms = new EnumMap<>(Side.class);
  double frameMm(Side s) {
    Double v = frameMms.get(s); if (v != null) return v;
    Game gm = g(); double mm = 0.8;
    if (gm != null) for (Piece p : gm.pieces()) if (p.side == s && !p.isLeader() && art(p) != null && art(p).getWidth() >= 40) { mm = ccue.ui.PieceSizes.frameMm(face(art(p)), sizeKind(p)); break; }
    if (mm <= 0) mm = 0.8;
    frameMms.put(s, mm); return mm;
  }
  /** A Leader's portrait filling his tall block (core PieceSizes.tallFace), made once per picture. */
  private final Map<BufferedImage, BufferedImage> tallFaces = new IdentityHashMap<>();
  BufferedImage tallFace(BufferedImage sticker, Side s) {
    double fm = frameMm(s);
    return tallFaces.computeIfAbsent(sticker, im -> ccue.ui.PieceSizes.tallFace(face(im), ccue.ui.PieceSizes.Kind.LEADER, true, null, fm));
  }
  /** Figures view: where each block's figure stands (board units from the hex centre), back first: a back row and a
   *  front row inside the hex, staggered when they hold as many (CCA UE's layout; Mark, 29 Dec 2026: "the figures could
   *  be larger & more spaced out in the hexes ... Use a similar approach as used for CCA"). */
  static double[][] figLayout(int blocks, double figW) {
    int n = Math.max(1, Math.min(blocks, 6));
    int back = n / 2, front = n - back;
    double step = Math.min(figW * 0.80, R * (front >= 3 ? 0.50 : 0.66));
    List<double[]> l = new ArrayList<>();
    double by = n == 1 ? -R * 0.05 : -R * 0.26, fy = n == 1 ? -R * 0.05 : R * 0.12;
    for (int i = 0; i < back; i++) l.add(new double[] { (i - (back - 1) / 2.0) * step + (back == front ? step * 0.30 : 0), by });
    for (int i = 0; i < front; i++) l.add(new double[] { (i - (front - 1) / 2.0) * step - (back == front ? step * 0.30 : 0), fy });
    return l.toArray(new double[0][]);
  }
  /** Figure heights (of the hex radius), as CCA UE's (Mark, 28 Nov 2026 for CCA: "C it is then"): cavalry taller than
   *  foot; a wide picture (artillery, horses side on) fits by width instead. */
  static final double FIG_FOOT = 0.82, FIG_CAVALRY = 0.96, FIG_ELEPHANT = 1.36, FIG_WIDE = 1.45;
  static double figHeight(Piece u) {
    if (u.kind == Types.Kind.EL) return R * FIG_ELEPHANT;
    return u.kind != null && !u.kind.foot ? R * FIG_CAVALRY : R * FIG_FOOT;
  }
  /** Figures view: a figure for each block in two staggered rows (CCA UE's layout and sizes); ONE soft shadow for the
   *  group on the ground before any figure (core GroupShadow) and a very faint edge of each figure on those already
   *  drawn behind it (Edges); the markers at the group's top right, the leader's standard at its top left. */
  void paintFigures(Graphics2D g, Piece u, Point2D p, Decision d, BufferedImage fig) {
    double fh = figHeight(u), fw = fig.getWidth() * fh / fig.getHeight();
    if (fw > R * FIG_WIDE) { fw = R * FIG_WIDE; fh = fig.getHeight() * fw / fig.getWidth(); }
    double[][] f = figLayout(u.blocks, fw);
    double minX = 0, maxX = 0; for (double[] o : f) { minX = Math.min(minX, o[0]); maxX = Math.max(maxX, o[0]); }
    double bw = Math.min(R * 1.62, (maxX - minX) + fw * 0.90), bh = R * 0.66;
    base(g, u, new Point2D.Double(p.getX(), p.getY() + R * 0.22), bw + 8, bh + 8, d);
    double oy0 = 1e9, oy1 = -1e9; for (double[] o : f) { oy0 = Math.min(oy0, o[1]); oy1 = Math.max(oy1, o[1]); }
    double gx0 = p.getX() + minX - fw * 0.42, gx1 = p.getX() + maxX + fw * 0.42, backFoot = p.getY() + oy0 + fh * 0.47, frontFoot = p.getY() + oy1 + fh * 0.47;
    double dd0 = ccue.ui.PieceSizes.STRENGTH_MM * UPM;
    if (u.kind != Types.Kind.WAGON) {   // the army's pennant behind the group, the GMT type symbol on it (Mark, 31 Dec 2026: "try C", "pennant reversed")
      // its pole at the group's back left, flying to the right over the back row, below the Leader's standard at the apex
      Color sc = sideColor(u.side); double fl = dd0 * 2.0, fhh = dd0 * 1.25, sx = Math.max(gx0 + fw * 0.12, p.getX() - R * 0.78), top = p.getY() + oy0 - fh * 0.55, bot = backFoot;
      Piece ld = drawnLeader(u.hex); BufferedImage lim0 = ld == null ? null : art(ld);
      if (lim0 != null && movingAt(u.id) == null) fl = Math.max(dd0 * 1.5, Math.min(fl, p.getX() - standardDia(lim0, true) / 2 - UPM - sx));   // clear of his standard at the apex
      g.setStroke(new BasicStroke((float) Math.max(1.5, dd0 * 0.10))); g.setColor(new Color(0x5a3a1a)); g.draw(new java.awt.geom.Line2D.Double(sx, top - dd0 * 0.15, sx, bot));
      Path2D fl2 = new Path2D.Double(); fl2.moveTo(sx, top); fl2.lineTo(sx + fl, top); fl2.lineTo(sx + fl * 0.78, top + fhh / 2); fl2.lineTo(sx + fl, top + fhh); fl2.lineTo(sx, top + fhh); fl2.closePath();
      g.setColor(sc); g.fill(fl2); g.setColor(new Color(0, 0, 0, 120)); g.setStroke(new BasicStroke(1f)); g.draw(fl2);
      typeSymbol(g, u.kind, sx + fl * 0.38, top + fhh / 2, fhh * 0.70);
    }
    List<Shape> feet = new ArrayList<>();
    for (double[] o : f) feet.add(ccue.ui.GroupShadow.foot(p.getX() + o[0], p.getY() + o[1] + fh * 0.47, fw * 0.87));
    ccue.ui.GroupShadow.paint(g, feet);
    Composite old = g.getComposite();
    if (u.battled) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
    ccue.ui.GroupShadow.Edges edges = new ccue.ui.GroupShadow.Edges();
    Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    double frontX = Double.NaN, frontY = 0;
    double[] st = strideAt(u.id); ccue.ui.Stride.Gait gait = gait(u);
    for (double[] o : f) {
      double bx = p.getX() + o[0], by = p.getY() + o[1], x = bx - fw / 2, y = by - fh / 2;
      edges.before(g, fig, x, y, fw, fh);
      if (st != null) ccue.ui.Stride.draw(g, fig, x, y, fw, fh, gait, st[0], st[1], gait == ccue.ui.Stride.Gait.HORSE ? (o[0] + o[1]) / (R * 3) : 0);   // striding while it moves (core Stride)
      else g.drawImage(fig, (int) Math.round(x), (int) Math.round(y), (int) Math.round(fw), (int) Math.round(fh), null);
      noteArt(g, u, fig, Math.round(x), Math.round(y), Math.round(fw), Math.round(fh));   // only the soldiers drawn (core PieceHit: figures never padded)
      edges.after(fig, x, y, fw, fh);
      if (Double.isNaN(frontX) || by > frontY + 1 || (Math.abs(by - frontY) <= 1 && bx > frontX)) { frontX = bx; frontY = by; }
    }
    if (hint != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
    g.setComposite(old);
    // markers at the group's top right, inside the hex: the top left is the leader's standard (CCA UE; Mark, 25 Nov
    // 2026: "the leader standard / badge must not obscure key information about the unit")
    String wm = u.mark == null ? null : u.mark.length() == 1 ? "Treachery" + u.mark + ".png" : u.mark.equals("AMBUSH") ? "Ambush-Morale.png" : u.mark.equals("PRINCE") ? "King.png" : null;
    List<BufferedImage> marks = new ArrayList<>();
    for (String mk : new String[] { u.relic ? "relic_sm.png" : null, u.bow ? "marker-bow-circle.png" : null, wm }) { BufferedImage m = mk == null ? null : Art.get(mk); if (m != null) marks.add(m); }
    double gx = -1e9, gy = 1e9; for (double[] o : f) { gx = Math.max(gx, o[0]); gy = Math.min(gy, o[1]); }
    double right = Math.min(p.getX() + gx + fw * 0.45, p.getX() + R * 0.80), my = Math.max(p.getY() + gy - fh * 0.50, p.getY() - R * 0.80) - 2;
    double mx = right - 19 * marks.size() - (u.special != null ? 18 : 0);
    if (u.special != null) { star(g, mx + 9, my + 9, 9); mx += 18; }
    for (BufferedImage m : marks) { g.drawImage(m, (int) mx, (int) my, 18, 18, null); mx += 19; }
    if (ViewOptions.on(Opt.STRENGTH) && !Double.isNaN(frontX)) {   // the block count
      // the blocks view's large numeral in a cream circle, below the front of the group (Mark, 31 Dec 2026: "circled
      // number good", "circle further down"; pinned below the front figures' feet, "without impinging on the edge of the hex")
      double nh = ccue.ui.PieceSizes.NUMERAL_MM * UPM, cd = nh * 1.45, cx = frontX + fw * 0.30, cy = frontFoot + cd * 0.30;
      Point2D hc = p; double vx = cx - hc.getX(), vy = cy - hc.getY(), lim = R * 0.866 - cd / 2 - UPM, len = Math.hypot(vx, vy);
      if (len > lim) { cx = hc.getX() + vx * lim / len; cy = hc.getY() + vy * lim / len; }
      java.awt.geom.Ellipse2D e = new java.awt.geom.Ellipse2D.Double(cx - cd / 2, cy - cd / 2, cd, cd);
      g.setColor(new Color(0xf4ead2)); g.fill(e); g.setColor(new Color(20, 20, 20)); g.setStroke(new BasicStroke((float) Math.max(1.2, nh * 0.09))); g.draw(e);
      double gap = ccue.ui.PieceSizes.NUMERAL_GAP_MM * UPM;
      ccue.ui.PieceSizes.numeralMm(g, u.blocks, cx + gap, cy + gap + 0.2 * UPM, 0, 0, UPM);
    }
  }
  /** The GMT unit-type symbol printed on the unit's sticker (rule books, "Unit Symbols and Colors"): Light a green
   *  circle, Medium a blue triangle, Heavy a red square; Heavy Knights the red square with crossed swords. A WHITE
   *  BORDER is part of the type (Mark, 31 Dec 2026: "the edging matters"): Auxilia, Auxilia Bow, Turcopole Light Bow
   *  Cavalry, Warrior, Medium Crossbow Infantry, Super Heavy Cataphract and every Knight. Every symbol has a thin dark
   *  outline, so a plain one stands out and a white border shows, on any army's pennant. */
  static void typeSymbol(Graphics2D g0, Types.Kind k, double cx, double cy, double sz) {
    if (k == null) return;
    Graphics2D g = (Graphics2D) g0.create(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    boolean edged = whiteBorder(k), knight = k.armour == Types.Armour.KNIGHT;
    Color c = k.weight == Types.Weight.LIGHT ? new Color(0x2f9e3f) : k.weight == Types.Weight.MEDIUM ? new Color(0x2f86d0) : new Color(0xc62a2f);
    double band = edged ? sz * 0.15 : 0, q = sz - 2 * band;   // the coloured shape inside its white border
    java.util.function.DoubleFunction<Shape> shape = w -> {
      if (k.weight == Types.Weight.LIGHT) return new java.awt.geom.Ellipse2D.Double(cx - w / 2, cy - w / 2, w, w);
      if (k.weight == Types.Weight.MEDIUM) { Path2D t = new Path2D.Double(); t.moveTo(cx - w * 0.58, cy - w * 0.45); t.lineTo(cx + w * 0.58, cy - w * 0.45); t.lineTo(cx, cy + w * 0.55); t.closePath(); return t; }
      return new Rectangle2D.Double(cx - w * 0.45, cy - w * 0.45, w * 0.9, w * 0.9);
    };
    Shape outer = shape.apply(sz), inner = shape.apply(q);
    if (k.weight == Types.Weight.MEDIUM && edged) { inner = shape.apply(q * 0.86); java.awt.geom.AffineTransform t = java.awt.geom.AffineTransform.getTranslateInstance(0, -sz * 0.02); inner = t.createTransformedShape(inner); }
    float hair = (float) Math.max(1.0, sz * 0.06);
    g.setColor(new Color(0, 0, 0, 150)); g.setStroke(new BasicStroke(hair * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(outer);   // the dark outline
    if (edged) { g.setColor(Color.WHITE); g.fill(outer); }
    g.setColor(c); g.fill(edged ? inner : outer);
    if (knight) {   // crossed swords in white
      double a = q * 0.30; Rectangle2D b = inner.getBounds2D(); double mx = b.getCenterX(), my = b.getCenterY();
      g.setColor(Color.WHITE); g.setStroke(new BasicStroke((float) Math.max(1.2, sz * 0.09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Double(mx - a, my - a, mx + a, my + a)); g.draw(new java.awt.geom.Line2D.Double(mx - a, my + a, mx + a, my - a));
      double hl = a * 0.45;   // the hilts' cross-guards
      g.draw(new java.awt.geom.Line2D.Double(mx + a * 0.55 - hl / 2, my + a * 0.55 + hl / 2, mx + a * 0.55 + hl / 2, my + a * 0.55 - hl / 2));
      g.draw(new java.awt.geom.Line2D.Double(mx - a * 0.55 - hl / 2, my + a * 0.55 - hl / 2, mx - a * 0.55 + hl / 2, my + a * 0.55 + hl / 2));
    }
    g.dispose();
  }
  /** Whether the type's printed symbol has a white border (Medieval rule book and Crusades expansion, "Unit Symbols and
   *  Colors"; checked against the stickers). */
  static boolean whiteBorder(Types.Kind k) {
    switch (k) {
      case A: case AB: case TLBC: case W: case MXB: case SHC: case K: case TK: case HK: case HKC: case THKC: case HHKC: return true;
      default: return false;
    }
  }

  /** The classic module's label (core PieceLook): a counter framed in the army's colour, the unit's picture, its
   *  mnemonic in the top band and its strength on a white disc (Mark, 29 Dec 2026: "I would like the label ... options
   *  too"). */
  void paintLabel(Graphics2D g, Piece u, Point2D p, Decision d, BufferedImage im) {
    p = sharedUnitAt(u, p);   // the shared label size and place (core PieceSizes)
    double w = wMm(sizeKind(u)) * UPM, h = hMm(sizeKind(u)) * UPM, x = p.getX() - w / 2, y = p.getY() - h / 2, band = h * 0.2, side = h * 0.06;   // the Labels sizes (core v0.215.0)
    base(g, u, new Point2D.Double(p.getX(), p.getY() + h * 0.5), w * 1.25, R * 0.4, d);
    BufferedImage face = face(im);
    Composite old = g.getComposite();
    if (u.battled) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
    ccue.ui.PieceLook.labelCounterBevelled(g, face, sideColor(u.side), x, y, w, h, side, band, null);   // face-on, bevelled (core v0.244.0)
    noteShape(g, u, new Rectangle2D.Double(x, y, w, h));
    g.setComposite(old);
    ccue.ui.PieceSizes.codeMm(g, u.kind == null ? null : u.kind.name(), p.getX(), y + band / 2 + side / 2, UPM);   // the code in the numeral's form, one size on every label (core v0.215.0)
    double mx = x + side + 1, my = Math.max(y + band + 1, y + band / 2 + side / 2 + ccue.ui.PieceSizes.CODE_MM * UPM / 2 + 2);   // under the code
    if (u.special != null) { star(g, mx + 8, my + 8, 8); mx += 16; }
    for (String mk : new String[] { u.relic ? "relic_sm.png" : null, u.bow ? "marker-bow-circle.png" : null }) {
      BufferedImage m = mk == null ? null : Art.get(mk);
      if (m != null) { g.drawImage(m, (int) mx, (int) my, 16, 16, null); mx += 17; }
    }
    ccue.ui.PieceSizes.numeralMm(g, u.blocks, x + side, y + band, w - 2 * side, h - band - side, UPM);   // Medieval's numeral (core v0.197.0; Mark 17:38: "keep to the other labelling for single label and block displays")
  }
  static void star(Graphics2D g, double x, double y, double r) {
    Path2D s = new Path2D.Double();
    for (int i = 0; i < 10; i++) { double a = -Math.PI / 2 + i * Math.PI / 5, rr = i % 2 == 0 ? r : r * 0.45; if (i == 0) s.moveTo(x + rr * Math.cos(a), y + rr * Math.sin(a)); else s.lineTo(x + rr * Math.cos(a), y + rr * Math.sin(a)); }
    s.closePath();
    g.setColor(new Color(255, 205, 50)); g.fill(s); g.setColor(new Color(90, 60, 0)); g.setStroke(new BasicStroke(1.2f)); g.draw(s);
  }

  void paintLeader(Graphics2D g, Piece l, Point2D p, boolean attached, Decision d) {
    BufferedImage im = art(l);
    if ((shared() && !standards() || leaderBlock()) && !standingNow && im != null) {   // a tall Leader block (core PieceSizes)
      ccue.ui.PieceSizes.Kind k = ccue.ui.PieceSizes.Kind.LEADER;
      boolean mb = multi();   // the Blocks view: his block at GMT's 21 x 26 mm (true size), as before
      double w = (labels() ? k.labelW() : mb ? k.wMm : k.oneW()) * UPM, h = (labels() ? k.labelH() : mb ? k.hMm : k.oneH()) * UPM, dep = mb ? w * (1 - FACE_SHARE) : k.oneD() * UPM;   // Labels: the Labels size (core v0.215.0); One block 85% of it (core v0.238.0)
      if (shared() && !labels()) p = oneGround(p, h, uprightAt);   // his bottom edge on the board, flat or tilted
      if (!attached) base(g, l, new Point2D.Double(p.getX(), p.getY() + h * 0.42), w * 1.6, R * 0.4, d);
      else if (l.detached || (selected != null && selected == l.id) || (d != null && d.pieces.contains(l.id) && c.canAct(d.side) && d.kind != Kind.ORDER && ViewOptions.on(Opt.ORDER_HINTS)))
        base(g, l, new Point2D.Double(p.getX(), p.getY() + h * 0.42), w * 1.4, 16, d);
      double x = p.getX() - w / 2, y = p.getY() - h / 2;
      // no shadow in the flat views, Labels included (core "no shadows for flat views"; Mark, 30 Dec 2026, 21:56)
      if (!labels()) {   // One block: a block in his army's colour, the portrait filling its face less 1 mm (core v0.198.0), oneD deep (v0.238.0)
        paintBlockFace(g, leaderBlockColour(l), mb ? onBlockFaces.computeIfAbsent(im, i -> ccue.ui.PieceSizes.onBlock(stickerFace(i), k.wMm, k.hMm)) : oneFace(im, k), x, y, w, h, dep);
        noteShape(g, l, blockShape(x, y, w, h, dep));
        namePlate(g, l, p.getX() + dep / 2, y - dep);
        return;
      }
      AffineTransform at = new AffineTransform(); BufferedImage f = ccue.ui.Bevel.of(tallFace(im, l.side)); at.translate(x, y); at.scale(w / f.getWidth(), h / f.getHeight());
      Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.drawImage(f, at, null);
      noteArt(g, l, f, at);
      if (hint != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
      namePlate(g, l, p.getX(), y);
      return;
    }
    double sc = leaderScale(im, attached);
    double iw = (im == null ? 57 : im.getWidth()) * sc, ih = (im == null ? 57 : im.getHeight()) * sc;
    if (!attached) base(g, l, new Point2D.Double(p.getX(), p.getY() + ih * 0.42), iw * 1.6, R * 0.4, d);
    else if (l.detached || (selected != null && selected == l.id) || (d != null && d.pieces.contains(l.id) && c.canAct(d.side) && d.kind != Kind.ORDER && ViewOptions.on(Opt.ORDER_HINTS)))
      base(g, l, new Point2D.Double(p.getX(), p.getY() + ih * 0.42), iw * 1.4, 16, d);
    if (standards() && im != null) {   // a standard with his head, not a block (CCA UE; core LeaderMark)
      double s0 = standardDia(im, attached) / (attached ? 1.22 : 1.35), dia = s0 * (attached ? 1.22 : 1.35);
      double my = attached ? p.getY() : p.getY() - s0 * 0.7, footY = my + dia / 2 + dia * ccue.ui.LeaderMark.STAFF;
      paintLeaderBadge(g, l, im, new Point2D.Double(p.getX(), my), dia);
      if (ViewOptions.on(Opt.LEADER_NAMES) && l.name != null && !l.name.isEmpty())
        ccue.ui.LeaderMark.name(g, I18n.piece(g(), l), new Font("Serif", Font.BOLD | Font.ITALIC, attached ? 13 : 15), new Color(0x2a1d0a), p.getX(), my, dia);   // to the side of the medal
      return;
    } else {
    g.setColor(new Color(0, 0, 0, 55)); g.fill(new Rectangle2D.Double(p.getX() - iw / 2 + 3, p.getY() - ih / 2 + 3, iw, ih));
    if (im != null) g.drawImage(im, (int) (p.getX() - iw / 2), (int) (p.getY() - ih / 2), (int) iw, (int) ih, null);
    else { g.setColor(sideColor(l.side)); g.fill(new Rectangle2D.Double(p.getX() - iw / 2, p.getY() - ih / 2, iw, ih)); }
    noteArt(g, l, im, (int) (p.getX() - iw / 2), (int) (p.getY() - ih / 2), (int) iw, (int) ih);
    }
    namePlate(g, l, p.getX(), p.getY() - ih / 2);   // the cream plate above his piece (core LeaderName)
  }

  /** A leader's standard (its medal's width), sized against the unit block as in Ancients (Mark, 29 Dec 2026: "sized as in
   *  Ancients - relative to the block size"): CCA's medal is 0.76 of a unit block attached, 1.04 alone. Figures keep
   *  CCA's figure size. */
  static double standardDia(BufferedImage im, boolean attached) {
    if (figures()) return im.getWidth() * (attached ? LEADER_ATTACHED * 1.22 : LEADER_ALONE * 1.35);
    double bw = MOUNTED_MM * UPM;   // a mounted block's face at true size, in every blocks view
    return ccue.ui.LeaderMark.medal(bw, attached);
  }
  /** Whether an attached leader shows as a standard: the figures view, over a unit drawn as figures. */
  boolean standard(Piece l, Piece u) { return standards() && u != null && art(l) != null; }
  /** The leader's standard (core LeaderMark, look STANDARD, Mark 29 Dec 2026: "standard or block, that depends on
   *  available art"): his head in a round medal carried on a staff with ribbons of his army's colour. */
  void paintLeaderBadge(Graphics2D g, Piece l, BufferedImage im, Point2D p, double dia) { paintLeaderBadge(g, l, im, p, dia, dia * ccue.ui.LeaderMark.STAFF); }
  void paintLeaderBadge(Graphics2D g, Piece l, BufferedImage im, Point2D p, double dia, double staff) {
    ccue.ui.LeaderMark.standard(g, ccue.ui.LeaderMark.face("ccm:" + l.art, im, 0.11), sideColor(l.side), p.getX(), p.getY(), dia, staff);
    noteShape(g, l, standardShape(p.getX(), p.getY(), dia, staff));   // the standard as drawn (core PieceHit)
  }

  void paintTargetsInfo(Graphics2D g) {
    Decision d = g().decision();
    if (d == null || d.kind != Kind.COMBAT || selected == null || !c.canAct(d.side)) return;
    Piece a = g().piece(selected);
    for (Hex h : g().targets(a)) {
      int k = bonusDice(a, h), n = g().previewDice(a, h) + k;
      Point2D p = centre(h);
      double x = p.getX() + R * 0.5, y = p.getY() + R * 0.45;
      g.setColor(new Color(170, 20, 20)); g.fill(new Ellipse2D.Double(x - 15, y - 15, 30, 30));
      g.setColor(k > 0 ? new Color(0xe2ad2a) : Color.WHITE); g.setStroke(new BasicStroke(k > 0 ? 3.5f : 2f)); g.draw(new Ellipse2D.Double(x - 15, y - 15, 30, 30));
      g.setColor(Color.WHITE); g.setFont(new Font("SansSerif", Font.BOLD, 16)); drawCentred(g, String.valueOf(n), x, y + 6, 0);
      if (k > 0) {   // the Battlefield Action's dice, counted in and shown (Mark, 29 Dec 2026)
        String t = "+" + k; g.setFont(new Font("SansSerif", Font.BOLD, 11));
        double bx = x + 13, by = y - 13, bw = g.getFontMetrics().stringWidth(t) + 8;
        g.setColor(new Color(0xe2ad2a)); g.fill(new RoundRectangle2D.Double(bx - bw / 2, by - 8, bw, 16, 8, 8));
        g.setColor(new Color(0x3d2a00)); drawCentred(g, t, bx, by + 4, 0);
      }
    }
  }

  // ---------------------------------------------------------------- dice

  /** The die face pictures of the v4 module. */
  public static BufferedImage face(Face f) {
    switch (f) {
      case LIGHT: return Art.get("dice-light.png"); case MEDIUM: return Art.get("dice-medium.png"); case HEAVY: return Art.get("dice-heavy.png");
      case LEADER: return Art.get("dice-leader.png"); case FLAG: return Art.get("dice-banner.png"); default: return Art.get("dice-sword.png");
    }
  }
  // ---------------------------------------------------------------- dice thrown onto the battlefield (as CCA UE, CCSB UE)
  /** The thrown dice: core's {@code ccue.ui.Dice3D} drawn as GMT's black dice (17 mm with a 16 mm face, as CCA UE
   *  0.1.249; Mark, 30 Nov 2026), in opposite pairs as on GMT's dice: light/heavy, medium/flag, leader/swords. */
  static final ccue.ui.Dice3D<Face> DICE = ccue.ui.Dice3D.gmt(List.of(Face.LIGHT, Face.HEAVY, Face.MEDIUM, Face.FLAG, Face.LEADER, Face.SWORD), BoardCanvas::face);
  /** When each roll was first shown (roll index -> ms), for the throw; a roll already on show when the game was drawn
   *  (a load, a replay) lies at rest. */
  private final Map<Integer, Long> thrownAt = new HashMap<>(); private Game thrownGame;
  private final javax.swing.Timer diceTimer = new javax.swing.Timer(33, e -> { repaint(); diceFlight.stopWhenDown((javax.swing.Timer) e.getSource()); });
  /**
   * The battle's dice thrown onto the battlefield instead of the dice tray (Opt.DICE_ON_BOARD; CCN UE #189, CCA UE,
   * CCSB UE): each roll flies from the unit that rolled it, tumbles and settles beside its target with the rolled faces
   * up, true to size (17 mm against the 54 mm hex, at every zoom, as the board scales; Mark, 30 Nov 2026: "dice need to scale as the board scale"). The caption says who rolls while they fly
   * and the result once they have settled. They stay until the next roll; a click clears them, a drag moves them.
   */
  void paintBoardDice(Graphics2D g, Game gm, List<Game.Roll> show, int from) {
    if (show.isEmpty()) return;
    if (gm != thrownGame) { thrownGame = gm; thrownAt.clear(); for (int i = 0; i < gm.rolls.size(); i++) thrownAt.put(i, 0L); }
    long now = ccue.show.Clock.now();
    boolean anim = ViewOptions.on(Opt.ANIMATION);
    double unitsPerMm = ccue.ui.Dice3D.unitsPerMm(R * SQ3, ccue.ui.Dice3D.GMT_HEX_MM);
    ccue.ui.DiceLanding.Size sz = ccue.ui.DiceLanding.size(DICE.edge(unitsPerMm), scale, false);   // true to scale, never under 30 px
    double dieU = sz.dieU;
    Rectangle2D all = null; List<Rectangle2D> parts = new ArrayList<>(); boolean moving = false; long prevEnd = 0, until = 0;
    for (int b = 0; b < show.size(); b++) {
      Game.Roll r = show.get(b); int idx = from + b;
      Long t0 = thrownAt.get(idx);
      if (t0 == null) { t0 = anim ? Math.max(now, prevEnd) : 0L; thrownAt.put(idx, t0); }   // rolls of one step land one after another
      double t = t0 == 0 ? 99 : (now - t0) / 1000.0;
      if (t < 0) { moving = true; until = Math.max(until, t0 + 4000); continue; }
      List<Face> dice = r.faces;
      Hex th = null;
      if (r.targetId > 0) { Piece tp = gm.piece(r.targetId); th = tp.hex != null ? tp.hex : lastPos.get(tp.id); }
      Hex srcHex = srcHexOf(gm, r);
      Point2D src = srcHex == null ? null : centre(srcHex);
      // where they land: core DiceLanding (standard "Dice on the battlefield"; Mark, 29 Dec 2026: "adopt the CCN approach
      // as standard, just adjust icon images"): beside the target, never a die near the middle of a hex in the fight nor two
      // in one, so a unit's strength is never covered; every die in view; else two groups
      Set<Hex> keep = new LinkedHashSet<>(gm.battleHexes());
      if (th != null) keep.add(th);
      if (srcHex != null) keep.add(srcHex);
      List<Point2D> fight = new ArrayList<>(); for (Hex q : keep) fight.add(centre(q));
      List<Point2D> cands = new ArrayList<>();
      if (cwPos != null) cands.add(new Point2D.Double(cwPos.getX() + R, cwPos.getY() + R));   // dragged there by the player
      else if (th == null) cands.add(src != null ? src : new Point2D.Double(boardW() / 2, boardH() / 2));
      else {
        final Hex fth = th; final Point2D fsrc = src;
        List<Hex> near = new ArrayList<>(gm.board.neighbours(th));
        if (srcHex != null) for (Hex q : gm.board.neighbours(srcHex)) if (!near.contains(q)) near.add(q);
        near.sort(Comparator.comparingDouble(nb -> ccue.ui.DiceLanding.score(keep.contains(nb), gm.unitAt(nb) != null, gm.leaderAt(nb) != null,
            gm.board.neighbours(fth).contains(nb), fsrc != null ? centre(nb).distance(fsrc) : 0)));
        for (Hex q : near) cands.add(centre(q));
        if (cands.isEmpty()) cands.add(centre(th));
      }
      int n = dice.size();
      Rectangle2D vis = visibleBoard();
      ccue.ui.DiceLanding.Landing ld = ccue.ui.DiceLanding.place(cands, n, b, from, sz, R, boardW(), boardH(), vis, 0, 0, fight,
          q -> { for (int i = 0; i < n; i++) if (!vis.contains(q[i][0], q[i][1])) return false; return true; });
      double[][] pos = ld.pos; Point2D land = ld.land;
      lastDice = pos; lastKeep = keep;
      int perA = Math.min(3, Math.max(1, Math.min(ld.split, n))), rowsA = (Math.min(ld.split, n) + perA - 1) / perA;
      double rowW = perA * dieU + (perA - 1) * sz.gap;
      double x0 = land.getX() - rowW / 2 + dieU / 2, y0 = land.getY() - (rowsA - 1) * sz.rowH / 2;
      if (src == null) src = new Point2D.Double(land.getX() + R * 2, land.getY() - R);
      src = new Point2D.Double(Math.max(dieU, Math.min(boardW() - dieU, src.getX())), Math.max(dieU * 1.3, Math.min(boardH() - dieU, src.getY())));
      List<ccue.ui.Dice3D.Throw<Face>> throwsL = new ArrayList<>(); double end = 0;
      for (int i = 0; i < n; i++) {
        double lx = pos[i][0], ly = pos[i][1];
        ccue.ui.Dice3D.Throw<Face> d = DICE.toss(dice.get(i), src.getX(), src.getY(), lx, ly, idx * 104729L + i, i * 0.06);
        throwsL.add(d); end = Math.max(end, d.end());
      }
      if (t0 > 0) prevEnd = t0 + (long) ((end + 0.4) * 1000);
      if (t0 > 0) until = Math.max(until, prevEnd);
      List<ccue.ui.Dice3D.Throw<Face>> order = new ArrayList<>(throwsL); final double tt = t; order.sort(Comparator.comparingDouble(d -> d.landed(tt) ? 0 : 1));
      Graphics2D gd = (Graphics2D) g.create();
      gd.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      boolean settled = t >= end + 0.15;
      if (!settled) moving = true;
      // the dice that took effect ringed on the table round their base, a hit red and a flag yellow (core DiceEffect and
      // DiceLanding.ring; option, off by default, as CCN): no overkill, no flags on a unit the hits eliminated, none ignored
      if (settled && ViewOptions.on(Opt.RING_DICE)) {
        int[] eff; try { eff = DiceEffect.of(gm, idx); } catch (RuntimeException ex) { eff = new int[] { 0, 0 }; }
        int hitsLeft = eff[0], flagsLeft = eff[1];
        for (ccue.ui.Dice3D.Throw<Face> d : throwsL) {
          boolean hit = r.hitFaces != null && r.hitFaces.contains(d.face), flag = !hit && d.face == Face.FLAG;
          if (hit) { if (hitsLeft <= 0) continue; hitsLeft--; } else if (flag) { if (flagsLeft <= 0) continue; flagsLeft--; } else continue;
          ccue.ui.DiceLanding.ring(gd, d.lx, d.ly, dieU, hit);
        }
      }
      for (ccue.ui.Dice3D.Throw<Face> d : order) DICE.paint(gd, d, t, dieU);
      String cap; try { cap = settled && r.result != null ? I18n.r(gm, r.result) : r.title != null ? I18n.r(gm, r.title) : ""; } catch (RuntimeException e) { cap = ""; }
      Rectangle2D box = ccue.ui.DiceLanding.box(x0, y0, perA, rowsA, sz);
      if (ld.split < n) for (int i = ld.split; i < n; i++) box.add(new Rectangle2D.Double(pos[i][0] - dieU * 0.9, pos[i][1] - dieU * 0.9, dieU * 1.8, dieU * 1.8));
      if (n == 0 && (cap == null || cap.isEmpty())) cap = I18n.t("ui.board.noDice");
      if (cap != null && !cap.isEmpty()) {
        List<Shape> fightShapes = new ArrayList<>(); for (Hex q : keep) fightShapes.add(hexPath(centre(q), R));
        Rectangle2D cr = ccue.ui.DiceLanding.caption(gd, cap, land.getX(), box, fightShapes, boardH(), r.side == null ? null : sideColor(r.side), R, scale);
        parts.add((Rectangle2D) box.clone()); if (cr != null) parts.add(cr);
        box.add(cr);
      } else parts.add((Rectangle2D) box.clone());
      gd.dispose();
      if (all == null) all = box; else all.add(box);
    }
    cwParts = parts;   // a press counts only on a roll's dice or its caption (core v0.202.0), never on a unit between them
    cwBounds = all;   // a click clears them (until the next roll), a drag moves them, as the combat window
    diceMoving = moving;
    if (moving && !film && until > 0) diceFlight.thrown(until - ccue.show.Clock.now());   // lands at the last die's landing time
    if (moving && !film) { if (!diceTimer.isRunning()) diceTimer.start(); } else diceTimer.stop();
  }
  /** The hex of the piece that rolled (the roll's title names it first), or null. */
  Hex srcHexOf(Game gm, Game.Roll r) {
    if (r.title == null || r.title.args.length == 0 || !(r.title.args[0] instanceof ccue.engine.Msg.Ref)) return null;
    try { Piece pc = gm.piece(((ccue.engine.Msg.Ref) r.title.args[0]).id()); return pc.hex != null ? pc.hex : lastPos.get(pc.id); } catch (RuntimeException e) { return null; }
  }
  /** The part of the battlefield seen (board units, upright view); the whole board before the canvas has a size. */
  Rectangle2D visibleBoard() {
    if (getWidth() <= 0 || getHeight() <= 0) return new Rectangle2D.Double(0, 0, boardW(), boardH());
    Rectangle2D v = new Rectangle2D.Double(-ox / scale, -oy / scale, getWidth() / scale, getHeight() / scale);
    return v.createIntersection(new Rectangle2D.Double(0, 0, boardW(), boardH()));
  }
  /** The last dice placed and the fight's hexes (for the harness's dice check). */
  double[][] lastDice; Set<Hex> lastKeep;
  /** The combat window: every roll of the current battle (attack, battle back, leader checks…), stacked beside the target. */
  /** The combat window's place (board units) while painted, a position the player dragged it to, and the rolls it was closed at. */
  final Set<Hex> cwOcc = new HashSet<>();
  /** Dice on the battlefield: each roll's dice and each caption, the only places that take a press (null: the window). */
  List<Rectangle2D> cwParts;
  Rectangle2D cwBounds; Point2D cwPos; String cwClosedAt, cwPosBattle; Point cwPress; boolean cwMoved;
  /**
   * Hexes the window must not cover, weighted: the battle's own hexes (attacker, target, defender, ambusher, vacated hex)
   * are never covered if any place avoids them; hexes within 2 of them (retreats, evades, advances, Ambush and support)
   * are avoided where possible; then any other unit or leader. Cost of putting the window at (x, y).
   */
  double cwCost(Game gm, Set<Hex> core, double x, double y, double w, double hgt) {
    Rectangle2D rc = new Rectangle2D.Double(x - 4, y - 4, w + 12, hgt + 14);   // with its shadow and a margin
    double cost = 0;
    for (Hex h : gm.board.allHexes()) {
      Point2D c = centre(h);
      Rectangle2D hr = new Rectangle2D.Double(c.getX() - R * 0.8, c.getY() - R * 0.8, R * 1.6, R * 1.6);
      if (!rc.intersects(hr)) continue;
      int d = 99; for (Hex k : core) d = Math.min(d, Board.distance(h, k));
      boolean occupied = cwOcc.contains(h);
      if (d == 0) cost += 1000;
      else if (d == 1) cost += occupied ? 60 : 25;
      else if (d == 2) cost += occupied ? 30 : 8;
      else if (occupied) cost += 4;
    }
    // stay on the part of the board in view
    double vx = -ox / scale, vy = -oy / scale, vw = getWidth() / scale, vh = getHeight() / scale;
    if (getWidth() > 0 && !new Rectangle2D.Double(vx, vy, vw, vh).contains(new Rectangle2D.Double(x, y, w, hgt))) cost += 300;
    return cost;
  }
  /** The clearest place for the window: candidates around the battle and across the board, cheapest first, then nearest. */
  double[] cwPlace(Game gm, Set<Hex> core, Point2D at, double w, double hgt) {
    double bw = boardW(), bh = boardH();
    double[] best = null; double bestCost = Double.MAX_VALUE;
    List<double[]> cand = new ArrayList<>();
    double[] dxs = { R * 2.2, -R * 2.2 - w, R * 3.6, -R * 3.6 - w, -w / 2 };
    double[] dys = { -hgt / 2, -hgt - R * 1.8, R * 1.8, -hgt - R * 3.2, R * 3.2 };
    for (double dx : dxs) for (double dy : dys) cand.add(new double[] { at.getX() + dx, at.getY() + dy });
    for (double fx = 0; fx <= 1.0001; fx += 0.125) for (double fy = 0; fy <= 1.0001; fy += 0.125) cand.add(new double[] { 10 + fx * (bw - w - 20), 10 + fy * (bh - hgt - 20) });
    for (double[] c : cand) {
      double x = Math.max(10, Math.min(c[0], bw - w - 10)), y = Math.max(10, Math.min(c[1], bh - hgt - 10));
      double dist = Math.hypot(x + w / 2 - at.getX(), y + hgt / 2 - at.getY());
      double cost = cwCost(gm, core, x, y, w, hgt) + dist / 400;   // ties go to the place nearest the battle
      if (cost < bestCost) { bestCost = cost; best = new double[] { x, y }; }
    }
    return best;
  }
  /** Identifies what the window shows: closing hides it until another roll is made. */
  String rollsKey() { Game gm = g(); return gm == null ? "" : gm.historySize() > 0 ? gm.rolls.size() + "@" + gm.turnRollStart : ""; }
  boolean cwHit(Point p) {
    if (cwBounds == null) return false;
    if (cwParts != null) return ccue.ui.DiceLanding.pressed(cwParts, r -> r.contains(toBoardUpright(p.x, p.y, new Point2D.Double(r.getCenterX(), r.getCenterY()))));
    return cwBounds.contains(toBoardUpright(p.x, p.y, new Point2D.Double(cwBounds.getCenterX(), cwBounds.getCenterY())));
  }
  void paintCombatWindow(Graphics2D g) {
    Game gm = g();
    cwBounds = null; cwParts = null;
    if (!ViewOptions.on(Opt.COMBAT_WINDOW)) return;
    if (rollsKey().equals(cwClosedAt)) return;   // closed by the player until the next roll
    if (film && gm.rolls.size() <= filmRollsSeen) return;   // a film skipped ahead: no dice of the stretch it left out
    int from = Math.max(gm.battleRollStart, gm.turnRollStart);
    seenFrom = from; seenSize = gm.rolls.size();
    List<Game.Roll> show;
    long now = ccue.show.Clock.now();
    if (gm.rolls.size() <= gm.turnRollStart && heldUntil > now && ownStepAt < heldUntil - HOLD_MS - FADE_MS && heldTo <= gm.rolls.size()) {
      show = gm.rolls.subList(heldFrom, heldTo);   // the last turn's dice, held for both players to see, then faded
      seenFrom = heldFrom; seenSize = heldTo;
      float a = (float) Math.min(1.0, (heldUntil - now) / (double) FADE_MS);
      g = (Graphics2D) g.create(); g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
    } else {
    if (from >= gm.rolls.size()) {               // nothing rolled yet in this battle: keep the previous roll of this turn on show
      if (gm.rolls.size() <= gm.turnRollStart) return;
      from = gm.rolls.size() - 1;
    }
    show = gm.rolls.subList(Math.max(from, gm.rolls.size() - 4), gm.rolls.size());
    }
    if (ViewOptions.on(Opt.DICE_ON_BOARD)) { paintBoardDice(g, gm, show, gm.rolls.size() - show.size()); return; }
    Game.Roll first = show.get(0);
    Point2D at = new Point2D.Double(boardW() / 2, boardH() / 2);
    cwOcc.clear(); for (Piece p : gm.pieces()) if (!p.gone && p.hex != null) cwOcc.add(p.hex);
    Set<Hex> core = new LinkedHashSet<>(gm.battleHexes());
    for (Game.Roll r : show) if (r.targetId > 0) { Piece t = gm.piece(r.targetId); Hex th = t.hex != null ? t.hex : lastPos.get(t.id); if (th != null) core.add(th); }
    if (first.targetId > 0) { Piece t = gm.piece(first.targetId); Hex th = t.hex != null ? t.hex : lastPos.get(t.id); if (th != null) at = centre(th); }
    else if (!core.isEmpty()) at = centre(core.iterator().next());
    int dw = 46, maxN = 1; for (Game.Roll r : show) maxN = Math.max(maxN, r.faces.size());
    double w = Math.max(440, maxN * (dw + 6) + 30), h = 124, total = h * show.size() + 6 * (show.size() - 1);
    String battle = gm.battleRollStart + "@" + gm.turnRollStart;
    double x, y;
    if (cwPos != null && (battle.equals(cwPosBattle) || cwCost(gm, core, cwPos.getX(), cwPos.getY(), w, total) < 25)) {
      // dragged by the player: kept for this battle, and later while it covers nothing in the battle under way
      x = Math.max(-w + 60, Math.min(cwPos.getX(), boardW() - 60)); y = Math.max(0, Math.min(cwPos.getY(), boardH() - 40));
    } else {
      double[] best = cwPlace(gm, core, at, w, total); x = best[0]; y = best[1];
    }
    cwBounds = new Rectangle2D.Double(x, y, w, total);
    double y0 = y;
    for (Game.Roll r : show) { paintRollBox(g, r, x, y, w, h, dw); y += h + 6; }
    // close mark (the whole window closes on a click; drag it by any part to move it)
    g.setColor(Color.WHITE); g.setStroke(new BasicStroke(2.4f));
    double cx = x + w - 20, cy = y0 + 15;
    g.draw(new Line2D.Double(cx - 6, cy - 6, cx + 6, cy + 6)); g.draw(new Line2D.Double(cx - 6, cy + 6, cx + 6, cy - 6));
  }
  void paintRollBox(Graphics2D g, Game.Roll r, double x, double y, double w, double h, int dw) {
    RoundRectangle2D box = new RoundRectangle2D.Double(x, y, w, h, 16, 16);
    g.setColor(new Color(0, 0, 0, 90)); g.fill(new RoundRectangle2D.Double(x + 5, y + 6, w, h, 16, 16));
    g.setColor(new Color(0xf6f0dc)); g.fill(box);
    Color sc = r.side == null ? Color.DARK_GRAY : sideColor(r.side);
    g.setColor(sc); g.fill(new RoundRectangle2D.Double(x, y, w, 30, 16, 16)); g.fill(new Rectangle2D.Double(x, y + 15, w, 15));
    g.setColor(new Color(0x8c7a52)); g.setStroke(new BasicStroke(2f)); g.draw(box);
    g.setColor(Color.WHITE); g.setFont(new Font("SansSerif", Font.BOLD, 13));
    drawClipped(g, I18n.r(g(), r.title), x + 12, y + 20, w - 44);
    double dx = x + 15;
    for (Face f : r.faces) {
      BufferedImage im = face(f);
      if (im != null) g.drawImage(im, (int) dx, (int) (y + 38), dw, dw, null);
      else { g.setColor(Color.GRAY); g.fillRect((int) dx, (int) (y + 38), dw, dw); }
      dx += dw + 6;
    }
    if (r.faces.isEmpty()) { g.setColor(Color.DARK_GRAY); g.setFont(new Font("SansSerif", Font.ITALIC, 13)); g.drawString(I18n.t("ui.board.noDice"), (float) x + 15, (float) y + 66); }
    g.setColor(new Color(0x3a2a10)); g.setFont(new Font("SansSerif", Font.BOLD, 13));
    drawClipped(g, I18n.r(g(), r.result), x + 15, y + h - 13, w - 30);
  }

  static void drawClipped(Graphics2D g, String s, double x, double y, double w) {
    FontMetrics fm = g.getFontMetrics();
    if (fm.stringWidth(s) > w) { while (s.length() > 2 && fm.stringWidth(s + "…") > w) s = s.substring(0, s.length() - 1); s = s + "…"; }
    g.drawString(s, (float) x, (float) y);
  }
  static void drawCentred(Graphics2D g, String s, double x, double y, int halo) {
    FontMetrics fm = g.getFontMetrics(); float sx = (float) (x - fm.stringWidth(s) / 2.0);
    Color c0 = g.getColor();
    if (halo > 0) {
      g.setColor(new Color(255, 255, 240, 210));
      for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) g.drawString(s, sx + dx * 1.6f, (float) y + dy * 1.6f);
    }
    g.setColor(c0);
    g.drawString(s, sx, (float) y);
  }

  // ---------------------------------------------------------------- pinned aids (right-click › Show the unit's aid)

  void paintAids(Graphics2D g) {
    Game gm = g();
    for (Iterator<Integer> it = aids.iterator(); it.hasNext();) {
      Piece u = gm.piece(it.next());
      if (u.gone || u.hex == null) { it.remove(); continue; }
      JLabel lab = new JLabel("<html>" + MiniAid.unit(gm, u) + "<br><font size=2>" + I18n.t("ui.board.aidCloseHint") + "</font></html>");
      lab.setOpaque(true); lab.setBackground(new Color(0xf6f0dc));
      lab.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(sideColor(u.side), 3), BorderFactory.createEmptyBorder(2, 4, 2, 4)));
      BufferedImage sticker = art(u);
      Dimension d = lab.getPreferredSize();
      int iw = sticker == null ? 0 : 58;
      Point2D bp = centre(u.hex);
      Point2D p = toScreen(bp.getX(), bp.getY());
      double rr = R * scaleAt(bp);
      double w = d.width + iw, h = Math.max(d.height, iw);
      double x = p.getX() + rr * 0.9, y = p.getY() - h / 2;
      if (x + w > getWidth() - 4) x = p.getX() - rr * 0.9 - w;
      y = Math.max(4, Math.min(y, getHeight() - h - 4));
      g.setColor(new Color(0, 0, 0, 80)); g.fill(new Rectangle2D.Double(x + 4, y + 5, w, h));
      g.setColor(new Color(0xf6f0dc)); g.fill(new Rectangle2D.Double(x, y, w, h));
      if (sticker != null) g.drawImage(sticker, (int) x + 3, (int) (y + (h - 52) / 2), 52, 52 * sticker.getHeight() / sticker.getWidth(), null);
      lab.setSize(d);
      Graphics2D lg = (Graphics2D) g.create((int) (x + iw), (int) y, d.width, d.height);
      lab.paint(lg); lg.dispose();
    }
  }

  // ---------------------------------------------------------------- hover

  String hoverHtml(Hex at) {
    Game gm = g();
    StringBuilder sb = new StringBuilder("<html>");
    boolean full = ViewOptions.on(Opt.ACCESSIBLE_TEXT);
    Piece u = gm.unitAt(at), l = gm.leaderAt(at);
    // plain open ground names no place: the hover starts with the pieces, and an empty open hex has none at all (Mark,
    // 29 Dec 2026: "mouseovers do not need to start clear / open ground unless a modifying terrain feature is present")
    String lbl = gm.board.label(at);
    boolean plain = gm.board.terrain(at).name().equals("CLEAR") && (lbl == null || lbl.isEmpty()) && !full;
    if (!plain) sb.append("<b>").append(I18n.cap(full ? I18n.describe(gm, at) : I18n.place(gm, at))).append("</b><br>");
    int bare = sb.length();
    if (u != null) {
      sb.append(MiniAid.unit(gm, u));
      if (u.ordered) sb.append("<br><font size=2>").append(I18n.t("ui.board.hover.ordered")).append(u.moved > 0 ? I18n.t("ui.board.stateMoved", u.moved) : "")
        .append(u.battled ? I18n.t("ui.board.stateBattled") : u.noBattle ? I18n.t("ui.board.stateMayNotBattle") : "").append("</font>");
    } else if (l != null) sb.append(I18n.t("ui.board.hover.leaderAlone", I18n.piece(gm, l))).append(l.ordered ? I18n.t("ui.board.hover.leaderOrdered") : "");
    { Piece k = gm.royalAt(at); if (k != null) {   // King Henry VI: who he is and his rule (Mark, 31 Dec 2026: "the rule should be included in the mouse over")
      if (u == null) sb.append(sb.length() > bare ? "<br>" : "").append(I18n.t("ui.board.hover.royal", I18n.piece(gm, k)));
      sb.append("<br><font size=2>").append(I18n.t("ui.board.hover.royalRule")).append("</font>"); } }
    { Piece w = gm.wagonAt(at); if (w != null) sb.append(sb.length() > bare ? "<br>" : "").append("<b>").append(I18n.piece(gm, w)).append("</b>").append(w.ordered ? I18n.t("ui.board.hover.leaderOrdered") : "").append("<br><font size=2>").append(I18n.t(gm.scenario.option("BAGGAGE_TRAIN", w.side) ? "ui.aid.baggageTrain" : "ui.aid.wagon")).append(w.stallUntil != 0 && w.stallUntil == gm.sideTurns(w.side) + 1 ? "<br>" + I18n.t("ui.aid.baggageStalled") : "").append("</font>"); }   // 2C05; JB03
    { String tt = MiniAid.terrain(gm, at); if (!tt.isEmpty()) sb.append(sb.length() > bare ? "<hr>" : "").append(tt); }
    for (int i = 0; i < gm.scenario.holds.size(); i++) {   // a hold objective: its banners and who holds it (from the set-up on)
      Scenario.Hold hd = gm.scenario.holds.get(i);
      if (!hd.hexes.contains(at)) continue;
      Side by = gm.heldView().get(i);
      sb.append("<br><b>").append(I18n.t("ui.hold.objective", hd.banners)).append("</b><br>")
        .append(by == null ? I18n.t("ui.hold.notHeld") : I18n.t(gm.alreadyHeld(i) && gm.turn() == 0 ? "ui.hold.heldFromSetUp" : "ui.hold.heldBy", I18n.side(gm, by)));
      Piece rk = gm.royalAt(at); if (rk != null && hd.side != null) sb.append("<br><font size=2>").append(I18n.t("ui.hold.royal", I18n.side(gm, hd.side), I18n.piece(gm, rk))).append("</font>");
    }
    Decision d = gm.decision();
    if (d != null && d.kind == Kind.COMBAT && selected != null) {
      Piece a = gm.piece(selected);
      if (gm.targets(a).contains(at)) { int k = bonusDice(a, at); sb.append("<br><font color='#aa1111'><b>").append(I18n.t("ui.dice", gm.previewDice(a, at) + k)).append("</b></font>"); if (k > 0) sb.append(" ").append(I18n.t("ui.bfa.inDice", k, I18n.t("SHOWER".equals(attackBonus) ? "bfa.SHOWER_SHOOTING" : "bfa.BATTLE_BONUS"))); }
    }
    if (plain && sb.length() == bare) return null;   // nothing here worth a hover
    return sb.append("</html>").toString();
  }

  /** The hover (core UnitDetails, v0.224.0; Mark, 1 Jan 2027: "leave on/off for the simple summary (on by default),
   *  Shift for the full popup is always on"): the small label (army, type and strength) at rest while Unit summary on
   *  hover is on, with a faint "Hold Shift for details" until the player has used Shift three times; the full card
   *  (enlarged pieces, every detail) while Shift is held, whatever the setting; never the full card on hover alone. The full card for a unit sits beside its hex and its neighbours. An
   *  objective's hex gives its own short hover while HOVER_OBJECTIVES is on, whatever Unit details says. */
  void showHover() {
    if (hover == null || g() == null || !isShowing()) return;
    Game gm = g();
    Piece u = gm.unitAt(hover), l = gm.leaderAt(hover);
    ccue.ui.HoverLevel lv = ccue.ui.UnitDetails.full() ? ccue.ui.HoverLevel.FULL : ccue.ui.UnitDetails.any() ? ccue.ui.HoverLevel.SUMMARY : ccue.ui.HoverLevel.NONE;
    String html;
    if (lv == ccue.ui.HoverLevel.FULL) { html = hoverHtml(hover); if (html == null) return; ccue.ui.UnitDetails.shownFull(); }   // counts toward the Shift hint going (core v0.224.0)
    else {
      StringBuilder sb = new StringBuilder();
      if (lv == ccue.ui.HoverLevel.SUMMARY && (u != null || l != null)) {
        Piece p = u != null ? u : l;
        sb.append("<b>").append(BattleNotes.esc(I18n.side(gm, p.side))).append("</b><br>").append(BattleNotes.esc(I18n.piece(gm, p)));
        if (u != null) sb.append(" \u00b7 ").append(I18n.t("ui.hover.blocks", u.blocks));
        if (u != null && l != null) sb.append("<br>").append(BattleNotes.esc(I18n.piece(gm, l)));
        if (ccue.ui.UnitDetails.hint()) sb.append("<br><span style='color:#8a7f66'><small>").append(BattleNotes.esc(I18n.t("ui.unitDetails.hint"))).append("</small></span>");   // until Shift is found (core v0.224.0)
      }
      String obj = ViewOptions.on(Opt.HOVER_OBJECTIVES) ? objectiveHover(gm, hover) : "";
      if (!obj.isEmpty()) sb.append(sb.length() > 0 ? "<br>" : "").append(obj);
      if (sb.length() == 0) return;
      html = "<html>" + sb + "</html>";
      u = null; l = null;   // the summary and the objective's hover are words only
    }
    Point sp = new Point(lastMouse); SwingUtilities.convertPointToScreen(sp, this);
    JComponent card = Magnifier.piece(u == null ? null : art(u), l == null ? null : art(l), html);
    Window w = SwingUtilities.getWindowAncestor(this);
    if ((u != null || l != null) && w != null && w.isShowing()) {   // a unit's full details: beside its hex and its neighbours (core UnitDetails.place)
      Point2D cc = centre(hover), ts = toScreen(cc.getX(), cc.getY());
      Point us = new Point((int) Math.round(ts.getX()), (int) Math.round(ts.getY())); SwingUtilities.convertPointToScreen(us, this);
      Magnifier.show(this, "full" + hover, card, ccue.ui.UnitDetails.place(card.getPreferredSize(), us, R * scaleAt(cc), new Rectangle(w.getLocationOnScreen(), w.getSize())));
      return;
    }
    Magnifier.show(this, hover, card, new Point(sp.x + 22, sp.y + 22), buttonsLeft());
  }
  /** A hold objective's place, banners and holder, or "". */
  String objectiveHover(Game gm, Hex at) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < gm.scenario.holds.size(); i++) {
      Scenario.Hold hd = gm.scenario.holds.get(i);
      if (!hd.hexes.contains(at)) continue;
      Side by = gm.heldView().get(i);
      if (sb.length() > 0) sb.append("<br>");
      sb.append("<b>").append(BattleNotes.esc(BannerTrackCcm.holdName(gm, hd))).append("</b>: ").append(I18n.t("ui.hold.objective", hd.banners)).append("<br>")
        .append(by == null ? I18n.t("ui.hold.notHeld") : I18n.t(gm.alreadyHeld(i) && gm.turn() == 0 ? "ui.hold.heldFromSetUp" : "ui.hold.heldBy", I18n.side(gm, by)));
    }
    return sb.toString();
  }

  // ---------------------------------------------------------------- input

  /** Why the rules refuse the picked unit the hex under the pointer (core RulesNote, cached while the pointer stays), or null. */
  final ccue.engine.RulesNote.Hover<Game, Piece, Hex> ruleHover = new ccue.engine.RulesNote.Hover<>(RuleNotes.SOURCE);
  String ruleNoteAt(Hex h) {
    Game gm = g(); if (gm == null || h == null || selected == null || recallMode) { ruleHover.clear(); return null; }
    Decision d = gm.decision(); if (d == null || !c.canAct(d.side)) return null;
    Piece p = gm.piece(selected); if (p == null) return null;
    return ruleHover.at(gm, p, RuleNotes.kindNow(gm), h, gm.historySize());
  }
  void click(Hex h, MouseEvent e) {
    Game gm = g(); Decision d = gm.decision();
    if (d == null) return;
    if (overrideMovePiece != null) { String id = overrideMovePiece; overrideMovePiece = null; panel.overrideWithReason("PLACE", id, h.toString()); return; }
    if (manualMovePiece != null) { String id = manualMovePiece; manualMovePiece = null; manual("PLACE", id, h.toString()); return; }
    if (manualAttacker != null) {   // Manual: the target of a combat by hand
      int at = manualAttacker; manualAttacker = null;
      Piece t = gm.unitAt(h) != null ? gm.unitAt(h) : gm.leaderAt(h);
      if (t != null && t.side != gm.piece(at).side) panel.manualCombat(gm.piece(at), t); else panel.flash(I18n.t("ui.manual.noTarget"));
      return;
    }
    if (!c.canAct(d.side)) return;
    if (e.getClickCount() >= 2) flushUnorder(false);   // the second click of a double-click: the order waiting to be taken back stays
    else if (orderWait.waiting()) { flushUnorder(true); gm = g(); d = gm.decision(); if (d == null || !c.canAct(d.side)) return; }   // another click: the take-back happens first
    if (e.getClickCount() >= 2 && skipToNextPhase(gm, d, h, e)) return;   // double-click: on to the next phase
    Piece u = gm.unitAt(h), l = gm.leaderAt(h);
    boolean leaderClick = l != null && onLeader(h, e);
    switch (d.kind) {
      case ORDER: {
        // the hex orders its unit (an attached leader goes with it); a click on the leader's own block orders the leader
        // separately (to detach)
        Piece p = leaderClick ? l : u != null ? u : l;
        Piece wg = gm.wagonAt(h);   // 2C05: the baggage wagon, when the hex has nothing else that may take the order
        if (wg != null && (p == null || (!p.ordered && !p.detached && !d.pieces.contains(p.id))) && (wg.ordered || d.pieces.contains(wg.id))) p = wg;
        if (p == null) return;
        if (orderSwap == null && (p.ordered || p.detached) && p.side == d.side) { orderedClick(gm, d, p, e); return; }   // core OrderedClick (v0.251.0): the order taken back, visibly
        if ((orderSwap != null || ordersFull(gm, d)) && fullOrdersClick(gm, d, p)) return;   // every order given: a swap
        if (!p.ordered && !p.detached && !d.pieces.contains(p.id)) {
          if (p == u && l != null && d.pieces.contains(l.id)) p = l;   // only the leader can take an order
          else { if (p.side == d.side) panel.flash(I18n.t("ui.order.nothing", I18n.piece(gm, p))); return; }   // never a silent click (core v0.251.0)
        }
        toggleOrder(p); return;
      }
      case END_ACTIONS: {
        if (selected != null && gm.leaderMoves(gm.piece(selected)).containsKey(h)) { int id = selected; selected = null; act(new Action(Action.Type.MOVE, String.valueOf(id), h.toString())); return; }
        selected = l != null && d.pieces.contains(l.id) && !Objects.equals(selected, l.id) ? l.id : null;
        repaint(); panel.refresh(); return;
      }
      case AMBUSH: if (u != null && d.pieces.contains(u.id)) act(new Action(Action.Type.SELECT_PIECE, String.valueOf(u.id))); return;
      case MOVE: {
        if (recallMode && selected != null && gm.recallDestinations(gm.piece(selected)).containsKey(h)) {
          int id = selected; selected = null; recallMode = false;
          act(new Action(Action.Type.MOVE, String.valueOf(id), h.toString(), "RECALL")); repaint(); return;
        }
        if (recallMode) { selected = u != null && gm.canRecall(u) ? u.id : null; repaint(); panel.refresh(); return; }
        if (selected != null && gm.destinations(gm.piece(selected)).containsKey(h)) {
          int id = selected; selected = null;
          act(new Action(Action.Type.MOVE, String.valueOf(id), h.toString()));
          Decision nd = g().decision();   // the unit can move on (Move-Fire-Move, a leader joining…): keep it picked
          if (nd != null && nd.kind == Kind.MOVE && nd.pieces.contains(id) && !g().destinations(g().piece(id)).isEmpty()) selected = id;
          repaint(); return;
        }
        if (enemyClick(gm, d, h, u, l, e)) return;   // an enemy one of the ordered units can battle: on to combat (CLICK_THROUGH)
        if (selected != null && u == null && l == null) {   // a picked unit, an empty hex it may not reach: why not (core RulesNote)
          String rn = ccue.engine.RulesNote.note(RuleNotes.SOURCE, gm, gm.piece(selected), ccue.engine.RulesNote.Kind.MOVE, h);
          if (rn != null) { panel.flash(rn); return; }
        }
        Integer pick = null;
        if (leaderClick && (d.pieces.contains(l.id) || gm.canUnorder(l))) pick = l.id;
        else if (u != null && (d.pieces.contains(u.id) || gm.canUnorder(u))) pick = u.id;
        else if (l != null && (d.pieces.contains(l.id) || gm.canUnorder(l))) pick = l.id;
        else { Piece wg = gm.wagonAt(h); if (wg != null && (d.pieces.contains(wg.id) || gm.canUnorder(wg))) pick = wg.id; }   // 2C05
        selected = Objects.equals(pick, selected) ? null : pick; repaint(); panel.refresh(); return;
      }
      case COMBAT: {
        if (selected != null && gm.targets(gm.piece(selected)).contains(h)) { attack(selected, h); return; }
        if (selected != null && u != null && u.side != gm.piece(selected).side) {   // an enemy it may not battle: why not (core RulesNote)
          String rn = ccue.engine.RulesNote.note(RuleNotes.SOURCE, gm, gm.piece(selected), ccue.engine.RulesNote.Kind.ATTACK, h);
          if (rn != null) { panel.flash(rn); return; }
        }
        selected = (u != null && (d.pieces.contains(u.id) || gm.canUnorder(u)) && !Objects.equals(selected, u.id)) ? u.id : null;   // an ordered unit may be picked to take its order back
        // a unit that can't battle says why (core battle.whyNot, v0.206.0; CCN #195): an ordered unit of the side in combat
        // with no battle, or one whose every target gives no battle dice
        if (u != null && selected != null && selected == u.id && u.side == d.side) {
          if (!d.pieces.contains(u.id)) { String why = RuleNotes.rule(gm.whyNoBattle(u)); if (why != null) panel.flash(why); }
          else if (gm.noDiceAnywhere(u)) panel.flash(I18n.t("ui.board.noDiceAll", I18n.piece(gm, u)));
        } else if (u != null && selected == null && u.side == d.side && u.ordered && !d.pieces.contains(u.id) && !gm.canUnorder(u)) {
          String why = RuleNotes.rule(gm.whyNoBattle(u)); if (why != null) panel.flash(why);
        }
        repaint(); panel.refresh(); return;
      }
      case RESPOND: {
        if (u == null || u.id != d.subject) return;
        JPopupMenu m = new JPopupMenu();
        for (String o : d.options) m.add(item(GamePanel.respondLabel(o), () -> act(new Action(Action.Type.RESPOND, o))));
        m.show(this, e.getX(), e.getY()); return;
      }
      case IGNORE_FLAGS: {   // point-and-click retreat: a lit end hex answers the flags and makes the whole retreat
        RetreatEnd re = retreatEnds(gm, d).get(h);
        if (re != null) { for (String[] a : re.acts) { Decision nd = g().decision(); if (nd == null || !c.canAct(nd.side) || ("RETREAT".equals(a[0]) && (nd.kind != Kind.RETREAT || nd.subject != d.subject))) break; act(new Action(Action.Type.valueOf(a[0]), a[1])); } return; }   // a marsh check on the way may end it early
        if (u != null && u.id == d.subject) ignoreMenu(d, e);
        return;
      }
      case RETREAT: case EVADE: if (d.hexes.contains(h)) act(new Action(Action.Type.RETREAT, h.toString())); return;
      case LEADER_RETREAT: if (d.hexes.contains(h)) act(new Action(Action.Type.LEADER_RETREAT, h.toString())); return;
      case ADVANCE: if (d.hexes.contains(h)) act(new Action(Action.Type.ADVANCE, h.toString())); return;
      case BONUS_ATTACK: if (d.hexes.contains(h)) act(new Action(Action.Type.BONUS_ATTACK, h.toString())); return;
      case LEADER_CHECK: if (l != null && l.id == d.subject) act(new Action(Action.Type.ROLL)); return;
      case SELECT_PIECE: {
        Piece p = u != null && d.pieces.contains(u.id) ? u : l != null && d.pieces.contains(l.id) ? l : null;
        if (p != null) act(new Action(Action.Type.SELECT_PIECE, String.valueOf(p.id)));
        return;
      }
      default:
    }
  }

  /** The unit's menu when it must decide on flags: retreat in full, or ignore 1 or more (as the prompt's buttons). */
  // ---------------------------------------------------------------- point-and-click retreats (core standard, 1 Dec 2026)

  /** Where a retreat can end, for one number of flags ignored: the actions that make it, its way and its label. */
  static final class RetreatEnd { int ignore; final List<String[]> acts = new ArrayList<>();   // {type, arg}: a fresh Action each time, never one a copy has rolled on
    List<Hex> way = new ArrayList<>(); boolean stay, joins; }
  Map<Hex, RetreatEnd> ends = Collections.emptyMap(); String endsKey = ""; boolean endsBusy;
  /** The lit end hexes for a flags decision, worked out on copies of the game off the event thread (empty until ready). */
  Map<Hex, RetreatEnd> retreatEnds(Game gm, Decision d) {
    if (d == null || d.kind != Kind.IGNORE_FLAGS || !c.canAct(d.side)) return Collections.emptyMap();
    String key = System.identityHashCode(gm) + ":" + gm.historySize();
    if (key.equals(endsKey)) return ends;
    if (endsBusy) return Collections.emptyMap();
    endsBusy = true;
    final List<String> hist = gm.encodedHistory(); final ccmue.engine.Scenario sc = gm.scenario; final int unit = d.subject, max = d.max, min = d.min, rolls0 = gm.rolls.size();
    final Hex start = gm.piece(unit).hex;
    ccue.engine.Workers.pool().execute(() -> {   // the shared pool (core Workers)
      Map<Hex, RetreatEnd> out = new LinkedHashMap<>();
      try {
        for (int n = max; n >= min; n--) {   // most flags ignored first: one hex reached either way keeps the shorter retreat
          List<String[]> pre = new ArrayList<>(); pre.add(new String[] { "IGNORE_FLAGS", String.valueOf(n) });
          walkRetreat(sc, hist, pre, unit, start, rolls0, n, out, 0);
        }
      } catch (RuntimeException ex) { out.clear(); }
      SwingUtilities.invokeLater(() -> { ends = out; endsKey = key; endsBusy = false; repaint(); });
    });
    return Collections.emptyMap();
  }
  static void walkRetreat(ccmue.engine.Scenario sc, List<String> hist, List<String[]> pre, int unit, Hex start, int rolls0, int n, Map<Hex, RetreatEnd> out, int depth) {
    if (depth > 12) return;
    Game cp = Game.replay(sc, hist);
    int logAt = -1;
    for (String[] a : pre) {
      if (logAt < 0) logAt = cp.logMsgs().size();
      // a marsh check on the way (Mark, 7 Dec 2026: every end the retreat can reach is lit, by the way best for its
      // player): the copy's dice are flags, so the unit always comes through and the walk goes on past the marsh
      if ("RETREAT".equals(a[0])) { try { cp.applyRecorded(Action.decode("RETREAT|" + a[1] + "|~4,4,4,4")); continue; } catch (RuntimeException ex) { /* as it comes */ } }
      cp.apply(new Action(Action.Type.valueOf(a[0]), a[1]));
    }
    Decision nd = cp.decision();
    Piece u = cp.piece(unit);
    if (nd != null && nd.kind == Kind.RETREAT && nd.subject == unit) {
      for (Hex h : nd.hexes) { List<String[]> more = new ArrayList<>(pre); more.add(new String[] { "RETREAT", h.toString() }); walkRetreat(sc, hist, more, unit, start, rolls0, n, out, depth + 1); }
      return;
    }
    if (u.gone || u.hex == null) return;
    List<Hex> way = new ArrayList<>(); if (!u.hex.equals(start)) { way.add(start); way.addAll(cp.lastRetreatPath()); }
    RetreatEnd had = out.get(u.hex);
    if (had != null && (had.ignore != n || marshes(cp, had.way) <= marshes(cp, way))) return;   // of two ways to one end, the one through fewer marshes
    RetreatEnd re = new RetreatEnd(); re.ignore = n; re.acts.addAll(pre);
    re.stay = u.hex.equals(start);
    re.way.addAll(way);
    List<ccue.engine.Msg> lm = cp.logMsgs();
    for (int i = Math.max(0, logAt); i < lm.size(); i++) if ("log.leaderAttachesStop".equals(lm.get(i).key)) re.joins = true;
    out.put(u.hex, re);
  }
  /** Marsh hexes entered along a retreat's way (its start excluded): each one a check that may cost a block. */
  static int marshes(Game g, List<Hex> way) { int k = 0; for (int i = 1; i < way.size(); i++) if (g.board.terrain(way.get(i)) == ccmue.engine.Board.Terrain.MARSH) k++; return k; }
  /** The lit end hexes, each labelled (Stay, the distance, Join Leader), and the way to the one pointed at. */
  void paintRetreatEnds(Graphics2D g) {
    Game gm = g(); Decision d = gm.decision();
    Map<Hex, RetreatEnd> m = retreatEnds(gm, d);
    if (m.isEmpty()) return;
    for (Map.Entry<Hex, RetreatEnd> e : m.entrySet()) {
      RetreatEnd re = e.getValue(); Path2D hp = hexPath(centre(e.getKey()), R - 3);
      if (re.stay) { g.setColor(new Color(60, 170, 70)); g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 12, 8 }, 0)); g.draw(hexPath(centre(e.getKey()), R - 9)); }
      else { g.setColor(new Color(255, 160, 40, 120)); g.fill(hp); g.setColor(new Color(200, 110, 20)); g.setStroke(new BasicStroke(3f)); g.draw(hp); }
      String label = re.stay ? I18n.t("ui.retreat.stay") : re.joins ? I18n.t("ui.retreat.joinLeader") : I18n.t("ui.retreat.hexes", re.way.size() - 1);
      Point2D p = centre(e.getKey());
      g.setFont(new Font("SansSerif", Font.BOLD, 17));
      FontMetrics fm = g.getFontMetrics(); int w = fm.stringWidth(label) + 14;
      g.setColor(new Color(0x2a1d0a)); g.fill(new java.awt.geom.RoundRectangle2D.Double(p.getX() - w / 2.0, p.getY() + R * 0.42, w, 24, 10, 10));
      g.setColor(Color.WHITE); drawCentred(g, label, p.getX(), p.getY() + R * 0.42 + 18, 0);
    }
    RetreatEnd at = hover == null ? null : m.get(hover);
    if (at != null && at.way.size() > 1) {
      g.setColor(new Color(200, 110, 20, 220)); g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      for (int i = 1; i < at.way.size(); i++) g.draw(new Line2D.Double(centre(at.way.get(i - 1)), centre(at.way.get(i))));
    }
  }

  void ignoreMenu(Decision d, MouseEvent e) {
    JPopupMenu m = new JPopupMenu();
    for (int i = d.min; i <= d.max; i++) { final int n = i; m.add(item(i == 0 ? I18n.t("ui.panel.retreatInFull") : I18n.t("ui.panel.ignoreFlags", i), () -> act(new Action(Action.Type.IGNORE_FLAGS, String.valueOf(n))))); }
    m.show(this, e.getX(), e.getY());
  }

  /**
   * Double-click on a piece (setting "Double-click"): end the current phase where that is legitimate (orders are done,
   * movement ends), but only if the piece can act in the next phase; then the piece gets its single click there. The
   * skip is tried on a copy of the game first: if the piece could not act, or (setting "only if it can be undone") the
   * skip would roll dice or draw cards, nothing happens. At "Next phase" (Full auto) a skip that would roll dice or draw
   * cards asks first (core v0.101.0: a double-click never ends a phase irrevocably without a confirmation).
   */
  boolean skipToNextPhase(Game gm, Decision d, Hex h, MouseEvent e) {
    String mode = ViewOptions.doubleClick();
    if ("NONE".equals(mode)) return false;
    Piece u = gm.unitAt(h), l = gm.leaderAt(h);
    Piece p = u != null && !(l != null && onLeader(h, e)) ? u : l;
    if (p == null || p.side != d.side) return false;
    List<Action> skip = new ArrayList<>();
    switch (d.kind) {
      case ORDER: if (!p.ordered && d.pieces.contains(p.id)) skip.add(new Action(Action.Type.ORDER, String.valueOf(p.id))); skip.add(new Action(Action.Type.ORDERS_DONE)); break;
      case MOVE: skip.add(new Action(Action.Type.MOVES_DONE)); break;
      default: return false;
    }
    // core DoubleClick (Mark, 30 Dec 2026: "End movement anyway"): ending the ordering always goes ahead; otherwise the
    // side must be able to act in the next phase at all, not only the piece clicked
    final class T implements ccue.ui.DoubleClick.Trial<Action> {
      final Game copy = gm.trial();   // as this computer sees it (hidden hands)
      public void apply(Action a) { copy.apply(a); }
      public boolean lastRevealed() { return copy.lastStepRevealed(); }
    }
    ccue.ui.DoubleClick.Verdict v = ccue.ui.DoubleClick.judge(mode, skip, d.kind == Kind.ORDER, T::new, t -> {
      Decision nd = t.copy.decision();
      return nd != null && (nd.kind == Kind.MOVE || nd.kind == Kind.COMBAT) && !nd.pieces.isEmpty();
    });
    if (v == ccue.ui.DoubleClick.Verdict.PASS) return false;
    if (v == ccue.ui.DoubleClick.Verdict.NOTHING) return true;
    if (v == ccue.ui.DoubleClick.Verdict.ASK && javax.swing.JOptionPane.showConfirmDialog(this, I18n.t("ui.dblclick.confirm"), I18n.t("ui.dblclick"),
        javax.swing.JOptionPane.YES_NO_OPTION) != javax.swing.JOptionPane.YES_OPTION) return true;   // the player said no: nothing happens
    for (Action a : skip) act(a);
    Decision now = g().decision();
    if (now != null && c.canAct(now.side)) { selected = null; click(h, new MouseEvent(this, MouseEvent.MOUSE_CLICKED, e.getWhen(), e.getModifiersEx(), e.getX(), e.getY(), 1, false, e.getButton())); }
    return true;
  }

  // ---------------------------------------------------------------- clicks move on to the next step (core PlayFlow, v0.143.0)
  /** The ordered units that have not moved and could not battle from where they stand, outlined after an enemy was
   *  clicked in movement (a second click on that enemy battles anyway); when, and the enemy's hex. Also the units that
   *  could battle a clicked enemy, when more than one could. */
  List<Integer> stillToMove = new ArrayList<>(); long stillAt; Hex stillEnemy;
  static final long STILL_MS = 6000;
  final javax.swing.Timer stillTimer = new javax.swing.Timer(60, ev -> { if (System.currentTimeMillis() - stillAt > STILL_MS) { stillToMove.clear(); ((javax.swing.Timer) ev.getSource()).stop(); } repaint(); });
  /** A unit waiting to take an order given to another (a swap, with every order given), or null. */
  Integer orderSwap;
  /** No further order can be given: none left on the card, or every unit that could take one has it. */
  static boolean ordersFull(Game g, Decision d) {
    if (d.max == 0) return true;
    for (int id : d.pieces) if (!g.piece(id).ordered) return false;
    return true;
  }
  /**
   * A single click on a piece that has its order, while its side is ordering (core OrderedClick, v0.251.0/.1; Mark, 2 Jan
   * 2027: "take the order back, visibly"). Orders still to give: after the double-click time with no second click the
   * order is taken back and the game says so (the order mark dims at once while it waits); where the rules keep the order,
   * nothing changes and the game says why. Every order given: the click goes on to movement with this piece picked up.
   */
  void orderedClick(Game gm, Decision d, Piece p, MouseEvent e) {
    ccue.ui.OrderedClick.Verdict v = ccue.ui.OrderedClick.judge(ordersFull(gm, d) && fullOrdersWorks(gm, d, p), takeBackWorks(gm, p));
    if (v == ccue.ui.OrderedClick.Verdict.MOVE_ON) { pickUp(p); return; }
    if (v == ccue.ui.OrderedClick.Verdict.REFUSE) { panel.flash(keptWhy(gm, p)); return; }
    if (e != null && e.getClickCount() >= 2 && !"NONE".equals(ViewOptions.doubleClick())) return;   // the second click of a double-click: the order stays
    final int id = p.id, step = gm.historySize(); final Hex at = p.hex;
    Runnable back = () -> { Game now = g(); if (now == null) return; Piece q; try { q = now.piece(id); } catch (RuntimeException ex) { return; }
      if (now.historySize() == step && Objects.equals(q.hex, at) && (q.ordered || q.detached)) { boolean det = q.detached; toggleOrder(q); if (!det) panel.note(I18n.t("ui.order.takenBack", I18n.piece(g(), g().piece(id)))); } };
    if (e != null && e.getClickCount() == 1 && !"NONE".equals(ViewOptions.doubleClick())) { pendingRun = back; orderWait.start(id, () -> { Runnable r = pendingRun; pendingRun = null; if (r != null) r.run(); repaint(); }); repaint(); }   // a second click within the wait is the double-click
    else back.run();
  }
  /** Every order given: ordering ends and this piece is picked up to move (standard "Clicks move on to the next step"). */
  void pickUp(Piece p) {
    act(new Action(Action.Type.ORDERS_DONE));
    Game ng = g(); Decision nd = ng == null ? null : ng.decision();
    if (nd != null && nd.kind == Kind.MOVE && nd.pieces.contains(p.id)) selected = p.id;
    repaint(); panel.refresh();
  }
  /** The full-orders click applies to this piece: CLICK_THROUGH, ending the ordering reveals nothing, and it can then move. */
  boolean fullOrdersWorks(Game gm, Decision d, Piece p) {
    if (!ViewOptions.on(Opt.CLICK_THROUGH) || p == null || !p.ordered || p.side != d.side || !c.canAct(d.side)) return false;
    try { Game t = gm.trial(); t.apply(new Action(Action.Type.ORDERS_DONE)); Decision td = t.decision(); return !t.lastStepRevealed() && td != null && td.kind == Kind.MOVE && td.pieces.contains(p.id); }
    catch (RuntimeException ex) { return false; }
  }
  /** The rules let this piece's order be taken back now: tried on a copy. */
  boolean takeBackWorks(Game gm, Piece p) {
    if (!gm.canUnorder(p)) return false;
    try { Game t = gm.trial(); t.apply(new Action(Action.Type.UNORDER, String.valueOf(p.id))); return true; } catch (RuntimeException ex) { return false; }
  }
  /** Why the rules keep a piece's order (never a silent click). */
  String keptWhy(Game gm, Piece p) {
    String n = I18n.piece(gm, p);
    if (p.moved > 0 || p.moveDone || p.battled || p.fires > 0) return I18n.t("ui.order.keptActed", n);
    Card cd = gm.effectiveCard();
    if (cd != null && cd.group == Card.Group.LEADERSHIP) return I18n.t("ui.order.keptChain", n);
    return I18n.t("ui.order.fixed", n);
  }
  /** The take-back waiting out the double-click time (core OrderedClick.Pending). */
  final ccue.ui.OrderedClick.Pending orderWait = new ccue.ui.OrderedClick.Pending(); private Runnable pendingRun;
  /** A click while a take-back waits: the second click of a double-click cancels it (the order stays); any other click
   *  lets it happen at once, first. */
  void flushUnorder(boolean run) {
    if (!orderWait.waiting()) return;
    orderWait.cancel(); Runnable r = pendingRun; pendingRun = null;
    if (run && r != null) r.run();
    repaint();
  }
  private String hintKey; private boolean hintTakes;
  /** Over an ordered piece while orders remain: "Take back this order", or why the rules keep it (core v0.251.1); else null. */
  String takeBackHint(Hex h, MouseEvent e) {
    Game gm = g(); Decision d = gm == null ? null : gm.decision();
    if (h == null || d == null || d.kind != Kind.ORDER || c == null || !c.canAct(d.side) || ordersFull(gm, d)) return null;
    Piece u = gm.unitAt(h), l = gm.leaderAt(h), p = l != null && onLeader(h, e) ? l : u != null ? u : l;
    if (p == null || p.side != d.side || !(p.ordered || p.detached)) return null;
    String key = System.identityHashCode(gm) + "|" + gm.historySize() + "|" + p.id;   // tried on a copy once per step and piece
    if (!key.equals(hintKey)) { hintKey = key; hintTakes = takeBackWorks(gm, p); }
    return hintTakes ? I18n.t("ui.order.takeBackHint") : keptWhy(gm, p);
  }
  /**
   * Every order given (standard "Clicks move on to the next step", as CCN; option CLICK_THROUGH): a click on an ordered
   * piece ends the ordering and picks it up to move; on an unordered one, a swap (its order from the next ordered piece
   * clicked; the same piece again keeps the orders as they are).
   */
  boolean fullOrdersClick(Game gm, Decision d, Piece p) {
    if (!ViewOptions.on(Opt.CLICK_THROUGH) || p == null || p.side != d.side || !c.canAct(d.side)) return false;
    if (orderSwap != null) {
      Piece nw = gm.piece(orderSwap); orderSwap = null;
      if (nw == null || p.id == nw.id || !p.ordered) { panel.flash(I18n.t("ui.board.swapKept")); repaint(); return true; }
      act(new Action(Action.Type.UNORDER, String.valueOf(p.id)));
      act(new Action(Action.Type.ORDER, String.valueOf(nw.id)));
      Game ng = g(); Piece got = ng == null ? null : ng.piece(nw.id);
      if (got != null && got.ordered) panel.note(I18n.t("ui.board.swapDone", I18n.piece(ng, ng.piece(p.id)), I18n.piece(ng, got)));
      repaint(); return true;
    }
    if (p.ordered || p.detached) { orderedClick(gm, d, p, null); return true; }   // on to movement, this piece picked up (core OrderedClick)
    // an unordered piece: could it take an order in place of one given? (tried on a copy)
    boolean ok = false;
    for (Piece q : gm.pieces()) {
      if (!q.ordered || q.side != d.side || !gm.canUnorder(q)) continue;
      try { Game t = gm.copy(); t.apply(new Action(Action.Type.UNORDER, String.valueOf(q.id))); t.apply(new Action(Action.Type.ORDER, String.valueOf(p.id))); ok = t.piece(p.id).ordered; } catch (RuntimeException ex) { ok = false; }
      break;
    }
    if (!ok) return false;
    orderSwap = p.id;
    panel.note(I18n.t("ui.board.swapOrder", I18n.piece(gm, p)));
    repaint(); return true;
  }
  /**
   * Movement, an enemy clicked (standard "Clicks move on to the next step"; core PlayFlow.enemyClick): when an ordered
   * unit could battle it once movement ends, movement ends and that attack is made as the same click would in the
   * combat phase. Units that have not moved and could not battle from where they stand are outlined first; a second
   * click on the enemy goes on anyway. With more than one possible attacker, they are outlined to pick from.
   */
  boolean enemyClick(Game gm, Decision d, Hex h, Piece u, Piece l, MouseEvent e) {
    if (!ViewOptions.on(Opt.CLICK_THROUGH) || e == null || !c.canAct(d.side)) return false;
    Piece en = u != null ? u : l;
    if (en == null || en.side == d.side) return false;
    Game t;
    try { t = gm.copy(); t.apply(new Action(Action.Type.MOVES_DONE)); } catch (RuntimeException ex) { return false; }
    Decision td = t.decision();
    if (td == null || td.kind != Kind.COMBAT || !c.canAct(td.side)) return false;
    List<Integer> att = new ArrayList<>();
    for (int id : td.pieces) { Piece a = t.piece(id); if (a != null && !a.isLeader() && t.targets(a).contains(h)) att.add(id); }
    if (att.isEmpty()) { panel.flash(I18n.t("ui.board.noneCanBattle", I18n.piece(gm, en))); return true; }
    List<Integer> still = new ArrayList<>();
    for (int id : d.pieces) {
      Piece q = gm.piece(id), tq = t.piece(id);
      if (q == null || q.isLeader() || q.moved > 0 || tq == null || !t.targets(tq).isEmpty()) continue;
      still.add(id);
    }
    boolean again = h.equals(stillEnemy) && System.currentTimeMillis() - stillAt < STILL_MS;
    if (ccue.engine.PlayFlow.enemyClick(still.size(), again) == ccue.engine.PlayFlow.OUTLINE) {
      stillToMove = still; stillAt = System.currentTimeMillis(); stillEnemy = h; stillTimer.restart();
      List<String> names = new ArrayList<>(); for (int id : still) names.add(I18n.piece(gm, gm.piece(id)));
      panel.note(I18n.t("ui.board.stillToMove", String.join(", ", names), I18n.t(still.size() == 1 ? "ui.board.stillHas" : "ui.board.stillHave"), I18n.piece(gm, en)));
      repaint(); return true;
    }
    stillToMove = new ArrayList<>(); stillEnemy = null; stillTimer.stop();
    selected = null;
    act(new Action(Action.Type.MOVES_DONE));
    Game ng = g(); Decision nd = ng == null ? null : ng.decision();
    if (nd == null || nd.kind != Kind.COMBAT) { repaint(); return true; }
    if (att.size() > 1) {   // the player picks the attacker: the units that could are outlined
      stillToMove = new ArrayList<>(att); stillAt = System.currentTimeMillis(); stillEnemy = null; stillTimer.restart();
      panel.note(I18n.t("ui.board.pickWhich", I18n.piece(ng, en))); repaint(); return true;
    }
    selected = att.get(0);
    click(h, e);   // as the click on the target in the combat phase
    return true;
  }
  /** The units still to move (or the possible attackers), outlined, pulsing, for a moment. */
  void paintStillToMove(Graphics2D g) {
    if (stillToMove.isEmpty() || g() == null) return;
    double ph = (System.currentTimeMillis() - stillAt) / 500.0, a = 0.55 + 0.45 * Math.abs(Math.sin(ph * Math.PI));
    for (int id : stillToMove) {
      Piece q = g().piece(id); if (q == null || q.hex == null) continue;
      Path2D hp = hexPath(centre(q.hex), R - 2);
      g.setColor(new Color(255, 150, 20, (int) (90 * a))); g.fill(hp);
      g.setColor(new Color(255, 120, 0, (int) (255 * a))); g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 10, 7 }, (float) (ph * 8))); g.draw(hp);
    }
  }
  /** The swap waiting: the piece to take an order ringed. */
  void paintOrderSwap(Graphics2D g) {
    if (orderSwap == null || g() == null) return;
    Decision d = g().decision(); if (d == null || d.kind != Kind.ORDER) { orderSwap = null; return; }
    Piece p = g().piece(orderSwap); if (p == null || p.hex == null) return;
    Path2D hp = hexPath(centre(p.hex), R - 2);
    g.setColor(new Color(255, 150, 20, 70)); g.fill(hp);
    g.setColor(new Color(255, 120, 0)); g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 10, 7 }, 0)); g.draw(hp);
  }

  void toggleOrder(Piece p) {
    act(new Action(p.ordered || p.detached ? Action.Type.UNORDER : Action.Type.ORDER, String.valueOf(p.id)));
    if (p.detached) panel.note(I18n.t("ui.panel.detached", I18n.piece(g(), p)));   // make a detach order unmistakable
  }
  /** The next attack spends a token: "BB" Battle Bonus (Close Combat), "SHOWER" Shower Shooting (ranged). */
  String attackBonus;
  /** Recall (Crusaders): the next move recalls the unit toward its baseline. */
  boolean recallMode;
  /** The dice the chosen Battlefield Action adds to an attack on h: Battle Bonus to a Close Combat, Shower Shooting to
   *  fire (not a war machine's), as Combat.declare spends them; 0 when none is chosen or it does not go with this attack. */
  int bonusDice(Piece a, Hex h) {
    Game gm = g(); if (attackBonus == null || gm == null || a == null || a.hex == null) return 0;
    boolean ranged = Board.distance(a.hex, h) > 1;
    if ("BB".equals(attackBonus)) return ranged ? 0 : gm.sheet(a.side).battleBonus;
    if ("SHOWER".equals(attackBonus)) return ranged && a.kind != ccmue.engine.Types.Kind.ART ? 2 : 0;
    return 0;
  }
  void attack(int att, Hex h) {
    selected = null;
    String b = attackBonus; attackBonus = null;
    boolean ranged = Board.distance(g().piece(att).hex, h) > 1;
    if (b != null && (b.equals("BB") == ranged)) b = null;   // the token only goes with the right kind of attack
    Action a = b == null ? new Action(Action.Type.ATTACK, String.valueOf(att), h.toString()) : new Action(Action.Type.ATTACK, String.valueOf(att), h.toString(), b);
    final String bonus = b;
    if (clickToRoll(att, h, () -> act(a), () -> attackBonus = bonus)) return;
    act(a);
  }
  /** The history size when a Click to Roll preview went up (the preview goes if the game moves on). */
  int previewAt = -1;
  /** Click to Roll (core RollPreview, v0.82.0): the dice and the symbols that hit, by the target, before the attack is
   *  sent; Cancel sends nothing and leaves the unit picked. False: not wanted here (the attack goes at once). */
  boolean clickToRoll(int att, Hex h, Runnable go, Runnable undoPick) {
    Game gm = g();
    if (panel == null || gm == null || !ViewOptions.on(Opt.CLICK_TO_ROLL) || GraphicsEnvironment.isHeadless()) return false;
    Piece a = gm.piece(att), d = gm.unitAt(h); if (d == null) d = gm.leaderAt(h);
    if (a == null || d == null || a.hex == null) return false;
    int n = gm.previewDice(a, h) + bonusDice(a, h), dist = Board.distance(a.hex, h);
    ccue.ui.RollPreview.Spec s = new ccue.ui.RollPreview.Spec(dist <= 1 ? I18n.t("ui.roll.preview.close", I18n.piece(gm, a), I18n.piece(gm, d)) : I18n.t("ui.roll.preview.ranged", I18n.piece(gm, a), I18n.piece(gm, d), dist), n);
    for (Face f : gm.previewHits(a, h)) s.hit(ccue.ui.SharpIcon.of(face(f), 22, 22), I18n.t("face." + f.name()));
    if (d.isLeader()) s.why(I18n.t("ui.roll.preview.leader"));
    else if (d.kind != null) s.flags(I18n.t("ui.roll.preview.flags", I18n.piece(gm, d), d.kind.retreat));
    previewAt = gm.historySize();
    final int stepAt = previewAt, id = att;
    Point2D c0 = centre(h);
    Point2D c1 = toScreen(c0.getX(), c0.getY()); Point at = new Point((int) Math.round(c1.getX()), (int) Math.round(c1.getY()));
    ccue.ui.RollPreview.show(this, at, s, I18n::t, go, () -> { Game now = g(); if (now != null && now.historySize() == stepAt) { selected = id; undoPick.run(); repaint(); if (panel != null) panel.refresh(); } });
    return true;
  }
  void act(Action a) {
    ownStepAt = ccue.show.Clock.now();
    try { c.act(a); } catch (IllegalArgumentException ex) { panel.flash(I18n.err(g(), ex)); }
    panel.refresh();
  }
  static JMenuItem item(String s, Runnable r) { JMenuItem i = new JMenuItem(s); i.addActionListener(ev -> r.run()); return i; }
  /** The piece at h that this player may drag in Manual (Shift: the Leader), or null. */
  Piece manualPiece(Hex h, MouseEvent e) {
    Game gm = g(); if (gm == null || h == null || panel == null || film || gm.historySize() == 0 || !gm.anyManual()) return null;
    Piece u = gm.unitAt(h), l = gm.leaderAt(h), p = e.isShiftDown() && l != null ? l : u != null ? u : l;
    return p != null && c.canCorrect(p.side) ? p : null;
  }
  /** A change made in Manual: at once, logged, with "Manual" as its reason. */
  void manual(String op, String... args) {
    List<String> a = new ArrayList<>(); a.add(op); a.addAll(Arrays.asList(args)); a.add("Manual");
    act(new Action(Action.Type.OVERRIDE, a.toArray(new String[0])));
    if (panel != null) panel.refresh();
  }
  /** Rules OFF: the pieces off the battlefield, dragged onto a hex to bring them back (core OffBoardPalette, v0.131.0;
   *  the hex menu's "Bring back here" stays). Only an army in Manual that this player may correct. */
  static final String OFF_FLAVOR = "ccmue-offboard:";
  final ccue.ui.OffBoardPalette offBoard = new ccue.ui.OffBoardPalette(new ccue.ui.OffBoardPalette.Host() {
    @Override public String title() { return I18n.t("ui.rulesOff.offBoard"); }
    @Override public String how() { return I18n.t("ui.rulesOff.offBoardHow"); }
    @Override public String none() { return I18n.t("ui.rulesOff.offBoardNone"); }
    @Override public String flavor() { return OFF_FLAVOR; }
    @Override public List<ccue.ui.OffBoardPalette.Group> groups() {
      List<ccue.ui.OffBoardPalette.Group> out = new ArrayList<>(); Game gm = g(); if (gm == null) return out;
      for (Side s : Side.values()) {
        if (!c.canCorrect(s)) continue;
        List<ccue.ui.OffBoardPalette.Entry> es = new ArrayList<>();
        for (Piece p : gm.pieces()) if (p.side == s && p.gone) es.add(new ccue.ui.OffBoardPalette.Entry(p.id, art(p), p.isLeader() ? "L" : p.kind.name(), I18n.piece(gm, p), false));
        if (!es.isEmpty()) out.add(new ccue.ui.OffBoardPalette.Group(I18n.side(gm, s), sideColor(s), es));
      }
      return out;
    }
  });
  /** A piece dropped from the palette: brought back to that hex, if it may stand there. */
  boolean offBoardDrop(String text, Point pt) {
    if (text == null || !text.startsWith(OFF_FLAVOR)) return false;
    Game gm = g(); Hex h = hexAt(pt); if (gm == null || h == null || !gm.board.onBoard(h)) return false;
    try {
      Piece p = gm.piece(Integer.parseInt(text.substring(OFF_FLAVOR.length()).trim()));
      if (!p.gone || !c.canCorrect(p.side)) return false;
      if (p.isLeader() ? gm.leaderAt(h) != null : gm.unitAt(h) != null) { panel.flash(I18n.t("ui.rulesOff.offBoardTaken")); return false; }
      manual("BACK", String.valueOf(p.id), h.toString()); offBoard.refresh(); return true;
    } catch (RuntimeException e) { return false; }
  }

  /** Right-click: the unit's aid and umpire overrides. */
  void contextMenu(MouseEvent e, Hex h) {
    if (h == null || g() == null) return;
    Game gm = g();
    JPopupMenu m = new JPopupMenu();
    JMenuItem title = new JMenuItem(I18n.cap(I18n.describe(gm, h))); title.setEnabled(false); m.add(title);
    Piece au = gm.unitAt(h);
    // a unit's actions in its right-click menu (core UnitMenu; Mark, 30 Dec 2026: "right-click, choose option, release"):
    // one of the player's own units that can act now is selected, the strip rebuilt, and its unit buttons mirrored here
    Decision dn = gm.decision();
    if (panel != null && au != null && dn != null && au.side == dn.side && c.canAct(dn.side) && (dn.kind == Kind.MOVE || dn.kind == Kind.COMBAT) && dn.pieces.contains(au.id)) {
      if (selected == null || selected != au.id) { selected = au.id; repaint(); panel.refresh(); }
      ccue.ui.UnitMenu.mirror(m, panel.promptButtons);
    }
    if (dn != null && dn.kind == Kind.ORDER && c.canAct(dn.side)) for (Piece p : new Piece[] { au, gm.leaderAt(h), gm.wagonAt(h) }) {   // core OrderedClick: an order is taken back here (or by Back), never by a click
      if (p == null || p.side != dn.side || !(p.ordered || p.detached) || !gm.canUnorder(p)) continue;
      m.add(item(I18n.t("ui.board.takeBackOrder", I18n.piece(gm, p)), () -> act(new Action(Action.Type.UNORDER, String.valueOf(p.id)))));
    }
    if (au != null) m.add(item(I18n.t(aids.contains(au.id) ? "ui.board.hideAid" : "ui.board.showAid"), () -> { if (!aids.remove(au.id)) aids.add(au.id); repaint(); }));
    // Manual: this army's pieces are changed at once, each a logged change, no reason asked and no agreement (CCA #32)
    if (panel != null && gm.historySize() > 0) for (Piece p : new Piece[] { gm.unitAt(h), gm.leaderAt(h) }) {
      if (p == null || !c.canCorrect(p.side)) continue;
      String id = String.valueOf(p.id), who = I18n.piece(gm, p);
      m.addSeparator();
      if (!p.isLeader()) {
        m.add(item(I18n.t("ui.manual.takeHit", who), () -> { if (p.blocks <= 1) manual("REMOVE", id); else manual("BLOCKS", id, String.valueOf(p.blocks - 1)); }));
        JMenuItem rec = item(I18n.t("ui.manual.recoverHit", who), () -> manual("BLOCKS", id, String.valueOf(p.blocks + 1)));
        rec.setEnabled(p.blocks < Math.max(p.kind.blocks, p.startBlocks)); m.add(rec);
      }
      m.add(item(I18n.t(p.ordered ? "ui.manual.unorder" : "ui.manual.order", who), () -> manual("ORDER", id, p.ordered ? "0" : "1")));
      m.add(item(I18n.t("ui.manual.moveTo", who), () -> { manualMovePiece = id; panel.flash(I18n.t("ui.board.clickToPlace", who)); }));
      m.add(item(I18n.t("ui.manual.eliminate", who), () -> manual("REMOVE", id)));
      if (!p.isLeader()) m.add(item(I18n.t("ui.manual.attack", who), () -> { manualAttacker = p.id; panel.flash(I18n.t("ui.manual.clickTarget", who)); }));
    }
    if (panel != null && gm.historySize() > 0 && gm.unitAt(h) == null && gm.board.onBoard(h)) {   // a lost piece of an army in Manual brought back here
      JMenu back = new JMenu(I18n.t("ui.manual.bringBack"));
      for (Piece p : gm.pieces()) if (p.gone && c.canCorrect(p.side) && (!p.isLeader() || gm.leaderAt(h) == null)) back.add(item(I18n.piece(gm, p), () -> manual("BACK", String.valueOf(p.id), h.toString())));
      if (back.getItemCount() > 0) { m.addSeparator(); m.add(back); }
    }
    if (panel != null && gm.historySize() > 0 && (c.canAct(Side.TOP) || c.canAct(Side.BOTTOM))) for (Piece p : new Piece[] { gm.unitAt(h), gm.leaderAt(h) }) {
      if (p == null || c.canCorrect(p.side)) continue;   // with the rules on: an umpire's change, with a reason (and the opponent's agreement)
      JMenu o = new JMenu(I18n.t("ui.board.override", I18n.piece(gm, p)));
      String id = String.valueOf(p.id);
      o.add(item(I18n.t("ui.board.placeElsewhere"), () -> { overrideMovePiece = id; panel.flash(I18n.t("ui.board.clickToPlace", I18n.piece(gm, p))); }));
      if (!p.isLeader()) {
        JMenu bl = new JMenu(I18n.t("ui.board.setBlocks"));
        for (int i = 1; i <= Math.max(p.kind.blocks, p.startBlocks); i++) { final int n = i; bl.add(item(n == p.blocks ? I18n.t("ui.board.blocksCurrent", n) : String.valueOf(n), () -> panel.overrideWithReason("BLOCKS", id, String.valueOf(n)))); }
        o.add(bl);
      }
      o.add(item(I18n.t("ui.board.remove"), () -> panel.overrideWithReason("REMOVE", id)));
      m.add(o);
    }
    m.show(this, e.getX(), e.getY());
  }
  // ---------------------------------------------------------------- a film's interlude: what moved and fell meanwhile
  /** A stretch the film leaves out (a highlights film's interlude, CCN's and CCA's segue): an arrow in its army's colour
   *  from where each unit (or a section's group of units, thicker) stood to where it now stands: {from, to (board units),
   *  shown from, gone at (film clock), colour, thickness}; a red cross where each unit fell: {where, from, to}. */
  final List<Object[]> filmArrows = new ArrayList<>(), filmCrosses = new ArrayList<>();
  static final long ARROW_GROW_MS = 380, ARROW_FADE_MS = 300;
  /** The film skips ahead: the position as it now is, with no slide, no lost blocks lifting away, nothing from before. */
  int filmRollsSeen = -1;
  public void filmJump() {
    Game gm = g(); if (gm != null) filmRollsSeen = gm.rolls.size();
    lastPosHistory = -1; moving.clear(); losses.clear(); filmArrows.clear(); filmCrosses.clear(); lastBlocks.clear(); noticeUnit = -1;
  }
  /** What a film's callout must not cover (core: no caption, headline or callout covers the dice or a unit in the fight),
   *  in this canvas's pixels: the dice and combat window showing, and the unit the last roll was at. */
  List<Rectangle2D> filmKeep() {
    List<Rectangle2D> out = new ArrayList<>(); Game gm = g(); if (gm == null || gm.rolls.size() <= filmRollsSeen) return out;
    if (cwBounds != null && !tilting()) {
      Point2D a = toScreen(cwBounds.getMinX(), cwBounds.getMinY()), z = toScreen(cwBounds.getMaxX(), cwBounds.getMaxY());
      out.add(new Rectangle2D.Double(a.getX(), a.getY(), z.getX() - a.getX(), z.getY() - a.getY()));
    }
    try {
      Piece t = gm.piece(gm.rolls.get(gm.rolls.size() - 1).targetId);
      if (t != null && t.hex != null) { Point2D c = centre(t.hex), s = toScreen(c.getX(), c.getY()); double r = R * scaleAt(c); out.add(new Rectangle2D.Double(s.getX() - r, s.getY() - r, 2 * r, 2 * r)); }
    } catch (RuntimeException e) { }
    return out;
  }
  boolean filmMarks() { long now = ccue.show.Clock.now(); for (Object[] a : filmArrows) if (now <= (Long) a[3] + ARROW_FADE_MS) return true; for (Object[] c : filmCrosses) if (now <= (Long) c[2] + ARROW_FADE_MS) return true; return false; }
  void paintFilmArrows(Graphics2D g) {
    long now = ccue.show.Clock.now();
    filmCrosses.removeIf(c -> now > (Long) c[2] + ARROW_FADE_MS);
    filmArrows.removeIf(a -> now > (Long) a[3] + ARROW_FADE_MS);
    for (Object[] c : filmCrosses) {
      long t0 = (Long) c[1], t1 = (Long) c[2]; if (now < t0) continue;
      double a = Math.min(Math.min(1, (now - t0) / (double) ARROW_GROW_MS), now < t1 ? 1 : Math.max(0, 1 - (now - t1) / (double) ARROW_FADE_MS));
      Point2D p = (Point2D) c[0]; double r = R * 0.34 * (0.7 + 0.3 * Math.min(1, (now - t0) / (double) ARROW_GROW_MS));
      Graphics2D gg = (Graphics2D) g.create();
      gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      gg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) a));
      java.awt.geom.Path2D x = new java.awt.geom.Path2D.Double();
      x.moveTo(p.getX() - r, p.getY() - r); x.lineTo(p.getX() + r, p.getY() + r); x.moveTo(p.getX() + r, p.getY() - r); x.lineTo(p.getX() - r, p.getY() + r);
      gg.setColor(new Color(0, 0, 0, 170)); gg.setStroke(new BasicStroke((float) (R * 0.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); gg.draw(x);
      gg.setColor(new Color(0xc8281e)); gg.setStroke(new BasicStroke((float) (R * 0.12), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); gg.draw(x);
      gg.dispose();
    }
    for (Object[] a : filmArrows) {
      long t0 = (Long) a[2], t1 = (Long) a[3]; if (now < t0) continue;
      Point2D f = (Point2D) a[0], t = (Point2D) a[1];
      double dx = t.getX() - f.getX(), dy = t.getY() - f.getY(), len = Math.hypot(dx, dy); if (len < 1) continue;
      double ux = dx / len, uy = dy / len, s0 = R * 0.45, s1 = Math.max(s0 + 1, len - R * 0.55);
      double grow = Math.min(1, (now - t0) / (double) ARROW_GROW_MS); grow = 1 - Math.pow(1 - grow, 3);
      double alpha = now < t1 ? 1 : Math.max(0, 1 - (now - t1) / (double) ARROW_FADE_MS);
      double e = s0 + (s1 - s0) * grow;
      double x0 = f.getX() + ux * s0, y0 = f.getY() + uy * s0, x1 = f.getX() + ux * e, y1 = f.getY() + uy * e;
      Graphics2D gg = (Graphics2D) g.create();
      gg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      gg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
      double thick = a.length > 5 ? (Double) a[5] : 1;
      float wd = (float) (R * 0.09 * thick), dash = (float) (R * 0.22 * thick);
      java.awt.geom.Path2D head = new java.awt.geom.Path2D.Double();
      double hl = R * 0.36 * Math.sqrt(thick), hw = R * 0.22 * Math.sqrt(thick);
      head.moveTo(x1 + ux * hl * 0.35, y1 + uy * hl * 0.35);
      head.lineTo(x1 - ux * hl * 0.65 - uy * hw, y1 - uy * hl * 0.65 + ux * hw);
      head.lineTo(x1 - ux * hl * 0.65 + uy * hw, y1 - uy * hl * 0.65 - ux * hw); head.closePath();
      java.awt.geom.Line2D shaft = new java.awt.geom.Line2D.Double(x0, y0, x1 - ux * hl * 0.5, y1 - uy * hl * 0.5);
      gg.setColor(new Color(0, 0, 0, 150));
      gg.setStroke(new BasicStroke(wd * 2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[] { dash, dash * 0.6f }, 0f)); gg.draw(shaft);
      gg.setStroke(new BasicStroke(wd * 0.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); gg.draw(head); gg.fill(head);
      Color tint = (Color) a[4];
      gg.setColor(tint.brighter());
      gg.setStroke(new BasicStroke(wd, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[] { dash, dash * 0.6f }, 0f)); gg.draw(shaft);
      gg.setColor(tint); gg.fill(head);
      gg.dispose();
    }
  }

}
