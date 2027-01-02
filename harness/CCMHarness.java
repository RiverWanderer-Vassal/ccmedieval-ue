// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
import ccue.engine.Side;
import VASSAL.build.GameModule;
import ccmue.engine.*;
import ccmue.engine.Action;
import ccmue.vassal.CCMUEModule;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Headless check of the CCA UE module inside the real VASSAL Player: open the scenario browser, set out and start a
 * scenario, play random legal actions through the module's command path (CCMUEModule.act, as the interface does), save,
 * close, reload and compare. Screenshots of the browser, the opening, a battle with its dice and the reloaded game.
 *   xvfb-run java -cp <VASSAL lib>/*:build/harness CCMHarness <vmod> <out dir> <steps>   (-Dscen=001 -Dw=1440 -Dh=810)
 */
public class CCMHarness {
  static volatile boolean diceBad;
  static int diceChecks, diceCrowded; static boolean diceShot;
  /** Dice on the battlefield (core DiceLanding): the dice last thrown lie clear of the fight's hexes (no die near the
   *  middle of one, never two in one), so no unit's strength is covered. */
  static void checkDice(GameModule gm, PrintStream log, String out) throws Exception {
    final boolean[] crowded = { false };
    SwingUtilities.invokeAndWait(() -> { try {
      Component bc = findC(gm.getPlayerWindow(), "BoardCanvas"); Class<?> k = bc.getClass();
      bc.paint(new BufferedImage(Math.max(1, bc.getWidth()), Math.max(1, bc.getHeight()), BufferedImage.TYPE_INT_ARGB).createGraphics());
      java.lang.reflect.Field fd = k.getDeclaredField("lastDice"), fk = k.getDeclaredField("lastKeep"), fr = k.getDeclaredField("R");
      fd.setAccessible(true); fk.setAccessible(true); fr.setAccessible(true);
      double[][] pos = (double[][]) fd.get(bc); @SuppressWarnings("unchecked") Set<Board.Hex> keep = (Set<Board.Hex>) fk.get(bc);
      if (pos == null || keep == null || keep.isEmpty()) return;
      java.lang.reflect.Method cm = k.getDeclaredMethod("centre", Board.Hex.class); cm.setAccessible(true);
      List<java.awt.geom.Point2D> fight = new ArrayList<>(); for (Board.Hex hx : keep) fight.add((java.awt.geom.Point2D) cm.invoke(bc, hx));
      boolean ok = ccue.ui.DiceLanding.clear(pos, fight, ((Number) fr.get(bc)).doubleValue());
      diceChecks++; if (keep.size() >= 3) { diceCrowded++; crowded[0] = pos.length - 1 >= 3; }
      if (!ok) { diceBad = true; log.println("DICECHECK FAIL: " + (pos.length - 1) + " dice over " + keep); }
      pressCheck(bc, k);
      fd.set(bc, null);
    } catch (Exception ex) { log.println("DICECHECK " + ex); } });
    if (crowded[0] && !diceShot) { Thread.sleep(2500); idle(); snap(gm, out + "/4c_dice_crowded.png"); diceShot = true; log.println("DICE SHOT"); }
  }

  /** Dice on the battlefield take a press only on a roll's dice or its caption (core v0.202.0): a unit inside the box round
   *  every roll but outside each part (between two rolls, or between dice and caption) gets the press; a part's centre does
   *  not. Units are taken from the game; when none stands in such a gap, a free point there stands in for one. */
  static int pressChecks, pressUnits; static boolean pressLogged;
  static void pressCheck(Component bc, Class<?> k) throws Exception {
    java.lang.reflect.Field fp = k.getDeclaredField("cwParts"), fb = k.getDeclaredField("cwBounds"); fp.setAccessible(true); fb.setAccessible(true);
    @SuppressWarnings("unchecked") List<java.awt.geom.Rectangle2D> parts = (List<java.awt.geom.Rectangle2D>) fp.get(bc);
    java.awt.geom.Rectangle2D all = (java.awt.geom.Rectangle2D) fb.get(bc);
    if (parts == null || parts.size() < 2 || all == null) return;
    java.lang.reflect.Method tl = k.getDeclaredMethod("tilting"); tl.setAccessible(true);
    if ((Boolean) tl.invoke(bc)) return;   // tilted: the screen mapping of a board point is only near its own anchor
    java.lang.reflect.Method hit = k.getDeclaredMethod("cwHit", java.awt.Point.class), ts = k.getDeclaredMethod("toScreen", double.class, double.class), cm = k.getDeclaredMethod("centre", Board.Hex.class);
    hit.setAccessible(true); ts.setAccessible(true); cm.setAccessible(true);
    java.util.function.Function<java.awt.geom.Point2D, java.awt.Point> scr = q -> { try { java.awt.geom.Point2D s = (java.awt.geom.Point2D) ts.invoke(bc, q.getX(), q.getY()); return new java.awt.Point((int) Math.round(s.getX()), (int) Math.round(s.getY())); } catch (Exception e) { throw new RuntimeException(e); } };
    java.util.function.Predicate<java.awt.geom.Point2D> inPart = q -> { for (java.awt.geom.Rectangle2D r : parts) if (r.contains(q)) return true; return false; };
    List<java.awt.geom.Point2D> gaps = new ArrayList<>();
    java.lang.reflect.Method gmm = k.getDeclaredMethod("g"); gmm.setAccessible(true); Game g = (Game) gmm.invoke(bc);
    for (ccmue.engine.Piece pc : g.pieces()) if (!pc.gone && pc.hex != null) { java.awt.geom.Point2D c = (java.awt.geom.Point2D) cm.invoke(bc, pc.hex); if (all.contains(c) && !inPart.test(c)) { gaps.add(c); pressUnits++; } }
    if (gaps.isEmpty()) for (int i = 1; i < 40 && gaps.isEmpty(); i++) for (int j = 1; j < 40; j++) { java.awt.geom.Point2D q = new java.awt.geom.Point2D.Double(all.getX() + all.getWidth() * i / 40, all.getY() + all.getHeight() * j / 40); if (!inPart.test(q)) { gaps.add(q); break; } }
    boolean ok = true; List<String> why = new ArrayList<>();
    for (java.awt.geom.Point2D q : gaps) if ((Boolean) hit.invoke(bc, scr.apply(q))) { ok = false; why.add("gap " + q + " -> " + scr.apply(q)); }
    for (java.awt.geom.Rectangle2D r : parts) if (!(Boolean) hit.invoke(bc, scr.apply(new java.awt.geom.Point2D.Double(r.getCenterX(), r.getCenterY()))))  { ok = false; why.add("part " + r); }
    if (!ok) log.println("DICEPRESS why " + why + " parts " + parts);
    if (!gaps.isEmpty()) pressChecks++;
    if (!ok) { diceBad = true; log.println("DICEPRESS FAIL: parts " + parts.size() + " gaps " + gaps); }
  }

