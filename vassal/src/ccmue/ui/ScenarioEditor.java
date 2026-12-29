// SPDX-License-Identifier: LicenseRef-Fan-Module-1.0 (see LICENSE): Commands & Colors: Medieval game code, not LGPL.
package ccmue.ui;

import ccue.engine.Side;
import ccmue.engine.Board.Hex;
import ccmue.engine.Board.Terrain;
import ccmue.engine.Game;
import ccmue.engine.Scenario;
import ccmue.engine.ScenarioWriter;
import ccmue.engine.Types.Kind;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * New scenario (core standards, "Save scenario and New scenario"; Full module only), as CCN UE 0.1.212's editor: the
 * scenario's own text edited with tools on its battlefield. A click with the chosen tool paints terrain, places a unit or
 * a Leader, names a hex or clears it; the header and each side's settings (name, cards, commander, block colour, army
 * art) are fields; the whole text stays open to edit under Scenario text…. Save writes it to the player's own folder,
 * listed under My scenarios (as Save scenario). Every change is read back by the scenario reader, so what is saved plays.
 * CCM's lines: "side: TOP Hun cards=5 tokens=4 first commander=Attila colour=tan sheet=SAS", "unit: TOP LBC 3,3
 * art=hun_cav_lbc", "leader: TOP Attila 5,3 art=hun_leader". The army art (byz, hun, sar…) is the editor's own choice
 * for new pieces, read back from a side's pieces: a new unit's or Leader's art is the one the module's scenarios most
 * often give that kind in that army's art. From CCA UE's editor.
 */
public final class ScenarioEditor extends JDialog {
  /** Writes a finished scenario's text; returns where it went (or throws). */
  public interface Saver { String save(String code, String text) throws Exception; }

  /** A blank battlefield: the standard board, two sides, five banners. */
  public static final String BLANK = "code: NEW\nname: New scenario\ndate: \nboard: 13 9\n"
      + "side: TOP Hun cards=5 tokens=2 colour=tan sheet=SAS\nside: BOTTOM Byzantine cards=5 tokens=2 first colour=purple sheet=BYZ\nbanners: 6\n";
  static final String[] COLOURS = { "tan", "purple", "red", "white", "gray", "brown", "blue", "green", "orange" };
  static final String[] ARMIES = { "byz", "hun", "sar", "crus", "lan", "york", "sax", "vik", "mide" };
  static final String[] SHEETS = { "BYZ", "SAS", "CRUSADER", "VIKING", "SAXON", "TURK", "AYYUBID", "FATIMID" };

  final List<String> lines = new ArrayList<>();
  final Saver saver; final String designer;
  final JLabel board = new JLabel(); final JLabel status = new JLabel(" ");
  BoardCanvas probe; Game shown;
  final JComboBox<String> tool = new JComboBox<>();
  final JComboBox<Terrain> terrainBox = new JComboBox<>(Terrain.values());
  final JComboBox<Side> sideBox = new JComboBox<>(Side.values());
  final JComboBox<Kind> kindBox = new JComboBox<>(Kind.values());
  final JTextField leaderName = new JTextField(12);
  final JTextField nameF = new JTextField(20), dateF = new JTextField(12), byF = new JTextField(14);
  final JComboBox<String> sizeBox = new JComboBox<>(new String[] { "13 9", "26 9" });
  final JSpinner banners = new JSpinner(new SpinnerNumberModel(5, 1, 30, 1));
  final Map<Side, JTextField> sideName = new EnumMap<>(Side.class), commander = new EnumMap<>(Side.class);
  final Map<Side, JComboBox<String>> colour = new EnumMap<>(Side.class), army = new EnumMap<>(Side.class), sheet = new EnumMap<>(Side.class);
  final Map<Side, JSpinner> cards = new EnumMap<>(Side.class), tokens = new EnumMap<>(Side.class);
  final Map<Side, JRadioButton> first = new EnumMap<>(Side.class);
  boolean loading;

  static final String T_TERRAIN = "terrain", T_UNIT = "unit", T_LEADER = "leader", T_LABEL = "label", T_ERASE = "erase";

