// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccmue.engine.*;
import ccmue.engine.Board.*;
import ccmue.engine.Types.*;
import java.util.*;

/**
 * The compact unit and terrain aid shown on hover and on a unit's pinned aid: in the spirit of the CCM unit reference
 * sheets — a name band in the unit's symbol colour (green light, blue medium, red heavy) with its blocks, then one row
 * with its movement, Close Combat dice, ranged weapons and retreat per flag, followed by its special features
 * (armour class, sword hits, Evade, bonus combat...). Terrain gets a matching short summary.
 */
public final class MiniAid {
  private MiniAid() {}

  static String weightColour(Weight w) { return w == Weight.LIGHT ? "#4f9a3a" : w == Weight.MEDIUM ? "#3a64b8" : "#c0302a"; }
  static String th(String s) { return "<td bgcolor='#d9d9d9' align=center><font size=2><i>" + s + "</i></font></td>"; }
  static String td(String s) { return "<td align=center><b>" + s + "</b></td>"; }

  /** Name band, blocks, and the unit's values (before terrain, cards and leaders). */
  public static String unit(Game gm, Piece u) {
    Kind k = u.kind;
    StringBuilder sb = new StringBuilder();
    sb.append("<table cellspacing=0 cellpadding=2 border=0><tr><td bgcolor='").append(weightColour(k.weight)).append("' nowrap><b><font color='white'>")
      .append(I18n.piece(gm, u)).append("</font></b></td><td nowrap>&nbsp;<font size=4>");
    int full = Math.max(u.startBlocks, u.blocks);
    for (int i = 0; i < full; i++) sb.append(i < u.blocks ? "&#x25A0;" : "<font color='#aaaaaa'>&#x25A1;</font>");
    sb.append("</font></td></tr></table>");
    String move = k == Kind.W ? I18n.t("ui.aid.warriorMove") : k.moveBattle < k.move ? I18n.t("ui.aid.moveBattle", k.move, k.moveBattle) : String.valueOf(k.move);
    String ranged = u.missile() ? I18n.t("ui.aid.ranged", gm.fireRange(u)) : "–";
    sb.append("<table cellspacing=1 cellpadding=2 border=0><tr>").append(th(I18n.t("ui.aid.colMove"))).append(th(I18n.t("ui.aid.colClose")))
      .append(th(I18n.t("ui.aid.colRanged"))).append(th(I18n.t("ui.aid.colRetreat")))
      .append("</tr><tr>").append(td(String.valueOf(move))).append(td(k == Kind.W ? I18n.t("ui.aid.warriorDice") : String.valueOf(k.cc)))
      .append(td(ranged)).append(td(String.valueOf(u.retreat()))).append("</tr></table>");
    List<String> notes = new ArrayList<>();
    notes.add(I18n.t("ui.aid.armour." + k.armour.name()));
    if (k == Kind.W) notes.add(I18n.t("ui.aid.fullStrength"));
    if (!k.swordsCC && !(k == Kind.LC && gm.scenario.crusadesEra())) notes.add(I18n.t("ui.aid.noSwords"));
    if (k.crossbow()) notes.add(I18n.t("ui.aid.crossbow"));
    if (k.militaryOrder()) notes.add(I18n.t("ui.aid.militaryOrder"));
    if (k == Kind.K || k == Kind.TK || k == Kind.HK || k == Kind.THKC || k == Kind.HHKC) notes.add(I18n.t("ui.aid.ignoreFlag"));
    if (k == Kind.HKC) notes.add(I18n.t("ui.aid.ignoreFlagFull"));
    if (k.mounted() && !gm.scenario.crusadesEra()) notes.add(I18n.t("ui.aid.stature"));
    switch (k.evade) {
      case ALWAYS: notes.add(I18n.t("ui.aid.evade")); break;
      case FOOT_AND_HIGHER_MOUNTED: notes.add(I18n.t("ui.aid.evadeMedium")); break;
      case FOOT: notes.add(I18n.t("ui.aid.evadeHeavy")); break;
      default: break;
    }
    if (k.parthian()) notes.add(I18n.t("ui.aid.parthian"));
    if (k.bonusWithoutLeader()) notes.add(I18n.t(k.extraHex() ? (k.knightCavalry() ? "ui.aid.bonusKnight" : "ui.aid.bonusCavalry") : "ui.aid.bonus"));
    if (k.forestFighter()) notes.add(I18n.t("ui.aid.forest"));
    if (k == Kind.EL) notes.add(I18n.t("ui.aid.elephantTodo"));
    if (gm.scenario.option("WOTR")) {   // Wars of the Roses
      if (k == Kind.ART) { notes.add(I18n.t("ui.aid.artilleryFire")); notes.add(I18n.t("ui.aid.gunFlags")); notes.add(I18n.t("ui.aid.misfire")); notes.add(I18n.t("ui.aid.noMomentum")); }
      if (k == Kind.LHG) { notes.add(I18n.t("ui.aid.handGunFire")); notes.add(I18n.t("ui.aid.gunFlags")); }
      if (k == Kind.LB) notes.add(I18n.t("ui.aid.longbow"));
      if (gm.behindStakes(u)) notes.add(I18n.t("ui.aid.stakes"));
      if (gm.canDismountKind(u)) notes.add(I18n.t("ui.aid.dismount"));
      if (u.hidden) notes.add(I18n.t("ui.aid.ambushHidden"));
      if (u.mark != null && gm.scenario.option("MARK_FLAG_" + u.mark)) notes.add(I18n.t("ui.aid.markFlag"));
      boolean treachery = false; for (ccmue.engine.Scenario.Treachery t : gm.scenario.treacheries) if (t.group.equals(u.mark)) treachery = true;
      if (treachery) notes.add(I18n.t("ui.aid.treachery", I18n.t("treachery." + u.mark)));
      if (u.panicky) notes.add(I18n.t("ui.aid.lowMorale"));
      if (u.noble != null) notes.add(I18n.t("ui.aid.noble", gm.scenario.noble(u.noble).name));
      if (u.mark != null && gm.scenario.option("TREASON_" + u.mark)) notes.add(I18n.t("ui.aid.treason"));
      if ("PRINCE".equals(u.mark)) notes.add(I18n.t("ui.aid.prince"));
    }
    if (u.relic) notes.add(I18n.t("ui.aid.relic"));
    if (u.noRanged) notes.add(I18n.t("ui.aid.noRanged"));
    if (u.bow) notes.add(I18n.t("ui.aid.bow"));
    if (u.special != null) notes.add(I18n.t("ui.aid.special", u.special));
    Piece l = gm.attachedLeader(u);
    if (l != null) notes.add(I18n.t("ui.aid.leader", I18n.piece(gm, l)));
    if (l != null && l.mark != null && gm.scenario.option("ALLY_LEADER_" + l.mark) && !l.mark.equals(u.mark)) notes.add(I18n.t("ui.aid.leaderNoHelp", I18n.piece(gm, l)));   // JB02: Leo I
    if (u.mark != null && gm.scenario.option("LOW_ARROWS_" + u.mark)) notes.add(I18n.t("ui.aid.lowArrows"));   // JB02
    if (l != null && l.mark != null && gm.scenario.option("RELUCTANT_" + l.mark)) notes.add(I18n.t("ui.aid.reluctant"));   // JB04
    if (gm.scenario.option("MARCH", u.side) && !gm.marchReleased(u.side)) notes.add(I18n.t("ui.aid.marching"));   // JB01
    if (l != null && l.mark != null && gm.scenario.option("FEROCITY_" + l.mark)) notes.add(I18n.t("ui.aid.ferocity"));   // JB04
    Piece king = gm.royalAt(u.hex);
    if (king != null) notes.add(I18n.t("ui.aid.royal", I18n.piece(gm, king)));
    if (!notes.isEmpty()) sb.append("<font size=2>• ").append(String.join("<br>• ", notes)).append("</font>");
    return sb.toString();
  }

