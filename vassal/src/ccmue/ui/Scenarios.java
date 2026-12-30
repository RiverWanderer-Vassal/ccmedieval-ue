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

  public static synchronized void setLoader(Function<String, InputStream> l) { loader = l; texts = null; cnet = null; notes.clear(); }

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
    for (String t : userTexts.get()) {   // the player's own (Save scenario; Full module only), after the module's
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^\\s*code:\\s*(\\S+)").matcher(t);
      if (m.find() && !texts.containsKey(m.group(1))) texts.put(m.group(1), t);
    }
    return texts;
  }
  /** The player's own scenario texts (the module sets it: none in the Guest Module). */
  private static java.util.function.Supplier<List<String>> userTexts = Collections::emptyList;
  public static synchronized void setUserTexts(java.util.function.Supplier<List<String>> s) { userTexts = s; texts = null; }
  /** Read the scenarios again (after Save scenario). */
  public static synchronized void reload() { texts = null; }
  /** The scenario's text by its code, or null. */
  public static String text(String code) { return all().get(code); }
  /** The published battle notes of a scenario ("" if none). */
  public static synchronized String notes(String code) {
    if (code == null || code.isEmpty()) return "";
    return notes.computeIfAbsent(code, c -> { String n = read("ccmue/scenarios/" + c + ".notes.txt"); return n == null ? "" : n.trim(); });
  }
  /** The battle notes a game carried (its TextCmd): the Guest Module has no scenario library to read them from. */
  public static synchronized void carryNotes(String code, String n) { if (code != null && n != null && !n.trim().isEmpty()) notes.putIfAbsent(code, n.trim()); }
  /** commandsandcolors.net's record of a scenario (scenarios/cnet.tsv, read 29 Dec 2026), or null. Fields: code, title,
   *  url, games, top army, top win %, bottom army, bottom win %, avg banners top, avg banners bottom, author, category,
   *  site tags, historical winner, FAQ ("author | date | text", " || " between). */
  public static synchronized String[] cnet(String code) {
    if (cnet == null) {
      cnet = new HashMap<>();
      String t = read("ccmue/scenarios/cnet.tsv");
      if (t != null) for (String l : t.split("\n")) { if (l.startsWith("#") || l.isEmpty()) continue; String[] f = l.split("\t", -1); if (f.length >= 15) cnet.put(f[0], f); }
    }
    return code == null ? null : cnet.get(code);
  }
  private static Map<String, String[]> cnet;
  /** The scenario's FAQ: its own, or else commandsandcolors.net's (author, date, text). */
  public static List<String[]> faqs(Scenario s) {
    if (!s.faqs.isEmpty()) return s.faqs;
    String[] c = cnet(s.code); List<String[]> l = new ArrayList<>();
    if (c == null || c[14].trim().isEmpty()) return l;
    for (String e : c[14].split(" \\|\\| ")) { String[] p = e.split(" \\| ", 3); l.add(p.length == 3 ? new String[] { p[0].trim(), p[1].trim(), p[2].trim() } : new String[] { "", "", e.trim() }); }
    return l;
  }
  /** The scenario's balance band from commandsandcolors.net's games. */
  public static ccmue.engine.Balance.Band balance(Scenario s) {
    String[] c = cnet(s.code);
    if (c == null) return ccmue.engine.Balance.Band.INDETERMINATE;
    return ccmue.engine.Balance.band(ccmue.engine.Balance.num(c[3]), ccmue.engine.Balance.num(c[5]));
  }
  /** The year of a date such as "406 BC" or "AD 9" (BC years negative), or 0. */
  public static int year(Scenario s) {
    int y = year(s.date);
    if (y != 0 || s.name == null) return y;
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!\\d)(\\d{3,4})(?!\\d)\\s*(AD|BC)?").matcher(s.name);   // undated: "Badon Hill (c500AD)"
    return m.find() ? year(m.group(0)) : 0;
  }
  /** The battle's year from its date as written: "22 May 1455" 1455 (not the day), "12-15 May 1471" 1471, "1 March 625 AD"
   *  625, "AD 9" 9, "c. 500" 500, "1097-1098" 1097 (a range of years: its first), "216 BC" -216; 0 with none. */
  public static int year(String date) {
    if (date == null) return 0;
    String d = date.trim();
    java.util.regex.Matcher r = java.util.regex.Pattern.compile("(\\d{3,4})\\s*[-\u2013/]\\s*\\d{1,4}(?!\\s*[A-Za-z]{3,}\\s*\\d)").matcher(d);
    int y = -1;
    if (r.find() && !d.substring(r.end()).trim().matches("(?i)[a-z]{3,}.*\\d.*")) y = Integer.parseInt(r.group(1));   // years "1097-1098", not days "12-15 May"
    if (y < 0) {   // else the last number: a day comes before its month and year
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,4})").matcher(d);
      while (m.find()) y = Integer.parseInt(m.group(1));
    }
    if (y < 0) return 0;
    return d.toUpperCase(Locale.ROOT).matches(".*\\bB\\.?C\\.?(E\\.?)?\\b.*") ? -y : y;
  }
  /** "406 BC" / "AD 9" for a year. */
  public static String yearText(int y) { return y < 0 ? (-y) + " BC" : "AD " + y; }
}
