// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccue.engine.Side;
import ccue.tournament.Schedule;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.swing.*;

/**
 * Tournaments in the module (cc-ue-core docs/tournaments.md): the MT08 schedule the module carries, a player's This
 * round and its locked settings in the browser, a tournament game played out, its log name and forum post, and its
 * replay. Needs a display (xvfb-run). Run from build/mod: java -cp "build/mod:harness-out:$V/*" ccmue.ui.TournamentCheck [shot.png]
 */
public final class TournamentCheck {
  static int fails;
  static void check(String what, boolean ok) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) fails++; }

  public static void main(String[] a) throws Exception {
    java.nio.file.Path tmp = java.nio.file.Files.createTempDirectory("tourn");
    Tournaments.init("0.0.41", tmp);
    Tournaments.today = () -> "2026-12-29";
    List<Schedule> ts = Tournaments.schedules();
    Schedule mt = Tournaments.byId("MT08");
    check("MT08 carried and usable", mt != null && ts.size() >= 1);
    check("MT08 has no problems", mt != null && mt.problems(Tournaments.RULES).isEmpty());
    check("MT08 marked placeholder", mt.placeholder);
    Schedule.Round r1 = mt.round("R1");
    List<Schedule.Slot> sl = mt.slots(r1, "gonzo");
    check("gonzo plays one game in round 1, as Yorkist (BOTTOM)", sl.size() == 1 && "BOTTOM".equals(sl.get(0).side));
    check("side names from the scenario", !Tournaments.RULES.sideName("WOTR02", "TOP").equals("TOP"));

    // who may play a listed player's games (Mark, 29 Dec 2026): signed in with Discord, and their own commandsandcolors.net name
    String[][] acct = { new String[2] };
    Tournaments.account = () -> acct[0];
    check("not signed in: asked to sign in, no one's games", Tournaments.who(mt) == Tournaments.Who.SIGN_IN && Tournaments.me(mt) == null);
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };
    check("signed in, no C&C.net name: asked for it", Tournaments.who(mt) == Tournaments.Who.NEED_CCNET);
    Tournaments.setCcnetName("someoneelse");
    check("a C&C.net name not listed: not a player", Tournaments.who(mt) == Tournaments.Who.NOT_LISTED && Tournaments.me(mt) == null);
    Tournaments.setCcnetName(" GONZO ");
    check("own C&C.net name listed: plays as gonzo", Tournaments.who(mt) == Tournaments.Who.PLAYER && "gonzo".equals(Tournaments.me(mt)));
    acct[0] = new String[] { "ue1:other", "Someone" };
    check("the name stays with its Discord sign-in", Tournaments.who(mt) == Tournaments.Who.NEED_CCNET);
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };
    check("sign-ups open (sign-up page, no round started)", Tournaments.signupOpen(mt) && mt.signup.contains("mt08"));

    // the browser: gonzo picks MT08 round 1
    BufferedImage[] shot = new BufferedImage[1];
    String[] opts = new String[1]; boolean[] lock = new boolean[4];
    SwingUtilities.invokeAndWait(() -> {
      ScenarioBrowser b = new ScenarioBrowser(Scenarios.all().values(), ScenarioBrowser.SOLO, Collections.emptySet(), "0.0.41", (c, s) -> { });
      JFrame f = new JFrame(); f.add(b); f.setSize(1440, 875); f.setVisible(true);
      javax.swing.tree.TreeModel m = b.tree.getModel();
      Object root = m.getRoot(), tn = m.getChild(root, 0);
      lock[0] = tn.toString().contains("MT08") && tn.toString().contains(I18n.t("ui.tourn.signupTag"));
      for (int i = 0; i < m.getChildCount(tn); i++) {
        javax.swing.tree.DefaultMutableTreeNode n = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(tn, i);
        if (n.getUserObject() instanceof ScenarioBrowser.Item && ((ScenarioBrowser.Item) n.getUserObject()).r.id.equals("R1")) b.tree.setSelectionPath(new javax.swing.tree.TreePath(n.getPath()));
      }
      lock[1] = b.sideButtons.get(ScenarioBrowser.BOTTOM).isSelected() && !b.sideButtons.get(ScenarioBrowser.TOP).isEnabled() && !b.sideButtons.get(ScenarioBrowser.SOLO).isEnabled();
      lock[2] = !b.secureDice.isEnabled() && b.lockNote.isVisible() && b.tourBar.isVisible() && !b.signupButton.isVisible() && b.tourWho.getText().contains("gonzo");
      lock[3] = b.details.getText().contains("gileforn") || b.details.getText().contains("Gileforn");
      opts[0] = String.join(",", b.chosenOptions());
      f.validate();
      shot[0] = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(), BufferedImage.TYPE_INT_RGB);
      f.getContentPane().paint(shot[0].getGraphics());
      // a scenario outside the tournament frees the settings again
      javax.swing.tree.DefaultMutableTreeNode other = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(root, 1);
      b.tree.setSelectionPath(new javax.swing.tree.TreePath(((javax.swing.tree.DefaultMutableTreeNode) other.getFirstLeaf()).getPath()));
      lock[3] &= b.sideButtons.get(ScenarioBrowser.SOLO).isEnabled() && !b.lockNote.isVisible() && !b.chosenOptions().toString().contains("TOURNAMENT");
      f.dispose();
    });
    check("tree: Tournament heading first, marked sign-ups open", lock[0]);
    check("round 1: side locked to Yorkist, Solo off", lock[1]);
    check("round 1: dice setting locked, padlock note, You play as gonzo, no Sign up", lock[2]);
    check("This round names the opponent; another scenario frees the settings", lock[3]);
    check("Start carries the tournament option", opts[0].contains("TOURNAMENT:MT08:R1:G1:P0:TOP") && opts[0].contains("SECURE_DICE"));
    if (a.length > 0) javax.imageio.ImageIO.write(shot[0], "png", new java.io.File(a[0]));
    Tournaments.setCcnetName("newcomer");
    boolean[] nl = new boolean[1]; BufferedImage[] shot2 = new BufferedImage[1];
    SwingUtilities.invokeAndWait(() -> {
      ScenarioBrowser b = new ScenarioBrowser(Scenarios.all().values(), ScenarioBrowser.SOLO, Collections.emptySet(), "0.0.41", (c, s) -> { });
      JFrame f = new JFrame(); f.add(b); f.setSize(1440, 875); f.setVisible(true);
      javax.swing.tree.TreeModel m = b.tree.getModel(); Object tn = m.getChild(m.getRoot(), 0);
      javax.swing.tree.DefaultMutableTreeNode n = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(tn, 1);
      b.tree.setSelectionPath(new javax.swing.tree.TreePath(n.getPath()));
      nl[0] = b.signupButton.isVisible() && !b.lockNote.isVisible() && b.sideButtons.get(ScenarioBrowser.SOLO).isEnabled() && !b.chosenOptions().toString().contains("TOURNAMENT");
      f.validate(); shot2[0] = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(), BufferedImage.TYPE_INT_RGB); f.getContentPane().paint(shot2[0].getGraphics());
      f.dispose();
    });
    check("someone not listed: Sign up shown, nothing locked, no tournament option", nl[0]);
    if (a.length > 1) javax.imageio.ImageIO.write(shot2[0], "png", new java.io.File(a[1]));
    Tournaments.setCcnetName("gonzo");

    // a tournament game played out
    Set<String> o = new TreeSet<>(Arrays.asList(opts[0].split(","))); o.remove("SECURE_DICE");
    Scenario sc = Scenario.parse(Scenarios.text("WOTR02"));
    Random rnd = new Random(8); Game g = new Game(sc, rnd); RandomPlayer pl = new RandomPlayer(rnd);
    g.start(o);
    int steps = 0;
    while (g.phase() != Game.Phase.OVER && steps < 20000) { try { g.apply(pl.choose(g)); } catch (IllegalArgumentException e) { } steps++; }
    check("game finished", g.phase() == Game.Phase.OVER);
    check("log name", "MT08-R1-G1-Gileforn-v-gonzo".equals(Tournaments.logName(g)));
    String post = Tournaments.forumPost(g);
    System.out.println(post);
    check("forum post names both players with sides and banners", post != null && post.contains("Gileforn (" + Tournaments.RULES.sideName("WOTR02", "TOP") + "): " + g.banners(Side.TOP))
        && post.contains("gonzo (" + Tournaments.RULES.sideName("WOTR02", "BOTTOM") + "): " + g.banners(Side.BOTTOM)));
    Game rep = Game.replay(sc, g.encodedHistory());
    check("replays with the tournament option", rep.log().equals(g.log()) && Tournaments.logName(rep) != null);
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
