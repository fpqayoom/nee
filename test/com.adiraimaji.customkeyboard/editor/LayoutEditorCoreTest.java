package com.adiraimaji.customkeyboard.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.util.List;
import org.junit.Test;

public class LayoutEditorCoreTest
{
  static final String SAMPLE =
    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
    "<keyboard name=\"Sample\" script=\"latin\" numpad_script=\"hindu-arabic\">\n" +
    "  <row>\n" +
    "    <key key0=\"q\" key1=\"1\"/>\n" +
    "    <key key0=\"w\" key2=\"2\" key3=\"&amp;\"/>\n" +
    "    <key key0=\"a\" width=\"1.5\" shift=\"0.5\"/>\n" +
    "    <key key0=\"loc esc\" key4=\"loc tab\"/>\n" +
    "  </row>\n" +
    "  <row scale=\"0.8\">\n" +
    "    <key key0=\"z\" key5=\"&lt;\"/>\n" +
    "  </row>\n" +
    "</keyboard>\n";

  static LayoutModel sample() throws Exception
  {
    return LayoutXml.read(SAMPLE.getBytes("UTF-8"));
  }

  @Test
  public void readsHeaderRowsKeysAndSlots() throws Exception
  {
    LayoutModel m = sample();
    assertEquals("Sample", m.name);
    assertEquals("latin", m.script);
    assertEquals("hindu-arabic", m.numpad_script);
    assertEquals(2, m.rows.size());
    assertEquals(4, m.rows.get(0).keys.size());
    assertEquals(0.8f, m.rows.get(1).scale, 1e-6);
    LayoutModel.Key w = m.rows.get(0).keys.get(1);
    assertEquals("w", w.slots[0]);
    assertEquals("2", w.slots[2]);
    assertEquals("&", w.slots[3]); // Entity decoded.
    assertNull(w.slots[1]);
    LayoutModel.Key a = m.rows.get(0).keys.get(2);
    assertEquals(1.5f, a.width, 1e-6);
    assertEquals(0.5f, a.shift, 1e-6);
    assertEquals("<", m.rows.get(1).keys.get(0).slots[5]);
  }

  @Test
  public void xmlRoundTripKeepsEverything() throws Exception
  {
    LayoutModel m = sample();
    byte[] out = LayoutXml.write(m);
    LayoutModel back = LayoutXml.read(out);
    assertTrue(m.same_as(back));
    // Writing again must give the same bytes: stable output for diffs.
    assertArrayEquals(out, LayoutXml.write(back));
  }

  @Test
  public void xmlEscapesSpecialCharacters() throws Exception
  {
    LayoutModel m = new LayoutModel();
    m.name = "A & \"B\" <C>";
    LayoutModel.Row r = new LayoutModel.Row();
    LayoutModel.Key k = new LayoutModel.Key();
    k.slots[0] = "<";
    k.slots[1] = "&amp;";
    r.keys.add(k);
    m.rows.add(r);
    LayoutModel back = LayoutXml.read(LayoutXml.write(m));
    assertEquals("A & \"B\" <C>", back.name);
    assertEquals("<", back.rows.get(0).keys.get(0).slots[0]);
    assertEquals("&amp;", back.rows.get(0).keys.get(0).slots[1]);
  }

  @Test
  public void rejectsBadXmlWithAMessage() throws Exception
  {
    try { LayoutXml.read("<layout/>".getBytes("UTF-8")); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertTrue(e.getMessage().contains("<keyboard>")); }
    try { LayoutXml.read("<keyboard><row><key colour=\"red\"/></row></keyboard>".getBytes("UTF-8")); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertTrue(e.getMessage().contains("colour")); }
    try { LayoutXml.read("<keyboard><row><key key0=\"a\" width=\"wide\"/></row></keyboard>".getBytes("UTF-8")); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertTrue(e.getMessage().contains("not a number")); }
    try { LayoutXml.read("<keyboard><key key0=\"a\"/></keyboard>".getBytes("UTF-8")); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertTrue(e.getMessage().contains("inside a <row>")); }
    try { LayoutXml.read("".getBytes("UTF-8")); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertNotNull(e.getMessage()); }
  }

  @Test
  public void jsonRoundTripKeepsEverything() throws Exception
  {
    LayoutModel m = sample();
    String json = LayoutJson.write(m);
    LayoutModel back = LayoutJson.read(json);
    assertTrue(m.same_as(back));
    assertTrue(json.contains("\"key0\""));
  }

  @Test
  public void jsonAndXmlAgree() throws Exception
  {
    LayoutModel m = sample();
    LayoutModel via_json = LayoutJson.read(LayoutJson.write(m));
    LayoutModel via_xml = LayoutXml.read(LayoutXml.write(via_json));
    assertTrue(m.same_as(via_xml));
  }

  @Test
  public void jsonRejectsMalformedInput() throws Exception
  {
    try { LayoutJson.read("{\"rows\": 3}"); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertTrue(e.getMessage().contains("JSON")); }
    try { LayoutJson.read("not json"); org.junit.Assert.fail(); }
    catch (LayoutXml.FormatException e) { assertNotNull(e.getMessage()); }
  }

