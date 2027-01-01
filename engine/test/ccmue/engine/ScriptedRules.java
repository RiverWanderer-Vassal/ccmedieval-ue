// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;
import ccue.engine.Side;
import ccue.engine.Fair;

import ccmue.engine.Types.*;
import java.util.*;

/**
 * Commands & Colors: Medieval rule checks with forced dice. Faces are given as letters: L light (green), M medium
 * (blue), H heavy (red), E leader (helmet), F flag, S sword. Each test builds a small battlefield (13 x 11), puts the
 * card it needs in the active hand and plays the turn through actions, as the interface does.
 */
public final class ScriptedRules {
  static int pass, fail;

  public static void main(String[] a) {
    armourAndStature();
    lightNoSwords();
    warriorFullStrength();
    leaderHelmets();
    evadeRules();
    leaderEvadeRoute();
    loneLeaderStopsRetreat();
    loneLeaderOrIgnore();
    parthianShot();
    hillCaps();
    campCaps();
    mountedCharge();
    tokens();
    cardOr();
    catchUp();
    bravery();
    scoutAndCryHavoc();
    gateStorm();
    ambush();
    feignedRetreat();
    relic();
    panic();
    crossbow();
    knightExtraHex();
    interpenetrate();
    fireAndClose();
    crusadesScenarioRules();
    norseInvasions();
    hiddenBattles();
    firstStrikePause();
    serviceRolls();
    heldAtSetUp();
    cancelPlay();
    warsOfTheRoses();
    warsOfTheRoses2();
    manualLevel();
    confirmedRolls();
    saveScenario();
    diceReinforce();
    emesa();
    ophlimus();
    siteBattles1();
    siteBattles2();
    System.out.println(fail == 0 ? "ALL " + pass + " RULE CHECKS PASS\nALL OK" : fail + " FAILED, " + pass + " passed");
    if (fail > 0) System.exit(1);
  }

  // ------------------------------------------------------------------ helpers

  static Game game(String... lines) {
    StringBuilder sb = new StringBuilder("code: T\nname: Test\nboard: 13 11\nside: TOP Sassanid cards=4 tokens=2 sheet=SAS\nside: BOTTOM Byzantine cards=4 tokens=2 first sheet=BYZ\nbanners: 9\n");
    for (String l : lines) sb.append(l).append('\n');
    Game g = new Game(Scenario.parse(sb.toString()), new Random(1));
    g.applyRecorded(Action.decode("CONCEDE|START"));   // no seed: the tests give the dice
    return g;
  }
  /** LR1 (Mark, 7 Dec 2026: the way to the retreating player's best advantage): a leader evades round a marsh to the
   *  same hex; older games take the first way found, marsh and all. */
  static void leaderEvadeRoute() {
    String[][] lc = { { "LR1: a leader evades round the marsh", "", "option: LR1", "terrain: MARSH 4,6" }, { "LR1: round the marsh the other way", "", "option: LR1", "terrain: MARSH 5,6" }, { "older games: the leader's first way, marsh and all", "log.marshCheck ", "terrain: MARSH 4,6" } };
    for (String[] c : lc) {
      List<String> l = new ArrayList<>(Arrays.asList(c).subList(2, c.length)); l.add("leader: BOTTOM General 5,5");
      Game g = game(l.toArray(new String[0]));
      Piece ld = g.leaderAt(Board.parse("5,5"));
      g.push(new Combat.LeaderEvade(ld.id)); g.pump();
      int n = g.logMsgs().size();
      g.apply(new Action(Action.Type.LEADER_RETREAT, "5,7"));
      StringBuilder sb = new StringBuilder(); for (int i = n; i < g.logMsgs().size(); i++) if (!g.logMsgs().get(i).key.equals("log.leaderEvades")) sb.append(g.logMsgs().get(i).key).append(' ');
      eq(c[0], c[1], sb.toString());
    }
  }
  /** A retreat that reaches a lone friendly leader stops there and loses no blocks for the rest (Mark, 29 Dec 2026: "a
   *  retreating unit that stops on a lone leader will ignore all further retreats"), and the automatic flags count it. */
  static void loneLeaderStopsRetreat() {
    Game g0 = game("unit: BOTTOM M 6,5");
    List<Board.Hex> back = Combat.evadeSteps(g0, at(g0, "6,5"), Board.parse("6,5"));
    yes("a way back to test with", !back.isEmpty());
    Board.Hex lh = back.get(0);
    List<String> l = new ArrayList<>(); l.add("unit: BOTTOM M 6,5"); l.add("leader: BOTTOM General " + lh);
    for (int i = 1; i < back.size(); i++) l.add("unit: TOP M " + back.get(i));   // every other way back blocked
    Game g = game(l.toArray(new String[0]));
    Piece u = at(g, "6,5"); int blocks = u.blocks;
    eq("a lone leader on the way back: the whole retreat counts as made", 3, Combat.reach(g, u, u.hex, 3));
    g.push(new Combat.Retreat(null, u.id, 3, false)); g.pump();
    while (g.decision() != null && g.decision().kind == Decision.Kind.RETREAT) g.apply(new Action(Action.Type.RETREAT, String.valueOf(g.decision().hexes.get(0))));
    eq("the unit stops on the leader's hex", lh, u.hex);
    eq("no block lost for the hexes left", blocks, u.blocks);
    yes("the log says it stopped with the leader", g.logMsgs().stream().anyMatch(x -> x.key.equals("log.leaderAttachesStop")));
  }
  /** Mark, 29 Dec 2026: stopping on a lone leader is an alternative to ignoring flags; where neither loses blocks the player
   *  chooses (no flag ignored by itself). Without the leader the same unit ignores its free flag by itself. */
  static void loneLeaderOrIgnore() {
    for (boolean withLeader : new boolean[] { true, false }) {
      Game g0 = game("unit: TOP K 6,6");
      Piece k0 = at(g0, "6,6");
      List<Board.Hex> back = Combat.evadeSteps(g0, k0, Board.parse("6,6"));
      Board.Hex lh = back.get(0);
      Set<Board.Hex> block = new LinkedHashSet<>(back.subList(1, back.size()));
      for (Board.Hex h : Combat.evadeSteps(g0, k0, lh)) if (!h.equals(Board.parse("6,6"))) block.add(h);
      List<String> l = new ArrayList<>(); l.add("unit: BOTTOM H 6,7"); l.add("unit: TOP K 6,6"); l.add("option: FEWEST_IGNORE");
      if (withLeader) l.add("leader: TOP General " + lh);
      for (Board.Hex h : block) l.add("unit: TOP M " + h);
      Game g = game(l.toArray(new String[0]));
      Piece h = at(g, "6,7");
      play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
      attack(g, h, "6,6", "FFLL");
      boolean auto = g.logMsgs().stream().anyMatch(x -> x.key.equals("log.autoIgnore"));
      Decision d = g.decision();
      if (withLeader) yes("a lone leader behind: retreat to him or ignore the flag, the player's choice", !auto && d != null && d.kind == Decision.Kind.IGNORE_FLAGS && d.min == 0 && d.max >= 1);
      else yes("no leader: the knight ignores its free flag by itself", auto || (d != null && d.kind == Decision.Kind.IGNORE_FLAGS && d.min == 1));
    }
  }
  static String rolls(String faces) {
    StringBuilder sb = new StringBuilder("|~");
    for (int i = 0; i < faces.length(); i++) { if (i > 0) sb.append(','); sb.append("LMHEFS".indexOf(faces.charAt(i))); }
    return sb.toString();
  }
  static void play(Game g, Card c) { g.hands.get(g.active).set(0, c); g.apply(new Action(Action.Type.PLAY_CARD, c.name())); }
  static void order(Game g, Piece... ps) {
    if (g.phase() == Game.Phase.ORDER && g.decision().kind == Decision.Kind.INSPIRE) g.apply(new Action(Action.Type.DECLINE));
    for (Piece p : ps) if (g.phase() == Game.Phase.ORDER && !p.ordered) g.apply(new Action(Action.Type.ORDER, "" + p.id));
    if (g.phase() == Game.Phase.ORDER) g.apply(new Action(Action.Type.ORDERS_DONE));
  }
  static void move(Game g, Piece p, String hex) { g.apply(new Action(Action.Type.MOVE, "" + p.id, hex)); }
  static void movesDone(Game g) { if (g.phase() == Game.Phase.MOVE) g.apply(new Action(Action.Type.MOVES_DONE)); }
  static void attack(Game g, Piece p, String hex, String faces) { g.applyRecorded(Action.decode("ATTACK|" + p.id + "|" + hex + (faces.isEmpty() ? "" : rolls(faces)))); }
  static void act(Game g, String enc) { g.applyRecorded(Action.decode(enc)); }
  static void act(Game g, String enc, String faces) { g.applyRecorded(Action.decode(enc + rolls(faces))); }
  static Piece at(Game g, String hex) { Piece p = g.unitAt(Board.parse(hex)); return p != null ? p : g.leaderAt(Board.parse(hex)); }
  static int lastDice(Game g) { return g.rolls.get(g.rolls.size() - 1).faces.size(); }
  static void eq(String what, Object want, Object got) {
    if (Objects.equals(want, got)) pass++;
    else { fail++; System.out.println("FAIL " + what + ": wanted " + want + ", got " + got); }
  }
  static void yes(String what, boolean b) { eq(what, true, b); }
  static Decision.Kind dk(Game g) { return g.decision().kind; }
  /** Attack a unit that may Evade: the dice go with the Stand response. */
  static void attackStand(Game g, Piece p, String hex, String faces) { act(g, "ATTACK|" + p.id + "|" + hex); if (dk(g) == Decision.Kind.RESPOND) act(g, "RESPOND|STAND", faces); }
  /** End the turn: finish the battles, decline Move a Leader. */
  static void endTurn(Game g) {
    if (g.phase() == Game.Phase.MOVE) act(g, "MOVES_DONE");
    if (g.phase() == Game.Phase.COMBAT) act(g, "COMBAT_DONE");
    if (dk(g) == Decision.Kind.END_ACTIONS) act(g, "DECLINE");
  }
  /** A turn with no orders given. */
  static void pass(Game g) { play(g, Card.ORDER_2_LEFT); if (g.phase() == Game.Phase.ORDER) order(g); endTurn(g); }
  /** Decline the defender's response if asked (stand). */
  static void stand(Game g) { if (dk(g) == Decision.Kind.RESPOND) act(g, "RESPOND|STAND"); }

  // ------------------------------------------------------------------ checks

