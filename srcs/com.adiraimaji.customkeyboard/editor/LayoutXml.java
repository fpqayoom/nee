package com.adiraimaji.customkeyboard.editor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

/** Reads and writes the keyboard layout XML format used by srcs/layouts.

    Reading accepts the attributes the existing files use: name, script,
    numpad_script on the keyboard; scale on row; key0..key8, width, shift on
    key. Unknown attributes are reported as errors, not ignored silently, so
    that a typo does not disappear from the layout. */
public final class LayoutXml
{
  static final Charset UTF8 = Charset.forName("UTF-8");

  /** Thrown with a message suitable for the error banner. */
  public static final class FormatException extends Exception
  {
    private static final long serialVersionUID = 1L;
    public FormatException(String msg) { super(msg); }
  }

  private LayoutXml() {}

  /** Every attribute the keyboard loader (KeyboardData) accepts. Anything
      else is an error, so a typo is reported instead of silently ignored. */
  static final String[] KEY_ATTRS = {
    "c", "nw", "ne", "sw", "se", "w", "e", "n", "s",
    "key0", "key1", "key2", "key3", "key4", "key5", "key6", "key7", "key8",
    "width", "shift", "role", "anticircle", "indication",
    "C", "NW", "NE", "SW", "SE", "W", "E", "N", "S",
    "cL", "nwL", "neL", "swL", "seL", "wL", "eL", "nL", "sL",
    "CL", "NWL", "NEL", "SWL", "SEL", "WL", "EL", "NL", "SL"
  };
  /** Compass name for each slot index, in the same order as KEY_ATTRS. */
  static final String[] SLOT_NAMES = { "c", "nw", "ne", "sw", "se", "w", "e", "n", "s" };
  static final String[] OUT_NAMES = { "C", "NW", "NE", "SW", "SE", "W", "E", "N", "S" };
  static final String[] LABEL_NAMES = {
    "cL", "nwL", "neL", "swL", "seL", "wL", "eL", "nL", "sL",
    "CL", "NWL", "NEL", "SWL", "SEL", "WL", "EL", "NL", "SL"
  };
  static final String[] ROLES = { "normal", "action", "space_bar", "suggestion" };

  public static LayoutModel read(InputStream in) throws FormatException
  {
    try
    {
      XmlPullParserFactory f = XmlPullParserFactory.newInstance();
      XmlPullParser p = f.newPullParser();
      p.setInput(in, "UTF-8");
      LayoutModel m = new LayoutModel();
      int ev = p.getEventType();
      boolean seen_root = false;
      LayoutModel.Row row = null;
      int depth = 0;
      while (ev != XmlPullParser.END_DOCUMENT)
      {
        if (ev == XmlPullParser.START_TAG)
        {
          String tag = p.getName();
          if (!seen_root)
          {
            if (!"keyboard".equals(tag))
              throw new FormatException("The root element must be <keyboard>, found <" + tag + ">.");
            seen_root = true;
            check_attrs(p, "name", "script", "numpad_script", "bottom_row",
                "embedded_number_row", "keymap");
            m.name = attr(p, "name", "Custom");
            m.script = attr(p, "script", "latin");
            m.numpad_script = p.getAttributeValue(null, "numpad_script");
            m.bottom_row = p.getAttributeValue(null, "bottom_row");
            m.embedded_number_row = p.getAttributeValue(null, "embedded_number_row");
            m.keymap = p.getAttributeValue(null, "keymap");
          }
          else if ("row".equals(tag))
          {
            check_attrs(p, "scale", "height", "shift");
            row = new LayoutModel.Row();
            String s = p.getAttributeValue(null, "scale");
            row.scale = (s == null) ? 1f : parse_float(s, "row scale");
            String h = p.getAttributeValue(null, "height");
            row.height = (h == null) ? null : parse_float(h, "row height");
            String sh = p.getAttributeValue(null, "shift");
            row.row_shift = (sh == null) ? null : parse_float(sh, "row shift");
            m.rows.add(row);
          }
          else if ("key".equals(tag))
          {
            if (row == null)
              throw new FormatException("A <key> must be inside a <row>.");
            check_attrs(p, KEY_ATTRS);
            LayoutModel.Key k = new LayoutModel.Key();
            for (int i = 0; i < p.getAttributeCount(); i++)
            {
              String a = p.getAttributeName(i);
              String v = p.getAttributeValue(i);
              if (a.equals("width")) k.width = parse_float(v, "width");
              else if (a.equals("shift")) k.shift = parse_float(v, "shift");
              else if (a.equals("role")) k.role = v;
              else if (a.equals("anticircle")) k.anticircle = v;
              else if (a.equals("indication")) k.indication = v;
              else
              {
                int slot = slot_of(a);
                int out = out_of(a);
                int lab = label_of(a);
                if (slot >= 0) k.slots[slot] = v;
                else if (out >= 0) k.outs[out] = v;
                else if (lab >= 0) k.labels[lab] = v;
              }
            }
            row.keys.add(k);
          }
          else if ("modmap".equals(tag))
          {
            if (m.modmap_xml != null)
              throw new FormatException("Multiple <modmap> blocks are not allowed.");
            m.modmap_xml = read_raw_element(p);
            depth--; // read_raw_element consumed the end tag.
          }
          else
            throw new FormatException("Unknown element <" + tag + ">.");
        }
        ev = p.next();
      }
      if (!seen_root)
        throw new FormatException("The file is empty.");
      return m;
    }
    catch (XmlPullParserException e)
    {
      throw new FormatException("Not valid XML: " + e.getMessage());
    }
    catch (IOException e)
    {
      throw new FormatException("Could not read the file: " + e.getMessage());
    }
  }

