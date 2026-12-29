// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * The battlefield tour at the start of a film, as CCN's and CCA's (Mark, 27 Nov 2026: "key features mentioned in the
 * battle notes should be highlighted just before the game starts - whilst the intro music still plays. In overview mode,
 * the tour should be succinct ... including this intro can be an option"). After the title card: one stop for each step
 * of the scenario's own tour (GamePanel.tourSteps: each army's forces, lit on the battlefield, then each special rule),
 * its heading and text rising in the bottom panel, scrolled, held to be read, then cleared for the next. An Overview
 * shows at most four stops, three seconds each at least; the longer films every stop, four seconds at least, longer for a
 * long rule. Off with -Dtour=0.
 */
final class FilmTour {
  private FilmTour() {}

  /** One stop: the tour step it shows, its heading and its text; made by {@link #prepare}: the board with the stop lit. */
  static final class Stop {
    final int step; final String name, rule; BufferedImage shot;
    /** The board with each feature the rule names lit in turn (TourBeats), in the order its words name them. */
    final List<BufferedImage> beatShots = new ArrayList<>();
    Stop(int step, String name, String rule) { this.step = step; this.name = name; this.rule = rule; }
  }
  static final int MAX_OVERVIEW = 4;
  static final double STOP_S = 4, STOP_S_OVERVIEW = 3, OUT_S = 1.0, CROSS_S = 0.4, WORDS_S = 3.5, RISE_S = 1.0, CLEAR_S = 0.5;
  static final int FPS = ccue.film.FilmRun.FPS, STEP_MS = ccue.film.FilmRun.STEP_MS;

  static boolean wanted() { return !"0".equals(System.getProperty("tour")); }
  static boolean overview() { return "overview".equals(System.getProperty("level")); }

  /** The tour's stops for this film's battle: the two armies (first the side that moves first), then each special rule. */
  static List<Stop> stops(GameFilm f) {
    Game g = f.s.game; List<Stop> out = new ArrayList<>();
    List<String[]> steps = f.p.tourSteps(g);
    for (int i = 0; i < steps.size(); i++) {
      String spec = steps.get(i)[0], text = plain(steps.get(i)[1]);
      if (text.isEmpty() || i == 0 || text.equals(plain(I18n.t("ui.tour.noRules")))) continue;   // the first step is the title card's
      String name, rule;
      if (spec.startsWith("UNITS:")) {   // "Yorkist: 14 units and 3 leaders; ..." : the army's name as the heading
        int c = text.indexOf(':'); name = c > 0 ? text.substring(0, c).trim() : text; rule = c > 0 ? text.substring(c + 1).trim() : "";
      } else {
        rule = text.replaceFirst("^[^:：\\d]{0,24}\\d+[^:：\\d]{0,8}[:：]\\s*", "");   // without its number ("Special rule 2: ...")
        String lead = text.length() > rule.length() ? text.substring(0, text.length() - rule.length()).replaceFirst("[:：]\\s*$", "").trim() : "";
        name = firstWords(rule);
        if (name == null) name = lead.isEmpty() ? I18n.t("ui.film.rulesHead") : lead;   // no short name of its own: "Special rule 2"
        if (rule.startsWith(name) && rule.substring(name.length()).matches("(?s)^\\s*[:：].*")) rule = rule.substring(name.length()).replaceFirst("^\\s*[:：]\\s*", "");
      }
      out.add(new Stop(i, name, rule.trim()));
    }
    if (overview() && out.size() > MAX_OVERVIEW) out = new ArrayList<>(out.subList(0, MAX_OVERVIEW));
    return out;
  }
  /** A tour step's text as the film writes it: no tags, entities written out. */
  static String plain(String html) {
    if (html == null) return "";
    String s = html.replaceAll("(?i)<br\\s*/?>", " ").replaceAll("<[^>]+>", "").replaceAll("&nbsp;", " ");
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("&#(\\d+);").matcher(s); StringBuffer b = new StringBuffer();
    while (m.find()) m.appendReplacement(b, java.util.regex.Matcher.quoteReplacement(new String(Character.toChars(Integer.parseInt(m.group(1))))));
    m.appendTail(b);
    return b.toString().replaceAll("&lt;", "<").replaceAll("&gt;", ">").replaceAll("&quot;", "\"").replaceAll("&amp;", "&").replaceAll("\\s+", " ").trim();
  }
  /** A stop's short name: the rule's words before its first colon or bracket when they are short and not the whole
   *  rule ("King Henry VI (Royalty Marker) ..." gives "King Henry VI"); else null, and the stop is headed as the tour
   *  heads it ("Special rule 2"), never with the first words of a sentence cut short. */
  static String firstWords(String r) {
    String s = r.trim(); int d = -1;
    for (char c : new char[] { ':', '(' }) { int i = s.indexOf(c); if (i > 0 && (d < 0 || i < d)) d = i; }
    return d > 0 && d < 48 ? s.substring(0, d).trim() : null;
  }