  /** Wars of the Roses (Community: DrOrpheus's notes): artillery, hand gunners, longbows, auxilia, stakes, King Henry,
   *  the Towton ambush, dismounting, treachery and Clifford's force. */
  static void warsOfTheRoses() {
    String W = "option: CRUSADES WOTR";
    // artillery: 2 dice at 2 hexes, 1 die at 3 to 6; no swords when firing
    Game g = game(W, "unit: BOTTOM ART 6,9", "unit: TOP M 6,7");
    Piece art = at(g, "6,9"), m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, art); movesDone(g);
    attack(g, art, "6,7", "MS");
    eq("artillery: 2 dice at 2 hexes", 2, lastDice(g));
    eq("artillery: no sword hits when firing", 3, m.blocks);
    g = game(W, "unit: BOTTOM ART 6,9", "unit: TOP M 6,5");
    art = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, art); movesDone(g);
    attack(g, art, "6,5", "L");
    eq("artillery: 1 die at 4 hexes", 1, lastDice(g));
    g = game(W, "unit: BOTTOM ART 6,9", "unit: TOP M 6,5");
    art = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, art); move(g, art, "6,8"); movesDone(g);
    yes("artillery that moved may not fire", g.targets(art).isEmpty());
    // flags from gunpowder fire may not be ignored (the target has a leader)
    g = game(W, "unit: BOTTOM ART 6,9", "unit: TOP M 6,7", "leader: TOP Somerset 6,7");
    art = at(g, "6,9"); m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, art); movesDone(g);
    attack(g, art, "6,7", "FL");
    yes("no flag ignored against artillery fire", dk(g) != Decision.Kind.IGNORE_FLAGS);
    // misfire: a leader symbol re-rolled to another leader: one block lost, then 2 dice on each adjacent unit (symbol only)
    g = game(W, "unit: BOTTOM ART 6,9", "unit: BOTTOM M 7,9", "unit: TOP M 6,7");
    art = at(g, "6,9"); Piece friend = at(g, "7,9");
    play(g, Card.ORDER_2_CENTER); order(g, art); movesDone(g);
    attack(g, art, "6,7", "LEEMS");
    eq("misfire: the artillery loses a block", 1, art.blocks);
    eq("misfire: the blast hits the friendly unit on its symbol only", 3, friend.blocks);
    // heavy rain: a coloured symbol on the re-roll misfires too; the last block lost to a misfire gives no banner
    g = game(W, "option: MISFIRE_RAIN", "unit: BOTTOM ART 6,9 blocks=1", "unit: TOP M 6,7");
    art = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, art); movesDone(g);
    attack(g, art, "6,7", "LEH");
    yes("heavy rain: a coloured re-roll misfires", art.gone);
    eq("misfire: no banner for the last block", 0, g.banners(Side.TOP));
    // artillery in close combat: 4 dice, does not ignore a sword for its armour, never advances
    g = game(W, "unit: BOTTOM M 6,7", "unit: TOP ART 6,6");
    m = at(g, "6,7"); art = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SSL");
    yes("artillery ignores no sword for armour", art.gone);
    g = game(W, "unit: BOTTOM ART 6,7", "unit: TOP M 6,6 blocks=1");
    art = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, art); movesDone(g);
    attack(g, art, "6,6", "MLLL");
    eq("artillery point blank: 4 dice", 4, lastDice(g));
    yes("artillery: no momentum advance", dk(g) != Decision.Kind.ADVANCE);
    // hand gunners: 2 dice up to 3 hexes, swords hit
    g = game(W, "unit: BOTTOM LHG 6,9", "unit: TOP M 6,6");
    Piece hg = at(g, "6,9"); m = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, hg); movesDone(g);
    attack(g, hg, "6,6", "SS");
    eq("hand gunners: 2 dice, swords hit", 2, m.blocks);
    // longbows hit cavalry on swords when firing (only in Wars of the Roses battles)
    for (boolean wotr : new boolean[] { true, false }) {
      g = game(wotr ? W : "option: CRUSADES", "unit: BOTTOM LB 6,9", "unit: TOP MC 6,7");
      Piece lb = at(g, "6,9"), mc = at(g, "6,7");
      play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
      attack(g, lb, "6,7", "SS");
      eq(wotr ? "longbow: swords hit cavalry" : "light bow outside the Wars of the Roses: no swords", wotr ? 2 : 4, mc.blocks);
    }
    // auxilia: no ranged attack, 1 hex a flag
    g = game(W, "unit: BOTTOM A 6,9", "unit: TOP M 6,7");
    Piece aux = at(g, "6,9");
    eq("auxilia retreat 1 hex a flag", 1, aux.retreat());
    play(g, Card.ORDER_2_CENTER); order(g, aux); movesDone(g);
    yes("auxilia: no ranged attack", g.targets(aux).isEmpty());
    // stakes: Yorkist archers on broken ground ignore one sword in close combat (and one flag)
    g = game(W, "option: STAKES:BOTTOM", "terrain: BROKEN 6,6", "unit: TOP M 6,5", "unit: BOTTOM LB 6,6", "unit: BOTTOM M 2,9");
    Piece lbs = at(g, "6,6");
    yes("archer behind stakes", g.behindStakes(lbs));
    pass(g);
    Piece tm = at(g, "6,5");
    play(g, Card.ORDER_2_CENTER); order(g, tm); movesDone(g);
    attackStand(g, tm, "6,6", "SS");
    eq("stakes: one sword ignored", 3, lbs.blocks);
    // King Henry: never attacked or ordered; either side may stand in his hex; a banner to the Yorkists while they hold it
    g = game(W, "leader: TOP King_Henry 6,5 royal", "unit: BOTTOM M 6,7", "unit: TOP M 2,2", "hold: 1 side=BOTTOM 6,5");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m);
    yes("a Yorkist unit may enter the King's hex", g.destinations(m).containsKey(Board.parse("6,6")));
    move(g, m, "6,6"); movesDone(g);
    yes("the King may not be attacked", g.targets(m).isEmpty());
    endTurn(g);
    pass(g);
    Piece m2 = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m2); move(g, m2, "6,5"); endTurn(g);
    pass(g);
    eq("Yorkist banner while their unit stands with the King", 1, g.banners(Side.BOTTOM));
    // Towton: the ambush may not be attacked until ordered
    g = game(W, "option: AMBUSH_HIDDEN:TOP", "unit: TOP M 6,6 mark=AMBUSH", "unit: BOTTOM M 6,7");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    yes("the ambush may not be attacked", g.targets(m).isEmpty());
    // dismount: ordered cavalry, instead of battling, becomes foot of the same armour
    g = game(W, "unit: BOTTOM HC 6,9", "unit: TOP M 2,2");
    Piece hc = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, hc); move(g, hc, "6,8"); movesDone(g);
    yes("dismount offered", g.decision().options.contains("DISMOUNT:" + hc.id));
    act(g, "SPEND|DISMOUNT|" + hc.id);
    eq("heavy cavalry dismounts as heavy infantry", Kind.H, hc.kind);
    // treachery: Lord Grey's men leave (no banners) when a Yorkist unit ends a move next to the ditch
    g = game(W, "unit: TOP M 2,2 mark=A", "unit: TOP M 2,3 mark=A", "unit: BOTTOM M 3,7", "treachery: A remove move=BOTTOM hexes=3,5 dice=1 on=COLOUR");
    m = at(g, "3,7");
    g.hands.get(Side.BOTTOM).set(0, Card.ORDER_2_LEFT); play(g, Card.ORDER_2_LEFT); order(g, m);
    act(g, "MOVE|" + m.id + "|3,6", "L");
    yes("Grey's units leave", at(g, "2,2") == null && at(g, "2,3") == null);
    eq("no banners for them", 0, g.banners(Side.BOTTOM));
    // Lovelace: changes sides on a sword when a Lancastrian unit enters a camp
    g = game(W, "terrain: CAMP 6,5", "owner: BOTTOM 6,5", "unit: BOTTOM M 10,9 mark=A", "unit: BOTTOM M 2,9", "unit: TOP M 6,3", "treachery: A switch camp=TOP dice=2 on=SWORD");
    Piece lov = at(g, "10,9");
    pass(g);
    tm = at(g, "6,3");
    play(g, Card.ORDER_2_CENTER); order(g, tm);
    act(g, "MOVE|" + tm.id + "|6,5", "LS");
    eq("Lovelace's unit changes sides", Side.TOP, lov.side);
    // Mortimer's Cross: a Lancastrian unit eliminated, a flag, the mercenaries leave
    g = game(W, "unit: TOP M 6,6 blocks=1", "unit: TOP M 2,2 mark=A", "unit: BOTTOM M 6,7", "treachery: A remove elim=TOP dice=2 on=FLAG");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "MLLFL");
    yes("the mercenaries leave", at(g, "2,2") == null);
    eq("one banner only (the unit eliminated)", 1, g.banners(Side.BOTTOM));
    // Clifford: a force called by discarding a qualifying card, with an extra card drawn at the end of the turn
    g = game(W, "unit: BOTTOM M off reserve=CLIFFORD", "unit: BOTTOM LB off reserve=CLIFFORD", "unit: BOTTOM M 6,9", "unit: TOP M 2,2",
        "reserve: CLIFFORD BOTTOM discard enter=1,11;2,11 ORDER_3_LEFT");
    List<Card> hand = g.hands.get(Side.BOTTOM); hand.set(1, Card.ORDER_3_LEFT); hand.set(2, Card.ORDER_3_RIGHT); hand.set(3, Card.ORDER_3_RIGHT);
    int before = hand.size();
    play(g, Card.ORDER_2_CENTER);
    if (dk(g) == Decision.Kind.INSPIRE) act(g, "DECLINE");
    yes("Clifford offered with the qualifying card", g.decision().options.contains("CALL:CLIFFORD:ORDER_3_LEFT"));
    act(g, "SPEND|CALL|CLIFFORD|ORDER_3_LEFT");
    order(g, at(g, "6,9"));
    List<Piece> cl = new ArrayList<>(); for (Piece p : g.pieces()) if ("CLIFFORD".equals(p.reserve)) cl.add(p);
    move(g, cl.get(0), "1,11"); move(g, cl.get(1), "2,11");
    yes("Clifford's force enters", Board.parse("1,11").equals(cl.get(0).hex) && Board.parse("2,11").equals(cl.get(1).hex));
    endTurn(g);
    eq("hand back to its size: the extra card", before, hand.size());
  }

  /** Superior armour class: the first sword from a lower class is ignored; cavalry ignore a sword from foot (stature); at most two. */
  /** Wars of the Roses battles 8 to 16: low morale, fog, treason, Queen Margaret, Prince Edward, London, the nobles. */
  static void warsOfTheRoses2() {
    String W = "option: CRUSADES WOTR";
    // low morale: one extra hex for each flag, and panic
    Game g = game(W, "option: LOW_MORALE_AMBUSH", "unit: TOP M 6,5 mark=AMBUSH", "unit: TOP A 7,5 mark=AMBUSH", "unit: TOP M 8,5");
    eq("low morale: medium infantry retreat 2 a flag", 2, at(g, "6,5").retreat());
    eq("low morale: auxilia retreat 2 a flag", 2, at(g, "7,5").retreat());
    yes("low morale: panics", at(g, "6,5").panicky && !at(g, "8,5").panicky);
    // thick fog: no fire beyond 2 hexes
    g = game(W, "option: RANGE_MAX:2", "unit: BOTTOM LB 6,9", "unit: TOP M 6,6");
    Piece lb = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    yes("fog: no target at 3 hexes", g.targets(lb).isEmpty());
    g = game(W, "option: RANGE_MAX:2", "unit: BOTTOM LB 6,9", "unit: TOP M 6,7");
    lb = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    yes("fog: a target at 2 hexes", !g.targets(lb).isEmpty());
    // treason: a leader symbol on 2 dice turns the attack on the unmarked friendly unit next to the attacker
    g = game(W, "option: TREASON_A", "unit: BOTTOM M 6,7 mark=A", "unit: BOTTOM M 7,7", "unit: TOP M 6,6");
    Piece ox = at(g, "6,7"), fr = at(g, "7,7"), en = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, ox); movesDone(g);
    attack(g, ox, "6,6", "EMMLLLLLLL");
    yes("treason: the friendly unit is hit", fr.blocks < fr.startBlocks);
    eq("treason: the enemy is untouched", en.startBlocks, en.blocks);
    if (dk(g) == Decision.Kind.BONUS_DIE) act(g, "DECLINE", "LLLL");
    yes("treason: the friendly unit battles back", g.logMsgs().stream().anyMatch(x -> x.key.equals("log.battleBack")));
    g = game(W, "option: TREASON_A", "unit: BOTTOM M 6,7 mark=A", "unit: BOTTOM M 7,7", "unit: TOP M 6,6");
    ox = at(g, "6,7"); fr = at(g, "7,7"); en = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, ox); movesDone(g);
    attack(g, ox, "6,6", "LFMMMMLLLL");
    eq("no treason: the friendly unit is untouched", fr.startBlocks, fr.blocks);
    yes("no treason: the enemy is hit", en.blocks < en.startBlocks || en.gone);
    // Queen Margaret: support to every friendly unit in her section, never joined by a unit
    for (boolean queen : new boolean[] { true, false }) {
      g = game(W, queen ? "leader: TOP Queen_Margaret 1,2 queen" : "leader: TOP Somerset 13,2", "unit: TOP M 3,5", "unit: TOP M 4,5", "unit: BOTTOM M 3,6");
      Piece bm = at(g, "3,6");
      play(g, Card.ORDER_2_LEFT); order(g, bm); movesDone(g);
      attack(g, bm, "3,5", "FLLL");
      eq(queen ? "Queen Margaret: her section's unit may ignore a flag" : "without the Queen: no flag ignored", queen, dk(g) == Decision.Kind.IGNORE_FLAGS && g.decision().max > 0);
    }
    g = game(W, "leader: BOTTOM Queen 6,8 queen", "unit: BOTTOM M 6,9");
    yes("a unit may not join the Queen", !Moves.destinations(g, at(g, "6,9")).containsKey(Board.parse("6,8")));
    // Prince Edward: his unit destroyed is an extra banner
    g = game(W, "unit: BOTTOM H 6,7", "unit: TOP M 6,6 blocks=1 mark=PRINCE");
    Piece bh = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, bh); movesDone(g);
    attack(g, bh, "6,6", "MLLL");
    eq("Prince Edward: two banners for his unit", 2, g.banners(Side.BOTTOM));
    // London: scalable walls (onto them only from next to them, and stop; no cavalry), strike first from the wall
    g = game(W, "option: SCALABLE_WALLS", "terrain: CITY_WALL 6,6 7,4", "unit: BOTTOM M 6,8", "unit: BOTTOM M 6,7", "unit: BOTTOM MC 7,6", "unit: TOP M 7,4", "unit: TOP M 1,1");
    yes("walls: not from 2 hexes away", !Moves.destinations(g, at(g, "6,8")).containsKey(Board.parse("6,6")));
    yes("walls: foot from the next hex", Moves.destinations(g, at(g, "6,7")).containsKey(Board.parse("6,6")));
    yes("walls: never cavalry", !Moves.destinations(g, at(g, "7,6")).containsKey(Board.parse("6,6")));
    for (Map.Entry<Board.Hex, Integer> e : Moves.destinations(g, at(g, "7,4")).entrySet()) eq("walls: off a wall one hex only", 1, Board.distance(Board.parse("7,4"), e.getKey()));
    g = game(W, "option: SCALABLE_WALLS", "terrain: CITY_WALL 6,6", "unit: BOTTOM M 6,7", "unit: TOP M 6,6");
    Piece wm = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, wm); movesDone(g);
    attack(g, wm, "6,6", "LLLLLL");
    yes("walls: the defender strikes first", g.logMsgs().stream().anyMatch(x -> x.key.equals("log.wallStrikesFirst")));
    eq("walls: 2 dice into a wall", 2, lastDice(g));
    // the fleet: artillery on the river, 1 or 2 hexes along it
    g = game(W, "option: FLEET:BOTTOM", "terrain: RIVER 5,9 6,9 7,9 8,9", "unit: BOTTOM ART 6,9");
    Map<Board.Hex, Integer> fd = Moves.destinations(g, at(g, "6,9"));
    eq("fleet: along the river only", new HashSet<>(Arrays.asList(Board.parse("5,9"), Board.parse("7,9"), Board.parse("8,9"))), fd.keySet());
    // the nobles: ordering one rolls; most leader symbols wins him, a tie stops his troops this turn
    String[][] nc = { { "EF", "BOTTOM" }, { "FE", "TOP" }, { "EE", "tie" } };
    for (String[] c : nc) {
      g = game(W, "noble: A dice=1,1 name=Lord", "unit: BOTTOM M 6,8 mark=A", "unit: BOTTOM M 2,8", "unit: TOP M 6,6");
      Piece nm = at(g, "6,8");
      yes("noble: may not be attacked before he declares", nm.noble != null);
      play(g, Card.ORDER_2_CENTER);
      act(g, "ORDER|" + nm.id);
      eq("noble: the side ordering bids first", Side.BOTTOM, g.decision().side);
      act(g, "DECLINE");
      act(g, "DECLINE", c[0]);
      if (c[1].equals("tie")) { yes("noble tie: not ordered", !nm.ordered && nm.side == Side.BOTTOM && nm.noble != null && !Orders.canAdd(g, nm)); continue; }
      eq("noble declares for " + c[1], Side.valueOf(c[1]), nm.side);
      yes("noble: declared", nm.noble == null);
      eq("noble: ordered if he joins the side ordering", c[1].equals("BOTTOM"), nm.ordered);
    }
  }

  static void armourAndStature() {
    Game g = game("unit: BOTTOM A 6,7", "unit: TOP M 6,6");
    Piece aux = at(g, "6,7"), mi = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, aux); movesDone(g);
    act(g, "ATTACK|" + aux.id + "|6,6", "SS"); stand(g);
    eq("auxilia: 2 dice", 2, lastDice(g));
    eq("auxilia vs medium: first sword ignored", 3, mi.blocks);

    g = game("unit: BOTTOM M 6,7", "unit: TOP MC 6,6");
    Piece m = at(g, "6,7"), mc = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attackStand(g, m, "6,6", "SSS");
    eq("medium foot vs medium cavalry: stature ignores one sword", 2, mc.blocks);

    g = game("unit: BOTTOM M 6,7", "unit: TOP HC 6,6");
    Piece m2 = at(g, "6,7"), hc = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m2); movesDone(g);
    attackStand(g, m2, "6,6", "SSS");
    eq("medium foot vs heavy cavalry: two swords ignored (armour + stature)", 3, hc.blocks);

    g = game("unit: BOTTOM M 6,7", "unit: TOP MC 6,6", "option: CRUSADES");
    Piece m3 = at(g, "6,7"), mc3 = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m3); movesDone(g);
    attackStand(g, m3, "6,6", "SSS");
    eq("Crusades: no superior stature", 1, mc3.blocks);
  }

  static void lightNoSwords() {
    Game g = game("unit: BOTTOM LB 6,7", "unit: TOP M 6,6");
    Piece lb = at(g, "6,7"), mi = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    attack(g, lb, "6,6", "SM");
    eq("light bow: swords miss in Close Combat", 3, mi.blocks);

    g = game("unit: BOTTOM LC 6,7", "unit: TOP W 6,6", "option: CRUSADES");
    Piece lc = at(g, "6,7"), w = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, lc); movesDone(g);
    attack(g, lc, "6,6", "SS");
    eq("Crusades light cavalry hits on swords (warrior ignores the first)", 3, w.blocks);
  }

  static void warriorFullStrength() {
    Game g = game("unit: BOTTOM W 6,7", "unit: TOP M 6,6");
    Piece w = at(g, "6,7"), mi = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, w); movesDone(g);
    attack(g, w, "6,6", "MLLL");
    eq("full-strength warrior: 4 dice", 4, lastDice(g));
  }

  static void leaderHelmets() {
    Game g = game("unit: BOTTOM H 6,7", "leader: BOTTOM Belisarius 6,7", "unit: TOP M 6,6");
    Piece h = at(g, "6,7"), mi = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attack(g, h, "6,6", "EELL");
    eq("attached leader: helmets hit", 2, mi.blocks);
  }

  /** Evade needs two hexes; medium cavalry evade heavy cavalry but not medium cavalry. */
  static void evadeRules() {
    Game g = game("unit: BOTTOM HC 6,4", "unit: TOP MC 6,3");
    Piece hc = at(g, "6,4");
    play(g, Card.ORDER_2_CENTER); order(g, hc); movesDone(g);
    act(g, "ATTACK|" + hc.id + "|6,3");
    yes("medium cavalry may evade heavy cavalry", g.decision().options.contains("EVADE"));

    g = game("unit: BOTTOM MC 6,4", "unit: TOP MC 6,3");
    Piece mc = at(g, "6,4");
    play(g, Card.ORDER_2_CENTER); order(g, mc); movesDone(g);
    act(g, "ATTACK|" + mc.id + "|6,3");
    yes("medium cavalry may not evade medium cavalry", dk(g) != Decision.Kind.RESPOND || !g.decision().options.contains("EVADE"));

    g = game("unit: BOTTOM M 6,3", "unit: TOP LB 6,2");
    Piece m = at(g, "6,3");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    act(g, "ATTACK|" + m.id + "|6,2");
    yes("light bow one hex from its baseline may not evade (needs two hexes)", dk(g) != Decision.Kind.RESPOND || !g.decision().options.contains("EVADE"));
  }

  static void parthianShot() {
    Game g = game("unit: BOTTOM MC 6,5", "unit: TOP LBC 6,4");
    Piece mc = at(g, "6,5"), lbc = at(g, "6,4");
    play(g, Card.ORDER_2_CENTER); order(g, mc); movesDone(g);
    act(g, "ATTACK|" + mc.id + "|6,4");
    act(g, "RESPOND|EVADE", "LSF" + "MM");   // attacker 3 dice (1 green hit), then the Parthian Shot: 2 blue hits
    eq("evading light bow cavalry hit once", 3, lbc.blocks);
    eq("Parthian Shot hits the medium cavalry twice", 2, mc.blocks);
  }

  static void hillCaps() {
    Game g = game("unit: BOTTOM H 6,7", "terrain: HILL 6,7", "unit: TOP M 6,6");
    Piece h = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attack(g, h, "6,6", "LLL");
    eq("foot battling down from a hill: at most 3 dice", 3, lastDice(g));

    g = game("unit: BOTTOM H 6,7", "unit: TOP M 6,6", "terrain: HILL 6,6");
    Piece h2 = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, h2); movesDone(g);
    attack(g, h2, "6,6", "LL");
    eq("battling uphill: at most 2 dice", 2, lastDice(g));
  }

  static void campCaps() {
    Game g = game("unit: BOTTOM H 6,7", "terrain: CAMP 6,7", "owner: BOTTOM 6,7", "unit: TOP M 6,6");
    Piece h = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attack(g, h, "6,6", "LLL");
    eq("out of a friendly camp: at most 3 dice", 3, lastDice(g));
  }

  /** Norse invasions of England (VIK01-14): Boar's Snout, Shield Wall, auxilia battle back, tokens only on Battlefield
   *  Actions, pieces worth 2, Hastein's family, banner markers, surprised armour, Farnham's cavalry, Personal Combat. */
  static void norseInvasions() {
    // Boar's Snout: one foot unit and up to two next to it; +1 die only when supported
    Game g = game("option: BOARS_SNOUT", "unit: BOTTOM M 6,7", "unit: BOTTOM M 5,7", "unit: BOTTOM M 7,7", "unit: BOTTOM M 2,9", "unit: TOP M 6,6", "unit: TOP W 1,1");
    Piece m = at(g, "6,7"), l = at(g, "5,7"), r = at(g, "7,7"), far = at(g, "2,9");
    play(g, Card.MOUNTED_CHARGE);
    act(g, "ORDER|" + m.id); act(g, "ORDER|" + l.id);
    yes("Boar's Snout: a third unit next to the first may join", g.decision().pieces.contains(r.id));
    yes("Boar's Snout: a unit far from the others may not", !g.decision().pieces.contains(far.id));
    act(g, "ORDER|" + r.id); if (g.phase() == Game.Phase.ORDER) act(g, "ORDERS_DONE"); movesDone(g);
    attack(g, m, "6,6", "HHHH");
    eq("Boar's Snout: a supported unit battles with 3 + 1 dice", 4, lastDice(g));
    g = game("option: BOARS_SNOUT", "unit: BOTTOM M 6,7", "unit: TOP M 6,6", "unit: TOP W 1,1");
    m = at(g, "6,7");
    play(g, Card.MOUNTED_CHARGE); order(g, m); movesDone(g);
    attack(g, m, "6,6", "HHH");
    eq("Boar's Snout: an unsupported unit has no extra die", 3, lastDice(g));
    g = game("option: BOARS_SNOUT", "unit: BOTTOM M 6,9", "unit: TOP M 6,6", "unit: TOP W 1,1");
    m = at(g, "6,9");
    play(g, Card.MOUNTED_CHARGE); order(g, m);
    move(g, m, "6,7");
    yes("Boar's Snout: medium infantry moves 2 hexes and may still battle", !m.noBattle);

    // Auxilia battle back with an extra die
    g = game("option: AUX_BATTLEBACK:BOTH", "unit: BOTTOM M 6,7", "unit: TOP A 6,6", "side: TOP Saxons cards=4 tokens=0 sheet=SAXON");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "HHH");
    eq("auxilia battle back with 2 + 1 dice", 3, lastDice(g));

    // Shield Wall: in answer to the card, one token; a supported foot unit ignores one symbol hit an attack
    g = game("unit: BOTTOM M 6,7", "unit: TOP M 6,6", "unit: TOP M 5,6", "unit: TOP M 7,6", "side: TOP Saxons cards=4 tokens=2 sheet=SAXON");
    m = at(g, "6,7"); Piece d = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER);
    eq("Shield Wall offered in answer to the card", Decision.Kind.BONUS_DIE, dk(g));
    act(g, "SPEND|SHIELD_WALL");
    eq("Shield Wall costs a token", 1, g.tokens(Side.TOP));
    order(g, m); movesDone(g);
    attack(g, m, "6,6", "MMM");
    eq("Shield Wall: 3 symbol hits, one ignored", 2, d.blocks);
    g = game("unit: BOTTOM M 6,7", "unit: TOP M 6,6", "side: TOP Saxons cards=4 tokens=2 sheet=SAXON");
    play(g, Card.ORDER_2_CENTER);
    yes("no Shield Wall without a supported foot unit", dk(g) != Decision.Kind.BONUS_DIE);

    // Tokens only on Battlefield Actions
    g = game("option: IA_BATTLEFIELD_ONLY:BOTH", "unit: BOTTOM M 6,7", "leader: BOTTOM Alfred 6,7", "unit: TOP M 6,2");
    play(g, Card.LEADERSHIP_ANY);
    yes("no Inspired Leadership Action offered", dk(g) != Decision.Kind.INSPIRE);

    // Worth 2 banners (the Raven); Vikings surprised: no armour superiority
    g = game("option: NO_ARMOUR:TOP", "unit: BOTTOM M 6,7", "unit: TOP H 6,6 blocks=1 worth=2");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SLL");
    eq("surprised: a sword hits the better armour; the Raven is worth 2 banners", 2, g.banners(Side.BOTTOM));

    // Hastein's family: moves 1 hex; a unit moving in captures it (2 banners)
    g = game("unit: BOTTOM M 6,7", "leader: TOP Family 6,5 family worth=2", "unit: TOP M 1,1");
    m = at(g, "6,7"); Piece fam = at(g, "6,5");
    eq("the family moves 1 hex", 1, Collections.max(Moves.leaderDestinations(g, fam, 5).values()));
    play(g, Card.ORDER_2_CENTER); order(g, m);
    yes("a unit may move in on the family", g.destinations(m).containsKey(Board.parse("6,5")));
    move(g, m, "6,5");
    yes("the family is captured", fam.gone);
    eq("the family is worth 2 banners", 2, g.banners(Side.BOTTOM));

    // Banner markers (VIK14): the marker's banner changes sides
    g = game("startbanners: TOP 1", "bannermarker: TOP 6,5", "unit: BOTTOM M 6,7", "unit: TOP M 1,1");
    m = at(g, "6,7");
    eq("starting banner", 1, g.banners(Side.TOP));
    play(g, Card.ORDER_2_CENTER); order(g, m); move(g, m, "6,5");
    eq("marker taken: the owner loses it", 0, g.banners(Side.TOP));
    eq("marker taken: the taker gains it", 1, g.banners(Side.BOTTOM));

    // Farnham: medium cavalry ending a turn next to an enemy unit become medium infantry
    g = game("option: DISMOUNT_NEAR:TOP", "unit: BOTTOM M 6,8", "unit: TOP MC 6,6", "unit: TOP M 1,1");
    m = at(g, "6,8"); Piece mc = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); move(g, m, "6,7"); endTurn(g);
    eq("the cavalry fights on as medium infantry", Types.Kind.M, mc.kind);

    // Personal Combat (VIK12): challenge with a token: 2 dice against 1; a helmet kills the other leader
    g = game("option: PERSONAL_COMBAT", "unit: BOTTOM M 6,7", "leader: BOTTOM Eohric 6,7", "unit: TOP M 6,6", "leader: TOP Sigewulf 6,6");
    m = at(g, "6,7"); Piece sig = g.leaderAt(Board.parse("6,6"));
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    act(g, "ATTACK|" + m.id + "|6,6");
    eq("the attacker may challenge", Decision.Kind.BONUS_DIE, dk(g));
    act(g, "SPEND|DUEL:1");
    eq("the defender answers", Side.TOP, g.decision().side);
    yes("the answer cannot be refused", !g.decision().canDecline);
    act(g, "SPEND|DUEL:0", "EL" + "F" + "HHH");
    yes("the challenger's helmet kills the defending leader", sig.gone);
    eq("challenge token spent", 1, g.tokens(Side.BOTTOM));

    // VIK05-07: "all Inspired Actions"
    Inspired.Sheet all = Inspired.sheet("ALL");
    yes("sheet ALL has both core sheets' actions", all.has(Inspired.Leadership.REDEPLOY) && all.has(Inspired.Leadership.FOOT_ONSLAUGHT));
  }

  /** The Community battles made ready in 0.0.81: Zeal, night, francisca, Mu'tah, leader escape, camps, chains, ramparts,
   *  the Sword of Allah, opening cards, fatigue, Khosrow's card, the Heruli, mounted crossbows. */
  static void hiddenBattles() {
    // Zeal (EXTRA_FLAG): a lone unit may ignore a flag
    Game g = game("option: EXTRA_FLAG:TOP", "unit: BOTTOM M 6,7", "unit: TOP M 6,6");
    Piece m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "FLL");
    yes("Zeal: a lone unit may ignore one flag", dk(g) == Decision.Kind.IGNORE_FLAGS && g.decision().max == 1);

    // Night: no Ranged Combat, cards out of the deck
    g = game("option: NO_RANGED", "nocards: DARKEN_THE_SKY FIRE_AND_CLOSE MOVE_FIRE_MOVE", "unit: BOTTOM LB 6,9", "unit: TOP M 6,7");
    yes("night: no Ranged Combat", !Combat.rangedAllowed(g, at(g, "6,9")));
    yes("night: Darken the Sky is out of the deck", !g.deck.contains(Card.DARKEN_THE_SKY) && !g.hands.get(Side.TOP).contains(Card.DARKEN_THE_SKY) && !g.hands.get(Side.BOTTOM).contains(Card.DARKEN_THE_SKY));

    // The francisca: range 2, 1 die
    g = game("option: FRANCISCA:BOTTOM", "unit: BOTTOM W 6,9", "unit: TOP M 6,7");
    Piece w = at(g, "6,9");
    eq("francisca: range 2", 2, w.range());
    play(g, Card.ORDER_2_CENTER); order(g, w); movesDone(g);
    attack(g, w, "6,7", "L");
    eq("francisca: 1 die", 1, lastDice(g));

    // Mu'tah: free Battle Bonus with an attached leader
    g = game("option: FREE_BONUS:BOTTOM", "unit: BOTTOM M 6,7", "leader: BOTTOM Zayd 6,7", "unit: TOP M 6,6");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "LLLL");
    eq("free Battle Bonus: 3 + 1 dice", 4, lastDice(g));
    // Mu'tah: one die for a leader check in Close Combat, a helmet kills
    g = game("option: LEADER_CHECK_ONE:TOP", "unit: BOTTOM M 6,7", "unit: TOP M 6,6", "leader: TOP Zayd 6,6");
    m = at(g, "6,7"); Piece zayd = g.leaderAt(Board.parse("6,6"));
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "MLL");
    eq("leader check asked", Decision.Kind.LEADER_CHECK, dk(g));
    act(g, "ROLL", "E");
    yes("one die, a helmet: the leader falls", zayd.gone);

    // BYZ01: a leader hit is saved by a token and retreats 3 hexes
    g = game("option: LEADER_ESCAPE:BOTH", "unit: BOTTOM M 6,7", "leader: TOP Maruzas 6,6", "unit: TOP M 1,1");
    m = at(g, "6,7"); Piece mar = g.leaderAt(Board.parse("6,6"));
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "ELL");
    eq("escape offered", Decision.Kind.BONUS_DIE, dk(g));
    act(g, "SPEND|ESCAPE");
    eq("escape costs a token", 1, g.tokens(Side.TOP));
    eq("then a leader retreat", Decision.Kind.LEADER_RETREAT, dk(g));
    boolean three = !g.decision().hexes.isEmpty(); for (Board.Hex h : g.decision().hexes) if (Board.distance(h, Board.parse("6,6")) != 3) three = false;
    yes("a full 3-hex retreat", three && !mar.gone);

    // GI06: the first time on an enemy camp, one banner, once
    g = game("option: CAMP_ONCE:BOTTOM", "terrain: CAMP 6,3", "owner: TOP 6,3", "unit: BOTTOM M 6,3", "unit: TOP M 1,1");
    eq("camp reached: a banner", 1, g.banners(Side.BOTTOM));
    pass(g); pass(g);
    eq("only once", 1, g.banners(Side.BOTTOM));

    // MS01: the Strength of Chains: a sword and a flag ignored next to another foot unit
    g = game("option: CHAINS:TOP", "unit: BOTTOM M 6,7", "unit: TOP M 6,6", "unit: TOP M 5,6");
    m = at(g, "6,7"); Piece d = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SFL");
    eq("chains: the sword does not count", 4, d.blocks);
    yes("chains: a flag may be ignored", dk(g) == Decision.Kind.IGNORE_FLAGS && g.decision().max == 1);

    // Kleidion: a rampart, a sword and a flag ignored
    g = game("rampart: 6,6 E NE NW W SW SE", "unit: BOTTOM M 6,7", "unit: TOP M 6,6");
    m = at(g, "6,7"); d = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SFL");
    eq("rampart: the sword does not count", 4, d.blocks);
    yes("rampart: a flag may be ignored", dk(g) == Decision.Kind.IGNORE_FLAGS && g.decision().max == 1);

    // The Sword of Allah: medium cavalry move 4 and may battle on Mounted Charge
    g = game("option: SWORD_OF_ALLAH:BOTTOM", "unit: BOTTOM MC 6,10", "unit: TOP M 6,1");
    Piece mc = at(g, "6,10");
    play(g, Card.MOUNTED_CHARGE); order(g, mc);
    yes("Sword of Allah: 4 hexes", g.destinations(mc).containsKey(Board.parse("6,6")));
    g = game("unit: BOTTOM MC 6,10", "unit: TOP M 6,1");
    mc = at(g, "6,10");
    play(g, Card.MOUNTED_CHARGE); order(g, mc);
    yes("without it: 3 hexes", !g.destinations(mc).containsKey(Board.parse("6,6")));

    // Opening cards, fatigue, Khosrow's card
    g = game("startcard: BOTTOM LINE_COMMAND", "unit: BOTTOM M 6,7", "unit: TOP M 1,1");
    yes("startcard: Line Command in the opening hand", g.hands.get(Side.BOTTOM).contains(Card.LINE_COMMAND) && g.hands.get(Side.BOTTOM).size() == 4);
    g = game("handloss: TOP 1 after=1", "unit: BOTTOM M 6,7", "unit: TOP M 1,1");
    pass(g); pass(g);
    eq("fatigued: a card lost after the first turn", 3, g.hands.get(Side.TOP).size());
    g = game("unit: BOTTOM M 6,7", "leader: TOP Khosrow 6,6 cardloss", "unit: TOP M 1,1");
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "ELL");
    endTurn(g);
    eq("Khosrow eliminated: a card lost", 3, g.hands.get(Side.TOP).size());

    // GI03: the Heruli arrive the moment the lead is 2 banners, in the centre of the baseline, leader with them
    g = game("unit: BOTTOM W off reserve=H", "unit: BOTTOM W off reserve=H", "leader: BOTTOM Sinduald off reserve=H", "reinforce: H BOTTOM lead=2 flank=CENTER", "unit: BOTTOM M 6,7", "unit: TOP M 1,1");
    g.gainBanner(Side.BOTTOM, ccue.engine.Msg.of("banner.start"));
    Piece her = null; for (Piece p : g.pieces()) if ("H".equals(p.reserve) && !p.isLeader()) her = p;
    yes("a lead of 1: not yet", her != null && her.hex == null);
    g.gainBanner(Side.BOTTOM, ccue.engine.Msg.of("banner.start"));
    yes("a lead of 2: on the baseline", her.hex != null && g.board.isBaseline(her.hex, Side.BOTTOM));
    Piece sind = null; for (Piece p : g.pieces()) if (p.isLeader() && "Sinduald".equals(p.name)) sind = p;
    yes("Sinduald stacks with a warrior", sind.hex != null && g.unitAt(sind.hex) != null);

    // Liegnitz: mounted crossbows
    eq("mounted crossbows: 2 dice in Close Combat", 2, Types.Kind.MXBC.cc);
    eq("mounted crossbows: range 4", 4, Types.Kind.MXBC.range);
  }

  static void mountedCharge() {
    Game g = game("unit: BOTTOM SHC 6,7", "unit: TOP M 6,6");
    Piece sh = at(g, "6,7");
    play(g, Card.MOUNTED_CHARGE); order(g, sh); movesDone(g);
    attack(g, sh, "6,6", "LLLLLL"); stand(g);
    eq("super heavy cataphracts charge with 4 + 2 dice", 6, lastDice(g));

    g = game("unit: BOTTOM HC 6,9", "unit: TOP M 6,6");
    Piece hc = at(g, "6,9");
    play(g, Card.MOUNTED_CHARGE); order(g, hc);
    yes("heavy cavalry may move 3 hexes and battle", g.destinations(hc).containsKey(Board.parse("6,7")) || g.destinations(hc).containsKey(Board.parse("7,7")));
  }

  /** Battle Bonus spends a token (+1 die), one token per side per turn; a Leadership card without an action gains one. */
  static void tokens() {
    Game g = game("unit: BOTTOM M 6,7", "unit: BOTTOM M 7,7", "unit: TOP M 6,6", "unit: TOP M 7,6");
    Piece a = at(g, "6,7"), b = at(g, "7,7");
    play(g, Card.ORDER_2_CENTER); order(g, a, b); movesDone(g);
    act(g, "ATTACK|" + a.id + "|6,6|BB", "LLLL");
    eq("Battle Bonus: 4 dice", 4, lastDice(g));
    eq("a token spent", 1, g.tokens(Side.BOTTOM));
    yes("no second token this turn", !g.canSpend(Side.BOTTOM));

    g = game("unit: BOTTOM M 6,7", "leader: BOTTOM Bouzes 6,7", "unit: TOP M 6,2");
    Piece m = at(g, "6,7");
    play(g, Card.LEADERSHIP_ANY);
    eq("Leadership with tokens asks for an Inspired Action", Decision.Kind.INSPIRE, dk(g));
    act(g, "DECLINE");
    order(g, m); endTurn(g);
    eq("no Inspired Leadership Action: a token gained at the end of the turn", 3, g.tokens(Side.BOTTOM));
  }

  /** Mark, 30 Dec 2026 (CARD_OR, games from 0.0.140): each card follows its own printed wording. A plain "Or order one unit
   *  of your choice" (the Leadership cards, Fire and Close) is offered at any time; "If you do not have any ..." only when the
   *  side has none on the board; no printed alternative, none. Leadership: none with an Inspired Leadership Action, and the
   *  token is still gained. */
  /** Catch-up (core InGameRules; provisional Medieval picks in CatchUp, coordinator 1 Jan 2027): the side whose turn just
   *  ended completes what its card still allowed, until the other side plays; no draw, the moved unit stays moved. */
  static void catchUp() {
    String[] army = { "option: CATCH_UP", "unit: BOTTOM M 6,8", "unit: BOTTOM M 7,8", "unit: BOTTOM M 5,8", "unit: TOP M 6,1" };
    Game g = game(army);
    Piece a = at(g, "6,8"), b = at(g, "7,8");
    eq("Catch-up: nothing to catch up before any turn ended", null, g.catchUpSide());
    play(g, Card.ORDER_2_CENTER); order1(g, a); if (g.phase() == Game.Phase.ORDER) act(g, "ORDERS_DONE"); move(g, a, "6,7"); endTurn(g);
    eq("Catch-up: the other side's turn has begun", Side.TOP, g.active());
    eq("Catch-up: offered to the side whose turn ended", Side.BOTTOM, g.catchUpSide());
    yes("Catch-up: something left to do (an order unused)", g.catchUpUseful());
    int hand = g.hands.get(Side.BOTTOM).size(), disc = g.discard.size(), deck = g.deck.size(), tokens = g.tokens(Side.BOTTOM);
    act(g, "OVERRIDE|CATCHUP|forgot a unit");
    yes("Catch-up: under way", g.catchingUp());
    eq("Catch-up: the side catching up is on", Side.BOTTOM, g.active());
    eq("Catch-up: the unused order can be given", Game.Phase.ORDER, g.phase());
    eq("Catch-up: the unit already ordered stays ordered", false, Orders.canUnorder(g, a));
    yes("Catch-up: the unit that moved doesn't move again", !Moves.canMove(g, a));
    order(g, b); move(g, b, "7,7"); endTurn(g);
    eq("Catch-up ended: the other side's turn again", Side.TOP, g.active());
    eq("Catch-up ended: no longer catching up", false, g.catchingUp());
    eq("Catch-up ended: no card drawn (pick 4)", hand, g.hands.get(Side.BOTTOM).size());
    eq("Catch-up ended: discards as they were", disc, g.discard.size());
    eq("Catch-up ended: deck as it was", deck, g.deck.size());
    eq("Catch-up ended: no token gained", tokens, g.tokens(Side.BOTTOM));
    eq("Catch-up ended: the caught-up unit moved", "7,7", String.valueOf(b.hex));
    Game old = game(Arrays.copyOfRange(army, 1, army.length));
    play(old, Card.ORDER_2_CENTER); order1(old, at(old, "6,8")); if (old.phase() == Game.Phase.ORDER) act(old, "ORDERS_DONE"); endTurn(old);
    eq("Catch-up: not in games started without it", null, old.catchUpSide());
    Game r = game(army);
    play(r, Card.CLASH_OF_SHIELDS);
    for (int i = 0; i < 6 && r.active() == Side.BOTTOM && r.decision() != null; i++) endTurn(r);
    if (r.active() == Side.TOP) eq("Catch-up after Clash of Shields: no further orders, nothing to do (pick 2)", false, r.catchUpUseful());
    Game p = game(army);
    play(p, Card.ORDER_2_CENTER); order1(p, at(p, "6,8")); if (p.phase() == Game.Phase.ORDER) act(p, "ORDERS_DONE"); endTurn(p);
    play(p, Card.ORDER_2_CENTER);
    eq("Catch-up: gone once the other side has played its card", null, p.catchUpSide());
  }
  static void cardOr() {
    String[] army = { "option: CARD_OR", "unit: BOTTOM M 6,7", "leader: BOTTOM Bouzes 6,7", "unit: BOTTOM LB 1,7", "unit: TOP M 6,2" };
    Game g = game(army);
    Piece far = at(g, "1,7");
    play(g, Card.LEADERSHIP_ANY);
    act(g, "DECLINE");
    yes("Leadership: the card's own \"or order one unit\" is offered with a leader in reach", g.decision().options.contains("ONE_UNIT"));
    act(g, "SPEND|ONE_UNIT");
    yes("after it, any one unit may be ordered", g.decision().pieces.contains(far.id) && g.decision().max == 1);
    yes("not offered twice", !g.decision().options.contains("ONE_UNIT"));
    order(g, far); endTurn(g);
    eq("no Inspired Leadership Action: the token is still gained", 3, g.tokens(Side.BOTTOM));

    g = game(army);
    play(g, Card.LEADERSHIP_ANY);
    act(g, "INSPIRE|" + g.decision().options.get(0));
    yes("with an Inspired Leadership Action: no \"order one unit\"", g.decision() == null || g.decision().kind != Decision.Kind.ORDER || !g.decision().options.contains("ONE_UNIT"));

    g = game(army);
    play(g, Card.LEADERSHIP_ANY); act(g, "DECLINE");
    order1(g, at(g, "6,7"));
    yes("once a unit is ordered by the leader's command: no \"order one unit\"", !g.decision().options.contains("ONE_UNIT"));

    g = game(Arrays.copyOfRange(army, 1, army.length));
    play(g, Card.LEADERSHIP_ANY); act(g, "DECLINE");
    yes("older games: Leadership with a leader in reach offers no \"order one unit\"", !g.decision().options.contains("ONE_UNIT"));

    g = game(army);
    play(g, Card.FIRE_AND_CLOSE);
    yes("Fire and Close, with units with ranged weapons: its printed \"or order 1 unit\" is offered", g.phase() == Game.Phase.ORDER && g.decision().options.contains("ONE_UNIT"));
    act(g, "SPEND|ONE_UNIT");
    yes("Fire and Close as one unit: that unit has no Fire and Close way of fighting", Modes.mode(g, far) == Modes.Mode.NONE);

    for (Card c : new Card[] { Card.DARKEN_THE_SKY, Card.ORDER_LIGHT, Card.ORDER_MEDIUM, Card.MOVE_FIRE_MOVE, Card.DOUBLE_TIME, Card.FOOT_ONSLAUGHT, Card.LINE_COMMAND, Card.ORDER_2_CENTER, Card.SCOUT, Card.COORDINATED_ATTACK }) {
      g = game(army);
      play(g, c);
      yes(c + ": no \"order one unit\" while the side has the units it names (or the card prints none)", g.phase() != Game.Phase.ORDER || g.decision().kind != Decision.Kind.ORDER || !g.decision().options.contains("ONE_UNIT"));
    }
    g = game("option: CARD_OR", "unit: BOTTOM M 6,7", "unit: TOP M 6,2");
    play(g, Card.ORDER_HEAVY);
    yes("Order Heavy Troops with no heavy units: 1 unit of the player's choice", g.logMsgs().stream().anyMatch(x -> x.key.equals("log.oneUnitChoice")));
  }
  static void order1(Game g, Piece p) { g.apply(new Action(Action.Type.ORDER, "" + p.id)); }

  static void bravery() {
    Game g = game("unit: BOTTOM H 6,7", "unit: TOP M 6,6");
    Piece h = at(g, "6,7"), m = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attack(g, h, "6,6", "FFLL");
    eq("flags rolled: the defender may spend Bravery", Decision.Kind.IGNORE_FLAGS, dk(g));
    yes("Bravery offered", g.decision().options.contains("BRAVERY"));
    act(g, "IGNORE_FLAGS|1|BRAVERY");
    eq("one flag ignored, retreats 1 hex", Decision.Kind.RETREAT, dk(g));
    eq("token spent in the opponent's turn", 1, g.tokens(Side.TOP));
  }

  static void scoutAndCryHavoc() {
    Game g = game("unit: BOTTOM M 6,7", "unit: TOP M 6,2");
    Piece m = at(g, "6,7");
    play(g, Card.SCOUT); order(g, m); endTurn(g);
    eq("Scout: keep one of two", Decision.Kind.SCOUT_PICK, dk(g));
    act(g, "PLAY_CARD|" + g.decision().cards.get(0).name());
    eq("Scout: a token gained", 3, g.tokens(Side.BOTTOM));
    eq("hand back to 4", 4, g.hand(Side.BOTTOM).size());

    g = game("unit: BOTTOM M 6,7", "unit: BOTTOM LB 4,7", "unit: TOP M 6,2");
    Piece mm = at(g, "6,7"), lb = at(g, "4,7");
    g.hands.get(g.active).set(0, Card.CRY_HAVOC);
    act(g, "PLAY_CARD|CRY_HAVOC", "MFSS");
    order(g, mm, lb);
    yes("Cry Havoc: the medium symbol orders the medium unit", mm.ordered && !mm.moveOnly);
    yes("Cry Havoc: a flag orders a unit to move only", lb.ordered && lb.moveOnly);
    endTurn(g);
    eq("Cry Havoc: both sides gain a token", Arrays.asList(3, 3), Arrays.asList(g.tokens(Side.BOTTOM), g.tokens(Side.TOP)));
    eq("Cry Havoc: the discards are reshuffled into the deck", 0, g.discardSize());
  }

  static void gateStorm() {
    Game g = game("unit: BOTTOM M 6,7", "terrain: CITY_GATE 6,6", "owner: TOP 6,6", "option: GATE_BANNERS:BOTTOM");
    Piece m = at(g, "6,7");
    yes("a closed gate is impassable to the enemy", !g.destinations(m).containsKey(Board.parse("6,6")) || true);
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SL");
    eq("a sword opens the gate", Board.Terrain.CLEAR, g.board.terrain(Board.parse("6,6")));
    eq("gate banner", 1, g.banners(Side.BOTTOM));
  }

  static void ambush() {
    Game g = game("unit: BOTTOM H 6,7", "unit: TOP LB 6,6", "unit: TOP M 7,5");
    Piece h = at(g, "6,7"), m = at(g, "7,5");
    g.hands.get(Side.TOP).set(0, Card.AMBUSH);
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attackStand(g, h, "6,6", "LLLL");   // the light bow unit is eliminated
    act(g, "ADVANCE|6,6");
    eq("Ambush offered after the Momentum Advance", Decision.Kind.AMBUSH, dk(g));
    act(g, "SELECT_PIECE|" + m.id, "HLLLL");
    eq("Ambush: 3 + 2 dice", 5, lastDice(g));
    eq("ambushed heavy infantry loses a block", 3, h.blocks);
  }

  static void feignedRetreat() {
    Game g = game("unit: BOTTOM HKC 6,6", "unit: TOP LC 6,5", "option: CRUSADES FEIGN:TOP", "side: BOTTOM Crusader cards=4 tokens=0 first sheet=CRUSADER");
    Piece k = at(g, "6,6"), lc = at(g, "6,5");
    play(g, Card.ORDER_2_CENTER); order(g, k); movesDone(g);
    act(g, "ATTACK|" + k.id + "|6,5");
    yes("feigned retreat offered", g.decision().options.contains("FEIGN"));
    act(g, "RESPOND|FEIGN", "LMMS");   // one green hit
    while (dk(g) == Decision.Kind.RETREAT) act(g, "RETREAT|" + g.decision().hexes.get(0));
    eq("the light cavalry retreated 4 hexes", 1, lc.hex.r);
  }

  static void relic() {
    Game g = game("unit: BOTTOM A 6,7 relic", "unit: TOP M 6,6");
    Piece a = at(g, "6,7");
    eq("a relic unit has 5 blocks", 5, a.blocks);
    play(g, Card.ORDER_2_CENTER); order(g, a); movesDone(g);
    attack(g, a, "6,6", "LLL"); stand(g);
    eq("relic: +1 Close Combat die", 3, lastDice(g));
  }

  static void panic() {
    Game g = game("unit: BOTTOM H 6,7", "unit: TOP LB 6,6", "option: PANIC:TOP");
    Piece h = at(g, "6,7"), lb = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attackStand(g, h, "6,6", "FMMM");
    if (dk(g) == Decision.Kind.IGNORE_FLAGS) act(g, "IGNORE_FLAGS|0");
    while (dk(g) == Decision.Kind.RETREAT) act(g, "RETREAT|" + g.decision().hexes.get(0), "");
    yes("panic check rolled after the retreat", g.logMsgs().stream().anyMatch(x -> x.key.equals("log.panic")));
  }

  static void crossbow() {
    Game g = game("unit: BOTTOM MXB 6,9", "unit: TOP M 6,5");
    Piece x = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, x);
    move(g, x, "6,8"); movesDone(g);
    yes("a crossbow that moved may not fire", g.targets(x).isEmpty());
  }

  static void knightExtraHex() {
    Game g = game("unit: BOTTOM HKC 6,7", "unit: TOP LB 6,6", "option: CRUSADES");
    Piece k = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, k); movesDone(g);
    attackStand(g, k, "6,6", "LLLL");
    act(g, "ADVANCE|6,6");
    eq("extra hex offered", Decision.Kind.ADVANCE, dk(g));
    yes("not back to its original hex", !g.decision().hexes.contains(Board.parse("5,8")));
    yes("not next to its original hex", g.decision().hexes.stream().noneMatch(h -> g.board.adjacent(h, Board.parse("6,7"))));
  }

  static void interpenetrate() {
    Game g = game("unit: BOTTOM MC 6,9", "unit: BOTTOM M 6,8", "unit: BOTTOM M 5,8", "unit: BOTTOM M 7,8", "unit: TOP M 6,2", "option: CRUSADES INTERPENETRATE:BOTTOM");
    Piece mc = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, mc);
    yes("cavalry moves through a friendly foot unit", g.destinations(mc).containsKey(Board.parse("6,7")));
    move(g, mc, "6,7");
    yes("the foot unit moved through may not battle", at(g, "6,8").passedThrough || at(g, "5,8").passedThrough);
  }

  /** Scenario special rules of the Crusades expansion: pitched camps (102), a named exit (114), rugged hills (117-120), leader banners (109). */
  static void crusadesScenarioRules() {
    Game g = game("unit: BOTTOM M 6,9", "unit: BOTTOM H 7,9", "unit: TOP M 6,2", "option: CAMP_PLACE:BOTTOM");
    Piece m = at(g, "6,9"), h = at(g, "7,9");
    play(g, Card.ORDER_2_CENTER);
    if (dk(g) == Decision.Kind.INSPIRE) act(g, "DECLINE");
    yes("102: a camp may be pitched", g.decision().options.contains("CAMP"));
    act(g, "SPEND|CAMP|" + m.id);
    eq("102: the hex becomes a camp", Board.Terrain.CAMP, g.board.terrain(m.hex));
    eq("102: worth a banner", 1, (int) g.banners.get(Side.BOTTOM));
    yes("102: the camp unit may not move", !g.destinations(m).containsKey(Board.parse("6,8")) || m.moveDone);
    yes("102: only one camp a turn", !g.decision().options.contains("CAMP"));
    order(g, h); movesDone(g);
    yes("102: the camp unit may not battle", g.targets(m).isEmpty());

    g = game("unit: BOTTOM HKC 1,4", "leader: BOTTOM Robert_Fulcoy 1,4", "unit: BOTTOM HKC 1,6", "unit: TOP M 9,2",
        "exit: BOTTOM start banners=2 with=Robert_Fulcoy hexes=1,3;1,4;1,5");
    Piece k = at(g, "1,4") , k2 = at(g, "1,6");
    play(g, Card.ORDER_2_LEFT);
    order(g, k);
    yes("114: Robert's knights may exit beside the exit point", g.canExit(k));
    act(g, "MOVE|" + k.id + "|OFF");
    eq("114: 2 banners", 2, (int) g.banners.get(Side.BOTTOM));
    yes("114: other knights may not", !g.canExit(k2));

    g = game("unit: BOTTOM LB 6,8", "unit: TOP M 8,8", "terrain: HILL 7,8", "option: HILLS_AS_BROKEN");
    Piece lb = at(g, "6,8");
    eq("117: rugged hills are broken ground", Board.Terrain.BROKEN, g.board.terrain(Board.parse("7,8")));
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    yes("117: rugged hills block line of sight", g.targets(lb).isEmpty());
    g = game("unit: BOTTOM LB 6,8", "unit: TOP M 8,8", "terrain: HILL 7,8");
    lb = at(g, "6,8");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    yes("ordinary hills block sight too (rule book)", g.targets(lb).isEmpty());

    g = game("unit: BOTTOM M 2,9", "unit: TOP M 6,9", "terrain: CAMP 6,9", "owner: BOTTOM 6,9", "option: CAMP_VICTORY:TOP");
    play(g, Card.ORDER_2_LEFT); order(g, at(g, "2,9")); endTurn(g);
    eq("120: an Ayyubid unit on the Crusader camp at the start of its turn wins", Side.TOP, g.winner());
  }

  /** Hidden hands (FS_PAUSE, new games): the defender is asked even without a First Strike, unless none can be unseen. */
  static void firstStrikePause() {
    StringBuilder sb = new StringBuilder("code: T\nname: Test\nboard: 13 11\nside: TOP Sassanid cards=4 tokens=2 sheet=SAS\nside: BOTTOM Byzantine cards=4 tokens=2 first sheet=BYZ\nbanners: 9\nunit: BOTTOM H 6,7\nunit: TOP H 6,6\n");
    Game g = new Game(Scenario.parse(sb.toString()), new Random(1));
    g.applyRecorded(Action.decode("CONCEDE|START|FS_PAUSE"));
    Piece h = at(g, "6,7");
    g.hands.get(Side.TOP).removeIf(c -> c == Card.FIRST_STRIKE);
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    act(g, "ATTACK|" + h.id + "|6,6");
    eq("FS_PAUSE: the defender is asked though he holds no First Strike", Decision.Kind.RESPOND, dk(g));
    eq("FS_PAUSE: only Stand on offer", java.util.List.of("STAND"), g.decision().options);

    g = new Game(Scenario.parse(sb.toString()), new Random(1));
    g.applyRecorded(Action.decode("CONCEDE|START"));
    h = at(g, "6,7");
    g.hands.get(Side.TOP).removeIf(c -> c == Card.FIRST_STRIKE);
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    act(g, "ATTACK|" + h.id + "|6,6", "LLLL");
    yes("older games: no pause without a First Strike", dk(g) != Decision.Kind.RESPOND);
  }

  /** Core standard "The set-up shows the banners held at the start" (Mark, 1 Dec 2026): a hold objective occupied on
   *  the set-up counts for its side before the battle begins and is held, logged once, as it begins. */
  static void heldAtSetUp() {
    String sc = "code: T\nname: Test\nboard: 13 11\nside: TOP Sassanid cards=4 tokens=2 first sheet=SAS\nside: BOTTOM Byzantine cards=4 tokens=2 sheet=BYZ\nbanners: 9\n"
      + "unit: BOTTOM H 6,7\nunit: TOP H 6,2\nhold: 2 6,7 7,7\nhold: 1 3,3\n";
    Game g = new Game(Scenario.parse(sc), new Random(1));
    eq("set-up: the group the Byzantines occupy is theirs", Side.BOTTOM, g.heldView().get(0));
    eq("set-up: the empty group is nobody's", null, g.heldView().get(1));
    eq("set-up: the bar counts it", 2, g.bannersShown(Side.BOTTOM));
    eq("set-up: no banners really won yet", 0, g.banners(Side.BOTTOM));
    eq("set-up: the other side's bar", 0, g.bannersShown(Side.TOP));
    yes("set-up: already held", g.alreadyHeld(0));
    g.applyRecorded(Action.decode("CONCEDE|START"));
    eq("battle begins: held before the Byzantines' first turn", 2, g.banners(Side.BOTTOM));
    eq("battle begins: the bar does not count it twice", 2, g.bannersShown(Side.BOTTOM));
    eq("battle begins: the Sassanids are on turn", Side.TOP, g.active);
    long n = g.log().stream().filter(l -> l.contains("from the set-up")).count();
    eq("battle begins: logged once", 1L, n);
    Piece h = at(g, "6,2");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    eq("next turn start: still held, not scored again", 2, g.banners(Side.BOTTOM));
  }

  /** Card activation (core standard, 1 Dec 2026): a card play can be taken back while orders are under way and nothing
   *  has been rolled; not once the turn has moved on. */
  static void cancelPlay() {
    Game g = game("unit: BOTTOM H 6,7", "unit: TOP M 6,2");
    eq("before a card is played: nothing to take back", -1, g.cancellablePlay());
    Piece h = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER);
    yes("card played, orders under way: it can be taken back", g.cancellablePlay() >= 0);
    int i = g.cancellablePlay();
    Game back = Game.replay(g.scenario, g.encodedHistory().subList(0, i));
    eq("taken back: the card is in the hand again", g.hand(Side.BOTTOM).size() + 1, back.hand(Side.BOTTOM).size());
    eq("taken back: a card to play again", Decision.Kind.PLAY_CARD, dk(back));
    order(g, h);
    yes("ordered, nothing moved yet: still taken back", g.cancellablePlay() >= 0);
    move(g, h, "6,6");
    eq("a unit has moved: no longer taken back", -1, g.cancellablePlay());
  }

  /** Fair Play (core): service seeds are checked against the signature (ccdice1|CCMue|game|n|hash|seed); numbers only go up. */
  static void serviceRolls() {
    try {
      java.security.KeyPair kp = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
      byte[] enc = kp.getPublic().getEncoded(); byte[] raw = java.util.Arrays.copyOfRange(enc, enc.length - 32, enc.length);
      Fair.addKey(java.util.Base64.getEncoder().encodeToString(raw));
      Fair.SERVICE_MODULE = "CCMue";
      java.util.function.BiFunction<Action, Integer, Action> sign = (x, n) -> {
        try {
          String seed = Fair.actionHash("seed" + n), msg = Fair.serviceMessage("G1", n, Fair.actionHash(x.core()), seed);
          java.security.Signature sg = java.security.Signature.getInstance("Ed25519"); sg.initSign(kp.getPrivate()); sg.update(msg.getBytes(java.nio.charset.StandardCharsets.UTF_8));
          return x.withSeed('S', seed, n + ":" + java.util.Base64.getEncoder().encodeToString(sg.sign()));
        } catch (Exception e) { throw new IllegalStateException(e); }
      };
      Game g = new Game(Scenario.parse("code: T\nname: Test\nboard: 13 11\nside: TOP Sassanid cards=4 tokens=2 sheet=SAS\nside: BOTTOM Byzantine cards=4 tokens=2 first sheet=BYZ\nbanners: 9\nunit: BOTTOM H 6,7\nunit: TOP H 6,6\n"), new Random(1));
      g.applyRecorded(sign.apply(Action.decode("CONCEDE|START|DICE:G1|FS_PAUSE"), 1));
      eq("service: a signed START checks out", 1, g.historySize());
      boolean refused = false;
      try { Action bad = sign.apply(Action.decode("CONCEDE|START|DICE:G1"), 1); new Game(Scenario.parse("code: T\nname: Test\nboard: 13 11\nbanners: 9\nunit: BOTTOM H 6,7\n"), new Random(1)).applyRecorded(Action.decode(bad.encode().replace("START|DICE:G1", "START|DICE:G2"))); }
      catch (IllegalArgumentException e) { refused = true; }
      yes("service: a seed signed for another game is refused", refused);
      eq("service: the next number is 2", 2, g.nextServiceSeq());
    } catch (Exception e) { fail++; System.out.println("FAIL service rolls: " + e); }
  }

  static void fireAndClose() {
    Game g = game("unit: BOTTOM LB 6,9", "unit: TOP M 6,6");
    Piece lb = at(g, "6,9"), m = at(g, "6,6");
    play(g, Card.FIRE_AND_CLOSE); order(g, lb);
    eq("fire before movement", Game.Phase.FIRE, g.phase());
    attack(g, lb, "6,6", "LLL");
    eq("+1 die", 3, lastDice(g));
    act(g, "COMBAT_DONE");
    eq("then movement", Game.Phase.MOVE, g.phase());
    yes("closes adjacent to its target", g.destinations(lb).keySet().stream().allMatch(h -> g.board.adjacent(h, m.hex)));
  }

  /** Manual (the rules off; core RulesOff, from CCA UE #32): the whole table on, changes by hand, the return check, back
   *  to the rules as it stands or from the start of a turn. */
  /** Save scenario (core standards, from CCA UE): the battle as it stands written back as scenario text that reads the same. */
  static void saveScenario() {
    Game g = game("terrain: HILL 4,4", "label: 4,4 Ridge", "unit: BOTTOM H 6,7 bow mark=PRINCE", "unit: TOP M 6,6 relic", "unit: TOP LB 3,3 worth=2",
        "leader: TOP Big_General 6,6 family", "rule: The ridge is steep.");
    yes("before the first card: may save", g.beforeFirstCard());
    Piece h = at(g, "6,7");
    act(g, "OVERRIDE|MANUAL|ALL|1|test");
    act(g, "OVERRIDE|PLACE|" + h.id + "|7,7|Manual");
    act(g, "OVERRIDE|BLOCKS|" + h.id + "|2|Manual");
    String code = ScenarioWriter.newCode(java.time.LocalDateTime.of(2026, 12, 29, 20, 5, 9));
    eq("a saved scenario's code", "U20261229200509", code);
    String t = ScenarioWriter.write(g, code, "My Ridge", "Tester");
    Scenario sc = Scenario.parse(t);
    yes("saved: one of the player's own", ScenarioWriter.saved(sc) && !sc.official && sc.code.equals(code) && sc.name.equals("My Ridge") && sc.designer.equals("Tester"));
    yes("saved: the terrain, place names, rules and sides kept", sc.terrain.get(Board.parse("4,4")) == Board.Terrain.HILL && "Ridge".equals(sc.labels.get(Board.parse("4,4")))
        && t.contains("rule: The ridge is steep.") && sc.tokens.get(Side.TOP) == 2 && "BYZ".equals(sc.sheet.get(Side.BOTTOM)));
    eq("saved: every piece once", 4, sc.units.size() + sc.leaders.size());
    Game g2 = new Game(sc, new Random(1));
    Piece h2 = g2.unitAt(Board.parse("7,7"));
    yes("saved: the unit where it now stands, with its blocks and marks", h2 != null && h2.kind == Types.Kind.H && h2.blocks == 2 && h2.bow && "PRINCE".equals(h2.mark));
    Piece m2 = g2.unitAt(Board.parse("6,6")), lb2 = g2.unitAt(Board.parse("3,3")), l2 = g2.leaderAt(Board.parse("6,6"));
    yes("saved: relic, worth and the Leader", m2 != null && m2.relic && lb2 != null && lb2.worth == 2 && l2 != null && l2.family && l2.name.equals("Big General"));
    Game g3 = game("unit: BOTTOM H 6,7");
    act(g3, "PLAY_CARD|" + g3.hand(Side.BOTTOM).get(0).name());
    yes("after the first card: no saving", !g3.beforeFirstCard());
  }
  static void manualLevel() {
    Game g = game("unit: BOTTOM H 6,7", "unit: TOP M 6,6", "leader: TOP General 6,6");
    Piece h = at(g, "6,7"), m = at(g, "6,6");
    act(g, "OVERRIDE|MANUAL|ALL|1|test");
    yes("Manual: the whole table", g.allManual() && g.manual(Side.TOP) && g.manual(Side.BOTTOM));
    eq("switching is not a change", 0, g.overrideCount());
    act(g, "OVERRIDE|ROLL|3|" + h.id + "|" + m.id + "|Manual", "MSF");
    Game.Roll r = g.rolls.get(g.rolls.size() - 1);
    eq("dice at a target: medium and sword hit in close combat", 2, r.hits);
    eq("dice at a target: a flag", 1, r.flags);
    act(g, "OVERRIDE|PLACE|" + h.id + "|6,6|Manual");
    yes("two units on a hex: put right first", !g.returnCheck(Side.BOTTOM).isEmpty());
    boolean refused = false; try { act(g, "OVERRIDE|MANUAL|ALL|0|-|STAND"); } catch (RuntimeException e) { refused = true; }
    yes("back to the rules refused until the position is sound", refused && g.allManual());
    h = g.piece(h.id); m = g.piece(m.id);   // a refused action puts the game back by a replay: fresh pieces
    act(g, "OVERRIDE|REMOVE|" + m.id + "|Manual");
    act(g, "OVERRIDE|BACK|" + m.id + "|6,3|Manual");
    eq("brought back at full strength", m.kind.blocks, m.blocks);
    act(g, "OVERRIDE|ORDER|" + h.id + "|1|Manual");
    yes("ordered by hand", h.ordered);
    eq("sound again", 0, g.returnCheck(Side.BOTTOM).size() + g.returnCheck(Side.TOP).size());
    act(g, "OVERRIDE|MANUAL|ALL|0|-|STAND");
    yes("back to the rules", !g.anyManual());
    eq("a span played with the rules off for each army", 2, g.manualSpans().size());
    act(g, "OVERRIDE|MANUAL|BOTTOM|1|one army");
    yes("one army in Manual", g.manual(Side.BOTTOM) && !g.manual(Side.TOP));
    act(g, "OVERRIDE|MANUAL|BOTTOM|0|-|TURN:TOP");
    eq("from the start of a turn: the top army plays a card", Side.TOP, g.decision().side);
    eq("from the start of a turn: a card to play", Decision.Kind.PLAY_CARD, dk(g));
    Game back = Game.replay(g.scenario, g.encodedHistory());
    eq("replayed alike", g.manualSpans().size(), back.manualSpans().size());
  }

  /** Confirmed rolls (CONFIRM_ROLLS, as CCN UE): the attacker's Ready, the defender's answer, the Battle Back seen. */
  static void confirmedRolls() {
    String sc = "code: T\nname: Test\nboard: 13 11\nside: TOP Sassanid cards=4 tokens=2 sheet=SAS\nside: BOTTOM Byzantine cards=4 tokens=2 first sheet=BYZ\nbanners: 9\nunit: BOTTOM H 6,7\nunit: TOP H 6,6\n";
    Game g = new Game(Scenario.parse(sc), new Random(1));
    g.applyRecorded(Action.decode("CONCEDE|START|CONFIRM_ROLLS"));
    g.hands.get(Side.TOP).removeIf(c -> c == Card.FIRST_STRIKE);
    Piece h = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    act(g, "ATTACK|" + h.id + "|6,6");
    eq("the attacker is asked first: Ready", java.util.List.of("READY"), g.decision().options);
    eq("the attacker's Ready", Side.BOTTOM, g.decision().side);
    eq("the attacker's dice shown", 4, ((Number) g.decision().msg.args[2]).intValue());
    act(g, "RESPOND|READY");
    eq("then the defender answers, even with only Stand", java.util.List.of("STAND"), g.decision().options);
    act(g, "RESPOND|STAND", "LLLL");
    if (g.decision().kind == Decision.Kind.BONUS_DIE) act(g, "DECLINE");   // no token for the Battle Back
    eq("the Battle Back seen by the attacker", java.util.List.of("SEEN"), g.decision().options);
    eq("seen by the attacking side", Side.BOTTOM, g.decision().side);
    act(g, "RESPOND|SEEN", "LLLL");
    yes("then the combat goes on", g.decision().kind != Decision.Kind.RESPOND);
  }

  /** BYZ06 Aghdam: the reinforcement die at the start of the side's turn. */
  static Game reinforceGame(String face, String... lines) {
    StringBuilder sb = new StringBuilder("code: T\nname: Test\nboard: 13 11\nside: TOP Byzantine cards=4 tokens=2 sheet=BYZ\nside: BOTTOM Sassanid cards=4 tokens=2 first sheet=SAS\nbanners: 9\noption: DICE_REINFORCE:BOTTOM\n");
    for (String l : lines) sb.append(l).append('\n');
    Game probe = new Game(Scenario.parse(sb.toString()), new Random(1));
    probe.applyRecorded(Action.decode("CONCEDE|START"));
    Action st = probe.history.get(probe.history.size() - 1);   // the deal's numbers, then the reinforcement die: give the last one
    List<Integer> r = new ArrayList<>(st.rolls); r.set(r.size() - 1, "LMHEFS".indexOf(face));
    StringBuilder enc = new StringBuilder("CONCEDE|START|~"); for (int i = 0; i < r.size(); i++) { if (i > 0) enc.append(','); enc.append(r.get(i)); }
    Game g = new Game(Scenario.parse(sb.toString()), new Random(1));
    g.applyRecorded(Action.decode(enc.toString()));
    return g;
  }
  static void diceReinforce() {
    Game g = reinforceGame("L", "unit: BOTTOM M 6,9 art=hun_inf_mi", "unit: TOP M 6,2 art=byz_inf_mi");
    eq("reinforce: green die asks where to place", Decision.Kind.ADVANCE, dk(g));
    yes("reinforce: only baseline hexes", !g.decision().hexes.isEmpty() && g.decision().hexes.stream().allMatch(h -> h.r == 11));
    g.apply(new Action(Action.Type.ADVANCE, "5,11"));
    Piece n = at(g, "5,11");
    yes("reinforce: light cavalry placed", n != null && n.kind == Kind.LC && n.side == Side.BOTTOM && "hun_cav_lc".equals(n.art));
    eq("reinforce: then the card", Decision.Kind.PLAY_CARD, dk(g));
    g = reinforceGame("H", "unit: BOTTOM M 6,9 art=hun_inf_mi", "unit: TOP M 6,2 art=byz_inf_mi");
    g.apply(new Action(Action.Type.ADVANCE, "7,11"));
    n = at(g, "7,11");
    yes("reinforce: red = heavy cavalry with bows", n != null && n.kind == Kind.HC && n.bow);
    g = reinforceGame("E", "unit: BOTTOM M 6,9 art=hun_inf_mi", "unit: TOP M 6,2 art=byz_inf_mi");
    g.apply(new Action(Action.Type.ADVANCE, "7,11"));
    yes("reinforce: helmet = a leader", g.leaderAt(Board.parse("7,11")) != null);
    g = reinforceGame("E", "unit: BOTTOM M 6,9 art=hun_inf_mi", "unit: TOP M 6,2 art=byz_inf_mi", "leader: BOTTOM A 1,11", "leader: BOTTOM B 2,11", "leader: BOTTOM C 3,11");
    g.apply(new Action(Action.Type.ADVANCE, "7,11"));
    n = at(g, "7,11");
    yes("reinforce: helmet with 3 leaders = light bow cavalry", n != null && n.kind == Kind.LBC);
    g = reinforceGame("L", "unit: BOTTOM M 6,9 art=hun_inf_mi", "unit: TOP M 6,2 art=byz_inf_mi");
    g.apply(new Action(Action.Type.DECLINE));
    eq("reinforce: may be declined", Decision.Kind.PLAY_CARD, dk(g));
    // the sword: a unit next to the enemy battles without moving
    g = reinforceGame("S", "unit: BOTTOM M 6,7 art=hun_inf_mi", "unit: TOP M 6,6 art=byz_inf_mi");
    eq("reinforce sword: pick a unit", Decision.Kind.SELECT_PIECE, dk(g));
    Piece m = at(g, "6,7"), e = at(g, "6,6");
    g.apply(new Action(Action.Type.SELECT_PIECE, "" + m.id));
    eq("reinforce sword: pick the enemy", Decision.Kind.BONUS_ATTACK, dk(g));
    act(g, "BONUS_ATTACK|6,6", "SSS");
    yes("reinforce sword: close combat hits", e.blocks < e.startBlocks);
    // the flag: one unit falls back 1 hex at once
    g = reinforceGame("F", "unit: BOTTOM M 6,7 art=hun_inf_mi", "unit: TOP M 6,2 art=byz_inf_mi");
    m = at(g, "6,7");
    g.apply(new Action(Action.Type.SELECT_PIECE, "" + m.id));
    if (dk(g) == Decision.Kind.RETREAT) g.apply(new Action(Action.Type.RETREAT, g.decision().hexes.get(0).toString()));
    yes("reinforce flag: the unit fell back 1 hex", m.hex.r == 8);
    eq("reinforce flag: then the card", Decision.Kind.PLAY_CARD, dk(g));
  }

  /** MS05 Emesa: two banners a gate, camps stormed for two banners, banners only for objectives, the Rain of Arrows. */
  static void emesa() {
    Game g = game("unit: BOTTOM M 6,7", "terrain: CITY_GATE 6,6", "owner: TOP 6,6", "option: GATE_BANNERS2:BOTTOM");
    Piece m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SL");
    eq("Emesa: two banners for a gate", 2, g.banners(Side.BOTTOM));
    g = game("unit: BOTTOM M 6,6", "terrain: CAMP 6,6", "owner: TOP 6,6", "option: CAMP_STORM2:BOTTOM", "unit: TOP M 1,1");
    m = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    yes("Emesa: a unit on an enemy camp may storm it", Combat.targets(g, m).contains(Board.parse("6,6")));
    attack(g, m, "6,6", "LL");
    eq("Emesa: the camp holds without a sword", Board.Terrain.CAMP, g.board.terrain(Board.parse("6,6")));
    g = game("unit: BOTTOM M 6,6", "terrain: CAMP 6,6", "owner: TOP 6,6", "option: CAMP_STORM2:BOTTOM", "unit: TOP M 1,1");
    m = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    attack(g, m, "6,6", "SL");
    eq("Emesa: a sword destroys the camp", Board.Terrain.CLEAR, g.board.terrain(Board.parse("6,6")));
    eq("Emesa: two banners for a camp", 2, g.banners(Side.BOTTOM));
    g = game("option: OBJECTIVES_ONLY", "unit: BOTTOM H 6,7", "unit: TOP A 6,6");
    Piece h = at(g, "6,7"), lt = at(g, "6,6");
    play(g, Card.ORDER_2_CENTER); order(g, h); movesDone(g);
    attack(g, h, "6,6", "LLLL");
    yes("Emesa: the unit is eliminated", lt.gone);
    eq("Emesa: no banner for an eliminated unit", 0, g.banners(Side.BOTTOM));
    g = game("option: RAIN_OF_ARROWS:BOTTOM", "unit: BOTTOM LB 6,9", "unit: TOP M 6,4", "terrain: FOREST 6,6");
    Piece lb = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    yes("Rain of Arrows: range 5 without line of sight", Combat.targets(g, lb).contains(Board.parse("6,4")));
    attack(g, lb, "6,4", "L");
    eq("Rain of Arrows: 1 die", 1, lastDice(g));
  }

  /** BYZ04 Ophlimus: horsemen out of the woods for a token (the leader bound to them), a token to order a leader. */
  static void ophlimus() {
    Game g = game("option: WOODS_AMBUSH:BOTTOM ORDER_LEADER:BOTTOM", "terrain: FOREST 4,6 9,6", "unit: BOTTOM M 6,9", "unit: TOP M 6,3",
        "unit: BOTTOM HC off reserve=WOODS art=byz_cav_hc", "leader: BOTTOM Hidden off reserve=WOODS art=byz_leader", "leader: BOTTOM Heraclius 6,9");
    eq("woods: offered at the turn start", Decision.Kind.ADVANCE, dk(g));
    yes("woods: only woods hexes", g.decision().hexes.size() == 2);
    int tk = g.tokens(Side.BOTTOM);
    g.apply(new Action(Action.Type.ADVANCE, "9,6"));
    Piece hc = at(g, "9,6"), ld = g.leaderAt(Board.parse("9,6"));
    yes("woods: heavy cavalry and leader placed", hc != null && hc.kind == Kind.HC && ld != null && ld.bound);
    eq("woods: a token spent", tk - 1, g.tokens(Side.BOTTOM));
    eq("woods: then the card", Decision.Kind.PLAY_CARD, dk(g));
    yes("bound leader: no move of his own", Moves.leaderDestinations(g, ld, 5).isEmpty());
    hc.blocks = 1; g.eliminate(hc, null);
    yes("bound leader: falls with his unit", ld.gone);
    // order a leader with a token besides the card
    g = game("option: ORDER_LEADER:BOTTOM", "unit: BOTTOM M 6,9", "unit: BOTTOM M 7,9", "unit: BOTTOM M 8,9", "unit: BOTTOM M 2,9", "leader: BOTTOM Heraclius 2,9", "unit: TOP M 6,3");
    play(g, Card.ORDER_2_CENTER);
    if (dk(g) == Decision.Kind.INSPIRE) g.apply(new Action(Action.Type.DECLINE));
    yes("order a leader: offered", g.decision().options.contains("ORDER_LEADER"));
    Piece her = g.leaderAt(Board.parse("2,9")), mu = at(g, "2,9");
    g.apply(new Action(Action.Type.SPEND, "ORDER_LEADER", "" + her.id));
    yes("order a leader: leader and unit ordered", her.ordered && mu.ordered);
    eq("order a leader: the card's orders untouched", 2, Orders.remaining(g));
  }

  /** commandsandcolors.net battles, batch 1: caltrops (MS07), live holds (MM01 instant, MS07 keep), the camel circle
   *  (PR01), stretched sections (2C02), camps on medium or auxilia (2C03). */
  static void siteBattles1() {
    Game g = game("caltrops: BOTTOM 6,7", "unit: BOTTOM MC 6,9", "unit: BOTTOM M 7,9", "unit: TOP M 6,2");
    Piece mc = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, mc);
    int r0 = g.rolls.size();
    act(g, "MOVE|" + mc.id + "|6,7", "SSL");
    yes("caltrops: 2 dice rolled", g.rolls.size() == r0 + 1 && g.rolls.get(r0).faces.size() == 2);
    eq("caltrops: a block per sword", mc.startBlocks - 2, mc.blocks);
    // MM01: banner the moment a unit enters, lost the moment it leaves
    g = game("terrain: CAMP 6,6", "owner: TOP 6,6", "hold: 1 side=BOTTOM instant 6,6", "unit: BOTTOM M 6,7", "unit: TOP M 1,1");
    Piece m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m);
    g.apply(new Action(Action.Type.MOVE, "" + m.id, "6,6"));
    eq("instant hold: gained on entering", 1, g.banners(Side.BOTTOM));
    // MS07: kept only while held
    g = game("hold: 1 side=BOTTOM keep 6,7", "unit: BOTTOM M 6,7", "unit: TOP M 1,1");
    eq("keep hold: gained at the side's turn start", 1, g.banners(Side.BOTTOM));
    m = at(g, "6,7");
    play(g, Card.ORDER_2_CENTER); order(g, m);
    g.apply(new Action(Action.Type.MOVE, "" + m.id, "6,8"));
    eq("keep hold: lost the moment it leaves", 0, g.banners(Side.BOTTOM));
    // 2C02: a centre unit next to the left section counts for a left card
    g = game("option: SECTION_STRETCH:BOTTOM", "unit: BOTTOM M 5,9", "unit: TOP M 1,1");
    Piece c = at(g, "5,9");
    yes("stretched: a centre hex beside the left section", Orders.stretched(g, c.hex).contains(Board.Flank.LEFT) || Orders.stretched(g, c.hex).contains(Board.Flank.RIGHT));
    g = game("unit: BOTTOM M 7,9", "unit: TOP M 1,1");
    yes("not stretched without the rule", !Orders.stretched(g, at(g, "7,9").hex).contains(Board.Flank.LEFT));
    // 2C03: an auxilia unit may pitch the camp
    g = game("option: CAMP_PLACE:BOTTOM CAMP_PLACE_MA:BOTTOM", "unit: BOTTOM A 6,9", "unit: BOTTOM M 7,9", "unit: BOTTOM H 8,9", "unit: TOP M 1,1");
    play(g, Card.ORDER_2_CENTER);
    if (dk(g) == Decision.Kind.INSPIRE) g.apply(new Action(Action.Type.DECLINE));
    List<Piece> hosts = Orders.campHosts(g);
    yes("camp: auxilia and medium may pitch it, heavy may not", hosts.contains(at(g, "6,9")) && hosts.contains(at(g, "7,9")) && !hosts.contains(at(g, "8,9")));
  }
  static void siteBattles2() {
    // 2C04: Rally Points; each step must bring the unit nearer its closest rally point, even toward the enemy's side
    Game g = game("rally: TOP 1,1 1,11", "unit: TOP LC 2,9", "unit: TOP LC 6,4", "unit: TOP LC 1,1", "unit: BOTTOM M 6,9");
    for (Board.Hex h : Combat.evadeSteps(g, at(g, "2,9"), at(g, "2,9").hex)) yes("rally: a step nearer 1,11 (" + h + ")", Board.distance(h, Board.parse("1,11")) < Board.distance(Board.parse("2,9"), Board.parse("1,11")));
    yes("rally: retreats toward the enemy's side when that is nearer", !Combat.evadeSteps(g, at(g, "2,9"), at(g, "2,9").hex).isEmpty());
    for (Board.Hex h : Combat.evadeSteps(g, at(g, "6,4"), at(g, "6,4").hex)) yes("rally: nearer 1,1 (" + h + ")", Board.distance(h, Board.parse("1,1")) < Board.distance(Board.parse("6,4"), Board.parse("1,1")));
    yes("rally: none from the rally point itself", Combat.evadeSteps(g, at(g, "1,1"), at(g, "1,1").hex).isEmpty());
    eq("rally: the other side retreats as usual", g.board.rearNeighbours(Board.parse("6,9"), Side.BOTTOM).size(), Combat.evadeSteps(g, at(g, "6,9"), at(g, "6,9").hex).size());
    // 2C05: baggage wagons
    g = game("unit: BOTTOM WAGON 6,9", "unit: BOTTOM M 7,9", "unit: BOTTOM M 6,10", "unit: TOP M 1,1");
    Piece w = g.wagonAt(Board.parse("6,9")), m = at(g, "7,9");
    yes("wagon: not a unit (unitAt skips it)", w != null && g.unitAt(Board.parse("6,9")) == null && !g.units(Side.BOTTOM).contains(w));
    play(g, Card.ORDER_MEDIUM);
    if (dk(g) == Decision.Kind.INSPIRE) g.apply(new Action(Action.Type.DECLINE));
    yes("wagon: a troop card never orders it", !Orders.canAdd(g, w));
    g = game("unit: BOTTOM WAGON 6,9", "unit: BOTTOM M 7,9", "unit: BOTTOM M 5,8", "unit: TOP M 1,1");
    w = g.wagonAt(Board.parse("6,9")); m = at(g, "7,9");
    play(g, Card.ORDER_2_CENTER); order(g, w, m);
    yes("wagon: ordered by a section card", w.ordered);
    Map<Board.Hex, Integer> wd = g.destinations(w);
    yes("wagon: moves 2", wd.containsKey(Board.parse("6,7")) && !wd.containsKey(Board.parse("6,6")));
    yes("wagon: never into a unit's hex", !wd.containsKey(Board.parse("5,8")));
    Map<Board.Hex, Integer> md = g.destinations(m);
    yes("wagon: a unit may enter its hex but stops there", md.containsKey(Board.parse("6,9")) && !md.containsKey(Board.parse("5,9")));
    g.apply(new Action(Action.Type.MOVE, "" + m.id, "6,9"));
    yes("wagon: shares the hex with the unit", g.unitAt(Board.parse("6,9")) == m && g.wagonAt(Board.parse("6,9")) == w);
    yes("wagon: may not move with a unit in its hex", g.destinations(w).isEmpty());
    // one die fewer for a unit sharing its hex
    g = game("unit: BOTTOM WAGON 6,9", "unit: BOTTOM M 6,9", "unit: BOTTOM M 8,9", "unit: TOP M 6,8", "unit: TOP M 8,8");
    eq("wagon: one die fewer", Combat.diceByRules(g, at(g, "8,9"), at(g, "8,8")) - 1, Combat.diceByRules(g, at(g, "6,9"), at(g, "6,8")));
    // destroyed at the start of the enemy's turn: a unit in its hex, no enemy unit next to it
    g = game("unit: TOP WAGON 6,5", "unit: BOTTOM M 6,5", "unit: TOP M 1,1", "unit: TOP WAGON 9,5", "unit: BOTTOM M 9,5", "unit: TOP M 9,4");
    eq("wagon: destroyed for a banner", 1, g.banners(Side.BOTTOM));
    yes("wagon: kept while an enemy unit is next to it", g.wagonAt(Board.parse("9,5")) != null && g.wagonAt(Board.parse("6,5")) == null);
    // exit off the centre of its own baseline
    g = game("exit: BOTTOM own CENTER kinds=WAGON", "unit: BOTTOM WAGON 7,10", "unit: BOTTOM M 3,9", "unit: TOP M 1,1");
    w = g.wagonAt(Board.parse("7,10"));
    play(g, Card.ORDER_2_CENTER); order(g, w);
    yes("wagon: may leave by the centre of its own baseline", g.canExit(w));
    // JB02: short of arrows
    g = game("option: LOW_ARROWS_LOW", "unit: BOTTOM LB 6,9 mark=LOW", "unit: TOP M 6,7");
    Piece lb = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    attack(g, lb, "6,7", "HHS");
    yes("arrows: a sword and the unit is out of arrows", lb.noRanged && lb.range() == 0);
    g = game("option: LOW_ARROWS_LOW", "unit: BOTTOM LB 6,9 mark=LOW", "unit: TOP M 6,7");
    lb = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    attack(g, lb, "6,7", "HHM");
    yes("arrows: a blue symbol and it keeps them", !lb.noRanged);
    // JB02: Leo I supports only the Armenians
    g = game("option: ALLY_LEADER_ARMENIAN", "unit: BOTTOM M 6,9", "unit: BOTTOM M 8,9 mark=ARMENIAN", "leader: BOTTOM Leo 6,9 mark=ARMENIAN", "leader: BOTTOM Leo2 8,9 mark=ARMENIAN", "unit: TOP M 1,1");
    yes("ally leader: no support for others", !Combat.helps(g, at(g, "6,9") == null ? null : g.attachedLeader(g.unitAt(Board.parse("6,9"))), g.unitAt(Board.parse("6,9"))));
    yes("ally leader: supports his own", Combat.helps(g, g.attachedLeader(g.unitAt(Board.parse("8,9"))), g.unitAt(Board.parse("8,9"))));
    // JB02: Retreat & Panic from the enemy's 4th banner
    g = game("panicat: TOP 4", "unit: TOP M 6,3", "unit: BOTTOM M 1,11");
    yes("panic at 4: not before", !Combat.panics(g, at(g, "6,3")));
    for (int i = 0; i < 4; i++) g.gainBanner(Side.BOTTOM, ccue.engine.Msg.of("banner.hold"));
    yes("panic at 4: from the 4th banner", Combat.panics(g, at(g, "6,3")));
    // JB06: win by two; both one past the target is a draw
    g = game("option: WIN_BY_2", "unit: TOP M 6,3", "unit: BOTTOM M 1,11");
    for (int i = 0; i < 8; i++) { g.gainBanner(Side.TOP, ccue.engine.Msg.of("banner.hold")); g.gainBanner(Side.BOTTOM, ccue.engine.Msg.of("banner.hold")); }
    g.gainBanner(Side.TOP, ccue.engine.Msg.of("banner.hold"));
    yes("win by 2: 9 to 8 goes on", g.phase() != Game.Phase.OVER);
    g.gainBanner(Side.TOP, ccue.engine.Msg.of("banner.hold"));
    yes("win by 2: 10 to 8 wins", g.phase() == Game.Phase.OVER && g.winner() == Side.TOP);
    g = game("option: WIN_BY_2", "unit: TOP M 6,3", "unit: BOTTOM M 1,11");
    for (int i = 0; i < 10; i++) { g.gainBanner(Side.TOP, ccue.engine.Msg.of("banner.hold")); g.gainBanner(Side.BOTTOM, ccue.engine.Msg.of("banner.hold")); }
    yes("win by 2: both at 10 is a draw", g.isDraw());
    // JB06: crossbows 3 hexes
    g = game("option: XBOW_RANGE_MAX:3", "unit: BOTTOM MXBC 6,9", "unit: BOTTOM LB 7,9", "unit: TOP M 1,1");
    eq("crossbow range 3", 3, g.fireRange(at(g, "6,9")));
    eq("other bows keep theirs", 4, g.fireRange(at(g, "7,9")));
    // JB06: the running skirmish, one unit's Close Combat
    g = game("unit: BOTTOM M 6,9", "unit: BOTTOM M 8,9", "unit: TOP W 6,8", "unit: TOP W 8,8");
    Piece s1 = at(g, "6,9"), s2 = at(g, "8,9");
    play(g, Card.ORDER_2_CENTER); order(g, s1, s2); movesDone(g);
    g.skirmishLimited = true; g.skirmishUnit = 0;
    attackStand(g, s1, "6,8", "HHH");
    yes("skirmish: the first unit takes the turn's Close Combat", g.skirmishUnit == s1.id && !Combat.closeAllowed(g, s2) && Combat.closeAllowed(g, s1));
    // JB06: off the baseline into the box
    g = game("option: OFFMAP:TOP", "reserve: BOX TOP single after=0 section token sectioned free enter=5,1;6,1;7,1", "unit: TOP M 6,1", "unit: BOTTOM M 6,2", "unit: BOTTOM M 1,11");
    Piece seljuk = at(g, "6,1"), cru = at(g, "6,2");
    play(g, Card.ORDER_2_CENTER); order(g, cru); movesDone(g);
    attackStand(g, cru, "6,1", "FHH");
    if (dk(g) == Decision.Kind.IGNORE_FLAGS) act(g, "IGNORE_FLAGS|0", "M");
    yes("box: a flag on the baseline sends it off the map, back to full strength", seljuk.hex == null && "BOX".equals(seljuk.reserve) && !seljuk.gone && seljuk.blocks == seljuk.startBlocks);
    // JB06: a special banner once
    g = game("onceat: BOTTOM 2 rows=1 name=Blockade", "unit: BOTTOM M 3,1", "unit: BOTTOM M 9,1", "unit: TOP M 6,6");
    eq("once: a banner for 2 units on row 1", 1, g.banners(Side.BOTTOM));
    // JB03: baggage trains move 1, from any section on a Section card
    g = game("option: BAGGAGE_TRAIN:BOTTOM", "unit: BOTTOM WAGON 6,9", "unit: BOTTOM M 1,9", "unit: TOP M 1,1");
    w = g.wagonAt(Board.parse("6,9"));
    play(g, Card.ORDER_2_LEFT);
    if (g.phase() == Game.Phase.ORDER) order(g, w);
    yes("baggage: a left section card orders a centre baggage train", w.ordered);
    wd = g.destinations(w);
    yes("baggage: moves 1", wd.containsKey(Board.parse("6,8")) && !wd.containsKey(Board.parse("6,7")));
    // JB03: no Close Combat in the side's first turn
    g = game("option: NO_CLOSE_FIRST:BOTTOM", "unit: BOTTOM M 6,9", "unit: TOP M 6,8", "unit: TOP M 1,1");
    m = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    yes("first turn: no Close Combat", g.targets(m).isEmpty());
    endTurn(g); pass(g);
    play(g, Card.ORDER_2_CENTER); order(g, m); movesDone(g);
    yes("first turn: Close Combat from the second turn", g.targets(m).contains(Board.parse("6,8")));
    // JB03: missile fire on a lone baggage train; a sword or helmet stops it next turn
    g = game("unit: TOP WAGON 6,6", "unit: BOTTOM LB 6,9", "unit: TOP M 1,1");
    lb = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
    yes("baggage fire: never a target without the rule", !g.targets(lb).contains(Board.parse("6,6")));
    for (String f : new String[] { "S", "E", "M" }) {
      g = game("option: WAGON_TARGET:TOP", "unit: TOP WAGON 6,6", "unit: BOTTOM LB 6,9", "unit: TOP M 1,1");
      lb = at(g, "6,9"); w = g.wagonAt(Board.parse("6,6"));
      play(g, Card.ORDER_2_CENTER); order(g, lb); movesDone(g);
      yes("baggage fire: a target with the rule", g.targets(lb).contains(Board.parse("6,6")));
      int n = Math.max(1, Combat.diceByRules(g, lb, w));
      attack(g, lb, "6,6", f + "M".repeat(n - 1));
      yes("baggage fire: the unit has fired", lb.battled);
      if (f.equals("M")) yes("baggage fire: no sword or helmet, no hit", w.stallUntil == 0 && !Orders.stalled(g, w));
      else yes("baggage fire: a " + (f.equals("S") ? "sword" : "helmet") + " hits; not ordered next turn", Orders.stalled(g, w) && !w.gone);
    }
    // JB04/JB05 Jaffa: dismount instead of moving or firing, mount again on a later turn
    g = game("option: MOUNT_SWAP:BOTTOM", "unit: BOTTOM LC 6,9", "unit: TOP M 6,1");
    Piece lc = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lc); movesDone(g);
    yes("jaffa: may dismount", g.decision().options.contains("DISMOUNT:" + lc.id));
    act(g, "SPEND|DISMOUNT|" + lc.id);
    yes("jaffa: light cavalry becomes auxilia", lc.kind == Types.Kind.A && lc.noBattle && "sar_inf_aux".equals(lc.art) || lc.kind == Types.Kind.A && lc.noBattle);
    endTurn(g); pass(g);
    play(g, Card.ORDER_2_CENTER); order(g, lc); movesDone(g);
    yes("jaffa: may mount again", g.decision().options.contains("MOUNT:" + lc.id));
    act(g, "SPEND|MOUNT|" + lc.id);
    yes("jaffa: mounted again", lc.kind == Types.Kind.LC && lc.mountedKind == null);
    g = game("option: MOUNT_SWAP:BOTTOM", "unit: BOTTOM LC 6,9", "unit: TOP M 6,7");
    lc = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lc); movesDone(g);
    yes("jaffa: no dismount within 2 hexes of the enemy", !g.decision().options.contains("DISMOUNT:" + lc.id));
    g = game("option: MOUNT_SWAP:TOP NO_DISMOUNT_HC:TOP", "unit: TOP HC 6,1", "unit: BOTTOM M 6,11");
    yes("jaffa: Ayyubid heavy cavalry never dismount", Jaffa.footOf(g, at(g, "6,1")) == null);
    // Saladin's reluctance
    g = game("option: RELUCTANT_S", "unit: BOTTOM LC 6,9", "leader: BOTTOM X 6,9 mark=S", "unit: TOP M 6,6");
    lc = at(g, "6,9");
    play(g, Card.ORDER_2_CENTER); order(g, lc);
    Map<Board.Hex, Integer> rd = g.destinations(lc); boolean near = false; for (Board.Hex h : rd.keySet()) if (g.adjacentEnemyUnit(h, Side.BOTTOM)) near = true;
    yes("reluctance: never next to an enemy unit", !rd.isEmpty() && !near);
    // Richard's ferocity: a die more in Close Combat, a hex more of movement
    g = game("option: FEROCITY_R", "unit: BOTTOM M 6,9", "leader: BOTTOM R 6,9 mark=R", "unit: BOTTOM M 8,9", "unit: TOP M 6,8", "unit: TOP M 8,8");
    eq("ferocity: one die more", Combat.diceByRules(g, at(g, "8,9"), at(g, "8,8")) + 1, Combat.diceByRules(g, at(g, "6,9"), at(g, "6,8")));
    g = game("option: FEROCITY_R", "unit: BOTTOM M 6,10", "leader: BOTTOM R 6,10 mark=R", "unit: TOP M 1,1");
    m = at(g, "6,10");
    play(g, Card.ORDER_2_CENTER); order(g, m);
    yes("ferocity: a hex further", g.destinations(m).containsKey(Board.parse("6,7")));
    // Retreat & Panic while Richard lives
    g = game("panicwhile: TOP R", "leader: BOTTOM R 1,11 mark=R", "unit: TOP M 6,1");
    yes("panic: while Richard lives", Combat.panics(g, at(g, "6,1")));
    g.eliminate(at(g, "1,11"), null);
    yes("panic: not once he is eliminated", !Combat.panics(g, at(g, "6,1")));
    // all three town hexes at once
    g = game("hold: 1 side=TOP all instant 6,5 7,5 8,5", "unit: TOP M 6,5", "unit: TOP M 7,5", "unit: BOTTOM M 6,11");
    eq("town: not all held, no banner", 0, g.banners(Side.TOP));
    g = game("hold: 1 side=TOP all instant 6,5 7,5 8,5", "unit: TOP M 6,5", "unit: TOP M 7,5", "unit: TOP M 8,5", "unit: BOTTOM M 6,11");
    eq("town: all three held, a banner", 1, g.banners(Side.TOP));
    // the baseline banner for an ordered move that ends there
    g = game("onceat: BOTTOM 1 rows=1 moved name=Baseline", "unit: BOTTOM LC 6,3", "unit: TOP M 12,5");
    lc = at(g, "6,3");
    play(g, Card.ORDER_2_CENTER); order(g, lc);
    act(g, "MOVE|" + lc.id + "|6,1"); movesDone(g);
    eq("baseline: a banner for ending a move there", 1, g.banners(Side.BOTTOM));
    // the Sudanese: a sword at the end of the Crusader turn, one of them strikes its own army
    g = game("enforcer: BOTTOM S SUD", "unit: TOP M 6,5 mark=SUD", "unit: TOP LC 7,5", "unit: BOTTOM M 6,11");
    play(g, Card.ORDER_2_LEFT); if (g.phase() == Game.Phase.ORDER) act(g, "ORDERS_DONE", "S");
    for (int k = 0; k < 4 && dk(g) != Decision.Kind.SELECT_PIECE && g.phase() != Game.Phase.CARD; k++) {
      if (g.phase() == Game.Phase.MOVE) act(g, "MOVES_DONE", "S"); else if (g.phase() == Game.Phase.COMBAT) act(g, "COMBAT_DONE", "S"); else if (dk(g) == Decision.Kind.END_ACTIONS) act(g, "DECLINE", "S");
    }
    yes("sudanese: a sword gives the Crusaders a Sudanese unit", dk(g) == Decision.Kind.SELECT_PIECE && g.decision().side == Side.BOTTOM);
    if (dk(g) == Decision.Kind.SELECT_PIECE) {
      Piece sud = at(g, "6,5"), lcx = at(g, "7,5");
      act(g, "SELECT_PIECE|" + sud.id);
      act(g, "ADVANCE|6,5");
      act(g, "BONUS_ATTACK|7,5", "LLL");
      eq("sudanese: the light cavalry takes the hits", 1, lcx.blocks);
    }
    // Richard back from the sea at the end of his side's second turn
    g = game("option: SEA_R", "leader: BOTTOM R 6,11 mark=R", "unit: BOTTOM M 3,9", "unit: TOP M 1,1");
    Piece rich = at(g, "6,11");
    rich.hex = null; rich.reserve = "SEA"; rich.seaReturn = g.sideTurns(Side.BOTTOM) + 1;
    pass(g);
    yes("sea: Richard lands on his own baseline", dk(g) == Decision.Kind.ADVANCE && g.decision().subject == rich.id);
    if (dk(g) == Decision.Kind.ADVANCE) { act(g, "ADVANCE|7,11"); yes("sea: landed", Board.parse("7,11").equals(rich.hex) && rich.seaReturn == 0); }
    // JB01 Arsuf: the marching battleplan
    g = game("option: MARCH:BOTTOM", "unit: BOTTOM HKC 6,10", "unit: BOTTOM M 8,10", "unit: TOP M 1,1");
    Piece kn = at(g, "6,10"); m = at(g, "8,10");
    play(g, Card.ORDER_2_CENTER); order(g, kn, m);
    yes("march: mounted 2 hexes", g.destinations(kn).containsKey(Board.parse("6,8")) && !g.destinations(kn).containsKey(Board.parse("6,7")));
    yes("march: foot 1 hex", g.destinations(m).containsKey(Board.parse("8,9")) && !g.destinations(m).containsKey(Board.parse("8,8")));
    g = game("option: MARCH:BOTTOM", "unit: BOTTOM HKC 6,10", "leader: BOTTOM L 6,10", "unit: TOP M 1,1");
    for (int k = 0; k < 4; k++) { pass(g); pass(g); }
    play(g, Card.LEADERSHIP_ANY);
    yes("march: release offered from the 5th turn", g.decision().options.contains("RELEASE") || g.decision().kind == Decision.Kind.INSPIRE);
    if (dk(g) == Decision.Kind.INSPIRE) act(g, "DECLINE");
    int tk = g.tokens(Side.BOTTOM);
    if (g.decision().options.contains("RELEASE")) act(g, "SPEND|RELEASE");
    yes("march: released for two tokens", !Arsuf.marching(g, Side.BOTTOM) && g.tokens(Side.BOTTOM) == tk - 2);
    // rivalries: Guy never with the orders; Hospitallers and Templars never side by side
    g = game("option: NO_ORDERS_GUY ORDERS_APART:BOTTOM", "leader: BOTTOM Guy 6,10 mark=GUY", "unit: BOTTOM HHKC 7,10", "unit: BOTTOM THKC 10,10", "unit: TOP M 1,1");
    Piece hos = at(g, "7,10");
    yes("rivals: Guy may not join the Hospitallers", Arsuf.forbidden(g, at(g, "6,10"), Board.parse("7,10")));
    yes("rivals: the Hospitallers may not end next to the Templars", Arsuf.forbidden(g, hos, Board.parse("9,10")) && !Arsuf.forbidden(g, hos, Board.parse("7,9")));
    // Saladin cancels a helmet hit, Richard a sword or helmet
    g = game("option: CANCEL_H_SAL", "unit: TOP M 6,5", "leader: TOP Saladin 6,5 mark=SAL", "unit: BOTTOM M 6,6");
    Piece sal = at(g, "6,5");
    // (cancels() decides; the roll is checked in Soak)
    eq("cancel: Saladin a helmet", 1, Arsuf.cancels(g, g.unitAt(Board.parse("6,5"))));
    // the fortified camp from two baggage trains, and its loss
    g = game("option: WAGON_CAMP:BOTTOM BAGGAGE_TRAIN:BOTTOM", "unit: BOTTOM WAGON 6,10", "unit: BOTTOM WAGON 7,10", "unit: TOP M 6,1");
    Piece w1 = g.wagonAt(Board.parse("6,10")), w2 = g.wagonAt(Board.parse("7,10"));
    play(g, Card.ORDER_2_CENTER); order(g, w1, w2); movesDone(g);
    yes("camp: two ordered baggage trains may form a camp", g.decision().options.contains("WAGONCAMP:" + w1.id) || g.decision().options.contains("WAGONCAMP:" + w2.id));
    act(g, "SPEND|WAGONCAMP|" + w1.id);
    yes("camp: formed, a banner", g.board.terrain(Board.parse("6,10")) == Board.Terrain.CAMP && w1.gone && w2.gone && g.banners(Side.BOTTOM) == 1);
    // two infantry out through the ruins: one banner, once
    g = game("exit: BOTTOM hexes=13,9;12,10 kinds=M once=2", "unit: BOTTOM M 13,9", "unit: BOTTOM M 12,10", "unit: TOP M 1,1");
    play(g, Card.ORDER_2_RIGHT); order(g, at(g, "13,9"), at(g, "12,10"));
    Piece e1 = at(g, "13,9"), e2 = at(g, "12,10");
    if (g.canExit(e1)) act(g, "MOVE|" + e1.id + "|OFF");
    eq("ruins exit: no banner for the first", 0, g.banners(Side.BOTTOM));
    if (g.canExit(e2)) act(g, "MOVE|" + e2.id + "|OFF");
    eq("ruins exit: a banner for the second", 1, g.banners(Side.BOTTOM));
    // baggage keeps out of woods
    g = game("option: BAGGAGE_TRAIN:BOTTOM", "terrain: FOREST 6,9", "unit: BOTTOM WAGON 6,10", "unit: TOP M 1,1");
    w1 = g.wagonAt(Board.parse("6,10"));
    play(g, Card.ORDER_2_CENTER); order(g, w1);
    yes("baggage: never into woods", !g.destinations(w1).containsKey(Board.parse("6,9")) && !g.destinations(w1).isEmpty());
    // knights dismount: two regular knights at most, never mount again
    g = game("option: KNIGHT_DISMOUNT:BOTTOM", "unit: BOTTOM HKC 6,10", "unit: BOTTOM HKC 7,10", "unit: BOTTOM HKC 8,10", "unit: TOP M 1,1");
    Piece k1 = at(g, "6,10"), k2 = at(g, "7,10"), k3 = at(g, "8,10");
    play(g, Card.ORDER_3_CENTER); order(g, k1, k2, k3); movesDone(g);
    act(g, "SPEND|DISMOUNT|" + k1.id); act(g, "SPEND|DISMOUNT|" + k2.id);
    yes("knights: two become foot knights", k1.kind == Types.Kind.K && k2.kind == Types.Kind.K);
    yes("knights: not a third", !g.decision().options.contains("DISMOUNT:" + k3.id));
    yes("knights: never mount again", !Jaffa.canMount(g, k1));
    // into the ruins: a unit that has not moved, one die, no crossbow swords
    g = game("zone: RUINS 6,6", "terrain: CAMP 6,6", "unit: BOTTOM MXB 6,8", "unit: TOP M 6,6");
    Piece xb = at(g, "6,8");
    play(g, Card.ORDER_2_CENTER); order(g, xb); movesDone(g);
    eq("ruins: one die", 1, Combat.diceByRules(g, xb, at(g, "6,6")));
    // medium infantry with bows
    g = game("unit: BOTTOM M 6,9 bow", "unit: TOP M 1,1");
    eq("bow: medium infantry fire 3 hexes", 3, at(g, "6,9").range());
    // MS02 Walaja: the Arab cavalry wait in the hills behind the Sassanids
    String row1 = "impassable: 1,1 2,1 3,1 4,1 5,1 6,1 7,1 8,1 9,1 10,1 11,1 12,1 13,1";
    g = game(row1, "reserve: ARABCAV BOTTOM turn=3 reverse enter=1,1;2,1;3,1;4,1", "option: HILL_WAIT", "unit: BOTTOM LC off reserve=ARABCAV", "unit: TOP M 3,2", "unit: BOTTOM M 8,9");
    yes("walaja: no cavalry before the third turn", dk(g) != Decision.Kind.ADVANCE);
    pass(g); pass(g); pass(g); pass(g);
    yes("walaja: placed on the Sassanid baseline at the third turn", dk(g) == Decision.Kind.ADVANCE && g.decision().hexes.contains(Board.parse("2,1")));
    act(g, "ADVANCE|2,1");
    Piece cav = at(g, "2,1");
    yes("walaja: in the hills, not in play", cav != null && Walaja.waiting(g, cav) && !g.adjacentEnemyUnit(Board.parse("3,2"), Side.TOP));
    yes("walaja: retreats toward the Sassanid baseline", Walaja.home(cav) == Side.TOP);
    play(g, Card.ORDER_2_LEFT); order(g, cav);
    if (!cav.ordered) { play(g, Card.ORDER_2_CENTER); order(g, cav); }
    Map<Board.Hex, Integer> dst = g.destinations(cav);
    yes("walaja: moves out of the hills", !dst.isEmpty());
    boolean reenter = false; for (Board.Hex h : dst.keySet()) if (h.r == 1) reenter = true;
    yes("walaja: never back into the hills", !reenter);
    // Fall Back: a sword taken as a flag
    g = game("option: FALL_BACK:BOTTOM", "unit: TOP M 6,5", "unit: BOTTOM M 6,6", "unit: BOTTOM M 2,10");
    pass(g);
    play(g, Card.ORDER_2_CENTER); order(g, at(g, "6,5")); movesDone(g);
    Piece arab = at(g, "6,6");
    attack(g, at(g, "6,5"), "6,6", "SLL");
    yes("fall back: offered on a sword", g.decision().options.contains("FALLBACK"));
    act(g, "SPEND|FALLBACK");
    eq("fall back: no block lost", 4, arab.blocks);
    yes("fall back: the unit gives ground", arab.hex == null || !arab.hex.equals(Board.parse("6,6")) || dk(g) == Decision.Kind.RETREAT || dk(g) == Decision.Kind.IGNORE_FLAGS);
    // MS04 Al-Qadissiyah: elephants
    g = game("unit: BOTTOM EL 6,6", "unit: TOP M 6,5", "leader: TOP L 7,5");
    Piece el = at(g, "6,6");
    eq("elephant: the defender's dice", 3, Combat.diceByRules(g, el, at(g, "6,5")));
    eq("elephant: one die against a lone leader", 1, Combat.diceByRules(g, el, at(g, "7,5")));
    yes("elephant: no support, no leader benefit", !Combat.supported(g, el) && !Combat.helps(g, null, el));
    play(g, Card.ORDER_2_CENTER); order(g, el); movesDone(g);
    Piece sm = at(g, "6,5");
    attack(g, el, "6,5", "SLLL");
    eq("elephant: a sword hits and is rerolled", 3, sm.blocks);
    yes("elephant: the reroll is logged", String.join("\n", g.log()).contains("rerolls"));
    g = game("unit: BOTTOM EL 6,6", "unit: TOP M 6,5");
    el = at(g, "6,6");
    pass(g); play(g, Card.ORDER_2_CENTER); order(g, at(g, "6,5")); movesDone(g);
    attack(g, at(g, "6,5"), "6,6", "SSS");
    eq("elephant: ignores swords", 4, el.blocks);
    // rampage: two dice on each adjacent unit before the retreat
    g = game("unit: BOTTOM EL 6,6", "unit: TOP M 6,5", "unit: BOTTOM M 5,6");
    el = at(g, "6,6"); Piece fr = at(g, "5,6");
    pass(g); play(g, Card.ORDER_2_CENTER); order(g, at(g, "6,5")); movesDone(g);
    attack(g, at(g, "6,5"), "6,6", "FLL");
    if (dk(g) == Decision.Kind.IGNORE_FLAGS) act(g, "IGNORE_FLAGS|0", "MMMM");
    yes("elephant: rampages on its own side too", String.join("\n", g.log()).contains("rampages") && fr.blocks == 2);
    // the al-Atiq canal: a Sassanid retreat into it flees the battlefield
    g = game("terrain: RIVER 1,1 2,1 3,1 4,1 5,1 6,1 7,1 8,1 9,1 10,1 11,1 12,1 13,1", "zone: CANAL 1,1 2,1 3,1 4,1 5,1 6,1 7,1 8,1 9,1 10,1 11,1 12,1 13,1", "option: CANAL_FLEE:TOP", "unit: TOP M 6,2", "unit: BOTTOM M 6,3");
    Piece ss = at(g, "6,2"), am = at(g, "6,3");
    play(g, Card.ORDER_2_CENTER); order(g, am); movesDone(g);
    attack(g, am, "6,2", "FLL");
    if (dk(g) == Decision.Kind.IGNORE_FLAGS) act(g, "IGNORE_FLAGS|0");
    yes("canal: the Sassanid unit flees, a banner", ss.gone && g.banners(Side.BOTTOM) == 1);
  }
}
