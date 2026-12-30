// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;
import ccue.engine.Side;
import ccue.engine.Fair;

import ccmue.engine.*;
import ccue.tournament.Schedule;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.BiConsumer;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.tree.*;

/**
 * Scenario browser: the scenarios as a tree grouped by collection, armies or year, a search box, and a preview with the
 * opening position, the armies, cards, banners and special rules. Scenarios whose special rules are not all enforced
 * yet are listed (on request) and marked, and cannot be started. Bottom row: which side to play, options, and Start.
 */
public final class ScenarioBrowser extends JPanel {
  /** Side choices. The values are protocol strings (compared and saved by the host): display them with {@link #sideText}. */
  public static final String TOP = "Top", BOTTOM = "Bottom", SOLO = "Solo", OBSERVER = "Observer";
  /** Random side (core standard "Random side", PlayFlow.randomSide, v0.143.0; as CCN): drawn when Start is pressed, from
   *  the sides still free; never handed to the host (the side drawn is selected first). */
  public static final String RANDOM = "Random side";
  /** A side choice in the UI language, with the army of the scenario if one is given. */
  public static String sideText(String sd, Scenario s) {
    if (TOP.equals(sd)) return s == null ? I18n.t("ui.browser.side.top") : I18n.t("ui.browser.side.topArmy", army(s, Side.TOP));
    if (BOTTOM.equals(sd)) return s == null ? I18n.t("ui.browser.side.bottom") : I18n.t("ui.browser.side.bottomArmy", army(s, Side.BOTTOM));
    if (SOLO.equals(sd)) return I18n.t("ui.browser.side.solo");
    if (OBSERVER.equals(sd)) return I18n.t("ui.browser.side.observer");
    if (RANDOM.equals(sd)) return I18n.t("ui.browser.side.random");
    return sd;
  }
  static String army(Scenario s, Side sd) { String raw = s.sideName.get(sd); return raw == null ? "" : I18n.text().rawOr("army." + raw, raw); }
  static String name(Scenario s) { return I18n.text().scenarioPart(s, "name"); }
  static String date(Scenario s) { return I18n.text().scenarioPart(s, "date"); }
  final List<Scenario> all = new ArrayList<>();
  final JTree tree = new JTree();
  final JTextField search = new JTextField();
  final JComboBox<String> groupBy = new JComboBox<>(new String[] { I18n.t("ui.browser.by.collection"), I18n.t("ui.browser.by.army"), I18n.t("ui.browser.by.year"), I18n.t("ui.browser.by.tournament") });
  /** Length (as CCA UE): bands by the banners needed to win. */
  final JComboBox<String> lengthFilter = new JComboBox<>(new String[] { I18n.t("ui.browser.len.all"), I18n.t("ui.browser.len.45"), I18n.t("ui.browser.len.90"), I18n.t("ui.browser.len.120"), I18n.t("ui.browser.len.180") });
  /** Length band: 1 under 6 banners (about 45 min), 2 six to eight (90), 3 nine to twelve (2 hours), 4 thirteen or more (3 hours). */
  static int length(Scenario s) { return s.banners < 6 ? 1 : s.banners <= 8 ? 2 : s.banners <= 12 ? 3 : 4; }
  final JComboBox<String> balanceFilter = new JComboBox<>(new String[] { I18n.t("ui.browser.bal.all"), I18n.t("ui.browser.bal.high"), I18n.t("ui.browser.bal.medium"), I18n.t("ui.browser.bal.low"), I18n.t("ui.browser.bal.unknown", ccmue.engine.Balance.MIN_GAMES) });
  static String balanceName(ccmue.engine.Balance.Band b) { return I18n.t("ui.browser.bal." + (b == ccmue.engine.Balance.Band.INDETERMINATE ? "unknown" : b.name().toLowerCase(Locale.ROOT)), ccmue.engine.Balance.MIN_GAMES); }
  final JCheckBox notReadyToo = new JCheckBox(I18n.t("ui.browser.notReadyToo"), false);
  final JButton online = new ccue.ui.ReadableButton(I18n.t("ui.notes.online"));
  final FitImage preview = new FitImage();
  final JLabel details = new JLabel();
  final JLabel count = new JLabel();

  /** The battlefield preview: the whole map fitted to the pane; the mouse wheel zooms, dragging pans, ⤢ fits it again. */
  static final class FitImage extends JComponent {
    BufferedImage im; double zoom = 1, cx = 0.5, cy = 0.5;
    /** The tour's lit hexes, in picture pixels. */
    List<Shape> lit = Collections.emptyList();
    Point drag;
    FitImage() {
      setToolTipText(I18n.t("ui.browser.previewTip"));
      addMouseWheelListener(e -> {
        if (im == null) return;
        double[] m = toMap(e.getX(), e.getY());
        double nz = Math.max(1, Math.min(6, zoom * Math.pow(1.15, -e.getPreciseWheelRotation())));
        double s1 = scale() * nz / zoom;
        cx = m[0] - (e.getX() - getWidth() / 2.0) / (s1 * im.getWidth());
        cy = m[1] - (e.getY() - getHeight() / 2.0) / (s1 * im.getHeight());
        zoom = nz; clamp(); repaint();
      });
      java.awt.event.MouseAdapter ma = new java.awt.event.MouseAdapter() {
        @Override public void mousePressed(java.awt.event.MouseEvent e) { drag = e.getPoint(); }
        @Override public void mouseDragged(java.awt.event.MouseEvent e) {
          if (im == null || drag == null) return;
          double s = scale();
          cx -= (e.getX() - drag.x) / (s * im.getWidth()); cy -= (e.getY() - drag.y) / (s * im.getHeight());
          drag = e.getPoint(); clamp(); repaint();
        }
      };
      addMouseListener(ma); addMouseMotionListener(ma);
      ccue.ui.Clicks.on(this, e -> {   // a click is never lost, though the pointer moves a pixel (core Clicks)
        if (fitButton().contains(e.getPoint()) || e.getClickCount() == 2) { fit(); return; }
        if (zoomButton(true).contains(e.getPoint())) step(1.4);
        else if (zoomButton(false).contains(e.getPoint())) step(1 / 1.4);
      });
    }
    void setImage(BufferedImage i) { im = i; fit(); }
    /** The same battlefield drawn another way (side, tilt, pieces): kept at the same zoom only if the shape is the same. */
    void replaceImage(BufferedImage i) { boolean same = im != null && i != null && im.getWidth() == i.getWidth() && im.getHeight() == i.getHeight(); im = i; if (same) { clamp(); repaint(); } else fit(); }
    void fit() { zoom = 1; cx = 0.5; cy = 0.5; repaint(); }
    void step(double f) { zoom = Math.max(1, Math.min(6, zoom * f)); clamp(); repaint(); }
    double scale() { return Math.min((getWidth() - 2.0) / im.getWidth(), (getHeight() - 2.0) / im.getHeight()) * zoom; }
    double[] toMap(int x, int y) { double s = scale(); return new double[] { cx + (x - getWidth() / 2.0) / (s * im.getWidth()), cy + (y - getHeight() / 2.0) / (s * im.getHeight()) }; }
    void clamp() {
      if (im == null) return;
      double s = scale(), hw = getWidth() / 2.0 / (s * im.getWidth()), hh = getHeight() / 2.0 / (s * im.getHeight());
      cx = hw >= 0.5 ? 0.5 : Math.max(hw, Math.min(1 - hw, cx));
      cy = hh >= 0.5 ? 0.5 : Math.max(hh, Math.min(1 - hh, cy));
    }
    Rectangle zoomButton(boolean in) { return new Rectangle(getWidth() - 34, in ? 6 : 36, 28, 26); }
    Rectangle fitButton() { return new Rectangle(getWidth() - 34, 66, 28, 26); }
    @Override public Dimension getMinimumSize() { return new Dimension(200, 120); }
    @Override public Dimension getPreferredSize() { return new Dimension(640, 440); }
    @Override protected void paintComponent(Graphics g0) {
      if (im == null) return;
      Graphics2D g = (Graphics2D) g0.create();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      clamp();
      double s = scale();
      int w = (int) (im.getWidth() * s), h = (int) (im.getHeight() * s);
      int x = (int) Math.round(getWidth() / 2.0 - cx * w), y = (int) Math.round(getHeight() / 2.0 - cy * h);
      g.setClip(0, 0, getWidth(), getHeight());
      g.drawImage(im, x, y, w, h, null);
      if (!lit.isEmpty()) {   // the tour's hexes, in the tour's blue (core TourHighlight)
        Graphics2D q = (Graphics2D) g.create(); q.translate(x, y); q.scale(w / (double) im.getWidth(), h / (double) im.getHeight());
        for (Shape sh : lit) ccue.ui.TourHighlight.light(q, sh);
        q.dispose();
      }
      g.setColor(new Color(0x8c7a52)); g.drawRect(x, y, w - 1, h - 1);
      String[] t = { "+", "−", "⤢" }; Rectangle[] r = { zoomButton(true), zoomButton(false), fitButton() };
      g.setFont(new Font("SansSerif", Font.BOLD, 15));
      for (int k = 0; k < 3; k++) {
        g.setColor(new Color(255, 255, 255, 215)); g.fillRoundRect(r[k].x, r[k].y, r[k].width, r[k].height, 7, 7);
        g.setColor(new Color(0x8c7a52)); g.drawRoundRect(r[k].x, r[k].y, r[k].width, r[k].height, 7, 7);
        g.setColor(new Color(0x2b2b2b)); FontMetrics fm = g.getFontMetrics();
        g.drawString(t[k], r[k].x + (r[k].width - fm.stringWidth(t[k])) / 2, r[k].y + 19);
      }
      g.dispose();
    }
  }

