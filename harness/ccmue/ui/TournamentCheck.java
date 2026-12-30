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

  static byte[] sha(String t) { try { return java.security.MessageDigest.getInstance("SHA-256").digest(t.getBytes(java.nio.charset.StandardCharsets.UTF_8)); } catch (Exception e) { throw new RuntimeException(e); } }

  public static void main(String[] a) throws Exception {
    java.nio.file.Path tmp = java.nio.file.Files.createTempDirectory("tourn");
    Tournaments.init("0.0.41", tmp);
    Tournaments.P.today = () -> "2026-12-29";
    List<Schedule> ts = Tournaments.schedules();
    Schedule mt = Tournaments.byId("MT08");
    check("MT08 carried and usable", mt != null && ts.size() >= 1);
    check("MT08 has no problems", mt != null && mt.problems(Tournaments.RULES).isEmpty());
    check("MT08 marked placeholder", mt.placeholder);
    Schedule real = mt;
    // the checks below play MT08 as if the organiser had published it (a placeholder's pairings are no one's real games)
    Tournaments.P.feed = new ccue.tournament.Feed("CCM", null, new String[] { "MT08.tournament.json" },
      n -> Scenarios.read("ccmue/scenarios/" + n).replace("\"placeholder\": true", "\"placeholder\": false"));
    mt = Tournaments.byId("MT08");
    check("published copy for the checks", mt != null && !mt.placeholder);
    Schedule.Round r1 = mt.round("R1");
    List<Schedule.Slot> sl = mt.slots(r1, "gonzo");
    check("gonzo plays one game in round 1, as Yorkist (BOTTOM)", sl.size() == 1 && "BOTTOM".equals(sl.get(0).side));
    check("side names from the scenario", !Tournaments.RULES.sideName("WOTR02", "TOP").equals("TOP"));

    // who may play a listed player's games (Mark, 29 Dec 2026): signed in with Discord, and their own commandsandcolors.net name
    String[][] acct = { new String[2] };
    Tournaments.P.account = () -> acct[0];
    // each Discord sign-in's secret (in the module: core Identity.secret of the account identity)
    Tournaments.P.secret = pu -> acct[0] == null || acct[0][0] == null ? null : sha(acct[0][0] + "/" + pu);
    Map<String, String> web = new HashMap<>();
    Tournaments.P.fetch = web::get;
    Tournaments.P.registry = "https://berthier.test/tournaments/";
    check("not signed in: asked to sign in, no one's games", Tournaments.who(mt) == ccue.tournament.Players.Who.SIGN_IN && Tournaments.me(mt) == null);
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };
    check("signed in, no C&C.net name: asked for it", Tournaments.who(mt) == ccue.tournament.Players.Who.NEED_CCNET);
    Tournaments.P.setCcnetName("someoneelse");
    check("a C&C.net name not listed: not a player", Tournaments.who(mt) == ccue.tournament.Players.Who.NOT_LISTED && Tournaments.me(mt) == null);
    Tournaments.P.setCcnetName(" GONZO ");
    String code = Tournaments.code(mt);
    check("a code like UE-7KQ2MD, the same each time", code != null && code.matches("UE-[0-9A-HJKMNP-TV-Z]{6}") && code.equals(Tournaments.code(mt)));
    acct[0] = new String[] { "ue1:zzz", "Other" };
    check("another sign-in has another code", !code.equals(Tournaments.code(mt)));
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };
    check("own C&C.net name listed, post not shown to be theirs: can't play yet", Tournaments.who(mt) == ccue.tournament.Players.Who.NEED_PROOF && Tournaments.me(mt) == null);
    // the forum thread (Kunena, as on commandsandcolors.net): the author's profile link in each post's header, before the message
    String forum = mt.links.get("forum"), u = "https://www.commandsandcolors.net/medieval/forum/user/";
    String page1 = "<html><div class='kmsg'><a href=\"" + forum + "#1309\">#1309</a> by <a href=\"" + u + "629-mark-mcg.html\">Mark-McG</a><div>New tournament</div></div>"
      + "<a href=\"#1313\">#1313</a> by <a href=\"" + u + "645-toganalper.html\">toganalper</a><div>Count me in. gonzo's code is " + code + "</div>"
      + "<a href=\"#1314\">#1314</a> by <a href=\"" + u + "645-toganalper.html\">toganalper</a><div>I am <a href=\"" + u + "667-gonzo.html\">gonzo</a> " + code + "</div>"
      + "<a href=\"#1316\">#1316</a> by <a href=\"" + u + "667-gonzo.html\">gonzo</a><div>I am in. GMT-5 UE-AAAAAA</div>"
      + "<a href=\"#1317\">#1317</a> by <a href=\"" + u + "676-gileforn.html\">Gileforn</a><div><blockquote>gonzo wrote: " + code + "</blockquote> ok</div>"
      + "<a href=\"" + forum + "?start=6\">2</a></html>";
    web.put(forum, page1);
    Tournaments.P.check(mt);
    check("the code in someone else's post, or a profile link in a message, or a quote: not proof", Tournaments.who(mt) == ccue.tournament.Players.Who.NEED_PROOF);
    web.put(forum + "?start=6", "<a href=\"#1330\">#1330</a> by <a href=\"" + u + "667-gonzo.html\">gonzo</a><div>Edited: my code " + code.toLowerCase(Locale.ROOT).replace("ue-", "ue - ") + "</div>");
    Tournaments.P.check(mt);
    check("the code in gonzo's own post (on page 2): plays as gonzo", Tournaments.who(mt) == ccue.tournament.Players.Who.PLAYER && "gonzo".equals(Tournaments.me(mt)));
    web.clear(); Tournaments.P.regs.clear();
    check("remembered without looking again", Tournaments.who(mt) == ccue.tournament.Players.Who.PLAYER);
    check("the placeholder MT08: signed up, pending, no games offered", Tournaments.who(real) == ccue.tournament.Players.Who.PENDING && Tournaments.me(real) == null);
    // signed up on the forum, not yet in the schedule's players: pending (Mark 29 Dec 2026), white text in the post is still words
    acct[0] = new String[] { "ue1:late", "Late" };
    Tournaments.P.setCcnetName("LateComer");
    web.put(forum, "<a href=\"#1340\">#1340</a> by <a href=\"" + u + "690-latecomer.html\">LateComer</a><div>Me too please GMT<br><span style=\"color: #ffffff;\">" + Tournaments.code(mt) + " (module experiment - please ignore)</span></div>");
    Tournaments.P.check(mt);
    check("code found in a post by a player not in the list yet: pending, not playing", Tournaments.who(mt) == ccue.tournament.Players.Who.PENDING && Tournaments.P.proven(mt) && Tournaments.me(mt) == null);
    web.clear();
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };
    // a Tournament Director's confirmation on Discord counts too (Berthier's list)
    acct[0] = new String[] { "ue1:tog", "Tog" };
    Tournaments.P.setCcnetName("toganalper");
    check("toganalper not yet shown", Tournaments.who(mt) == ccue.tournament.Players.Who.NEED_PROOF);
    web.put("https://berthier.test/tournaments/MT08", "{\"tournament\":\"MT08\",\"players\":[{\"name\":\"Toganalper\",\"code\":\"" + Tournaments.code(mt) + "\",\"confirmed\":false},{\"name\":\"x\",\"code\":null,\"confirmed\":true}]}");
    Tournaments.P.check(mt);
    check("registered on Discord but not confirmed: still not shown", Tournaments.who(mt) == ccue.tournament.Players.Who.NEED_PROOF);
    web.put("https://berthier.test/tournaments/MT08", "{\"tournament\":\"MT08\",\"players\":[{\"name\":\"Toganalper\",\"code\":\"" + Tournaments.code(mt) + "\",\"confirmed\":true}]}");
    Tournaments.P.check(mt);
    check("confirmed by a Tournament Director: plays as toganalper", Tournaments.who(mt) == ccue.tournament.Players.Who.PLAYER && "toganalper".equals(Tournaments.me(mt)));
    web.clear(); Tournaments.P.regs.clear();
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };

    // a tournament run on Discord: players register a name, play at once, a director confirms later
    String dj = Scenarios.read("ccmue/scenarios/MT08.tournament.json").replace("\"MT08\"", "\"DT01\"").replace("\"placeholder\": true", "\"placeholder\": false").replaceFirst("\"host\"\\s*:\\s*\\{[^}]*\\}", "\"host\": { \"site\": \"discord\", \"signup\": \"https://discord.com/channels/1/2\" }");
    Schedule dt = Schedule.parse(dj);
    check("Discord tournament reads", dt != null && Schedule.DISCORD.equals(dt.idKind) && "DT01".equals(dt.id));
    check("not registered: asked to register", Tournaments.who(dt) == ccue.tournament.Players.Who.REGISTER && Tournaments.me(dt) == null);
    check("the line to post", ccue.tournament.SignupProof.registerLine("DT01", " gonzo  the great ", "UE-ABCDEF").equals("register DT01 gonzo the great UE-ABCDEF"));
    String dc = Tournaments.code(dt);
    check("a code for each tournament", !dc.equals(code));
    web.put("https://berthier.test/tournaments/DT01", "{\"tournament\":\"DT01\",\"players\":[{\"name\":\"gonzo\",\"code\":\"" + code + "\",\"confirmed\":true}]}");
    Tournaments.P.check(dt);
    check("someone else's code (copied from another tournament) doesn't count", Tournaments.who(dt) == ccue.tournament.Players.Who.REGISTER);
    web.put("https://berthier.test/tournaments/DT01", "{\"tournament\":\"DT01\",\"players\":[{\"name\":\"GONZO\",\"code\":\"" + dc + "\",\"confirmed\":false}]}");
    Tournaments.P.check(dt);
    check("registered, not confirmed: plays as gonzo, marked not confirmed", Tournaments.who(dt) == ccue.tournament.Players.Who.PLAYER && "gonzo".equals(Tournaments.me(dt)) && Tournaments.P.unconfirmed(dt));
    web.put("https://berthier.test/tournaments/DT01", "{\"tournament\":\"DT01\",\"players\":[{\"name\":\"gonzo\",\"code\":\"" + dc + "\",\"confirmed\":true}]}");
    Tournaments.P.check(dt);
    check("confirmed: no longer marked", Tournaments.who(dt) == ccue.tournament.Players.Who.PLAYER && !Tournaments.P.unconfirmed(dt));
    web.put("https://berthier.test/tournaments/DT01", "{\"tournament\":\"DT01\",\"players\":[{\"name\":\"Newcomer\",\"code\":\"" + dc + "\",\"confirmed\":false}]}");
    Tournaments.P.check(dt);
    check("registered under a name not in the players: told so", Tournaments.who(dt) == ccue.tournament.Players.Who.NOT_LISTED && "Newcomer".equals(Tournaments.P.myId(dt)));
    web.clear(); Tournaments.P.regs.clear();
    // back to gonzo proven on MT08
    check("own C&C.net name listed and shown: plays as gonzo", Tournaments.who(mt) == ccue.tournament.Players.Who.PLAYER && "gonzo".equals(Tournaments.me(mt)));
    acct[0] = new String[] { "ue1:other", "Someone" };
    check("the name stays with its Discord sign-in", Tournaments.who(mt) == ccue.tournament.Players.Who.NEED_CCNET);
    acct[0] = new String[] { "ue1:abc", "Gonzo D" };
    check("sign-ups open (sign-up page, no round started)", Tournaments.signupOpen(mt) && mt.signup.contains("mt08"));

    // the browser: gonzo picks MT08 round 1
    BufferedImage[] shot = new BufferedImage[1];
    String[] opts = new String[1]; boolean[] lock = new boolean[4];
    SwingUtilities.invokeAndWait(() -> {
      ScenarioBrowser b = new ScenarioBrowser(Scenarios.all().values(), ScenarioBrowser.SOLO, Collections.emptySet(), "0.0.41", (c, s) -> { });
      JFrame f = new JFrame(); f.add(b); f.setSize(1440, 875); f.setVisible(true);
      Object first0 = ((javax.swing.tree.DefaultMutableTreeNode) b.tree.getModel().getChild(b.tree.getModel().getRoot(), 0)).getUserObject();
      // under Game box, one line for the player's tournament, which opens it under Group by › Tournament at their round
      boolean boxHasNone = first0 instanceof ccue.ui.TournamentBar.Link && first0.toString().contains("MT08") && b.tree.getModel().getChildCount(b.tree.getModel().getChild(b.tree.getModel().getRoot(), 0)) == 0;
      b.showTournament(((ccue.ui.TournamentBar.Link) first0).schedule);
      boxHasNone &= b.groupBy.getSelectedIndex() == ccue.ui.ScenarioGroups.BY_TOURNAMENT && b.tourItem != null && "R1".equals(b.tourItem.r.id);
      b.groupBy.setSelectedIndex(ccue.ui.ScenarioGroups.BY_TOURNAMENT);
      javax.swing.tree.TreeModel m = b.tree.getModel();
      Object root = m.getRoot(), tn = m.getChild(root, 0);
      lock[0] = boxHasNone && tn.toString().contains("MT08") && tn.toString().contains(I18n.t("ui.tourn.signupTag")) && m.getChildCount(root) == 1;
      for (int i = 0; i < m.getChildCount(tn); i++) {
        javax.swing.tree.DefaultMutableTreeNode n = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(tn, i);
        if (n.getUserObject() instanceof ScenarioBrowser.Item && ((ScenarioBrowser.Item) n.getUserObject()).r.id.equals("R1")) b.tree.setSelectionPath(new javax.swing.tree.TreePath(n.getPath()));
      }
      lock[1] = b.sideButtons.get(ScenarioBrowser.BOTTOM).isSelected() && !b.sideButtons.get(ScenarioBrowser.TOP).isEnabled() && !b.sideButtons.get(ScenarioBrowser.SOLO).isEnabled();
      lock[2] = !b.secureDice.isEnabled() && b.secureDice.isSelected() && b.lockNote.isVisible() && b.tourBar.isVisible() && !b.tourBar.signup.isVisible() && b.tourBar.who.getText().contains("gonzo")
        && b.touchMove.isEnabled() && b.tourBar.page.isVisible();   // MT08 presets the dice only: touch move stays the player's
      b.touchMove.setSelected(true);
      lock[2] &= b.chosenOptions().contains("TOUCH_MOVE");
      b.touchMove.setSelected(false);
      lock[3] = b.details.getText().contains("gileforn") || b.details.getText().contains("Gileforn");
      opts[0] = String.join(",", b.chosenOptions());
      f.validate();
      shot[0] = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(), BufferedImage.TYPE_INT_RGB);
      f.getContentPane().paint(shot[0].getGraphics());
      // a scenario outside the tournament frees the settings again
      b.groupBy.setSelectedIndex(0); m = b.tree.getModel(); root = m.getRoot();
      javax.swing.tree.DefaultMutableTreeNode other = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(root, 0);
      b.tree.setSelectionPath(new javax.swing.tree.TreePath(((javax.swing.tree.DefaultMutableTreeNode) other.getFirstLeaf()).getPath()));
      lock[3] &= b.sideButtons.get(ScenarioBrowser.SOLO).isEnabled() && !b.lockNote.isVisible() && !b.chosenOptions().toString().contains("TOURNAMENT") && !b.tourBar.isVisible();
      f.dispose();
    });
    check("By tournament: MT08 its own heading, marked sign-ups open; under Game box only a line that opens it at the player's round", lock[0]);
    check("round 1: side locked to Yorkist, Solo off", lock[1]);
    check("round 1: dice preset and locked, touch move left free, padlock note, You play as gonzo, Tournament page, no Sign up", lock[2]);
    check("This round names the opponent; another scenario frees the settings", lock[3]);
    check("Start carries the tournament option", opts[0].contains("TOURNAMENT:MT08:R1:G1:P0:TOP") && opts[0].contains("SECURE_DICE"));
    if (a.length > 0) javax.imageio.ImageIO.write(shot[0], "png", new java.io.File(a[0]));
    Tournaments.P.setCcnetName("newcomer");
    boolean[] nl = new boolean[1]; BufferedImage[] shot2 = new BufferedImage[1];
    SwingUtilities.invokeAndWait(() -> {
      ScenarioBrowser b = new ScenarioBrowser(Scenarios.all().values(), ScenarioBrowser.SOLO, Collections.emptySet(), "0.0.41", (c, s) -> { });
      JFrame f = new JFrame(); f.add(b); f.setSize(1440, 875); f.setVisible(true);
      b.groupBy.setSelectedIndex(ccue.ui.ScenarioGroups.BY_TOURNAMENT);
      javax.swing.tree.TreeModel m = b.tree.getModel(); Object tn = m.getChild(m.getRoot(), 0);
      javax.swing.tree.DefaultMutableTreeNode n = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(tn, 1);
      b.tree.setSelectionPath(new javax.swing.tree.TreePath(n.getPath()));
      nl[0] = b.tourBar.signup.isVisible() && b.tourBar.copy.isVisible() && b.tourBar.who.getText().contains(Tournaments.code(Tournaments.byId("MT08"))) && !b.lockNote.isVisible() && b.sideButtons.get(ScenarioBrowser.SOLO).isEnabled() && !b.chosenOptions().toString().contains("TOURNAMENT");
      f.validate(); shot2[0] = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(), BufferedImage.TYPE_INT_RGB); f.getContentPane().paint(shot2[0].getGraphics());
      f.dispose();
    });
    check("someone not listed: Sign up shown, nothing locked, no tournament option", nl[0]);
    if (a.length > 1) javax.imageio.ImageIO.write(shot2[0], "png", new java.io.File(a[1]));
    Tournaments.P.setCcnetName("gonzo");

    // a schedule that presets everything, with a page for round 1 (Mark 30 Dec 2026: "partially or entirely preset";
    // "from rounds (scenarios) to a round/scenario page")
    ccue.tournament.Feed keepFeed = Tournaments.P.feed;
    Tournaments.P.feed = new ccue.tournament.Feed("CCM", null, new String[] { "MT08.tournament.json" },
      n -> Scenarios.read("ccmue/scenarios/" + n).replace("\"placeholder\": true", "\"placeholder\": false")
        .replace("\"standard\": { \"options\": [], \"secureDice\": true }", "\"standard\": { \"options\": [\"CONFIRM_ROLLS\"], \"secureDice\": true, \"lockAll\": true }")
        .replace("{ \"round\": \"R1\",", "{ \"round\": \"R1\", \"page\": \"https://example.org/mt08-r1\","));
    check("all-preset copy has no problems", Tournaments.byId("MT08").problems(Tournaments.RULES).isEmpty() && Tournaments.byId("MT08").standard.lockAll);
    boolean[] la = new boolean[1];
    SwingUtilities.invokeAndWait(() -> {
      ScenarioBrowser b = new ScenarioBrowser(Scenarios.all().values(), ScenarioBrowser.SOLO, Collections.emptySet(), "0.0.41", (c, sc) -> { });
      JFrame f = new JFrame(); f.add(b); f.setSize(1440, 875); f.setVisible(true);
      b.groupBy.setSelectedIndex(ccue.ui.ScenarioGroups.BY_TOURNAMENT);
      javax.swing.tree.TreeModel m = b.tree.getModel(); Object tn = m.getChild(m.getRoot(), 0);
      for (int i = 0; i < m.getChildCount(tn); i++) {
        javax.swing.tree.DefaultMutableTreeNode n = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(tn, i);
        if (n.getUserObject() instanceof ScenarioBrowser.Item && ((ScenarioBrowser.Item) n.getUserObject()).r.id.equals("R1")) b.tree.setSelectionPath(new javax.swing.tree.TreePath(n.getPath()));
      }
      Set<String> o = b.chosenOptions();
      la[0] = !b.touchMove.isEnabled() && !b.touchMove.isSelected() && !b.confirmRolls.isEnabled() && b.confirmRolls.isSelected() && !b.competitive.isEnabled()
        && b.lockNote.getText().contains(I18n.t("ui.tourn.lockedAll", "MT08", Tournaments.roundLabel("R1")).replace("\uD83D\uDD12 ", ""))
        && "https://example.org/mt08-r1".equals(b.pageUrl()) && o.contains(Game.CONFIRM_ROLLS) && o.contains("SECURE_DICE") && !o.contains("TOUCH_MOVE");
      // round 2 has no page of its own: the battle's page
      for (int i = 0; i < m.getChildCount(tn); i++) {
        javax.swing.tree.DefaultMutableTreeNode n = (javax.swing.tree.DefaultMutableTreeNode) m.getChild(tn, i);
        if (n.getUserObject() instanceof ScenarioBrowser.Item && ((ScenarioBrowser.Item) n.getUserObject()).r.id.equals("R2")) b.tree.setSelectionPath(new javax.swing.tree.TreePath(n.getPath()));
      }
      la[0] &= !"https://example.org/mt08-r1".equals(b.pageUrl());
      f.dispose();
    });
    check("all preset: touch move locked off, confirmed rolls locked on, 'all settings' note, round 1's own page", la[0]);
    Tournaments.P.feed = keepFeed;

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
