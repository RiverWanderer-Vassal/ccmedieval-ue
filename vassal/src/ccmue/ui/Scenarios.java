// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.Scenario;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;

/**
 * The built-in scenarios: ccmue/scenarios/catalogue.tsv lists them; each has &lt;code&gt;.txt (the set-up) and
 * &lt;code&gt;.notes.txt (the published battle notes). Read from the class path, or from the module archive (VASSAL).
 */
public final class Scenarios {
  private Scenarios() {}
  private static Function<String, InputStream> loader = n -> Scenarios.class.getResourceAsStream("/" + n);
  private static Map<String, String> texts;
  private static final Map<String, String> notes = new HashMap<>();

  public static synchronized void setLoader(Function<String, InputStream> l) { loader = l; texts = null; notes.clear(); }

  static String read(String name) {
    try (InputStream in = loader.apply(name)) { return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    catch (Exception e) { return null; }
  }

  /** code -> scenario text, in catalogue order. */
  public static synchronized Map<String, String> all() {
    if (texts != null) return texts;
    texts = new LinkedHashMap<>();
    String cat = read("ccmue/scenarios/catalogue.tsv");
    if (cat == null) return texts;
    for (String line : cat.split("\n")) {
      String[] f = line.split("\t", -1);
      if (f.length < 2 || f[0].equals("code") || (f.length > 10 && !f[10].isEmpty())) continue;   // header, skipped set-ups
      String t = read("ccmue/scenarios/" + f[0] + ".txt");
      if (t != null) texts.put(f[0], t);
    }
    return texts;
  }
  /** The scenario's text by its code, or null. */
  public static String text(String code) { return all().get(code); }
  /** The published battle notes of a scenario ("" if none). */
  public static synchronized String notes(String code) {
    if (code == null || code.isEmpty()) return "";
    return notes.computeIfAbsent(code, c -> { String n = read("ccmue/scenarios/" + c + ".notes.txt"); return n == null ? "" : n.trim(); });
  }
  /** The battle notes a game carried (its TextCmd): the Guest Module has no scenario library to read them from. */
  public static synchronized void carryNotes(String code, String n) { if (code != null && n != null && !n.trim().isEmpty()) notes.putIfAbsent(code, n.trim()); }
  /** The year of a date such as "406 BC" or "AD 9" (BC years negative), or 0. */
  public static int year(Scenario s) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,4})").matcher(s.date);
    if (!m.find()) return 0;
    int y = Integer.parseInt(m.group(1));
    return s.date.toUpperCase(Locale.ROOT).contains("BC") ? -y : y;
  }
  /** "406 BC" / "AD 9" for a year. */
  public static String yearText(int y) { return y < 0 ? (-y) + " BC" : "AD " + y; }
}
