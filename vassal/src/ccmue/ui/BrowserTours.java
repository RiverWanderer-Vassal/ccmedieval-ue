// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import ccmue.engine.*;
import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;
import java.util.*;

/**
 * The scenario browser's tours of a battle before it is played (as CCN UE's Objectives, Units, Leaders and Terrain
 * tours): each step lights hexes on the preview and says what they are. Built from the scenario as set out; a unit
 * hidden in ambush is never shown.
 */
final class BrowserTours {
  private BrowserTours() {}
  enum Kind { OBJECTIVES, UNITS, LEADERS, TERRAIN }
  /** A step: the hexes to light and its text (HTML, no html tag). */
  static final class Step { final List<Hex> hexes; final String text; Step(List<Hex> h, String t) { hexes = h; text = t; } }

  static String name(Kind k) { return I18n.t("ui.browser.tours." + k.name().toLowerCase(Locale.ROOT)); }

  static List<Step> steps(Game g, Kind k) {
    List<Step> l = new ArrayList<>();
    Scenario sc = g.scenario;
    switch (k) {
      case OBJECTIVES: {
        String date = I18n.text().scenarioPart(sc, "date");
        String name = I18n.text().scenarioPart(sc, "name") + (date == null || date.isEmpty() ? "" : " — " + date);
        l.add(new Step(Collections.emptyList(), I18n.t("ui.tour.overview", BattleNotes.esc(name), I18n.side(g, sc.first), sc.banners)));
        for (Scenario.Hold h : sc.holds)
          l.add(new Step(new ArrayList<>(h.hexes), h.side == null ? I18n.t("ui.browser.tours.hold", h.banners) : I18n.t("ui.browser.tours.holdSide", h.banners, I18n.side(g, h.side))));
        if (sc.specialRules.isEmpty()) l.add(new Step(Collections.emptyList(), I18n.t("ui.tour.noRules")));
        for (int i = 0; i < sc.specialRules.size(); i++) l.add(new Step(Collections.emptyList(), I18n.t("ui.tour.rule", i + 1, BattleNotes.esc(I18n.text().scenarioPart(sc, "rule." + (i + 1))))));
        break;
      }
      case UNITS: {   // each unit type, side by side: first mover's army first
        for (Side s : new Side[] { sc.first, sc.first.other() }) {
          Map<Types.Kind, List<Piece>> by = new LinkedHashMap<>();
          for (Piece p : g.pieces()) if (p.side == s && !p.gone && !p.isLeader() && !p.hidden && p.hex != null) by.computeIfAbsent(p.kind, x -> new ArrayList<>()).add(p);
          for (Map.Entry<Types.Kind, List<Piece>> e : by.entrySet()) {
            List<Hex> hs = new ArrayList<>(); for (Piece p : e.getValue()) hs.add(p.hex);
            l.add(new Step(hs, I18n.t("ui.browser.tours.unitCount", I18n.side(g, s), e.getValue().size()) + "<br>" + MiniAid.unit(g, e.getValue().get(0))));
          }
        }
        break;
      }
      case LEADERS: {
        for (Side s : new Side[] { sc.first, sc.first.other() })
          for (Piece p : g.pieces()) if (p.side == s && !p.gone && p.isLeader() && !p.hidden && p.hex != null) {
            Piece u = g.unitAt(p.hex);
            String t = "<b>" + BattleNotes.esc(I18n.piece(g, p)) + "</b> · " + BattleNotes.esc(I18n.side(g, s));
            if (u != null && u != p) t += "<br>" + I18n.t("ui.browser.tours.with", BattleNotes.esc(I18n.piece(g, u)));
            l.add(new Step(Collections.singletonList(p.hex), t));
          }
        break;
      }
      case TERRAIN: {
        Map<Terrain, List<Hex>> by = new TreeMap<>();
        for (Hex h : g.board.allHexes()) { Terrain t = g.board.terrain(h); if (t != Terrain.CLEAR) by.computeIfAbsent(t, x -> new ArrayList<>()).add(h); }
        for (Map.Entry<Terrain, List<Hex>> e : by.entrySet()) {
          String t = MiniAid.terrain(g, e.getValue().get(0));
          if (t.isEmpty()) t = "<b>" + I18n.t("terrain." + e.getKey().name()) + "</b>";
          l.add(new Step(e.getValue(), t));
        }
        break;
      }
    }
    return l;
  }
}
