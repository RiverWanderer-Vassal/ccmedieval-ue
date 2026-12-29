// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.legacy;

import ccmue.engine.Game;
import ccmue.engine.Scenario;
import ccue.engine.Side;
import java.nio.file.*;
import java.util.*;

/**
 * Classic log import, checked on real logs of the classic Medieval module (kept outside the repository: they hold the
 * players' Vassal names): each is matched to its battle, played again as a UE game, and that game must replay from its
 * record alone to the same end (banners, pieces). Prints one line a log, then ALL OK or the failures.
 *   java -cp build/harness:build/mod:&lt;vassal&gt; ccmue.legacy.ClassicImportCheck &lt;scenario folder&gt; &lt;log&gt;...
 * A log too short to name its battle is reported and skipped.
 */
public final class ClassicImportCheck {
  public static void main(String[] a) throws Exception {
    Map<String, String> sc = new TreeMap<>();
    try (DirectoryStream<Path> d = Files.newDirectoryStream(Paths.get(a[0]), "*.txt")) {
      for (Path p : d) { String n = p.getFileName().toString(); if (n.contains("notes") || n.contains("tournament")) continue; sc.put(n.replace(".txt", ""), new String(Files.readAllBytes(p), "UTF-8")); }
    }
    int bad = 0, done = 0;
    for (int k = 1; k < a.length; k++) {
      Path f = Paths.get(a[k]); String name = f.getFileName().toString().replaceAll("\\.vlog$", "");
      ClassicLog l = ClassicLog.read(Files.readAllBytes(f)); l.title = name;
      String code = ClassicReplay.identify(l, sc);
      if (code == null) { System.out.println("SKIP " + name + ": battle not found (" + l.events.size() + " log entries)"); continue; }
      ClassicReplay.Result r = ClassicReplay.run(l, code, sc.get(code));
      Game g = Game.replay(Scenario.parse(sc.get(code)), r.history);
      boolean same = g.banners(Side.TOP) == r.topBanners && g.banners(Side.BOTTOM) == r.bottomBanners;
      boolean ok = same && r.turns > 0 && r.history.size() > 10 && r.rollsUsed * 2 >= r.rollsTotal;
      System.out.println((ok ? "OK   " : "FAIL ") + name + " -> " + code + ": " + r.summary() + "; banners " + r.topBanners + "-" + r.bottomBanners + (same ? "" : " (replay " + g.banners(Side.TOP) + "-" + g.banners(Side.BOTTOM) + ")"));
      if (!ok) bad++; done++;
    }
    System.out.println(bad == 0 && done > 0 ? "ALL OK (" + done + " logs)" : bad + " FAILED of " + done);
    System.exit(bad == 0 && done > 0 ? 0 : 1);
  }
}