  /** How long a stop stays up: in proportion to its text's length, never under the least. */
  static double stopSeconds(Stop s) {
    int words = s.rule.isEmpty() ? 0 : s.rule.split("\\s+").length;
    return Math.max(overview() ? STOP_S_OVERVIEW : STOP_S, 0.5 + words / WORDS_S);
  }
  static double seconds(List<Stop> stops) {
    if (stops.isEmpty()) return 0;
    double t = OUT_S; for (Stop s : stops) t += Math.round(stopSeconds(s) * FPS) / (double) FPS;
    return t;
  }

  /** The tour's pictures: {{the opening position}, each stop's card with its panel still empty}, made before the titles
   *  so the title can go straight into the first stop. */
  static BufferedImage[][] prepare(GameFilm f, List<Stop> stops) throws Exception {
    final BufferedImage[] back = new BufferedImage[1], cards = new BufferedImage[stops.size()];
    SwingUtilities.invokeAndWait(() -> {
      back[0] = f.frame(Collections.emptyList(), false);
      for (int k = 0; k < stops.size(); k++) {
        f.p.tourStep = stops.get(k).step;
        Stop s = stops.get(k);
        String spec = f.p.tourSteps(f.s.game).get(s.step)[0];
        List<TourBeats.Beat> bs = spec.startsWith("RULE:") ? TourBeats.beats(f.s.game, f.s.game.scenario.specialRules.get(Integer.parseInt(spec.substring(5)))) : Collections.emptyList();
        for (int b = 0; b < bs.size(); b++) { f.p.tourBeats.force("film" + k, bs, b); s.beatShots.add(f.frame(Collections.emptyList(), false)); }
        f.p.tourBeats.stop();
        s.shot = s.beatShots.isEmpty() ? f.frame(Collections.emptyList(), false) : s.beatShots.get(0);
        cards[k] = card(f, s, 0);
      }
      f.p.tourStep = -1; f.frame(Collections.emptyList(), false);
    });
    return new BufferedImage[][] { back, cards };
  }
  /** The tour's frames after the titles (which end on its first stop): each stop, and back to the opening position. */
  static void play(GameFilm f, List<Stop> stops, BufferedImage[][] pics, ccue.film.Frames out) throws Exception {
    BufferedImage[] back = pics[0], cards = pics[1];
    int outF = (int) Math.round(OUT_S * FPS), cross = (int) Math.round(CROSS_S * FPS), clear = (int) Math.round(CLEAR_S * FPS), n = 0;
    BufferedImage last = cards[0];
    for (int k = 0; k < cards.length; k++) {
      Stop s = stops.get(k); int[] d = rise(f, s);
      int up = Math.max(1, (int) Math.round(RISE_S * FPS)), read = (int) Math.round(stopSeconds(s) * FPS);
      int on = d[1] > 0 ? (int) Math.round(read * 0.65) : 0, hold = Math.max((int) Math.round(1.2 * FPS), read - on);
      final BufferedImage[] one = new BufferedImage[1];
      BufferedImage start = cards[k];
      for (int i = 0; i < cross && k > 0; i++, n++) out.put(ccue.film.FilmText.blend(last, start, (i + 1) / (double) cross), 1);
      int total = up + on + hold, nb = Math.max(1, s.beatShots.size());
      for (int i = 1; i <= up + on; i++, n++) {
        double px = i <= up ? d[0] * ease(i / (double) up) : d[0] + d[1] * ((i - up) / (double) on);
        final int r = (int) Math.round(px), beat = Math.min(nb - 1, (i - 1) * nb / total);
        SwingUtilities.invokeAndWait(() -> one[0] = card(f, s, r, beat)); out.put(one[0], 1);
      }
      BufferedImage full = one[0];
      if (nb > 1) {   // the rest of the features, each in its turn, the text held
        final int r = up + on > 0 ? (int) Math.round(d[0] + d[1]) : 0;
        for (int b = Math.min(nb - 1, (up + on) * nb / total); b < nb; b++) {
          int from = Math.max(up + on, b * total / nb), to = (b + 1) * total / nb, len = Math.max(1, to - from);
          final int bb = b; SwingUtilities.invokeAndWait(() -> one[0] = card(f, s, r, bb)); out.put(one[0], len); n += len; full = one[0];
        }
      } else { out.put(full, hold); n += hold; }
      if (k < cards.length - 1) { for (int i = 0; i < clear; i++, n++) out.put(ccue.film.FilmText.blend(full, start, (i + 1) / (double) clear), 1); last = start; }
      else last = full;
    }
    for (int i = 0; i < outF; i++, n++) out.put(ccue.film.FilmText.blend(last, back[0], (i + 1) / (double) outF), 1);
    final int frames = n;
    SwingUtilities.invokeAndWait(() -> ccue.show.Clock.advance((long) frames * STEP_MS));
  }
  static double ease(double t) { return 1 - Math.pow(1 - t, 3); }

