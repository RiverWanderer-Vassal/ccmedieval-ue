// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
// New scenario (from CCA UE's EditorCheck): the editor places terrain, units and Leaders by clicks on its battlefield and
// saves text that plays; a copy of a scenario saves with the same battle. Run under xvfb; -Dshot=<png> keeps a picture.
//   xvfb-run java -cp "out:build/mod:$V/*" ccmue.ui.EditorCheck
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Board.Hex;
import ccmue.engine.Types.Kind;
import ccue.engine.Side;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.util.*;
import javax.swing.*;

public final class EditorCheck {
  static int checks;
  public static void main(String[] a) throws Exception {
    Class.forName("java.awt.event.MouseEvent");   // its class set-up takes the toolkit's lock: done here, off the event thread
    Map<String, String> saved = new LinkedHashMap<>();
    SwingUtilities.invokeAndWait(() -> {
      ScenarioEditor e = ScenarioEditor.open(null, null, "Tester", (code, t) -> { saved.put(code, t); return "memory"; });
      e.validate(); e.render();
      e.tool.setSelectedItem(ScenarioEditor.T_TERRAIN); e.terrainBox.setSelectedItem(Board.Terrain.HILL); click(e, Board.parse("6,4"));
      e.tool.setSelectedItem(ScenarioEditor.T_UNIT); e.sideBox.setSelectedItem(Side.TOP); e.kindBox.setSelectedItem(Kind.HC); click(e, Board.parse("4,2"));
      e.sideBox.setSelectedItem(Side.BOTTOM); e.kindBox.setSelectedItem(Kind.M); click(e, Board.parse("5,8"));
      e.tool.setSelectedItem(ScenarioEditor.T_LEADER); e.leaderName.setText("Attila the Hun"); e.sideBox.setSelectedItem(Side.TOP); click(e, Board.parse("4,2"));
      e.nameF.setText("Test battle");
      e.tokens.get(Side.TOP).setValue(3); e.sheet.get(Side.BOTTOM).setSelectedItem("CRUSADER");
      e.save();
      check(saved.size() == 1, "saved once");
      String text = saved.values().iterator().next();
      Scenario sc = Scenario.parse(text);
      check(sc.units.size() == 2 && sc.leaders.size() == 1 && sc.terrain.get(Board.parse("6,4")) == Board.Terrain.HILL, "two units, a Leader and a hill: " + sc.units.size() + "/" + sc.leaders.size() + "/" + sc.terrain);
      check(sc.units.get(0).art.startsWith("hun_") && sc.units.get(1).art.startsWith("byz_") && sc.leaders.get(0).art.startsWith("hun_"), "art from each side's army: " + sc.units.get(0).art + " " + sc.units.get(1).art + " " + sc.leaders.get(0).art);
      check(sc.tokens.get(Side.TOP) == 3 && "CRUSADER".equals(sc.sheet.get(Side.BOTTOM)), "tokens and Inspired Action sheet written: " + text);
      check(ScenarioWriter.saved(sc) && sc.name.equals("Test battle") && sc.designer.equals("Tester") && sc.problems.isEmpty(), "My scenarios, named, no problems");
      new Game(sc, new Random(1)).start();
      checks++;
      String shot = System.getProperty("shot");
      if (shot != null) { e.setSize(1400, 860); e.validate(); e.render(); e.validate(); java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(e.getWidth(), e.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB); Graphics2D g = im.createGraphics(); e.getRootPane().paint(g); g.dispose(); try { javax.imageio.ImageIO.write(im, "png", new java.io.File(shot)); } catch (Exception x) { } }
      e.dispose();
      // a copy of a scenario: the same battle
      saved.clear();
      String src = Scenarios.text("001");
      ScenarioEditor c = ScenarioEditor.open(null, src, "Tester", (code, t) -> { saved.put(code, t); return "memory"; });
      c.save();
      Scenario a1 = Scenario.parse(src), b1 = Scenario.parse(saved.values().iterator().next());
      check(a1.units.size() == b1.units.size() && a1.leaders.size() == b1.leaders.size() && a1.terrain.equals(b1.terrain) && a1.specialRules.equals(b1.specialRules)
          && a1.tokens.equals(b1.tokens) && a1.sheet.equals(b1.sheet) && ScenarioWriter.saved(b1), "a copy keeps the battle");
      c.dispose();
    });
    System.out.println("EDITOR OK: " + checks + " checks");
    System.exit(0);
  }
  static void click(ScenarioEditor e, Hex h) {
    Point2D b = e.probe.centre(h); Point2D p = e.probe.toScreen(b.getX(), b.getY());
    int ox = Math.max(0, (e.board.getWidth() - e.board.getIcon().getIconWidth()) / 2);
    e.click(new MouseEvent(e.board, MouseEvent.MOUSE_PRESSED, 0, 0, (int) p.getX() + ox, (int) p.getY(), 1, false, MouseEvent.BUTTON1));
  }
  static void check(boolean ok, String what) { if (!ok) { System.out.println("FAIL: " + what); System.exit(1); } checks++; }
}
