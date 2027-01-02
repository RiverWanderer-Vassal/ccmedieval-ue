// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccue.engine.Hands;
import ccue.vassal.DiceService;
import ccue.vassal.HandService;
import java.util.*;

/**
 * The hidden-hands seat claim (HiddenPlay.claimWith, core ClaimRetry v0.247.0): a busy dice site (429, 500, 503, a
 * capacity 409, no answer) stops the claim at once, with no other identity tried and no refusal, and is asked again
 * later; only real refusals (403, 409, banned) refuse after every identity; 401 asks for a sign-in; 429 twice then 200
 * gives the hand with no refusal line.
 *   java -cp <classes> ccmue.vassal.ClaimRetryCheck
 */
public final class ClaimRetryCheck {
  static int fails;
  static void check(boolean ok, String what) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) fails++; }
  static Hands.SeatKey key(String id) { byte[] root = new byte[32]; Arrays.fill(root, (byte) id.charAt(0)); return Hands.seatKey(root, "CCMue", "g1"); }
  /** Answers each identity's claim from a script: a status (200 = yes) per call, in order. */
  static HiddenPlay.Claimed run(List<String> ids, List<Object> answers, List<String> asked) {
    Iterator<Object> it = answers.iterator();
    Map<String, String> byPub = new HashMap<>(); for (String i : ids) byPub.put(key(i).pub, i);
    return HiddenPlay.claimWith(ids, ClaimRetryCheck::key, sk -> {
      asked.add(byPub.get(sk.pub));
      Object a = it.next();
      if (a instanceof Exception) throw (Exception) a;
      int st = (Integer) a;
      if (st == 200) { HandService.Claim c = new HandService.Claim(); c.seat = "s"; c.pub = sk.pub; c.sig = "x"; return c; }
      throw new DiceService.Refused(st, st == 403 ? "seat held" : st == 409 ? "seat claimed" : "status " + st);
    }, c -> true);
  }
  public static void main(String[] a) {
    List<String> two = Arrays.asList("A", "B");
    for (Object busy : new Object[] { 429, 500, 503, new DiceService.Refused(409, "game limit reached"), new java.io.IOException("connection reset") }) {
      List<String> asked = new ArrayList<>();
      HiddenPlay.Claimed r = run(two, Arrays.asList(busy, 200), asked);
      check(r.busy && r.key == null && r.refused == null && asked.equals(Collections.singletonList("A")), "busy answer " + busy + ": asked again later, no refusal, no other identity tried (asked " + asked + ")");
    }
    { List<String> asked = new ArrayList<>(); HiddenPlay.Claimed r = run(two, Arrays.asList(403, 403), asked);
      check(!r.busy && r.key == null && "taken".equals(r.refused) && asked.equals(two), "403 from every identity: refused as taken"); }
    { List<String> asked = new ArrayList<>(); HiddenPlay.Claimed r = run(two, Arrays.asList(409, 409), asked);
      check(!r.busy && r.key == null && "taken".equals(r.refused) && asked.equals(two), "409 from every identity: refused as taken"); }
    { List<String> asked = new ArrayList<>(); HiddenPlay.Claimed r = run(two, Arrays.asList(409, 200), asked);
      check(!r.busy && r.key != null && r.key.pub.equals(key("B").pub) && r.refused == null, "409 then 200 with the other identity: that identity's hand"); }
    { List<String> asked = new ArrayList<>(); HiddenPlay.Claimed r = run(two, Arrays.asList(new DiceService.Refused(403, "Banned from the games server"), new DiceService.Refused(403, "Banned from the games server")), asked);
      check(!r.busy && "taken".equals(r.refused), "banned: refused"); }
    { List<String> asked = new ArrayList<>(); HiddenPlay.Claimed r = run(Collections.singletonList("A"), Collections.singletonList(401), asked);
      check(!r.busy && HiddenPlay.SIGN_IN.equals(r.refused), "401: sign in first"); }
    { // the rehearsal's case: 429 twice, then 200: the hand, and never a refusal on the way
      ccue.vassal.ClaimRetry rt = new ccue.vassal.ClaimRetry(); boolean refusedOnce = false; HiddenPlay.Claimed r = null; List<Long> waits = new ArrayList<>();
      List<Object> script = new ArrayList<>(Arrays.asList(429, 429, 200));
      for (int i = 0; i < 3; i++) {
        r = run(Collections.singletonList("A"), Collections.singletonList(script.get(i)), new ArrayList<>());
        if (r.refused != null) refusedOnce = true;
        if (r.busy) waits.add(rt.tryAgainLater()); else rt.answered();
      }
      check(r.key != null && !refusedOnce, "429, 429, then 200: the hand shows, no refusal line");
      check(waits.equals(Arrays.asList(3000L, 6000L)) && rt.fails() == 0 && rt.due(), "waits 3 s then 6 s, reset once answered " + waits);
    }
    System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
