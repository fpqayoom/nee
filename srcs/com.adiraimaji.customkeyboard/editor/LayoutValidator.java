package com.adiraimaji.customkeyboard.editor;

import java.util.ArrayList;
import java.util.List;

/** Checks a [LayoutModel] before it is saved or exported. Returns a list of
    human-readable problems; an empty list means the layout is valid. Shown
    in the error banner of the editor. */
public final class LayoutValidator
{
  private LayoutValidator() {}

  public static List<String> validate(LayoutModel m)
  {
    List<String> out = new ArrayList<String>();
    if (m.name == null || m.name.trim().length() == 0)
      out.add("The layout needs a name.");
    if (m.script == null || m.script.trim().length() == 0)
      out.add("The layout needs a script (for example latin).");
    if (m.rows.isEmpty())
      out.add("The layout needs at least one row.");
    for (int r = 0; r < m.rows.size(); r++)
    {
      LayoutModel.Row row = m.rows.get(r);
      String where = "Row " + (r + 1);
      if (row.scale <= 0)
        out.add(where + ": the scale must be greater than 0.");
      if (row.keys.isEmpty())
        out.add(where + ": the row has no keys.");
      for (int k = 0; k < row.keys.size(); k++)
      {
        LayoutModel.Key key = row.keys.get(k);
        String kw = where + ", key " + (k + 1);
        if (key.width != null && key.width <= 0)
          out.add(kw + ": the width must be greater than 0.");
        if (key.shift != null && key.shift < 0)
          out.add(kw + ": the shift cannot be negative.");
        if (key.is_empty())
          out.add(kw + ": the key has no characters.");
        for (int s = 0; s < LayoutModel.SLOTS; s++)
        {
          String v = key.slots[s];
          if (v == null) continue;
          // Any non-empty value is valid: the keyboard resolves a "loc X"
          // slot as a flag plus the key named X (KeyboardData), and that
          // name space is open-ended (accents, symbols, actions).
          if (v.length() == 0)
            out.add(kw + ", slot key" + s + ": empty text.");
        }
      }
    }
    return out;
  }
}
