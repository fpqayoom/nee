package com.adiraimaji.customkeyboard.editor;

import java.nio.charset.Charset;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** JSON form of a layout, for import and export next to the XML format.

    {
      "name": "...", "script": "...", "numpad_script": "...",
      "rows": [ { "scale": 1, "keys": [ { "width": 1.5, "shift": 0.5,
                  "key0": "a", "key1": "A" } ] } ]
    }

    Uses org.json, which ships with Android, so no dependency is needed. */
public final class LayoutJson
{
  static final Charset UTF8 = Charset.forName("UTF-8");

  private LayoutJson() {}

  public static String write(LayoutModel m) throws JSONException
  {
    JSONObject o = new JSONObject();
    o.put("name", m.name);
    o.put("script", m.script);
    if (m.numpad_script != null) o.put("numpad_script", m.numpad_script);
    if (m.embedded_number_row != null) o.put("embedded_number_row", m.embedded_number_row);
    if (m.bottom_row != null) o.put("bottom_row", m.bottom_row);
    if (m.keymap != null) o.put("keymap", m.keymap);
    if (m.modmap_xml != null) o.put("modmap_xml", m.modmap_xml);
    JSONArray rows = new JSONArray();
    for (LayoutModel.Row r : m.rows)
    {
      JSONObject ro = new JSONObject();
      ro.put("scale", (double)r.scale);
      if (r.height != null) ro.put("height", (double)r.height);
      if (r.row_shift != null) ro.put("shift", (double)r.row_shift);
      JSONArray keys = new JSONArray();
      for (LayoutModel.Key k : r.keys)
      {
        JSONObject ko = new JSONObject();
        if (k.width != null) ko.put("width", (double)k.width);
        if (k.shift != null) ko.put("shift", (double)k.shift);
        if (k.role != null) ko.put("role", k.role);
        if (k.anticircle != null) ko.put("anticircle", k.anticircle);
        if (k.indication != null) ko.put("indication", k.indication);
        for (int s = 0; s < LayoutModel.SLOTS; s++)
          if (k.slots[s] != null) ko.put("key" + s, k.slots[s]);
        for (int s = 0; s < LayoutModel.SLOTS; s++)
          if (k.outs[s] != null) ko.put("out" + s, k.outs[s]);
        for (int s = 0; s < 2 * LayoutModel.SLOTS; s++)
          if (k.labels[s] != null) ko.put("label" + s, k.labels[s]);
        keys.put(ko);
      }
      ro.put("keys", keys);
      rows.put(ro);
    }
    o.put("rows", rows);
    return o.toString(2);
  }

  public static LayoutModel read(String json) throws LayoutXml.FormatException
  {
    try
    {
      JSONObject o = new JSONObject(json);
      LayoutModel m = new LayoutModel();
      m.name = o.optString("name", "Custom");
      m.script = o.optString("script", "latin");
      m.numpad_script = o.has("numpad_script") ? o.getString("numpad_script") : null;
      m.embedded_number_row = o.has("embedded_number_row") ? o.getString("embedded_number_row") : null;
      m.bottom_row = o.has("bottom_row") ? o.getString("bottom_row") : null;
      m.keymap = o.has("keymap") ? o.getString("keymap") : null;
      m.modmap_xml = o.has("modmap_xml") ? o.getString("modmap_xml") : null;
      JSONArray rows = o.getJSONArray("rows");
      for (int i = 0; i < rows.length(); i++)
      {
        JSONObject ro = rows.getJSONObject(i);
        LayoutModel.Row r = new LayoutModel.Row();
        r.scale = (float)ro.optDouble("scale", 1.0);
        if (ro.has("height")) r.height = (float)ro.getDouble("height");
        if (ro.has("shift")) r.row_shift = (float)ro.getDouble("shift");
        JSONArray keys = ro.getJSONArray("keys");
        for (int j = 0; j < keys.length(); j++)
        {
          JSONObject ko = keys.getJSONObject(j);
          LayoutModel.Key k = new LayoutModel.Key();
          if (ko.has("width")) k.width = (float)ko.getDouble("width");
          if (ko.has("shift")) k.shift = (float)ko.getDouble("shift");
          if (ko.has("role")) k.role = ko.getString("role");
          if (ko.has("anticircle")) k.anticircle = ko.getString("anticircle");
          if (ko.has("indication")) k.indication = ko.getString("indication");
          for (int s = 0; s < LayoutModel.SLOTS; s++)
          {
            String key = "key" + s;
            if (ko.has(key)) k.slots[s] = ko.getString(key);
            String out = "out" + s;
            if (ko.has(out)) k.outs[s] = ko.getString(out);
          }
          for (int s = 0; s < 2 * LayoutModel.SLOTS; s++)
          {
            String lab = "label" + s;
            if (ko.has(lab)) k.labels[s] = ko.getString(lab);
          }
          r.keys.add(k);
        }
        m.rows.add(r);
      }
      return m;
    }
    catch (JSONException e)
    {
      throw new LayoutXml.FormatException("Not valid JSON for a layout: " + e.getMessage());
    }
  }
}
