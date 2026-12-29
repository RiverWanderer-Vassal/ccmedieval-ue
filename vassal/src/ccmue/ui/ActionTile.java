// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

/**
 * A Battlefield Action in the prompt (Mark, 29 Dec 2026: "Battle actions should show as a large button, name of action,
 * mouseover for details"): the token, the action's name in large type and the details in the hover. A tile that is
 * chosen for the next attack (Battle Bonus, Shower Shooting) is a toggle that cannot be mistaken: gold face, a tick and
 * the dice it adds ("+1 die"), against the plain stone face when it is not chosen. Keeps the prompt's button height
 * (core PromptKit.HEIGHT), so the battlefield never moves (steady battlefield).
 */
final class ActionTile extends JToggleButton {
  static final Color STONE = new Color(0xe9e1c9), STONE_EDGE = new Color(0x8a7a55), INK = new Color(0x2b2418),
      GOLD = new Color(0xe2ad2a), GOLD_EDGE = new Color(0x7a5600), HOVER = new Color(0xf6efd9);
  final String name; final BufferedImage token; final String added;   // added: "+1 die" shown while chosen (null: a plain button)
  boolean hover;

  /** @param added the words shown beside the tick while chosen; null for a one-press button (no chosen state). */
  ActionTile(String name, String details, BufferedImage token, String added) {
    super(name);
    this.name = name; this.token = token; this.added = added;
    setToolTipText(details == null ? null : "<html><body style='width:280px'><b>" + esc(name) + "</b><br>" + esc(details) + "</body></html>");
    setFocusPainted(false); setContentAreaFilled(false); setBorderPainted(false); setOpaque(false);
    setFont(new Font("SansSerif", Font.BOLD, 15));
    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    getAccessibleContext().setAccessibleName(name);
    addMouseListener(new java.awt.event.MouseAdapter() {
      @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
      @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
    });
    if (added == null) addActionListener(e -> setSelected(false));   // a one-press button never stays down
  }
  static String esc(String t) { return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
  boolean chosen() { return added != null && isSelected(); }
  String tail() { return chosen() ? "\u2714 " + added : null; }
  int iconW() { return token == null ? 0 : ccue.ui.PromptKit.iconHeight() + 8; }
  @Override public Dimension getPreferredSize() {
    FontMetrics fm = getFontMetrics(getFont());
    int w = 14 + iconW() + fm.stringWidth(name) + 14;
    String t = tail(); if (t != null) w += getFontMetrics(getFont().deriveFont(13f)).stringWidth(t) + 12;
    if (added != null && t == null) w += getFontMetrics(getFont().deriveFont(13f)).stringWidth("\u2714 " + added) + 12;   // same width either way: the row never jumps
    return new Dimension(w, ccue.ui.PromptKit.HEIGHT);
  }
  @Override public Dimension getMinimumSize() { return getPreferredSize(); }
  @Override public Dimension getMaximumSize() { return getPreferredSize(); }
  @Override protected void paintComponent(Graphics g0) {
    Graphics2D g = (Graphics2D) g0.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    int w = getWidth(), h = getHeight(), arc = ccue.ui.PromptKit.CORNER * 2;
    boolean on = chosen(), off = !isEnabled();
    g.setColor(on ? GOLD : hover && !off ? HOVER : STONE); g.fillRoundRect(1, 1, w - 3, h - 3, arc, arc);
    g.setColor(on ? GOLD_EDGE : STONE_EDGE); g.setStroke(new BasicStroke(on ? 3f : 1.5f)); g.drawRoundRect(1, 1, w - 3, h - 3, arc, arc);
    int x = 14;
    if (token != null) { int s = ccue.ui.PromptKit.iconHeight(); g.drawImage(token, x, (h - s) / 2, s, s, null); x += s + 8; }
    g.setFont(getFont()); FontMetrics fm = g.getFontMetrics();
    g.setColor(off ? new Color(0x6d6550) : INK);
    g.drawString(name, x, (h + fm.getAscent() - fm.getDescent()) / 2);
    x += fm.stringWidth(name) + 12;
    String t = tail();
    if (t != null) {
      g.setFont(getFont().deriveFont(13f)); FontMetrics f2 = g.getFontMetrics();
      int tw = f2.stringWidth(t) + 10;
      g.setColor(new Color(0x3d2a00)); g.fillRoundRect(x - 5, (h - 22) / 2, tw, 22, 11, 11);
      g.setColor(Color.WHITE); g.drawString(t, x, (h + f2.getAscent() - f2.getDescent()) / 2);
    }
    g.dispose();
  }
}