  // ------------------------------------------------------------------ tours of the battle before it is played (as CCN UE)
  final JPanel guidePick = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0)), guideRun = new JPanel(new BorderLayout(8, 0));
  final JLabel guideText = new JLabel();
  final JButton guideBack = new ccue.ui.ReadableButton(I18n.t("ui.panel.tourBack")), guideNext = new ccue.ui.ReadableButton(I18n.t("ui.panel.tourNext")), guideClose = new ccue.ui.ReadableButton(I18n.t("ui.browser.tours.cancel"));
  final Map<BrowserTours.Kind, JButton> guideButtons = new EnumMap<>(BrowserTours.Kind.class);
  String detailsBeforeTour;
  BrowserTours.Kind guideKind; int guideStep = -1; List<BrowserTours.Step> guideSteps = Collections.emptyList(); Game guideGame;
  JPanel guideBar() {
    JPanel bar = new JPanel(new BorderLayout()); bar.setOpaque(false);
    guidePick.setOpaque(false); guideRun.setOpaque(false);
    guidePick.add(new JLabel(I18n.t("ui.browser.toursLabel")));
    for (BrowserTours.Kind k : BrowserTours.Kind.values()) {
      JButton b = new ccue.ui.ReadableButton(BrowserTours.name(k));
      b.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.tours." + k.name().toLowerCase(Locale.ROOT) + "Tip")));
      b.addActionListener(e -> guide(k, 0)); guideButtons.put(k, b); guidePick.add(b);
    }
    // the step's text goes in the details below, so the battlefield keeps its size (CCN UE, Mark 20 Nov 2026)
    guideText.setFont(guideText.getFont().deriveFont(Font.BOLD));
    JPanel bs = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0)); bs.setOpaque(false); bs.add(guideBack); bs.add(guideNext); bs.add(guideClose);
    guideRun.add(guideText); guideRun.add(bs, BorderLayout.EAST); guideRun.setVisible(false);
    guideBack.addActionListener(e -> guide(guideKind, guideStep - 1));
    guideNext.addActionListener(e -> guide(guideKind, guideStep + 1));   // after the last step, Next ends the tour (as CCN UE)
    guideClose.addActionListener(e -> guide(null, 0));
    JPanel both = new JPanel(); both.setOpaque(false); both.setLayout(new OverlayLayout(both));
    guidePick.setAlignmentX(0); guideRun.setAlignmentX(0); both.add(guideRun); both.add(guidePick);
    bar.add(both);
    return bar;
  }
  /** Show step i of a tour of the selected battle, or end the tour (kind null, or past its last step). */
  void guide(BrowserTours.Kind k, int i) {
    if (k != null && selected != null && (k != guideKind || guideGame == null || !guideGame.scenario.source.equals(selected.source))) {
      try { guideGame = new Game(Scenario.parse(selected.source)); guideSteps = BrowserTours.steps(guideGame, k); } catch (RuntimeException ex) { guideSteps = Collections.emptyList(); }
    }
    if (k == null || selected == null || i < 0 || i >= guideSteps.size()) {
      guideKind = null; guideStep = -1; guideGame = null; guideSteps = Collections.emptyList();
      boolean was = guideRun.isVisible();
      guideRun.setVisible(false); guidePick.setVisible(true); litHexes = Collections.emptyList(); relight(); revalidate();
      if (was && detailsBeforeTour != null) { details.setText(detailsBeforeTour); detailsBeforeTour = null; }
      if (selected != null) {
        Game g0 = null; try { g0 = new Game(Scenario.parse(selected.source)); } catch (RuntimeException ignored) { }
        boolean leaders = false; if (g0 != null) for (Piece p : g0.pieces()) if (p.isLeader() && !p.gone && !p.hidden) leaders = true;
        JButton lb = guideButtons.get(BrowserTours.Kind.LEADERS); if (lb != null) lb.setVisible(leaders);
      }
      return;
    }
    guideKind = k; guideStep = i;
    BrowserTours.Step st = guideSteps.get(i);
    guideText.setText(BrowserTours.name(k) + " " + (i + 1) + "/" + guideSteps.size());
    if (detailsBeforeTour == null) detailsBeforeTour = details.getText();
    details.setText("<html><div style='width:430px'>" + I18n.t("ui.browser.tours.step", BrowserTours.name(k), i + 1, guideSteps.size(), st.text) + "</div></html>");
    guideBack.setEnabled(i > 0);
    litHexes = st.hexes; relight();
    guidePick.setVisible(false); guideRun.setVisible(true);
    preview.repaint(); revalidate();
    SwingUtilities.invokeLater(() -> guideNext.requestFocusInWindow());
  }

  final ButtonGroup sideGroup = new ButtonGroup();
  final Map<String, JRadioButton> sideButtons = new LinkedHashMap<>();
  final JButton start = new ccue.ui.ReadableButton(I18n.t("ui.browser.start"));
  /** Secure dice from the UE dice service (email and offline play; needs internet). */
  final JCheckBox secureDice = new JCheckBox(I18n.t("ui.browser.secureDice"), false);
  /** Turn-based (as CCN UE): the game is held on the server, the opponent opens it from Tools › Turn-based games…,
   *  with Discord notes; for a side against a person only (bot games are played here). */
  final JCheckBox turnBased = new JCheckBox(I18n.t("ui.browser.turnBased"), false);
  /** Touch move (core standard "Touch move", PlayFlow; as CCN): nothing can be taken back in this game. */
  final JCheckBox touchMove = new JCheckBox(I18n.t("ui.browser.touchMove"), false);
  /** A competitive game (as CCN UE): online dice only, no roll on one computer alone; the settings are logged. */
  final JCheckBox competitive = new JCheckBox(I18n.t("ui.browser.competitive"), false);
  void competitiveView() {
    boolean can = Fair.serviceAvailable() && !locked();
    competitive.setEnabled(can); if (!can && !locked()) competitive.setSelected(false);
    if (competitive.isSelected() && can) { secureDice.setSelected(true); secureDice.setEnabled(false); }
    else if (!locked()) secureDice.setEnabled(Fair.serviceAvailable());
    if (hiddenHandsOffered) hiddenHands.setEnabled(secureDice.isSelected());
    playManual.setEnabled(!(secureDice.isSelected() && (secureDice.isEnabled() || locked() || competitive.isSelected()))); if (!playManual.isEnabled()) playManual.setSelected(false);
  }
  /** Confirmed rolls (as CCN UE): each roll waits for Ready from the side rolling, and the other side sees it coming.
   *  For two people; never against the computer. */
  final JCheckBox confirmRolls = new JCheckBox(I18n.t("ui.browser.confirmRolls"), false);
  /** Manual start (as CCA UE #32): the battle is set out by the rules, then the whole table plays with the rules off.
   *  Not with the online dice (a competitive or tournament game keeps the rules). */
  final JCheckBox playManual = new JCheckBox(I18n.t("ui.browser.playManual"), false);
  /** Not an engine option: the module takes it out of the start and turns the rules off once the game has begun. */
  public static final String PLAY_MANUAL = "PLAY_MANUAL";
  public boolean turnBased() { return whereTurn.isSelected() && whereTurn.isEnabled(); }
  void turnBasedEnable() {
    JRadioButton t = sideButtons.get(TOP), b = sideButtons.get(BOTTOM), r = sideButtons.get(RANDOM);
    boolean side = (t != null && t.isSelected()) || (b != null && b.isSelected()) || (r != null && r.isSelected());
    turnBased.setEnabled(Fair.serviceAvailable() && side && (opponent.getItemCount() == 0 || opponent.getSelectedIndex() <= 0));
    whereEnable();
  }
  /** Hidden hands (Mark, 22 Nov 2026; cc-ue-core docs/fair-play.md rule 13; as CCN, CCA and Neptune UE): with online
   *  dice the service deals the Command cards, so neither computer holds the other's hand. On by default when offered;
   *  untick for a casual game. Offered once the module can use it (the host sets this: HiddenPlay.OFFERED). */
  public static boolean hiddenHandsOffered;
  final JCheckBox hiddenHands = new JCheckBox(I18n.t("ui.browser.hiddenHands"), true);
  /** Solo card system (as CCA UE): open hands, the CDG Solo System (GMT, the Medieval playsheet), or Power of Three;
   *  for Both sides only, never against the computer. */
  final JComboBox<String> soloSystem = new JComboBox<>(new String[] { I18n.t("ui.browser.solo.open"), I18n.t("ui.browser.solo.cdg"), I18n.t("ui.browser.solo.po3") });
  final JLabel soloLabel = new JLabel(I18n.t("ui.browser.solo.label"));
  static final String[] SOLO_SYSTEMS = { "OPEN", "CDG", "PO3" };
  void soloEnable() {
    JRadioButton s = sideButtons.get(SOLO);
    boolean on = s != null && s.isSelected() && (opponent.getItemCount() == 0 || opponent.getSelectedIndex() <= 0) && slot() == null;
    soloSystem.setEnabled(on); soloLabel.setEnabled(on);
  }
  /** Options ticked when Start was pressed. */
  public Set<String> chosenOptions() {
    Set<String> o = new TreeSet<>();
    if (secureDice.isSelected() && (secureDice.isEnabled() || tourLocked.contains(secureDice) || competitive.isSelected()) || turnBased() && !locked()) o.add("SECURE_DICE");   // turn-based games roll on the server, unless a tournament round sets the dice
    if (hiddenHandsOffered && !hiddenHands.isSelected()) o.add("NO_HIDDEN_HANDS");
    if (touchMove.isSelected()) o.add(Game.TOUCH_MOVE);
    if (soloSystem.isEnabled() && soloSystem.getSelectedIndex() > 0 && slot() == null) o.add("SOLO:" + SOLO_SYSTEMS[soloSystem.getSelectedIndex()]);
    if (competitive.isSelected() && (competitive.isEnabled() || tourLocked.contains(competitive)) && o.contains("SECURE_DICE")) o.add(Game.COMPETITIVE);
    if (playManual.isSelected() && (playManual.isEnabled() || tourLocked.contains(playManual)) && !o.contains("SECURE_DICE")) o.add(PLAY_MANUAL);
    if (confirmRolls.isSelected() && (confirmRolls.isEnabled() || tourLocked.contains(confirmRolls))) o.add(Game.CONFIRM_ROLLS);
    Schedule.Slot sl = slot();
    if (sl != null) {   // a tournament game: which tournament, round, game and players (core ccue.tournament)
      JRadioButton top = sideButtons.get(TOP);
      o.add(tourItem.t.gameOption(sl, top != null && top.isSelected() ? Schedule.TOP : Schedule.BOTTOM));
      return o;
    }
    int oi = opponent.getSelectedIndex();
    if (opponent.isEnabled() && oi > 0 && oi <= opponentLevels.size()) {   // the computer plays the other side (core computer seat)
      JRadioButton top = sideButtons.get(TOP);
      Side mine = top != null && top.isSelected() ? Side.TOP : Side.BOTTOM;
      String level = opponentLevels.get(oi - 1);
      o.add(ccue.seat.SeatPlayers.option(mine.other().name(), level, moduleVersion, ccue.seat.SeatPlayers.find(level)));
    }
    return o;
  }
  /** Opponent: a person, or the computer (Varrobot), when the module has computer players. */
  final JComboBox<String> opponent = new JComboBox<>();
  final List<String> opponentLevels = new ArrayList<>();
  String moduleVersion;
  void opponentEnable() {
    JRadioButton t = sideButtons.get(TOP), b = sideButtons.get(BOTTOM), r = sideButtons.get(RANDOM);
    opponent.setEnabled((t != null && t.isSelected()) || (b != null && b.isSelected()) || (r != null && r.isSelected()));
  }
  final JPanel titleRow = new JPanel(new BorderLayout(12, 0));
  /** Tournaments (core ccue.tournament): who this player is in the selected tournament, and which of a match's games. */
  /** Who this player is in the tournament, the step they need (sign in, their commandsandcolors.net name), Sign up. */
  final JLabel tourWho = new JLabel();
  final JButton tourAct = new ccue.ui.ReadableButton(" ");
  final JButton signupButton = new ccue.ui.ReadableButton(I18n.t("ui.tourn.signup"));
  Runnable tourActRun;
  /** Copies the player's code (C&C.net) or their register line (Discord); looks again for their post or registration. */
  final JButton tourCopy = new ccue.ui.ReadableButton(" ");
  final JButton tourCheck = new ccue.ui.ReadableButton(I18n.t("ui.tourn.checkAgain"));
  /** The tournament's main page (core Schedule.mainPage; Mark 30 Dec 2026: link the heading to the tourney main page). */
  final JButton tourPage = new ccue.ui.ReadableButton(I18n.t("ui.tourn.mainPage"));
  Runnable tourCopyRun;
  volatile boolean tourChecking;
  final JComboBox<String> tourGame = new JComboBox<>();
  final JPanel tourBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
  final JLabel lockNote = new JLabel();
  boolean tourFilling;
  /** The tournament round selected in the list, or null. */
  Item tourItem;
  /** Shows the tournament part again (after a sign-in, or a name entered). */
  public void tournamentsChanged() { if (tourItem != null) select(tourItem); }
  /** The way back to the Start Screen, at the top left (core FrontDoor.backButton). */
  public void addBack(JComponent back) { JPanel w = new JPanel(new GridBagLayout()); w.setOpaque(false); w.add(back); titleRow.add(w, BorderLayout.WEST); }
  Scenario selected;
  // ---------------------------------------------------------------- the filters, remembered between sessions (as CCN UE)
  static VASSAL.configure.StringConfigurer filterPref() {
    VASSAL.build.GameModule gm = VASSAL.build.GameModule.getGameModule();
    if (gm == null) return null;
    VASSAL.configure.Configurer c = gm.getPrefs().getOption("ccmue.BROWSER_FILTERS");
    if (c instanceof VASSAL.configure.StringConfigurer) return (VASSAL.configure.StringConfigurer) c;
    VASSAL.configure.StringConfigurer sc = new VASSAL.configure.StringConfigurer("ccmue.BROWSER_FILTERS", null, "");
    gm.getPrefs().addOption(null, sc); return sc;
  }
  /** search, group, not-ready-too */
  static String[] filters() { VASSAL.configure.StringConfigurer c = filterPref(); String v = c == null ? null : c.getValueString(); return v == null || v.isEmpty() ? new String[0] : v.split("\u0001", -1); }
  void saveFilters() {
    VASSAL.configure.StringConfigurer c = filterPref(); if (c == null) return;
    c.setValue(search.getText().replace('\u0001', ' ') + "\u0001" + groupBy.getSelectedIndex() + "\u0001" + (notReadyToo.isSelected() ? "1" : "0") + "\u0001" + balanceFilter.getSelectedIndex() + "\u0001" + lengthFilter.getSelectedIndex());
    try { VASSAL.build.GameModule.getGameModule().getPrefs().save(); } catch (Exception ignored) { }
  }
  // ---------------------------------------------------------------- Where (as CCN UE): here, real-time or turn-based
  public static final String HERE = "HERE", ONLINE = "ONLINE", TURN_BASED = "EMAIL";
  final ccue.ui.BrowserLook.Segment whereHere = new ccue.ui.BrowserLook.Segment(I18n.t("ui.where.HERE"), true, false, ccue.ui.BrowserLook.PICK),
      whereOnline = new ccue.ui.BrowserLook.Segment(I18n.t("ui.where.ONLINE"), false, false, ccue.ui.BrowserLook.PICK),
      whereTurn = new ccue.ui.BrowserLook.Segment(I18n.t("ui.where.EMAIL"), false, true, ccue.ui.BrowserLook.PICK);
  /** Where the game is played: HERE, ONLINE (real-time, in a room of its own on the server) or EMAIL (turn-based). */
  public String where() { return whereOnline.isSelected() && whereOnline.isEnabled() ? ONLINE : turnBased() ? TURN_BASED : HERE; }
  /** Real-time and turn-based need a side against a person; turn-based needs the dice service too. */
  void whereEnable() {
    JRadioButton t = sideButtons.get(TOP), b = sideButtons.get(BOTTOM), r = sideButtons.get(RANDOM);
    boolean side = (t != null && t.isSelected()) || (b != null && b.isSelected()) || (r != null && r.isSelected());
    boolean person = opponent.getItemCount() == 0 || opponent.getSelectedIndex() <= 0 || !opponent.isEnabled();
    whereOnline.setEnabled(side && person && !locked());
    whereTurn.setEnabled(Fair.serviceAvailable() && side && person);
    whereOnline.setToolTipText(ccue.ui.Tip.wrap(I18n.t(side && person ? "ui.where.ONLINETip" : "ui.where.soloTip")));
    whereTurn.setToolTipText(ccue.ui.Tip.wrap(I18n.t(!Fair.serviceAvailable() ? "ui.browser.secureDiceOff" : side && person ? "ui.where.EMAILTip" : "ui.where.soloTip")));
    if ((whereOnline.isSelected() && !whereOnline.isEnabled()) || (whereTurn.isSelected() && !whereTurn.isEnabled())) whereHere.setSelected(true);
  }
  /** Asked before a battle starts (GMT's boxes, as CCN UE); false keeps the browser open. */
  public java.util.function.Predicate<Scenario> mayStart;
  /** Open a file… and Join an open game… beside Battle notes (set by the module before the browser is made). */
  public static Runnable openFile, joinGame;
  /** New scenario (Full module only): opens the editor on a scenario text, or on a blank battlefield (null). */
  public static java.util.function.Consumer<String> onNewScenario;
  void newScenario() {
    if (onNewScenario == null) return;
    if (selected == null) { onNewScenario.accept(null); return; }
    Object[] opts = { I18n.t("ui.browser.newBlank"), I18n.t("ui.browser.newCopy", selected.name) };
    int k = JOptionPane.showOptionDialog(this, I18n.t("ui.browser.newFrom"), I18n.t("ui.browser.newScenario"), JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[1]);
    if (k < 0) return;
    onNewScenario.accept(k == 0 ? null : selected.source);
  }
  /** Presses Start again (after the boxes question was answered). */
  public void pressStart() { start.doClick(); }
  /** Start here › a starter battle (core StartHere): that battle selected, a side drawn at random, the computer on the
   *  other side. */
  public void firstBattle(String code) {
    for (Scenario sc : all) if (sc.code.equals(code)) { selected = sc; break; }
    search.setText(""); tourItem = null; rebuild();
    JRadioButton r = sideButtons.get(RANDOM); if (r != null && r.isEnabled()) r.setSelected(true);
    opponentEnable();
    if (opponent.isEnabled() && opponent.getItemCount() > 1) opponent.setSelectedIndex(1);
    turnBasedEnable();
  }
  /** The player plays alone: both sides, or against the computer (GMT's boxes: a battle played alone needs them owned). */
  public boolean playsSolo() {
    JRadioButton s = sideButtons.get(SOLO);
    return (s != null && s.isSelected()) || (opponent.isEnabled() && opponent.getSelectedIndex() > 0);
  }
  final Set<String> taken = new HashSet<>();
  final Map<String, BufferedImage> previews = new LinkedHashMap<String, BufferedImage>(8, 0.75f, true) {
    @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) { return size() > 6; }
  };

  /** onStart receives the chosen scenario's code and the side choice. */
  public ScenarioBrowser(Collection<String> scenarioTexts, String currentSide, Set<String> takenSides, String version, BiConsumer<String, String> onStart) {
    super(new BorderLayout(10, 10));
    for (String t : scenarioTexts) { try { all.add(Scenario.parse(t)); } catch (RuntimeException e) { System.err.println("CCMUE: bad scenario: " + e); } }
    setBackground(ccue.ui.BrowserLook.CREAM);
    setBorder(new CompoundBorder(new LineBorder(ccue.ui.BrowserLook.LINE, 2), new EmptyBorder(12, 14, 12, 14)));

    JLabel title = new JLabel("<html><span style='font-size:18pt'><b>Commands &amp; Colors: Medieval</b></span> &nbsp; " + I18n.t("ui.browser.version", version) + "</html>");
    titleRow.setOpaque(false); titleRow.add(title, BorderLayout.CENTER);
    add(titleRow, BorderLayout.NORTH);

    JPanel left = new JPanel(new BorderLayout(4, 4)); left.setOpaque(false);
    search.setToolTipText(I18n.t("ui.browser.searchTip"));
    search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
      public void insertUpdate(javax.swing.event.DocumentEvent e) { rebuild(); }
      public void removeUpdate(javax.swing.event.DocumentEvent e) { rebuild(); }
      public void changedUpdate(javax.swing.event.DocumentEvent e) { rebuild(); }
    });
    JPanel sp = new JPanel(new BorderLayout(4, 0)); sp.setOpaque(false); sp.add(new JLabel(I18n.t("ui.browser.search")), BorderLayout.WEST); sp.add(search);
    JPanel gp = new JPanel(new BorderLayout(4, 0)); gp.setOpaque(false); gp.add(new JLabel(I18n.t("ui.browser.groupBy")), BorderLayout.WEST); gp.add(groupBy);
    notReadyToo.setOpaque(false); notReadyToo.setToolTipText(I18n.t("ui.browser.notReadyTip"));
    { String[] f = filters(); if (f.length > 1) { try { int gi = Integer.parseInt(f[1]); if (gi >= 0 && gi < groupBy.getItemCount()) groupBy.setSelectedIndex(gi); } catch (NumberFormatException ignored) { } }
      if (f.length > 3) { try { int bi = Integer.parseInt(f[3]); if (bi >= 0 && bi < balanceFilter.getItemCount()) balanceFilter.setSelectedIndex(bi); } catch (NumberFormatException ignored) { } }
      if (f.length > 4) { try { int li = Integer.parseInt(f[4]); if (li >= 0 && li < lengthFilter.getItemCount()) lengthFilter.setSelectedIndex(li); } catch (NumberFormatException ignored) { } }
      if (f.length > 2) notReadyToo.setSelected("1".equals(f[2])); if (f.length > 0 && !f[0].isEmpty()) search.setText(f[0]); }   // the filters as they were left (as CCN UE)
    groupBy.addActionListener(e -> { rebuild(); saveFilters(); }); notReadyToo.addActionListener(e -> { rebuild(); saveFilters(); });
    JPanel bp = new JPanel(new BorderLayout(4, 0)); bp.setOpaque(false); bp.add(new JLabel(I18n.t("ui.browser.bal")), BorderLayout.WEST); bp.add(balanceFilter);
    balanceFilter.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.balTip", ccmue.engine.Balance.MIN_GAMES)));
    balanceFilter.addActionListener(e -> { rebuild(); saveFilters(); });
    JPanel lp = new JPanel(new BorderLayout(4, 0)); lp.setOpaque(false); lp.add(new JLabel(I18n.t("ui.browser.len")), BorderLayout.WEST); lp.add(lengthFilter);
    lengthFilter.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.lenTip")));
    lengthFilter.addActionListener(e -> { rebuild(); saveFilters(); });
    search.addFocusListener(new java.awt.event.FocusAdapter() { @Override public void focusLost(java.awt.event.FocusEvent e) { saveFilters(); } });
    JPanel tops = new JPanel(new GridLayout(5, 1, 0, 3)); tops.setOpaque(false); tops.add(sp); tops.add(gp); tops.add(bp); tops.add(lp); tops.add(notReadyToo);
    left.add(tops, BorderLayout.NORTH);
    tree.setRootVisible(false); tree.setShowsRootHandles(true);
    tree.addTreeSelectionListener(e -> {
      Object o = e.getPath().getLastPathComponent();
      Object u = o instanceof DefaultMutableTreeNode ? ((DefaultMutableTreeNode) o).getUserObject() : null;
      if (u instanceof Item) select((Item) u);
      else if (u instanceof TourLink) SwingUtilities.invokeLater(() -> showTournament(((TourLink) u).t));
    });
    tree.addMouseListener(new java.awt.event.MouseAdapter() {
      @Override public void mouseClicked(java.awt.event.MouseEvent e) { if (e.getClickCount() == 2 && selected != null && start.isEnabled()) start.doClick(); }
    });
    // the list's rows as every UE module shows them (core BrowserLook.RowRenderer): code, name (wrapped), year;
    // community scenarios marked ✎, those not yet rules-complete grey and marked ⚠
    tree.setCellRenderer(new ccue.ui.BrowserLook.RowRenderer(u -> u instanceof Item ? ((Item) u).row() : null));
    tree.setBackground(ccue.ui.BrowserLook.PAPER);
    JScrollPane ts = new JScrollPane(tree, ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER); ts.setPreferredSize(new Dimension(400, 420));
    // rows are measured at the list's width: measure them again when it changes, so a name wraps rather than being cut
    ts.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() { @Override public void componentResized(java.awt.event.ComponentEvent e) { tree.setRowHeight(1); tree.setRowHeight(0); } });
    left.add(ts);
    count.setFont(count.getFont().deriveFont(11f)); left.add(count, BorderLayout.SOUTH);
    add(left, BorderLayout.WEST);

    JPanel right = new JPanel(new BorderLayout(6, 6)); right.setOpaque(false);
    details.setVerticalAlignment(SwingConstants.TOP);
    JScrollPane ds = new JScrollPane(details); ds.setBorder(null); ds.getViewport().setOpaque(false); ds.setOpaque(false);
    JPanel top = new JPanel(new BorderLayout(0, 4)); top.setOpaque(false); top.add(mapArea()); top.add(guideBar(), BorderLayout.SOUTH);
    JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, ds);
    split.setResizeWeight(0.65); split.setOneTouchExpandable(true); split.setBorder(null); split.setOpaque(false); split.setDividerSize(8);
    right.add(split, BorderLayout.CENTER);
    tourBar.setOpaque(false); tourBar.setVisible(false);
    tourBar.add(tourWho); tourBar.add(tourAct); tourBar.add(signupButton);
    tourBar.add(new JLabel(I18n.t("ui.tourn.game"))); tourBar.add(tourGame);
    tourBar.add(tourCopy); tourBar.add(tourCheck); tourBar.add(tourPage);
    tourPage.setToolTipText(I18n.t("ui.tourn.mainPageTip"));
    tourPage.addActionListener(e -> { String u = tourItem == null ? null : tourItem.t.mainPage(); if (u != null) Tournaments.browse.accept(u); });
    tourAct.addActionListener(e -> { if (tourActRun != null) tourActRun.run(); });
    tourCopy.addActionListener(e -> { if (tourCopyRun != null) tourCopyRun.run(); });
    tourCheck.setToolTipText(I18n.t("ui.tourn.checkTip"));
    tourCheck.addActionListener(e -> { if (tourItem != null) checkTournament(tourItem.t); });
    signupButton.setToolTipText(I18n.t("ui.tourn.signupTip"));
    signupButton.addActionListener(e -> { if (tourItem != null && tourItem.t.signup != null) Tournaments.browse.accept(tourItem.t.signup); });
    tourGame.addActionListener(e -> { if (!tourFilling && tourItem != null) select(tourItem); });
    right.add(tourBar, BorderLayout.NORTH);
    online.addActionListener(e -> { String u = pageUrl(); if (u != null) try { Desktop.getDesktop().browse(new java.net.URI(u)); } catch (Exception ex) { } });
    JButton notes = new ccue.ui.ReadableButton(I18n.t("ui.panel.battleNotes"));
    notes.addActionListener(e -> { if (selected == null) return; JEditorPane ep = BattleNotes.pane(selected, null); JScrollPane s = new JScrollPane(ep); s.setPreferredSize(new Dimension(620, 640)); JOptionPane.showMessageDialog(this, s, I18n.t("ui.panel.battleNotes"), JOptionPane.PLAIN_MESSAGE); });
    JPanel ob = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0)); ob.setOpaque(false); ob.add(notes); ob.add(online);
    if (openFile != null) { JButton of = new ccue.ui.ReadableButton(I18n.t("ui.browser.openFile")); of.addActionListener(e -> openFile.run()); ob.add(of); }   // as CCN UE
    if (joinGame != null) { JButton jg = new ccue.ui.ReadableButton(I18n.t("ui.browser.joinGame")); jg.addActionListener(e -> joinGame.run()); ob.add(jg); }
    if (onNewScenario != null) {   // New scenario… (Full module only; core standards, as CCN and CCA UE): an empty battlefield or a copy of the one chosen
      JButton ns = new ccue.ui.ReadableButton(I18n.t("ui.browser.newScenario")); ns.setToolTipText(I18n.t("ui.browser.newScenarioTip"));
      ns.addActionListener(e -> newScenario()); ob.add(ns);
    }
    right.add(ob, BorderLayout.SOUTH);
    add(right, BorderLayout.CENTER);

    JPanel bottom = new JPanel(new BorderLayout(8, 0)); bottom.setOpaque(false);
    JPanel sides = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); sides.setOpaque(false);
    sides.add(new JLabel(I18n.t("ui.browser.playAs")));
    taken.addAll(takenSides);
    String[] sideOrder = { TOP, BOTTOM, RANDOM, SOLO, OBSERVER };
    for (String sd : sideOrder) {
      JRadioButton rb = new ccue.ui.BrowserLook.Segment(sideText(sd, null), sd.equals(sideOrder[0]), sd.equals(sideOrder[sideOrder.length - 1]), ccue.ui.BrowserLook.PICK);
      if (takenSides.contains(sd)) { rb.setEnabled(false); rb.setToolTipText(I18n.t("ui.browser.taken")); }
      if (RANDOM.equals(sd)) { boolean free = !takenSides.contains(TOP) || !takenSides.contains(BOTTOM); rb.setEnabled(free); rb.setToolTipText(I18n.t(free ? "ui.browser.side.randomTip" : "ui.browser.taken")); }
      sideGroup.add(rb); sideButtons.put(sd, rb); sides.add(rb);
    }
    JRadioButton cur = sideButtons.get(currentSide == null ? SOLO : currentSide);
    (cur != null && cur.isEnabled() ? cur : sideButtons.get(SOLO)).setSelected(true);
    moduleVersion = version;
    if (ccue.seat.SeatPlayers.available()) {
      opponent.addItem(I18n.t("ui.browser.opponent.person"));
      for (String l : ccue.seat.SeatPlayers.levels()) { opponentLevels.add(l); opponent.addItem(I18n.t("ui.ai.level." + l)); }
      opponent.setToolTipText("<html><body style='width:340px'>" + I18n.t("ui.browser.opponentTip") + "</body></html>");
      sides.add(new JLabel(I18n.t("ui.browser.opponent"))); sides.add(opponent);
      for (JRadioButton rb : sideButtons.values()) rb.addActionListener(e -> opponentEnable());
      opponentEnable();
    }
    soloSystem.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.solo.tip"))); soloLabel.setToolTipText(soloSystem.getToolTipText());
    soloSystem.setSelectedIndex(Math.max(0, Arrays.asList(SOLO_SYSTEMS).indexOf(ViewOptions.soloSystem())));
    soloSystem.addActionListener(e -> ViewOptions.setSoloSystem(SOLO_SYSTEMS[Math.max(0, soloSystem.getSelectedIndex())], true));
    sides.add(soloLabel); sides.add(soloSystem);
    for (JRadioButton rb : sideButtons.values()) rb.addActionListener(e -> soloEnable());
    opponent.addActionListener(e -> soloEnable());
    soloEnable();
    JPanel opts = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); opts.setOpaque(false);
    opts.add(new JLabel(I18n.t("ui.browser.options")));
    secureDice.setOpaque(false); secureDice.setEnabled(Fair.serviceAvailable());
    secureDice.setToolTipText("<html><body style='width:340px'>" + I18n.t(Fair.serviceAvailable() ? "ui.fairplay.onlineTip" : "ui.browser.secureDiceOff")   /* what the choice does only; what is kept stays in the privacy notice (core v0.159.1) */ + "</body></html>");
    opts.add(secureDice);
    if (hiddenHandsOffered) {
      hiddenHands.setOpaque(false); hiddenHands.setToolTipText("<html><body style='width:340px'>" + I18n.t("ui.browser.hiddenHandsTip") + "</body></html>");
      hiddenHands.setEnabled(secureDice.isSelected() && secureDice.isEnabled());
      secureDice.addActionListener(e -> hiddenHands.setEnabled(secureDice.isSelected() && secureDice.isEnabled()));
      opts.add(hiddenHands);
    }
    turnBased.setOpaque(false);
    turnBased.setToolTipText("<html><body style='width:340px'>" + I18n.t("ui.browser.turnBasedTip") + "</body></html>");
    for (JRadioButton rb : sideButtons.values()) rb.addActionListener(e -> turnBasedEnable());
    opponent.addActionListener(e -> turnBasedEnable());
    ButtonGroup wg = new ButtonGroup(); wg.add(whereHere); wg.add(whereOnline); wg.add(whereTurn); whereHere.setSelected(true);
    whereHere.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.where.HERETip")));
    JPanel whereRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); whereRow.setOpaque(false);
    JLabel wl = new JLabel(I18n.t("ui.browser.where") + "  "); wl.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.where.tip"))); whereRow.add(wl);
    whereRow.add(whereHere); whereRow.add(whereOnline); whereRow.add(whereTurn);
    turnBasedEnable();
    touchMove.setOpaque(false); touchMove.setToolTipText("<html><body style='width:340px'>" + I18n.t("ui.browser.touchMoveTip") + "</body></html>");
    opts.add(touchMove);
    competitive.setOpaque(false); competitive.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.competitiveTip")));
    competitive.addActionListener(e -> competitiveView());
    opts.add(competitive);
    playManual.setOpaque(false); playManual.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.playManualTip")));
    secureDice.addActionListener(e -> competitiveView());
    opts.add(playManual);
    confirmRolls.setOpaque(false); confirmRolls.setToolTipText(ccue.ui.Tip.wrap(I18n.t("ui.browser.confirmRollsTip")));
    opponent.addActionListener(e -> confirmRolls.setEnabled(opponent.getItemCount() == 0 || opponent.getSelectedIndex() <= 0));
    opts.add(confirmRolls);
    lockNote.setForeground(new Color(0x6b4a12)); lockNote.setVisible(false); opts.add(lockNote);
    JPanel mid = new JPanel(new GridLayout(3, 1)); mid.setOpaque(false); mid.add(sides); mid.add(whereRow); mid.add(opts);
    bottom.add(mid, BorderLayout.CENTER);
    start.setFont(start.getFont().deriveFont(Font.BOLD, 14f));
    start.addActionListener(e -> {
      if (ccue.ui.FrontDoor.suppressed(start)) return;
      if (selected == null || !selected.ready()) return;
      String side = SOLO;
      for (Map.Entry<String, JRadioButton> en : sideButtons.entrySet()) if (en.getValue().isSelected()) side = en.getKey();
      if (RANDOM.equals(side)) {   // drawn now, from the sides still free; the side drawn is selected, so the options follow it
        List<String> free = new ArrayList<>(); for (String sd : new String[] { TOP, BOTTOM }) { JRadioButton rb = sideButtons.get(sd); if (rb != null && rb.isEnabled()) free.add(sd); }
        side = ccue.engine.PlayFlow.randomSide(free, OBSERVER, new java.security.SecureRandom());
        JRadioButton rb = sideButtons.get(side); if (rb != null) rb.setSelected(true);
      }
      if (mayStart != null && !mayStart.test(selected)) return;   // GMT's boxes (the module's lock or its question)
      onStart.accept(selected.code, side);
    });
    bottom.add(start, BorderLayout.EAST);
    add(bottom, BorderLayout.SOUTH);
    rebuild();
    // the battlefield's own window comes back with the chooser when the player wanted it (core BattlefieldWindow)
    addHierarchyListener(e -> { if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) SwingUtilities.invokeLater(this::battleWindow); });
  }

  /** GMT's printed set-up map of a battle (cut from the rule books, art-gmt gmt_sheet_<code>.jpg), or null: Core Game and the Crusades only. */
  static BufferedImage gmtSheet(Scenario s) {
    if (s == null || !(s.collection.startsWith("Core Game") || s.collection.startsWith("Expansion #1"))) return null;
    return Art.get("gmt_sheet_" + s.code + ".jpg");
  }
  /** The printed sheet is shown in the map's place (for a battle that has one). */
  boolean sheetShown() { return sheetView && gmtSheet(selected) != null; }
  BufferedImage previewImage(Scenario s) {
    if (sheetView) { BufferedImage g = gmtSheet(s); if (g != null) return g; }   // GMT's map stays as printed: no swap, tilt or terrain only
    boolean only = terrainOnly, f = flipView, t = tiltView;
    return previews.computeIfAbsent(s.code + "|" + s.name + "|" + only + "|" + f + "|" + t, k -> {
      Scenario sc = Scenario.parse(s.source);
      if (only) { sc.units.clear(); sc.leaders.clear(); }   // Terrain only: the battlefield without its pieces (as Ancients and Napoleonics)
      return BoardCanvas.preview(new Game(sc), 1600, f, t);
    });
  }
  // ------------------------------------------------------------------ the map's switches (core MapButtons, as CCN UE)
  /** Terrain only, the other side's view, tilted: kept while the browser is open (as Ancients and Napoleonics). */
  boolean terrainOnly, flipView, tiltView;
  /** GMT view: the printed set-up map in place of the painted battlefield (kept while the browser is open, as CCN UE). */
  boolean sheetView;
  /** The Game pieces list shown in the map's place. */
  boolean listOn;
  final ccue.ui.PiecesList pieces = new ccue.ui.PiecesList();
  final JScrollPane piecesScroll = new JScrollPane(pieces, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
  final CardLayout mapCards = new CardLayout();
  final JPanel mapCardsPane = new JPanel(mapCards);
  /** The tour's hexes now lit (board hexes; drawn on whichever view is shown). */
  Collection<Board.Hex> litHexes = Collections.emptyList();
  ccue.ui.MapButtons mapButtons, winButtons;
  /** The battlefield's own window (core BattlefieldWindow): a second, full-size preview, carried on into the game. */
  FitImage bigPreview; JPanel bigPane;

  /** The map with its zoom buttons and, under them, the switches; the Game pieces list takes the map's place. */
  JComponent mapArea() {
    piecesScroll.setBorder(BorderFactory.createLineBorder(new Color(0x8c7a52))); piecesScroll.getVerticalScrollBar().setUnitIncrement(24);
    piecesScroll.getViewport().setBackground(ccue.ui.PiecesList.PAPER);
    mapCardsPane.setOpaque(false); mapCardsPane.add(preview, "map"); mapCardsPane.add(piecesScroll, "list");
    mapButtons = mapButtons(false);
    JPanel area = new JPanel(null) {
      @Override public void doLayout() {
        mapCardsPane.setBounds(0, 0, getWidth() - (listOn ? ccue.ui.MapButtons.W + 10 : 0), getHeight());
        mapButtons.setBounds(getWidth() - ccue.ui.MapButtons.W - 6, ccue.ui.MapButtons.TOP, ccue.ui.MapButtons.W + 1, mapButtons.height());
      }
      @Override public Dimension getPreferredSize() { return preview.getPreferredSize(); }
      @Override public Dimension getMinimumSize() { return preview.getMinimumSize(); }
      @Override public boolean isOptimizedDrawingEnabled() { return false; }
    };
    area.setOpaque(false); area.add(mapButtons); area.add(mapCardsPane);
    return area;
  }
  ccue.ui.MapButtons mapButtons(boolean detached) {
    ccue.ui.MapButtons.Kind[] kinds = detached
        ? new ccue.ui.MapButtons.Kind[] { ccue.ui.MapButtons.Kind.SWAP, ccue.ui.MapButtons.Kind.VIEW, ccue.ui.MapButtons.Kind.TILT, ccue.ui.MapButtons.Kind.TERRAIN_ONLY, ccue.ui.MapButtons.Kind.WINDOW }
        : new ccue.ui.MapButtons.Kind[] { ccue.ui.MapButtons.Kind.SWAP, ccue.ui.MapButtons.Kind.VIEW, ccue.ui.MapButtons.Kind.TILT, ccue.ui.MapButtons.Kind.TERRAIN_ONLY, ccue.ui.MapButtons.Kind.LIST, ccue.ui.MapButtons.Kind.SAVE_LIST, ccue.ui.MapButtons.Kind.WINDOW };
    return new ccue.ui.MapButtons(new ccue.ui.MapButtons.Host() {
      boolean listShown() { return listOn && !detached; }
      @Override public void press(ccue.ui.MapButtons.Kind k) {
        switch (k) {
          case VIEW: if (gmtSheet(selected) != null) { sheetView = !sheetShown(); refreshMap(); } break;
          case SWAP: if (!sheetShown()) { flipView = !flipView; refreshMap(); } break;
          case TILT: if (!sheetShown()) { tiltView = !tiltView; refreshMap(); } break;
          case TERRAIN_ONLY: if (!sheetShown()) { terrainOnly = !terrainOnly; refreshMap(); } break;
          case LIST: setList(!listOn); break;
          case SAVE_LIST: savePieces(); break;
          case WINDOW: toggleBattlefield(); break;
          default:
        }
      }
      @Override public boolean enabled(ccue.ui.MapButtons.Kind k) {   // greyed where a press would do nothing
        if (selected == null) return k == ccue.ui.MapButtons.Kind.WINDOW;
        if (k == ccue.ui.MapButtons.Kind.VIEW) return !listShown() && gmtSheet(selected) != null;   // only battles with a printed GMT map
        if (listShown()) return k != ccue.ui.MapButtons.Kind.TERRAIN_ONLY && k != ccue.ui.MapButtons.Kind.SWAP && k != ccue.ui.MapButtons.Kind.TILT;
        if (sheetShown() && (k == ccue.ui.MapButtons.Kind.SWAP || k == ccue.ui.MapButtons.Kind.TILT || k == ccue.ui.MapButtons.Kind.TERRAIN_ONLY)) return false;   // the sheet stays as printed
        return k != ccue.ui.MapButtons.Kind.SAVE_LIST;
      }
      @Override public boolean on(ccue.ui.MapButtons.Kind k) { return k == ccue.ui.MapButtons.Kind.LIST && listShown() || k == ccue.ui.MapButtons.Kind.TILT && tiltView && !listShown() && !sheetShown(); }
      @Override public String tip(ccue.ui.MapButtons.Kind k) {
        switch (k) {
          case VIEW: return I18n.t(gmtSheet(selected) == null ? "ui.browser.btn.noGmt" : sheetShown() ? "ui.browser.btn.toVassal" : "ui.browser.btn.toGmt");
          case SWAP: return I18n.t(sheetShown() && !listShown() ? "ui.browser.btn.swapGmt" : "ui.browser.btn.swap");
          case TILT: return I18n.t(listShown() ? "ui.browser.btn.tiltOff" : tiltView ? "ui.browser.btn.flat" : "ui.browser.btn.tilt");
          case TERRAIN_ONLY: return I18n.t(terrainOnly ? "ui.browser.btn.showPieces" : "ui.browser.btn.terrainOnly");
          case LIST: return I18n.t(listOn ? "ui.browser.btn.listOff" : "ui.browser.btn.listOn");
          case SAVE_LIST: return I18n.t(listOn ? "ui.browser.btn.savePieces" : "ui.browser.btn.savePiecesOff");
          case WINDOW: return I18n.t(ccue.ui.BattlefieldWindow.isOpen() ? "ui.battleWin.backTip" : "ui.battleWin.openTip");
          default: return null;
        }
      }
      @Override public boolean sheetShown() { return ScenarioBrowser.this.sheetShown(); }
      @Override public BufferedImage vassalLogo() { return ScenarioBrowser.vassalLogo(); }
      @Override public boolean terrainOnly() { return terrainOnly; }
      @Override public boolean tilted() { return tiltView; }
      @Override public boolean windowOpen() { return ccue.ui.BattlefieldWindow.isOpen(); }
    }, kinds);
  }
  static BufferedImage vassalLogo; static boolean vassalLogoTried;
  /** Vassal's own logo for the VIEW button (as CCN UE), or null (core then draws a "V"). */
  static BufferedImage vassalLogo() {
    if (!vassalLogoTried) { vassalLogoTried = true; try { java.net.URL u = ScenarioBrowser.class.getClassLoader().getResource("images/VASSAL-256x256.png"); if (u != null) vassalLogo = javax.imageio.ImageIO.read(u); } catch (Exception e) { vassalLogo = null; } }
    return vassalLogo;
  }
  /** The map drawn again for the switches (both the chooser's and the battlefield window's), the tour's hexes kept lit. */
  void refreshMap() {
    if (selected == null) return;
    BufferedImage im = previewImage(selected);
    preview.replaceImage(im); if (bigPreview != null) bigPreview.replaceImage(im);
    relight(); buttonsRepaint();
  }
  void relight() {
    BufferedImage im = preview.im;
    List<Shape> l = litHexes.isEmpty() || im == null || guideGame == null || sheetShown() ? Collections.<Shape>emptyList() : BoardCanvas.previewHexes(guideGame, im.getWidth(), litHexes, flipView, tiltView);
    preview.lit = l; preview.repaint();
    if (bigPreview != null) { bigPreview.lit = l; bigPreview.repaint(); }
  }
  void buttonsRepaint() { if (mapButtons != null) mapButtons.repaint(); if (winButtons != null) winButtons.repaint(); }
  void setList(boolean on) {
    listOn = on;
    if (on && selected != null) fillPieces(selected);
    mapCards.show(mapCardsPane, on ? "list" : "map");
    if (mapCardsPane.getParent() != null) mapCardsPane.getParent().doLayout();
    buttonsRepaint(); revalidate(); repaint();
  }
  Game piecesGame;
  void fillPieces(Scenario s) {
    try { piecesGame = new Game(Scenario.parse(s.source)); } catch (RuntimeException ex) { piecesGame = null; }
    BrowserPieces.fill(pieces, piecesGame);
    pieces.changed();
  }
  void savePieces() {
    if (!listOn || piecesGame == null) return;
    BrowserPieces.save(this, piecesGame, pieces);
  }
  /** The battlefield in its own window (core BattlefieldWindow, as CCN UE), or back; the game that starts carries on there. */
  void toggleBattlefield() {
    if (ccue.ui.BattlefieldWindow.isOpen()) { ccue.ui.BattlefieldWindow.close(true); buttonsRepaint(); return; }
    ccue.ui.BattlefieldWindow.setWanted(true); battleWindow();
  }
  void battleWindow() {
    if (!ccue.ui.BattlefieldWindow.wanted() || !isShowing()) return;
    if (bigPane == null) {
      bigPreview = new FitImage(); winButtons = mapButtons(true);
      bigPane = new JPanel(null) {
        @Override public void doLayout() { bigPreview.setBounds(0, 0, getWidth(), getHeight()); winButtons.setBounds(getWidth() - ccue.ui.MapButtons.W - 6, ccue.ui.MapButtons.TOP, ccue.ui.MapButtons.W + 1, winButtons.height()); }
        @Override public boolean isOptimizedDrawingEnabled() { return false; }
      };
      bigPane.setBackground(new Color(0x23222a)); bigPane.add(winButtons); bigPane.add(bigPreview);
    }
    if (preview.im != null) { bigPreview.setImage(preview.im); bigPreview.lit = preview.lit; }
    String n = selected == null ? "CCM UE" : name(selected);
    ccue.ui.BattlefieldWindow.show(SwingUtilities.getWindowAncestor(this), bigPane, n, this::buttonsRepaint);
    buttonsRepaint();
  }

  static final class Item {
    final Scenario s; final String round; final Schedule t; final Schedule.Round r;
    Item(Scenario s) { this(s, null, null, null); }
    /** A scenario listed under a tournament, with its round ("Round 1", "Final"…). */
    Item(Scenario s, String round, Schedule t, Schedule.Round r) { this.s = s; this.round = round; this.t = t; this.r = r; }
    String shown() { return round == null ? name(s) : round + " · " + name(s); }
    @Override public String toString() { return (s.code.isEmpty() ? "" : s.code + " – ") + shown() + (s.date.isEmpty() ? "" : " (" + date(s) + ")") + (s.ready() ? "" : "  ⚠"); }
    ccue.ui.BrowserLook.Row row() {
      return new ccue.ui.BrowserLook.Row() {
        public String code() { return s.code.length() > 6 ? "" : s.code; }
        public String name() { return shown(); }
        public String year() { int y = Scenarios.year(s); return y == 0 ? "" : y < 0 ? Scenarios.yearText(y) : String.valueOf(y); }
        public boolean community() { return designer(s) != null; }
        public boolean ready() { return s.ready(); }
      };
    }
  }

  void rebuild() {
    String q = search.getText().trim().toLowerCase(Locale.ROOT);
    DefaultMutableTreeNode root = new DefaultMutableTreeNode(I18n.t("ui.browser.scenarios"));
    Map<String, DefaultMutableTreeNode> groups = new LinkedHashMap<>();
    DefaultMutableTreeNode first = null, keep = null;
    List<Scenario> sorted = new ArrayList<>(all);
    int by = groupBy.getSelectedIndex();
    sorted.sort(Comparator.comparing((Scenario s) -> groupKey(s, by)).thenComparing(s -> by == 2 ? String.format("%06d", Scenarios.year(s) + 10000) : s.code));
    int shown = 0, ready = 0;
    for (Scenario s : all) if (s.ready()) ready++;
    // By tournament (core standard, Mark 30 Dec 2026): each tournament a heading, its rounds' battles in round order;
    // a battle may come up in several tournaments and rounds, and keeps its own place under the other groupings
    if (by == ccue.ui.ScenarioGroups.BY_TOURNAMENT) for (Schedule t : Tournaments.schedules()) {
      DefaultMutableTreeNode tn = null;
      for (Schedule.Round r : t.rounds) {
        Scenario s = null; for (Scenario x : all) if (x.code.equals(r.scenario)) s = x;
        if (s == null || (!s.ready() && !notReadyToo.isSelected())) continue;
        String round = Tournaments.roundLabel(r.id);
        String hay = (round + " " + s.code + " " + s.name + " " + name(s) + " " + t.name + " " + t.id + " " + s.collection).toLowerCase(Locale.ROOT);
        if (!q.isEmpty() && !hay.contains(q)) continue;
        if (tn == null) { tn = new DefaultMutableTreeNode(t.name + "  " + I18n.t("ui.tourn." + t.tag(Tournaments.today.get()) + "Tag")); root.add(tn); }
        Item it = new Item(s, round, t, r);
        DefaultMutableTreeNode leaf = new DefaultMutableTreeNode(it);
        tn.add(leaf);
        if (first == null) first = leaf;
        if (tourItem != null && keep == null && tourItem.t.id.equals(t.id) && tourItem.r.id.equals(r.id)) keep = leaf;
      }
    }
    // under the other groupings, a line for each tournament the player is in or can sign up for, which opens it under
    // Group by › Tournament (the tournaments no longer head the Game box list)
    if (by != ccue.ui.ScenarioGroups.BY_TOURNAMENT && q.isEmpty()) for (Schedule t : Tournaments.schedules()) {
      Tournaments.Who w = Tournaments.who(t);
      if (w == Tournaments.Who.PLAYER || w == Tournaments.Who.PENDING || w == Tournaments.Who.NEED_PROOF || Tournaments.signupOpen(t)) root.add(new DefaultMutableTreeNode(new TourLink(t), false));
    }
    for (Scenario s : sorted) {
      if (by == ccue.ui.ScenarioGroups.BY_TOURNAMENT) break;
      if (!s.ready() && !notReadyToo.isSelected()) continue;
      if (balanceFilter.getSelectedIndex() > 0 && Scenarios.balance(s).ordinal() + 1 != balanceFilter.getSelectedIndex()) continue;
      if (lengthFilter.getSelectedIndex() > 0 && length(s) != lengthFilter.getSelectedIndex()) continue;
      String hay = (s.code + " " + s.name + " " + name(s) + " " + s.date + " " + s.commander.values() + " " + s.collection + " " + s.sideName.values() + " " + String.join(" ", s.specialRules)).toLowerCase(Locale.ROOT);
      if (!q.isEmpty() && !hay.contains(q)) continue;
      DefaultMutableTreeNode g = groups.computeIfAbsent(groupKey(s, by), k -> { DefaultMutableTreeNode n = new DefaultMutableTreeNode(groupLabel(k, by)); root.add(n); return n; });
      DefaultMutableTreeNode leaf = new DefaultMutableTreeNode(new Item(s));
      g.add(leaf); shown++;
      if (first == null) first = leaf;
      if (selected != null && tourItem == null && s.source.equals(selected.source)) keep = leaf;
    }
    count.setText(I18n.t("ui.browser.count", shown, ready, all.size()));
    tree.setModel(new DefaultTreeModel(root));
    if (by == ccue.ui.ScenarioGroups.BY_TOURNAMENT) count.setText(I18n.t("ui.browser.count", tourCount(root), ready, all.size()));
    for (int i = 0; i < tree.getRowCount(); i++) if (by == 0 || by == ccue.ui.ScenarioGroups.BY_TOURNAMENT || i < 400) tree.expandRow(i);
    DefaultMutableTreeNode pick = keep != null ? keep : first;
    if (pick != null) { tree.setSelectionPath(new TreePath(pick.getPath())); if (pick == first) tree.scrollRowToVisible(0); else tree.scrollPathToVisible(new TreePath(pick.getPath())); }
    else { selected = null; preview.setImage(null); details.setText("<html>" + I18n.t("ui.browser.noMatch") + "</html>"); ccue.ui.FrontDoor.available(start, false, I18n.t("ui.browser.noMatch")); }
  }

  /** A line under the other groupings that opens a tournament under Group by › Tournament. */
  static final class TourLink {
    final Schedule t; TourLink(Schedule t) { this.t = t; }
    @Override public String toString() { return "\uD83C\uDFC6 " + I18n.t("ui.tourn.goto", t.name); }
  }
  /** Switches to Group by › Tournament and selects the player's round there (else the tournament's first round). */
  void showTournament(Schedule t) {
    groupBy.setSelectedIndex(ccue.ui.ScenarioGroups.BY_TOURNAMENT);
    javax.swing.tree.TreeModel m = tree.getModel(); Object root = m.getRoot();
    DefaultMutableTreeNode pick = null;
    for (int i = 0; i < m.getChildCount(root); i++) {
      DefaultMutableTreeNode tn = (DefaultMutableTreeNode) m.getChild(root, i);
      for (int j = 0; j < tn.getChildCount(); j++) {
        Object u = ((DefaultMutableTreeNode) tn.getChildAt(j)).getUserObject();
        if (!(u instanceof Item) || ((Item) u).t != null && !((Item) u).t.id.equals(t.id)) break;
        Item it = (Item) u;
        if (pick == null) pick = (DefaultMutableTreeNode) tn.getChildAt(j);
        String me = Tournaments.me(t);
        if (me != null && !it.r.training && !t.slots(it.r, me).isEmpty() && t.result(t.slots(it.r, me).get(0)) == null) { pick = (DefaultMutableTreeNode) tn.getChildAt(j); break; }
      }
      if (pick != null) break;
    }
    if (pick != null) { tree.setSelectionPath(new TreePath(pick.getPath())); tree.scrollPathToVisible(new TreePath(pick.getPath())); }
  }
  static int tourCount(DefaultMutableTreeNode root) { int n = 0; for (int i = 0; i < root.getChildCount(); i++) n += root.getChildAt(i).getChildCount(); return n; }
  /** The groups in every UE module's order (core ScenarioGroups): Base Game, then the expansions in box order, then the
   *  community collections under their names (✎). */
  static final ccue.ui.ScenarioGroups GROUPS = new ccue.ui.ScenarioGroups("Base Game", "Expansion #1");
  /** A community scenario's heading: its collection without "Community: " (Byzantine Battles, Norse Invasions…). */
  static String designer(Scenario s) {
    String c = s.collection == null ? "" : s.collection.trim();
    if (!c.toLowerCase(Locale.ROOT).startsWith("community")) return null;
    return c.toLowerCase(Locale.ROOT).startsWith("community:") ? c.substring(10).trim() : I18n.t("ui.browser.communityOther");
  }
  /** Sort/group key for a scenario under the chosen grouping. */
  static String groupKey(Scenario s, int by) {
    switch (by) {
      case 1: { List<String> a = new ArrayList<>(); for (Side sd : Side.values()) a.add(army(s, sd)); Collections.sort(a); return String.join(I18n.t("ui.browser.versus"), a); }
      case 2: return ccue.ui.ScenarioGroups.yearKey(Scenarios.year(s));
      default: return GROUPS.boxKey(s.collection, designer(s), ccmue.engine.ScenarioWriter.saved(s) ? I18n.t("ui.browser.myScenarios") : null);   // the player's own (Save scenario), last
    }
  }
  static String groupLabel(String k, int by) {
    if (by == 0) return ccue.ui.ScenarioGroups.label(k);
    if (by == 2) return k.equals("~") ? I18n.t("ui.browser.other") : I18n.t("ui.browser.century", ccue.ui.ScenarioGroups.yearLabel(k, Scenarios::yearText, ""));
    return k;
  }

  /** A row of the list: a scenario, or a tournament round with its This round panel and the tournament's settings. */
  void select(Item it) {
    if (tourItem == null || it.t != tourItem.t) tourCopy.setText(" ");
    tourItem = it.t == null ? null : it;
    select(it.s);
  }
  boolean locked() { return slot() != null; }
  /** The scenario page button's address: a tournament round's own page, else the battle's page (core Round.page). */
  String pageUrl() {
    if (tourItem != null && tourItem.r.page != null) return tourItem.r.page;
    return selected == null ? null : BattleNotes.scenarioUrl(selected);
  }
  /** The game this player plays in the selected tournament round, or null (not a tournament round, not playing, no pairing). */
  Schedule.Slot slot() {
    if (tourItem == null || tourItem.r.training) return null;
    String me = Tournaments.me(tourItem.t);
    if (me == null) return null;
    List<Schedule.Slot> sl = tourItem.t.slots(tourItem.r, me);
    if (sl.isEmpty()) return null;
    int g = Math.max(0, Math.min(sl.size() - 1, tourGame.getSelectedIndex()));
    return sl.get(g);
  }
  /** The tournament's settings on the bottom row, locked (padlock note); or the free choice again. */
  /** What the selected round presets for this player's game (core Schedule.locks), or null outside a tournament game. */
  Schedule.Locks locks() { Schedule.Slot sl = slot(); return sl == null ? null : tourItem.t.locks(tourItem.r, sl); }
  /** TRUE / FALSE when the tournament presets this setting for the player's game, null when it is theirs to choose. */
  Boolean preset(String key) { Schedule.Locks l = locks(); return l == null ? null : l.value(key); }
  /** The settings a schedule may preset (core Schedule.Locks keys), as this browser's tick boxes. */
  Map<String, JCheckBox> presettable() {
    Map<String, JCheckBox> m = new LinkedHashMap<>();
    m.put(Schedule.SECURE_DICE, secureDice); m.put(Game.TOUCH_MOVE, touchMove); m.put(Game.COMPETITIVE, competitive);
    m.put(Game.CONFIRM_ROLLS, confirmRolls); m.put(PLAY_MANUAL, playManual); if (hiddenHandsOffered) m.put(HIDDEN_HANDS, hiddenHands);
    return m;
  }
  /** Schedule key for hidden hands (the game option is NO_HIDDEN_HANDS when they are off). */
  public static final String HIDDEN_HANDS = "HIDDEN_HANDS";
  final Set<JCheckBox> tourLocked = new HashSet<>();
  /** The tournament's settings on the bottom row: exactly what the round presets is locked (padlock note), the rest stays the player's. */
  void applyLock(Scenario s) {
    Schedule.Slot sl = slot();
    for (JCheckBox b : tourLocked) { b.setEnabled(true); b.setToolTipText(null); }
    tourLocked.clear();
    for (Map.Entry<String, JRadioButton> e : sideButtons.entrySet()) {
      String k = e.getKey(); JRadioButton rb = e.getValue();
      boolean ok;
      if (RANDOM.equals(k)) ok = (sl == null || sl.side == null) && (!taken.contains(TOP) || !taken.contains(BOTTOM));
      else if (sl == null) ok = !taken.contains(k);
      else if (sl.side == null) ok = (TOP.equals(k) || BOTTOM.equals(k)) && !taken.contains(k);
      else ok = k.equals(Schedule.TOP.equals(sl.side) ? TOP : BOTTOM);
      rb.setEnabled(ok);
      rb.setToolTipText(ok ? null : I18n.t(sl == null ? "ui.browser.taken" : "ui.tourn.lockedSide"));
    }
    if (sl != null) {
      String want = sl.side == null ? null : Schedule.TOP.equals(sl.side) ? TOP : BOTTOM;
      JRadioButton w = want == null ? null : sideButtons.get(want);
      if (w != null) w.setSelected(true);
      else if (!sideButtons.get(TOP).isSelected() && !sideButtons.get(BOTTOM).isSelected()) sideButtons.get(sideButtons.get(TOP).isEnabled() ? TOP : BOTTOM).setSelected(true);
      if (opponent.getItemCount() > 0) { opponent.setSelectedIndex(0); opponent.setEnabled(false); }
      lockNote.setText("\uD83D\uDD12 " + I18n.t(locks().all() ? "ui.tourn.lockedAll" : "ui.tourn.locked", tourItem.t.id, tourItem.round));
      lockNote.setVisible(true);
      if (Boolean.TRUE.equals(preset(Schedule.SECURE_DICE)) && !Fair.serviceAvailable()) ccue.ui.FrontDoor.available(start, false, I18n.t("ui.tourn.needsDice"));
    } else {
      lockNote.setVisible(false);
      if (!opponentLevels.isEmpty()) opponentEnable();
    }
    if (Boolean.TRUE.equals(preset(Game.COMPETITIVE))) competitive.setSelected(true);
    if (Boolean.TRUE.equals(preset(Schedule.SECURE_DICE))) secureDice.setSelected(true);
    else if (Boolean.FALSE.equals(preset(Schedule.SECURE_DICE))) secureDice.setSelected(false);
    competitiveView();
    turnBasedEnable();
    // exactly what the round presets (core Schedule.Locks, Mark 30 Dec 2026: "partially or entirely preset")
    for (Map.Entry<String, JCheckBox> e : presettable().entrySet()) {
      Boolean v = preset(e.getKey());
      if (v == null) continue;
      JCheckBox b = e.getValue();
      b.setSelected(v); b.setEnabled(false); b.setToolTipText(I18n.t("ui.tourn.lockedSetting")); tourLocked.add(b);
    }
    if (sl == null && !Fair.serviceAvailable()) secureDice.setEnabled(false);
  }
  /** Asks for the player's commandsandcolors.net name, kept with their Discord sign-in. */
  void askCcnet() {
    String cur = Tournaments.ccnetName();
    Object v = JOptionPane.showInputDialog(this, "<html><body style='width:380px'>" + I18n.t("ui.tourn.ccnetAsk") + "</body></html>", I18n.t("ui.tourn.ccnetTitle"), JOptionPane.QUESTION_MESSAGE, null, null, cur == null ? "" : cur);
    if (v == null) return;
    Tournaments.setCcnetName(v.toString());
    tournamentsChanged();
  }
  /** Asks which name to register on the tournament's Discord, copies the line to post, and opens the channel. */
  void register() {
    Schedule t = tourItem == null ? null : tourItem.t;
    String code = t == null ? null : Tournaments.code(t);
    if (code == null) return;
    String[] a = Tournaments.account.get();
    Object v = JOptionPane.showInputDialog(this, "<html><body style='width:380px'>" + I18n.t("ui.tourn.registerAsk") + "</body></html>", I18n.t("ui.tourn.registerTitle"), JOptionPane.QUESTION_MESSAGE, null, null, a == null || a[1] == null ? "" : a[1]);
    if (v == null || v.toString().trim().isEmpty()) return;
    String name = v.toString().trim().replaceAll("[<>@]", "");
    if (name.length() > 40) name = name.substring(0, 40);
    copy(SignupProof.registerLine(t.id, name, code));
    tourCopy.setText(I18n.t("ui.tourn.lineCopied"));
    if (t.signup != null) Tournaments.browse.accept(t.signup);
  }
  static void copy(String text) {
    try { Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null); } catch (Exception ignored) { }
  }
  /** Looks again for the player's sign-up post or Discord registration, off the event thread. */
  void checkTournament(Schedule t) {
    if (tourChecking) return;
    tourChecking = true; tourCheck.setText(I18n.t("ui.tourn.checking")); tourCheck.setEnabled(false);
    Thread th = new Thread(() -> {
      try { Tournaments.check(t); }
      finally { SwingUtilities.invokeLater(() -> { tourChecking = false; tourCheck.setText(I18n.t("ui.tourn.checkAgain")); tourCheck.setEnabled(true); tournamentsChanged(); }); }
    }, "CCM tournament check");
    th.setDaemon(true); th.start();
  }
  /** Who is playing, and which game: the bar above the preview for a tournament round. */
  void fillTourBar() {
    tourFilling = true;
    try {
      tourBar.setVisible(tourItem != null);
      if (tourItem == null) return;
      Schedule t = tourItem.t;
      String me = Tournaments.me(t);
      Tournaments.Who w = Tournaments.who(t);
      boolean ccnet = Schedule.CCNET.equals(t.idKind);
      String code = Tournaments.code(t), text;
      tourCopyRun = null;
      switch (w) {
        case SIGN_IN:
          text = I18n.t("ui.tourn.whoSignIn");
          tourAct.setText(I18n.t("ui.tourn.signIn")); tourActRun = () -> Tournaments.signIn.accept(this::tournamentsChanged); break;
        case NEED_CCNET:
          text = I18n.t("ui.tourn.whoNeedCcnet");
          tourAct.setText(I18n.t("ui.tourn.enterCcnet")); tourActRun = this::askCcnet; break;
        case NEED_PROOF:
          text = I18n.t("ui.tourn.whoNeedProof", BattleNotes.esc(Tournaments.myId(t)), "<b>" + code + "</b>");
          tourAct.setText(I18n.t("ui.tourn.changeCcnet")); tourActRun = this::askCcnet;
          tourCopyRun = () -> { copy(code); tourCopy.setText(I18n.t("ui.tourn.codeCopied")); }; break;
        case PENDING:   // signed up (code in their post, or registered on Discord); the organiser hasn't published the players yet
          text = I18n.t(ccnet ? "ui.tourn.whoPending" : "ui.tourn.whoPendingDiscord", BattleNotes.esc(Tournaments.myId(t)));
          tourAct.setText(I18n.t("ui.tourn.changeCcnet")); tourActRun = ccnet ? this::askCcnet : null; break;
        case REGISTER:
          text = I18n.t("ui.tourn.whoRegister");
          tourAct.setText(I18n.t("ui.tourn.register")); tourActRun = this::register; break;
        case NOT_LISTED:
          if (ccnet) {
            boolean open = Tournaments.signupOpen(t);
            text = I18n.t(open ? "ui.tourn.whoNotListedCcnetCode" : "ui.tourn.whoNotListedCcnet", BattleNotes.esc(Tournaments.myId(t)), "<b>" + code + "</b>");
            tourAct.setText(I18n.t("ui.tourn.changeCcnet")); tourActRun = this::askCcnet;
            if (open) tourCopyRun = () -> { copy(code); tourCopy.setText(I18n.t("ui.tourn.codeCopied")); };
          } else if (Tournaments.registration(t) != null) {
            text = I18n.t("ui.tourn.whoRegistered", BattleNotes.esc(Tournaments.myId(t)));
            tourAct.setText(I18n.t("ui.tourn.registerAgain")); tourActRun = this::register;
          } else {
            text = I18n.t("ui.tourn.whoNotListedDiscord", BattleNotes.esc(Tournaments.myId(t))); tourActRun = null;
          }
          break;
        default:
          text = I18n.t(ccnet ? "ui.tourn.whoPlayerCcnet" : Tournaments.unconfirmed(t) ? "ui.tourn.whoPlayerUnconfirmed" : "ui.tourn.whoPlayerDiscord", BattleNotes.esc(me));
          tourAct.setText(I18n.t("ui.tourn.changeCcnet")); tourActRun = ccnet ? this::askCcnet : null;
      }
      tourWho.setText("<html><body style='width:360px'>" + text + "</body></html>");
      tourPage.setVisible(t.mainPage() != null);
      tourAct.setVisible(tourActRun != null);
      if (tourCopyRun != null && !tourCopy.getText().equals(I18n.t("ui.tourn.codeCopied"))) tourCopy.setText(I18n.t("ui.tourn.copyCode"));
      if (w == Tournaments.Who.REGISTER || w == Tournaments.Who.NOT_LISTED && !ccnet) { tourCopy.setVisible(tourCopy.getText().equals(I18n.t("ui.tourn.lineCopied"))); tourCopyRun = null; }
      else tourCopy.setVisible(tourCopyRun != null);
      tourCopy.setToolTipText(I18n.t("ui.tourn.codeTip"));
      boolean pending = w == Tournaments.Who.PENDING;
      boolean looks = !pending && (w == Tournaments.Who.NEED_PROOF || w == Tournaments.Who.REGISTER || w == Tournaments.Who.NOT_LISTED || Tournaments.unconfirmed(t));
      tourCheck.setVisible(looks && code != null);
      if (looks && code != null && !Tournaments.checked(t)) checkTournament(t);   // once when the tournament is opened, never on a timer
      signupButton.setVisible(!pending && w != Tournaments.Who.PLAYER && w != Tournaments.Who.REGISTER && Tournaments.signupOpen(t));
      int keepGame = Math.max(0, tourGame.getSelectedIndex());
      List<Schedule.Slot> sl = me == null ? Collections.emptyList() : t.slots(tourItem.r, me);
      tourGame.removeAllItems();
      for (Schedule.Slot x : sl) tourGame.addItem(I18n.t("ui.tourn.gameN", x.game));
      if (sl.size() > 1) tourGame.setSelectedIndex(Math.min(keepGame, sl.size() - 1));
      tourGame.setVisible(sl.size() > 1);
      tourBar.getComponent(3).setVisible(sl.size() > 1);
    } finally { tourFilling = false; }
  }
  /** The This round panel's words: the tournament, what this player plays, the round's pairings and results. */
  String tourHtml(Scenario s) {
    Schedule t = tourItem.t; Schedule.Round r = tourItem.r;
    StringBuilder b = new StringBuilder("<div style='background:#efe3c4; padding:6px; border:1px solid #b59a5a'>");
    b.append("<b>").append(BattleNotes.esc(t.name)).append("</b> · ").append(BattleNotes.esc(tourItem.round));
    if (t.organiser != null) b.append(" · ").append(BattleNotes.esc(I18n.t("ui.tourn.organiser", t.organiser)));
    b.append("<br>");
    if (t.placeholder) b.append("<font color='#8a3b00'><b>").append(I18n.t("ui.tourn.placeholder")).append("</b>").append(t.note == null ? "" : " " + BattleNotes.esc(t.note)).append("</font><br>");
    if (r.training) b.append(I18n.t("ui.tourn.training")).append("<br>");
    else {
      String me = Tournaments.me(t);
      Schedule.Slot sl = slot();
      if (me == null && Tournaments.who(t) == Tournaments.Who.PENDING) b.append(I18n.t("ui.tourn.pendingPanel")).append("<br>");
      else if (me == null) b.append(I18n.t(Tournaments.signupOpen(t) ? "ui.tourn.notInSignup" : "ui.tourn.notIn")).append("<br>");
      else if (sl == null) b.append(I18n.t(t.pairs(r).isEmpty() ? "ui.tourn.notPaired" : "ui.tourn.bye", BattleNotes.esc(me))).append("<br>");
      else {
        String side = sl.side == null ? I18n.t("ui.tourn.sideDrawn") : "<b>" + BattleNotes.esc(army(s, Side.valueOf(sl.side))) + "</b>";
        b.append(I18n.t("ui.tourn.youPlay", side, "<b>" + BattleNotes.esc(sl.opponent) + "</b>"));
        if (r.due != null) b.append(" ").append(I18n.t("ui.tourn.due", BattleNotes.esc(r.due)));
        b.append("<br>");
        Schedule.Result done = t.result(sl);
        if (done != null) b.append("<i>").append(I18n.t("ui.tourn.reported")).append("</i><br>");
      }
      List<Schedule.Pair> ps = t.pairs(r);
      if (!ps.isEmpty()) {
        b.append("<font size=2>").append(I18n.t("ui.tourn.pairings")).append(" ");
        List<String> l = new ArrayList<>();
        for (Schedule.Pair p : ps) {
          String a = BattleNotes.esc(p.a), bb = BattleNotes.esc(p.b);
          if (p.game1 != null) { a += " (" + BattleNotes.esc(army(s, Side.valueOf(p.game1))) + ")"; bb += " (" + BattleNotes.esc(army(s, Side.valueOf(Schedule.opposite(p.game1)))) + ")"; }
          l.add(a + " v " + bb);
        }
        b.append(String.join(" · ", l)).append("</font><br>");
      }
    }
    b.append("</div><br>");
    return b.toString();
  }

  void select(Scenario s) {
    selected = s;   // greyed buttons stay readable (core FrontDoor.available, standard "Unavailable buttons readable")
    ccue.ui.FrontDoor.available(start, s.ready(), I18n.t("ui.browser.notReadyStart"));
    if (s.ready()) start.setToolTipText(null);
    ccue.ui.FrontDoor.available(online, pageUrl() != null, I18n.t("ui.browser.noOnline"));
    for (Map.Entry<String, JRadioButton> e : sideButtons.entrySet()) e.getValue().setText(sideText(e.getKey(), s));
    fillTourBar();
    applyLock(s);
    preview.setImage(previewImage(s));
    if (bigPreview != null) bigPreview.setImage(preview.im);
    if (listOn) fillPieces(s);
    buttonsRepaint();
    guide(null, 0);
    StringBuilder sb = new StringBuilder("<html><div style='width:430px'>");
    if (tourItem != null && tourItem.s == s) sb.append(tourHtml(s));
    sb.append("<span style='font-size:14pt'><b>").append(BattleNotes.esc(name(s))).append("</b></span>");
    if (!s.date.isEmpty()) sb.append(" — ").append(BattleNotes.esc(date(s)));
    sb.append("<br><i>").append(BattleNotes.esc(ccue.ui.ScenarioGroups.boxName(s.collection))).append(" · ").append(BattleNotes.esc(s.code)).append("</i><br>");
    if (!s.ready()) {
      sb.append("<font color='#a01010'><b>").append(I18n.t("ui.notes.notReady")).append("</b></font><ul style='margin-left:14px'>");
      for (String p : s.problems) sb.append("<li><font size=2>").append(BattleNotes.esc(p)).append("</font></li>");
      sb.append("</ul>");
    }
    for (Side sd : new Side[] { Side.TOP, Side.BOTTOM }) {
      sb.append("<b>").append(BattleNotes.esc(army(s, sd))).append("</b>");
      String cmd = s.commander.get(sd);
      if (cmd != null && !cmd.isEmpty() && !cmd.equalsIgnoreCase("unknown")) sb.append(" — ").append(BattleNotes.esc(cmd));
      int units = 0; for (Scenario.UnitDef u : s.units) if (u.side == sd) units++;
      sb.append(": ").append(I18n.t(s.first == sd ? "ui.browser.cardsFirst" : "ui.browser.cards", s.cards.getOrDefault(sd, 0), units)).append("<br>");
    }
    sb.append(I18n.t("ui.browser.victory", s.banners)).append("<br>");
    String[] c = Scenarios.cnet(s.code);   // commandsandcolors.net's record (as CCN UE): historical winner, games, balance
    if (c != null) {
      if (!c[13].isEmpty()) sb.append(I18n.t("ui.browser.historicalWinner", BattleNotes.esc(c[13]))).append("<br>");
      int games = ccmue.engine.Balance.num(c[3]);
      if (games > 0) sb.append("<font color='#5a4a2a'>").append(I18n.t("ui.browser.ccnStats", games, BattleNotes.esc(c[4]), c[5], BattleNotes.esc(c[6]), c[7]))
          .append(c[8].isEmpty() ? "" : "<br>" + I18n.t("ui.browser.avgVp", BattleNotes.esc(c[4]), c[8], BattleNotes.esc(c[6]), c[9]))
          .append("<br>").append(I18n.t("ui.browser.balLine", balanceName(Scenarios.balance(s)))).append("</font><br>");
    }
    if (!s.specialRules.isEmpty()) {
      List<List<String>> tags = BattleNotes.placeTags(s);   // commandsandcolors.net's tags at the rules they cover (core RuleTags)
      sb.append(I18n.t("ui.browser.specialRules")).append(BattleNotes.tagsHtml(tags.get(0), 0)).append("<ul style='margin-left:14px'>");
      for (int i = 0; i < s.specialRules.size(); i++) sb.append("<li>").append(BattleNotes.esc(I18n.text().scenarioPart(s, "rule." + (i + 1)))).append(BattleNotes.tagsHtml(tags.get(i + 1), i + 1)).append("</li>");
      sb.append("</ul>");
    }
    sb.append("</div></html>");
    details.setText(sb.toString());
  }
}
