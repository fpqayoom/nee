package com.adiraimaji.customkeyboard.editor;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** Every change the layout editor can make. Each public edit is one undo
    step. The UI calls these methods and never mutates a [LayoutModel]
    directly.

    Pure Java, no Android types, so it is unit tested on a JVM. Indexes are
    zero based and out-of-range indexes raise [EditException] with a message
    suitable for a toast. */
public final class EditorController
{
  static final Charset UTF8 = Charset.forName("UTF-8");

  /** A user-facing error: the edit was refused and nothing changed. */
  public static final class EditException extends Exception
  {
    private static final long serialVersionUID = 1L;
    public EditException(String msg) { super(msg); }
  }

  private interface Change
  {
    void apply(LayoutModel m) throws EditException;
  }

  private final UndoStack _undo;
  private LayoutModel.Key _key_clip = null;
  private String _slot_clip = null;

  public EditorController(LayoutModel initial)
  {
    _undo = new UndoStack(initial);
  }

  // --- State -------------------------------------------------------------

  public LayoutModel model() { return _undo.current(); }

  public boolean can_undo() { return _undo.can_undo(); }

  public boolean can_redo() { return _undo.can_redo(); }

  public boolean undo() { return _undo.undo() != null; }

  public boolean redo() { return _undo.redo() != null; }

  public boolean has_key_clip() { return _key_clip != null; }

  public boolean has_slot_clip() { return _slot_clip != null; }

  public List<String> problems() { return LayoutValidator.validate(model()); }

  // --- Plumbing ------------------------------------------------------------

  /** Applies [c] to a copy of the model. Returns false when nothing changed. */
  private boolean change(Change c) throws EditException
  {
    LayoutModel copy = _undo.current().copy();
    c.apply(copy);
    return _undo.commit(copy);
  }

  /** Replace the whole layout (import or template). One undo step. */
  public boolean replace(LayoutModel m)
  {
    return _undo.commit(m.copy());
  }

  static LayoutModel.Row row(LayoutModel m, int r) throws EditException
  {
    if (r < 0 || r >= m.rows.size())
      throw new EditException("There is no row " + (r + 1) + ".");
    return m.rows.get(r);
  }

  static LayoutModel.Key key(LayoutModel m, int r, int k) throws EditException
  {
    LayoutModel.Row row = row(m, r);
    if (k < 0 || k >= row.keys.size())
      throw new EditException("There is no key " + (k + 1) + " in row " + (r + 1) + ".");
    return row.keys.get(k);
  }

  static void check_slot(int s) throws EditException
  {
    if (s < 0 || s >= LayoutModel.SLOTS)
      throw new EditException("Choose a slot between key0 and key8.");
  }

  static LayoutModel.Key new_key(String label)
  {
    LayoutModel.Key k = new LayoutModel.Key();
    k.slots[0] = label;
    return k;
  }

  static LayoutModel.Key key_with(String label, float width)
  {
    LayoutModel.Key k = new_key(label);
    k.width = width;
    return k;
  }

  static String blank_to_null(String s)
  {
    return (s == null || s.length() == 0) ? null : s;
  }

  // --- Layout --------------------------------------------------------------

  public boolean set_layout(final String name, final String script) throws EditException
  {
    return change(m -> {
      m.name = name;
      m.script = script;
    });
  }

  // --- Rows ----------------------------------------------------------------

  public boolean add_row() throws EditException
  {
    return change(m -> {
      LayoutModel.Row r = new LayoutModel.Row();
      r.keys.add(new_key("a"));
      m.rows.add(r);
    });
  }

  public boolean duplicate_row(final int r) throws EditException
  {
    return change(m -> {
      LayoutModel.Row src = row(m, r);
      m.rows.add(r + 1, src.copy());
    });
  }

  public boolean delete_row(final int r) throws EditException
  {
    return change(m -> {
      row(m, r);
      if (m.rows.size() == 1)
        throw new EditException("A layout needs at least one row.");
      m.rows.remove(r);
    });
  }

  public boolean move_row(final int r, final int delta) throws EditException
  {
    return change(m -> {
      row(m, r);
      int t = r + delta;
      if (t < 0 || t >= m.rows.size())
        throw new EditException("The row cannot move further.");
      m.rows.add(t, m.rows.remove(r));
    });
  }

  /** Split row [r] before key [k]: keys from [k] onward move to a new row
      below. Used for split and tablet layouts. */
  public boolean split_row(final int r, final int k) throws EditException
  {
    return change(m -> {
      LayoutModel.Row row = row(m, r);
      if (k <= 0 || k >= row.keys.size())
        throw new EditException("Select a key after the first one to split the row there.");
      LayoutModel.Row tail = new LayoutModel.Row();
      tail.scale = row.scale;
      tail.height = row.height;
      tail.row_shift = row.row_shift;
      List<LayoutModel.Key> moved = new ArrayList<LayoutModel.Key>(row.keys.subList(k, row.keys.size()));
      row.keys.subList(k, row.keys.size()).clear();
      tail.keys.addAll(moved);
      m.rows.add(r + 1, tail);
    });
  }

  public boolean set_row(final int r, final float scale, final Float height,
      final Float row_shift) throws EditException
  {
    return change(m -> {
      LayoutModel.Row row = row(m, r);
      if (scale <= 0f)
        throw new EditException("The row scale must be greater than 0.");
      row.scale = scale;
      row.height = height;
      row.row_shift = row_shift;
    });
  }