  /** The bottom panel (core ccue.film.RisingPanel), as CCN's: the stop's heading and text rising from its foot. */
  static ccue.film.RisingPanel panel(GameFilm f) {
    return new ccue.film.RisingPanel(new Font(Font.SERIF, Font.BOLD, (int) (32 * f.u)), new Font(Font.SERIF, Font.PLAIN, (int) (30 * f.u)),
        new Color(0x8a6410), new Color(0x2b2a33), GamePanel.PARCH, (int) (60 * f.u), (int) (16 * f.u));
  }
  static int stripY(GameFilm f) { return f.h - f.caption; }
  static List<String[]> panelLines(GameFilm f, Stop s, Graphics2D g) { return panel(f).lines(g, s.name, s.rule, f.w); }
  /** How far a stop's text rises: {to its whole showing (or the panel full), then on up to its end}. */
  static int[] rise(GameFilm f, Stop s) {
    BufferedImage b = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB); Graphics2D g = b.createGraphics();
    int[] r = panel(f).rise(g, panelLines(f, s, g), f.h - stripY(f)); g.dispose(); return r;
  }
  /** One stop's picture: the board with its step lit, its heading and text in the bottom panel risen {@code rise} pixels. */
  static BufferedImage card(GameFilm f, Stop s, int rise) { return card(f, s, rise, 0); }
  static BufferedImage card(GameFilm f, Stop s, int rise, int beat) {
    BufferedImage im = ccue.film.FilmText.copy(s.beatShots.isEmpty() ? s.shot : s.beatShots.get(Math.min(beat, s.beatShots.size() - 1)));
    Graphics2D g = im.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    panel(f).paint(g, panelLines(f, s, g), 0, stripY(f), f.w, f.h - stripY(f), rise);
    g.dispose();
    return im;
  }
}
