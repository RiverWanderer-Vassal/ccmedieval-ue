// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.vassal;

import ccmue.legacy.ClassicLog;
import ccmue.legacy.ClassicReplay;
import ccmue.ui.I18n;
import ccmue.ui.Scenarios;
import ccue.vlog.SavedGame;
import ccue.vlog.Seq;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * A game log of the classic Commands &amp; Colors: Medieval Vassal module (1.9 to 2.2) made into a UE game (core: classic
 * logs import and film for every module; as CCA's V4Import). The log is read without that module (ClassicLog), played
 * again by the UE rules, steered by its cards, draws, dice, orders and moves, with corrections where the old game was not
 * played by the rules (ClassicReplay), and saved as a native UE .vsav beside the log, "&lt;log&gt; (UE).vsav": it opens,
 * replays and can be played on in UE, and goes to the Report and its video as any UE game does. A Report made straight
 * from a classic log imports it first (GameReport). Headless: {@code java ccmue.vassal.ClassicImport <log.vlog> [<out.vsav>]}.
 */
public final class ClassicImport {
  private ClassicImport() {}

  /** What an import made. */
  public static final class Made { public ClassicReplay.Result result; public File save; public String code; }

  /** A classic module's log (not a UE game): true when it reads as one, with pieces on its battlefield. */
  public static boolean isClassic(File f) {
    try {
      byte[] b = Files.readAllBytes(f.toPath());
      String text = SavedGame.text(b);
      if (text.contains(CCMUEModule.P_STATE)) return false;   // a UE game
      ClassicLog l = ClassicLog.read(b);
      for (ClassicLog.Piece p : l.start.values()) if (ClassicLog.MAIN.equals(p.map) && "unit".equals(p.kind())) return true;
      return false;
    } catch (Exception | Error e) { return false; }
  }

  /** Import the log into a .vsav (out; null: beside the log, "&lt;log name&gt; (UE).vsav"). moduledata: the module's own, or null. */
  public static Made convert(File log, File out, String moduledata) throws IOException {
    ClassicLog l = ClassicLog.read(Files.readAllBytes(log.toPath()));
    if (l.title.isEmpty()) l.title = log.getName().replaceAll("\\.(vlog|vsav)$", "");   // "GI05 Lactarius - RW v Rams": its code first
    Map<String, String> all = Scenarios.all();
    String code = ClassicReplay.identify(l, all);
    if (code == null) throw new IOException(I18n.t("ui.classic.unknown", log.getName()));
    ClassicReplay.Result r = ClassicReplay.run(l, code, all.get(code));
    if (out == null) out = new File(log.getAbsoluteFile().getParentFile(), log.getName().replaceAll("\\.(vlog|vsav)$", "") + " (UE).vsav");
    File tmp = new File(out.getPath() + ".new");
    try (OutputStream o = new FileOutputStream(tmp)) { write(o, code, all.get(code), Scenarios.notes(code), r.history, moduledata, savedAt(log)); }
    if (SavedGame.entries(SavedGame.text(Files.readAllBytes(tmp.toPath()))).size() < 3) { tmp.delete(); throw new IOException("the save did not read back"); }
    Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    long played = savedAt(log); if (played > 0) out.setLastModified(played);   // the film's title card: when the old game was played
    Made m = new Made(); m.result = r; m.save = out; m.code = code; return m;
  }

  /** The players by side as the Report takes them ("TOP=Mark|BOTTOM=Alex"), or null. */
  public static String players(ClassicReplay.Result r) {
    String top = r.seats.get("Top"), bottom = r.seats.get("Bottom");
    if (top == null && bottom == null) return null;
    return "TOP=" + (top == null ? "" : top.replace('|', ' ')) + "|BOTTOM=" + (bottom == null ? "" : bottom.replace('|', ' '));
  }

  /** When a saved game or log was saved (its savedata), or 0. */
  public static long savedAt(File game) {
    try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(game)) {
      java.util.zip.ZipEntry e = z.getEntry("savedata"); if (e == null) return 0;
      String d = new String(z.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8);
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("<dateSaved>(\\d+)</dateSaved>").matcher(d);
      return m.find() ? Long.parseLong(m.group(1)) : 0;
    } catch (IOException | RuntimeException e) { return 0; }
  }

  /** A native UE save: begin_save, the scenario's text and the history, end_save: what the module's own save holds
   *  (getRestoreCommand), so Vassal and UE open it as one of theirs. Dated as the old game was saved, when known. */
  static void write(OutputStream out, String code, String text, String notes, List<String> history, String moduledata, long played) throws IOException {
    Base64.Encoder b = Base64.getEncoder();
    List<String> parts = new ArrayList<>();
    parts.add(CCMUEModule.P_TEXT + code + "\t" + b.encodeToString(text.getBytes(StandardCharsets.UTF_8)) + (notes == null || notes.isEmpty() ? "" : "\t" + b.encodeToString(notes.getBytes(StandardCharsets.UTF_8))));
    parts.add(CCMUEModule.P_STATE + code + "\t" + String.join("\u0001", history));
    String state = Seq.join(SavedGame.ESC, parts.toArray(new String[0]));
    String game = Seq.join(SavedGame.ESC, "begin_save", state, "end_save");
    long when = played > 0 ? played : System.currentTimeMillis();
    if (moduledata == null) moduledata = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n<data version=\"1\">\n  <version>" + CCMUEModule.VERSION
        + "</version>\n  <extra1/>\n  <extra2/>\n  <VassalVersion>3.8.0</VassalVersion>\n  <dateSaved>" + when
        + "</dateSaved>\n  <description>Taking Medieval fun to another level!</description>\n  <name>Commands &amp; Colors: Medieval - Ultimate Edition for Vassal</name>\n</data>\n";
    else moduledata = moduledata.replaceFirst("<dateSaved>\\d+</dateSaved>", "<dateSaved>" + when + "</dateSaved>");
    SavedGame.write(out, game, moduledata, "3.8.0");
  }

  /** Headless: import a log, print what came of it. */
  public static void main(String[] a) throws Exception {
    Made m = convert(new File(a[0]), a.length > 1 ? new File(a[1]) : null, null);
    for (String n : m.result.notes) System.out.println("  " + n);
    System.out.println(m.code + ": " + m.result.summary() + "; winner " + m.result.winner + " " + m.result.topBanners + "-" + m.result.bottomBanners);
    System.out.println("SAVE " + m.save.getPath());
    System.exit(0);
  }
}