  @Test
  public void validatorReportsProblemsWithLocation() throws Exception
  {
    LayoutModel m = sample();
    assertTrue(LayoutValidator.validate(m).isEmpty());

    m.name = " ";
    m.rows.get(1).scale = 0f;
    m.rows.get(0).keys.get(0).width = -1f;
    m.rows.get(0).keys.get(3).slots[1] = "loc nowhere";
    m.rows.get(0).keys.get(2).slots[0] = "";
    List<String> p = LayoutValidator.validate(m);
    assertTrue(p.toString(), p.contains("The layout needs a name."));
    assertTrue(p.toString(), p.contains("Row 2: the scale must be greater than 0."));
    assertTrue(p.toString(), p.contains("Row 1, key 1: the width must be greater than 0."));
    assertTrue(p.toString(), p.contains("Row 1, key 3, slot key0: empty text."));
  }

  @Test
  public void validatorRequiresRowsAndKeys()
  {
    LayoutModel m = new LayoutModel();
    List<String> p = LayoutValidator.validate(m);
    assertTrue(p.contains("The layout needs at least one row."));
    LayoutModel.Row r = new LayoutModel.Row();
    m.rows.add(r);
    assertTrue(LayoutValidator.validate(m).contains("Row 1: the row has no keys."));
  }

  @Test
  public void keepsOutputOverridesAndLabels() throws Exception
  {
    String xml = "<keyboard name=\"x\" script=\"latin\"><row>"
      + "<key c=\"e\" SE=\"+1\" SEL=\"tel\" seL=\"L\" role=\"action\"/>"
      + "</row></keyboard>";
    LayoutModel m = LayoutXml.read(xml.getBytes("UTF-8"));
    LayoutModel.Key k = m.rows.get(0).keys.get(0);
    assertEquals("e", k.slots[0]);
    assertEquals("+1", k.outs[4]);
    assertEquals("tel", k.labels[13]);
    assertEquals("L", k.labels[4]);
    assertEquals("action", k.role);
    assertTrue(m.same_as(LayoutXml.read(LayoutXml.write(m))));
  }

  @Test
  public void keepsModmapVerbatimAcrossSave() throws Exception
  {
    String xml = "<keyboard name=\"x\" script=\"latin\">\n<modmap>\n<shift a=\"i\" b=\"I\"/>\n</modmap>\n"
      + "<row><key c=\"a\"/></row></keyboard>";
    LayoutModel m = LayoutXml.read(xml.getBytes("UTF-8"));
    assertNotNull(m.modmap_xml);
    LayoutModel back = LayoutXml.read(LayoutXml.write(m));
    assertEquals(m.modmap_xml, back.modmap_xml);
    assertTrue(back.modmap_xml.contains("<shift"));
  }

  @Test
  public void tokensRecogniseTheExistingFileVocabulary()
  {
    assertTrue(LayoutTokens.is_token("shift"));
    assertTrue(LayoutTokens.is_token("backspace"));
    assertTrue(LayoutTokens.is_loc("loc esc"));
    assertTrue(LayoutTokens.is_loc("loc tab"));
    assertFalse(LayoutTokens.is_loc("loc"));
    assertFalse(LayoutTokens.is_loc("loc nowhere"));
    assertFalse(LayoutTokens.is_token("a"));
    assertFalse(LayoutTokens.is_token("CTRL")); // Tokens are lower case.
  }

  @Test
  public void undoRedoUsesDeepCopies() throws Exception
  {
    UndoStack s = new UndoStack(sample());
    LayoutModel edited = s.current().copy();
    edited.rows.get(0).keys.get(0).slots[0] = "x";
    assertTrue(s.commit(edited));
    assertFalse(s.commit(edited)); // Same state: nothing recorded.
    // Mutating the object we passed in must not change the history.
    edited.rows.get(0).keys.get(0).slots[0] = "CHANGED";
    assertEquals("x", s.current().rows.get(0).keys.get(0).slots[0]);

    LayoutModel u = s.undo();
    assertEquals("q", u.rows.get(0).keys.get(0).slots[0]);
    assertTrue(s.can_redo());
    LayoutModel r = s.redo();
    assertEquals("x", r.rows.get(0).keys.get(0).slots[0]);
    assertFalse(s.can_redo());
  }

  @Test
  public void newEditClearsRedoAndUndoIsCapped() throws Exception
  {
    UndoStack s = new UndoStack(sample());
    LayoutModel a = s.current().copy();
    a.name = "A";
    s.commit(a);
    s.undo();
    LayoutModel b = s.current().copy();
    b.name = "B";
    s.commit(b);
    assertFalse(s.can_redo());

    for (int i = 0; i < UndoStack.MAX + 20; i++)
    {
      LayoutModel m = s.current().copy();
      m.name = "n" + i;
      s.commit(m);
    }
    int steps = 0;
    while (s.undo() != null) steps++;
    assertEquals(UndoStack.MAX, steps);
  }

  @Test
  public void copyIsIndependent() throws Exception
  {
    LayoutModel m = sample();
    LayoutModel c = m.copy();
    assertTrue(m.same_as(c));
    c.rows.get(0).keys.get(0).shift = 2f;
    assertFalse(m.same_as(c));
    assertNull(m.rows.get(0).keys.get(0).shift);
  }
}