  static int slot_of(String attr)
  {
    for (int i = 0; i < LayoutModel.SLOTS; i++)
    {
      if (attr.equals(SLOT_NAMES[i])) return i;
      if (attr.equals("key" + i)) return i;
    }
    return -1;
  }

  static int out_of(String attr)
  {
    for (int i = 0; i < LayoutModel.SLOTS; i++)
      if (attr.equals(OUT_NAMES[i])) return i;
    return -1;
  }

  static int label_of(String attr)
  {
    for (int i = 0; i < LABEL_NAMES.length; i++)
      if (attr.equals(LABEL_NAMES[i])) return i;
    return -1;
  }

  public static LayoutModel read(byte[] bytes) throws FormatException
  {
    return read(new java.io.ByteArrayInputStream(bytes));
  }

  /** Writes [m] in the same style as srcs/layouts. Caller validates first. */
  public static byte[] write(LayoutModel m) throws IOException
  {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    write(m, out);
    return out.toByteArray();
  }

  public static void write(LayoutModel m, OutputStream os) throws IOException
  {
    Writer w = new OutputStreamWriter(os, UTF8);
    w.write("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
    w.write("<keyboard name=\"" + esc(m.name) + "\" script=\"" + esc(m.script) + "\"");
    if (m.numpad_script != null) w.write(" numpad_script=\"" + esc(m.numpad_script) + "\"");
    if (m.embedded_number_row != null) w.write(" embedded_number_row=\"" + esc(m.embedded_number_row) + "\"");
    if (m.bottom_row != null) w.write(" bottom_row=\"" + esc(m.bottom_row) + "\"");
    if (m.keymap != null) w.write(" keymap=\"" + esc(m.keymap) + "\"");
    w.write(">\n");
    if (m.modmap_xml != null)
      w.write(m.modmap_xml.endsWith("\n") ? m.modmap_xml : m.modmap_xml + "\n");
    for (LayoutModel.Row r : m.rows)
    {
      w.write("  <row");
      if (r.scale != 1f) w.write(" scale=\"" + fmt(r.scale) + "\"");
      if (r.height != null) w.write(" height=\"" + fmt(r.height) + "\"");
      if (r.row_shift != null) w.write(" shift=\"" + fmt(r.row_shift) + "\"");
      w.write(">\n");
      for (LayoutModel.Key k : r.keys)
      {
        w.write("    <key");
        if (k.width != null) w.write(" width=\"" + fmt(k.width) + "\"");
        if (k.shift != null) w.write(" shift=\"" + fmt(k.shift) + "\"");
        if (k.role != null) w.write(" role=\"" + esc(k.role) + "\"");
        for (int s = 0; s < LayoutModel.SLOTS; s++)
          if (k.slots[s] != null)
            w.write(" " + SLOT_NAMES[s] + "=\"" + esc(k.slots[s]) + "\"");
        for (int s = 0; s < LayoutModel.SLOTS; s++)
          if (k.outs[s] != null)
            w.write(" " + OUT_NAMES[s] + "=\"" + esc(k.outs[s]) + "\"");
        for (int s = 0; s < LABEL_NAMES.length; s++)
          if (k.labels[s] != null)
            w.write(" " + LABEL_NAMES[s] + "=\"" + esc(k.labels[s]) + "\"");
        if (k.anticircle != null) w.write(" anticircle=\"" + esc(k.anticircle) + "\"");
        if (k.indication != null) w.write(" indication=\"" + esc(k.indication) + "\"");
        w.write("/>\n");
      }
      w.write("  </row>\n");
    }
    w.write("</keyboard>\n");
    w.flush();
  }

  // --- helpers ---------------------------------------------------------------

  /** Returns the raw text of the element the parser is positioned on (its
      start tag, content and end tag), with the parser moved past it. Used to
      keep blocks the editor does not model. */
  static String read_raw_element(XmlPullParser p) throws XmlPullParserException, IOException
  {
    StringBuilder b = new StringBuilder();
    String name = p.getName();
    b.append('<').append(name);
    for (int i = 0; i < p.getAttributeCount(); i++)
      b.append(' ').append(p.getAttributeName(i)).append("=\"")
        .append(esc(p.getAttributeValue(i))).append('"');
    b.append('>');
    int level = 1;
    while (level > 0)
    {
      int ev = p.next();
      if (ev == XmlPullParser.START_TAG)
      {
        level++;
        b.append('<').append(p.getName());
        for (int i = 0; i < p.getAttributeCount(); i++)
          b.append(' ').append(p.getAttributeName(i)).append("=\"")
            .append(esc(p.getAttributeValue(i))).append('"');
        b.append('>');
      }
      else if (ev == XmlPullParser.END_TAG)
      {
        level--;
        b.append("</").append(p.getName()).append('>');
      }
      else if (ev == XmlPullParser.TEXT)
        b.append(esc(p.getText()));
      else if (ev == XmlPullParser.END_DOCUMENT)
        throw new XmlPullParserException("Unclosed <" + name + ">");
    }
    return b.toString();
  }

  static void check_attrs(XmlPullParser p, String... allowed) throws FormatException
  {
    outer:
    for (int i = 0; i < p.getAttributeCount(); i++)
    {
      String a = p.getAttributeName(i);
      for (String ok : allowed)
        if (ok.equals(a)) continue outer;
      throw new FormatException("Unknown attribute \"" + a + "\" on <" + p.getName() + ">.");
    }
  }

  static String attr(XmlPullParser p, String name, String def)
  {
    String v = p.getAttributeValue(null, name);
    return (v == null) ? def : v;
  }

  static float parse_float(String s, String what) throws FormatException
  {
    try
    {
      float f = Float.parseFloat(s.trim());
      if (Float.isNaN(f) || Float.isInfinite(f))
        throw new NumberFormatException(s);
      return f;
    }
    catch (NumberFormatException e)
    {
      throw new FormatException("The " + what + " \"" + s + "\" is not a number.");
    }
  }

  static String fmt(float f)
  {
    return (f == Math.rint(f)) ? String.valueOf((long)f) : String.valueOf(f);
  }

  static String esc(String s)
  {
    if (s == null) return "";
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
      .replace("\"", "&quot;");
  }
}
