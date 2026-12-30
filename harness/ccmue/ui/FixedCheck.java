package ccmue.ui;

import ccmue.engine.Game;
import ccmue.engine.Scenario;
import java.util.*;

/** Steps every tour and lists any button that moved (core FixedButtons.moved; standard "Fixed buttons", Mark 30 Dec 2026:
 *  "in dialogues within the strip, a button does not alter it's position between presses ... An example is the objectives
 *  tour"). Call on the event thread. */
public final class FixedCheck {
  private FixedCheck() { }

  /** The battle's own tour (before the first card: Back, Next, Start game), every page, in the strip at its width now
   *  (else 1400 px). Restores the tour's step. */
  public static List<String> gameTour(GamePanel p) {
    Game g = p.c.game(); List<String[]> steps = p.tourSteps(g); int was = p.tourStep;
    List<Runnable> run = new ArrayList<>();
    for (int i = 0; i < steps.size(); i++) { final int k = i; run.add(() -> { p.tourStep = k; p.refreshPrompt(); }); }
    List<String> out = new ArrayList<>();
    for (int w : new int[] { Math.max(1400, p.fixed.getWidth()), 900 }) {
      for (String s : ccue.ui.FixedButtons.moved(p.fixed, w, run)) out.add("game tour (" + w + " px) " + s);
    }
    p.tourStep = was; p.refreshPrompt();
    return out;
  }

  /** Every tour of the scenario browser, for every battle in it. */
  public static List<String> browserTours(ScenarioBrowser sb, int[] count) {
    List<String> out = new ArrayList<>();
    for (Scenario s : new ArrayList<>(sb.all)) {
      sb.select(s);
      for (BrowserTours.Kind k : BrowserTours.Kind.values()) {
        sb.guide(k, 0); int n = sb.guideSteps.size();
        if (n == 0) continue;
        List<Runnable> run = new ArrayList<>();
        for (int i = 0; i < n; i++) { final int st = i; run.add(() -> sb.guide(k, st)); }
        count[0]++;
        for (String m : ccue.ui.FixedButtons.moved(sb.guideFixed, 600, run)) out.add(s.code + " " + k + " " + m);
        if (n > 1) { sb.guide(k, n - 1); if (sb.guideNext.isEnabled()) out.add(s.code + " " + k + ": Next not greyed on the last step"); }
        sb.guide(null, 0);
      }
    }
    return out;
  }
}
