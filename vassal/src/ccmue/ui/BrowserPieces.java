// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import ccue.ui.PiecesList;
import ccue.ui.PiecesList.Entry;
import ccue.ui.PiecesList.Group;
import ccmue.engine.*;
import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;
import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

/**
 * The scenario chooser's Game pieces list (core PiecesList, v0.157.0; as CCN UE's ScenarioPieces): for each side its units
 * by type with their counts (the commonest first) and its Leaders by name, then the terrain tiles by kind; saved as a text
 * file on request (Mark, 11 Nov 2026: "best offer an option to export a list (text file) of the components").
 */
final class BrowserPieces {
  private BrowserPieces() {}

  static void fill(PiecesList list, Game g) {
    list.groups.clear();
    if (g == null) return;
    for (Side sd : new Side[] { Side.TOP, Side.BOTTOM }) {
      Color c = BoardCanvas.colour(g.scenario.colour.get(sd)); if (c == null || Color.WHITE.equals(c)) c = PiecesList.INK;
      Map<Types.Kind, Integer> by = new LinkedHashMap<>(); Map<Types.Kind, Piece> sample = new HashMap<>();
      List<Piece> leaders = new ArrayList<>();
      int units = 0;
      for (Piece p : g.pieces()) {
        if (p.side != sd || p.gone || p.hex == null || !g.board.onBoard(p.hex)) continue;
        if (p.isLeader()) { leaders.add(p); continue; }
        if (p.kind == null || p.kind.wagon()) continue;
        units++; by.merge(p.kind, 1, Integer::sum); sample.putIfAbsent(p.kind, p);
      }
      list.groups.add(new Group(I18n.side(g, sd) + " — " + I18n.t("ui.pieces.units", units) + (leaders.isEmpty() ? "" : " · " + I18n.t("ui.pieces.leaders", leaders.size())), c, true));
      Group gr = new Group("", c, false); list.groups.add(gr);
      List<Map.Entry<Types.Kind, Integer>> l = new ArrayList<>(by.entrySet());
      l.sort((a, b) -> b.getValue() - a.getValue());
      for (Map.Entry<Types.Kind, Integer> t : l) {
        Piece p = sample.get(t.getKey());
        String name = I18n.kind(t.getKey()) + " (" + t.getKey().name() + ")";
        gr.entries.add(new Entry(BoardCanvas.art(p), null, t.getValue(), I18n.t("ui.pieces.count", t.getValue(), name)).named(name));
      }
      if (!leaders.isEmpty()) {
        List<String> names = new ArrayList<>(); for (Piece x : leaders) names.add(I18n.piece(g, x));
        Entry e = new Entry(BoardCanvas.art(leaders.get(0)), null, leaders.size(), "<b>" + I18n.t("ui.pieces.leadersOf", I18n.side(g, sd), leaders.size()) + "</b><br>" + String.join("<br>", names))
            .named(I18n.t("ui.pieces.leader"));
        e.names = names; gr.entries.add(e);
      }
    }
    // the terrain tiles by kind, the commonest first
    Map<Terrain, Integer> tiles = new LinkedHashMap<>();
    for (Hex h : g.board.allHexes()) { Terrain t = g.board.terrain(h); if (t != Terrain.CLEAR && BoardCanvas.tileFor(t) != null) tiles.merge(t, 1, Integer::sum); }
    int n = 0; for (int v : tiles.values()) n += v;
    if (n > 0) {
      Group head = new Group(I18n.t("ui.pieces.terrain", n), PiecesList.INK, true); list.groups.add(head);
      Group gr = new Group("", PiecesList.INK, false); list.groups.add(gr);
      List<Map.Entry<Terrain, Integer>> l = new ArrayList<>(tiles.entrySet()); l.sort((a, b) -> b.getValue() - a.getValue());
      for (Map.Entry<Terrain, Integer> t : l) {
        String name = I18n.t("terrain." + t.getKey().name());
        gr.entries.add(new Entry(Art.get(BoardCanvas.tileFor(t.getKey())), null, t.getValue(), I18n.t("ui.pieces.count", t.getValue(), name)).asTile().named(name));
      }
    }
  }

  /** The list as text: the module, the battle, then the list. */
  static String text(Game g, PiecesList list) {
    Scenario sc = g.scenario;
    List<String> head = new ArrayList<>(Arrays.asList(I18n.t("ui.pieces.textTitle"), sc.code + "  " + sc.name + (sc.date.isEmpty() ? "" : " (" + sc.date + ")")));
    return list.text(head, (title, k) -> I18n.t("ui.pieces.leadersOf", title, k));
  }
  /** Save the list as a UTF-8 text file the player chooses. */
  static void save(Component parent, Game g, PiecesList list) {
    if (g == null) return;
    java.io.File f = ccue.ui.FilePicker.save(parent, I18n.t("ui.pieces.saveTitle"), null,
        (g.scenario.code + " " + g.scenario.name).replaceAll("[\\\\/:*?\"<>|]", "").trim() + " - " + I18n.t("ui.pieces.fileName") + ".txt");
    if (f == null) return;
    if (!f.getName().contains(".")) f = new java.io.File(f.getParentFile(), f.getName() + ".txt");
    try { java.nio.file.Files.write(f.toPath(), text(g, list).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
    catch (Exception ex) { JOptionPane.showMessageDialog(parent, I18n.t("ui.pieces.saveFailed", ex.getMessage()), I18n.t("ui.pieces.saveTitle"), JOptionPane.WARNING_MESSAGE); }
  }
}
