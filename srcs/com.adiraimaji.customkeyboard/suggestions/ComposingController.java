package com.adiraimaji.customkeyboard.suggestions;

import android.view.inputmethod.InputConnection;

/** Owns the composing region of the editor: the word being typed, shown
    underlined by the editor and replaced atomically by a suggestion or an
    autocorrection.

    Invariant: when [active()] is true, the editor's composing region holds
    exactly [text()] and the cursor is at its end. Anything that could break
    that (cursor moved by the user, a key that is not text, a modifier, a
    selection) must go through [finish], which turns the region into normal
    text. */
public final class ComposingController
{
  private final StringBuilder _text = new StringBuilder();

  public boolean active() { return _text.length() > 0; }

  public String text() { return _text.toString(); }

  public int length() { return _text.length(); }

  /** Append typed word characters to the composing region. */
  public void append(InputConnection conn, String s)
  {
    _text.append(s);
    conn.setComposingText(_text, 1);
  }

  /** Remove the last character. Returns the number of chars removed, [0]
      when there is nothing to remove. Ends the region when it becomes
      empty. */
  public int backspace(InputConnection conn)
  {
    int n = _text.length();
    if (n == 0)
      return 0;
    int cut = Character.charCount(Character.codePointBefore(_text, n));
    _text.setLength(n - cut);
    if (_text.length() == 0)
    {
      // Replace by the empty string, which removes the text and the region.
      conn.setComposingText("", 1);
    }
    else
      conn.setComposingText(_text, 1);
    return cut;
  }

  /** Make the composing text permanent. */
  public void finish(InputConnection conn)
  {
    if (_text.length() == 0)
      return;
    _text.setLength(0);
    if (conn != null)
      conn.finishComposingText();
  }

  /** Replace the composing text by [replacement] and commit it, followed by
      [after] (a separator or a space, might be empty). Everything happens in
      one batch so the editor never shows an intermediate state. */
  public void replace_and_commit(InputConnection conn, String replacement,
      String after)
  {
    _text.setLength(0);
    conn.beginBatchEdit();
    // [commitText] replaces the composing region when there is one.
    conn.commitText(replacement + after, 1);
    conn.endBatchEdit();
  }

  /** Put [word] in the composing region, as if it had just been typed. Used
      after an undo so the user continues editing the raw word. */
  public void start_with(InputConnection conn, String word)
  {
    _text.setLength(0);
    _text.append(word);
    if (word.length() > 0)
      conn.setComposingText(_text, 1);
  }

  /** The editor dropped the region or the cursor left it. */
  public void forget()
  {
    _text.setLength(0);
  }
}