  public ScenarioEditor(Window owner, String text, String designer, Saver saver) {
    super(owner, I18n.t("ui.editor.title"), ModalityType.MODELESS);
    this.saver = saver; this.designer = designer == null ? "" : designer;
    for (String l : text.replace("\r", "").split("\n")) lines.add(l);
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    JPanel root = new JPanel(new BorderLayout(8, 8)); root.setBorder(new EmptyBorder(8, 8, 8, 8)); setContentPane(root);
    root.add(header(), BorderLayout.NORTH);
    root.add(tools(), BorderLayout.WEST);
    board.setHorizontalAlignment(SwingConstants.CENTER); board.setVerticalAlignment(SwingConstants.TOP);
    JScrollPane sp = new JScrollPane(board); sp.setBorder(BorderFactory.createLineBorder(new Color(0x8c7a52)));
    root.add(sp, BorderLayout.CENTER);
    JPanel south = new JPanel(new BorderLayout(8, 0));
    south.add(status, BorderLayout.CENTER);
    JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    JButton textB = new ccue.ui.ReadableButton(I18n.t("ui.editor.text")); textB.setToolTipText(I18n.t("ui.editor.textTip")); textB.addActionListener(e -> editText());
    JButton saveB = new ccue.ui.ReadableButton(I18n.t("ui.editor.save")); saveB.addActionListener(e -> save());
    JButton closeB = new ccue.ui.ReadableButton(I18n.t("ui.editor.close")); closeB.addActionListener(e -> dispose());
    btns.add(textB); btns.add(saveB); btns.add(closeB);
    south.add(btns, BorderLayout.EAST);
    root.add(south, BorderLayout.SOUTH);
    board.addMouseListener(new MouseAdapter() { @Override public void mousePressed(MouseEvent e) { click(e); } });
    setSize(Math.min(1400, Toolkit.getDefaultToolkit().getScreenSize().width - 40), Math.min(860, Toolkit.getDefaultToolkit().getScreenSize().height - 60));
    loadFields(); render();
    setLocationRelativeTo(owner);
  }

  // ------------------------------------------------------------------ the panels

