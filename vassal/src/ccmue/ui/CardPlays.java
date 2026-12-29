// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.Card;
import ccmue.engine.Board.Flank;
import ccmue.engine.Game;
import ccmue.ui.ViewOptions.Opt;
import ccue.engine.Msg;
import ccue.engine.Side;
import ccue.ui.CardLanding;
import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Set;

/**
 * Cards played land on the battlefield (core CardLanding, v0.122.0; core standard "A played card lands where it acts";
 * Fable's review of Mark's first Medieval game, 29 Dec 2026: "A played card does not land on the battlefield"). A Command
 * card flies in from its player's edge and lands over the section it orders (the middle for several or none), then
 * waits for a click (or a drag aside); the other side's next card sends it off. In a film, and for this player's own
 * card against a computer or an online opponent, it goes by itself.
 */
final class CardPlays extends CardLanding<Side, CardPlays.Play> {
  static final class Play extends CardLanding.Play<Side> {
    final Card card;
    Play(BufferedImage im, Side side, Card card) { super(im, side, true); this.card = card; }
  }

  final BoardCanvas bc;
  /** The log seen so far (lines and steps) and the game it belongs to: only lines new since the last refresh land. */
  int seenLog = -1, seenHist = -1; Game seenGame;

  CardPlays(BoardCanvas bc) { this.bc = bc; }

  /** On refresh: the cards named as played in the log lines since the last call. Nothing lands for lines already there
   *  when a game is opened, stepped through as a log, or jumped (an undo, a catch-up of several steps). */
  void update(Game g, boolean replaying) {
    if (g == null) return;
    List<Msg> lm = g.logMsgs(); int n = lm.size(), h = g.historySize();
    boolean jump = seenLog < 0 || replaying || g != seenGame || n < seenLog || h < seenHist || h - seenHist > 3;
    if (jump) { if (g != seenGame || n < seenLog || h < seenHist || replaying) { plays.clear(); rects.clear(); } seenGame = g; seenLog = n; seenHist = h; return; }
    boolean anim = animate(); long now = now();
    for (int i = seenLog; i < n; i++) {
      Msg m = lm.get(i); Object[] a = m.args;
      switch (m.key) {
        case "log.turn": sendOffAll(); break;
        case "log.plays": case "log.playsAsScout":
          if (a.length > 1 && a[0] instanceof Side && a[1] instanceof Card) command((Side) a[0], (Card) a[1], now, anim);
          break;
        default:
      }
    }
    seenGame = g; seenLog = n; seenHist = h;
    release(now);
    startTimer();
  }

  void command(Side s, Card c, long now, boolean anim) {
    for (Play p : plays) if (p.offAt == 0 && p.side != s && !p.auto) sendOff(p);   // the other side's card has had its turn
    if (plays.stream().anyMatch(p -> p.auto && p.side != s)) release(now);
    Controller ctl = bc.panel == null ? null : bc.c;
    boolean mine = ctl != null && ctl.canAct(s) && !ctl.isHotSeat();
    boolean auto = bc.film || mine;   // a film: nobody clicks; this player's own card against a person elsewhere or the computer
    if (auto && !anim) return;   // nothing moves: the card is in the In Play area already
    BufferedImage im = CardFaces.image(c); if (im == null) return;
    Play p = new Play(im, s, c);
    p.t0 = anim ? now : now - FLY_MS;
    p.auto = auto;
    plays.add(p);
  }

  /** The section a card orders, or null for several or none (Leadership's own; a section card ordering one section). */
  static Flank sectionOf(Card c) {
    if (c == null) return null;
    Flank lf = c.leadershipFlank(); if (lf != null) return lf;
    if (!c.section()) return null;
    Flank only = null; int k = 0;
    for (Flank f : Flank.values()) if (c.orders(f) != 0) { only = f; k++; }
    return k == 1 ? only : null;
  }

  // ---------------------------------------------------------------- CardLanding's hooks

  @Override protected double boardW() { return bc.boardW(); }
  @Override protected double boardH() { return bc.boardH(); }
  @Override protected double hexR() { return BoardCanvas.R; }
  @Override protected boolean down(Side s) { return (s == Side.BOTTOM) != bc.flipped; }
  @Override protected Color sideColor(Side s) { return bc.sideColor(s); }
  @Override protected double placeX(Play p, Set<Long> used) {
    Flank f = sectionOf(p.card);
    double frac = 0.5;
    if (f == Flank.LEFT || f == Flank.RIGHT) frac = (f == Flank.LEFT) == (p.side == Side.BOTTOM) ? 0.18 : 0.82;   // the side's own left and right, on the board
    if (bc.flipped) frac = 1 - frac;
    double x = frac * boardW(), step = cardH() * 0.75;
    for (int k = 0; k < 6 && used.contains(Math.round(x)); k++) x += (k % 2 == 0 ? 1 : -1) * step * (k / 2 + 1);   // side by side on one place
    return x;
  }
  @Override protected boolean animate() { return ViewOptions.on(Opt.ANIMATION); }
  @Override protected String acknowledgeText() { return I18n.t("ui.cardplay.acknowledge"); }
  @Override protected boolean film() { return bc.film; }
  @Override protected void repaint() { bc.repaint(); }
  @Override protected javax.swing.JComponent board() { return bc; }
  /** The card is drawn in board units (zoomed, panned, tilted): a click is taken to the board before it is tested. Without
   *  this a click hit the card only at zoom 1 and no pan, and fell through to the hex below (Mark, 29 Dec 2026). */
  @Override protected boolean hits(Rectangle2D r, Point at) { return bc.hitsUpright(r, at.x, at.y); }
  @Override protected Point2D toScreen(double x, double y) { return bc.toScreen(x, y); }
  @Override protected double scaleAt(Point2D b) { return bc.scaleAt(b); }
  /** The In Play area beside the battlefield: a card dropped there, or sent off, goes to its place in it. */
  @Override protected javax.swing.JComponent cornerTarget() { return bc.panel == null || bc.film ? null : bc.panel.table; }
  @Override protected Rectangle cornerSlot(Play p) { return bc.panel == null || bc.film ? null : new Rectangle(bc.panel.table.play); }
  @Override protected void repaintTable() { if (bc.panel != null) bc.panel.table.repaint(); }
}
