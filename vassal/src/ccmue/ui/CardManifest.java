package ccmue.ui;

import ccmue.engine.Card;
import ccmue.engine.Game;
import ccmue.engine.Solo;
import ccue.engine.Side;
import java.awt.Component;
import java.awt.Window;
import javax.swing.JButton;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The card manifest (core CardManifest, Host.decks; Mark 31 Dec 2026): the Command deck as this player may see it.
 * Mark (31 Dec, 18:40): it must not reveal anything the viewer does not already know, counts and totals included. So it
 * reports only the places the viewer can see: the hands the board shows this player face up ({@code seen}: their own,
 * the side whose turn it is in pass and play, none for an observer), the card in play, the discard pile (emptied by a
 * reshuffle) and, in the solo display, the face-up cards of a hand this player sees. Never another hand, the draw
 * deck or a face-down card; core counts Hidden as the deck's known makeup less what is seen.
 * Checked by core's privacy test {@link ccue.ui.ManifestPrivacy} for every viewer in engine/test ManifestLeakTest (each
 * player, an observer, one person with both hands hidden or shown, pass and play, solo displays, after reshuffles).
 */
public final class CardManifest {
  private CardManifest() {}

  /** The manifest's host: the deck as this viewer may see it; {@code viewer} changes with seat, side, observer, the
   *  pass-and-play side and which hands show face up, so a change rebuilds the list at once (core v0.214.0). */
  public static ccue.ui.CardManifest.Host host(Supplier<Game> game, Predicate<Side> seen, Supplier<String> viewer) {
    return new ccue.ui.CardManifest.Host() {
      @Override public List<ccue.ui.CardManifest.Deck> decks() { Game g = game.get(); return g == null ? Collections.emptyList() : Collections.singletonList(deck(g, seen)); }
      @Override public String text(String key, Object... args) { String t = I18n.t(key, args); return t == null || t.equals(key) ? null : t; }
      @Override public String viewer() { String v = viewer.get(); return v == null ? "" : v; }
    };
  }
  /** Opens the manifest (core OwnWindow: minimises like the chat, keeps its size and place), or brings it back. */
  public static Window toggle(Component near, Supplier<Game> game, Predicate<Side> seen, Supplier<String> viewer) {
    return ccue.ui.CardManifest.toggle(near, I18n.t("ui.manifest.title"), host(game, seen, viewer), PREFS);
  }
  /** One prefs node for the button and the Classic toolbar's button: the same window. */
  public static final String PREFS = "ccmue/manifest";
  /** The small list button over the card table (core CardManifest.button). */
  public static JButton button(Supplier<Game> game, Predicate<Side> seen, Supplier<String> viewer, Runnable open) {
    return ccue.ui.CardManifest.button(host(game, seen, viewer), 22, open);
  }

  /** The deck as this player may see it. */
  public static ccue.ui.CardManifest.Deck deck(Game g, Predicate<Side> seen) {
    List<ccue.ui.CardManifest.Row> rows = new ArrayList<>();
    List<Card> disc = g.discardPile();
    for (Card c : Card.values()) {
      if (c.isHidden() || c.count <= 0 || g.scenario.noCards.contains(c)) continue;   // a card the scenario takes out is known gone
      int d = Collections.frequency(disc, c);
      int play = g.played() == c && !(g.playedOut() && d > 0) ? 1 : 0;   // the card in play, once it is on the discard pile counted there
      int mine = 0;
      for (Side s : Side.values()) {
        if (!seen.test(s)) continue;
        if (g.solo != null && g.solo.mode == Solo.Mode.CDG && g.solo.display.get(s) != null) {
          for (List<Solo.Slotted> sl : g.solo.display.get(s)) for (Solo.Slotted x : sl) if (x.up && x.card == c) mine++;
        } else for (Card x : g.hand(s)) if (x == c) mine++;
      }
      List<ccue.ui.CardManifest.Place> places = new ArrayList<>();
      if (mine > 0) places.add(new ccue.ui.CardManifest.Place(ccue.ui.CardManifest.Role.IN_HAND, null, mine));
      if (play > 0) places.add(new ccue.ui.CardManifest.Place(ccue.ui.CardManifest.Role.IN_PLAY, null, play));
      if (d > 0) places.add(new ccue.ui.CardManifest.Place(ccue.ui.CardManifest.Role.DISCARDED, null, d));
      rows.add(new ccue.ui.CardManifest.Row(I18n.card(c), c.count, places));
    }
    return new ccue.ui.CardManifest.Deck(I18n.t("ui.panel.commandCards"), rows);
  }
}
