// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.Game;
import ccmue.engine.Piece;
import ccmue.engine.Scenario;
import ccmue.engine.Board.Hex;
import ccue.engine.Msg;
import ccue.engine.Side;
import java.awt.Color;
import java.awt.Component;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Medieval's Victory Banner track (core {@link ccue.ui.BannerTrack}, standards "The Victory Banner track"): a click on a
 * side's banner count opens it, a second closes it. Units and leaders lost show as their block on the army's colour; any
 * other banner (a camp, a unit off the far edge, a relic, a gate, a capture) as the side's banner with its reason on
 * hover; the turn under each. Hold objectives held now come last, with an hourglass and the objective's name.
 */
final class BannerTrackCcm {
  private BannerTrackCcm() {}

  static void toggle(Component near, GamePanel panel, Side s) {
    if (!ccue.ui.BannerTrack.isOpen(s) && panel.c.game() == null) return;
    ccue.ui.BannerTrack.toggle(near, panel, s, host(panel, s));
  }
  static void refreshAll() { ccue.ui.BannerTrack.refreshAll(); }
  static void closeAll() { ccue.ui.BannerTrack.closeAll(); }

  static ccue.ui.BannerTrack.Host host(GamePanel panel, Side s) {
    return new ccue.ui.BannerTrack.Host() {
      @Override public boolean numeral() { return !BoardCanvas.figures(); }   // the numeral wherever the board shows it (core v0.199.0)   // Labels and One block: Medieval's numeral (core v0.197.1)
      Game g() { return panel.c.game(); }
      @Override public String title() { Game g = g(); return I18n.t("ui.track.title", g == null ? "" : I18n.side(g, s)); }
      @Override public Color sideColor() { return panel.board.sideColor(s); }
      @Override public int needed() { Game g = g(); return g == null ? 0 : g.bannersNeeded(); }
      @Override public int count() { Game g = g(); return g == null ? 0 : g.banners(s); }
      @Override public BufferedImage banner() { Game g = g(); return g == null ? null : BoardCanvas.bannerImage(g, s); }
      @Override public List<ccue.ui.BannerTrack.Slot> won() {
        Game g = g(); List<ccue.ui.BannerTrack.Slot> out = new ArrayList<>(); if (g == null) return out;
        List<Msg> log = g.bannerLog(s); List<Integer> turns = g.bannerTurns(s);
        int keep = Math.max(0, g.banners(s) - heldCount(g, s));   // banners held now are shown as held; a lost camp or hold took its banner back
        for (int i = 0; i < log.size() && out.size() < keep; i++) {
          Msg m = log.get(i);
          if ("banner.hold".equals(m.key)) continue;   // shown as held (below) while held
          String turn = i < turns.size() ? I18n.t("ui.track.turn", turns.get(i)) : null;
          Piece p = m.args.length > 0 && m.args[0] instanceof Msg.P && ("banner.piece".equals(m.key)) ? piece(g, ((Msg.P) m.args[0]).id) : null;
          if (p != null) {
            String tip = p.isLeader() ? I18n.t("ui.track.leader", I18n.piece(g, p)) : I18n.t("ui.track.unit", I18n.piece(g, p));
            out.add(ccue.ui.BannerTrack.Slot.unit(BoardCanvas.art(p), panel.board.sideColor(p.side), p.isLeader() ? null : String.valueOf(strengthAtLastCombat(g, p)), turn, tip));
          } else out.add(ccue.ui.BannerTrack.Slot.banner(turn, I18n.r(g, m)));
        }
        while (out.size() < keep) out.add(ccue.ui.BannerTrack.Slot.banner(null, I18n.t("ui.track.banner")));
        return out;
      }
      @Override public List<ccue.ui.BannerTrack.Slot> held() {
        Game g = g(); List<ccue.ui.BannerTrack.Slot> out = new ArrayList<>(); if (g == null) return out;
        for (Map.Entry<Integer, Side> e : g.heldView().entrySet()) {
          if (e.getValue() != s || g.turn() == 0) continue;   // before the first turn the set-up holds are shown on the bar only
          Scenario.Hold hd = g.scenario.holds.get(e.getKey());
          String name = holdName(g, hd);
          for (int i = 0; i < hd.banners; i++) out.add(ccue.ui.BannerTrack.Slot.held(null, name, I18n.t("ui.track.held", name)));
        }
        return out;
      }
    };
  }
  /** Banners held now through hold objectives (counted in Game.banners once the turns have begun). */
  static int heldCount(Game g, Side s) {
    if (g.turn() == 0) return 0;
    int n = 0;
    for (Map.Entry<Integer, Side> e : g.heldView().entrySet()) if (e.getValue() == s) n += g.scenario.holds.get(e.getKey()).banners;
    return n;
  }
  /** The unit's strength at the start of the combat that eliminated it, before that combat's hits and any retreat
   *  losses (Mark, 31 Dec 2026: "number displayed is the full strength rather than strength at start of it's final
   *  combat"): the blocks it kept after its last loss before the enemy's roll that began the fatal combat. */
  static int strengthAtLastCombat(Game g, Piece p) {
    List<Msg> l = g.logMsgs(); int e = -1;
    for (int i = l.size() - 1; i >= 0; i--) if ("log.eliminated".equals(l.get(i).key) && is(l.get(i), p)) { e = i; break; }
    if (e < 0) return p.startBlocks;
    int r = -1;   // the enemy's roll that began it: the latest roll before the elimination by any piece but this one
    for (int i = e - 1; i >= 0; i--) if ("log.roll".equals(l.get(i).key) && !is(l.get(i), p)) { r = i; break; }
    if (r < 0) r = e;
    for (int i = r - 1; i >= 0; i--) { Msg x = l.get(i); if ("log.loses".equals(x.key) && is(x, p) && x.args.length > 2 && x.args[2] instanceof Integer) return (Integer) x.args[2]; }
    return p.startBlocks;
  }
  static boolean is(Msg m, Piece p) { return m.args.length > 0 && m.args[0] instanceof Msg.P && ((Msg.P) m.args[0]).id == p.id; }
  static Piece piece(Game g, int id) { try { return g.piece(id); } catch (IllegalArgumentException e) { return null; } }
  /** The objective's name on the battlefield (the scenario's label on its first hex), else a plain word. */
  static String holdName(Game g, Scenario.Hold hd) {
    for (Hex h : hd.hexes) { String l = g.scenario.labels.get(h); if (l != null && !l.isEmpty()) return I18n.text().scenarioText(g, "label." + h, l); }
    return I18n.t("ui.track.objective");
  }
}
