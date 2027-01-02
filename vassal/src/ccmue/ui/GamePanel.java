// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;
import ccue.engine.Side;
import ccue.engine.Msg;

import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.engine.Decision.Kind;
import ccmue.engine.Types.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.text.*;

/**
 * Whole-screen layout (the CCN UE layout; a 13-inch laptop at 1440 × 810 is the benchmark): one strip for both sides
 * (army, commander, Victory Banners; the side deciding gets the larger part), a prompt bar with the current choice and
 * its buttons, the battlefield at a fixed position, the hand down the left, and a right column with the card table
 * (card in play, deck, discards, the I Am Spartacus / Rally dice), the battle log and the Undo / Player Aids /
 * Battle notes / More… buttons.
 */
public final class GamePanel extends JPanel {
  /** More… › Copy debug details and Report an issue (GitHub)…, supplied by the VASSAL module (the panel also runs without VASSAL). */
  public static Runnable copyDebug, reportIssue;
  /** Comment on the last action (the map's speech-bubble button and More…), supplied by the VASSAL module; null without it. */
  public static Runnable comment;

  final Controller c;
  final BoardCanvas board;
  final StatusBar leftBar = new StatusBar(), rightBar = new StatusBar();
  { rightBar.mirror = true; }   // the right-hand bar mirrors the left: emblem at the outer edge
  final JPanel prompt = new JPanel(new BorderLayout(8, 0)) {
    // the gold edge while the game waits for this screen's answer (core v0.112.0 PromptAttention; Mark, 22 Dec 2026)
    @Override public void paint(Graphics g) { super.paint(g); if (attention != null) attention.paint(g); }
  };
  /** The prompt strip's gold edge while the game waits for this screen's answer (core standard "The game's question is hard
   *  to miss"; Mark, 22 Dec 2026). Painted only: the strip never changes size. */
  final ccue.ui.PromptAttention attention = new ccue.ui.PromptAttention(prompt, "CCM");
  /** The questions the gold edge is for: the game stops for an answer the player was not already on with (a Close Combat
   *  on his unit, flags and retreats, evading, a Leader check, Momentum Advance, a bonus attack, an Ambush; and a card to
   *  play when the turn has come over from the other player). */
  static final java.util.EnumSet<Kind> ASK_KINDS = java.util.EnumSet.of(Kind.RESPOND, Kind.IGNORE_FLAGS, Kind.RETREAT,
      Kind.EVADE, Kind.LEADER_RETREAT, Kind.LEADER_CHECK, Kind.ADVANCE, Kind.BONUS_ATTACK, Kind.AMBUSH);
  /** The question waiting to be marked once the board has shown the dice and moves before it (the board never runs ahead). */
  Object askPending;
  final javax.swing.Timer askTimer = new javax.swing.Timer(150, e -> askTick());
  void askTick() { if (!board.busy()) { askTimer.stop(); attention.waiting(askPending); } }
  void ask(Object key) { askPending = key; if (key == null || !board.busy()) { askTimer.stop(); attention.waiting(key); } else { attention.waiting(null); askTimer.restart(); } }
  /** This screen's question, or null: a new key for each step the game waits on this screen's answer. */
  Object askKey(Game g, Decision d) {
    if (g == null || d == null || g.historySize() == 0 || tourStep >= 0 || d.kind == Kind.GAME_OVER || d.side == null || !c.canAct(d.side)) return null;
    ccue.ui.PromptAttention.gameStarted("CCM", Integer.toHexString(g.firstStepCode().hashCode()));
    boolean both = c.canAct(Side.TOP) && c.canAct(Side.BOTTOM);
    return ASK_KINDS.contains(d.kind) || (d.kind == Kind.PLAY_CARD && !both) ? g.historySize() + ":" + d.kind + ":" + d.side : null;
  }
  /** Stepping through the computer's turn (core BotStepBar), or null. */
  ccue.ui.BotStepBar botBar;
  final JLabel promptText = new JLabel();
  /** Where each step's answers are put together; the answers then go to their fixed places in {@link #fixed} and only
   *  the tick boxes and switches stay here, after the sentence. */
  final JPanel promptButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, ccue.ui.PromptKit.GAP, 2));
  /** The answers in fixed places at the strip's end (core FixedButtons, standard "Fixed buttons"; Mark, 30 Dec 2026: "in
   *  dialogues within the strip, a button does not alter it's position between presses ... An example is the objectives
   *  tour"). */
  final ccue.ui.FixedButtons fixed = new ccue.ui.FixedButtons();
  /** A tour button's place: back, next, end. */
  static final String PLACE = "ccm.place";
  /** The longest label an answer can take in its run (its place is that wide from the first step: core FixedButtons.reserve). */
  static final String RESERVE = "ccm.reserve";
  /** Every answer in the strip now: the fixed places first, then the tick boxes and switches. */
  List<Component> answers() {
    List<Component> out = new ArrayList<>(java.util.Arrays.asList(fixed.getComponents()));
    out.addAll(java.util.Arrays.asList(promptButtons.getComponents()));
    return out;
  }
  /** The step tag before the sentence (core PromptKit.Tag: YOUR MOVE, YOUR CHOICE, WAITING, NO CHOICE). */
  final ccue.ui.PromptKit.Tag stepTag = new ccue.ui.PromptKit.Tag();
  final HandBar hand = new HandBar();
  /** A side whose hand was asked for by clicking its army in the strip (until the turn changes), or null. */
  Side pinnedHand; int pinnedTurn;
  final CardTable table = new CardTable();
  /** The battle log always wraps to the column's width (a wide line must not push out a sideways scroll bar). */
  final JTextPane log = new JTextPane() { @Override public boolean getScrollableTracksViewportWidth() { return true; } };
  int logShown = 0;
  int turnSeen = -1;
  /** The history size at which the unit part-way through its Darken the Sky pair was last picked for the player. */
  int darkenPickAt = -1;
  Card selectedCard;
  int tourStep = -1; boolean tourShown, wasSetOut;
  final JButton sideButton = new ccue.ui.ReadableButton(I18n.t("ui.panel.changeSide"));
  /** Undo and Redo: core's pair of drawn turning arrows, the one the other's mirror image, with hovers that say what each
   *  would do now or why it can't (core UndoRedo, standards "Undo and Redo"; from CCN, Mark's first Medieval game, 29 Dec
   *  2026: "Undo/Redo as drawn arrows like CCN"). */
  final ccue.ui.UndoRedo undoRedo = new ccue.ui.UndoRedo(new ccue.ui.UndoRedo.Host() {
    @Override public boolean canUndo() { Game g = c.game(); return g != null && g.historySize() > 1 && !g.lastStepRevealed() && !g.touchMove() && !c.replayingLog(); }
    @Override public String undoWhyNot() { Game g = c.game(); return g != null && g.touchMove() ? I18n.t("ui.panel.noUndoTouch") : g != null && g.historySize() > 1 && g.lastStepRevealed() ? I18n.t("ui.panel.noUndo") : null; }
    @Override public void requestUndo() { c.requestUndo(); }
    @Override public boolean canRedo() { return c.canRedo(); }
    @Override public int redoSteps() { return c.redoSteps(); }
    @Override public void requestRedo() { c.requestRedo(); }
  }, I18n::t);
  final JButton undo = undoRedo.undo, redo = undoRedo.redo;
  /** Reset, beside Undo (Back): this phase's steps, or the previous phase's when this one has just begun (core
   *  standards "Back and Reset"; Mark, 3 Dec 2026). */
  final JButton reset = new ccue.ui.ReadableButton(I18n.t("ui.reset.name"));
  /** Turn the battlefield by hand: observers only; players always see their own side at the bottom (solo: the side to play). */
  final JButton flip = new ccue.ui.ReadableButton(I18n.t("ui.panel.flip"));
  String flashText; long flashUntil;
  int fsRolledAt = -1; boolean fsPlay;
  /** Reactions skipped: for one turn ("turn:side"), or until further notice (More... turns it off again). */
  int autoStandAt = -1;
  /** The reaction prompt's tick for "Only ask when I hold a reaction card" (the same setting as in Settings; core standards). */
  void askOnlyHoldingTick() {
    JCheckBox t = new JCheckBox(I18n.t("ui.opt.ASK_ONLY_HOLDING"), ViewOptions.raw(ViewOptions.Opt.ASK_ONLY_HOLDING));
    t.setToolTipText(I18n.t("ui.panel.askOnlyHoldingTip")); t.setOpaque(false); t.setForeground(promptText.getForeground());
    t.addActionListener(e -> ViewOptions.set(ViewOptions.Opt.ASK_ONLY_HOLDING, t.isSelected())); promptButtons.add(t);
  }

  static final Color PARCH = new Color(0xf3ecd6), DARK = new Color(0x2b2a33), GOLD = new Color(0xd9a520);
  /** Width of the card table and log column. */
  static final int EAST_W = 232;

  public GamePanel(Controller c) {
    super(new BorderLayout());
    this.c = c;
    board = new BoardCanvas(this, c);
    addHierarchyListener(e -> { if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) SwingUtilities.invokeLater(this::battleWindowIfWanted); });
    // the pointer goes by the battlefield (Pointer.java, from CCN/CCA UE)
    Pointer.board = new Pointer.Board() {
      public JComponent component() { return board; }
      public double[] toFraction(Point p) { return board.toBoardFraction(p); }
      public Point fromFraction(double fx, double fy) { return board.fromBoardFraction(fx, fy); }
    };
    Pointer.mainPanel = GamePanel.class; Pointer.ownPackages = new String[] { "ccmue.ui.", "ccue.ui." };
    Pointer.onToggle = on -> note(I18n.t(on ? "ui.pointer.on" : "ui.pointer.off"));
    setBackground(DARK);

    promptText.setFont(new Font("SansSerif", Font.BOLD, 15)); promptText.setForeground(new Color(0x2a1d0a));
    prompt.setBackground(PARCH); promptButtons.setOpaque(false); fixed.setAlignmentY(0.5f);
    prompt.setBorder(new CompoundBorder(new MatteBorder(0, 0, 2, 0, new Color(0x8c7a52)), new EmptyBorder(5, 12, 5, 8)));
    // the tag, the sentence and its tick boxes, then the answers in fixed places at the strip's end (core standard "Fixed buttons")
    line.setOpaque(false); line.setLayout(new BoxLayout(line, BoxLayout.X_AXIS));
    for (JComponent x : new JComponent[] { stepTag, promptText, promptButtons }) x.setAlignmentY(0.5f);
    placeAnswers();
    prompt.add(line, BorderLayout.CENTER);
    LIVE.add(this);
    board.afterPaint = this::positionBubble;   // the choices bubble follows a zoom or a pan
    if (c.botSteps() != null) { botBar = new ccue.ui.BotStepBar(ccue.seat.BotSteps.SHARED, c.botSteps()); prompt.add(botBar, BorderLayout.SOUTH); }   // Pause, Next move, Auto (core v0.82.0)
    prompt.addComponentListener(new ComponentAdapter() {   // re-wrap when the window width changes
      int w = -1;
      @Override public void componentResized(ComponentEvent e) { if (prompt.getWidth() != w) { w = prompt.getWidth(); if (c.game() != null) SwingUtilities.invokeLater(() -> refreshPrompt()); } }
    });

    // both sides share one strip above the battlefield, half each (core standard: army bars 50/50); both are compact when
    // the strip is narrow, so the two bars always look alike (Mark, 29 Dec 2026). The strip's height never changes, so the battlefield does not move or rescale between turns.
    JPanel sides = new JPanel(null) {
      @Override public void doLayout() {
        int w = getWidth(), h = getHeight();
        int a = (int) Math.round(w * 0.5);
        boolean narrow = w < 1300; leftBar.compact = narrow; rightBar.compact = narrow;
        leftBar.setBounds(0, 0, a, h); rightBar.setBounds(a, 0, w - a, h);
      }
      @Override public Dimension getPreferredSize() { return new Dimension(800, StatusBar.H); }
    };
    sides.add(leftBar); sides.add(rightBar);
    north = new JPanel(new BorderLayout()); north.add(sides, BorderLayout.CENTER);
    centre = new JPanel(new BorderLayout()); centre.add(north, BorderLayout.NORTH); centre.add(board, BorderLayout.CENTER);
    centreSlot.add(centre, BorderLayout.CENTER);

    log.setEditable(false); log.setBackground(PARCH); log.setFont(new Font("Serif", Font.PLAIN, 13));
    JScrollPane ls = new JScrollPane(log); ls.setName("ccm.battleLog");   // the Start here hint window sits over its corner (core StartHere.Hints)
    ls.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER); ls.setBorder(new LineBorder(new Color(0x8c7a52)));
    ls.setPreferredSize(new Dimension(EAST_W - 10, 160));
    JPanel eastTop = new JPanel(new BorderLayout()); eastTop.setBackground(DARK); eastTop.add(table, BorderLayout.NORTH);
    JPanel east = new JPanel(new BorderLayout()); east.setBackground(DARK); east.add(eastTop, BorderLayout.NORTH);
    // the battle log in a window of its own (core LogWindow, v0.225.0, as Ancients): its heading's ⧉ takes it out and
    // back; place, size and whether it was out kept on this computer
    JPanel logBox = new JPanel(new BorderLayout()); logBox.setBackground(PARCH);
    logWindow = new ccue.ui.LogWindow(new ccue.ui.LogWindow.Host() {
      @Override public String t(String key, Object... args) { return I18n.t(key, args); }
      @Override public Component owner() { return GamePanel.this; }
      @Override public void moved() { revalidate(); repaint(); }
    }, logBox, east, BorderLayout.CENTER, "ccmue/logWindow");
    logBox.add(logWindow.header(PARCH, new Color(0x5a4a2a)), BorderLayout.NORTH); logBox.add(ls, BorderLayout.CENTER);
    east.add(logBox, BorderLayout.CENTER);
    {   // Turn rules off… above the commands (core RulesOffButton, v0.225.0): asks the other player first, says it waits
        // (pressed again, the request goes back), and while the rules are off turns them on again (the return check, one OK)
      JPanel cmds = new JPanel(new BorderLayout(0, 0)); cmds.setBackground(DARK);
      JPanel ro = new JPanel(new BorderLayout()); ro.setBackground(DARK); ro.setBorder(new EmptyBorder(6, 6, 0, 6)); ro.add(rulesOff.button, BorderLayout.CENTER);
      cmds.add(ro, BorderLayout.NORTH); cmds.add(toolStrip(), BorderLayout.CENTER);
      east.add(cmds, BorderLayout.SOUTH);
    }
    east.setPreferredSize(new Dimension(EAST_W, 600));

    // the hand column and the card table / log are on draggable dividers with collapse arrows
    hand.setMinimumSize(new Dimension(0, 0)); east.setMinimumSize(new Dimension(0, 0)); centre.setMinimumSize(new Dimension(200, 200));
    centreSlot.setMinimumSize(new Dimension(200, 200));
    // the battlefield with the places the hand docks to above it (band) and below it (row) (core HandStrip, v0.225.1)
    centreWrap.setBackground(new Color(0x23222a)); centreWrap.setMinimumSize(new Dimension(200, 200));
    centreWrap.add(bandSlot, BorderLayout.NORTH); centreWrap.add(centreSlot, BorderLayout.CENTER); centreWrap.add(rowSlot, BorderLayout.SOUTH);
    for (JPanel sl : new JPanel[] { bandSlot, rowSlot }) { sl.setBackground(new Color(0x23222a)); sl.setVisible(false); }
    JSplitPane right = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, centreWrap, east);
    right.setResizeWeight(1.0); right.setOneTouchExpandable(true); right.setContinuousLayout(true); right.setBorder(null); right.setDividerSize(9);
    left = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, hand, right);
    left.setResizeWeight(0.0); left.setOneTouchExpandable(true); left.setContinuousLayout(true); left.setBorder(null); left.setDividerSize(9);
    left.setDividerLocation(HandBar.W);
    // the hand column starts at core CardSizes.startHandWidth (9% of the window's height) and keeps a drag on this
    // computer (core standard "Cards at Napoleonics' sizes", as CCN #155)
    left.addComponentListener(new ComponentAdapter() {
      boolean placed;
      @Override public void componentResized(ComponentEvent e) { if (!placed && left.getHeight() >= 300) { placed = true; applyHandWidth(); } }
    });
    left.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
      int w = left.getDividerLocation();
      if (!placingHand && hand.getParent() == left && w >= HandBar.W) handPrefs().putInt("w", w);
    });
    right.addComponentListener(new ComponentAdapter() {   // first layout: the side panel at its natural width
      boolean placed;
      @Override public void componentResized(ComponentEvent e) { if (!placed && right.getWidth() > 400) { placed = true; right.setDividerLocation(right.getWidth() - right.getDividerSize() - EAST_W); } }
    });
    add(left, BorderLayout.CENTER);
    promptToTop(true);
    ViewOptions.addListener(() -> SwingUtilities.invokeLater(this::refresh));
    new javax.swing.Timer(400, e -> { if (flashText != null && System.currentTimeMillis() > flashUntil) { flashText = null; if (c.game() != null) refreshPrompt(); } }).start();
  }

  // ------------------------------------------------------------------ the dice tray in a window of its own
  /** The dice tray in a window of its own (core DiceTrayWindow and the battlefield's dice button, BoardButtons.SLOT_DICE,
   *  core v0.138.0; as CCN, CCA and Samurai Battles): the newest roll, or the rolls of the battle under way (at most 4),
   *  drawn as the combat window draws them, kept until the next roll. A rebuilt game (resync, a copy) shows its rolls at
   *  rest, never thrown again (core DiceSeen's rule; BoardCanvas.thrownGame). */
  final ccue.ui.DiceTrayWindow<Game.Roll> diceTray = new ccue.ui.DiceTrayWindow<>(new ccue.ui.DiceTrayWindow.Host<Game.Roll>() {
    public Component owner() { return c.game() == null ? null : GamePanel.this; }
    public Component board() { return board; }
    public List<Game.Roll> rolls() { Game g = c.game(); return g == null ? java.util.Collections.emptyList() : g.rolls; }
    public int chainFrom() { Game g = c.game(); if (g == null) return -1; int n = g.rolls.size(), f = Math.max(g.battleRollStart, g.turnRollStart); return f < n && n - f <= 4 ? f : -1; }
    public int slots(Game.Roll r) { return Math.max(1, r.faces.size()); }
    public double boxH(Game.Roll r, double w, int dw) { return 124; }
    public void paintRoll(Graphics2D g, Game.Roll r, double x, double y, double w, double h, int dw) { board.paintRollBox(g, r, x, y, w, h, dw); }
    public String title() { return I18n.t("ui.diceTray.title"); }
    public String none() { return I18n.t("ui.diceTray.none"); }
    public java.util.prefs.Preferences prefs() { return java.util.prefs.Preferences.userRoot().node("ccmue/diceTrayWindow"); }
  });
  /** The game closed: its own windows go (their places kept). */
  public void closeWindows() {
    diceTray.close(); handWin.close();
    if (logWindow.out()) { boolean out = logWindow.wasOut(); logWindow.window().dispose(); java.util.prefs.Preferences.userRoot().node("ccmue/logWindow").putBoolean("detached", out); }   // out again with the next game
  }
  /** The battle log's own window (core LogWindow). */
  ccue.ui.LogWindow logWindow;

  /** The hand column's width being set by the module, not dragged by the player (so it is not remembered). */
  boolean placingHand;
  static java.util.prefs.Preferences handPrefs() { return java.util.prefs.Preferences.userRoot().node("ccmue/handColumn"); }
  /** The hand column at the width kept on this computer, else its start for the window's height (core CardSizes). */
  void applyHandWidth() {
    if (left == null) return;
    int saved = handPrefs().getInt("w", 0);
    int w = saved > 0 ? saved : left.getHeight() >= 300 ? ccue.ui.CardSizes.startHandWidth(left.getHeight()) : HandBar.W;
    leftDivider = w;
    if (hand.getParent() == left) { placingHand = true; left.setDividerLocation(w); placingHand = false; }
  }

  // ------------------------------------------------------------------ the hand in its own window
  /** The split holding the hand column. */
  JSplitPane left;
  /**
   * The hand's own window is core's (ccue.ui.HandWin, core v0.220.0; Mark, 1 Jan 2027: "do make the hand window / panel
   * handling absolutely core for CCUE"): opened from the detach button on the hand's heading box, the hand's right-click
   * menu, More… › Hand layout or Esc; normal title bar, minimisable, brought back by the button; fitted to its cards as it
   * opens until the player sizes it; docked again by closing it or by a Shift-drag to the battlefield's edge (Medieval
   * has one docked layout, the column, so every edge docks there). Place, size and whether the hand was left out are
   * kept on this computer (node ccmue/handWindow, keys hand.*; the old keys are read once).
   */
  final ccue.ui.HandWin handWin = new ccue.ui.HandWin(HAND_PREFS, "hand", new ccue.ui.HandWin.Host() {
    @Override public Window owner() { return SwingUtilities.getWindowAncestor(GamePanel.this); }
    @Override public JComponent game() { return GamePanel.this; }
    @Override public JComponent content() {
      if (left.getLeftComponent() == hand) leftDivider = Math.max(HandBar.W, left.getDividerLocation());   // the column's width, for coming back
      JPanel p = new JPanel(new BorderLayout()); p.setBackground(new Color(0x23222a));
      hand.setPreferredSize(new Dimension(HandBar.W, 600));
      p.add(hand, BorderLayout.CENTER);
      return p;
    }
    @Override public ccue.ui.Strings words() { return I18n::t; }
    @Override public String army() { Game g = c.game(); return g == null ? null : I18n.side(g, hand.handSide()); }
    @Override public Color colour() { return c.game() == null ? null : board.sideColor(hand.handSide()); }
    @Override public void docked(String layout) { setHandLayout(layout); }
    @Override public java.util.Set<String> layouts() { return new java.util.LinkedHashSet<>(java.util.Arrays.asList("BAND", "COLUMN", "ROW")); }
    @Override public void placed() { placeHand(); }
    @Override public Object[] need() {
      hand.paintImmediately(0, 0, hand.getWidth(), hand.getHeight());
      return hand.winNeed == null ? null : new Object[] { hand, hand.winNeed };
    }
    @Override public Point firstPlace() { Window o = owner(); return o == null ? new Point(40, 80) : new Point(o.getX() + 20, o.getY() + 80); }
    @Override public Dimension firstSize() { return new Dimension(560, 220); }
    // sized just right for the hand (core v0.248.0; Mark, 2 Jan 2027): the Command cards across the window's full width
    @Override public int handSize() { return GamePanel.this.handSize(); }
    @Override public Dimension cardShape() { return new Dimension(HandBar.CW, HandBar.CH); }
    @Override public java.util.List<Rectangle> ownPieces() { return GamePanel.this.ownPieces(); }
    @Override public JComponent board() { return board; }
  });
  /** The Command hand this player is entitled to now (the card in play counted back in), 0 for the older fit (the solo
   *  Card Display, no game): the hand window's width (core HandWin.Host.handSize). */
  int handSize() {
    Game g = c.game(); if (g == null) return 0;
    if (g.solo != null && g.solo.mode == Solo.Mode.CDG) return 0;
    Side s = hand.handSide(); List<Card> h = g.hand(s);
    int n = h.size(); if (g.active() == s && g.played() != null && !h.contains(g.played())) n++;
    return Math.max(1, n);
  }
  /** This player's own pieces on the screen (a window never placed opens where it hides the fewest; core HandWin.bestPlace). */
  java.util.List<Rectangle> ownPieces() {
    java.util.List<Rectangle> l = new ArrayList<>();
    Game g = c.game(); if (g == null || !board.isShowing()) return l;
    Side s = hand.handSide(); Point o = board.getLocationOnScreen();
    boolean was = board.flipped;   // hot seat: where the pieces will be once the battlefield has turned for the side to play (scheduleFlip)
    if (c.isHotSeat()) board.flipped = g.active() == Side.TOP;
    try {
    for (Piece p : g.pieces()) {
      if (p.gone || p.hex == null || p.side != s) continue;
      java.awt.geom.Point2D ce = board.centre(p.hex), a = board.toScreen(ce.getX() - BoardCanvas.R * 0.8, ce.getY() - BoardCanvas.R * 0.8), b = board.toScreen(ce.getX() + BoardCanvas.R * 0.8, ce.getY() + BoardCanvas.R * 0.8);
      l.add(new Rectangle(o.x + (int) Math.min(a.getX(), b.getX()), o.y + (int) Math.min(a.getY(), b.getY()), (int) Math.abs(b.getX() - a.getX()), (int) Math.abs(b.getY() - a.getY())));
    }
    } finally { board.flipped = was; }
    return l;
  }
  /** Whether the hand belongs in its window (the default; core v0.248.0): the battlefield takes the strip's room from the start. */
  boolean handOut() { return handWin.out(ccue.ui.HandWin.DEFAULT_OUT); }
  /** The hand's window is wanted: a game on and cards dealt (or the solo Card Display showing). */
  boolean handWanted() {
    Game g = c.game(); if (g == null) return false;
    Side s = hand.handSide();
    return !g.hand(s).isEmpty() || g.solo != null && g.solo.mode == Solo.Mode.CDG && g.solo.display.get(s) != null;
  }
  static final java.util.prefs.Preferences HAND_PREFS = java.util.prefs.Preferences.userRoot().node("ccmue/handWindow");
  static {   // the window's place and whether it was out, from before the core window (keys x, y, w, h, detached): once
    try {
      if (HAND_PREFS.get("hand.x", null) == null && HAND_PREFS.get("x", null) != null) {
        for (String k : new String[] { "x", "y", "w", "h" }) HAND_PREFS.putInt("hand." + k, HAND_PREFS.getInt(k, 0));
        HAND_PREFS.putBoolean("hand.sized", true);
        HAND_PREFS.putBoolean("hand.detached", HAND_PREFS.getBoolean("detached", false));
      }
    } catch (RuntimeException ignored) { }
  }
  boolean handDetached() { return handWin.isOpen(); }
  /** Whether the prompt now wants a card from the hand this player holds: a card to play, a reaction card (First Strike,
   *  Ambush) or a card to keep (Scout, Power of Three). */
  boolean cardNeeded() {
    Game g = c.game(); Decision d = g == null ? null : g.decision();
    if (d == null || d.side == null || !c.canAct(d.side) || g.hand(d.side).isEmpty()) return false;
    switch (d.kind) {
      case PLAY_CARD: case SCOUT_PICK: case SOLO_KEEP: return true;
      case RESPOND: return d.options.contains("FIRST_STRIKE");
      case AMBUSH: return !d.pieces.isEmpty();
      default: return false;
    }
  }
  /** The hand's window, or null (tests). */
  public Window handWindow() { return handWin.window(); }
  /** Esc and the menus: the hand into its window, or back where it was docked. */
  public void toggleHandWindow() { if (handWin.isOpen()) handWin.dock(handLayoutChoice()); else handWin.open(); }

  /** The hand's docked layouts (core HandStrip, v0.225.1; core standards "Hand layout": Auto, Above the battlefield, Column,
   *  and the game's own, with the window): Auto is the column beside Medieval's standard map. The solo Card Display
   *  (CDG) is a column of five slots and always shows there. */
  static final String[] HAND_LAYOUTS = { "AUTO", "BAND", "COLUMN", "ROW" };
  static String handLayoutChoice() { String v = handPrefs().get("layout", "AUTO"); return java.util.Arrays.asList(HAND_LAYOUTS).contains(v) ? v : "AUTO"; }
  String handLayout() {
    Game g = c.game();
    if (g != null && g.solo != null && g.solo.mode == Solo.Mode.CDG) return "COLUMN";
    return ccue.ui.HandWin.layout(handLayoutChoice(), false);
  }
  void setHandLayout(String layout) { handPrefs().put("layout", java.util.Arrays.asList(HAND_LAYOUTS).contains(layout) ? layout : "AUTO"); placeHand(); }
  /** The band's and the row's height: cards at about the column's natural size. */
  static final int BAND_H = 104;
  final JPanel centreWrap = new JPanel(new BorderLayout()), bandSlot = new JPanel(new BorderLayout()), rowSlot = new JPanel(new BorderLayout());
  /** The hand where its layout puts it (or in its window). */
  void placeHand() {
    if (left == null) return;
    String lay = handOut() ? "WINDOW" : handLayout();   // in its window (the default, core v0.248.0), or closed by the player: no strip, the battlefield takes its room
    if (!"COLUMN".equals(lay) && left.getLeftComponent() == hand) leftDivider = Math.max(HandBar.W, left.getDividerLocation());
    if ("COLUMN".equals(lay)) {
      if (left.getLeftComponent() != hand) { Magnifier.hide(); left.setLeftComponent(hand); left.setDividerLocation(Math.max(HandBar.W, leftDivider)); }
    } else if (left.getLeftComponent() == hand || left.getLeftComponent() == null) {
      JPanel gap = new JPanel(); gap.setBackground(new Color(0x23222a)); gap.setMinimumSize(new Dimension(0, 0)); gap.setPreferredSize(new Dimension(0, 0));
      left.setLeftComponent(gap); left.setDividerLocation(0);
    }
    for (Object[] sl : new Object[][] { { bandSlot, "BAND" }, { rowSlot, "ROW" } }) {
      JPanel slot = (JPanel) sl[0]; boolean here = sl[1].equals(lay);
      if (here && hand.getParent() != slot) { Magnifier.hide(); hand.setPreferredSize(new Dimension(400, BAND_H)); slot.add(hand, BorderLayout.CENTER); }
      slot.setVisible(here);
    }
    if ("COLUMN".equals(lay)) hand.setPreferredSize(new Dimension(HandBar.W, 600));
    left.revalidate(); centreWrap.revalidate(); hand.repaint(); repaint();
  }
  private int leftDivider = HandBar.W;
  private String placedLayout;
  @Override protected void paintChildren(Graphics g) { super.paintChildren(g); handWin.paintHint(g); }   // the lit zone while Shift-dragging the window

  /** The battlefield part (side bars, prompt, battlefield), and the place it sits in this window; the place holds a note
   *  instead while the battlefield is in its own window (core BattlefieldWindow, as CCN UE and CCA UE). */
  JPanel centre, north; final JPanel centreSlot = new JPanel(new BorderLayout());
  static { ccue.ui.BattlefieldWindow.prefsNode = "ccmue/battleWindow"; }
  /** The map's window button: the battlefield into a window of its own (filling the screen it was last on), or back. */
  public void toggleBattleWindow() {
    if (ccue.ui.BattlefieldWindow.isOpen() && ccue.ui.BattlefieldWindow.holds(centre)) { ccue.ui.BattlefieldWindow.close(true); return; }
    ccue.ui.BattlefieldWindow.setWanted(true);
    intoBattleWindow();
  }
  /** The game carries on in the battlefield's own window when the player opened it in the scenario chooser (core
   *  BattlefieldWindow: one window, the chooser's battle then the game). */
  void battleWindowIfWanted() {
    if (ccue.ui.BattlefieldWindow.wanted() && !ccue.ui.BattlefieldWindow.holds(centre) && isShowing() && c.game() != null) intoBattleWindow();
  }
  void intoBattleWindow() {
    Window main = SwingUtilities.getWindowAncestor(this);
    centreSlot.removeAll();
    JPanel note = new JPanel(new GridBagLayout()); note.setBackground(DARK);
    JButton back = new ccue.ui.ReadableButton(I18n.t("ui.panel.battleWindowBack")); back.addActionListener(e -> ccue.ui.BattlefieldWindow.close(true));
    note.add(back); centreSlot.add(note, BorderLayout.CENTER);
    centreSlot.revalidate(); centreSlot.repaint();
    promptToTop(false);
    Game g = c.game();
    ccue.ui.BattlefieldWindow.show(main, centre, g == null ? "CCM UE" : g.scenario.name, this::battlefieldHome);
    if (getRootPane() != null) ccue.ui.BattlefieldWindow.swapKey(getRootPane(), main);
    board.repaint();
  }
  /** The prompt strip across the whole window's top, above the army bars (true: core v0.172.0 standards row "The two side
   *  bars share the width half each"; Mark, 30 Dec 2026, "above for sure"), or at the top of the battlefield's own frame,
   *  still above the army bars (false: it goes with the battlefield into a window of its own). As CCN UE. */
  void promptToTop(boolean top) {
    Container p = prompt.getParent();
    if (top && p == this || !top && p == north) return;
    if (p != null) p.remove(prompt);
    if (top) add(prompt, BorderLayout.NORTH); else north.add(prompt, BorderLayout.NORTH);
    revalidate(); repaint();
  }
  /** The battlefield back in this window (its own window closed). */
  void battlefieldHome() {
    promptToTop(true);
    centreSlot.removeAll(); centreSlot.add(centre, BorderLayout.CENTER);
    centreSlot.revalidate(); centreSlot.repaint(); board.repaint();
  }

  /** Function keys wherever the focus is (core KeyRouter, standards "Function keys work wherever the focus is"; as CCA
   *  and CCN): F1 the player aids (again: closed), F4 the chat's typing line, F6 the battlefield in its own window,
   *  F12 the phase's finish button; Esc the line of sight off, else the player aids closed; PgUp and Ctrl+Z (Cmd+Z on
   *  a Mac) Undo, from the game's own windows. */
  ccue.ui.KeyRouter fnKeys;
  java.awt.KeyEventDispatcher undoKeys;
  void installKeys() {
    fnKeys = new ccue.ui.KeyRouter(this, () -> c.game() != null, null)
        .bind(KeyEvent.VK_F1, ccue.ui.KeyRouter.Scope.MODULE, () -> PlayerAids.toggle(this))
        .bind(KeyEvent.VK_F4, ccue.ui.KeyRouter.Scope.MODULE, ccue.ui.ChatPlace::focus)
        .bind(KeyEvent.VK_F6, ccue.ui.KeyRouter.Scope.MODULE, () -> { Window w = SwingUtilities.getWindowAncestor(this); if (ccue.ui.BattlefieldWindow.isOpen()) ccue.ui.BattlefieldWindow.swap(w); else toggleBattleWindow(); })
        .bind(KeyEvent.VK_F12, ccue.ui.KeyRouter.Scope.MODULE, this::finishKey)
        .bind(KeyEvent.VK_ESCAPE, ccue.ui.KeyRouter.Scope.GAME, () -> { if (board.losMode) { board.setLosMode(false); return; } ccue.ui.HandWin.escape(c.game() == null ? null : handWin); });   // lowest priority: opens or closes the hand's window, never docks, never the Player Aids (core HandWin.escape, v0.230.0)
    // Ctrl+Z (Cmd+Z) undo; Ctrl+Y or Ctrl+Shift+Z (Cmd+Shift+Z) and Page Down (when there is something to redo) redo;
    // F8 holds the clocks, Ctrl/Cmd+J (or Shift+F8) comments on the last action (core UndoRedo.keys, v0.206.0: as 12 Days)
    undoKeys = undoRedo.keys(this, () -> c.game() == null, w -> ccue.ui.KeyRouter.ownedBy(w, SwingUtilities.getWindowAncestor(this)) || ccue.ui.BattlefieldWindow.isActive(),
        () -> { if (comment != null && c.game() != null && c.game().historySize() > 0) comment.run(); }, this::holdClocks);
  }
  /** F8: both clocks held for a break, or started again (told to the table); a game without clocks says so. */
  void holdClocks() {
    if (c.game() == null) return;
    if (c.clockText(Side.TOP) == null) { note(I18n.t("ui.clock.none")); return; }
    c.toggleClocks(); leftBar.repaint(); rightBar.repaint();
  }
  /** F12: the phase's finish button (Done ordering, Finish movement, Finish combat, End turn), as if clicked. */
  // ---- the Classic Vassal toolbar's buttons (ccmue.vassal.ClassicToolbar; core ClassicLook, as Samurai Battles)
  /** The classic Player 1 (Top) / Player 2 (Bottom) buttons: show (or stop showing) that army's hand (its faces only
   *  where this player may see them). */
  public void classicHand(Side s) {
    Game g = c.game(); if (g == null) return;
    if (pinnedHand == s) pinnedHand = null; else { pinnedHand = s; pinnedTurn = g.turn(); }
    hand.repaint();
  }
  /** Whether this player may roll dice by hand now: an army of theirs in Manual. */
  public boolean classicCanRoll() {
    Game g = c.game(); if (g == null || g.historySize() == 0 || g.phase() == Game.Phase.OVER) return false;
    for (Side s : Side.values()) if (g.manual(s) && c.canAct(s)) return true;
    return false;
  }
  /** The classic dice buttons (x1 to x7): a roll by hand in Manual; under the rules the module rolls each battle's dice
   *  when its target is picked, so the button says so. */
  public void classicRoll(int n) {
    if (classicCanRoll()) manualAct(manualAction("ROLL", String.valueOf(n)));
    else flash(I18n.t("ui.classic.diceRules"));
  }
  /** The classic Terrain and Units windows: the pieces off the battlefield (core OffBoardPalette), in Manual. */
  public void classicPalette() {
    Game g = c.game();
    if (g == null || !g.anyManual()) { flash(I18n.t("ui.classic.paletteManual")); return; }
    board.offBoard.toggle(this);
  }
  /** The classic Notes: the battle's notes. */
  public void classicNotes() { BattleNotes.show(this, c.game()); }
  /** The classic Charts: the player aids (F1). */
  public void classicCharts() { PlayerAids.toggle(this); }
  /** The classic Command Cards Inventory: the card manifest. */
  public void classicManifest() { if (c.game() != null) cardManifest(); }
  /** The classic End Turn / Clear Board: the phase's finish button, as F12. */
  public void classicFinish() { finishKey(); }

  void finishKey() {
    String done = I18n.t("ui.panel.doneOrdering");
    for (Component x : answers()) {
      if (!(x instanceof JButton) || !x.isVisible() || !x.isEnabled()) continue;
      String t = ccue.ui.PromptKit.text((JButton) x);
      if (t.startsWith(I18n.t("ui.panel.finishMovement")) || t.startsWith(I18n.t("ui.panel.finishCombat")) || t.equals(I18n.t("ui.panel.endTurn")) || !done.isEmpty() && t.startsWith(done)) { ((JButton) x).doClick(); return; }
    }
  }
  /** The clocks tick each second (online games only; core PlayerClocks). */
  final javax.swing.Timer clockTimer = new javax.swing.Timer(1000, e -> clockTick());
  void clockTick() { if (c.game() != null && c.clockText(Side.TOP) != null) { c.afterClockTick(); leftBar.repaint(); rightBar.repaint(); } }
  @Override public void addNotify() { super.addNotify(); clockTimer.start(); if (fnKeys == null) installKeys(); fnKeys.start(); KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(undoKeys); }
  @Override public void removeNotify() { clockTimer.stop(); if (fnKeys != null) fnKeys.stop(); if (undoKeys != null) KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(undoKeys); super.removeNotify(); }

  /** The commands panel's Turn rules off… button (core RulesOffButton): off, waiting for the other player, or on. */
  final ccue.ui.RulesOffButton rulesOff = new ccue.ui.RulesOffButton(new ccue.ui.RulesOffButton.Host() {
    @Override public String t(String key, Object... args) { return I18n.t(key, args); }
    @Override public ccue.ui.RulesOffButton.State state() {
      if (c == null) return ccue.ui.RulesOffButton.State.ON;   // made before the constructor sets c
      Game g = c.game();
      if (g != null && g.allManual()) return ccue.ui.RulesOffButton.State.OFF;
      return c.manualAsked() ? ccue.ui.RulesOffButton.State.ASKED : ccue.ui.RulesOffButton.State.ON;
    }
    @Override public boolean usable() {
      Game g = c == null ? null : c.game(); if (g == null || g.phase() == Game.Phase.OVER || g.historySize() == 0 || c.isObserver() || c.replayingLog()) return false;
      return g.allManual() ? canTurnRulesOn(g) : (c.canAct(Side.TOP) || c.canAct(Side.BOTTOM));
    }
    @Override public String other() {
      Game g = c == null ? null : c.game(); if (g == null) return "";
      Side me = c.canAct(Side.TOP) && !c.canAct(Side.BOTTOM) ? Side.TOP : Side.BOTTOM;
      return I18n.side(g, me.other());
    }
    @Override public void press(ccue.ui.RulesOffButton.State from) {
      if (from == ccue.ui.RulesOffButton.State.ON) playInManual();
      else if (from == ccue.ui.RulesOffButton.State.ASKED) c.withdrawManual();
      else offerRulesBack();
    }
  });
  JPanel toolStrip() {
    JPanel p = new JPanel(new GridLayout(2, 2, 4, 4)); p.setBackground(DARK); p.setBorder(new EmptyBorder(6, 6, 6, 6));
    JButton tour = new ccue.ui.ReadableButton(I18n.t("ui.panel.tour")); tour.addActionListener(e -> startTour());
    JButton notes = new ccue.ui.ReadableButton(I18n.t("ui.panel.battleNotes")); notes.addActionListener(e -> BattleNotes.show(this, c.game()));
    JButton aids = new ccue.ui.ReadableButton(I18n.t("ui.panel.playerAids")); aids.addActionListener(e -> PlayerAids.show(this));
    sideButton.addActionListener(e -> { c.changeSide(); refresh(); });
    reset.addActionListener(e -> resetPhase());
    flip.addActionListener(e -> { if (c.isObserver()) { board.flipped = !board.flipped; refresh(); } });
    JButton banner = new ccue.ui.ReadableButton(I18n.t("ui.panel.overrideBanners")); banner.addActionListener(e -> bannerOverride());
    JButton concede = new ccue.ui.ReadableButton(I18n.t("ui.panel.concede")); concede.addActionListener(e -> concede());
    for (JButton b : new JButton[] { reset, flip, banner, tour, sideButton, notes, aids, concede }) {   // long translations: smaller type, full text on hover
      b.setMargin(new Insets(2, 3, 2, 3));
      if (b.getFontMetrics(b.getFont()).stringWidth(b.getText()) > 100) b.setFont(b.getFont().deriveFont(10.5f));
      if (b.getToolTipText() == null) b.setToolTipText(b.getText());
    }
    // the four used most stay as buttons; the rest are under "More…"
    JButton more = new ccue.ui.ReadableButton(I18n.t("ui.panel.more"));
    more.setMargin(new Insets(2, 3, 2, 3));
    more.addActionListener(e -> {
      JPopupMenu m = new JPopupMenu();
      for (JButton b : new JButton[] { flip, tour, sideButton, banner, concede }) { JMenuItem it = new JMenuItem(b.getText()); it.setEnabled(b.isEnabled() && !ccue.ui.FrontDoor.suppressed(b)); it.setToolTipText(b.getToolTipText()); it.addActionListener(ev -> b.doClick()); m.add(it); }
      JMenu opts = new JMenu(I18n.t("ui.panel.displayOptions"));
      if (ccue.ui.GraphicsPower.light()) { JMenuItem lt = new JMenuItem(I18n.t("ui.light.menu")); lt.setEnabled(false); lt.setToolTipText(ViewOptions.lightTip()); opts.add(lt); }   // why some are greyed
      for (ViewOptions.Opt o : ViewOptions.Opt.values()) {
        // a sub-option directly under its parent with the branch mark, greyed while the parent is off (core standard of
        // 14 Dec 2026); a heavy option greyed while light graphics has it off, its saved choice shown (core v0.97.0)
        boolean sub = ViewOptions.PARENT.containsKey(o), light = ViewOptions.heavyOff(o);
        if (o == ViewOptions.Opt.DICE_ON_BOARD) {   // Dice animation: To the table / To the dice tray, a choice under Show the dice (core standard "The same option, the same words")
          JMenuItem head = new JMenuItem("    " + ViewOptions.SUB_MARK + I18n.t("ui.diceAnim")); head.setEnabled(false); opts.add(head);
          ButtonGroup bg = new ButtonGroup();
          for (boolean table : new boolean[] { true, false }) {
            JRadioButtonMenuItem ri = new JRadioButtonMenuItem("        " + I18n.t(table ? "ui.diceAnim.TABLE" : "ui.diceAnim.TRAY"), ViewOptions.raw(o) == table);
            ri.setEnabled(ViewOptions.parentOn(o) && !(table && light));
            if (table && light) ri.setToolTipText(ViewOptions.lightTip());
            ri.addActionListener(ev -> ViewOptions.set(o, table)); bg.add(ri); opts.add(ri);
          }
          continue;
        }
        JCheckBoxMenuItem it = new JCheckBoxMenuItem((sub ? "    " + ViewOptions.SUB_MARK : "") + o.text(), ViewOptions.raw(o));
        it.setEnabled(ViewOptions.parentOn(o) && !light);
        if (light) it.setToolTipText(ViewOptions.lightTip());
        if (o == ViewOptions.Opt.TILT && !ViewOptions.tiltView()) { it.setEnabled(false); it.setToolTipText(I18n.t("ui.tilt.notThisView")); }   // Blocks, Figures and One block only (core v0.237.0)
        it.addActionListener(ev -> ViewOptions.set(o, it.isSelected())); opts.add(it);
      }
      m.add(opts);
      JMenu pcs = new JMenu(I18n.t("ui.pieces")); ButtonGroup pg = new ButtonGroup();
      for (ViewOptions.Pieces pv : ViewOptions.PIECE_CHOICES) {
        JRadioButtonMenuItem it = new JRadioButtonMenuItem(I18n.t("ui.pieces." + pv.name()), pv == ViewOptions.pieces());
        it.addActionListener(ev -> { ViewOptions.setPieces(pv, true); board.repaint(); }); pg.add(it); pcs.add(it);
      }
      m.add(pcs);
      { JMenu hl = new JMenu(I18n.t("ui.handLayout")); ButtonGroup hg = new ButtonGroup();   // core standards "Same words: the hand layout choice"; one choice, ticked
        boolean det = handDetached(); String now = handLayoutChoice();
        for (String lay : HAND_LAYOUTS) {
          JRadioButtonMenuItem it = new JRadioButtonMenuItem(I18n.t("ui.handLayout." + lay), !det && lay.equals(now));
          it.addActionListener(ev -> { if (handDetached()) handWin.dock(lay); else setHandLayout(lay); }); hg.add(it); hl.add(it);
        }
        JRadioButtonMenuItem own = new JRadioButtonMenuItem(I18n.t("ui.handLayout.WINDOW"), det);
        own.addActionListener(ev -> handWin.open()); hg.add(own); hl.add(own); m.add(hl); }
      { Game hg = c.game(); JMenuItem hc = new JMenuItem(I18n.t("ui.correct.menu")); hc.setToolTipText(I18n.t("ui.correct.tip"));
        hc.setEnabled(hg != null && hg.historySize() > 0 && hg.phase() != Game.Phase.OVER && !hg.hiddenHands() && hg.solo == null && !c.isObserver() && !c.replayingLog());
        hc.addActionListener(ev -> handCorrection()); m.add(hc); }
      { Game mg = c.game();   // Manual: the rules off (core RulesOff; from CCA UE #32); while it is on, simply Back to the rules
        if (mg != null && mg.historySize() > 0 && mg.phase() != Game.Phase.OVER && !c.isObserver() && !c.replayingLog()) {
          if (canTurnRulesOn(mg)) { JMenuItem back = new JMenuItem(I18n.t("ui.manual.backPlain")); back.setToolTipText(I18n.t("ui.manual.backPlainTip")); back.addActionListener(ev -> offerRulesBack()); m.add(back); }
          m.add(manualMenu(mg));
        } else if (mg != null && mg.historySize() == 0 && c.canSaveScenario()) {   // set out, not started: Save scenario on its own sub-menu
          JMenu man = new JMenu(I18n.t("ui.manual.menu")); man.add(saveScenarioItem(mg)); m.add(man);
        } }
      JMenu dbl = new JMenu(I18n.t("ui.dblclick")); dbl.setToolTipText(I18n.t("ui.dblclickTip"));
      ButtonGroup dg = new ButtonGroup();
      for (String mode : ViewOptions.DOUBLE_CLICK_MODES) {
        JRadioButtonMenuItem it = new JRadioButtonMenuItem(I18n.t("ui.dblclick." + mode), mode.equals(ViewOptions.doubleClick()));
        it.addActionListener(ev -> ViewOptions.setDoubleClick(mode, true)); dg.add(it); dbl.add(it);
      }
      m.add(dbl);
      Game gm = c.game();
      if (ccue.ui.ChatPlace.installed()) m.add(ccue.ui.ChatPlace.submenu());   // where the chat sits (core ChatPlace)
      // Catch-up: the side whose turn has just ended completes it, until the other side plays its Command card (core
      // InGameRules, v0.225.0; Medieval's picks in engine CatchUp). Optional rules: not applicable, no Medieval option may
      // change during a game (CatchUp.CHANGEABLE is empty, so core shows no such item)
      if (gm != null && !c.isObserver() && !c.replayingLog() && gm.catchUpCandidate() != null) {
        ccue.ui.InGameRules.addTo(m, new ccue.ui.InGameRules.Host() {
          public String t(String key, Object... args) { return I18n.t(key, args); }
          public List<String> changeable() { return new ArrayList<>(ccmue.engine.CatchUp.CHANGEABLE); }
          public String label(String o) { return o; }
          public boolean on(String o) { return gm.option(o); }
          public void change(String o, boolean to) { }
          public String catchUpSide() { return I18n.side(gm, gm.catchUpCandidate()); }
          public boolean catchUpPossible() {   // greyed when there is nothing left to complete, or this player doesn't play that side
            Side cu = gm.catchUpSide(); if (cu == null || !c.canAct(cu)) return false;
            return gm.catchUpUseful();
          }
          public void catchUp() { overrideWithReason("CATCHUP"); }
        });
      }
      if (comment != null && gm != null) { JMenuItem ci = new JMenuItem(I18n.t("ui.comment.menu")); ci.setToolTipText(I18n.t("ui.comment.menuTip")); ci.addActionListener(ev -> comment.run()); m.add(ci); }   // as Ctrl/Cmd+J (core standard: also in More…)
      { JMenuItem dr = new JMenuItem(I18n.t("ui.dice.menu")); dr.setEnabled(gm != null); dr.addActionListener(ev -> diceRecord()); m.add(dr); }
      if (gm != null && gm.diceGame() != null) { JMenuItem au = new JMenuItem(I18n.t("ui.panel.diceAudit")); au.addActionListener(ev -> c.openDiceAudit(gm.diceGame())); m.add(au); }
      if (copyDebug != null || reportIssue != null) m.addSeparator();
      if (copyDebug != null) { JMenuItem cd = new JMenuItem(I18n.t("ui.panel.copyDebug")); cd.setToolTipText(I18n.t("ui.panel.copyDebugTip")); cd.setEnabled(gm != null); cd.addActionListener(ev -> copyDebug.run()); m.add(cd); }
      if (reportIssue != null) { JMenuItem ri = new JMenuItem(I18n.t("ui.module.menuReportIssue")); ri.addActionListener(ev -> reportIssue.run()); m.add(ri); }
      m.show(more, 0, -m.getPreferredSize().height);
    });
    // Undo | Reset, Player Aids | Battle notes, then More: each button half the column or more, so no label is cut
    // short (core standard "Wrap, never truncate"; Undo and Reset were cut in every language, 29 Dec 2026)
    p.setLayout(new GridLayout(3, 1, 4, 4));
    JPanel ur = new JPanel(new GridLayout(1, 2, 4, 0)); ur.setOpaque(false); ur.add(undoRedo.pair()); ur.add(reset);
    JPanel an = new JPanel(new GridLayout(1, 2, 4, 0)); an.setOpaque(false); an.add(aids); an.add(notes);
    p.add(ur); p.add(an); p.add(more);
    return p;
  }

  /** The last step's first log line, in the player's language ("–" before the first): Undo's hover (as CCN). */
  static String lastStepText(Game g) {
    int step = g.historySize() - 1; java.util.List<ccue.engine.Msg> ms = g.logMsgs();
    for (int i = 0; i < ms.size(); i++) if (g.logStep(i) == step) { try { return I18n.r(g, ms.get(i)).replaceAll("<[^>]+>", "").trim(); } catch (RuntimeException e) { break; } }
    return "–";
  }

  public BoardCanvas board() { return board; }

  /** Solo and hot-seat: the battlefield turns for the side to play once every animation has finished, after a short pause. */
  static final int FLIP_PAUSE_MS = 900;
  private javax.swing.Timer flipTimer; private long idleSince;
  private void scheduleFlip() {
    if (flipTimer != null && flipTimer.isRunning()) return;
    idleSince = 0;
    flipTimer = new javax.swing.Timer(100, e -> {
      Game g = c.game();
      if (g == null || !c.isHotSeat()) { flipTimer.stop(); return; }
      if (board.busy()) { idleSince = 0; return; }
      long now = System.currentTimeMillis();
      if (idleSince == 0) { idleSince = now; return; }
      if (now - idleSince < FLIP_PAUSE_MS) return;
      flipTimer.stop();
      boolean want = g.active() == Side.TOP;
      if (board.flipped != want) { board.setFlipped(want); refresh(); }
    });
    flipTimer.start();
  }
  /** A turn of the battlefield is waiting for the animations to finish (the harness waits for it). */
  public boolean flipPending() { return flipTimer != null && flipTimer.isRunning(); }

  /** Rebuild everything from the engine state. */
  /** The game's step when a hand card's enlargement was last checked. */
  private int zoomStep = -1;
  public void refresh() {
    c.beforeRefresh();
    Game g = c.game();
    if (g == null) return;
    if (g.historySize() < passPlaySeen) handOver().reset();   // pass and play: a new or loaded game is covered for the side to decide
    passPlaySeen = g.historySize();
    handOver().refresh();
    { String v = manifestViewer(); if (!v.equals(manifestViewerShown)) { manifestViewerShown = v; ccue.ui.CardManifest.refreshAll(); } }   // hand-over, side, Choose side
    handWin.sync(handWanted(), ccue.ui.HandWin.DEFAULT_OUT);   // its own window by default, once the cards are dealt (core v0.248.0); docked only if the player docked it
    handWin.cardNeeded(cardNeeded());   // a prompt that needs a card from the hand reopens a window the player closed (core v0.230.0)
    { String want = handOut() ? "WINDOW" : handLayout(); if (!want.equals(placedLayout)) placeHand(); placedLayout = want; }   // first placing, the CDG display came or went, or out/docked changed
    rulesOff.refresh();   // off / waiting / on (core RulesOffButton)
    if (!logWindow.out() && logWindow.wasOut() && isShowing()) SwingUtilities.invokeLater(() -> { if (!logWindow.out() && isShowing() && c.game() != null) logWindow.detach(); });   // left out last time   // left in its own window last time: out again (core HandWin)
    {   // a step taken: a hand card's enlargement goes, as the card may have left the hand under a pointer that has not
        // moved (core standard "A card's enlargement goes with the card"; CCN UE #310); moving the pointer brings it back
      int st = g.historySize();
      if (st != zoomStep) { zoomStep = st; Object k = Magnifier.key(); if (k instanceof String && (((String) k).startsWith("hand") || ((String) k).startsWith("dragon"))) Magnifier.hide(); }
    }
    if (botBar != null) botBar.refresh();
    if (ccue.ui.RollPreview.up() && g.historySize() != board.previewAt) ccue.ui.RollPreview.close();   // the game moved on: the preview goes
    Sounds.update(g); board.animateNewRolls(); board.animateMoves(); board.cards.update(g, c.replayingLog()); BannerTrackCcm.refreshAll(); diceTray.update();
    if (!tourShown && g.historySize() == 0 && c.tourWanted()) { tourShown = true; tourStep = 0; }   // set out for its tour, not yet started
    if (g.historySize() > 0 && wasSetOut) tourStep = -1;   // started (from the tour or not): the tour has done its job
    wasSetOut = g.historySize() == 0;
    if (g.turn() != turnSeen) { turnSeen = g.turn(); board.trackTurn(); selectedCard = null; }
    // solo and hot-seat: the side to play always has its baseline at the bottom
    if (c.isHotSeat() && g.historySize() > 0 && board.flipped != (g.active() == Side.TOP)) scheduleFlip();
    ccue.ui.FrontDoor.available(flip, c.isObserver(), I18n.t("ui.panel.flipPlayers"));   // greyed, still readable
    if (c.isObserver()) flip.setToolTipText(I18n.t("ui.panel.flipTip"));
    // the left-hand bar is the side whose baseline is at the bottom of the screen
    Side near = board.flipped ? Side.TOP : Side.BOTTOM;
    leftBar.set(g, near); rightBar.set(g, near.other());
    sideButton.setToolTipText(I18n.t("ui.panel.youArePlaying", c.sideLabel()));
    boolean revealed = g.lastStepRevealed();
    undoRedo.refresh(g.historySize(), lastStepText(g));
    refreshReset(g);
    refreshPrompt();
    c.afterRefresh();   // the player clocks follow the game
    hand.repaint(); table.repaint(); board.repaint(); leftBar.repaint(); rightBar.repaint();
    appendLog(g);
    if (ccue.ui.OneWindow.get(DICE_KEY) != null) ccue.ui.DiceRecord.refresh(DICE_KEY, () -> diceRows(c.game()));
  }

  /** Each step's phase key for Reset: its turn and the phase it was taken in. */
  static Object stepKey(Game g, int i) { return g.stepTurn(i) + ":" + g.stepPhase(i); }
  int resetTarget(Game g) {
    int n = g.historySize();
    return PhaseReset.target(n, i -> stepKey(g, i), g.turn() + ":" + g.phase(), PhaseReset.floor(n, g::stepRevealed, null));
  }
  void refreshReset(Game g) {
    int n = g.historySize(), t = resetTarget(g);
    Object now = g.turn() + ":" + g.phase();
    boolean on = t < n && !g.lastStepRevealed() && !c.isObserver() && g.phase() != Game.Phase.OVER;
    String tip = on ? I18n.t(PhaseReset.previous(n, i -> stepKey(g, i), now) ? "ui.reset.prevTip" : t > PhaseReset.phaseStart(n, i -> stepKey(g, i), now) ? "ui.reset.partTip" : "ui.reset.tip")
        : I18n.t(n <= 1 ? "ui.reset.none" : "ui.reset.limit");
    if (g.touchMove()) { on = false; tip = I18n.t("ui.panel.noUndoTouch"); }
    reset.setEnabled(on);
    reset.setToolTipText(ccue.ui.UndoRedo.tip(I18n.t("ui.reset.name"), tip, I18n.t("ui.reset.rule")));
  }
  /** Reset: Undo, step by step, back to where this phase (or the one just finished) began. */
  void resetPhase() {
    Game g = c.game(); if (g == null) return;
    PhaseReset.undoTo(resetTarget(g), () -> c.game() == null ? 0 : c.game().historySize(), () -> c.game() != null && !c.game().lastStepRevealed(), c::requestUndo);
    refresh();
  }

  /** A message in the prompt bar for a few seconds, without the error beep. */
  public void note(String s) { flashText = s; flashUntil = System.currentTimeMillis() + 5000; if (c.game() != null) refreshPrompt(); }
  { ccue.engine.RulesNote.prefix = I18n.t("ui.rulesNote.prefix"); }   // core rules notes in the game's words
  void flash(String s) { flashText = s; flashUntil = System.currentTimeMillis() + 4000; if (c.game() != null) refreshPrompt(); Toolkit.getDefaultToolkit().beep(); }

  /** The log shows which rolls and draws were secured once the game has any (online play, the dice service). */
  boolean logSecure;
  /** Each log line's place in the pane: {offset, message index} (for the bands). */
  final List<int[]> logSpans = new ArrayList<>();
  final LogBands logBands = new LogBands(log);
  /** The Dice record (core DiceRecord; standards "Dice record", as CCA): one row for every action that rolled or drew. */
  public void diceRecord() {
    Game g = c.game(); if (g == null) return;
    ccue.ui.DiceRecord.open(SwingUtilities.getWindowAncestor(this), DICE_KEY, I18n::t, () -> diceRows(c.game()), this::showLogLine,
        g.diceGame() == null ? null : () -> c.openDiceAudit(g.diceGame()));
  }
  static final String DICE_KEY = "ccm.diceRecord";
  static List<ccue.ui.DiceRecord.Row> diceRows(Game g) {
    List<ccue.ui.DiceRecord.Row> out = new ArrayList<>(); if (g == null) return out;
    List<Msg> lm = g.logMsgs();
    Map<Integer, List<Integer>> lines = new HashMap<>();
    for (int i = 0; i < lm.size(); i++) if (!lm.get(i).key.equals("log.turn")) lines.computeIfAbsent(g.logStep(i), k -> new ArrayList<>()).add(i);
    for (int step = 0; step < g.historySize(); step++) {
      char how = g.randomAt(step); if (how == ' ') continue;
      List<Integer> ls = lines.getOrDefault(step, Collections.emptyList());
      int line = ls.isEmpty() ? -1 : ls.get(0);
      StringBuilder what = new StringBuilder();
      if (step == 0) what.append(I18n.t("ui.dice.deal"));   // the start: the deck shuffled, hands dealt (its log lines are the scenario's notes)
      else for (int j : ls) if (g.logMark(j) != ' ') { if (what.length() > 0) what.append("  \u00b7  "); what.append(I18n.r(g, lm.get(j))); }
      if (what.length() == 0) for (int j : ls) { if (what.length() > 0) what.append("  \u00b7  "); what.append(I18n.r(g, lm.get(j))); }
      if (what.length() == 0) what.append(I18n.t("ui.dice.hiddenDraw"));
      int n = g.serviceNAt(step);
      ccue.ui.DiceRecord.Status st = how == 'L' ? ccue.ui.DiceRecord.Status.LOCAL : n > 0 ? ccue.ui.DiceRecord.Status.SERVICE : ccue.ui.DiceRecord.Status.BOTH;
      Side sd = g.stepActor(step);
      out.add(new ccue.ui.DiceRecord.Row(n, n, line, st, sd == null ? "" : I18n.side(g, sd), g.stepIndex(step), what.toString()));
    }
    return ccue.ui.DiceRecord.withGaps(out, I18n::t);
  }
  /** Shows a log message's line in the battle log, lit for a moment (the Dice record's rows). */
  public void showLogLine(int i) {
    for (int k = 0; k < logSpans.size(); k++) {
      if (logSpans.get(k)[1] != i) continue;
      int from = logSpans.get(k)[0], to = k + 1 < logSpans.size() ? logSpans.get(k + 1)[0] : log.getDocument().getLength();
      try {
        java.awt.geom.Rectangle2D r = log.modelToView2D(from);
        if (r != null) log.scrollRectToVisible(r.getBounds());
        Object h = log.getHighlighter().addHighlight(from, Math.max(from, to - 1), new javax.swing.text.DefaultHighlighter.DefaultHighlightPainter(new Color(0xbfe0ff)));
        javax.swing.Timer t = new javax.swing.Timer(2500, e -> log.getHighlighter().removeHighlight(h)); t.setRepeats(false); t.start();
      } catch (BadLocationException ignored) { }
      return;
    }
  }
  void appendLog(Game g) {
    List<Msg> l = g.logMsgs();
    boolean sec = g.secureGame();
    if (l.size() < logShown || sec != logSecure) { log.setText(""); logShown = 0; logSecure = sec; logSpans.clear(); }
    StyledDocument doc = log.getStyledDocument();
    for (int i = logShown; i < l.size(); i++) {
      Msg m = l.get(i);
      String k = m.key;
      logSpans.add(new int[] { doc.getLength(), i });
      try {
        if (k.equals("log.turn")) {   // the turn divider: a bar in the side's colour (as CCA and CCN)
          Side sd = LogIcons.arg(m, Side.class);
          SimpleAttributeSet bar = new SimpleAttributeSet();
          StyleConstants.setIcon(bar, new LogIcons.TurnBar(log, sd == null ? new Color(0x5a3e10) : board.sideColor(sd), I18n.r(g, m)));
          if (doc.getLength() > 0) doc.insertString(doc.getLength(), "\n", new SimpleAttributeSet());
          doc.insertString(doc.getLength(), " ", bar);
          doc.insertString(doc.getLength(), "\n", new SimpleAttributeSet());
          continue;
        }
        char mark = sec ? g.logMark(i) : ' ';
        int st = g.logStep(i); boolean firstOfStep = st >= 0 && (i == 0 || g.logStep(i - 1) != st);
        int sn = sec && firstOfStep ? g.serviceNAt(st) : 0;   // the online roll's number after the padlock (core standards "Dice record")
        if (sn > 0 && mark == ' ') mark = 'S';
        if (mark != ' ') icon(doc, mark == 'S' ? SecureIcon.LOCK : SecureIcon.WARN);   // secured roll or draw (padlock) or not
        if (sn > 0) doc.insertString(doc.getLength(), sn + " ", ROLL_STYLE);
        Icon act = LogIcons.action(g, m), unit = LogIcons.piece(g, m);
        if (act != null) icon(doc, act);
        if (unit != null && !k.equals("log.plays")) icon(doc, unit);
        int lineAt = doc.getLength();
        SimpleAttributeSet a = new SimpleAttributeSet();
        if (k.startsWith("log.override")) { StyleConstants.setBold(a, true); StyleConstants.setForeground(a, new Color(0xb01010)); }
        else if (k.equals("log.banner") || k.equals("log.wins") || k.equals("log.draw")) { StyleConstants.setBold(a, true); StyleConstants.setForeground(a, new Color(0x1a5a1a)); }
        else if (k.equals("log.eliminated") || k.equals("log.leaderEliminated") || k.equals("log.loses")) { StyleConstants.setBold(a, true); StyleConstants.setForeground(a, new Color(0x8a1a1a)); }
        else if (k.equals("log.plays")) StyleConstants.setBold(a, true);
        if (LogBands.significant(k)) StyleConstants.setBold(a, true);   // cards played, banners, losses: bold for good (CCN UE #183)
        if (hasDice(m)) {   // dice as die faces; the text between them as it is
          String[] parts = I18n.r(g, withDiceMarks(m)).split("\u0001", -1);
          for (int j = 0; j < parts.length; j++) {
            if (j % 2 == 0) { doc.insertString(doc.getLength(), parts[j], a); continue; }
            for (String f : parts[j].split(",")) if (!f.isEmpty()) icon(doc, LogIcons.die(Face.valueOf(f)));
          }
        } else doc.insertString(doc.getLength(), I18n.r(g, m), a);
        sideColours(doc, g, m, lineAt);
        // the action's index at the end of the first line of an action that rolled or drew ([t4.57], small and grey), as the Dice record shows it
        if (firstOfStep && g.randomAt(st) != ' ') { String sx = g.stepIndex(st); if (sx != null) doc.insertString(doc.getLength(), "  [" + sx + "]", INDEX_STYLE); }
        doc.insertString(doc.getLength(), "\n", new SimpleAttributeSet());
      } catch (BadLocationException ignored) { }
    }
    logShown = l.size();
    log.setCaretPosition(doc.getLength());
    // what happened since your last action sits on a band that fades over your next action or two (CCN UE #183)
    Side viewer = LogBands.viewer(c, g);
    logBands.apply(g, LogBands.hasActed(g, viewer) ? viewer : null, logSpans);
  }
  static final SimpleAttributeSet ROLL_STYLE = new SimpleAttributeSet(), INDEX_STYLE = new SimpleAttributeSet();
  static {
    StyleConstants.setBold(ROLL_STYLE, true); StyleConstants.setForeground(ROLL_STYLE, new Color(0x1a4a1a)); StyleConstants.setFontSize(ROLL_STYLE, 11);
    StyleConstants.setForeground(INDEX_STYLE, new Color(0x8a8070)); StyleConstants.setFontSize(INDEX_STYLE, 10);
  }
  /** Side names and units in the army's colour (as CCA and CCN). */
  void sideColours(StyledDocument doc, Game g, Msg m, int from) throws BadLocationException {
    Map<String, Side> names = new LinkedHashMap<>(); collectNames(g, m, names);
    if (names.isEmpty()) return;
    String text = doc.getText(from, doc.getLength() - from);
    List<String> order = new ArrayList<>(names.keySet()); order.sort((x, y) -> y.length() - x.length());   // longest first
    boolean[] done = new boolean[text.length()];
    for (String n : order) {
      if (n.isEmpty()) continue;
      SimpleAttributeSet a = new SimpleAttributeSet(); StyleConstants.setForeground(a, logColour(names.get(n)));
      for (int at = text.indexOf(n); at >= 0; at = text.indexOf(n, at + n.length())) {
        boolean free = true; for (int q = at; q < at + n.length(); q++) if (done[q]) { free = false; break; }
        if (!free) continue;
        for (int q = at; q < at + n.length(); q++) done[q] = true;
        doc.setCharacterAttributes(from + at, n.length(), a, false);
      }
    }
  }
  void collectNames(Game g, Object o, Map<String, Side> out) {
    if (o instanceof Msg) { for (Object x : ((Msg) o).args) collectNames(g, x, out); return; }
    if (o instanceof Msg.Join) { for (Object x : ((Msg.Join) o).parts) collectNames(g, x, out); return; }
    Piece p = o instanceof Msg.P ? g.piece(((Msg.P) o).id) : o instanceof Piece ? (Piece) o : null;
    if (p != null) { out.put(I18n.piece(g, p), p.side); return; }
    if (o instanceof Side) out.put(I18n.side(g, (Side) o), (Side) o);
  }
  /** A side's colour, dark enough to read on the log's light paper. */
  Color logColour(Side s) {
    Color c = board.sideColor(s);
    for (int i = 0; i < 5 && (0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue()) > 95; i++) c = c.darker();
    return c;
  }
  static void icon(StyledDocument doc, Icon ic) throws BadLocationException {
    SimpleAttributeSet a = new SimpleAttributeSet(); StyleConstants.setIcon(a, ic);
    doc.insertString(doc.getLength(), " ", a);
  }
  static boolean hasDice(Object o) {
    if (o instanceof Msg.Dice) return !((Msg.Dice) o).faces.isEmpty();
    if (o instanceof Msg) { for (Object x : ((Msg) o).args) if (hasDice(x)) return true; }
    if (o instanceof Msg.Join) { for (Object x : ((Msg.Join) o).parts) if (hasDice(x)) return true; }
    return false;
  }
  /** The message with each set of dice as \u0001FACE,FACE\u0001 (rendered as icons). */
  static Object withDiceMarks(Object o) {
    if (o instanceof Msg.Dice) { StringBuilder b = new StringBuilder("\u0001"); for (Face f : ((Msg.Dice) o).as(Face.class)) b.append(f.name()).append(','); return b.append('\u0001').toString(); }
    if (o instanceof Msg) { Msg m = (Msg) o; Object[] a = new Object[m.args.length]; for (int i = 0; i < a.length; i++) a[i] = withDiceMarks(m.args[i]); return new Msg(m.key, a); }
    if (o instanceof Msg.Join) { List<Object> l = new ArrayList<>(); for (Object x : ((Msg.Join) o).parts) l.add(withDiceMarks(x)); return Msg.join(l); }
    return o;
  }
  static Msg withDiceMarks(Msg m) { return (Msg) withDiceMarks((Object) m); }

  // ------------------------------------------------------------------ the scenario tour

  /** A new scenario set out: its tour may be shown again. */
  public void resetTour() { tourShown = false; tourStep = -1; }
  void startTour() { if (c.game() != null) { tourStep = 0; refresh(); } }
  /** The terrain a rule names, lit as its words come up (TourBeats). */
  final TourBeats tourBeats = new TourBeats(() -> { if (GamePanel.this.board != null) GamePanel.this.board.repaint(); refreshTourText(); });
  /** The tour step's text with the word being lit in bold (English rules only: the words are matched in English). */
  void refreshTourText() {
    Game g = c.game(); if (g == null || tourStep < 0) return;
    List<String[]> steps = tourSteps(g); if (tourStep >= steps.size()) return;
    String t = steps.get(tourStep)[1], w = tourBeats.word();
    if (w != null && "en".equals(I18n.language())) t = t.replaceFirst("(?i)\\b" + java.util.regex.Pattern.quote(w) + "\\b", "<b><u>" + w + "</u></b>");
    promptText.setText(I18n.t("ui.panel.tourStep", tourStep + 1, steps.size(), t)); wrapPrompt();
  }

  /** The tour, made from the scenario itself: the battle and who moves first, each side's forces and hand, then each
   *  special rule. Each step: {hexes to highlight, text}. */
  List<String[]> tourSteps(Game g) {
    Scenario sc = g.scenario; List<String[]> l = new ArrayList<>();
    String date = I18n.text().scenarioPart(sc, "date");
    String name = I18n.text().scenarioPart(sc, "name") + (date == null || date.isEmpty() ? "" : " — " + date);
    l.add(new String[] { "", I18n.t("ui.tour.overview", name, I18n.side(g, sc.first), sc.banners) });
    for (Side s : new Side[] { sc.first, sc.first.other() }) {
      int units = 0, leaders = 0; for (Piece p : g.pieces()) if (p.side == s && !p.gone) { if (p.isLeader()) leaders++; else units++; }
      String t = I18n.t("ui.tour.side", I18n.side(g, s), units, leaders, sc.cards.getOrDefault(s, 0));
      if (sc.commander.containsKey(s) && !sc.commander.get(s).isEmpty()) t += " " + I18n.t("ui.tour.commander", sc.commander.get(s));
      l.add(new String[] { "UNITS:" + s.name(), t });
    }
    if (sc.specialRules.isEmpty()) l.add(new String[] { "", I18n.t("ui.tour.noRules") });
    for (int i = 0; i < sc.specialRules.size(); i++) {
      l.add(new String[] { "RULE:" + i, I18n.t("ui.tour.rule", i + 1, I18n.text().scenarioPart(sc, "rule." + (i + 1))) });
    }
    return l;
  }

  /** Hexes highlighted by the current tour step. */
  public List<Board.Hex> tourHexes() {
    List<Board.Hex> l = new ArrayList<>();
    Game g = c.game(); if (g == null || tourStep < 0) return l;
    List<String[]> steps = tourSteps(g); if (tourStep >= steps.size()) return l;
    for (String tok : steps.get(tourStep)[0].split("\\s+")) {
      if (tok.startsWith("RULE:")) l.addAll(tourBeats.hexes());   // the terrain it names, each in step with its words
      else if (tok.startsWith("UNITS:")) { Side sd = Side.valueOf(tok.substring(6)); for (Piece p : g.pieces()) if (p.side == sd && !p.gone && p.hex != null && !l.contains(p.hex)) l.add(p.hex); }
    }
    return l;
  }

  // ------------------------------------------------------------------ prompt bar

  /** Wrap the prompt text to the space left of the buttons, so long text (tour, rules) never runs off the bar. */
  void wrapPrompt() {
    String t = promptText.getText(); if (t == null) return;
    String inner = t.startsWith("<html>") ? t.replaceFirst("^<html>(<div[^>]*>)?", "").replaceFirst("(</div>)?</html>$", "") : t;
    int avail = (prompt.getWidth() > 0 ? prompt.getWidth() : Math.max(600, getWidth() - 360)) - promptButtons.getPreferredSize().width - fixed.getPreferredSize().width - (stepTag.isVisible() ? stepTag.getPreferredSize().width + 10 : 0) - 52;
    int w = Math.max(220, avail);
    promptText.setText("<html>" + inner + "</html>");   // short text keeps its own width, so the buttons follow it
    if (promptText.getPreferredSize().width <= w) return;
    for (int i = 0; i < 4; i++) {   // CSS px and font metrics differ between platforms: measure and shrink until it fits
      promptText.setText("<html><div style='width:" + w + "px'>" + inner + "</div></html>");
      int over = promptText.getPreferredSize().width - Math.max(220, avail);
      if (over <= 0 || w <= 220) break;
      w = Math.max(220, w - over - 4);
    }
  }
  // ------------------------------------------------------------------ answer buttons on the left (core v0.140.0)
  /** The strip's line: tag, question, answers (or the answers first, left-handed). */
  final JPanel line = new JPanel();
  /** Left-handed (core standard "Answer buttons on the left or right", from CCN; a module setting): the answers at the
   *  strip's left end, the way on nearest the edge, then the tag and the question. Medieval's answers already run with
   *  the way on first (PromptKit.ordered), so their order stays (ChoiceBubble.answerOrder for a right-hand end). */
  static volatile boolean answersLeft;
  static final Set<GamePanel> LIVE = Collections.newSetFromMap(new WeakHashMap<>());
  public static void setAnswersLeft(boolean left) {
    if (answersLeft == left) return;
    answersLeft = left;
    SwingUtilities.invokeLater(() -> { for (GamePanel p : new ArrayList<>(LIVE)) { p.placeAnswers(); if (p.c.game() != null) p.refresh(); } });
  }
  void placeAnswers() {
    line.removeAll();
    if (answersLeft) { line.add(fixed); line.add(Box.createHorizontalStrut(12)); line.add(stepTag); line.add(Box.createHorizontalStrut(10)); line.add(promptText); line.add(Box.createHorizontalStrut(12)); line.add(promptButtons); line.add(Box.createHorizontalGlue()); }
    else { line.add(stepTag); line.add(Box.createHorizontalStrut(10)); line.add(promptText); line.add(Box.createHorizontalStrut(12)); line.add(promptButtons); line.add(Box.createHorizontalGlue()); line.add(Box.createHorizontalStrut(12)); line.add(fixed); }
    line.revalidate(); line.repaint();
  }

  // ------------------------------------------------------------------ choices beside the unit (core ChoiceBubble, v0.140.0)
  /** Decisions about one unit whose buttons go beside it on the battlefield (standard "Choices beside the unit", from
   *  CCN #130; option CHOICE_BUBBLE, Display › Move, off by default): a reaction, flags to ignore, a bonus attack, taking
   *  ground, a Leader check, a battle bonus die. The bar keeps the line of text. */
  static final EnumSet<Kind> BUBBLE_KINDS = EnumSet.of(Kind.RESPOND, Kind.IGNORE_FLAGS, Kind.BONUS_ATTACK, Kind.ADVANCE, Kind.LEADER_CHECK, Kind.BONUS_DIE);
  final JPanel bubble = ccue.ui.ChoiceBubble.panel();
  /** The bubble's answers in fixed places while a run of questions is about one unit (core ChoiceBubble.Held, v0.174.0). */
  final ccue.ui.ChoiceBubble.Held held = new ccue.ui.ChoiceBubble.Held();
  Board.Hex bubbleHex;
  /** Moves this decision's buttons from the bar into the bubble beside its unit, or puts the bubble away. */
  void bubbleUpdate() {
    ccue.ui.ChoiceBubble.hide(bubble); bubbleHex = null;
    Game g = c.game(); Decision d = g == null ? null : g.decision();
    if (!ViewOptions.on(ViewOptions.Opt.CHOICE_BUBBLE) || d == null || d.side == null || !c.canAct(d.side) || !BUBBLE_KINDS.contains(d.kind) || tourStep >= 0) { held.end(); return; }
    Board.Hex h = null;
    if (d.subject > 0) { Piece p = g.piece(d.subject); if (p != null && !p.gone && p.hex != null) h = p.hex; }
    for (Integer id : d.pieces) { if (h != null) break; Piece p = g.piece(id); if (p != null && !p.gone && p.hex != null) h = p.hex; }
    if (h == null && !g.battleHexes().isEmpty()) h = g.battleHexes().iterator().next();
    if (h == null) { held.end(); return; }
    bubbleHex = h;
    List<JButton> right = new ArrayList<>();   // the answers, the way on last; tick boxes and switches stay in the strip
    for (Component x : promptButtons.getComponents()) if (x instanceof JButton && ccue.ui.PromptKit.role((JButton) x) != null) right.add(0, (JButton) x);
    if (!held.show("q:" + d.kind + ":" + d.side + ":" + g.turn(), h, answersLeft, right, bubble, board)) { bubbleHex = null; return; }
    positionBubble();
  }
  /** Beside the unit, clear of the battle's hexes, inside the battlefield; after each paint. */
  void positionBubble() {
    if (bubbleHex == null || bubble.getParent() != board) return;
    java.awt.geom.Point2D cc = board.centre(bubbleHex), sc0 = board.toScreen(cc.getX(), cc.getY());
    double rr = BoardCanvas.R * board.scaleAt(cc);
    List<java.awt.geom.Point2D> keep = new ArrayList<>(); keep.add(sc0);
    Game g = c.game();
    if (g != null) for (Board.Hex hx : g.battleHexes()) { java.awt.geom.Point2D q = board.centre(hx); keep.add(board.toScreen(q.getX(), q.getY())); }
    Rectangle r = held.place(bubble.getPreferredSize(), sc0.getX(), sc0.getY(), rr, keep, board.getWidth(), board.getHeight());
    if (!r.equals(bubble.getBounds())) { bubble.setBounds(r); bubble.validate(); }
  }

  void donePrompt() {
    // Go first, Decline and Costly next, Optional last (core PromptKit.ordered); toggles stay at the end
    List<JButton> bs = new ArrayList<>(); List<Component> rest = new ArrayList<>();
    for (Component x : promptButtons.getComponents()) if (x instanceof JButton && ccue.ui.PromptKit.role((JButton) x) != null) bs.add((JButton) x); else rest.add(x);
    promptButtons.removeAll();
    for (JButton b : ccue.ui.PromptKit.ordered(bs)) promptButtons.add(b);
    for (Component x : rest) promptButtons.add(x);
    manualBadge();
    bubbleUpdate();
    placeFixed();
    wrapPrompt(); prompt.revalidate(); prompt.repaint();
  }
  /** Moves the step's answers from the staging row to their fixed places (core FixedButtons). A tour has its three places
   *  (Back, Next, Start game / End tour; Next greyed on the last page, Back on the first). A run of the game's questions
   *  of one kind, for one side, in one turn, places each answer by its role and its order in that role, the way on (Go)
   *  last, nearest the strip's end; a place that does not apply at a step stays greyed. When an answer comes that the run
   *  has not had (or a wider label), the places are laid out once more for all the run has had, so they keep still after. */
  void placeFixed() {
    List<JButton> bs = new ArrayList<>();
    for (Component x : promptButtons.getComponents()) if (x instanceof JButton && ccue.ui.PromptKit.role((JButton) x) != null) bs.add((JButton) x);
    for (JButton b : bs) promptButtons.remove(b);
    Game g = c.game(); Decision d = g == null ? null : g.decision();
    if (tourStep >= 0) {
      fixed.begin("tour", answersLeft).place("back", I18n.t("ui.panel.tourBack")).place("next", I18n.t("ui.panel.tourNext"))
          .place("end", I18n.t("ui.panel.startGame"), I18n.t("ui.panel.tourEnd"));
      for (JButton b : bs) { Object id = b.getClientProperty(PLACE); if (id != null) fixed.put((String) id, b); }
      fixed.done(); return;
    }
    String run = bubbleHex != null ? "bubble" : g == null ? "none" : d == null || g.historySize() == 0 ? "ready:" + g.historySize() : "q:" + d.kind + ":" + d.side + ":" + g.turn();
    List<JButton> right = new ArrayList<>(bs); Collections.reverse(right);   // the way on last, nearest the strip's end
    if (!run.equals(fixed.dialogue())) {   // a new run: places that a count can widen get their room now, so nothing moves later
      fixed.begin(run, answersLeft);
      for (JButton b : right) { Object r = b.getClientProperty(RESERVE); if (r instanceof String[]) fixed.reserve(ccue.ui.FixedButtons.countless(b), (String[]) r); }
    }
    fixed.answers(run, answersLeft, right);
    fixed.done();
  }
  /** Manual: the prompt starts with "[Rules OFF]" (or "[Army: Rules OFF]" for each army playing in Manual). */
  void manualBadge() {
    Game g = c.game(); if (g == null || !g.anyManual() || flashText != null) return;
    StringBuilder b = new StringBuilder();
    if (g.allManual()) { boolean sup = false; for (Side s : Side.values()) sup |= g.supervised(s); b.append('[').append(I18n.t("ui.manual.badgeAll")).append(sup ? " · " + I18n.t("ui.manual.supervised") : "").append("] "); }
    else for (Side s : Side.values()) if (g.manual(s)) b.append('[').append(I18n.t("ui.manual.badge", I18n.side(g, s))).append(g.supervised(s) ? " · " + I18n.t("ui.manual.supervised") : "").append("] ");
    String t = promptText.getText(); boolean html = t.startsWith("<html>");
    if (!t.contains(BattleNotes.esc(b.toString().trim()))) promptText.setText((html ? "<html>" : "") + (html ? BattleNotes.esc(b.toString()) : b.toString()) + (html ? t.substring(6) : t));
  }

  // ---------------------------------------------------------------- Manual: the rules off (core RulesOff, OffBoardPalette; from CCA UE #32)
  JMenuItem saveScenarioItem(Game g) {
    JMenuItem ss = new JMenuItem(I18n.t("ui.scenario.save")); ss.setToolTipText(ccue.ui.Tip.wrap(I18n.t(g.beforeFirstCard() ? "ui.scenario.saveTip" : "ui.scenario.saveLate")));
    ss.setEnabled(g.beforeFirstCard()); ss.addActionListener(ev -> c.saveScenario()); return ss;
  }
  JMenu manualMenu(Game g) {
    boolean anyOn = g.anyManual();
    JMenu mm = new JMenu(I18n.t(anyOn ? "ui.manual.tools" : "ui.manual.menu"));
    if (!g.allManual()) {
      JMenuItem on = new JMenuItem(I18n.t("ui.manual.playInAll")); on.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.manual.playInAllTip")));
      on.setEnabled(c.canAct(Side.TOP) || c.canAct(Side.BOTTOM)); on.addActionListener(ev -> playInManual()); mm.add(on);
    }
    // Save scenario (core standards; "adjacent to manual before a game starts, saves without players"; Full module only):
    // the battle as it stands, with any changes made in Manual, as a scenario of the player's own
    if (c.canSaveScenario()) mm.add(saveScenarioItem(g));
    Side ms = null; for (Side s : Side.values()) if (c.canCorrect(s)) { ms = s; break; }
    final Side tool = ms;
    mm.addSeparator();
    JCheckBoxMenuItem ob = new JCheckBoxMenuItem(I18n.t("ui.rulesOff.offBoard"), board.offBoard.isOpen());
    ob.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.rulesOff.offBoardTip"))); ob.setEnabled(tool != null); ob.addActionListener(ev -> board.offBoard.toggle(this)); mm.add(ob);
    JMenuItem roll = new JMenuItem(I18n.t("ui.manual.rollDice")); roll.addActionListener(ev -> { Integer n = askDice(null, null); if (n != null) manualAct(manualAction("ROLL", String.valueOf(n))); });
    JMenuItem draw = new JMenuItem(I18n.t("ui.manual.draw")); draw.addActionListener(ev -> manualAct(manualAction("DRAWC", tool.name())));
    JMenuItem take = new JMenuItem(I18n.t("ui.manual.takeDiscard")); take.addActionListener(ev -> {
      List<Card> d = new ArrayList<>(new LinkedHashSet<>(g.discardPile())); if (d.isEmpty()) { flash(I18n.t("ui.manual.noDiscards")); return; }
      Object[] names = d.stream().map(I18n::card).toArray();
      Object pick = JOptionPane.showInputDialog(this, I18n.t("ui.manual.takeDiscard"), I18n.t("ui.manual.menu"), JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
      if (pick != null) manualAct(manualAction("TAKEDISC", tool.name(), d.get(Arrays.asList(names).indexOf(pick)).name()));
    });
    JMenuItem disc = new JMenuItem(I18n.t("ui.manual.discardRandom")); disc.addActionListener(ev -> manualAct(manualAction("DISCARDR", tool.name())));
    roll.setEnabled(tool != null); mm.add(roll);
    for (JMenuItem it : new JMenuItem[] { draw, take, disc }) { it.setEnabled(tool != null && !g.hiddenHands() && g.solo == null); mm.add(it); }   // (solo: the card display decides the hand) a hand stays its commander's
    mm.addSeparator();
    for (Side s : Side.values()) {
      JMenuItem plus = new JMenuItem(I18n.t("ui.manual.bannerPlus", I18n.side(g, s))); plus.addActionListener(ev -> manualAct(manualAction("BANNERS", s.name(), String.valueOf(g.banners(s) + 1))));
      JMenuItem minus = new JMenuItem(I18n.t("ui.manual.bannerMinus", I18n.side(g, s))); minus.addActionListener(ev -> manualAct(manualAction("BANNERS", s.name(), String.valueOf(Math.max(0, g.banners(s) - 1)))));
      plus.setEnabled(tool != null); minus.setEnabled(tool != null && g.banners(s) > 0); mm.add(plus); mm.add(minus);
    }
    return mm;
  }
  static Action manualAction(String op, String... args) { List<String> a = new ArrayList<>(); a.add(op); a.addAll(Arrays.asList(args)); a.add("Manual"); return new Action(Action.Type.OVERRIDE, a.toArray(new String[0])); }
  void manualAct(Action a) { try { c.act(a); } catch (IllegalArgumentException ex) { flash(I18n.err(c.game(), ex)); } refresh(); }
  /** How many dice (1–16): the rules' count offered first when there is one. */
  Integer askDice(Integer byRules, String why) {
    SpinnerNumberModel sm = new SpinnerNumberModel(byRules == null || byRules < 1 ? 1 : Math.min(16, byRules), 1, 16, 1);
    JPanel p = new JPanel(new BorderLayout(6, 6));
    if (why != null) p.add(new JLabel("<html><body style='width:300px'>" + BattleNotes.esc(why) + "</body></html>"), BorderLayout.NORTH);
    p.add(new JLabel(I18n.t("ui.manual.howMany")), BorderLayout.WEST); p.add(new JSpinner(sm), BorderLayout.CENTER);
    int k = JOptionPane.showConfirmDialog(this, p, I18n.t("ui.manual.rollDice"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
    return k == JOptionPane.OK_OPTION ? (Integer) sm.getValue() : null;
  }
  /** Combat by hand: the dice the rules give, Roll N dice (through the module's dice), then the hits and flags counted
   *  against the target, with Apply hits and the Leader check; Cancel rolls nothing. */
  void manualCombat(Piece a, Piece t) {
    Game g = c.game(); int n = g.diceByRules(a, t);
    Integer k = askDice(n, I18n.t("ui.manual.combatHead", I18n.piece(g, a), I18n.piece(g, t), n));
    if (k == null) { note(I18n.t("ui.manual.noBattle")); return; }
    int before = g.rolls.size();
    manualAct(manualAction("ROLL", String.valueOf(k), String.valueOf(a.id), String.valueOf(t.id)));
    SwingUtilities.invokeLater(() -> manualResult(a.id, t.id, before, 0));
  }
  void manualResult(int att, int tgt, int before, int tries) {
    Game g = c.game(); if (g == null) return;
    if (g.rolls.size() <= before) { if (tries < 60) { javax.swing.Timer w = new javax.swing.Timer(400, e -> manualResult(att, tgt, before, tries + 1)); w.setRepeats(false); w.start(); } return; }   // online dice: they come back shortly
    Game.Roll r = g.rolls.get(g.rolls.size() - 1); Piece t = g.piece(tgt);
    List<Object> opts = new ArrayList<>(); List<Runnable> runs = new ArrayList<>();
    if (r.hits > 0 && !t.gone) { opts.add(I18n.t("ui.manual.applyHits", r.hits)); runs.add(() -> manualAct(t.isLeader() || r.hits >= t.blocks ? manualAction("REMOVE", String.valueOf(t.id)) : manualAction("BLOCKS", String.valueOf(t.id), String.valueOf(t.blocks - r.hits)))); }
    Piece ld = t.isLeader() || t.hex == null ? null : g.leaderAt(t.hex);
    if (ld != null && r.hits > 0) { opts.add(I18n.t("ui.manual.leaderCheck")); runs.add(() -> manualAct(manualAction("ROLL", "2", String.valueOf(att), String.valueOf(ld.id)))); }
    opts.add(I18n.t("ui.module.close")); runs.add(() -> { });
    String msg = I18n.t("ui.manual.result", Math.max(0, r.hits), Math.max(0, r.flags)) + (r.flags > 0 ? " " + I18n.t("ui.manual.flagsDrag") : "");
    int k = JOptionPane.showOptionDialog(this, msg, I18n.t("ui.manual.combat"), JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, opts.toArray(), opts.get(0));
    if (k >= 0) runs.get(k).run();
  }
  /** Play with the rules off, the whole table (a reason asked; Supervised: the log says what the rules would have allowed). */
  void playInManual() {
    JTextField why = new JTextField(30); JCheckBox sup = new JCheckBox(I18n.t("ui.manual.supervisedTick"));
    sup.setToolTipText(I18n.t("ui.manual.supervisedTip"));
    JPanel p = new JPanel(new BorderLayout(4, 6)); p.add(new JLabel("<html><body style='width:340px'>" + I18n.t("ui.manual.whyAll") + "</body></html>"), BorderLayout.NORTH); p.add(why, BorderLayout.CENTER); p.add(sup, BorderLayout.SOUTH);
    int k = JOptionPane.showConfirmDialog(this, p, I18n.t("ui.manual.menu"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
    if (k != JOptionPane.OK_OPTION || why.getText().trim().isEmpty()) return;
    try { c.requestOverride(new Action(Action.Type.OVERRIDE, "MANUAL", "ALL", sup.isSelected() ? "2" : "1", why.getText().trim().replace('|', '/'))); } catch (IllegalArgumentException ex) { flash(I18n.err(c.game(), ex)); }
    refresh();
  }
  /** May this player turn the rules back on now? */
  boolean canTurnRulesOn(Game g) {
    if (g == null || g.phase() == Game.Phase.OVER || !g.anyManual()) return false;
    for (Side s : Side.values()) if (g.manual(s) && c.canAct(s)) return true;
    return false;
  }
  /** A click on the Rules OFF strip, or More › Back to the rules: the return check of each army in Manual, then one
   *  OK / Cancel saying where play goes on (as it stands; with a battle half fought, from the start of the active side's turn). */
  void offerRulesBack() {
    Game g = c.game(); if (!canTurnRulesOn(g)) return;
    List<Msg> bad = new ArrayList<>(); for (Side s : Side.values()) if (g.manual(s)) bad.addAll(g.returnCheck(s));
    if (!bad.isEmpty()) {
      StringBuilder b = new StringBuilder("<html><body style='width:380px'>" + I18n.t("ui.manual.putRight") + "<ul>");
      for (Msg m : bad) b.append("<li>").append(BattleNotes.esc(I18n.r(g, m))).append("</li>");
      JOptionPane.showMessageDialog(this, b.append("</ul></body></html>").toString(), I18n.t("ui.manual.backTitle"), JOptionPane.WARNING_MESSAGE); return;
    }
    boolean half = g.halfFought();
    String text = half ? I18n.t("ui.manual.rulesOnTurn", I18n.side(g, g.active())) : I18n.t("ui.manual.rulesOn");
    int k = JOptionPane.showConfirmDialog(this, "<html><body style='width:340px'>" + text + "</body></html>", I18n.t("ui.manual.backTitle"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
    if (k != JOptionPane.OK_OPTION) return;
    String at = half ? "TURN:" + g.active().name() : "STAND";
    manualAct(new Action(Action.Type.OVERRIDE, "MANUAL", g.allManual() ? "ALL" : manualSide(g), "0", "-", at));
    board.offBoard.close();
  }
  String manualSide(Game g) { for (Side s : Side.values()) if (g.manual(s)) return s.name(); return "ALL"; }
  /** Card activation's follow-up (core standard): the card just played stays ahead of the step, with Cancel taking
   *  the play back, until dice are rolled or a hidden card is drawn. */
  void cardAhead(Game g, Decision d) {
    if (g.played() == null || g.cancellablePlay() < 0) return;
    promptText.setIcon(cardIcon(g.played()));
    button(I18n.t("ui.panel.cancel"), () -> c.cancelPlay(), ccue.ui.PromptKit.Role.DECLINE).setToolTipText(I18n.t("ui.panel.cancelPlayTip", I18n.card(g.played())));
  }
  /** The step tag for this screen (core standard "The step tag"). Optional steps are CHOICE, the others MOVE; with both
   *  sides held here the tag names the side in its army's colour. */
  void setTag(Game g, Decision d, boolean mine) {
    if (d == null || d.kind == Kind.GAME_OVER || d.side == null) { stepTag.set(null, null, null); return; }
    if (!mine) { stepTag.set(ccue.ui.PromptKit.Step.WAITING, I18n.t("ui.tag.waiting"), null); return; }
    boolean choice = optionalStep(d);
    boolean both = c.canAct(Side.TOP) && c.canAct(Side.BOTTOM);
    ccue.ui.PromptKit.Step st = choice ? ccue.ui.PromptKit.Step.CHOICE : ccue.ui.PromptKit.Step.MOVE;
    if (both) stepTag.set(st, I18n.t(choice ? "ui.tag.sideChoice" : "ui.tag.sideMove", I18n.side(g, d.side)), board.sideColor(d.side));
    else stepTag.set(st, I18n.t(choice ? "ui.tag.yourChoice" : "ui.tag.yourMove"), null);
  }
  static boolean optionalStep(Decision d) {
    switch (d.kind) {
      case END_ACTIONS: return !d.pieces.isEmpty();   // (End turn before the draw is the turn's own step)
      case INSPIRE: case BONUS_DIE: case AMBUSH: case RESPOND: case ADVANCE: case BONUS_ATTACK: return true;
      case SELECT_PIECE: return d.canDecline;
      default: return false;
    }
  }
  /** The sentence without the side's name in front, once the tag says whose step it is. */
  static String dropSide(Game g, Decision d, String text) {
    if (text == null || d.side == null) return text;
    String side = I18n.side(g, d.side);
    for (String sep : new String[] { ": ", "：" }) if (text.startsWith(side + sep)) { String t = text.substring(side.length() + sep.length()); return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1); }
    return text;
  }

  void refreshPrompt() {
    Game g = c.game(); Decision d = g.decision();
    ask(askKey(g, d));
    promptButtons.removeAll(); ccue.ui.ChoiceBubble.hide(bubble); bubbleHex = null;
    stepTag.set(null, null, null); promptText.setIcon(null);
    List<String[]> steps = tourSteps(g);
    if (tourStep >= 0 && tourStep < steps.size()) {
      int n = steps.size();
      String spec = steps.get(tourStep)[0];
      tourBeats.show(tourStep + ":" + spec, spec.startsWith("RULE:") ? TourBeats.beats(g, g.scenario.specialRules.get(Integer.parseInt(spec.substring(5)))) : Collections.emptyList());
      promptText.setText(I18n.t("ui.panel.tourStep", tourStep + 1, n, steps.get(tourStep)[1]));
      if (tourStep > 0) button(I18n.t("ui.panel.tourBack"), () -> { tourStep--; refresh(); }, ccue.ui.PromptKit.Role.DECLINE).putClientProperty(PLACE, "back");
      if (tourStep < n - 1) button(I18n.t("ui.panel.tourNext"), () -> { if (!tourBeats.nextBeat()) { tourStep++; refresh(); } }, ccue.ui.PromptKit.Role.GO).putClientProperty(PLACE, "next");
      boolean notStarted = g.historySize() == 0;   // before the game: "Start game" on every page; during a game: back to it
      button(I18n.t(notStarted ? "ui.panel.startGame" : "ui.panel.tourEnd"), () -> { tourStep = -1; if (notStarted) c.startGame(); refresh(); }, tourStep == n - 1 || notStarted ? ccue.ui.PromptKit.Role.GO : ccue.ui.PromptKit.Role.DECLINE).putClientProperty(PLACE, "end");
      { JCheckBox off = new JCheckBox(I18n.t("ui.tour.offFuture"), !c.tourWanted());   // tours on for everyone, off in one click (core standard)
        off.setToolTipText(I18n.t("ui.tour.offFutureTip")); off.setOpaque(false); off.setForeground(promptText.getForeground());
        off.addActionListener(e -> c.setToursOff(off.isSelected())); promptButtons.add(off); }
      donePrompt(); refreshTourText(); return;
    }
    tourBeats.stop();
    if (g.historySize() == 0) {   // set out, not started: every scenario waits for "Start game"
      int nr = g.scenario.specialRules.size();
      promptText.setText(I18n.t("ui.panel.ready", I18n.text().scenarioPart(g.scenario, "name"), nr > 0 ? I18n.t("ui.panel.readyRules", nr) : I18n.t("ui.panel.readyNoRules")));
      if (nr > 0) button(I18n.t("ui.panel.battleNotes"), () -> BattleNotes.show(this, g), ccue.ui.PromptKit.Role.OPTIONAL);
      button(I18n.t("ui.panel.showTour"), () -> { tourStep = 0; refresh(); }, ccue.ui.PromptKit.Role.OPTIONAL);
      button(I18n.t("ui.panel.startGame"), () -> { c.startGame(); refresh(); }, ccue.ui.PromptKit.Role.GO);
      donePrompt(); return;
    }
    if (d == null) { promptText.setText(" "); donePrompt(); return; }
    boolean mine = d.side != null && c.canAct(d.side);
    setTag(g, d, mine);
    if (board.noticeOn()) {   // a forced retreat is announced to both players before it moves (core standard)
      Piece nu = g.piece(board.noticeUnit);
      stepTag.set(ccue.ui.PromptKit.Step.NO_CHOICE, I18n.t("ui.tag.noChoice"), null);
      promptText.setText(I18n.t("ui.retreat.forced", I18n.piece(g, nu), board.noticeWay.size() - 1));
      donePrompt(); return;
    }
    String dp = d.msg != null ? I18n.r(g, d.msg) : d.prompt;
    if (mine) dp = dropSide(g, d, dp);
    String text = dp;
    if (flashText != null) text = "⚠ " + flashText;
    else if (!mine && d.kind != Kind.GAME_OVER) {
      text = "<html>" + I18n.t("ui.panel.waitingFor", I18n.side(g, d.side), dp.replaceFirst("^[^:：]*[:：]\\s*", ""));
      if (d.side != g.active()) text += "<br>" + I18n.t("ui.panel.theirChoice");
      text += "</html>";
    }
    promptText.setText(text);
    if (mine) switch (d.kind) {
      case PLAY_CARD:
        if (selectedCard != null && d.cards.contains(selectedCard)) {   // card activation: raised, its face ahead, Cancel puts it back
          Card sc = selectedCard;
          promptText.setIcon(cardIcon(sc));
          if (flashText == null) promptText.setText(I18n.t(g.scoutOnly(sc) ? "ui.panel.cardAsScout" : "ui.panel.cardChoose", I18n.card(sc)));
          if (!g.scoutOnly(sc)) button(I18n.t("ui.panel.playOrders"), () -> { selectedCard = null; act(new Action(Action.Type.PLAY_CARD, sc.name())); }, ccue.ui.PromptKit.Role.GO);
          if (sc.scoutAlternative()) button(I18n.t("ui.panel.asScout"), () -> { selectedCard = null; act(new Action(Action.Type.PLAY_CARD, sc.name(), "SCOUT")); }, g.scoutOnly(sc) ? ccue.ui.PromptKit.Role.GO : ccue.ui.PromptKit.Role.OPTIONAL);
          button(I18n.t("ui.panel.cancel"), () -> { selectedCard = null; refresh(); }, ccue.ui.PromptKit.Role.DECLINE);
        }
        else { if (flashText == null && g.solo == null) promptText.setText(I18n.t("ui.panel.playCardHint")); backReset(); }   // (solo: the Fate Die's own words stay) said once (Mark, 29 Dec 2026); a card waiting for its choice has Cancel only
        break;
      case SOLO_FLIP:   // CDG Solo System: the slots with a face-down card (a click on the card does the same)
        for (String sl : d.options) button(I18n.t("ui.panel.soloFlipSlot", sl), () -> act(new Action(Action.Type.CHOOSE_CARD, sl)), ccue.ui.PromptKit.Role.GO);
        break;
      case SOLO_KEEP:   // Power of Three: the card kept
        for (Card sc : d.cards) button(I18n.t("ui.panel.keepCard", I18n.card(sc)), () -> act(new Action(Action.Type.CHOOSE_CARD, sc.name())), ccue.ui.PromptKit.Role.GO, cardIcon(sc));
        break;
      case SCOUT_PICK:
        for (Card sc : d.cards) button(I18n.t("ui.panel.keepCard", I18n.card(sc)), () -> act(new Action(Action.Type.PLAY_CARD, sc.name())), ccue.ui.PromptKit.Role.GO, cardIcon(sc));
        if (d.options.contains("BANNER")) button(I18n.t("ui.panel.scoutBanner"), () -> act(new Action(Action.Type.SPEND, "BANNER")), ccue.ui.PromptKit.Role.OPTIONAL);
        break;
      case INSPIRE:
        cardAhead(g, d);
        for (String o : d.options) {
          JButton b = button(I18n.t("ila." + o), () -> act(new Action(Action.Type.INSPIRE, o)), ccue.ui.PromptKit.Role.OPTIONAL, tokenIcon(1));
          BufferedImage card = PlayerAids.ilaCard(o, g.scenario.sheet.get(d.side));
          if (card == null) b.setToolTipText(I18n.has("ui.ila.tip." + o) ? I18n.t("ui.ila.tip." + o) : null);
          else showCardOnHover(b, "ila" + o, card);   // the whole Inspired Action card (Mark, 29 Dec 2026)
        }
        button(I18n.t("ui.panel.noInspired"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
        break;
      case END_ACTIONS:
        if (d.pieces.isEmpty()) {   // End turn before the draw (core PlayFlow.askEndTurn): Back can still take back the last step
          endButton(I18n.t("ui.panel.endTurnDraw"), () -> { board.selected = null; act(new Action(Action.Type.DECLINE)); }, false);
          break;
        }
        if (board.selected == null && flashText == null) promptText.setText(I18n.t("ui.panel.moveALeaderHint", dp));
        endButton(I18n.t("ui.panel.endTurn"), () -> { board.selected = null; act(new Action(Action.Type.DECLINE)); }, false);
        break;
      case BONUS_DIE:
        if (!d.options.isEmpty() && d.options.get(0).startsWith("BID:")) {   // Bosworth: tokens paid in secret for a noble's roll
          for (String o : d.options) { int k = Integer.parseInt(o.substring(4)); button(I18n.t("ui.panel.nobleBid", k), () -> act(new Action(Action.Type.SPEND, o)), ccue.ui.PromptKit.Role.OPTIONAL, tokenIcon(k)); }
          button(I18n.t("ui.panel.nobleNoBid"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
          break;
        }
        if (!d.options.isEmpty() && d.options.get(0).startsWith("DUEL:")) {   // VIK12: Personal Combat, tokens for extra dice
          for (String o : d.options) { int k = Integer.parseInt(o.substring(5)); button(k == 0 ? I18n.t(d.canDecline ? "ui.panel.duel0" : "ui.panel.duelAnswer0") : I18n.t(d.canDecline ? "ui.panel.duel" : "ui.panel.duelAnswer", k), () -> act(new Action(Action.Type.SPEND, o)), d.canDecline ? ccue.ui.PromptKit.Role.OPTIONAL : ccue.ui.PromptKit.Role.GO, k > 0 ? tokenIcon(k) : null); }
          if (d.canDecline) button(I18n.t("ui.panel.noDuel"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
          break;
        }
        if (d.options.contains("FALLBACK")) {   // MS02 Fall Back: a sword taken as a flag
          button(I18n.t("ui.panel.fallBack"), () -> act(new Action(Action.Type.SPEND, "FALLBACK")), ccue.ui.PromptKit.Role.OPTIONAL).setToolTipText(I18n.t("ui.panel.fallBackTip"));
          button(I18n.t("ui.panel.takeHit"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
          break;
        }
        if (d.msg != null && "prompt.bonusBack".equals(d.msg.key)) {
          // Battle Back: [token "Battle Back (+1 die)"] [Battle Back] [Decline] (Mark, 31 Dec 2026: "offer buttons in the form
          // [Icon: Battle Back (+1 die)] [Battle Back]"; "Ability to decline battle back is an important tactical decision").
          // The +1 die button greyed, still readable, when this turn's token is spent; Decline in games from 0.0.155 (BB_ASK)
          int k = g.sheet(d.side).battleBonus;
          if (d.options.contains("BATTLE_BONUS") || d.spent.contains("BATTLE_BONUS")) {
            JButton bb = button(I18n.t("ui.panel.battleBackBonus", k), () -> act(new Action(Action.Type.SPEND, "BATTLE_BONUS")), ccue.ui.PromptKit.Role.OPTIONAL, tokenIcon(1));
            bb.setToolTipText(I18n.t("ui.panel.battleBackBonusTip", k));
            if (!d.options.contains("BATTLE_BONUS")) ccue.ui.FrontDoor.available(bb, false, I18n.t("ui.panel.tokenSpent"));
          }
          button(I18n.t("ui.panel.battleBack"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.GO);
          if (d.options.contains("NO_BACK")) button(I18n.t("ui.panel.declineBack"), () -> act(new Action(Action.Type.SPEND, "NO_BACK")), ccue.ui.PromptKit.Role.COSTLY).setToolTipText(I18n.t("ui.panel.declineBackTip"));
          break;
        }
        for (String o : d.options) tile(o, g.sheet(d.side).battleBonus, null).addActionListener(e -> act(new Action(Action.Type.SPEND, o)));
        button(I18n.t("ui.panel.noToken"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
        break;
      case AMBUSH:
        if (!g.hand(d.side).contains(Card.AMBUSH) && ViewOptions.on(ViewOptions.Opt.ASK_ONLY_HOLDING) && !(c.canAct(Side.TOP) && c.canAct(Side.BOTTOM))) {   // no Ambush in hand: not asked (as RESPOND)
          int key = g.historySize();
          if (autoStandAt != key) { autoStandAt = key; SwingUtilities.invokeLater(() -> { if (c.game().historySize() == key) act(new Action(Action.Type.DECLINE)); }); }
          break;
        }
        for (int id : d.pieces) button(I18n.t("ui.panel.ambushWith", I18n.piece(g, g.piece(id))), () -> act(new Action(Action.Type.SELECT_PIECE, String.valueOf(id))), ccue.ui.PromptKit.Role.OPTIONAL, cardIcon(Card.AMBUSH));
        button(I18n.t("ui.panel.noAmbush"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
        askOnlyHoldingTick();
        break;
      case ORDER: {
        cardAhead(g, d);
        int n = 0; for (Piece p : g.pieces()) if ((p.ordered || p.detached) && p.side == d.side && !p.gone) n++;
        // as Finish movement and Finish combat (Mark, 30 Dec 2026: "same for ordering buttons as for movement and combat"):
        // red with the "!" while units can still be ordered, green when none can; the count in its hover
        endButton(I18n.t("ui.panel.doneOrdering"), () -> act(new Action(Action.Type.ORDERS_DONE)), !d.pieces.isEmpty(), "ui.panel.finishLeftOrder", n, I18n.t("ui.panel.doneOrderingTip"));
        backReset();
        if (d.options.contains("ORDER_LEADER")) tile("ORDER_LEADER", 0, null).addActionListener(e -> orderLeader());   // BYZ04
        if (d.options.contains("RALLY_ON_LEADER")) tile("RALLY_ON_LEADER", 0, null).addActionListener(e -> rallyOnLeader());
        for (String o : d.spent) if (o.equals("ORDER_LEADER") || o.equals("RALLY_ON_LEADER")) tokenSpent(tile(o, 0, null));
        if (d.options.contains("CAMP")) button(I18n.t("ui.panel.placeCamp"), () -> placeCamp(), ccue.ui.PromptKit.Role.OPTIONAL).setToolTipText(I18n.t("ui.panel.placeCampTip"));
        if (d.options.contains("ONE_UNIT"))   // the card's printed plain "Or order one unit of your choice" (games from 0.0.140)
          button(I18n.t("ui.panel.oneUnit"), () -> act(new Action(Action.Type.SPEND, "ONE_UNIT")), ccue.ui.PromptKit.Role.OPTIONAL, cardIcon(g.effectiveCard()))
            .setToolTipText(I18n.t(g.effectiveCard() != null && g.effectiveCard().group == Card.Group.LEADERSHIP ? "ui.panel.oneUnitTipLeadership" : "ui.panel.oneUnitTip"));
        if (d.options.contains("RELEASE")) button(I18n.t("ui.panel.release"), () -> act(new Action(Action.Type.SPEND, "RELEASE")), ccue.ui.PromptKit.Role.OPTIONAL, tokenIcon(2)).setToolTipText(I18n.t("ui.panel.releaseTip"));   // JB01
        for (String o : d.options) if (o.startsWith("CALL:")) {   // Wars of the Roses (Wakefield): a force called in by a discard
          String[] w = o.split(":"); Card dc = Card.valueOf(w[2]);
          String force = I18n.has("reserve." + w[1]) ? I18n.t("reserve." + w[1]) : w[1];
          button(I18n.t("ui.panel.callByDiscard", force, I18n.card(dc)), () -> act(new Action(Action.Type.SPEND, "CALL", w[1], w[2])), ccue.ui.PromptKit.Role.OPTIONAL, cardIcon(dc)).setToolTipText(I18n.t("ui.panel.callByDiscardTip"));
        }
        Set<String> called = new HashSet<>();
        for (int id : d.pieces) { Piece r = g.piece(id); if (r.hex == null && r.reserve != null && called.add(r.reserve)) button(I18n.t("ui.panel.callReserve", r.reserve), () -> act(new Action(Action.Type.ORDER, String.valueOf(id))), ccue.ui.PromptKit.Role.OPTIONAL); }
        break;
      }
      case MOVE:
        cardAhead(g, d);
        if (board.selected != null && flashText == null) promptText.setText(I18n.t("ui.panel.moveHint", dp, I18n.piece(g, g.piece(board.selected))));
        endButton(I18n.t("ui.panel.finishMovement"), () -> { board.selected = null; act(new Action(Action.Type.MOVES_DONE)); }, !d.pieces.isEmpty(), "ui.panel.finishLeftMove", d.pieces.size(), I18n.t("ui.panel.finishMovementTip"));
        backReset();
        if (d.options.contains("RECALL")) { ActionTile rt = tile("RECALL", 0, I18n.t("ui.bfa.recallOn")); rt.setSelected(board.recallMode); rt.addActionListener(e -> { board.recallMode = rt.isSelected(); board.repaint(); refresh(); }); }
        else if (d.spent.contains("RECALL")) tokenSpent(tile("RECALL", 0, null));
        if (board.selected != null && g.canExit(g.piece(board.selected))) { int id = board.selected; ccue.ui.UnitMenu.forUnit(button(I18n.t("ui.panel.exit"), () -> { board.selected = null; act(new Action(Action.Type.MOVE, String.valueOf(id), "OFF")); }, ccue.ui.PromptKit.Role.OPTIONAL)); }
        for (int id : d.pieces) { Piece r = g.piece(id); if (r.hex == null) button(I18n.t("ui.panel.enter", I18n.piece(g, r)), () -> { board.selected = id; board.repaint(); refresh(); }, ccue.ui.PromptKit.Role.OPTIONAL); }
        break;
      case COMBAT:
        { Piece pend = g.darkenPending();   // Darken the Sky: the unit that has fired once stays picked for its second shot (issue 231)
          if (pend != null && c.canAct(d.side) && darkenPickAt != g.historySize()) { darkenPickAt = g.historySize(); if (board.selected == null) { board.selected = pend.id; board.repaint(); } }
          if (!(pend != null && Objects.equals(board.selected, pend.id)) && board.selected != null && flashText == null) promptText.setText(I18n.t("ui.panel.combatHint", dp, I18n.piece(g, g.piece(board.selected)))); }
        endButton(I18n.t("ui.panel.finishCombat"), () -> { board.selected = null; board.attackBonus = null; act(new Action(Action.Type.COMBAT_DONE)); }, !d.pieces.isEmpty(), "ui.panel.finishLeftCombat", d.pieces.size());
        { Piece pend = g.darkenPending(); if (pend != null && d.canDecline) ccue.ui.UnitMenu.forUnit(button(I18n.t("ui.panel.darkenForgo"), () -> { board.selected = null; act(new Action(Action.Type.DECLINE)); }, ccue.ui.PromptKit.Role.DECLINE)); }   // Darken the Sky: give up the second shot (issue 231)
        // Battle Bonus / Shower Shooting: chosen for the next attack; the dice on each target count them (Mark, 29 Dec 2026)
        { Integer sel = board.selected;   // a chosen bonus that no longer fits (another unit picked, the target gone) is dropped; no token is spent until a battle is declared
          if (board.attackBonus != null && (!g.bonusApplies(d.side, board.attackBonus, sel) || "BB".equals(board.attackBonus) && sel == null)) board.attackBonus = null; }
        // Battle Bonus goes with a Close Combat (rule book: when attacking in a Close Combat or battling back): live only once a
        // unit that can melee is picked; greyed until then, never for fire (Mark, 31 Dec 2026: "BB should only be active when a melee is set up")
        if (board.selected == null || !g.bonusApplies(d.side, "BB", board.selected)) {
          if (g.bonusApplies(d.side, "BB", null)) {
            ActionTile tw = ccue.ui.UnitMenu.forUnit(tile("BATTLE_BONUS", g.sheet(d.side).battleBonus, null));
            String was = tw.getToolTipText(); tw.setEnabled(false);
            tw.setToolTipText("<html>" + I18n.t("ui.bfa.bbWaits") + (was == null || was.isEmpty() ? "" : "<br>" + was.replaceFirst("(?i)^<html>", "").replaceFirst("(?i)</html>$", "")) + "</html>");
          }
        } else { int k = g.sheet(d.side).battleBonus; ActionTile tb = ccue.ui.UnitMenu.forUnit(tile("BATTLE_BONUS", k, I18n.t("ui.bfa.added", k))); tb.setSelected("BB".equals(board.attackBonus)); tb.addActionListener(e -> { board.attackBonus = tb.isSelected() ? "BB" : null; board.repaint(); refresh(); }); }
        if (g.bonusApplies(d.side, "SHOWER", board.selected)) { ActionTile tb = ccue.ui.UnitMenu.forUnit(tile("SHOWER_SHOOTING", 2, I18n.t("ui.bfa.added", 2))); tb.setSelected("SHOWER".equals(board.attackBonus)); tb.addActionListener(e -> { board.attackBonus = tb.isSelected() ? "SHOWER" : null; board.repaint(); refresh(); }); }
        { Integer sel = board.selected;   // the turn's token allowance used: the bonuses that would apply shown greyed
          if (g.waived(d.side, () -> g.bonusApplies(d.side, "BB", sel))) ccue.ui.UnitMenu.forUnit(tokenSpent(tile("BATTLE_BONUS", g.sheet(d.side).battleBonus, null)));
          if (g.waived(d.side, () -> g.bonusApplies(d.side, "SHOWER", sel))) ccue.ui.UnitMenu.forUnit(tokenSpent(tile("SHOWER_SHOOTING", 2, null))); }
        backReset();
        for (String o : d.options) if (o.startsWith("DISMOUNT:")) {   // Wars of the Roses: dismount instead of battling
          int id = Integer.parseInt(o.substring(9));
          if (board.selected != null && board.selected != id) continue;
          ccue.ui.UnitMenu.forUnit(button(I18n.t("ui.panel.dismount", I18n.piece(g, g.piece(id))), () -> { board.selected = null; act(new Action(Action.Type.SPEND, "DISMOUNT", String.valueOf(id))); }, ccue.ui.PromptKit.Role.OPTIONAL)).setToolTipText(I18n.t(g.scenario.option("MOUNT_SWAP", d.side) ? "ui.panel.dismountTipJaffa" : "ui.panel.dismountTip"));
        }
        for (String o : d.options) if (o.startsWith("WAGONCAMP:")) {   // JB01 Arsuf: two baggage trains become a fortified camp
          int id = Integer.parseInt(o.substring(10));
          button(I18n.t("ui.panel.wagonCamp"), () -> { board.selected = null; act(new Action(Action.Type.SPEND, "WAGONCAMP", String.valueOf(id))); }, ccue.ui.PromptKit.Role.OPTIONAL).setToolTipText(I18n.t("ui.panel.wagonCampTip"));
          break;
        }
        for (String o : d.options) if (o.startsWith("MOUNT:")) {   // JB04 Jaffa: mount again instead of moving or firing
          int id = Integer.parseInt(o.substring(6));
          if (board.selected != null && board.selected != id) continue;
          ccue.ui.UnitMenu.forUnit(button(I18n.t("ui.panel.mount", I18n.piece(g, g.piece(id))), () -> { board.selected = null; act(new Action(Action.Type.SPEND, "MOUNT", String.valueOf(id))); }, ccue.ui.PromptKit.Role.OPTIONAL)).setToolTipText(I18n.t("ui.panel.mountTip"));
        }
        break;
      case RESPOND: {
        // solo: the side not on turn plays a First Strike it holds by chance (one roll per decision), if chosen
        boolean solo = c.canAct(Side.TOP) && c.canAct(Side.BOTTOM);
        boolean hideFs = false;
        if (solo && g.solo == null && d.options.contains("FIRST_STRIKE") && ViewOptions.on(ViewOptions.Opt.SOLO_RANDOM_FIRST_STRIKE)) {
          int key = g.historySize();
          if (fsRolledAt != key) { fsRolledAt = key; fsPlay = new java.util.Random().nextInt(2) == 0; }
          if (fsPlay) { flash(I18n.t("ui.panel.soloFirstStrike")); SwingUtilities.invokeLater(() -> act(new Action(Action.Type.RESPOND, "FIRST_STRIKE"))); return; }
          hideFs = true;
        }
        // reactions as Memoir '44 (core standards "Reactions: asked only when there is a real choice"; Mark, 31 Dec 2026):
        // never asked when no card could answer; with "Only ask when I hold a reaction card" a player without a First Strike
        // is not asked and one holding it always is (report #216). No delay: "The tell is a given".
        boolean onlyHidden = true; for (String o : d.options) if (!o.equals("STAND") && !o.startsWith("FIRST_STRIKE")) onlyHidden = false;
        boolean holdsFs = d.options.contains("FIRST_STRIKE") && g.hand(d.side).contains(Card.FIRST_STRIKE);
        boolean skip = g.noReactionCard(d) || onlyHidden && !holdsFs && ViewOptions.on(ViewOptions.Opt.ASK_ONLY_HOLDING);
        if ((solo && d.options.size() == 1) || skip) {
          int key = g.historySize();
          String only = d.options.size() == 1 ? d.options.get(0) : "STAND";   // the one answer (Confirmed rolls: Ready or Seen)
          if (autoStandAt != key) { autoStandAt = key; SwingUtilities.invokeLater(() -> { if (c.game().historySize() == key) act(new Action(Action.Type.RESPOND, only)); }); }
          break;
        }
        for (String o : d.options) if (!(hideFs && o.startsWith("FIRST_STRIKE"))) button(respondLabel(o), () -> act(new Action(Action.Type.RESPOND, o)), o.equals("READY") || o.equals("SEEN") || o.equals("STAND") && d.options.size() == 1 ? ccue.ui.PromptKit.Role.GO : o.equals("STAND") ? ccue.ui.PromptKit.Role.DECLINE : ccue.ui.PromptKit.Role.OPTIONAL, o.startsWith("FIRST_STRIKE") ? cardIcon(Card.FIRST_STRIKE) : null);
        if (!solo && onlyHidden) askOnlyHoldingTick();
        break;
      }
      case IGNORE_FLAGS:
        if (flashText == null) promptText.setText(I18n.t("ui.panel.retreatClick", dp));
        for (int i = d.min; i <= d.max; i++) { final int n = i; button(i == 0 ? I18n.t("ui.panel.retreatInFull") : I18n.t("ui.panel.ignoreFlags", i), () -> act(new Action(Action.Type.IGNORE_FLAGS, String.valueOf(n))), i == d.min ? ccue.ui.PromptKit.Role.GO : ccue.ui.PromptKit.Role.OPTIONAL, i == 0 ? null : i == 1 ? ccue.ui.PromptKit.ignoreFlag() : ccue.ui.PromptKit.counts(ccue.ui.PromptKit.ignoreFlag(), i)).putClientProperty(ccue.ui.FixedButtons.ID, "ignore " + n); }
        if (d.options.contains("BRAVERY")) {
          int all = bravelyMax(g, d);
          JButton bb = button(I18n.t("ui.panel.bravery", all), () -> act(new Action(Action.Type.IGNORE_FLAGS, String.valueOf(all), "BRAVERY")), ccue.ui.PromptKit.Role.OPTIONAL, tokenIcon(1));
          bb.putClientProperty(ccue.ui.FixedButtons.ID, "bravery"); bb.setToolTipText(I18n.t("ui.panel.braveryTip"));
        } else if (d.spent.contains("BRAVERY")) {   // the turn's token allowance used: shown greyed, the reason in its hover (Mark, 30 Dec 2026)
          JButton bb = button(I18n.t("ui.panel.bravery", bravelyMax(g, d)), () -> { }, ccue.ui.PromptKit.Role.OPTIONAL, tokenIcon(1));
          bb.putClientProperty(ccue.ui.FixedButtons.ID, "bravery"); tokenSpent(bb);
        }
        break;
      case LEADER_RETREAT:
        if (d.options.contains("OFF")) button(I18n.t("ui.panel.retreatOff"), () -> act(new Action(Action.Type.LEADER_RETREAT, "OFF")), ccue.ui.PromptKit.Role.COSTLY);
        break;
      case ADVANCE:
        if (d.hexes.size() == 1) button(I18n.t("ui.panel.advance"), () -> act(new Action(Action.Type.ADVANCE, d.hexes.get(0).toString())), ccue.ui.PromptKit.Role.GO);
        button(I18n.t("ui.panel.stay"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
        break;
      case BONUS_ATTACK:
        button(I18n.t("ui.panel.noBonusAttack"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.DECLINE);
        break;
      case SELECT_PIECE:
        if (d.canDecline) button(I18n.t("ui.panel.done"), () -> act(new Action(Action.Type.DECLINE)), ccue.ui.PromptKit.Role.GO);
        break;
      case LEADER_CHECK:   // waits so both players see it; rolled by the other side (or the solo player), also by a click on the leader
        button(I18n.t("ui.panel.rollLeaderCheck"), () -> act(new Action(Action.Type.ROLL)), ccue.ui.PromptKit.Role.GO);
        break;
      default:
    }
    if (d.kind == Kind.GAME_OVER && !c.isObserver()) {   // a tournament game: its result as the tournament's forum asks for it
      String post = Tournaments.forumPost(g);
      JButton[] cp = new JButton[1];
      if (post != null) (cp[0] = button(I18n.t("ui.tourn.copyPost"), () -> {
        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(post), null);
        cp[0].setText(I18n.t("ui.tourn.copiedShort")); cp[0].setToolTipText(I18n.t("ui.tourn.copied")); wrapPrompt();
      }, ccue.ui.PromptKit.Role.OPTIONAL)).setToolTipText(I18n.t("ui.tourn.copyPostTip"));
    }
    donePrompt();
  }
  /** Bravery: one more flag ignored, or all of them (Expansion #1 sheets). */
  static int bravelyMax(Game g, Decision d) {
    Piece u = g.piece(d.subject);
    int flags = d.msg != null && d.msg.args.length > 1 && d.msg.args[1] instanceof Integer ? (Integer) d.msg.args[1] : d.max + 1;
    return g.sheet(u.side).bravelyAll ? flags : Math.min(flags, d.max + 1);
  }
  void placeCamp() {
    Game g = c.game();
    List<Piece> ls = g.campHosts();
    if (ls.isEmpty()) return;
    Object[] names = new Object[ls.size()]; for (int i = 0; i < ls.size(); i++) names[i] = I18n.piece(g, ls.get(i)) + " (" + I18n.place(g, ls.get(i).hex) + ")";
    Object o = ls.size() == 1 ? names[0] : JOptionPane.showInputDialog(this, I18n.t("ui.panel.placeCampWho"), I18n.t("ui.panel.placeCamp"), JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
    if (o == null) return;
    for (int i = 0; i < names.length; i++) if (names[i].equals(o)) { act(new Action(Action.Type.SPEND, "CAMP", String.valueOf(ls.get(i).id))); return; }
  }
  /** BYZ04: a token orders a leader (and his unit) besides the card. */
  void orderLeader() {
    Game g = c.game();
    List<Piece> ls = ccmue.engine.Byzantine.leaderOrders(g);
    if (ls.isEmpty()) return;
    if (ls.size() == 1) { act(new Action(Action.Type.SPEND, "ORDER_LEADER", String.valueOf(ls.get(0).id))); return; }
    Object[] names = new Object[ls.size()]; for (int i = 0; i < ls.size(); i++) names[i] = I18n.piece(g, ls.get(i));
    Object o = JOptionPane.showInputDialog(this, I18n.t("ui.panel.orderLeaderWho"), I18n.t("ui.panel.orderLeader"), JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
    if (o == null) return;
    act(new Action(Action.Type.SPEND, "ORDER_LEADER", String.valueOf(ls.get(java.util.Arrays.asList(names).indexOf(o)).id)));
  }
  void rallyOnLeader() {
    Game g = c.game();
    List<Piece> ls = g.rallyLeaders();
    if (ls.isEmpty()) return;
    if (ls.size() == 1) { act(new Action(Action.Type.SPEND, "RALLY_ON_LEADER", String.valueOf(ls.get(0).id))); return; }
    Object[] names = new Object[ls.size()]; for (int i = 0; i < ls.size(); i++) names[i] = I18n.piece(g, ls.get(i));
    Object o = JOptionPane.showInputDialog(this, I18n.t("ui.panel.rallyOnLeaderWho"), I18n.t("ui.panel.rallyOnLeader"), JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
    if (o == null) return;
    act(new Action(Action.Type.SPEND, "RALLY_ON_LEADER", String.valueOf(ls.get(java.util.Arrays.asList(names).indexOf(o)).id)));
  }
  /** A Battlefield Action: its name large, the details in the hover (ui.bfa.tip.X, else the prompt), the token; added: the
   *  words shown while it is chosen for the next attack (null: a one-press button). */
  /** An Inspired action that the turn's token allowance stops: greyed, its hover says why above what it does. */
  <B extends AbstractButton> B tokenSpent(B b) {
    String why = I18n.t("ui.panel.tokenSpent"), was = b.getToolTipText();
    b.setEnabled(false);
    b.setToolTipText("<html>" + why + (was == null || was.isEmpty() ? "" : "<br>" + was.replaceFirst("(?i)^<html>", "").replaceFirst("(?i)</html>$", "")) + "</html>");
    return b;
  }
  ActionTile tile(String action, int n, String added) {
    String name = I18n.has("bfa." + action) ? I18n.t("bfa." + action) : action;
    String tip = I18n.has("ui.bfa.tip." + action) ? I18n.t("ui.bfa.tip." + action, n) : null;
    ActionTile b = new ActionTile(name, tip, leftBar.tokenImage(), added);
    promptButtons.add(b);
    return b;
  }
  /** Hovering b shows the whole card picture beside it (as the hand's card zoom). */
  void showCardOnHover(JComponent b, String key, BufferedImage card) {
    b.addMouseListener(new MouseAdapter() {
      @Override public void mouseEntered(MouseEvent e) {
        if (!ccue.ui.CardZoom.enlarge(b.getHeight())) return;   // a card on a prompt button: shown small (core v0.205.0)
        Point p = new Point(0, 0); SwingUtilities.convertPointToScreen(p, b);
        int w = 300, h = (int) Math.round(card.getHeight() * (w / (double) card.getWidth()));
        Magnifier.show(b, key, Magnifier.card(card, w), new Point(p.x, Math.max(0, p.y - h - 8)));
      }
      @Override public void mouseExited(MouseEvent e) { if (Magnifier.dodge()) return; Magnifier.hide(); }
      @Override public void mousePressed(MouseEvent e) { Magnifier.hide(); }
    });
  }
  JToggleButton toggle(String s, boolean on) { JToggleButton b = new ccue.ui.ReadableButton.Toggle(s, on); promptButtons.add(b); return b; }
  static String respondLabel(String o) {
    return I18n.has("ui.panel.respond." + o) ? I18n.t("ui.panel.respond." + o) : o;
  }
  /** A prompt button with its role (core PromptKit: Go, Optional, Decline, Costly) and an optional picture. */
  JButton button(String s, Runnable r, ccue.ui.PromptKit.Role role) { return button(s, r, role, null); }
  /** Reset then ◀ Back in the strip while ordering, moving, battling or choosing a card (core BackReset, standards "Back
   *  and Reset"; Mark, 30 Dec 2026: "the unorder buttons are not helpful. Look for the Back / Reset button approach used
   *  by CCN. Make it core", then "back-reset. approved."). The Un-order buttons are gone: a second click on an ordered
   *  unit still takes its order back. */
  void backReset() {
    JButton[] rb = ccue.ui.BackReset.add(backHost, I18n::t, (s, r) -> button(s, r, ccue.ui.PromptKit.Role.DECLINE), this::refresh);
    // the strip is laid out from the right, the first button added nearest the edge: Back goes in before Reset so they
    // read "Reset  ◀ Back  <the way on>", as Napoleonics and the approved picture
    promptButtons.remove(rb[0]); promptButtons.add(rb[0]);
  }
  final ccue.ui.BackReset.Host backHost = new ccue.ui.BackReset.Host() {
    public int size() { Game g = c.game(); return g == null ? 0 : g.historySize(); }
    public Object stepKey(int i) { return GamePanel.stepKey(c.game(), i); }
    public Object nowKey() { Game g = c.game(); return g.turn() + ":" + g.phase(); }
    public boolean revealed(int i) { return c.game().stepRevealed(i); }
    public boolean canUndo() { Game g = c.game(); return g != null && g.historySize() > 1 && !g.lastStepRevealed() && !g.touchMove() && !c.replayingLog() && !c.isObserver(); }
    public void undo() { c.requestUndo(); }
    public String undoWhyNot() { Game g = c.game(); return g != null && g.touchMove() ? I18n.t("ui.panel.noUndoTouch") : null; }
  };
  JButton button(String s, Runnable r, ccue.ui.PromptKit.Role role, Icon icon) {
    JButton b = ccue.ui.PromptKit.button(s, role, icon, r);
    promptButtons.add(b);
    return b;
  }
  Icon cardIcon(Card cd) { BufferedImage im = CardFaces.image(cd); return im == null ? null : ccue.ui.PromptKit.picture(im); }
  Icon tokenIcon(int n) { BufferedImage t = leftBar.tokenImage(); return t == null ? null : n <= 1 ? ccue.ui.PromptKit.picture(t) : ccue.ui.PromptKit.counts(ccue.ui.PromptKit.picture(t), n); }
  /** The end of a phase: Costly while units can still act (their chance is given up), Go with a tick when none can. */
  /** A card as core HandOrder sorts it: a card for one section (by its orders; "equal to Command" after the counted
   *  ones), then cards for more than one section or none named (Scout, Troop, Leadership Any Section), then the tactics. */
  static ccue.engine.HandOrder.Card handOrderCard(Card cd) {
    String name = I18n.has("card." + cd.name()) ? I18n.t("card." + cd.name()) : cd.title;
    if (cd.group == Card.Group.TACTIC || cd.isHidden()) return ccue.engine.HandOrder.Card.tactic(name);
    if (cd.group == Card.Group.LEADERSHIP && cd != Card.LEADERSHIP_ANY) {
      ccue.engine.HandOrder.Section sec = cd == Card.LEADERSHIP_LEFT ? ccue.engine.HandOrder.Section.LEFT : cd == Card.LEADERSHIP_CENTER ? ccue.engine.HandOrder.Section.CENTER : ccue.engine.HandOrder.Section.RIGHT;
      return ccue.engine.HandOrder.Card.section(sec, 90, name);
    }
    if (cd.group == Card.Group.SECTION && !cd.anySection()) {
      ccue.engine.HandOrder.Section one = null; int orders = 0, named = 0;
      for (Board.Flank f : Board.Flank.values()) { int o = cd.orders(f); if (o != 0) { named++; orders = o < 0 ? 50 : o; one = f == Board.Flank.LEFT ? ccue.engine.HandOrder.Section.LEFT : f == Board.Flank.CENTER ? ccue.engine.HandOrder.Section.CENTER : ccue.engine.HandOrder.Section.RIGHT; } }
      if (named == 1) return ccue.engine.HandOrder.Card.section(one, orders, name);
    }
    return ccue.engine.HandOrder.Card.multi(name);
  }
  JButton endButton(String s, Runnable r, boolean unitsLeft) { return endButton(s, r, unitsLeft, null, 0); }
  /**
   * The phase's finish button says what is left (core standards "End turn says what is left", core EndTurnCue through
   * PromptKit): red with the stop octagon and the count of units given up while any can still act ("Finish combat (2 can
   * still battle)"), green with a tick when none can.
   */
  JButton endButton(String s, Runnable r, boolean unitsLeft, String leftKey, int left) { return endButton(s, r, unitsLeft, leftKey, left, null); }
  /** As above; the label stays plain and the count goes in its hover (Mark, 30 Dec 2026, for every game: "retain the "!"
   *  for red (some units can still combat) but just put the details "x units can..." as a mouseover on the button"),
   *  above the hover tip, if any. */
  JButton endButton(String s, Runnable r, boolean unitsLeft, String leftKey, int left, String tip) {
    JButton b = button(s, r, unitsLeft ? ccue.ui.PromptKit.Role.COSTLY : ccue.ui.PromptKit.Role.GO);
    if (!unitsLeft) ccue.ui.PromptKit.setRole(b, ccue.ui.PromptKit.Role.GO, true);
    String count = unitsLeft && leftKey != null && left > 0 ? I18n.t(leftKey, s, left) : null;
    String hover = count == null ? tip : tip == null ? count : count + "<br>" + tip;
    if (hover != null) b.setToolTipText("<html>" + hover + "</html>");
    return b;
  }
  void act(Action a) {
    BoardCanvas.ownStepAt = System.currentTimeMillis();   // this screen's own step: last dice may go at once
    try { c.act(a); } catch (IllegalArgumentException ex) { flash(I18n.err(c.game(), ex)); }
    refresh();
  }

  // ------------------------------------------------------------------ overrides

  /** An umpire override with the player's reason (logged; a connected opponent is asked to agree). */
  void overrideWithReason(String op, String... args) {
    String reason = JOptionPane.showInputDialog(this, I18n.t("ui.panel.overrideReason"), I18n.t("ui.panel.overrideTitle"), JOptionPane.QUESTION_MESSAGE);
    if (reason == null || reason.trim().isEmpty()) return;
    List<String> a = new ArrayList<>(); a.add(op); a.addAll(Arrays.asList(args)); a.add(reason.trim());
    try { c.requestOverride(new Action(Action.Type.OVERRIDE, a.toArray(new String[0]))); } catch (IllegalArgumentException ex) { flash(I18n.err(c.game(), ex)); }
    refresh();
  }
  /**
   * More › Hand corrections (core PlayFlow.correction, v0.143.0; standard "Hand corrections", as CCN #167): a card drawn
   * into either hand, or one discarded from it at random, logged. In a competitive game (touch move, or a tournament
   * game) online against a person, the opponent is asked first; solo, hot-seat and friendly games make it at once.
   */
  void handCorrection() {
    Game g = c.game(); if (g == null || g.historySize() == 0) return;
    Object[] opts = { I18n.t("ui.correct.draw", I18n.side(g, Side.TOP)), I18n.t("ui.correct.discard", I18n.side(g, Side.TOP)), I18n.t("ui.correct.draw", I18n.side(g, Side.BOTTOM)), I18n.t("ui.correct.discard", I18n.side(g, Side.BOTTOM)) };
    Object o = JOptionPane.showInputDialog(this, I18n.t("ui.correct.ask"), I18n.t("ui.correct.menu"), JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
    if (o == null) return;
    int i = Arrays.asList(opts).indexOf(o);
    Side s = i < 2 ? Side.TOP : Side.BOTTOM;
    Action a = new Action(Action.Type.OVERRIDE, i % 2 == 0 ? "DRAW" : "DISCARD", s.name());
    boolean competitive = g.competitive() || g.touchMove(); for (String op : g.options()) if (op.startsWith("TOURNAMENT:")) competitive = true;
    // a competitive game with the opponent at another computer (not solo, not hot-seat): only by their agreement, so only
    // while they are connected (as CCN UE, ANSWERS_1110: "allow by agreement")
    boolean elsewhere = !(c.canAct(Side.TOP) && c.canAct(Side.BOTTOM));
    if (competitive && elsewhere && !c.opponentPresent()) { flash(I18n.t("ui.module.competitiveHandFix")); return; }
    try {
      if (ccue.engine.PlayFlow.correction(competitive, elsewhere && c.opponentPresent()) == ccue.engine.PlayFlow.Correction.OPPONENT_APPROVES) c.requestOverride(a);
      else act(a);
    } catch (IllegalArgumentException ex) { flash(I18n.err(g, ex)); }
    refresh();
  }
  void bannerOverride() {
    Game g = c.game(); if (g == null || g.historySize() == 0) return;
    Object[] opts = { I18n.t("ui.panel.bannerPlus", I18n.side(g, Side.TOP)), I18n.t("ui.panel.bannerMinus", I18n.side(g, Side.TOP)), I18n.t("ui.panel.bannerPlus", I18n.side(g, Side.BOTTOM)), I18n.t("ui.panel.bannerMinus", I18n.side(g, Side.BOTTOM)) };
    Object o = JOptionPane.showInputDialog(this, I18n.t("ui.panel.adjustBanners"), I18n.t("ui.panel.overrideTitle"), JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
    if (o == null) return;
    int i = Arrays.asList(opts).indexOf(o);
    Side s = i < 2 ? Side.TOP : Side.BOTTOM;
    overrideWithReason("BANNERS", s.name(), String.valueOf(Math.max(0, g.banners(s) + (i % 2 == 0 ? 1 : -1))));
  }
  void concede() {
    Game g = c.game(); if (g == null || g.historySize() == 0 || g.phase() == Game.Phase.OVER) return;
    Side s = c.viewSide();
    if (!c.canAct(s)) return;
    int ok = JOptionPane.showConfirmDialog(this, I18n.t("ui.panel.concedeConfirm", I18n.side(g, s)), I18n.t("ui.panel.concede"), JOptionPane.YES_NO_OPTION);
    if (ok == JOptionPane.YES_OPTION) act(new Action(Action.Type.CONCEDE, s.name()));
  }

  // ------------------------------------------------------------------ status strip

  /** One side's part of the strip: its Victory Banner block, army and commander, player, phase and Victory Banners. */
  static final java.util.Map<Integer, BufferedImage> TRACKS = new java.util.HashMap<>();
  final class StatusBar extends JComponent {
    static final int H = 50;
    Game g; Side s; boolean compact;
    /** Where this bar's clock is drawn (a click pauses or resumes both clocks), or null. */
    Rectangle clockArea;
    /** Where the Victory Banner count and slots were drawn: a click opens the track. */
    Rectangle vbArea;
    /** Where the Command card count was drawn: a click opens the hand's window (core HandWin.open, v0.230.0). */
    Rectangle cmdArea;
    /** Laid out right to left (emblem at the right edge); the banners still fill left to right. */
    boolean mirror;
    StatusBar() {
      setPreferredSize(new Dimension(400, H));
      addMouseListener(new MouseAdapter() {
        @Override public void mousePressed(MouseEvent e) {   // show (or stop showing) this side's hand
          if (g == null) return;
          if (clockArea != null && clockArea.contains(e.getPoint())) { c.toggleClocks(); leftBar.repaint(); rightBar.repaint(); return; }   // Pause / Resume
          if (vbArea != null && vbArea.contains(e.getPoint())) { BannerTrackCcm.toggle(StatusBar.this, GamePanel.this, s); return; }   // the Victory Banner track (core BannerTrack)
          if (cmdArea != null && cmdArea.contains(e.getPoint()) && handWin.away()) { pinnedHand = s; pinnedTurn = g.turn(); hand.repaint(); handWin.open(); return; }   // the hand's window again, closed or minimised
          if (pinnedHand == s) pinnedHand = null; else { pinnedHand = s; pinnedTurn = g.turn(); }
          hand.repaint();
        }
      });
    }
    void set(Game g, Side s) { this.g = g; this.s = s; repaint(); }
    /** The objective icons drawn and their one-line hovers. */
    final Map<Rectangle, String> objTips = new LinkedHashMap<>();
    @Override public String getToolTipText(MouseEvent e) { for (Map.Entry<Rectangle, String> t : objTips.entrySet()) if (t.getKey().contains(e.getPoint())) return t.getValue(); return super.getToolTipText(e); }
    @Override protected void paintComponent(Graphics g0) {
      if (g == null || c.game() == null) return;
      Graphics2D gr = (Graphics2D) g0.create();
      gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      gr.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      Color sc = board.sideColor(s);
      boolean active = g.active() == s && g.phase() != Game.Phase.OVER && g.historySize() > 0;
      gr.setPaint(new GradientPaint(0, 0, compact ? sc.darker().darker() : sc.darker(), 0, getHeight(), compact ? sc.darker() : sc));
      gr.fillRect(0, 0, getWidth(), getHeight());
      if (!compact && active) { gr.setColor(GOLD); gr.setStroke(new BasicStroke(3f)); gr.drawRect(1, 1, getWidth() - 3, getHeight() - 3); }
      gr.setColor(new Color(0, 0, 0, 90)); gr.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
      BufferedImage emb = BoardCanvas.bannerImage(g, s);
      int pw = compact ? 30 : 38;
      // the computer opponent: a small robot knight's head and "Varrobot" in the player's place, under the leader's name
      // (Mark, 29 Dec 2026: "actual varrobot name (preceded by a small medieval robot icon) should go in the player name
      // space below the historical leader name"), no longer a badge at the bar's edge
      BufferedImage av = c.avatar(s);
      int avD = compact ? 13 : 16, avW = av != null ? avD + 4 : 0;
      int x = mirror ? getWidth() - 8 - pw : 8;
      if (emb != null) gr.drawImage(emb, x, (H - pw) / 2, pw, pw, null);
      // the 2.2.0 module's turn soldier beside the emblem of the side to play
      BufferedImage soldier = Art.get("turn_soldier.png");
      int sw0 = soldier == null ? 0 : (int) Math.round(soldier.getWidth() * (H - 6.0) / soldier.getHeight());
      if (soldier != null && active) gr.drawImage(soldier, mirror ? x - 4 - sw0 : x + pw + 4, 3, sw0, H - 6, null);
      int textEdge = mirror ? x - 9 - (sw0 + 4) : x + pw + 9 + (sw0 + 4);
      Font nameF = new Font("Serif", Font.BOLD, compact ? 14 : 18), subF = new Font("SansSerif", Font.PLAIN, compact ? 10 : 12);
      String cmd = g.scenario.commander.get(s);
      String name = I18n.side(g, s) + (cmd != null && !cmd.trim().isEmpty() && !cmd.equalsIgnoreCase("unknown") ? " — " + cmd : "");
      String pl = av != null ? ccmue.vassal.CCMUEModule.BOT_NAME : c.playerName(s);
      String clock = c.clockText(s);   // the side's thinking time (online games): after the player, before the state
      String clockShown = clock == null ? null : c.clocksPaused() ? I18n.t("ui.clock.paused", clock) : clock;
      String pre = (pl != null ? pl + " · " : "");
      String sub = pre + (clockShown != null ? clockShown + " · " : "") + (active ? I18n.t("ui.panel.toPlay", phaseText(g)) : g.historySize() == 0 ? (g.scenario.first == s ? I18n.t("ui.panel.movesFirst") : "") : I18n.t("ui.panel.waiting"));
      String tokensText = I18n.t("ui.panel.tokens", g.tokens(s));
      int need = g.bannersNeeded(), have = g.bannersShown(s);   // before the battle: the objectives held on the set-up
      int iw = compact ? 18 : 24, ih = iw, step0 = iw + (compact ? 2 : 4);
      int markers = Math.min(need, 12) * step0 + 20;
      int tokW = compact ? 64 : 76;   // the counts (cards in hand, tokens) and their numbers
      int nameMax = Math.max(60, (mirror ? textEdge : getWidth() - textEdge) - markers), subMax = Math.max(40, nameMax - tokW);
      Font nf = fit(gr, nameF, name, nameMax, compact ? 11 : 13);
      gr.setFont(nf); String shown = clip(gr, name, nameMax);
      gr.setFont(subF); String subShown = clip(gr, sub, subMax - avW);
      int nw = gr.getFontMetrics(nf).stringWidth(shown), sw = gr.getFontMetrics(subF).stringWidth(subShown) + avW, textW = Math.max(nw, sw);
      gr.setFont(nf); gr.setColor(Color.WHITE); gr.drawString(shown, mirror ? textEdge - nw : textEdge, compact ? 22 : 24);
      if (av != null) {
        Object q = gr.getRenderingHint(RenderingHints.KEY_INTERPOLATION); gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        gr.drawImage(av, mirror ? textEdge - sw : textEdge, (compact ? 38 : 42) - avD + 3, avD, avD, null);
        gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, q == null ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : q);
      }
      gr.setFont(subF); gr.setColor(new Color(255, 255, 255, 215)); gr.drawString(subShown, (mirror ? textEdge - sw : textEdge) + avW, compact ? 38 : 42);
      clockArea = null;
      if (clockShown != null && subShown.startsWith(pre + clockShown)) {
        FontMetrics sfm = gr.getFontMetrics(subF);
        int cx = (mirror ? textEdge - sw : textEdge) + avW + sfm.stringWidth(pre), cw = sfm.stringWidth(clockShown), base = compact ? 38 : 42;
        clockArea = new Rectangle(cx - 3, base - sfm.getAscent() - 2, cw + 6, sfm.getHeight() + 4);
        if (c.clocksPaused()) { gr.setColor(new Color(255, 255, 255, 120)); gr.drawRoundRect(clockArea.x, clockArea.y, clockArea.width, clockArea.height, 6, 6); }
      }
      // the side's counts as icons with numbers (core CountIcons, standard "Side bar counts as icons"; Mark, 29 Dec 2026:
      // "Inspired tokens should be a visible icon and number - similar to CCN counters like Iron Will"): the Command cards
      // in hand as the deck's back, the Inspired Action tokens as the 2.2 module's token
      List<ccue.ui.CountIcons.Count> counts = new ArrayList<>();
      counts.add(new ccue.ui.CountIcons.Count("CMD", g.commandSize(s), I18n.t("ui.panel.po3Command", g.commandSize(s)), true, Art.get("card_00_back.gif"), null, null, null));
      counts.add(new ccue.ui.CountIcons.Count("IA", g.tokens(s), tokensText, false, tokenImage(), null, null, null));
      int cw = countsWidth(counts, compact), base = compact ? 38 : 42;
      int cx0 = mirror ? textEdge - sw - 10 - cw : textEdge + sw + 10;
      paintCounts(gr, counts, cx0, base, compact);
      { int cih = ccue.ui.CountIcons.iconH(compact); cmdArea = new Rectangle(cx0 - 2, base - cih, ccue.ui.CountIcons.iconW(counts.get(0), compact) + 6 + numeralW(counts.get(0).n, cih), cih + 4); }
      textW = Math.max(textW, sw + 10 + cw);
      // Victory Banners: a slot for each banner needed, filled with the army's banner block as they are won
      int gap = compact ? 12 : 20;
      int avail = mirror ? textEdge - textW - gap - 8 : getWidth() - (textEdge + textW + gap) - 8;
      int slots = need, step = need == 0 ? step0 : Math.min(step0, avail / Math.max(1, need));
      if (step < iw / 2 + 2) { slots = have; step = have == 0 ? step0 : Math.min(step0, avail / Math.max(1, have)); }
      int bx = mirror ? 8 : textEdge + textW + gap;
      if (mirror) bx = Math.max(8, textEdge - textW - gap - Math.max(slots * step - (step - iw), 0));
      int by = 21;
      Font lab = new Font("SansSerif", Font.BOLD, compact ? 9 : 10);
      gr.setFont(lab); gr.setColor(Color.WHITE);
      String bl = clip(gr, compact ? have + " / " + need : I18n.t("ui.panel.victoryBanners", have, need), Math.max(40, avail));
      gr.drawString(bl, bx, compact ? 15 : 16);   // clear of the bar's top edge
      vbArea = new Rectangle(bx - 4, 0, Math.max(gr.getFontMetrics().stringWidth(bl), slots * step - (step - iw)) + 8, by + ih + 4);
      BufferedImage track = slots == need && need >= 5 && need <= 9 ? trackImage(need) : null;   // the 2.2.0 module's victory track
      if (track != null) gr.drawImage(track, bx - 1, by - 1, slots * step - (step - iw) + 2, ih + 2, null);
      for (int i = 0; i < slots; i++) {
        int px = bx + i * step;
        if (track != null) { if (i < have && emb != null) gr.drawImage(emb, px, by, iw, ih, null); continue; }
        if (i < have && emb != null) gr.drawImage(emb, px, by, iw, ih, null);
        else { gr.setColor(new Color(255, 255, 255, 80)); gr.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[] { 3, 3 }, 0)); gr.drawRect(px, by, Math.min(iw - 1, step - 3), ih - 1); }
      }
      // objective icons beside the banners (core ObjectiveIcons, v0.139.0; standard "Objective icons on the side bars", from
      // CCN): one for each hold objective this side can score, its terrain on a hex in the army's colour while it holds it
      // (grey when not), the hourglass (a held banner goes when the objective is lost), "ALL n" for a group held as a whole;
      // faded before the battle; the scoring ones kept first when they don't all fit
      objTips.clear();
      {
        int left = mirror ? bx - 10 : bx + Math.max(0, slots * step - (step - iw)) + 10;
        int room = mirror ? Math.max(0, left - 8) : getWidth() - left - 8;
        List<Integer> mine = new ArrayList<>();
        for (int i = 0; i < g.scenario.holds.size(); i++) { Scenario.Hold hd = g.scenario.holds.get(i); if (hd.side == null || hd.side == s) mine.add(i); }
        Map<Integer, Side> held = g.heldView();
        int os = iw + 6;
        List<Integer> shownO = ccue.ui.ObjectiveIcons.fit(mine, k -> os, k -> held.get(k) == s, room);
        int ox = mirror ? left - shownO.size() * os + 6 : left;
        for (int k : shownO) {
          Scenario.Hold hd = g.scenario.holds.get(k); boolean mineNow = held.get(k) == s;
          Board.Hex h0 = hd.hexes.isEmpty() ? null : hd.hexes.get(0);
          BufferedImage tile = null;
          Piece rk = h0 == null ? null : g.royalAt(h0);   // King Henry's hex: the Royalty marker in the hex (Mark, 31 Dec 2026)
          if (rk != null) tile = Art.get("King.png");
          else if (h0 != null) { String[] ot = g.scenario.tiles.get(h0); String tn = ot != null ? ot[0] + ".png" : BoardCanvas.tileFor(g.board.terrain(h0)); tile = tn == null ? null : Art.get(tn); }
          Color back = mineNow ? sc : new Color(110, 110, 110);
          ccue.ui.ObjectiveIcons.paint(gr, ox, by, iw, tile, back, true, ccue.ui.ObjectiveIcons.tag(false, false, true, hd.hexes.size()), g.turn() == 0 ? 0.45f : 1f);
          String place = BattleNotes.esc(BannerTrackCcm.holdName(g, hd));
          objTips.put(new Rectangle(ox, by - 2, iw, ih + 2), "<html>" + (rk != null ? BattleNotes.esc(I18n.t("ui.hold.royal", I18n.side(g, s), I18n.piece(g, rk))) + "<br>" : "") + ccue.ui.ObjectiveIcons.tip(place, false, true, mineNow ? hd.banners : 0, I18n::t, n -> I18n.t("ui.panel.objNow", n)) + "</html>");
          ox += os;
        }
      }
      StringBuilder tip = new StringBuilder("<html><b>").append(BattleNotes.esc(name)).append("</b><br>").append(BattleNotes.esc(sub)).append("<br>").append(BattleNotes.esc(I18n.t("ui.panel.po3Command", g.commandSize(s)))).append(" · ").append(BattleNotes.esc(tokensText)).append("<br>").append(I18n.t("ui.panel.victoryBanners", have, need));
      if (clock != null) tip.append("<br>").append(BattleNotes.esc(c.clocksPaused() ? I18n.t("ui.clock.tipPaused", clock, c.clocksPausedBy() == null ? "" : c.clocksPausedBy()) : I18n.t("ui.clock.tip", clock)));
      for (Msg m : g.bannerLog(s)) tip.append("<br>• ").append(BattleNotes.esc(I18n.r(g, m)));
      setToolTipText(tip.append("<br><i>").append(I18n.t("ui.panel.clickArmy")).append("<br>").append(I18n.t("ui.track.click")).append("</i></html>").toString());
      gr.dispose();
    }
    /** The counts with the 2.2 module's white numerals, each numeral as tall as its icon and on the same line (Mark,
     *  29 Dec 2026, on 0.0.70's bar: "lovely. Only criticism - the font for number of tokens is a little too large for
     *  the available height"); core CountIcons' icon sizes and spacing. A number the art lacks is written. */
    int countsWidth(List<ccue.ui.CountIcons.Count> l, boolean compact) {
      int ih = ccue.ui.CountIcons.iconH(compact), w = 0;
      for (ccue.ui.CountIcons.Count k : l) { if (w > 0) w += compact ? 6 : 8; w += ccue.ui.CountIcons.iconW(k, compact) + 3 + numeralW(k.n, ih); }
      return w;
    }
    int numeralW(int n, int h) {
      int w = 0;
      for (char ch : String.valueOf(Math.max(0, n)).toCharArray()) { BufferedImage d = Art.get("number-white-" + ch + ".png"); w += d == null ? (int) (h * 0.6) : (int) Math.round(d.getWidth() * (double) h / d.getHeight()); }
      return w;
    }
    void paintCounts(Graphics2D gr, List<ccue.ui.CountIcons.Count> l, int x, int baseY, boolean compact) {
      int ih = ccue.ui.CountIcons.iconH(compact), top = baseY - ih + 2, x0 = x;
      for (ccue.ui.CountIcons.Count k : l) {
        if (x > x0) x += compact ? 6 : 8;
        int iw = ccue.ui.CountIcons.iconW(k, compact);
        if (k.card) { if (k.art != null) gr.drawImage(k.art, x, top, iw, ih, null); gr.setColor(new Color(0, 0, 0, 90)); gr.drawRect(x, top, iw - 1, ih - 1); }
        else if (k.art != null) gr.drawImage(ccue.ui.CountIcons.icon(k.kind, k.art, ih), x, top, iw, ih, null);
        x += iw + 3;
        for (char ch : String.valueOf(Math.max(0, k.n)).toCharArray()) {
          BufferedImage d = Art.get("number-white-" + ch + ".png");
          if (d == null) { gr.setFont(ccue.ui.CountIcons.countFont(compact)); gr.setColor(Color.WHITE); gr.drawString(String.valueOf(ch), x, baseY); x += (int) (ih * 0.6); continue; }
          int dw = (int) Math.round(d.getWidth() * (double) ih / d.getHeight());
          gr.drawImage(d, x, top, dw, ih, null); x += dw;
        }
      }
    }
    /** The Inspired Action token of the 2.2.0 module: its disc (the image also carries the piece's + and - buttons). */
    BufferedImage tokenImage() {
      BufferedImage t = Art.get("token-inspired-action-pmt.png");
      return t == null || t.getWidth() < 50 ? t : t.getSubimage(t.getWidth() - t.getHeight(), 0, t.getHeight(), t.getHeight());
    }
    /** The 2.2.0 module's victory track for n banners, cut to its boxes (the image is wider than its track). */
    BufferedImage trackImage(int n) { return TRACKS.computeIfAbsent(n, this::cutTrack); }
    BufferedImage cutTrack(int n) {
      BufferedImage t = Art.get("victrack-" + n + ".png");
      if (t == null) return null;
      int x0 = t.getWidth(), x1 = -1, y0 = t.getHeight(), y1 = -1;
      for (int y = 0; y < t.getHeight(); y++) for (int x = 0; x < t.getWidth(); x++) if ((t.getRGB(x, y) >>> 24) > 16) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
      return x1 < x0 ? t : t.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }
    Font fit(Graphics2D gr, Font f, String t, int w, float min) {
      while (gr.getFontMetrics(f).stringWidth(t) > w && f.getSize2D() > min) f = f.deriveFont(f.getSize2D() - 0.5f);
      return f;
    }
    String clip(Graphics2D gr, String t, int w) {
      FontMetrics fm = gr.getFontMetrics();
      if (fm.stringWidth(t) <= w) return t;
      while (t.length() > 1 && fm.stringWidth(t + "…") > w) t = t.substring(0, t.length() - 1);
      return t.trim() + "…";
    }
  }
  public static String phaseText(Game g) {
    switch (g.phase()) { case CARD: case ORDER: case FIRE: case MOVE: case COMBAT: case MOVE2: case END: return I18n.t("ui.panel.phase." + g.phase().name()); default: return ""; }
  }

  // ------------------------------------------------------------------ hand

  final class HandBar extends JComponent {
    final List<Rectangle> rects = new ArrayList<>(); final List<Card> cards = new ArrayList<>();
    /** Each card drawn: its CDG slot (-1: none) and whether it is face up. */
    final List<Integer> slotOf = new ArrayList<>(); final List<Boolean> upOf = new ArrayList<>();
    /** The "?" on each face-up special card (Tactic, Leadership, Scout): hovering it says how the card is played here. */
    final Map<Rectangle, Card> howRects = new LinkedHashMap<>();
    static final int CW = 62, CH = 91, W = 84, RAISE = 10, HOW = 13;   // the activated card stands out of the hand (card activation)
    HandBar() {
      setPreferredSize(new Dimension(W, 600));
      setToolTipText("");   // tooltips come from getToolTipText(MouseEvent): the "?" on special cards
      MouseAdapter zoom = new MouseAdapter() {
        @Override public void mouseMoved(MouseEvent e) {
          if (!ccue.ui.CardZoom.enlarge((int) Math.round(W * k))) { Magnifier.hide(); return; }   // Enlarge cards on hover (core v0.205.0)
          int i = hit(e.getPoint());
          if (i < 0) { Magnifier.hide(); return; }
          Card cd = cards.get(i);
          if (!(i < upOf.size() ? upOf.get(i) : faceUp(handSide(), cd))) { Magnifier.hide(); return; }
          BufferedImage im = CardFaces.image(cd); if (im == null) return;
          Rectangle r = rects.get(i); Point p = new Point((int) (r.x * k + off), (int) (r.y * k)); SwingUtilities.convertPointToScreen(p, HandBar.this);
          Magnifier.show(HandBar.this, "hand" + i + cd, Magnifier.card(im, 280), new Point(p.x + (int) (W * k), Math.max(0, p.y - 120)));
        }
        @Override public void mouseExited(MouseEvent e) { if (Magnifier.dodge()) return; Magnifier.hide(); }
      };
      addMouseMotionListener(zoom); addMouseListener(zoom);
      addMouseListener(new MouseAdapter() {
        @Override public void mousePressed(MouseEvent e) {
          if (e.isConsumed()) return;   // a Shift-drag of the hand's window (core HandDock.Docker)
          Magnifier.hide();
          if (SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger()) {   // the hand in its own window, or back
            JPopupMenu pm = new JPopupMenu(); JMenuItem hw = new JMenuItem(I18n.t(handDetached() ? "ui.hand.dock" : "ui.hand.detach"));
            hw.addActionListener(ev -> toggleHandWindow()); pm.add(hw); pm.show(HandBar.this, e.getX(), e.getY()); return;
          }
          if (handWin.click(new Point((int) ((e.getX() - off) / k), (int) (e.getY() / k)), winR)) return;   // the detach button: the window opens, or comes back (core HandWin)
          Game g = c.game(); if (g == null) return; Decision d = g.decision();
          int i = hit(e.getPoint()); if (i < 0) return;
          if (d == null || !c.canAct(d.side)) return;
          Card cd = cards.get(i);
          if (d.kind == Kind.SOLO_FLIP && d.side == handSide() && i < slotOf.size() && slotOf.get(i) >= 0) {   // CDG: turn up the clicked slot
            String sl = String.valueOf(Solo.SLOTS.charAt(slotOf.get(i)));
            if (d.options.contains(sl) && !upOf.get(i)) act(new Action(Action.Type.CHOOSE_CARD, sl));
            return;
          }
          if (d.kind == Kind.SOLO_KEEP && d.side == handSide()) { if (d.cards.contains(cd)) act(new Action(Action.Type.CHOOSE_CARD, cd.name())); return; }
          if (i < upOf.size() && !upOf.get(i)) return;   // a face-down card
          if (d.kind == Kind.PLAY_CARD && d.side == handSide()) {
            if (!d.cards.contains(cd)) { flash(I18n.t("ui.panel.cannotPlay", I18n.card(cd))); return; }
            // card activation: a card with one way to play is played at once (Cancel then takes it back); one that may
            // also be a Scout is raised and the prompt asks which
            boolean oneWay = g.scoutOnly(cd) || !cd.scoutAlternative();
            if (oneWay || e.getClickCount() >= 2 || cd == selectedCard) { selectedCard = null; act(g.scoutOnly(cd) ? new Action(Action.Type.PLAY_CARD, cd.name(), "SCOUT") : new Action(Action.Type.PLAY_CARD, cd.name())); }
            else { selectedCard = cd; refresh(); repaint(); }
          } else if (d.kind == Kind.RESPOND && cd == Card.FIRST_STRIKE && d.options.contains("FIRST_STRIKE") && d.side == handSide()) act(new Action(Action.Type.RESPOND, "FIRST_STRIKE"));
          // one click plays a reaction card while its button shows (core reactions.oneClick): Ambush with its only unit
          else if (d.kind == Kind.AMBUSH && cd == Card.AMBUSH && d.side == handSide() && d.pieces.size() == 1) act(new Action(Action.Type.SELECT_PIECE, String.valueOf(d.pieces.get(0))));
        }
      });
    }
    /** The scale the hand is drawn at: 1 in its column; in its own window, as large as the window's width allows. */
    double k = 1, off = 0;
    int hit(Point pt) { Point q = new Point((int) ((pt.x - off) / k), (int) (pt.y / k)); for (int i = rects.size() - 1; i >= 0; i--) if (rects.get(i).contains(q)) return i; return -1; }
    /** The hand shown: an army clicked this turn, else the side deciding now (if it plays here), else the player's own side, else the side to play. */
    Side handSide() {
      Game g = c.game(); if (g == null) return Side.BOTTOM;
      if (pinnedHand != null && pinnedTurn == g.turn()) return pinnedHand;
      pinnedHand = null;
      Decision d = g.decision();
      if (d != null && d.side != null && c.canAct(d.side)) return d.side;
      if (c.canAct(Side.TOP) != c.canAct(Side.BOTTOM)) return c.canAct(Side.TOP) ? Side.TOP : Side.BOTTOM;
      return g.active();
    }
    @Override protected void paintComponent(Graphics g0) {
      Graphics2D gr = (Graphics2D) g0.create();
      gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      gr.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      gr.setColor(new Color(0x23222a)); gr.fillRect(0, 0, getWidth(), getHeight());
      rects.clear(); cards.clear(); howRects.clear(); slotOf.clear(); upOf.clear();
      Game g = c.game(); if (g == null) { gr.dispose(); return; }
      Side s = handSide();
      boolean inWin = handDetached() && SwingUtilities.getWindowAncestor(this) == handWin.window();
      // its own window: the title names whose hand it is and a band of that army's colour runs inside the edge, no
      // heading box beside the cards (core HandWin; Mark, 30 Dec 2026: "French hand (not French: cards). ok.")
      if (inWin) handWin.refresh();
      if (g.solo != null && g.solo.mode == Solo.Mode.CDG && g.solo.display.get(s) != null) { k = 1; off = 0; paintDisplay(gr, g, s, inWin); gr.dispose(); return; }
      List<Card> h = g.hand(s);
      if (g.solo == null || g.solo.mode != Solo.Mode.PO3) h = ccue.engine.HandOrder.sort(h, GamePanel::handOrderCard);   // one order for every hand (core HandOrder); Power of Three keeps its own (cards by place)
      Decision d = g.decision();
      boolean playable = d != null && d.kind == Kind.PLAY_CARD && d.side == s && c.canAct(s);
      // the hand sits at that side's edge of the battlefield: the side at the top from the top down, the side at the
      // bottom from the bottom up, nearest card first
      boolean fromBottom = s == (board.flipped ? Side.TOP : Side.BOTTOM);
      if (inWin) { paintWindow(gr, g, s, h, d, playable); gr.dispose(); return; }
      if (getParent() == bandSlot || getParent() == rowSlot) { paintRow(gr, g, s, h, d, playable, getParent() == bandSlot ? ccue.ui.HandStrip.Kind.BAND : ccue.ui.HandStrip.Kind.ROW); gr.dispose(); return; }
      k = ccue.ui.CardSizes.columnCardW(getWidth(), getHeight(), CW, CH, 2.3, 96) / (double) CW;   // docked: cards fill the column's width (core CardSizes, as CCN)
      off = k > 1 ? (getWidth() - W * k) / 2 : 0;
      if (k > 1) { gr.translate(off, 0); gr.scale(k, k); }
      int H = (int) (getHeight() / k);
      int n = h.size();
      List<Boolean> ups = new ArrayList<>(); for (int j = 0; j < n; j++) ups.add(shown(g, s, h.get(j), j));
      // the places from core HandStrip (v0.221.0; Mark, 1 Jan 2027: "do make the hand window / panel handling absolutely
      // core for CCUE"): the heading box at the army's end with the detach button in its corner, the cards stacked from
      // there, every card and the button kept on the strip
      ccue.ui.HandStrip.Spec sp = new ccue.ui.HandStrip.Spec(ccue.ui.HandStrip.Kind.COLUMN, W, H).groups(n);
      sp.cw0 = CW; sp.ch0 = CH; sp.colCW = CW; sp.fromBottom = fromBottom; sp.faceUp = ups.contains(Boolean.TRUE); sp.reserved = 42;
      ccue.ui.HandStrip.Layout L = ccue.ui.HandStrip.layout(sp);
      strip = L; winNeed = null;
      Rectangle hb = L.heading;
      gr.setColor(board.sideColor(s)); gr.fillRoundRect(hb.x, hb.y, hb.width, hb.height, 8, 8);
      gr.setColor(Color.WHITE); gr.setFont(new Font("SansSerif", Font.BOLD, 11));
      fitW = W - 12 - 2 * 16; drawFit(gr, I18n.side(g, s), hb.y + 15); fitW = 0;
      gr.setFont(new Font("SansSerif", Font.PLAIN, 10));
      drawFit(gr, g.solo != null ? I18n.t("ui.panel.po3Command", g.solo.level.get(s)) : I18n.t("ui.panel.handCount", h.size()), hb.y + 29);
      button(gr, L.button);
      for (int j = 0; j < n; j++) {   // HandStrip gives the places in drawing order: from the far end back to the army's edge
        int kk = fromBottom ? n - 1 - j : j;
        Card cd = h.get(kk); Rectangle at = L.cards.get(j);
        Rectangle r = new Rectangle(at.x + (cd == selectedCard ? RAISE : 0), at.y, CW, CH);   // raised: out of the hand towards the battlefield
        boolean hot = playable && d.cards.contains(cd), up = ups.get(kk);
        drawCard(gr, r, up ? CardFaces.image(cd) : CardFaces.back(), hot, cd == selectedCard);
        if (playable && (!d.cards.contains(cd) || selectedCard != null && cd != selectedCard)) { gr.setColor(new Color(0, 0, 0, 110)); gr.fillRoundRect(r.x, r.y, CW, CH, 7, 7); }   // the raised card is the only one offered
        // no "?" on Command cards (Mark, 31 Dec 2026, core rule: "there is no requirement for "?" tips on command cards of any type")
        rects.add(r); cards.add(cd); slotOf.add(-1); upOf.add(up);
      }
      gr.dispose();
    }
    /** The last layout from core HandStrip, the detach button in this component's pixels (null: none), and the window's
     *  size that would just hold the cards (for HandWin's fit). */
    ccue.ui.HandStrip.Layout strip; Rectangle detachRect; Dimension winNeed;
    /** The detach button at r (hand units; null: none), drawn by core HandDock. */
    void button(Graphics2D gr, Rectangle r) {
      winR = r;
      detachRect = r == null ? null : new Rectangle((int) Math.round(off + r.x * k), (int) Math.round(r.y * k), (int) Math.round(r.width * k), (int) Math.round(r.height * k));
      if (r != null) ccue.ui.HandDock.paintButton(gr, r);
    }
    /** The hand in its own window: the cards as large as the window allows both ways, side by side in as many rows as
     *  suit its shape (core CardSizes.winFit, as Napoleonics; Mark, 31 Dec 2026: "the CCM detached hand does not auto
     *  scale like the CCN one does"). Drawn at card scale k, so hits and hovers work as in the column. */
    void paintWindow(Graphics2D gr, Game g, Side s, List<Card> h, Decision d, boolean playable) {
      int n = h.size();
      ccue.ui.HandStrip.Spec sp = new ccue.ui.HandStrip.Spec(ccue.ui.HandStrip.Kind.WINDOW, getWidth(), getHeight()).groups(n);
      sp.cw0 = CW; sp.ch0 = CH; sp.button = false;   // core HandStrip: the cards fitted both ways as a centred block; no button (the window is out)
      sp.handSize = handSize();   // the entitled hand across the window's full width (core v0.248.0)
      ccue.ui.HandStrip.Layout L = ccue.ui.HandStrip.layout(sp);
      strip = L; winNeed = L.need; winR = null; detachRect = null;
      k = L.ch / (double) CH; off = 0;
      gr.scale(k, k);
      List<Boolean> ups = new ArrayList<>(); for (int j = 0; j < n; j++) ups.add(shown(g, s, h.get(j), j));
      for (int i = 0; i < n; i++) {
        Card cd = h.get(i); Rectangle at = L.cards.get(i);
        int lift = cd == selectedCard ? L.lift : 0;   // the activated card stands up out of the row
        Rectangle r = new Rectangle((int) Math.round(at.x / k), (int) Math.round((at.y - lift) / k), CW, CH);
        boolean hot = playable && d.cards.contains(cd), up = ups.get(i);
        drawCard(gr, r, up ? CardFaces.image(cd) : CardFaces.back(), hot, cd == selectedCard);
        if (playable && (!d.cards.contains(cd) || selectedCard != null && cd != selectedCard)) { gr.setColor(new Color(0, 0, 0, 110)); gr.fillRoundRect(r.x, r.y, CW, CH, 7, 7); }
        rects.add(r); cards.add(cd); slotOf.add(-1); upOf.add(up);
      }
    }
    /** The hand docked above the battlefield (band: the detach button at the left, the cards after it) or below it (row:
     *  the army's heading box with the button in its corner, then the cards), places from core HandStrip (v0.221.0). */
    void paintRow(Graphics2D gr, Game g, Side s, List<Card> h, Decision d, boolean playable, ccue.ui.HandStrip.Kind kind) {
      int n = h.size();
      ccue.ui.HandStrip.Spec sp = new ccue.ui.HandStrip.Spec(kind, getWidth(), getHeight()).groups(n);
      sp.cw0 = CW; sp.ch0 = CH;
      ccue.ui.HandStrip.Layout L = ccue.ui.HandStrip.layout(sp);
      strip = L; winNeed = null;
      k = L.ch / (double) CH; off = 0;
      Color army = board.sideColor(s);
      if (L.heading != null) {   // the army's heading box: its name and how many cards
        Rectangle hb = L.heading;
        gr.setColor(army); gr.fillRoundRect(hb.x, hb.y, hb.width, hb.height, 8, 8);
        gr.setColor(Color.WHITE);
        rowText(gr, I18n.side(g, s), new Font("SansSerif", Font.BOLD, 11), hb, hb.y + hb.height / 2 - 2);
        rowText(gr, g.solo != null ? I18n.t("ui.panel.po3Command", g.solo.level.get(s)) : I18n.t("ui.panel.handCount", n), new Font("SansSerif", Font.PLAIN, 10), hb, hb.y + hb.height / 2 + 12);
      } else { gr.setColor(army); gr.fillRect(0, 0, 3, getHeight()); }   // the band: the army's colour at its edge
      detachRect = L.button;
      winR = L.button == null ? null : new Rectangle((int) Math.floor(L.button.x / k), (int) Math.floor(L.button.y / k), (int) Math.ceil(L.button.width / k), (int) Math.ceil(L.button.height / k));
      if (L.button != null) ccue.ui.HandDock.paintButton(gr, L.button);
      gr.scale(k, k);
      List<Boolean> ups = new ArrayList<>(); for (int j = 0; j < n; j++) ups.add(shown(g, s, h.get(j), j));
      for (int i = 0; i < n; i++) {
        Card cd = h.get(i); Rectangle at = L.cards.get(i);
        int lift = cd == selectedCard ? L.lift : 0;   // the activated card stands up out of the row
        Rectangle r = new Rectangle((int) Math.round(at.x / k), (int) Math.round((at.y - lift) / k), CW, CH);
        boolean hot = playable && d.cards.contains(cd), up = ups.get(i);
        drawCard(gr, r, up ? CardFaces.image(cd) : CardFaces.back(), hot, cd == selectedCard);
        if (playable && (!d.cards.contains(cd) || selectedCard != null && cd != selectedCard)) { gr.setColor(new Color(0, 0, 0, 110)); gr.fillRoundRect(r.x, r.y, CW, CH, 7, 7); }
        rects.add(r); cards.add(cd); slotOf.add(-1); upOf.add(up);
      }
    }
    void rowText(Graphics2D gr, String t, Font f, Rectangle box, int y) {
      gr.setFont(f);
      while (gr.getFontMetrics().stringWidth(t) > box.width - 26 && gr.getFont().getSize2D() > 7) gr.setFont(gr.getFont().deriveFont(gr.getFont().getSize2D() - 0.5f));
      gr.drawString(t, box.x + 4 + Math.max(0, (box.width - 26 - gr.getFontMetrics().stringWidth(t)) / 2), y);
    }
    /** Whether the hand's k-th card is drawn face up: Power of Three keeps the cards drawn unseen until the side's turn
     *  (the card kept stays known); otherwise as faceUp. */
    boolean shown(Game g, Side s, Card cd, int k) {
      if (g.solo != null && g.solo.mode == Solo.Mode.PO3 && c.canAct(Side.TOP) && c.canAct(Side.BOTTOM) && !ViewOptions.on(ViewOptions.Opt.SOLO_SHOW_HANDS))
        return g.solo.shownUp(s, cd, k) || (g.decision() != null && g.decision().kind == Kind.RESPOND && g.decision().side == s && (cd == Card.FIRST_STRIKE && g.decision().options.contains("FIRST_STRIKE")));
      return faceUp(s, cd);
    }
    /** CDG Solo System: the side's Card Display, slots A-E top to bottom (a second card offset), the slots the Fate Die
     *  allows marked in gold, face-down cards the player may turn ringed in gold (as CCA UE). */
    void paintDisplay(Graphics2D gr, Game g, Side s, boolean inWin) {
      Solo so = g.solo; Decision d = g.decision();
      boolean playable = d != null && d.kind == Kind.PLAY_CARD && d.side == s && c.canAct(s);
      int H = getHeight();
      ccue.ui.HandStrip.Spec sp = new ccue.ui.HandStrip.Spec(ccue.ui.HandStrip.Kind.COLUMN, W, H).groups(0);   // the heading box and its detach button (core HandStrip)
      sp.button = !inWin;
      ccue.ui.HandStrip.Layout L = ccue.ui.HandStrip.layout(sp); strip = L; winNeed = null;
      gr.setColor(board.sideColor(s)); gr.fillRoundRect(L.heading.x, L.heading.y, L.heading.width, L.heading.height, 8, 8);
      button(gr, L.button);
      gr.setColor(Color.WHITE); gr.setFont(new Font("SansSerif", Font.BOLD, 11)); fitW = W - 12 - 2 * 16; drawFit(gr, I18n.side(g, s), 21); fitW = 0;
      gr.setFont(new Font("SansSerif", Font.PLAIN, 10)); drawFit(gr, I18n.t("ui.panel.cdgCommand", so.level.get(s)), 35);
      int top = 46, rowH = Math.max(40, Math.min(CH + 22, (H - top - 6) / 5));
      double sc = Math.min(1.0, (rowH - 16) / (double) CH);
      int cw = (int) (CW * sc), ch = (int) (CH * sc);
      for (int i = 0; i < 5; i++) {
        int y = top + i * rowH;
        boolean allowed = s == g.active() && so.allowed.contains(i) && d != null && d.kind == Kind.PLAY_CARD;
        gr.setFont(new Font("SansSerif", Font.BOLD, 11));
        gr.setColor(allowed ? GOLD : new Color(0xb8b2a0)); gr.drawString(String.valueOf(Solo.SLOTS.charAt(i)), 4, y + 13);
        List<Solo.Slotted> sl = so.display.get(s).get(i);
        for (int j = 0; j < sl.size(); j++) {
          Solo.Slotted sc0 = sl.get(j);
          Rectangle r = new Rectangle(14 + j * 8, y + 2 + j * 10, cw, ch);
          boolean hot = playable && sc0.up && d.cards.contains(sc0.card);
          gr.setColor(new Color(0, 0, 0, 90)); gr.fillRoundRect(r.x + 3, r.y + 3, cw, ch, 7, 7);
          BufferedImage im = sc0.up ? CardFaces.image(sc0.card) : CardFaces.back();
          if (im != null) gr.drawImage(im, r.x, r.y, cw, ch, null);
          if (playable && sc0.up && !hot) { gr.setColor(new Color(0, 0, 0, 110)); gr.fillRoundRect(r.x, r.y, cw, ch, 7, 7); }
          if (hot) { gr.setColor(sc0.card == selectedCard ? GOLD : new Color(255, 255, 255, 150)); gr.setStroke(new BasicStroke(sc0.card == selectedCard ? 4f : 1.5f)); gr.drawRoundRect(r.x, r.y, cw, ch, 7, 7); }
          if (d != null && d.kind == Kind.SOLO_FLIP && d.side == s && !sc0.up) { gr.setColor(GOLD); gr.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 5, 4 }, 0)); gr.drawRoundRect(r.x, r.y, cw, ch, 7, 7); }
          rects.add(r); cards.add(sc0.card); slotOf.add(i); upOf.add(sc0.up);
        }
      }
    }
    /** The how-to text key of a special card, or null for a plain order card. */
    String howTo(Card cd) {
      if (cd == null || cd.isHidden()) return null;
      if (cd.group == Card.Group.LEADERSHIP) return "card.howto.LEADERSHIP";
      if (cd.group == Card.Group.TACTIC || cd == Card.SCOUT) return "card.howto." + cd.name();
      return null;
    }
    /** The "?" coin at the card's top right corner, inside the card; its rectangle in hand coordinates. */
    Rectangle drawHow(Graphics2D gr, Rectangle r) {
      Rectangle b = new Rectangle(r.x + CW - HOW - 3, r.y + 3, HOW, HOW);
      gr.setColor(new Color(0x1d2a44)); gr.fillOval(b.x, b.y, b.width, b.height);
      gr.setColor(GOLD); gr.setStroke(new BasicStroke(1.2f)); gr.drawOval(b.x, b.y, b.width, b.height);
      gr.setColor(Color.WHITE); Font f = gr.getFont(); gr.setFont(new Font("SansSerif", Font.BOLD, 10));
      FontMetrics fm = gr.getFontMetrics(); gr.drawString("?", b.x + (b.width - fm.stringWidth("?")) / 2, b.y + (b.height + fm.getAscent() - fm.getDescent()) / 2);
      gr.setFont(f);
      return b;
    }
    @Override public String getToolTipText(MouseEvent e) {
      Point q = new Point((int) ((e.getX() - off) / k), (int) (e.getY() / k));
      { String t = handWin.tip(q, winR); if (t != null) return t; }   // the detach button (core HandDock words)
      for (Map.Entry<Rectangle, Card> t : howRects.entrySet()) {
        Rectangle b = t.getKey(); if (!new Rectangle(b.x - 2, b.y - 2, b.width + 4, b.height + 4).contains(q)) continue;
        Card cd = t.getValue();
        return "<html><body style='width:240px'><b>" + esc(I18n.t("card.howto.head", I18n.card(cd))) + "</b><br>" + esc(I18n.t(howTo(cd))) + "</body></html>";
      }
      return null;
    }
    String esc(String t) { return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    void drawCard(Graphics2D gr, Rectangle r, BufferedImage im, boolean hot, boolean sel) {
      gr.setColor(new Color(0, 0, 0, 90)); gr.fillRoundRect(r.x + 3, r.y + 3, CW, CH, 7, 7);
      if (im != null) gr.drawImage(im, r.x, r.y, CW, CH, null);
      if (hot) { gr.setColor(sel ? GOLD : new Color(255, 255, 255, 140)); gr.setStroke(new BasicStroke(sel ? 4f : 1.5f)); gr.drawRoundRect(r.x, r.y, CW, CH, 7, 7); }
    }
    /** The detach button on the hand's heading box, in hand units (core HandStrip/HandDock); null in the window. */
    Rectangle winR;
    int fitW;
    void drawFit(Graphics2D gr, String t, int y) {
      Font f = gr.getFont();
      while (gr.getFontMetrics().stringWidth(t) > (fitW > 0 ? fitW : W - 12) && gr.getFont().getSize2D() > 7) gr.setFont(gr.getFont().deriveFont(gr.getFont().getSize2D() - 0.5f));
      gr.drawString(t, (W - gr.getFontMetrics().stringWidth(t)) / 2, y);
      gr.setFont(f);
    }
  }

  /**
   * Whether a card in a side's hand is shown face up here. A player sees only his own cards. In solo (both sides
   * played here) the side not deciding keeps its hand face down, except a First Strike it could play right now, unless
   * the "show both hands" option is on.
   */
  // ------------------------------------------------------------------ pass and play (core HandOver; standards "Pass and play", as CCA)

  /** Pass and play: two people, both sides, this one screen. When the decision passes to the other side every window is covered
   *  until that side's player presses; no hand is shown but the side's whose player pressed. Off by default: solo sees no change. */
  ccue.ui.HandOver handOver;
  private int passPlaySeen = Integer.MAX_VALUE;
  ccue.ui.HandOver handOver() {
    if (handOver == null) {
      handOver = new ccue.ui.HandOver(new ccue.ui.HandOver.Host() {
        public boolean on() {
          Game g = c.game();
          return g != null && ViewOptions.on(ViewOptions.Opt.PASS_AND_PLAY) && c.isHotSeat() && !c.isObserver() && !c.replayingLog()
              && c.canAct(Side.TOP) && c.canAct(Side.BOTTOM) && g.phase() != Game.Phase.OVER && isShowing();
        }
        public String deciding() {
          Game g = c.game(); if (g == null) return null;
          Decision d = g.decision();
          if (d != null && d.side != null) return d.side.name();
          return d == null && g.active() != null && g.historySize() == 0 ? g.active().name() : null;
        }
        public String sideName(String side) { Game g = c.game(); return g == null ? side : I18n.side(g, Side.valueOf(side)); }
        public Color sideColour(String side) { return board.sideColor(Side.valueOf(side)); }
        public boolean busy() { return board.busy(); }
        public void revealed(String side) { GamePanel.this.refresh(); repaintAll(); }
        public String text(String key, Object... args) { return I18n.has(key) ? I18n.t(key, args) : null; }
      });
      ViewOptions.addListener(() -> SwingUtilities.invokeLater(() -> { if (handOver != null) { handOver.refresh(); repaintAll(); } }));
    }
    return handOver;
  }
  boolean passPlay() { return handOver().active(); }
  private void repaintAll() { repaint(); for (Window w : Window.getWindows()) if (w.isShowing()) w.repaint(); }

  /** The card manifest (core CardManifest): only what this player can see (the hands {@link #faceUp} shows them). */
  public void cardManifest() { if (c.game() != null) CardManifest.toggle(this, () -> c.game(), s -> faceUp(s, null), this::manifestViewer); }
  /** Who is looking, for the card manifest: a change (seat, side, observer, pass-and-play side, hands face up) rebuilds it. */
  String manifestViewer() {
    Game g = c.game(); if (g == null) return "";
    StringBuilder b = new StringBuilder();
    for (Side s : Side.values()) b.append(s.name()).append(faceUp(s, null) ? "+" : "-").append(' ');
    b.append(passPlay() ? "pp" : "").append(c.canAct(Side.TOP) ? "T" : "").append(c.canAct(Side.BOTTOM) ? "B" : "");
    return b.toString();
  }
  private String manifestViewerShown = "";

  public boolean faceUp(Side s, Card cd) {
    Game g = c.game(); if (g == null || !c.canAct(s)) return false;
    boolean pp = passPlay();
    return faceUp(g, s, cd, c::canAct, pp, pp && handOver().mayShow(s.name()), ViewOptions.on(ViewOptions.Opt.SOLO_SHOW_HANDS));
  }
  /** The screen's rule for showing a hand's faces, on its own (the card manifest and its privacy test use it): {@code canAct}
   *  the seats this computer plays, {@code passPlay} and {@code mayShow} pass and play's cover, {@code soloShow} the
   *  setting "show both hands" for one person playing both sides. */
  public static boolean faceUp(Game g, Side s, Card cd, java.util.function.Predicate<Side> canAct, boolean passPlay, boolean mayShow, boolean soloShow) {
    if (g == null || !canAct.test(s)) return false;
    if (passPlay) return mayShow;   // pass and play: the side whose player pressed sees its whole hand, nobody else any
    if (!(canAct.test(Side.TOP) && canAct.test(Side.BOTTOM))) return true;   // not solo: your own hand
    if (soloShow) return true;
    Decision d = g.decision();
    if (d != null && d.side == s && d.kind != Kind.RESPOND) return true;
    if (g.active() == s && (d == null || d.side == null || d.side == s)) return true;
    return cd == Card.FIRST_STRIKE && d != null && d.side == s && d.options.contains("FIRST_STRIKE");
  }

  // ------------------------------------------------------------------ card table

  /** The card table: the card in play, large, with the I Am Spartacus / Rally dice; the deck and the discards with counts. */
  final class CardTable extends JComponent {
    static final int H = 212;
    final Rectangle play = new Rectangle(12, 24, ccue.ui.CardSizes.IN_PLAY_W, ccue.ui.CardSizes.inPlayH(HandBar.CW, HandBar.CH));   // core CardSizes: Napoleonics' In Play card
    final int px = 140, mw = 36, mh = 53;
    Rectangle deckR() { return new Rectangle(px, 26, mw, mh); }
    Rectangle discR() { return new Rectangle(px + mw + 8, 26, mw, mh); }
    /** The Card manifest button (core CardManifest.button; Mark 31 Dec 2026: "a small button within the played cards/decks
     *  area"): laid over the table at a fixed place under the deck, so nothing moves. */
    final JButton manifest = CardManifest.button(() -> c.game(), s -> faceUp(s, null), () -> manifestViewer(), () -> cardManifest());   // lambdas: c is set after the table is made
    Rectangle manifestR() { Rectangle d = deckR(); return new Rectangle(d.x, d.y + d.height + 13, 22, 22); }   // clear of the count badge
    CardTable() {
      setPreferredSize(new Dimension(EAST_W, H));
      setLayout(null); add(manifest);
      setToolTipText("");
      MouseAdapter zoom = new MouseAdapter() {
        @Override public void mouseMoved(MouseEvent e) {
          Game g = c.game(); if (g == null || !ccue.ui.CardZoom.enlarge(play.width)) return;   // Enlarge cards on hover (core v0.205.0)
          Card cd = null;
          if (play.contains(e.getPoint())) cd = g.played();
          else if (discR().contains(e.getPoint()) && !g.discardPile().isEmpty()) cd = g.discardPile().get(g.discardPile().size() - 1);
          if (cd == null) { Magnifier.hide(); return; }
          BufferedImage im = CardFaces.image(cd); if (im == null) return;
          Point p = new Point(0, 0); SwingUtilities.convertPointToScreen(p, CardTable.this);
          Magnifier.show(CardTable.this, "table" + cd, Magnifier.card(im, 280), new Point(p.x - 310, p.y));
        }
        @Override public void mouseExited(MouseEvent e) { Magnifier.hide(); }
      };
      addMouseMotionListener(zoom); addMouseListener(zoom);
    }
    @Override public String getToolTipText(MouseEvent e) {
      Game g = c.game(); if (g == null) return null;
      if (deckR().contains(e.getPoint())) return I18n.t("ui.panel.deck", g.deckSize());
      if (discR().contains(e.getPoint())) return I18n.t("ui.panel.discards", g.discardSize());
      if (diceArea().contains(e.getPoint()) && !g.cardDice().isEmpty()) return I18n.t("ui.panel.cardDiceTip");
      return null;
    }
    @Override public void doLayout() { manifest.setBounds(manifestR()); }
    Rectangle diceArea() { return new Rectangle(px - 2, 116, getWidth() - px - 6, H - 122); }
    @Override protected void paintComponent(Graphics g0) {
      Graphics2D gr = (Graphics2D) g0.create();
      gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      gr.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      gr.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      gr.setColor(new Color(0x5a2a22)); gr.fillRoundRect(4, 4, getWidth() - 8, getHeight() - 8, 14, 14);
      gr.setColor(new Color(0x8c7a52)); gr.setStroke(new BasicStroke(2f)); gr.drawRoundRect(4, 4, getWidth() - 8, getHeight() - 8, 14, 14);
      Game g = c.game(); if (g == null) { gr.dispose(); return; }
      gr.setColor(Color.WHITE);
      label(gr, I18n.t("ui.panel.inPlay"), play.x, 18, play.width);
      Card p = g.played();
      if (p != null) {
        BufferedImage im = CardFaces.image(p);
        if (im != null) gr.drawImage(im, play.x, play.y, play.width, play.height, null);
        gr.setColor(board.sideColor(g.active())); gr.fillRect(play.x + play.width + 2, play.y, 5, play.height);
        Card eff = g.effectiveCard();
        if (eff != null && eff != p) { gr.setColor(GOLD); label(gr, "= " + I18n.card(eff), play.x, play.y + play.height + 14, play.width + 8); }
      } else { gr.setColor(new Color(255, 255, 255, 60)); gr.drawRoundRect(play.x, play.y, play.width, play.height, 10, 10); }
      gr.setColor(Color.WHITE);
      label(gr, I18n.t("ui.panel.commandCards"), px, 18, getWidth() - px - 8);
      List<Card> disc = g.discardPile();
      pile(gr, deckR(), CardFaces.back(), g.deckSize(), true);
      pile(gr, discR(), disc.isEmpty() ? null : CardFaces.image(disc.get(disc.size() - 1)), g.discardSize(), false);
      // I Am Spartacus and Rally: the dice rolled, those used dimmed
      List<Face> cd = g.cardDice();
      if (!cd.isEmpty()) {
        Rectangle a = diceArea();
        gr.setColor(Color.WHITE); label(gr, I18n.t("ui.panel.cardDice"), a.x, a.y + 10, a.width);
        int[] left = g.symbolsLeft(); int[] seen = new int[4];
        int dz = Math.min(Math.min(26, (a.width - 4) / 3), (a.height - 16) / 3 - 3), col = 0, row = 0;   // three rows fit under the manifest button
        for (Face f : cd) {
          int x = a.x + col * (dz + 3), y = a.y + 16 + row * (dz + 3);
          BufferedImage im = BoardCanvas.face(f);
          if (im != null) gr.drawImage(im, x, y, dz, dz, null);
          int k = f.weight() != null ? f.weight().ordinal() : f == Face.LEADER ? 3 : -1;
          boolean used = k < 0 || left == null || seen[k] >= left[k];
          if (k >= 0) seen[k]++;
          if (used) { gr.setColor(new Color(0, 0, 0, 140)); gr.fillRoundRect(x, y, dz, dz, 5, 5); }
          if (++col == 3) { col = 0; row++; }
        }
      }
      gr.dispose();
    }
    /** A small card (or an empty outline) with its count in a badge. */
    void pile(Graphics2D gr, Rectangle r, BufferedImage im, int n, boolean stack) {
      if (im != null) {
        if (stack) for (int i = Math.min(3, n / 15); i > 0; i--) gr.drawImage(im, r.x + i * 2, r.y - i * 2, r.width, r.height, null);
        gr.drawImage(im, r.x, r.y, r.width, r.height, null);
      } else { gr.setColor(new Color(255, 255, 255, 60)); gr.setStroke(new BasicStroke(1f)); gr.drawRoundRect(r.x, r.y, r.width, r.height, 6, 6); }
      String t = String.valueOf(n);
      gr.setFont(new Font("SansSerif", Font.BOLD, 11));
      int tw = gr.getFontMetrics().stringWidth(t) + 8;
      int bx = r.x + (r.width - tw) / 2, by = r.y + r.height - 6;
      gr.setColor(new Color(0, 0, 0, 200)); gr.fillRoundRect(bx, by, tw, 16, 8, 8);
      gr.setColor(Color.WHITE); gr.drawString(t, bx + 4, by + 12);
    }
    /** Text that fits its width: smaller type, then cut with "…". */
    void label(Graphics2D gr, String t, int x, int y, int w) {
      Font f = new Font("SansSerif", Font.BOLD, 10); gr.setFont(f);
      while (gr.getFontMetrics().stringWidth(t) > w && gr.getFont().getSize2D() > 8) gr.setFont(gr.getFont().deriveFont(gr.getFont().getSize2D() - 0.5f));
      FontMetrics fm = gr.getFontMetrics();
      if (fm.stringWidth(t) > w) { while (t.length() > 1 && fm.stringWidth(t + "…") > w) t = t.substring(0, t.length() - 1); t = t + "…"; }
      gr.drawString(t, x, y);
    }
  }
}