  JComponent header() {
    JPanel p = new JPanel(new GridBagLayout()); GridBagConstraints c = new GridBagConstraints(); c.insets = new Insets(2, 4, 2, 4); c.anchor = GridBagConstraints.WEST;
    c.gridy = 0; c.gridx = 0;
    JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));   // the header on a row of its own, so the side rows keep their columns
    for (Object[] f : new Object[][] { { "ui.scenario.name", nameF }, { "ui.editor.date", dateF }, { "ui.scenario.designer", byF }, { "ui.editor.size", sizeBox }, { "ui.editor.banners", banners } }) {
      top.add(new JLabel(I18n.t((String) f[0]))); top.add((JComponent) f[1]);
    }
    c.gridwidth = GridBagConstraints.REMAINDER; p.add(top, c); c.gridwidth = 1;
    ButtonGroup fg = new ButtonGroup();
    for (Side s : new Side[] { Side.TOP, Side.BOTTOM }) {
      c.gridy++; c.gridx = 0;
      JLabel l = new JLabel(I18n.t(s == Side.TOP ? "ui.editor.top" : "ui.editor.bottom")); l.setFont(l.getFont().deriveFont(Font.BOLD)); p.add(l, c);
      JTextField sn = new JTextField(9); sideName.put(s, sn);
      JComboBox<String> col = new JComboBox<>(COLOURS); col.setRenderer(keyRenderer("ui.editor.colour.")); colour.put(s, col);
      JComboBox<String> ar = new JComboBox<>(ARMIES); ar.setRenderer(keyRenderer("ui.editor.art.")); army.put(s, ar);
      JSpinner cs = new JSpinner(new SpinnerNumberModel(5, 1, 10, 1)); cards.put(s, cs);
      JSpinner tk = new JSpinner(new SpinnerNumberModel(2, 0, 10, 1)); tk.setToolTipText(I18n.t("ui.editor.tokensTip")); tokens.put(s, tk);
      JComboBox<String> sh = new JComboBox<>(SHEETS); sh.setRenderer(keyRenderer("ui.editor.sheet.")); sh.setToolTipText(I18n.t("ui.editor.sheetTip")); sheet.put(s, sh);
      JTextField cm = new JTextField(10); commander.put(s, cm);
      JRadioButton fr = new JRadioButton(I18n.t("ui.editor.first")); fg.add(fr); first.put(s, fr);
      c.gridx = 1; sn.setToolTipText(I18n.t("ui.editor.sideName")); sn.setMinimumSize(sn.getPreferredSize()); p.add(sn, c); c.gridx++;
      add(p, c, I18n.t("ui.editor.army"), ar); add(p, c, I18n.t("ui.editor.colour"), col); add(p, c, I18n.t("ui.editor.cards"), cs);
      add(p, c, I18n.t("ui.editor.tokens"), tk); add(p, c, I18n.t("ui.editor.sheet"), sh); add(p, c, I18n.t("ui.editor.commander"), cm);
      p.add(fr, c); c.gridx++;
    }
    for (JTextField f : new JTextField[] { nameF, dateF, byF }) f.getDocument().addDocumentListener(docChange());
    for (Side s : Side.values()) {
      sideName.get(s).getDocument().addDocumentListener(docChange()); commander.get(s).getDocument().addDocumentListener(docChange());
      colour.get(s).addActionListener(e -> fieldsChanged()); sheet.get(s).addActionListener(e -> fieldsChanged());
      cards.get(s).addChangeListener(e -> fieldsChanged()); tokens.get(s).addChangeListener(e -> fieldsChanged()); first.get(s).addActionListener(e -> fieldsChanged());
    }
    sizeBox.addActionListener(e -> fieldsChanged()); banners.addChangeListener(e -> fieldsChanged());
    return p;
  }
  static void add(JPanel p, GridBagConstraints c, String label, JComponent f) { f.setMinimumSize(f.getPreferredSize()); p.add(new JLabel(label), c); c.gridx++; p.add(f, c); c.gridx++; }
  static ListCellRenderer<Object> keyRenderer(String prefix) {
    return new DefaultListCellRenderer() {
      @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) {
        String k = prefix + v; return super.getListCellRendererComponent(l, v == null ? "" : I18n.has(k) ? I18n.t(k) : String.valueOf(v), i, s, f);
      }
    };
  }
  javax.swing.event.DocumentListener docChange() {
    return new javax.swing.event.DocumentListener() {
      public void insertUpdate(javax.swing.event.DocumentEvent e) { fieldsChanged(); }
      public void removeUpdate(javax.swing.event.DocumentEvent e) { fieldsChanged(); }
      public void changedUpdate(javax.swing.event.DocumentEvent e) { fieldsChanged(); }
    };
  }

  JComponent tools() {
    JPanel p = new JPanel(); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
    for (String id : new String[] { T_TERRAIN, T_UNIT, T_LEADER, T_LABEL, T_ERASE }) tool.addItem(id);
    tool.setRenderer(keyRenderer("ui.editor.tool."));
    terrainBox.setRenderer(new DefaultListCellRenderer() {
      @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) { return super.getListCellRendererComponent(l, v == null ? "" : I18n.t("terrain." + ((Terrain) v).name()), i, s, f); }
    });
    sideBox.setRenderer(new DefaultListCellRenderer() {
      @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) { return super.getListCellRendererComponent(l, v == null ? "" : I18n.t(v == Side.TOP ? "ui.editor.top" : "ui.editor.bottom"), i, s, f); }
    });
    kindBox.setRenderer(new DefaultListCellRenderer() {
      @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean s, boolean f) { Kind k = (Kind) v; return super.getListCellRendererComponent(l, k == null ? "" : k.name() + "  " + I18n.t("kind." + k.name()), i, s, f); }
    });
    kindBox.setSelectedItem(Kind.M);
    leaderName.setText(I18n.t("ui.editor.leaderDefault"));
    for (Component x0 : new Component[] { new JLabel(I18n.t("ui.editor.tool")), tool, Box.createVerticalStrut(8), new JLabel(I18n.t("ui.editor.terrain")), terrainBox, Box.createVerticalStrut(8),
        new JLabel(I18n.t("ui.editor.side")), sideBox, new JLabel(I18n.t("ui.editor.unit")), kindBox, new JLabel(I18n.t("ui.editor.leaderName")), leaderName,
        Box.createVerticalStrut(10), new JLabel("<html><div style='width:170px'>" + I18n.t("ui.editor.howTo") + "</div></html>") }) {
      JComponent x = (JComponent) x0; x.setAlignmentX(0f);
      if (!(x instanceof JLabel) && !(x instanceof Box.Filler)) x.setMaximumSize(new Dimension(220, x.getPreferredSize().height));
      p.add(x);
    }
    p.setPreferredSize(new Dimension(230, 10));
    return p;
  }

  // ------------------------------------------------------------------ art for a new piece

  private static Map<String, String> arts;
  /** An art name's army part (byz_inf_mi: byz). */
  static String armyOf(String art) { int k = art == null ? -1 : art.indexOf('_'); return k <= 0 ? "" : art.substring(0, k); }
  /** The art the module's scenarios most often give this kind (or a Leader: null) in this army's art. */
  static synchronized String art(String armyArt, Kind k) {
    if (arts == null) {
      Map<String, Map<String, Integer>> n = new HashMap<>();
      for (String t : Scenarios.all().values()) {
        Scenario sc; try { sc = Scenario.parse(t); } catch (RuntimeException e) { continue; }
        if (ScenarioWriter.saved(sc)) continue;
        for (Scenario.UnitDef u : sc.units) if (!u.art.isEmpty()) n.computeIfAbsent(armyOf(u.art) + "/" + u.kind, x -> new HashMap<>()).merge(u.art, 1, Integer::sum);
        for (Scenario.LeaderDef l : sc.leaders) if (!l.art.isEmpty()) n.computeIfAbsent(armyOf(l.art) + "/L", x -> new HashMap<>()).merge(l.art, 1, Integer::sum);
      }
      arts = new HashMap<>();
      Map<String, Map<String, Integer>> any = new HashMap<>();
      for (Map.Entry<String, Map<String, Integer>> e : n.entrySet()) {
        arts.put(e.getKey(), best(e.getValue()));
        String kind = e.getKey().substring(e.getKey().indexOf('/') + 1);
        for (Map.Entry<String, Integer> a : e.getValue().entrySet()) any.computeIfAbsent(kind, x -> new HashMap<>()).merge(a.getKey(), a.getValue(), Integer::sum);
      }
      for (Map.Entry<String, Map<String, Integer>> e : any.entrySet()) arts.put("*/" + e.getKey(), best(e.getValue()));
    }
    String kk = k == null ? "L" : k.name();
    String a = arts.get(armyArt + "/" + kk);
    return a != null ? a : arts.getOrDefault("*/" + kk, "");
  }
  /** The army art most of a side's pieces have (the default when it has none). */
  static String armyOf(Scenario sc, Side s) {
    Map<String, Integer> n = new HashMap<>();
    for (Scenario.UnitDef u : sc.units) if (u.side == s && !u.art.isEmpty()) n.merge(armyOf(u.art), 1, Integer::sum);
    for (Scenario.LeaderDef l : sc.leaders) if (l.side == s && !l.art.isEmpty()) n.merge(armyOf(l.art), 1, Integer::sum);
    return n.isEmpty() ? (s == Side.TOP ? "hun" : "byz") : best(n);
  }
  private static String best(Map<String, Integer> m) { return Collections.max(m.entrySet(), Map.Entry.comparingByValue()).getKey(); }

  // ------------------------------------------------------------------ the text

  static String key(String l) { int k = l.indexOf(':'); String t = l.trim(); return k < 0 || t.startsWith("#") ? "" : l.substring(0, k).trim().toLowerCase(Locale.ROOT); }
  static String[] words(String l) { return l.substring(l.indexOf(':') + 1).trim().split("\\s+"); }
  void setValue(String key, String val) {
    for (int i = 0; i < lines.size(); i++) if (key(lines.get(i)).equals(key)) { lines.set(i, key + ": " + val); return; }
    int at = 0; for (int i = 0; i < lines.size(); i++) if (Arrays.asList("code", "collection", "campaign", "name", "date", "designer", "official", "board").contains(key(lines.get(i)))) at = i + 1;
    lines.add(at, key + ": " + val);
  }
  String sideLine(Side s) { for (String l : lines) if (key(l).equals("side") && words(l)[0].equals(s.name())) return l; return null; }

  void loadFields() {
    loading = true;
    try {
      Scenario sc = Scenario.parse(String.join("\n", lines));
      nameF.setText(sc.name); dateF.setText(sc.date); byF.setText(sc.designer.isEmpty() ? designer : sc.designer);
      String size = sc.cols + " " + sc.rows;
      if (((DefaultComboBoxModel<String>) sizeBox.getModel()).getIndexOf(size) < 0) sizeBox.addItem(size);
      sizeBox.setSelectedItem(size);
      banners.setValue(sc.banners);
      for (Side s : Side.values()) {
        sideName.get(s).setText(sc.sideName.getOrDefault(s, ""));
        select(colour.get(s), sc.colour.getOrDefault(s, s == Side.TOP ? "tan" : "purple"));
        select(army.get(s), armyOf(sc, s));
        select(sheet.get(s), sc.sheet.getOrDefault(s, s == Side.TOP ? "SAS" : "BYZ"));
        cards.get(s).setValue(sc.cards.getOrDefault(s, 5)); tokens.get(s).setValue(sc.tokens.getOrDefault(s, 0)); commander.get(s).setText(sc.commander.getOrDefault(s, ""));
        first.get(s).setSelected(sc.first == s);
      }
    } catch (RuntimeException e) { status.setText(I18n.t("ui.editor.bad", String.valueOf(e.getMessage()))); }
    finally { loading = false; }
  }
  static void select(JComboBox<String> b, String v) { if (((DefaultComboBoxModel<String>) b.getModel()).getIndexOf(v) < 0) b.addItem(v); b.setSelectedItem(v); }
  /** The header and side fields written into the text. */
  void fieldsChanged() {
    if (loading) return;
    setValue("name", nameF.getText().trim()); setValue("date", dateF.getText().trim());
    if (!byF.getText().trim().isEmpty()) setValue("designer", byF.getText().trim());
    setValue("board", String.valueOf(sizeBox.getSelectedItem())); setValue("banners", String.valueOf(banners.getValue()));
    for (Side s : Side.values()) {
      String old = sideLine(s); List<String> keep = new ArrayList<>();
      if (old != null) { String[] w = words(old); for (int i = 2; i < w.length; i++) if (!w[i].startsWith("cards=") && !w[i].startsWith("tokens=") && !w[i].equals("first") && !w[i].startsWith("commander=") && !w[i].startsWith("colour=") && !w[i].startsWith("sheet=")) keep.add(w[i]); }
      String nm = sideName.get(s).getText().trim().replaceAll("\\s+", "_"); if (nm.isEmpty()) nm = s.name();
      String cm = commander.get(s).getText().trim().replaceAll("\\s+", "_");
      String line = "side: " + s.name() + " " + nm + " cards=" + cards.get(s).getValue() + " tokens=" + tokens.get(s).getValue() + (first.get(s).isSelected() ? " first" : "")
          + (cm.isEmpty() ? "" : " commander=" + cm) + " colour=" + colour.get(s).getSelectedItem() + " sheet=" + sheet.get(s).getSelectedItem()
          + (keep.isEmpty() ? "" : " " + String.join(" ", keep));
      if (old != null) lines.set(lines.indexOf(old), line); else setValue("side", line.substring(6));
    }
    render();
  }

  // ------------------------------------------------------------------ the battlefield

  void render() {
    try {
      Scenario sc = Scenario.parse(String.join("\n", lines));
      Game g = new Game(sc, new Random(1));
      int w = Math.max(600, Math.min(1100, getWidth() - 300));
      BufferedImage im = BoardCanvas.preview(g, w); probe = BoardCanvas.probe(g, w); shown = g;
      board.setIcon(new ImageIcon(im));
      status.setText(I18n.t("ui.editor.counts", sc.units.size(), sc.leaders.size(), sc.terrain.size()) + (sc.problems.isEmpty() ? "" : "  —  " + String.join("; ", sc.problems)));
    } catch (RuntimeException e) {
      status.setText(I18n.t("ui.editor.bad", String.valueOf(e.getMessage())));
    }
  }
  /** The hex under the mouse (the picture is centred in the label). */
  Hex hexAt(MouseEvent e) {
    if (probe == null || board.getIcon() == null) return null;
    int ox = Math.max(0, (board.getWidth() - board.getIcon().getIconWidth()) / 2);
    return probe.hexAt(new Point(e.getX() - ox, e.getY()));
  }
  void click(MouseEvent e) {
    Hex h = hexAt(e); if (h == null || shown == null || !shown.board.onBoard(h)) return;
    String t = (String) tool.getSelectedItem(); String hx = h.toString();
    if (SwingUtilities.isRightMouseButton(e)) t = T_ERASE;
    Side side = (Side) sideBox.getSelectedItem();
    String armyArt = String.valueOf(army.get(side).getSelectedItem());
    switch (t) {
      case T_TERRAIN: {
        Terrain tr = (Terrain) terrainBox.getSelectedItem();
        removeHexFrom("terrain", hx); removeLines("river", hx); removeLines("tile", hx); removeLines("rampart", hx); removeHexFrom("owner", hx);
        if (tr != Terrain.CLEAR) lines.add("terrain: " + tr.name() + " " + hx);
        break;
      }
      case T_UNIT: {
        Kind k = (Kind) kindBox.getSelectedItem(); if (k == null) return;
        removePieces("unit", hx);
        String a = art(armyArt, k);
        lines.add("unit: " + side.name() + " " + k.name() + " " + hx + (a.isEmpty() ? "" : " art=" + a));
        break;
      }
      case T_LEADER: {
        String nm = leaderName.getText().trim().replaceAll("\\s+", "_"); if (nm.isEmpty()) nm = "Leader";
        removePieces("leader", hx);
        String a = art(armyArt, null);
        lines.add("leader: " + side.name() + " " + nm + " " + hx + (a.isEmpty() ? "" : " art=" + a));
        break;
      }
      case T_LABEL: {
        String cur = shown.scenario.labels.get(h);
        String nm = JOptionPane.showInputDialog(this, I18n.t("ui.editor.labelAsk"), cur == null ? "" : cur);
        if (nm == null) return;
        removeLines("label", hx);
        if (!nm.trim().isEmpty()) lines.add("label: " + hx + " " + nm.trim());
        break;
      }
      default: removePieces("leader", hx); removePieces("unit", hx);
    }
    render();
  }
  /** Takes a hex out of every "key: WORD hex hex…" line (dropping a line left with no hex). */
  void removeHexFrom(String key, String hx) {
    for (int i = lines.size() - 1; i >= 0; i--) {
      String l = lines.get(i); if (!key(l).equals(key)) continue;
      String[] w = words(l); List<String> keep = new ArrayList<>();
      for (int k = 1; k < w.length; k++) if (!w[k].equals(hx)) keep.add(w[k]);
      if (keep.size() == w.length - 1) continue;
      if (keep.isEmpty()) lines.remove(i); else lines.set(i, key + ": " + w[0] + " " + String.join(" ", keep));
    }
  }
  /** Removes "key: hex …" lines for a hex. */
  void removeLines(String key, String hx) { lines.removeIf(l -> key(l).equals(key) && words(l)[0].equals(hx)); }
  /** Removes the unit: or leader: lines at a hex (their third word). */
  void removePieces(String key, String hx) { lines.removeIf(l -> { if (!key(l).equals(key)) return false; String[] w = words(l); return w.length > 2 && w[2].equals(hx); }); }

  // ------------------------------------------------------------------ text, save

  void editText() {
    JTextArea ta = new JTextArea(String.join("\n", lines), 30, 80); ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
    int ok = JOptionPane.showConfirmDialog(this, new JScrollPane(ta), I18n.t("ui.editor.text"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
    if (ok != JOptionPane.OK_OPTION) return;
    try { Scenario.parse(ta.getText()); }
    catch (RuntimeException e) { JOptionPane.showMessageDialog(this, I18n.t("ui.editor.bad", String.valueOf(e.getMessage())), I18n.t("ui.editor.text"), JOptionPane.ERROR_MESSAGE); return; }
    lines.clear(); for (String l : ta.getText().replace("\r", "").split("\n")) lines.add(l);
    loadFields(); render();
  }
  void save() {
    String name = nameF.getText().trim();
    if (name.isEmpty()) { JOptionPane.showMessageDialog(this, I18n.t("ui.editor.needName")); return; }
    Scenario sc;
    try { sc = Scenario.parse(String.join("\n", lines)); new Game(sc, new Random(1)); }
    catch (RuntimeException e) { JOptionPane.showMessageDialog(this, I18n.t("ui.editor.bad", String.valueOf(e.getMessage())), I18n.t("ui.editor.save"), JOptionPane.ERROR_MESSAGE); return; }
    // the player's own scenario keeps its code (saved again over itself); any other gets a new one
    String code = sc.code.matches("U\\d{14}") && ScenarioWriter.saved(sc) ? sc.code : ScenarioWriter.newCode(java.time.LocalDateTime.now());
    setValue("code", code); setValue("collection", ScenarioWriter.COLLECTION); setValue("official", "no");
    lines.removeIf(l -> key(l).equals("campaign"));
    try {
      String where = saver.save(code, String.join("\n", lines) + "\n");
      status.setText(I18n.t("ui.scenario.saved", name, where).replace('\n', ' '));
    } catch (Exception e) {
      JOptionPane.showMessageDialog(this, I18n.t("ui.scenario.saveFailed", String.valueOf(e.getMessage())), I18n.t("ui.editor.save"), JOptionPane.ERROR_MESSAGE);
    }
  }

  /** Opens the editor on a blank battlefield or on a copy of a scenario's text. */
  public static ScenarioEditor open(Component near, String text, String designer, Saver saver) {
    ScenarioEditor e = new ScenarioEditor(near == null ? null : SwingUtilities.getWindowAncestor(near), text == null ? BLANK : text, designer, saver);
    e.setVisible(true);
    return e;
  }
}