  static PrintStream log; static String OUT;
  public static void main(String[] a) throws Exception {
    String vmod = a[0], out = a[1]; int steps = Integer.parseInt(a[2]); OUT = out;
    new File(out).mkdirs();
    log = new PrintStream(new FileOutputStream(out + "/harness.log"), true, "UTF-8");
    killDialogs();
    new Thread(() -> { try { VASSAL.launch.Player.main(new String[] { "--load", vmod }); } catch (Throwable t) { t.printStackTrace(log); } }).start();
    long t0 = System.currentTimeMillis();
    while (GameModule.getGameModule() == null || GameModule.getGameModule().getPlayerWindow() == null || !GameModule.getGameModule().getPlayerWindow().isVisible()) {
      Thread.sleep(300); if (System.currentTimeMillis() - t0 > 120000) { log.println("TIMEOUT loading"); Runtime.getRuntime().halt(2); }
    }
    GameModule gm = GameModule.getGameModule();
    log.println("MODULE LOADED in " + (System.currentTimeMillis() - t0) + "ms: " + gm.getGameName() + " " + gm.getGameVersion());
    log.println("CCMUE component present: " + (CCMUEModule.getInstance() != null));
    CCMUEModule m = CCMUEModule.getInstance();
    int w = Integer.getInteger("w", 1440), h = Integer.getInteger("h", 810);
    SwingUtilities.invokeAndWait(() -> { JFrame f = gm.getPlayerWindow(); f.setExtendedState(Frame.NORMAL); f.setSize(w, h); f.setLocation(0, 0); });
    for (int i = 0; i < 30 && m.game() == null && !browserShown(gm); i++) Thread.sleep(300);   // quick start opens the chooser by itself
    idle(); Thread.sleep(800); idle();
    snap(gm, out + "/0_start_screen.png");   // the Start Screen, which opens with the module
    SwingUtilities.invokeAndWait(() -> {   // MENUS: Help and Tools as built by core ModuleMenus (visible entries, in order)
      javax.swing.JMenuBar mb = gm.getPlayerWindow().getJMenuBar();
      for (int i = 0; mb != null && i < mb.getMenuCount(); i++) {
        javax.swing.JMenu mn = mb.getMenu(i); if (mn == null) continue;
        StringBuilder sb = new StringBuilder("MENU " + mn.getText() + ":");
        for (int k = 0; k < mn.getMenuComponentCount(); k++) { java.awt.Component c = mn.getMenuComponent(k);
          if (!c.isVisible()) continue; sb.append(c instanceof javax.swing.JSeparator ? " |" : c instanceof javax.swing.JMenuItem ? " [" + ((javax.swing.JMenuItem) c).getText() + "]" : ""); }
        log.println(sb);
      }
    });
    if (!browserShown(gm)) SwingUtilities.invokeAndWait(() -> gm.getGameState().setup(true));
    idle(); Thread.sleep(1500); idle();
    SwingUtilities.invokeAndWait(() -> { JFrame f = gm.getPlayerWindow(); f.setExtendedState(Frame.NORMAL); f.setSize(w, h); f.validate(); });
    idle();
    snap(gm, out + "/1_scenario_browser.png");
    {   // every tour of the browser, for every battle: no button moves between presses (core FixedButtons.moved)
      final List<String> mv = new ArrayList<>(); final int[] n = { 0 };
      SwingUtilities.invokeAndWait(() -> { try { mv.addAll(ccmue.ui.FixedCheck.browserTours((ccmue.ui.ScenarioBrowser) findC(gm.getPlayerWindow(), "ScenarioBrowser"), n)); } catch (Exception ex) { mv.add(String.valueOf(ex)); } });
      log.println("FIXEDCHECK browser " + n[0] + " tours " + (mv.isEmpty() ? "OK" : "FAIL " + mv.subList(0, Math.min(5, mv.size()))));
      if (!mv.isEmpty() || n[0] == 0) handBad = true;
    }
    String sheetScen = System.getProperty("sheet");   // -Dsheet=CODE: the browser's GMT view of that battle (drawn by SetupSheet)
    if (sheetScen != null) {
      SwingUtilities.invokeAndWait(() -> { try {
        Component sb = findC(gm.getPlayerWindow(), "ScenarioBrowser");
        Class<?> bc = sb.getClass();
        java.lang.reflect.Field af = bc.getDeclaredField("all"); af.setAccessible(true);
        Object pick = null;
        for (Object sc : (List<?>) af.get(sb)) { java.lang.reflect.Field cf = sc.getClass().getDeclaredField("code"); cf.setAccessible(true); if (sheetScen.equals(cf.get(sc))) pick = sc; }
        java.lang.reflect.Method sel = null; for (java.lang.reflect.Method mm : bc.getDeclaredMethods()) if (mm.getName().equals("select") && pick != null && mm.getParameterTypes()[0].isInstance(pick)) sel = mm;
        sel.setAccessible(true); sel.invoke(sb, pick);
        java.lang.reflect.Field f = bc.getDeclaredField("sheetView"); f.setAccessible(true); f.setBoolean(sb, true);
        java.lang.reflect.Method r = bc.getDeclaredMethod("refreshMap"); r.setAccessible(true); r.invoke(sb);
      } catch (Exception e) { e.printStackTrace(log); } });
      idle(); Thread.sleep(1500); idle();
      snap(gm, out + "/1b_gmt_view.png");
      log.println("SHEETCHECK " + sheetScen);
      SwingUtilities.invokeAndWait(() -> { try { Component sb = findC(gm.getPlayerWindow(), "ScenarioBrowser"); java.lang.reflect.Field f = sb.getClass().getDeclaredField("sheetView"); f.setAccessible(true); f.setBoolean(sb, false); } catch (Exception e) { e.printStackTrace(log); } });
    }
    String code = System.getProperty("scen", "001");
    SwingUtilities.invokeAndWait(() -> { try {
        java.lang.reflect.Method s = CCMUEModule.class.getDeclaredMethod("startNew", String.class, Set.class); s.setAccessible(true);
        TreeSet<String> o0 = new TreeSet<>(); String bot = System.getProperty("bot"); if (bot != null) o0.add("AI:" + bot + ":STANDARD::");
        String go = System.getProperty("gameOpts"); if (go != null) o0.addAll(Arrays.asList(go.split(",")));   // -DgameOpts=SOLO:CDG : game options (solo card display shots)   // -Dbot=SIDE: Varrobot holds that side (army bar shots)
        s.invoke(m, code, o0); } catch (Exception e) { e.printStackTrace(log); } });
    idle(); Thread.sleep(800); idle();
    log.println("SET OUT: " + m.game().scenario.name + " history " + m.game().historySize());
    snap(gm, out + "/2_set_out.png");
    for (String o : System.getProperty("opts", "").split(",")) if (!o.isEmpty()) {   // -Dopts=TILT,... : display options on for this run
      final String on = o; SwingUtilities.invokeAndWait(() -> ccmue.ui.ViewOptions.setQuiet(ccmue.ui.ViewOptions.Opt.valueOf(on), true));
    }
    {   // the battle's own tour, every page: no button moves between presses (core FixedButtons.moved)
      final List<String> mv = new ArrayList<>();
      SwingUtilities.invokeAndWait(() -> { try { mv.addAll(ccmue.ui.FixedCheck.gameTour((ccmue.ui.GamePanel) findC(gm.getPlayerWindow(), "GamePanel"))); } catch (Exception ex) { mv.add(String.valueOf(ex)); } });
      log.println("FIXEDCHECK game tour " + (mv.isEmpty() ? "OK" : "FAIL " + mv));
      if (!mv.isEmpty()) handBad = true;
    }
    SwingUtilities.invokeAndWait(() -> m.startGame());
    idle(); Thread.sleep(800); idle();
    log.println("STARTED: decision " + m.game().decision()); log.println("OPTIONS: " + m.game().options() + " avatar TOP " + (m.avatar(ccue.engine.Side.TOP) != null));
    snap(gm, out + "/3_opening.png");
    if (Boolean.getBoolean("pieceShots")) {   // each Pieces style (core PieceLook), then back to the default
      for (ccmue.ui.ViewOptions.Pieces pv : ccmue.ui.ViewOptions.Pieces.values()) {
        SwingUtilities.invokeAndWait(() -> { ccmue.ui.ViewOptions.setPieces(pv, false); gm.getPlayerWindow().repaint(); });
        idle(); Thread.sleep(500); idle(); snap(gm, out + "/3_pieces_" + pv.name() + ".png");
        { final Component bc = findC(gm.getPlayerWindow(), "BoardCanvas"); final BufferedImage big = new BufferedImage(bc.getWidth() * 3, bc.getHeight() * 3, BufferedImage.TYPE_INT_RGB);
          SwingUtilities.invokeAndWait(() -> { Graphics2D g3 = big.createGraphics(); g3.scale(3, 3); bc.paint(g3); g3.dispose(); }); ImageIO.write(big, "png", new File(out + "/3_pieces_" + pv.name() + "_x3.png")); }
      }
      SwingUtilities.invokeAndWait(() -> ccmue.ui.ViewOptions.setPieces(ccmue.ui.ViewOptions.Pieces.BLOCK_NUMBER, false));
    }
    {   // the hand in its own window (test report 210): out by default (core v0.248.0); in to its column, then out again, its cards still hit
      final Object[] res = new Object[4];
      SwingUtilities.invokeAndWait(() -> { try {
        Component hb = findC(gm.getPlayerWindow(), "HandBar");
        Component gp = findC(gm.getPlayerWindow(), "GamePanel");
        Object hw = gp.getClass().getMethod("handWindow").invoke(gp);
        res[3] = hb == null && hw instanceof Window && ((Window) hw).isVisible();   // out at the start
        gp.getClass().getMethod("toggleHandWindow").invoke(gp);
        res[0] = findC(gm.getPlayerWindow(), "HandBar");   // now in the battlefield window
      } catch (Exception ex) { res[2] = ex; } });
      idle(); Thread.sleep(600); idle();
      boolean backOk = Boolean.TRUE.equals(res[3]) && res[0] != null && res[2] == null;
      SwingUtilities.invokeAndWait(() -> { try { Component gp = findC(gm.getPlayerWindow(), "GamePanel"); gp.getClass().getMethod("toggleHandWindow").invoke(gp);
        res[1] = gp.getClass().getMethod("handWindow").invoke(gp); res[0] = findC(gm.getPlayerWindow(), "HandBar"); } catch (Exception ex) { res[2] = ex; } });
      idle(); Thread.sleep(600); idle();
      if (res[1] instanceof Window) snapWindow((Window) res[1], out + "/3_hand_window.png");
      boolean outOk = res[2] == null && res[1] instanceof Window && ((Window) res[1]).isVisible() && res[0] == null;
      log.println("HANDWINDOW " + (outOk && backOk ? "OK" : "FAIL out=" + outOk + " back=" + backOk + " " + res[2]));
      { JButton[] ob = { null };   // core OnlineButton on Vassal's server button, with its menu (v0.225.0)
        SwingUtilities.invokeAndWait(() -> { try { ob[0] = ccue.vassal.VassalHooks.chatLaunch(GameModule.getGameModule().getServerControls()); } catch (RuntimeException e) { } });
        log.println("ONLINE " + (ccue.vassal.OnlineButton.hooked() && ob[0] != null && ob[0].isShowing() ? "OK" : "FAIL hooked=" + ccue.vassal.OnlineButton.hooked() + " button=" + (ob[0] == null ? null : ob[0].isShowing() + " " + ob[0].getToolTipText()))); }
      if (!(outOk && backOk)) handBad = true;
    }
    if (Boolean.getBoolean("manifestCheck")) {   // core v0.214.0: the manifest button opens the window; minimised and back across a hand-over, it shows only what the viewer sees
      final List<String> bad = new ArrayList<>();
      final Window[] mw = new Window[1];
      SwingUtilities.invokeAndWait(() -> { try {
        ccmue.ui.ViewOptions.setQuiet(ccmue.ui.ViewOptions.Opt.PASS_AND_PLAY, true);
        Component gp0 = findC(gm.getPlayerWindow(), "GamePanel"); gp0.getClass().getMethod("refresh").invoke(gp0);
      } catch (Exception ex) { bad.add(String.valueOf(ex)); } });
      idle(); Thread.sleep(600); idle(); pressShow();
      idle(); Thread.sleep(600); idle();
      SwingUtilities.invokeAndWait(() -> { try {
        Component b = findName(gm.getPlayerWindow(), "ccue.cardManifest.button");
        if (b == null) bad.add("no button"); else ((javax.swing.AbstractButton) b).doClick();
      } catch (Exception ex) { bad.add(String.valueOf(ex)); } });
      idle(); Thread.sleep(800); idle();
      for (Window ww : Window.getWindows()) if ("ccue.cardManifest".equals(ww.getName()) && ww.isShowing()) mw[0] = ww;
      if (mw[0] == null) bad.add("no window");
      else {
        snap(gm, out + "/3m_manifest_button.png"); snapWindow(mw[0], out + "/3m_manifest_open.png");
        ccue.engine.Side before = m.game().active();
        log.println("MANIFEST rows (" + before + "): " + manifestRows(mw[0]));
        if (mw[0] instanceof Frame) SwingUtilities.invokeAndWait(() -> ((Frame) mw[0]).setExtendedState(Frame.ICONIFIED));
        Random r0 = new Random(7); final RandomPlayer rp0 = new RandomPlayer(r0);
        for (int i = 0; i < 400 && m.game().active() == before && m.game().phase() != Game.Phase.OVER; i++)
          SwingUtilities.invokeAndWait(() -> { try { m.act(rp0.choose(m.game())); } catch (IllegalArgumentException e) { } });
        idle(); Thread.sleep(800); idle();
        SwingUtilities.invokeAndWait(() -> { try { Component gp = findC(gm.getPlayerWindow(), "GamePanel"); gp.getClass().getMethod("cardManifest").invoke(gp); } catch (Exception ex) { bad.add(String.valueOf(ex)); } });
        idle(); Thread.sleep(800); idle();
        boolean back = mw[0].isShowing() && !(mw[0] instanceof Frame && (((Frame) mw[0]).getExtendedState() & Frame.ICONIFIED) != 0);
        if (!back) bad.add("not brought back from minimised");
        snapWindow(mw[0], out + "/3m_manifest_covered.png"); snap(gm, out + "/3m_covered.png");
        pressShow(); idle(); Thread.sleep(800); idle();
        snapWindow(mw[0], out + "/3m_manifest_after_handover.png"); snap(gm, out + "/3m_after_handover.png");
        final String[] want = new String[1];
        SwingUtilities.invokeAndWait(() -> { try {
          Component gp = findC(gm.getPlayerWindow(), "GamePanel");
          java.lang.reflect.Method fu = gp.getClass().getMethod("faceUp", ccue.engine.Side.class, ccmue.engine.Card.class);
          ccue.ui.CardManifest.Deck d = ccmue.ui.CardManifest.deck(m.game(), sd -> { try { return (Boolean) fu.invoke(gp, sd, null); } catch (Exception ex) { return false; } });
          List<String> rows = new ArrayList<>(); for (ccue.ui.CardManifest.Line l : ccue.ui.CardManifest.build(() -> Collections.singletonList(d))) rows.add(l.text);
          want[0] = String.valueOf(rows);
        } catch (Exception ex) { bad.add(String.valueOf(ex)); } });
        String got = manifestRows(mw[0]);
        log.println("MANIFEST rows after hand-over (" + m.game().active() + "): " + got);
        if (want[0] != null && !got.equals(want[0])) bad.add("rows differ from this viewer's: " + want[0]);
        SwingUtilities.invokeAndWait(() -> ccmue.ui.ViewOptions.setQuiet(ccmue.ui.ViewOptions.Opt.PASS_AND_PLAY, false));
      }
      log.println("MANIFESTCHECK " + (bad.isEmpty() ? "OK" : "FAIL " + bad));
    }
    Random r = new Random(Long.getLong("seed", 42)); final RandomPlayer rp = new RandomPlayer(r);
    int done = 0; boolean battleShot = false, signsShot = false;
    for (int i = 0; i < steps && m.game().phase() != Game.Phase.OVER; i++) {
      SwingUtilities.invokeAndWait(() -> {
        Action act = rp.choose(m.game());
        try { m.act(act); } catch (IllegalArgumentException e) { log.println("REJECTED " + act + ": " + e.getMessage()); }
      });
      done++;
      Game g = m.game();
      // movement signs (core standards "Movement signs"): a unit picked whose reachable hexes carry a Stop or No Battle sign
      if (!signsShot && g.decision() != null && g.decision().kind == Decision.Kind.MOVE && g.decision().side == g.active()) {
        for (Piece p : g.pieces()) {
          if (p.side != g.decision().side || p.isLeader()) continue;
          boolean any = false;
          try { for (Map.Entry<Board.Hex, Integer> e : g.destinations(p).entrySet()) if (e.getValue() > 0) { boolean[] sg = g.moveSigns(p, e.getKey(), e.getValue()); if (sg[0] || sg[1]) any = true; } } catch (RuntimeException ex) { continue; }
          if (!any) continue;
          final int id = p.id;
          SwingUtilities.invokeAndWait(() -> { try {
            Component bc = findC(gm.getPlayerWindow(), "BoardCanvas");
            java.lang.reflect.Field f = bc.getClass().getDeclaredField("selected"); f.setAccessible(true); f.set(bc, id); bc.repaint();
          } catch (Exception ex) { log.println("SIGNS: " + ex); } });
          idle(); Thread.sleep(600); idle();
          snap(gm, out + "/4b_move_signs.png"); signsShot = true; log.println("SIGNS SHOT: unit " + id + " at turn " + g.turnLabel());
          SwingUtilities.invokeAndWait(() -> { try { Component bc = findC(gm.getPlayerWindow(), "BoardCanvas"); java.lang.reflect.Field f = bc.getClass().getDeclaredField("selected"); f.setAccessible(true); f.set(bc, null); } catch (Exception ex) { } });
          break;
        }
      }
      if (g.rolls.size() > 0 && g.rolls.get(g.rolls.size() - 1).targetId > 0) checkDice(gm, log, out);
      // a battle on screen: its dice and result in the combat window, after a few turns
      if (!battleShot && g.turn() >= 4 && g.rolls.size() > g.turnRollStart && g.decision() != null && g.decision().kind == Decision.Kind.COMBAT) {
        Game.Roll last = g.rolls.get(g.rolls.size() - 1);
        boolean hits = last.result != null && last.result.args.length > 0 && last.result.args[0] instanceof Integer && (Integer) last.result.args[0] > 0;
        if (last.targetId > 0 && last.faces.size() >= 2 && hits) {
          Thread.sleep(2500); idle();   // let the combat animation finish
          snap(gm, out + "/4_battle_dice.png"); battleShot = true;
          log.println("BATTLE SHOT at turn " + g.turnLabel() + ": " + last);
        }
      }
    }
    idle(); Thread.sleep(1500); idle();
    log.println("DICECHECK " + (diceBad ? "FAIL" : "OK") + ": " + diceChecks + " throws checked, " + diceCrowded + " beside a crowded fight");
    log.println("DICEPRESS " + (diceBad ? "FAIL" : "OK") + ": " + pressChecks + " gaps between rolls checked, " + pressUnits + " with a unit in them");
    snap(gm, out + "/5_after_play.png");
    {   // the dice tray window (core DiceTrayWindow, v0.138.0): opened by the battlefield's dice button, shows the last roll
      final Object[] tr = new Object[3];
      SwingUtilities.invokeAndWait(() -> { try {
        Component gp = findC(gm.getPlayerWindow(), "GamePanel");
        java.lang.reflect.Field f = gp.getClass().getDeclaredField("diceTray"); f.setAccessible(true); ccue.ui.DiceTrayWindow<?> t = (ccue.ui.DiceTrayWindow<?>) f.get(gp);
        t.open(); tr[0] = t.isOpen(); tr[1] = t.shown().size();
        for (Window ww : Window.getWindows()) if (ww instanceof JDialog && ww.isVisible() && ccmue.ui.I18n.t("ui.diceTray.title").equals(((JDialog) ww).getTitle())) tr[2] = ww;
      } catch (Exception ex) { tr[0] = ex; } });
      idle(); Thread.sleep(400);
      if (tr[2] instanceof Window) snapWindow((Window) tr[2], out + "/5b_dice_tray.png");
      boolean ok = Boolean.TRUE.equals(tr[0]) && tr[1] instanceof Integer && (Integer) tr[1] > 0;
      log.println("DICETRAY " + (ok ? "OK: " + tr[1] + " roll(s) shown" : "FAIL " + tr[0] + " " + tr[1]));
      if (!ok) handBad = true;
      SwingUtilities.invokeAndWait(() -> { try { Component gp = findC(gm.getPlayerWindow(), "GamePanel"); java.lang.reflect.Field f = gp.getClass().getDeclaredField("diceTray"); f.setAccessible(true); ((ccue.ui.DiceTrayWindow<?>) f.get(gp)).close(); } catch (Exception ex) { } });
      // the edge banners (core EdgeBanners): one drawn for each banner won and each objective held
      final int[] eb = new int[2];
      SwingUtilities.invokeAndWait(() -> { try {
        Component bc = findC(gm.getPlayerWindow(), "BoardCanvas"); java.lang.reflect.Field f = bc.getClass().getDeclaredField("edgeRects"); f.setAccessible(true);
        eb[0] = ((List<?>) f.get(bc)).size(); Game g = m.game(); for (ccue.engine.Side sd : ccue.engine.Side.values()) eb[1] += g.banners(sd);
      } catch (Exception ex) { eb[0] = -1; } });
      log.println("EDGEBANNERS " + (eb[0] >= 0 && eb[0] >= Math.min(1, eb[1]) ? "OK" : "FAIL") + ": " + eb[0] + " drawn, " + eb[1] + " banners");
    }
    if (Arrays.asList(System.getProperty("opts", "").split(",")).contains("BATTLE_CLOSEUP")) {   // the close-up centres the fight, then gives the view back
      Thread.sleep(4500); idle();
      final Object[] cu = new Object[4];
      SwingUtilities.invokeAndWait(() -> { try {
        Component bc = findC(gm.getPlayerWindow(), "BoardCanvas"); Class<?> k = bc.getClass();
        java.lang.reflect.Method cen = k.getDeclaredMethod("centre", Board.Hex.class), ts = k.getDeclaredMethod("toScreen", double.class, double.class);
        cen.setAccessible(true); ts.setAccessible(true);
        java.lang.reflect.Field cam = k.getDeclaredField("camera"); cam.setAccessible(true);
        java.lang.reflect.Field uz = k.getDeclaredField("userZoom"); uz.setAccessible(true);
        cu[0] = uz.get(bc);
        Board.Hex h1 = Board.parse("3,7"), h2 = Board.parse("4,7");
        java.awt.geom.Point2D a1 = (java.awt.geom.Point2D) cen.invoke(bc, h1), a2 = (java.awt.geom.Point2D) cen.invoke(bc, h2);
        ((ccue.ui.CloseUpCamera) cam.get(bc)).start(a1, a2, 0);
        cu[1] = bc; cu[2] = new double[] { (a1.getX() + a2.getX()) / 2, (a1.getY() + a2.getY()) / 2 }; cu[3] = ts;
      } catch (Exception e) { e.printStackTrace(log); } });
      Thread.sleep(900);
      final double[] got = new double[3];
      SwingUtilities.invokeAndWait(() -> { try {
        Component bc = (Component) cu[1]; double[] mm = (double[]) cu[2];
        java.awt.geom.Point2D q = (java.awt.geom.Point2D) ((java.lang.reflect.Method) cu[3]).invoke(bc, mm[0], mm[1]);
        got[0] = q.getX() - bc.getWidth() / 2.0; got[1] = q.getY() - bc.getHeight() / 2.0;
      } catch (Exception e) { e.printStackTrace(log); } });
      snap(gm, out + "/5b_closeup.png");
      log.println("CLOSEUP before zoom " + cu[0] + "; fight centre off the middle by " + Math.round(got[0]) + "," + Math.round(got[1]) + " px");
      if (Math.abs(got[0]) > 40 || Math.abs(got[1]) > 40) throw new AssertionError("close-up not centred on the fight");
      Thread.sleep(3500); idle();
      SwingUtilities.invokeAndWait(() -> { try { Component bc = (Component) cu[1]; java.lang.reflect.Field uz = bc.getClass().getDeclaredField("userZoom"); uz.setAccessible(true); got[2] = (Double) uz.get(bc); } catch (Exception e) { e.printStackTrace(log); } });
      log.println("CLOSEUP after: zoom " + got[2]);
      if (Math.abs(got[2] - (Double) cu[0]) > 1e-6) throw new AssertionError("close-up did not give the view back");
    }
    {   // the Dice record (core DiceRecord): a row for every roll and draw so far
      java.lang.reflect.Method dm = Class.forName("ccmue.ui.GamePanel").getDeclaredMethod("diceRows", Game.class); dm.setAccessible(true);
      List<?> rows = (List<?>) dm.invoke(null, m.game());
      log.println("DICE RECORD rows " + rows.size() + (rows.isEmpty() ? "" : ": first " + desc(rows.get(0)) + " | last " + desc(rows.get(rows.size() - 1))));
      if (rows.isEmpty()) throw new AssertionError("Dice record empty after " + done + " actions");
    }
    log.println(ccmue.vassal.StepQueueProbe.run(m));   // received steps shown one by one (core StepQueue)
    logCheck(gm, m, rp);   // a Back and a seat change reach the .vlog (core LogSaver kept only a compound command's first part, CCSB 0.0.45)
    List<String> before = m.game().encodedHistory(); List<String> logBefore = new ArrayList<>(m.game().log());
    log.println("PLAYED " + done + " actions; history " + before.size() + "; turn " + m.game().turnLabel() + "; banners "
        + m.game().banners(Side.TOP) + "-" + m.game().banners(Side.BOTTOM) + "; phase " + m.game().phase());
    if (Boolean.getBoolean("report")) reportTest(gm, out);
    File save = new File(out + "/" + code + "_test.vsav");
    SwingUtilities.invokeAndWait(() -> { try { gm.getGameState().saveGame(save); } catch (Exception e) { e.printStackTrace(log); } });
    log.println("SAVED " + save.length() + " bytes");
    SwingUtilities.invokeAndWait(() -> gm.getGameState().setup(false));
    idle();
    log.println("CLOSED: game is " + (m.game() == null ? "null" : "still present"));
    SwingUtilities.invokeAndWait(() -> gm.getGameState().loadGameInForeground(save));
    idle(); Thread.sleep(1500); idle();
    List<String> after = m.game() == null ? null : m.game().encodedHistory();
    boolean same = before.equals(after), logSame = m.game() != null && logBefore.equals(m.game().log());
    log.println("RELOADED history " + (after == null ? "null" : after.size()) + " equal=" + same + " logEqual=" + logSame);
    snap(gm, out + "/6_reloaded.png");
    // results timeline: play on after the reload, then check the .times and .seats files beside the logs
    for (int i = 0; i < 15 && m.game() != null && m.game().phase() != Game.Phase.OVER; i++)
      SwingUtilities.invokeAndWait(() -> { /* none while a restart waits for the Discord sign-in */ if (m.game().decision() == null) return; Action act = rp.choose(m.game()); try { m.act(act); } catch (IllegalArgumentException e) { } });
    idle();
    File logs = ccue.vassal.LogFolders.forGame("Medieval", "CCMUE Logs");
    // a log and its companions: in the scenario folder (Game NNN, before 0.0.10) or a game folder inside it (core LogNames)
    List<File> comp = new ArrayList<>();
    for (File d : logs.listFiles() == null ? new File[0] : logs.listFiles()) if (d.isDirectory()) for (File f : d.listFiles()) { if (f.isDirectory()) { for (File g2 : f.listFiles()) comp.add(g2); } else comp.add(f); }
    for (File f : comp) if (f.getName().endsWith(" chat.txt")) log.println("CHAT FILE " + f.getParentFile().getName() + "/" + f.getName() + " " + f.length() + " bytes");
    byte[] snd = null; try (java.io.InputStream in = ccmue.ui.Art.stream("roll_dice.wav")) { snd = in == null ? null : in.readAllBytes(); }
    log.println("SOUND roll_dice.wav " + (snd == null ? "NOT FOUND" : snd.length + " bytes"));
    for (File f : comp) { File d = f.getParentFile(); if (f.getName().endsWith(".times") || f.getName().endsWith(".seats")) {
      List<String> ls = java.nio.file.Files.readAllLines(f.toPath());
      int resumes = 0; Set<String> idx = new HashSet<>(); int dup = 0;
      for (String l : ls) { if (l.equals("RESUME")) resumes++; else if (f.getName().endsWith(".times") && !idx.add(l.split("\t")[0])) dup++; }
      log.println("TIMELINE " + d.getName() + "/" + f.getName() + ": " + ls.size() + " lines, " + resumes + " RESUME, " + dup + " duplicate indexes; first " + (ls.isEmpty() ? "-" : ls.get(0)) + "; last " + (ls.isEmpty() ? "-" : ls.get(ls.size() - 1)));
    } }
    // the game's times in its own log (core standard "Every action's time in the game's files"; tag CCMUEI): the newest
    // log holds a time for (nearly) every action and a session break after the reload; the last time is now
    boolean timesOk = false;
    File newest = null; for (File f : comp) if (f.getName().endsWith(".vlog") && (newest == null || f.lastModified() > newest.lastModified())) newest = f;
    if (newest != null && m.game() != null) {
      SwingUtilities.invokeAndWait(() -> {}); idle(); Thread.sleep(1500);   // the background log write lands
      String txt = ccue.results.GameLog.decode(newest.toPath());
      String key = ccue.results.GameTimes.keyOf(m.game().encodedHistory().get(0));
      String times = ccue.results.LogTimes.collect(txt, "CCMUEI", key);
      int entries = times.isEmpty() ? 0 : times.replaceAll("R[0-9]+,?", "").split(",").length;
      boolean brk = times.matches(".*(^|,)R[0-9]+(,|$).*");
      long last = 0; for (String e : times.split(",")) { int c = e.indexOf(':'); if (c > 0) last = Math.max(last, Long.parseLong(e.substring(c + 1))); }
      timesOk = entries >= Math.min(20, m.game().historySize() / 2) && brk && Math.abs(last - System.currentTimeMillis()) < 600_000;
      log.println("TIMES " + newest.getName() + ": " + entries + " timed of " + m.game().historySize() + " actions, break " + brk + ", last " + java.time.Instant.ofEpochMilli(last) + " ok=" + timesOk);
    } else log.println("TIMES no log file");
    log.println("HISTORY NOW " + (m.game() == null ? 0 : m.game().historySize()));
    List<String> lf = new ArrayList<>(); listFiles(logs, lf);
    log.println("AUTO LOGS " + lf);
    { List<String> dr = ccue.ui.FixedButtons.drift();   // no button moved between presses in any run of questions (core v0.174.0)
      log.println("FIXEDDRIFT " + (dr.isEmpty() ? "OK" : "FAIL " + dr.size() + " " + dr.subList(0, Math.min(5, dr.size()))));
      if (!dr.isEmpty()) handBad = true; }
    log.println(same && logSame && !diceBad && !handBad && timesOk ? "RESULT OK" : "RESULT MISMATCH");
    log.println("DONE");
    Runtime.getRuntime().halt(0);
  }
  /**
   * The game's .vlog against the game: plays on to a step that may be taken back, presses Back, changes seat, writes the
   * log twice more, then reads the log: its last state plus the actions after it must be the game's history, and the
   * seat change must be in it. Prints LOGCHECK OK or LOGCHECK MISMATCH.
   */
  static void logCheck(GameModule gm, CCMUEModule m, RandomPlayer rp) throws Exception {
    boolean backed = false;
    for (int i = 0; i < 200 && !backed && m.game().phase() != Game.Phase.OVER; i++) {
      SwingUtilities.invokeAndWait(() -> { /* none while a restart waits for the Discord sign-in */ if (m.game().decision() == null) return; Action act = rp.choose(m.game()); try { m.act(act); } catch (IllegalArgumentException e) { } });
      idle();
      final int n = m.game().historySize();
      if (n > 2 && !m.game().lastStepRevealed()) {
        String last = m.game().encodedHistory().get(n - 1);
        SwingUtilities.invokeAndWait(m::requestUndo); idle(); backed = m.game().historySize() == n - 1;
        if (backed) {   // Redo puts the step back exactly; then Back again, so the log check below still sees a Back
          boolean could = m.canRedo();
          SwingUtilities.invokeAndWait(m::requestRedo); idle();
          boolean same = m.game().historySize() == n && m.game().encodedHistory().get(n - 1).equals(last) && !m.canRedo();
          log.println("REDOCHECK " + (could && same ? "OK" : "MISMATCH") + ": could=" + could + " back to " + m.game().historySize() + " of " + n + " same step=" + same);
          SwingUtilities.invokeAndWait(m::requestUndo); idle(); backed = m.game().historySize() == n - 1;
        }
      }
    }
    java.lang.reflect.Method cs = CCMUEModule.class.getDeclaredMethod("claimSide", String.class); cs.setAccessible(true);
    SwingUtilities.invokeAndWait(() -> { try { cs.invoke(m, ccmue.ui.ScenarioBrowser.TOP); } catch (Exception e) { e.printStackTrace(log); } });
    idle();
    for (int i = 0; i < 3; i++) { SwingUtilities.invokeAndWait(() -> { /* none while a restart waits for the Discord sign-in */ if (m.game().decision() == null) return; Action act = rp.choose(m.game()); try { m.act(act); } catch (IllegalArgumentException e) { } }); idle(); }
    Class<?> al = Class.forName("ccmue.vassal.AutoLog");
    java.lang.reflect.Method fl = al.getDeclaredMethod("flush"); fl.setAccessible(true);
    java.lang.reflect.Field cur = al.getDeclaredField("current"); cur.setAccessible(true);
    SwingUtilities.invokeAndWait(() -> { try { fl.invoke(null); fl.invoke(null); } catch (Exception e) { e.printStackTrace(log); } });
    File f = (File) cur.get(null);
    if (f == null || !f.isFile()) { log.println("LOGCHECK MISMATCH: no log file (" + f + ")"); return; }
    String text;
    try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f); InputStream in = new VASSAL.tools.io.DeobfuscatingInputStream(z.getInputStream(z.getEntry("savedGame")))) { text = new String(in.readAllBytes(), "UTF-8"); }
    List<String> enc = new ArrayList<>();
    walk(gm, gm.decode(text), enc);
    List<String> hist = null; int adds = 0;
    for (String e : enc) {
      if (e.startsWith("CCMUES\t")) { String[] p = e.substring(7).split("\t", 2); hist = new ArrayList<>(p.length < 2 || p[1].isEmpty() ? List.of() : Arrays.asList(p[1].split("\u0001"))); }
      else if (e.startsWith("CCMUEA\t") && hist != null) hist.add(e.substring(7).split("\t", 2)[1]);
      else if (e.startsWith("PLAYER\t")) adds++;
    }
    List<String> game = m.game().encodedHistory();
    boolean ok = backed && game.equals(hist) && adds > 0;
    log.println("LOGCHECK " + (ok ? "OK" : "MISMATCH") + ": back=" + backed + " log steps=" + (hist == null ? "none" : hist.size()) + " game steps=" + game.size() + " seat changes in log=" + adds + " commands=" + enc.size());
    for (int i = 0; i < 400 && m.game().phase() != Game.Phase.OVER && m.game().banners(Side.TOP) + m.game().banners(Side.BOTTOM) < 2; i++) {   // play on to a banner or two
      SwingUtilities.invokeAndWait(() -> { /* none while a restart waits for the Discord sign-in */ if (m.game().decision() == null) return; Action act = rp.choose(m.game()); try { m.act(act); } catch (IllegalArgumentException e) { } });
      if (i % 10 == 0) idle();
    }
    idle();
    log.println(ccmue.vassal.StepQueueProbe.track(m));   // the Victory Banner track (core BannerTrack)
    log.println(ccmue.vassal.StepQueueProbe.cards(m));   // a landed card clicked away on a zoomed battlefield (core CardLanding)
    // a finished game's log keeps no Vassal password (core RosterScrub, fair-play.md rule 11): concede, then read the log
    java.util.Set<String> before = ccue.vassal.RosterScrub.passwords(text).keySet();
    SwingUtilities.invokeAndWait(() -> { try { m.act(new Action(Action.Type.CONCEDE, "TOP")); } catch (RuntimeException e) { e.printStackTrace(log); } });
    idle();
    SwingUtilities.invokeAndWait(() -> { try { fl.invoke(null); } catch (Exception e) { e.printStackTrace(log); } });
    String after;
    try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f); InputStream in = new VASSAL.tools.io.DeobfuscatingInputStream(z.getInputStream(z.getEntry("savedGame")))) { after = new String(in.readAllBytes(), "UTF-8"); }
    java.util.Set<String> left = new java.util.TreeSet<>(ccue.vassal.RosterScrub.passwords(after).keySet());
    boolean kept = false; for (String id : before) if (!id.isEmpty() && after.contains("PLAYER\t" + id + "\t")) kept = true;
    boolean scrubbed = m.game().phase() == Game.Phase.OVER && !before.isEmpty() && !kept;
    log.println("SCRUBCHECK " + (scrubbed ? "OK" : "MISMATCH") + ": over=" + (m.game().phase() == Game.Phase.OVER) + " passwords before=" + before.size() + " ids after=" + left + " any password kept=" + kept);
    // the game-over window once the board has settled (core GameOver), battle.txt beside the log (core GameFiles), Play again
    javax.swing.JDialog over = null;
    for (int i = 0; i < 80 && over == null; i++) {
      Thread.sleep(250);
      for (Window w : Window.getWindows()) if (w instanceof javax.swing.JDialog && w.isShowing() && "Game over".equals(((javax.swing.JDialog) w).getTitle())) over = (javax.swing.JDialog) w;
    }
    File battle = ccue.vassal.LogNames.beside(f, " battle.txt");
    log.println("GAMEOVERCHECK " + (over != null && battle.isFile() ? "OK" : "MISMATCH") + ": window=" + (over != null) + " battle.txt=" + battle.isFile() + (battle.isFile() ? " lines=" + java.nio.file.Files.readAllLines(battle.toPath()).size() : ""));
    if (over != null) {
      { final javax.swing.JDialog d2 = over; BufferedImage im = new BufferedImage(d2.getWidth(), d2.getHeight(), BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> { Graphics2D g = im.createGraphics(); d2.paint(g); g.dispose(); }); ImageIO.write(im, "png", new File(OUT + "/8_game_over.png")); }
      javax.swing.AbstractButton again = findButton(over, "Play again");
      { java.lang.reflect.Method solo = CCMUEModule.class.getDeclaredMethod("claimSide", String.class); solo.setAccessible(true); SwingUtilities.invokeAndWait(() -> { try { solo.invoke(m, ccmue.ui.ScenarioBrowser.SOLO); } catch (Exception e) { throw new RuntimeException(e); } }); }   // this harness plays both sides: a two-player restart would wait for the Discord sign-in (0.0.161)
      if (again != null) SwingUtilities.invokeAndWait(again::doClick);
      for (int i = 0; i < 40 && (m.game() == null || m.game().phase() == Game.Phase.OVER); i++) { Thread.sleep(250); idle(); }
      boolean fresh = m.game() != null && m.game().phase() != Game.Phase.OVER && m.game().historySize() <= 3;
      log.println("RESTARTCHECK " + (again != null && fresh ? "OK" : "MISMATCH") + ": button=" + (again != null) + " new game steps=" + (m.game() == null ? -1 : m.game().historySize()));
    }
  }
  static javax.swing.AbstractButton findButton(Container c, String text) {
    for (Component x : c.getComponents()) {
      if (x instanceof javax.swing.AbstractButton && text.equals(((javax.swing.AbstractButton) x).getText())) return (javax.swing.AbstractButton) x;
      if (x instanceof Container) { javax.swing.AbstractButton b = findButton((Container) x, text); if (b != null) return b; }
    }
    return null;
  }
  static void walk(GameModule gm, VASSAL.command.Command c, List<String> out) {
    if (c == null) return;
    VASSAL.command.Command inner = c instanceof VASSAL.build.module.BasicLogger.LogCommand ? ((VASSAL.build.module.BasicLogger.LogCommand) c).getLoggedCommand() : null;
    if (inner != null) walk(gm, inner, out);
    else { String e = encodeAlone(gm, c); if (e != null) out.add(e); }
    for (VASSAL.command.Command s : c.getSubCommands()) walk(gm, s, out);
  }
  @SuppressWarnings("unchecked")
  static String encodeAlone(GameModule gm, VASSAL.command.Command c) {   // the command alone, not what is appended to it
    try { java.lang.reflect.Field f = VASSAL.command.Command.class.getDeclaredField("seq"); f.setAccessible(true);
      Object seq = f.get(c); if (!(seq instanceof List) || ((List<?>) seq).isEmpty()) return gm.encode(c);
      List<Object> keep = new ArrayList<>((List<Object>) seq); ((List<Object>) seq).clear();
      try { return gm.encode(c); } finally { ((List<Object>) seq).addAll(keep); } }
    catch (Exception e) { return gm.encode(c); }
  }
  /** Help › Report an issue…: the dialog (no GitHub button, no Add…), then a report sent to a stand-in relay: its zip (log, save, debug details) and picture (core v0.93.0). */
  static void reportTest(GameModule gm, String out) throws Exception {
    Class<?> br = Class.forName("ccmue.vassal.BugReports"), ir = Class.forName("ccue.vassal.IssueReporter");
    java.lang.reflect.Field hf = br.getDeclaredField("HOST"); hf.setAccessible(true); Object host = hf.get(null);
    java.lang.reflect.Field ls = VASSAL.build.module.GameState.class.getDeclaredField("lastSave"); ls.setAccessible(true);
    Object lastBefore = ls.get(gm.getGameState());
    java.lang.reflect.Method rm = br.getDeclaredMethod("reportManually"); rm.setAccessible(true);
    new Thread(() -> SwingUtilities.invokeLater(() -> { try { rm.invoke(null); } catch (Exception e) { e.printStackTrace(log); } })).start();
    Thread.sleep(2500);
    Window dlg = null; for (Window w : Window.getWindows()) if (w instanceof javax.swing.JDialog && w.isShowing() && "Report an issue".equals(((javax.swing.JDialog) w).getTitle())) dlg = w;
    log.println("REPORT DIALOG " + (dlg == null ? "not shown" : ((javax.swing.JDialog) dlg).getTitle() + " " + dlg.getWidth() + "x" + dlg.getHeight()));
    if (dlg != null) {
      BufferedImage im = new BufferedImage(dlg.getWidth(), dlg.getHeight(), BufferedImage.TYPE_INT_RGB);
      final Window d2 = dlg; SwingUtilities.invokeAndWait(() -> { Graphics2D g = im.createGraphics(); d2.paint(g); g.dispose(); });
      ImageIO.write(im, "png", new File(out + "/7_report_dialog.png"));
      List<JButton> rb = new ArrayList<>(); buttons(((javax.swing.JDialog) d2).getContentPane(), rb);
      StringBuilder rs = new StringBuilder(); for (JButton b : rb) rs.append("[").append(b.getText()).append("] ");
      log.println("REPORT BUTTONS " + rs + "; GitHub or Add… offered: " + rs.toString().matches("(?s).*(GitHub|Add…).*"));
      SwingUtilities.invokeAndWait(d2::dispose);
    }
    // a stand-in relay: the report goes there, as it would to the fairplay service
    List<String> sent = java.util.Collections.synchronizedList(new ArrayList<>());
    com.sun.net.httpserver.HttpServer relay = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    relay.createContext("/", ex -> {
      byte[] body = ex.getRequestBody().readAllBytes(); String path = ex.getRequestURI().getPath(), reply; int port = ex.getLocalAddress().getPort();
      if (path.equals("/reports")) {
        java.util.regex.Matcher mm = java.util.regex.Pattern.compile("\"name\":\"([^\"]+)\"").matcher(new String(body, java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder up = new StringBuilder();
        while (mm.find()) up.append(up.length() == 0 ? "" : ",").append("{\"name\":\"").append(mm.group(1)).append("\",\"url\":\"http://127.0.0.1:").append(port).append("/reports/r/files/").append(mm.group(1).replace(" ", "%20")).append("\"}");
        reply = "{\"reportId\":\"r\",\"uploadToken\":\"t\",\"uploads\":[" + up + "]}";
      } else { if (path.contains("/files/")) sent.add(path.substring(path.lastIndexOf('/') + 1).replace("%20", " ") + " " + body.length); reply = path.endsWith("/submit") ? "{\"issue\":1,\"url\":\"https://example.invalid/1\"}" : "{}"; }
      byte[] o = reply.getBytes(java.nio.charset.StandardCharsets.UTF_8); ex.sendResponseHeaders(path.equals("/reports") ? 201 : 200, o.length); ex.getResponseBody().write(o); ex.close();
    });
    relay.start(); String relayWas = System.getProperty("ccue.reportRelay");
    System.setProperty("ccue.reportRelay", "http://127.0.0.1:" + relay.getAddress().getPort());
    java.lang.reflect.Method snd = null; for (java.lang.reflect.Method mm : ir.getDeclaredMethods()) if (mm.getName().equals("send") && mm.getParameterCount() == 11) snd = mm;
    snd.setAccessible(true);
    java.lang.reflect.Method cap = ir.getDeclaredMethod("capture", Window.class); cap.setAccessible(true);
    java.lang.reflect.Method glog = host.getClass().getMethod("gameLog"); glog.setAccessible(true);
    final java.lang.reflect.Method fs = snd; final Runnable fell = () -> log.println("REPORT RELAY failed");
    SwingUtilities.invokeAndWait(() -> { try { fs.invoke(null, host, false, null, "harness", "", "Harness report", "", glog.invoke(host), true, cap.invoke(null, gm.getPlayerWindow()), fell); } catch (Exception e) { e.printStackTrace(log); } });
    for (int i = 0; i < 60 && sent.size() < 2; i++) Thread.sleep(250);
    log.println("REPORT RELAY files " + sent);
    relay.stop(0); if (relayWas == null) System.clearProperty("ccue.reportRelay"); else System.setProperty("ccue.reportRelay", relayWas);
    File rep = new File(ccue.vassal.LogFolders.forGame("Medieval", "CCMUE Logs"), "Reports");
    List<String> lf = new ArrayList<>(); listFiles(rep, lf); log.println("REPORT FILES " + lf);
    File[] dirs = rep.listFiles(); if (dirs != null) java.util.Arrays.sort(dirs); File last = dirs == null || dirs.length == 0 ? null : dirs[dirs.length - 1];
    if (last != null) for (File f : last.listFiles()) if (f.getName().endsWith(".zip")) {
      try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f)) {
        List<String> names = new ArrayList<>(); z.stream().forEach(e -> names.add(e.getName() + " " + e.getSize()));
        log.println("ZIP " + f.getName() + " " + names);
        java.util.zip.ZipEntry ve = z.stream().filter(e -> e.getName().endsWith(".vsav")).findFirst().orElse(null);
        if (ve != null) {
          File tmp = new File(out, "from_report.vsav"); java.nio.file.Files.copy(z.getInputStream(ve), tmp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          VASSAL.command.Command c = gm.getGameState().decodeSavedGame(tmp);
          log.println("REPORT VSAV decodes: " + (c != null) + "; game still marked unsaved as before: " + java.util.Objects.equals(lastBefore, ls.get(gm.getGameState())));
        }
      }
    }
    if (last != null) {
      File dt = new File(last, "Debug details.txt");
      String txt = dt.exists() ? new String(java.nio.file.Files.readAllBytes(dt.toPath()), java.nio.charset.StandardCharsets.UTF_8) : "";
      java.nio.file.Files.write(new File(out, "debug_details.txt").toPath(), txt.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      int n = txt.indexOf("\nActions (") < 0 ? -1 : txt.substring(txt.indexOf("\nActions (")).split("\n").length - 2;
      Object g = Class.forName("ccmue.vassal.CCMUEModule").getMethod("getInstance").invoke(null);
      java.lang.reflect.Field gf = g.getClass().getDeclaredField("game"); gf.setAccessible(true);
      ccmue.engine.Game game = (ccmue.engine.Game) gf.get(g);
      // the listed actions replay the game exactly
      ccmue.engine.Game rp = ccmue.engine.Game.replay(game.scenario, new ArrayList<>(java.util.Arrays.asList(txt.substring(txt.indexOf("\nActions (")).split("\n")).subList(2, 2 + n)));
      log.println("DEBUG DETAILS " + txt.length() + " chars, " + n + " actions of " + game.encodedHistory().size() + "; replays equal: " + (rp != null && rp.encodedHistory().equals(game.encodedHistory()) && rp.log().equals(game.log())));
      log.println("DEBUG HEAD " + txt.substring(0, Math.min(400, txt.length())).replace("\n", " / "));
    }
  }
  static void listFiles(File d, List<String> out) { File[] k = d.listFiles(); if (k == null) return; for (File f : k) { if (f.isDirectory()) listFiles(f, out); else out.add(d.getName() + "/" + f.getName() + " (" + f.length() + " bytes)"); } }
  static boolean browserShown(GameModule gm) { final boolean[] b = { false }; try { SwingUtilities.invokeAndWait(() -> b[0] = find(gm.getPlayerWindow(), "ScenarioBrowser")); } catch (Exception e) { } return b[0]; }
  static boolean find(Container c, String cls) { for (Component k : c.getComponents()) { if (k.getClass().getSimpleName().equals(cls) && k.isShowing()) return true; if (k instanceof Container && find((Container) k, cls)) return true; } return false; }
  static void idle() throws Exception { for (int i = 0; i < 6; i++) { SwingUtilities.invokeAndWait(() -> { }); Thread.sleep(150); } }
  static boolean handBad;
  static void pressShow() throws Exception {
    SwingUtilities.invokeAndWait(() -> { for (Window w : Window.getWindows()) if (w.isShowing() && w instanceof RootPaneContainer) {
      Component b = findText(((RootPaneContainer) w).getLayeredPane(), "Show the"); if (b != null) { ((AbstractButton) b).doClick(); return; } } });
  }
  static Component findText(Container c, String pre) { for (Component x : c.getComponents()) { if (x instanceof AbstractButton && x.isShowing() && String.valueOf(((AbstractButton) x).getText()).startsWith(pre)) return x; if (x instanceof Container) { Component f = findText((Container) x, pre); if (f != null) return f; } } return null; }
  static String manifestRows(Window w) {
    javax.swing.JTree t = (javax.swing.JTree) findType(w, javax.swing.JTree.class); if (t == null) return "no tree";
    final javax.swing.JTree tt = t; try { SwingUtilities.invokeAndWait(() -> { for (int i = 0; i < tt.getRowCount(); i++) tt.expandRow(i); }); } catch (Exception e) { }
    List<String> out = new ArrayList<>(); for (int i = 0; i < t.getRowCount(); i++) out.add(String.valueOf(t.getPathForRow(i).getLastPathComponent())); return out.toString();
  }
  static Component findType(Container c, Class<?> k) { for (Component x : c.getComponents()) { if (k.isInstance(x)) return x; if (x instanceof Container) { Component f = findType((Container) x, k); if (f != null) return f; } } return null; }
  static Component findName(Container c, String n) { for (Component x : c.getComponents()) { if (n.equals(x.getName())) return x; if (x instanceof Container) { Component f = findName((Container) x, n); if (f != null) return f; } } return null; }
  static void snapWindow(Window w, String f) throws Exception {
    SwingUtilities.invokeAndWait(() -> { try {
      BufferedImage im = new BufferedImage(Math.max(1, w.getWidth()), Math.max(1, w.getHeight()), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = im.createGraphics(); ((RootPaneContainer) w).getRootPane().paint(g); g.dispose(); ImageIO.write(im, "png", new File(f));
    } catch (Exception e) { e.printStackTrace(log); } });
  }
  static void snap(GameModule gm, String f) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      try {
        JFrame w = gm.getPlayerWindow(); w.validate();
        BufferedImage im = new BufferedImage(w.getWidth(), w.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics(); w.getRootPane().paint(g); g.dispose();
        ImageIO.write(im, "png", new File(f));
      } catch (Exception e) { e.printStackTrace(log); }
    });
  }
  static void buttons(Container c, List<JButton> out) { for (Component k : c.getComponents()) { if (k instanceof JButton) out.add((JButton) k); if (k instanceof Container) buttons((Container) k, out); } }
  static String texts(Container c) { StringBuilder sb = new StringBuilder(); for (Component k : c.getComponents()) { if (k instanceof JLabel) sb.append(((JLabel) k).getText()).append(" | "); if (k instanceof Container) sb.append(texts((Container) k)); } return sb.toString(); }
  /** Answer VASSAL's dialogs (name, logs…) so the run never waits. */
  static void killDialogs() {
    Thread t = new Thread(() -> {
      while (true) {
        try {
          Thread.sleep(300);
          for (Window w : Window.getWindows()) if (w instanceof JDialog && w.isVisible() && !"Report an issue".equals(((JDialog) w).getTitle()) && !"Game over".equals(((JDialog) w).getTitle()) && findC(((JDialog) w).getContentPane(), "HandBar") == null && !ccmue.ui.I18n.t("ui.diceTray.title").equals(((JDialog) w).getTitle())) {
            JDialog d = (JDialog) w;
            List<JButton> bs = new ArrayList<>(); buttons(d.getContentPane(), bs);
            StringBuilder sb = new StringBuilder(); for (JButton b : bs) sb.append("[").append(b.getText()).append("] ");
            log.println("DIALOG: '" + d.getTitle() + "' " + sb + texts(d.getContentPane()));
            JButton pick = null;
            for (JButton b : bs) { String bt = String.valueOf(b.getText()); if (bt.matches("(?i)ok|finish|yes|close|continue")) { pick = b; break; } }
            final JButton p = pick;
            SwingUtilities.invokeLater(() -> { if (p != null) p.doClick(); else d.dispose(); });
            Thread.sleep(500);
          }
        } catch (Throwable e) { }
      }
    });
    t.setDaemon(true); t.start();
  }
  static Component findC(Container c, String cls) {
    for (Component k : c.getComponents()) {
      if (k.getClass().getSimpleName().equals(cls)) return k;
      if (k instanceof Container) { Component r = findC((Container) k, cls); if (r != null) return r; }
    }
    return null;
  }
  static String desc(Object o) { ccue.ui.DiceRecord.Row r = (ccue.ui.DiceRecord.Row) o; return r.index + " " + r.status + " " + r.side + " line " + r.line + ": " + r.what; }
}
