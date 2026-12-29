// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.Card;
import java.awt.image.BufferedImage;

/** Command card faces: the GMT card scans of the CCMedieval 2.2.0 module (400 × 585), by file name. */
public final class CardFaces {
  private CardFaces() {}

  /** The scan's file name for a card. */
  public static String file(Card c) {
    switch (c) {
      case ORDER_2_LEFT: return "card_order2left.gif"; case ORDER_2_CENTER: return "card_order2center.gif"; case ORDER_2_RIGHT: return "card_order2right.gif";
      case ORDER_3_LEFT: return "card_order3left.gif"; case ORDER_3_CENTER: return "card_order3center.gif"; case ORDER_3_RIGHT: return "card_order3right.gif";
      case LEFT_COMMAND: return "card_commandleft.gif"; case CENTER_COMMAND: return "card_commandcenter.gif"; case RIGHT_COMMAND: return "card_commandright.gif";
      case ORDER_LIGHT: return "card_orderlighttroops.gif"; case ORDER_MEDIUM: return "card_ordermediumtroops.gif"; case ORDER_HEAVY: return "card_orderheavytroops.gif";
      case LEADERSHIP_ANY: return "card_leadershipany.gif"; case LEADERSHIP_LEFT: return "card_leadershipleft.gif";
      case LEADERSHIP_CENTER: return "card_leadershipcenter.gif"; case LEADERSHIP_RIGHT: return "card_leadershipright.gif";
      case CRY_HAVOC: return "card_cryavoc.gif";
      default: return "card_" + c.title.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "") + ".gif";   // card_scout.gif, card_firststrike.gif ...
    }
  }
  public static BufferedImage image(Card c) { return c == null ? null : c.isHidden() ? back() : Art.get(file(c)); }   // (hidden hands: a card this computer may not see)
  public static BufferedImage back() { return Art.get("card_00_back.gif"); }
}