  /** Terrain: its name and how it affects movement and battle. */
  public static String terrain(Game gm, Hex h) {
    Terrain t = gm.board.terrain(h);
    // clear ground goes unsaid unless something in the hex changes it (Mark, 29 Dec 2026): an owner, ramparts
    if (t == Terrain.CLEAR && gm.board.owner(h) == null && !gm.board.hasRamparts(h) && !TerrainNames.touched(gm, h)) return "";
    ccue.ui.TerrainByRule.Shown sh = TerrainNames.of(gm, h);   // as a special rule names it (core TerrainByRule)
    StringBuilder sb = new StringBuilder("<b>").append(sh.title).append("</b>");
    if (sh.note != null) sb.append(" <font size=2><i>").append(sh.note).append("</i></font>");
    String rule = TerrainNames.line(gm, h);
    if (rule != null) sb.append("<br><font size=2><b>").append(rule).append("</b></font>");
    if (I18n.has("ui.aid.terrain." + t.name()) && (t != Terrain.CLEAR)) sb.append("<br><font size=2>").append(I18n.t("ui.aid.terrain." + t.name())).append("</font>");
    if (gm.board.owner(h) != null) sb.append("<br><font size=2>").append(I18n.t("ui.aid.owner", I18n.side(gm, gm.board.owner(h)))).append("</font>");
    return sb.toString();
  }
}
