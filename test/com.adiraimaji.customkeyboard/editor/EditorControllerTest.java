package com.adiraimaji.customkeyboard.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import org.junit.Test;

public class EditorControllerTest
{
  static EditorController blank()
  {
    return new EditorController(EditorController.template("blank"));
  }

  static String[] slots(String first)
  {
    String[] s = new String[LayoutModel.SLOTS];
    s[0] = first;
    return s;
  }

  @Test
  public void addUndoRedo() throws Exception
  {
    EditorController c = blank();
    assertEquals(1, c.model().rows.size());
    assertTrue(c.add_row());
    assertEquals(2, c.model().rows.size());
    assertTrue(c.undo());
    assertEquals(1, c.model().rows.size());
    assertTrue(c.redo());
    assertEquals(2, c.model().rows.size());
    assertFalse(c.redo());
  }

  @Test
  public void noOpEditsAreNotUndoSteps() throws Exception
  {
    EditorController c = blank();
    assertFalse(c.set_layout(c.model().name, c.model().script));
    assertFalse(c.can_undo());
  }

  @Test
  public void cannotDeleteTheLastRow() throws Exception
  {
    EditorController c = blank();
    try { c.delete_row(0); fail(); }
    catch (EditorController.EditException e)
    {
      assertTrue(e.getMessage(), e.getMessage().contains("at least one row"));
    }
    assertEquals(1, c.model().rows.size());
  }

  @Test
  public void badIndexesGiveMessagesNotCrashes() throws Exception
  {
    EditorController c = blank();
    try { c.move_key(0, 5, 1); fail(); }
    catch (EditorController.EditException e) { assertTrue(e.getMessage().contains("key 6")); }
    try { c.copy_slot(0, 0, 9); fail(); }
    catch (EditorController.EditException e) { assertTrue(e.getMessage().contains("key0 and key8")); }
    try { c.paste_key(0, 0); fail(); }
    catch (EditorController.EditException e) { assertTrue(e.getMessage().contains("Nothing copied")); }
  }

  @Test
  public void duplicateMoveAndDeleteKeys() throws Exception
  {
    EditorController c = blank();
    c.add_key(0);
    c.set_key_fields(0, 1, slots("b"), null, null);
    assertEquals(2, c.model().rows.get(0).keys.size());
    c.move_key(0, 1, -1);
    assertEquals("b", c.model().rows.get(0).keys.get(0).slots[0]);
    c.duplicate_key(0, 0);
    assertEquals(3, c.model().rows.get(0).keys.size());
    assertEquals("b", c.model().rows.get(0).keys.get(1).slots[0]);
    c.delete_key(0, 0);
    c.delete_key(0, 0);
    c.delete_key(0, 0);
    assertEquals(0, c.model().rows.size()); // The last key of a row removes the row.
  }

  @Test
  public void setKeyFieldsIsOneUndoStep() throws Exception
  {
    EditorController c = blank();
    String[] s = slots("x");
    s[4] = "";
    s[8] = "+";
    c.set_key_fields(0, 0, s, 1.5f, 0.5f);
    LayoutModel.Key k = c.model().rows.get(0).keys.get(0);
    assertEquals("x", k.slots[0]);
    assertEquals(null, k.slots[4]);
    assertEquals("+", k.slots[8]);
    assertEquals(1.5f, k.width, 1e-6);
    assertEquals(0.5f, k.shift, 1e-6);
    assertTrue(c.undo());
    assertEquals("a", c.model().rows.get(0).keys.get(0).slots[0]);
    assertFalse(c.can_undo());
  }

  @Test
  public void splitRowMovesTheTailDown() throws Exception
  {
    EditorController c = new EditorController(EditorController.template("qwerty"));
    int before = c.model().rows.get(0).keys.size();
    c.split_row(0, 5);
    assertEquals(5, c.model().rows.get(0).keys.size());
    assertEquals(before - 5, c.model().rows.get(1).keys.size());
    assertEquals("y", c.model().rows.get(1).keys.get(0).slots[0]);
    try { c.split_row(0, 0); fail(); }
    catch (EditorController.EditException e) { assertTrue(e.getMessage().contains("after the first")); }
  }

  @Test
  public void copyAndPasteKeyAndSlot() throws Exception
  {
    EditorController c = new EditorController(EditorController.template("qwerty"));
    c.copy_key(0, 0);
    c.paste_key(0, 2);
    assertEquals("q", c.model().rows.get(0).keys.get(2).slots[0]);
    c.copy_slot(0, 1, 0); // "w"
    c.paste_slot(1, 0, 0);
    assertEquals("w", c.model().rows.get(1).keys.get(0).slots[0]);
    c.paste_slot(1, 0, 3);
    assertEquals("w", c.model().rows.get(1).keys.get(0).slots[3]);
    assertTrue(c.undo());
    assertEquals(null, c.model().rows.get(1).keys.get(0).slots[3]);
  }

  @Test
  public void copiedKeyIsIndependent() throws Exception
  {
    EditorController c = blank();
    c.copy_key(0, 0);
    c.paste_key(0, 0);
    c.set_key_fields(0, 0, slots("z"), null, null);
    c.undo();
    assertEquals("a", c.model().rows.get(0).keys.get(0).slots[0]);
  }

  @Test
  public void templatesAreValid()
  {
    assertTrue(LayoutValidator.validate(EditorController.template("blank")).isEmpty());
    assertTrue(LayoutValidator.validate(EditorController.template("qwerty")).isEmpty());
  }

  @Test
  public void exportRefusesInvalidLayouts() throws Exception
  {
    EditorController c = blank();
    c.set_layout("", "latin");
    try { EditorController.export_text(c.model(), "xml"); fail(); }
    catch (EditorController.EditException e) { assertTrue(e.getMessage().contains("name")); }
  }

  @Test
  public void exportThenImportInBothFormats() throws Exception
  {
    LayoutModel q = EditorController.template("qwerty");
    LayoutModel fromXml = EditorController.parse(EditorController.export_text(q, "xml"));
    LayoutModel fromJson = EditorController.parse(EditorController.export_text(q, "json"));
    assertTrue(q.same_as(fromXml));
    assertTrue(q.same_as(fromJson));
  }

  @Test
  public void importIsUndoable() throws Exception
  {
    EditorController c = blank();
    assertTrue(c.replace(EditorController.template("qwerty")));
    assertEquals("QWERTY", c.model().name);
    assertTrue(c.undo());
    assertEquals("Custom", c.model().name);
  }

  @Test
  public void setRowRejectsNonPositiveScale() throws Exception
  {
    EditorController c = blank();
    try { c.set_row(0, 0f, null, null); fail(); }
    catch (EditorController.EditException e) { assertTrue(e.getMessage().contains("greater than 0")); }
    c.set_row(0, 0.8f, null, null);
    assertEquals(0.8f, c.model().rows.get(0).scale, 1e-6);
  }
}
