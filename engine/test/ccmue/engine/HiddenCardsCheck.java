// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import ccue.engine.Fair;
import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/**
 * Hidden hands protect every card (cc-ue-core standards, register hands.allCards; Mark, 31 Dec 2026: "Core standard
 * should be to protect all cards"). Medieval has one deck with hidden cards, the Command deck, and hidden hands deal all
 * of it locked; no other deck (Wars of the Roses treachery markers and Towton's ambush are public on the board; the CDG
 * solo display is a solo system with no hidden hands). This check plays games between two simulated computers and the
 * stand-in dealer of {@link HiddenHandsTest}, with a third computer watching, and after every action, for each of them:
 * <ul>
 * <li><b>save and log file</b>: the game's history (what a .vsav and a .vlog hold, by email the file the other player
 *     gets) never holds the salt of a card still held at the dealer, on the computer that holds the card or any other;</li>
 * <li><b>commands sent</b>: the action sent to the other computers holds no such salt, and names no card that the
 *     receiving computer cannot see after it (on its own hand, the discards, the card in play, a card shown);</li>
 * <li><b>screen and log texts</b>: the other computer's and the watcher's view of a hand are stand-ins only, their
 *     battle log and prompt name no card they cannot see, and the watcher sees no hand at all until the game ends;</li>
 * <li>a game begun without hidden hands plays on as it was (no stand-in, every hand open).</li>
 * </ul>
 * Run: java ... ccmue.engine.HiddenCardsCheck games steps scenario files...
 */
public final class HiddenCardsCheck {
  static int pass, fail;
  static void check(boolean ok, String what) { if (ok) pass++; else { fail++; if (fail < 40) System.out.println("FAIL: " + what); } }

  /** The cards a computer can see in its game: its own hand, the discards, the card in play, and the cards of the decision. */
  static Set<Card> visible(Game g, Side mine) {
    Set<Card> v = EnumSet.noneOf(Card.class);
    for (Side s : Side.values()) for (Card c : g.hand(s)) if (!c.isHidden()) v.add(c);   // its own hand, and a card shown from the other hand
    v.addAll(g.discardPile());
    if (g.played() != null) v.add(g.played());
    if (g.effectiveCard() != null) v.add(g.effectiveCard());
    if (g.decision() != null) for (Card c : g.decision().cards) if (!c.isHidden()) v.add(c);
    v.addAll(g.scenario.noCards);
    return v;
  }
  /** The cards named in a text (whole words of a card's own name). */
  static Set<Card> named(String text) {
    Set<Card> out = EnumSet.noneOf(Card.class);
    for (String w : text.split("[^A-Z0-9_]+")) { if (w.isEmpty()) continue; try { Card c = Card.valueOf(w); if (!c.isHidden()) out.add(c); } catch (IllegalArgumentException e) { } }
    return out;
  }
  /** Every card ever seen by this computer so far (a card played and reshuffled stays known to have existed). */
  static final Map<Game, Set<Card>> everSeen = new IdentityHashMap<>();
  static Set<Card> seenSoFar(Game g, Side mine) { Set<Card> s = everSeen.computeIfAbsent(g, k -> EnumSet.noneOf(Card.class)); s.addAll(visible(g, mine)); return s; }

