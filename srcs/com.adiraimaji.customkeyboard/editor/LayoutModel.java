package com.adiraimaji.customkeyboard.editor;

import java.util.ArrayList;
import java.util.List;

/** In-memory keyboard layout as edited by the layout editor. Mirrors the
    file format in srcs/layouts/*.xml: a keyboard has rows, a row has keys,
    a key has up to nine slots (key0 = tap, key1..key8 = swipe and corner
    directions) plus width and shift.

    Pure Java, no Android types, so it can be unit tested on a JVM. */
public final class LayoutModel
{
  /** Number of slots per key: key0 (centre) and key1..key8. */
  public static final int SLOTS = 9;

  public String name = "Custom";
  public String script = "latin";
  public String numpad_script = null;
  public String embedded_number_row = null;
  public String bottom_row = null;
  public String keymap = null;
  /** Raw XML of a &lt;modmap&gt; block, kept verbatim: the editor does not edit
      modifier maps, but must not drop them when a layout is saved. */
  public String modmap_xml = null;
  public final List<Row> rows = new ArrayList<Row>();

  public static final class Row
  {
    /** Row scale, as in <row scale="...">. Default 1. */
    public float scale = 1f;
    /** Row height multiplier, as in <row height="...">. Null means default. */
    public Float height = null;
    /** Row left shift, as in <row shift="...">. Null means none. */
    public Float row_shift = null;
    public final List<Key> keys = new ArrayList<Key>();

    public Row copy()
    {
      Row r = new Row();
      r.scale = scale;
      r.height = height;
      r.row_shift = row_shift;
      for (Key k : keys) r.keys.add(k.copy());
      return r;
    }
  }

  public static final class Key
  {
    /** Relative width. Null means the default (1). */
    public Float width = null;
    /** Relative left shift, as in shift="...". Null means none. */
    public Float shift = null;
    /** Slots. Null entries are empty. */
    public final String[] slots = new String[SLOTS];
    /** role="normal|action|space_bar|suggestion" or null for normal. */
    public String role = null;
    /** Per-slot output overrides, from the uppercase attributes C, NW, NE,
        SW, SE, W, E, N, S. They set what the slot emits when it differs from
        what it shows. Null entries are unset. */
    public final String[] outs = new String[SLOTS];
    /** Per-slot label overrides for the slots (cL nwL neL swL seL wL eL nL
        sL) and for the outputs (CL NWL NEL SWL SEL WL EL NL SL). Index [0..8]
        is the slot, [9..17] the output. Null entries are unset. */
    public final String[] labels = new String[2 * SLOTS];
    /** anticircle="..." and indication="..." attributes, or null. */
    public String anticircle = null;
    public String indication = null;

    public Key copy()
    {
      Key k = new Key();
      k.width = width;
      k.shift = shift;
      k.role = role;
      k.anticircle = anticircle;
      k.indication = indication;
      System.arraycopy(slots, 0, k.slots, 0, SLOTS);
      System.arraycopy(outs, 0, k.outs, 0, SLOTS);
      System.arraycopy(labels, 0, k.labels, 0, 2 * SLOTS);
      return k;
    }

    public boolean is_empty()
    {
      for (String s : slots) if (s != null && s.length() > 0) return false;
      return true;
    }
  }

  public LayoutModel copy()
  {
    LayoutModel m = new LayoutModel();
    m.name = name;
    m.script = script;
    m.numpad_script = numpad_script;
    m.embedded_number_row = embedded_number_row;
    m.bottom_row = bottom_row;
    m.keymap = keymap;
    m.modmap_xml = modmap_xml;
    for (Row r : rows) m.rows.add(r.copy());
    return m;
  }

  /** Structural equality for the undo stack and "unsaved changes" checks. */
  public boolean same_as(LayoutModel o)
  {
    if (o == null) return false;
    if (!eq(name, o.name) || !eq(script, o.script) || !eq(numpad_script, o.numpad_script)
        || !eq(embedded_number_row, o.embedded_number_row) || !eq(bottom_row, o.bottom_row)
        || !eq(keymap, o.keymap) || !eq(modmap_xml, o.modmap_xml))
      return false;
    if (rows.size() != o.rows.size()) return false;
    for (int i = 0; i < rows.size(); i++)
    {
      Row a = rows.get(i), b = o.rows.get(i);
      if (a.scale != b.scale || !eq(a.height, b.height) || !eq(a.row_shift, b.row_shift)
          || a.keys.size() != b.keys.size()) return false;
      for (int j = 0; j < a.keys.size(); j++)
      {
        Key x = a.keys.get(j), y = b.keys.get(j);
        if (!eq(x.width, y.width) || !eq(x.shift, y.shift) || !eq(x.role, y.role)
            || !eq(x.anticircle, y.anticircle) || !eq(x.indication, y.indication))
          return false;
        for (int s = 0; s < SLOTS; s++)
          if (!eq(x.slots[s], y.slots[s]) || !eq(x.outs[s], y.outs[s])) return false;
        for (int s = 0; s < 2 * SLOTS; s++)
          if (!eq(x.labels[s], y.labels[s])) return false;
      }
    }
    return true;
  }

  static boolean eq(Object a, Object b)
  {
    return (a == null) ? b == null : a.equals(b);
  }
}
