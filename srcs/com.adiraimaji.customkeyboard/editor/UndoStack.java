package com.adiraimaji.customkeyboard.editor;

import java.util.ArrayList;
import java.util.List;

/** Undo and redo for the layout editor. Each entry is a deep copy of the
    whole layout, so an edit can never change an earlier snapshot. The stack
    is capped so that long sessions stay within memory. */
public final class UndoStack
{
  public static final int MAX = 100;

  private final List<LayoutModel> _undo = new ArrayList<LayoutModel>();
  private final List<LayoutModel> _redo = new ArrayList<LayoutModel>();
  private LayoutModel _current;

  public UndoStack(LayoutModel initial)
  {
    _current = initial.copy();
  }

  /** The layout the editor is showing. Callers must not mutate it directly
      without calling [commit]. */
  public LayoutModel current()
  {
    return _current;
  }

  /** Record [edited] as the new state. Does nothing when it equals the
      current state. Clears the redo history. */
  public boolean commit(LayoutModel edited)
  {
    if (_current.same_as(edited))
      return false;
    _undo.add(_current);
    if (_undo.size() > MAX)
      _undo.remove(0);
    _redo.clear();
    _current = edited.copy();
    return true;
  }

  public boolean can_undo() { return !_undo.isEmpty(); }

  public boolean can_redo() { return !_redo.isEmpty(); }

  /** Step back. Returns the layout to show, or [null] when there is nothing
      to undo. Returns a copy: the stack keeps its own snapshots. */
  public LayoutModel undo()
  {
    if (_undo.isEmpty()) return null;
    _redo.add(_current);
    _current = _undo.remove(_undo.size() - 1);
    return _current.copy();
  }

  public LayoutModel redo()
  {
    if (_redo.isEmpty()) return null;
    _undo.add(_current);
    _current = _redo.remove(_redo.size() - 1);
    return _current.copy();
  }

  /** Forget the history but keep the current state, e.g. after saving. */
  public void mark_saved()
  {
    _undo.clear();
    _redo.clear();
  }
}