  // --- Keys ----------------------------------------------------------------

  public boolean add_key(final int r) throws EditException
  {
    return change(m -> row(m, r).keys.add(new_key("a")));
  }

  public boolean duplicate_key(final int r, final int k) throws EditException
  {
    return change(m -> {
      LayoutModel.Row row = row(m, r);
      key(m, r, k);
      row.keys.add(k + 1, row.keys.get(k).copy());
    });
  }

  public boolean delete_key(final int r, final int k) throws EditException
  {
    return change(m -> {
      LayoutModel.Row row = row(m, r);
      key(m, r, k);
      row.keys.remove(k);
      if (row.keys.isEmpty())
        m.rows.remove(r);
    });
  }

  public boolean move_key(final int r, final int k, final int delta) throws EditException
  {
    return change(m -> {
      LayoutModel.Row row = row(m, r);
      key(m, r, k);
      int t = k + delta;
      if (t < 0 || t >= row.keys.size())
        throw new EditException("The key cannot move further.");
      row.keys.add(t, row.keys.remove(k));
    });
  }

  /** Set every slot, the width and the gap in one step. [slots] has one entry
      per slot, key0 first; an empty string clears the slot. A null width
      means the default width, a null shift means no gap. */
  public boolean set_key_fields(final int r, final int k, final String[] slots,
      final Float width, final Float shift) throws EditException
  {
    if (slots.length != LayoutModel.SLOTS)
      throw new EditException("A key has exactly " + LayoutModel.SLOTS + " slots.");
    return change(m -> {
      LayoutModel.Key key = key(m, r, k);
      for (int i = 0; i < LayoutModel.SLOTS; i++)
        key.slots[i] = blank_to_null(slots[i]);
      key.width = width;
      key.shift = shift;
    });
  }

  public boolean set_role(final int r, final int k, final String role) throws EditException
  {
    return change(m -> key(m, r, k).role = blank_to_null(role));
  }

  /** Copy the whole key to the clipboard. Not an edit. */
  public void copy_key(int r, int k) throws EditException
  {
    _key_clip = key(model(), r, k).copy();
  }

  /** Replace key [k] with the copied key. */
  public boolean paste_key(final int r, final int k) throws EditException
  {
    if (_key_clip == null)
      throw new EditException("Nothing copied yet.");
    return change(m -> {
      key(m, r, k);
      row(m, r).keys.set(k, _key_clip.copy());
    });
  }

  /** Copy one slot to the clipboard. Not an edit. */
  public void copy_slot(int r, int k, int slot) throws EditException
  {
    check_slot(slot);
    String v = key(model(), r, k).slots[slot];
    _slot_clip = (v == null) ? "" : v;
  }

  public boolean paste_slot(final int r, final int k, final int slot) throws EditException
  {
    check_slot(slot);
    if (_slot_clip == null)
      throw new EditException("Nothing copied yet.");
    return change(m -> key(m, r, k).slots[slot] = blank_to_null(_slot_clip));
  }

  // --- Templates and import / export ----------------------------------------

  /** Starter layouts: "qwerty" or anything else for a blank one-key layout. */
  public static LayoutModel template(String id)
  {
    LayoutModel m = new LayoutModel();
    m.script = "latin";
    if ("qwerty".equals(id))
    {
      m.name = "QWERTY";
      m.rows.add(letters("q w e r t y u i o p"));
      m.rows.add(letters("a s d f g h j k l"));
      LayoutModel.Row r3 = letters("z x c v b n m");
      r3.keys.add(0, key_with("shift", 1.5f));
      r3.keys.add(key_with("backspace", 1.5f));
      m.rows.add(r3);
      LayoutModel.Row r4 = new LayoutModel.Row();
      r4.keys.add(key_with("space", 5f));
      r4.keys.add(key_with("enter", 1.5f));
      m.rows.add(r4);
    }
    else
    {
      m.name = "Custom";
      LayoutModel.Row r = new LayoutModel.Row();
      r.keys.add(new_key("a"));
      m.rows.add(r);
    }
    return m;
  }

  static LayoutModel.Row letters(String spaced)
  {
    LayoutModel.Row r = new LayoutModel.Row();
    for (String s : spaced.split(" "))
      r.keys.add(new_key(s));
    return r;
  }

  /** Parse a layout from XML or JSON text. JSON is recognised by its first
      character. */
  public static LayoutModel parse(String text) throws LayoutXml.FormatException
  {
    String t = text.trim();
    if (t.startsWith("\uFEFF"))
      t = t.substring(1).trim();
    if (t.startsWith("{"))
      return LayoutJson.read(t);
    return LayoutXml.read(t.getBytes(UTF8));
  }

  /** Text for export in [format] ("xml" or "json"). Refuses layouts that
      fail validation, so an invalid file never reaches the user's storage. */
  public static String export_text(LayoutModel m, String format) throws EditException
  {
    List<String> p = LayoutValidator.validate(m);
    if (!p.isEmpty())
    {
      String more = (p.size() > 1) ? " (and " + (p.size() - 1) + " more)" : "";
      throw new EditException("Fix this before exporting: " + p.get(0) + more);
    }
    try
    {
      if ("json".equals(format))
        return LayoutJson.write(m);
      return new String(LayoutXml.write(m), UTF8);
    }
    catch (Exception e)
    {
      throw new EditException("Could not write the layout: " + e.getMessage());
    }
  }
}