  public static void main(String[] args) throws Exception {
    Fair.SERVICE_MODULE = "CCMue";
    int games = Integer.parseInt(args[0]), steps = Integer.parseInt(args[1]);
    int played = 0, actions = 0, looks = 0, mailVisits = 0;
    String first = null;
    for (int ai = 2; ai < args.length; ai++) {
      if (args[ai].endsWith(".notes.txt") || args[ai].contains("tournaments")) continue;   // scenario notes, not scenarios (tools/tests.txt passes *.txt)
      String t = new String(Files.readAllBytes(Paths.get(args[ai])), "UTF-8");
      Scenario sc0 = Scenario.parse(t);
      { Game probe = new Game(Scenario.parse(t)); probe.start(); if (!HiddenHands.supported(probe)) continue; }
      if (first == null) first = t;
      for (int gi = 0; gi < games; gi++) {
        long seed = 7000L * gi + sc0.code.hashCode();
        String gid = String.format("%016x", seed & 0xffffffffffffL);
        Set<String> opts = new TreeSet<>(Arrays.asList("DICE:" + gid, HiddenHands.OPTION));
        HiddenHandsTest.Dealer dl = new HiddenHandsTest.Dealer(gid, HiddenHands.deckOf(Scenario.parse(t), opts), seed);
        opts.add(HiddenHands.PROOF);
        Game A = new Game(Scenario.parse(t), new Random(seed)), B = new Game(Scenario.parse(t), new Random(seed + 1)), O = new Game(Scenario.parse(t), new Random(seed + 2));
        A.hiddenView(k -> dl.open(k, Side.TOP), Side.TOP, false); B.hiddenView(k -> dl.open(k, Side.BOTTOM), Side.BOTTOM, false); O.hiddenView(k -> null, null, false);
        String w = sc0.code + " game " + gi;
        Random r = new Random(seed); int refused = 0;
        try {
          Action st = HiddenHandsTest.play(A, B, dl, Game.startAction(opts)); O.applyRecorded(Action.decode(st.encode()));
          int n = 0;
          for (; n < steps && A.phase() != Game.Phase.OVER; n++) {
            Decision d = A.decision();
            if (d == null || d.side == null) break;
            Game me = d.side == Side.TOP ? A : B, them = me == A ? B : A;
            Side mine = d.side;
            Action a = HiddenHandsTest.choose(me, d, r);
            if (a == null) break;
            Action sent;
            try { sent = HiddenHandsTest.play(me, them, dl, a); }
            catch (IllegalArgumentException e) { if (e instanceof HiddenHands.Need) throw e; n--; if (++refused > 3000) throw new IllegalStateException("stuck at " + d + ": " + e.getMessage()); continue; }
            String wire = sent.encode();
            O.applyRecorded(Action.decode(wire));
            actions++;
            // the salts of every card still held at the dealer: in no command, save or log file
            List<String> heldSalts = new ArrayList<>(); for (int k : dl.held) heldSalts.add(dl.dealt.get(k)[1]);
            for (String salt : heldSalts) check(!wire.contains(salt), w + " step " + n + ": a held card's salt in the command sent");
            if (n % 5 == 0 || A.phase() == Game.Phase.OVER) {
              looks++;
              for (Game g : new Game[] { A, B, O }) {
                String file = String.join("\n", g.encodedHistory());
                for (String salt : heldSalts) check(!file.contains(salt), w + " step " + n + ": a held card's salt in the save of " + (g == A ? "TOP" : g == B ? "BOTTOM" : "the watcher"));
              }
              // by email: the file the other player opens replays to their view, never to the sender's cards
              Game mail = Game.replayHidden(Scenario.parse(t), me.encodedHistory(), k -> dl.open(k, mine.other()), mine.other(), false);
              for (Card c : mail.hand(mine)) check(c.isHidden() || visible(them, mine.other()).contains(c), w + " step " + n + ": by email the other player's copy shows only stand-ins of the sender's hand");
              mailVisits++;
            }
            // the receiving computers name no card they cannot see, in the command, the log or the prompt
            for (Game g : new Game[] { them, O }) {
              Side gs = g == O ? null : mine.other();
              Set<Card> seen = seenSoFar(g, gs);
              if (sent.type == Action.Type.PLAY_CARD || sent.type == Action.Type.CHOOSE_CARD || sent.type == Action.Type.RESPOND) for (Card c : named(wire)) check(seen.contains(c), w + " step " + n + ": the command names " + c + ", unseen by " + (g == O ? "the watcher" : gs));
              List<String> lg = g.log(); String last = lg.isEmpty() ? "" : lg.get(lg.size() - 1);
              for (Card c : Card.values()) if (!c.isHidden() && names(last, c) && !seen.contains(c)) check(false, w + " step " + n + ": the log names " + c + ", unseen by " + (g == O ? "the watcher" : gs) + ": " + last);
              if (g == O) for (Side s : Side.values()) for (Card c : g.hand(s)) check(c.isHidden() || seen.contains(c), w + " step " + n + ": the watcher sees a card in " + s + "'s hand");
              else for (Card c : g.hand(mine)) check(c.isHidden() || seen.contains(c), w + " step " + n + ": the other computer sees " + c + " in the sender's hand");
            }
            seenSoFar(me, mine);
          }
          played++;
          System.out.println(w + ": " + n + " steps" + (A.phase() == Game.Phase.OVER ? ", game over" : ""));
        } catch (RuntimeException e) { check(false, w + ": " + e); e.printStackTrace(System.out); }
      }
    }
    // a game begun without hidden hands plays on as it was
    if (first != null) {
      Game g = new Game(Scenario.parse(first), new Random(3)); g.start(new TreeSet<>());
      check(!g.hiddenHands(), "a game without the option has no hidden hands");
      for (Side s : Side.values()) for (Card c : g.hand(s)) check(!c.isHidden(), "a game without the option shows every hand as it is");
      Game re = Game.replay(Scenario.parse(first), g.encodedHistory());
      check(re.hand(Side.TOP).equals(g.hand(Side.TOP)), "a game without the option replays as it was");
    }
    System.out.println(played + " games, " + actions + " actions, " + looks + " saves looked at on three computers, " + mailVisits + " by-email copies opened");
    System.out.println(fail == 0 ? "HiddenCardsCheck ALL OK (" + pass + ")" : "HiddenCardsCheck FAILURES: " + fail);
    if (fail > 0) System.exit(1);
  }
  /** Whether a log line names the card (its whole title; not an Inspired Action of the same name, such as Rally, nor a
   *  place named after it, such as a Rally Point hex). */
  static boolean names(String line, Card c) {
    String t = java.util.regex.Pattern.quote(cardWords(c));
    if (!java.util.regex.Pattern.compile("(?<![A-Za-z])" + t + "(?![A-Za-z])(?! Point)").matcher(line).find()) return false;
    return !line.matches(".*Inspired Action token: " + t + ".*");
  }
  /** A card's English name as the log writes it. */
  static final Map<Card, String> WORDS = new EnumMap<>(Card.class);
  static String cardWords(Card c) { return WORDS.computeIfAbsent(c, k -> k.title); }
}
