// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.engine;

import java.nio.file.*;
import java.util.*;

/** GMT's boxes per battle (Scenario.boxesNeeded): every Core Game battle needs the Base Game only, every Crusades battle
 *  both boxes; prints the list for the rest. Args: scenario files. Prints ALL OK. */
public final class BoxesTest {
  public static void main(String[] a) throws Exception {
    int bad = 0; Map<String, Integer> tally = new TreeMap<>();
    for (String f : a) {
      Scenario s = Scenario.parse(new String(Files.readAllBytes(Paths.get(f)), "UTF-8"));
      SortedSet<Integer> n = s.boxesNeeded();
      if (s.collection.equals("Core Game") && !n.equals(new TreeSet<>(List.of(0)))) { bad++; System.out.println("FAIL core " + s.code + " " + n); }
      if (s.collection.startsWith("Expansion #1") && !n.equals(new TreeSet<>(List.of(0, 1)))) { bad++; System.out.println("FAIL crusades " + s.code + " " + n); }
      if (!n.contains(0)) { bad++; System.out.println("FAIL no base " + s.code); }
      if (!s.boxesMissing(Set.of(0, 1)).isEmpty() || s.boxesMissing(Set.of(0)).contains(0)) { bad++; System.out.println("FAIL missing " + s.code); }
      tally.merge(s.collection + " " + n, 1, Integer::sum);
    }
    tally.forEach((k, v) -> System.out.println(v + "  " + k));
    System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED");
    if (bad > 0) System.exit(1);
  }
}
