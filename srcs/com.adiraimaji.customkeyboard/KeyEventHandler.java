package com.adiraimaji.customkeyboard;

import android.annotation.SuppressLint;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import java.util.Iterator;
import com.adiraimaji.customkeyboard.suggestions.ComposingController;
import com.adiraimaji.customkeyboard.suggestions.InputGate;
import com.adiraimaji.customkeyboard.suggestions.Suggestions;
import com.adiraimaji.customkeyboard.suggestions.WordUtil;

import android.content.Context;

public final class KeyEventHandler
        implements Config.IKeyEventHandler,
        ClipboardHistoryService.ClipboardPasteCallback,
        CurrentlyTypedWord.Callback
{
  IReceiver _recv;
  Autocapitalisation _autocap;
  Suggestions _suggestions;
  CurrentlyTypedWord _typedword;
  /** The word being typed, held in the editor's composing region while the
   gatekeeper ([InputGate]) allows it. */
  final ComposingController _composing = new ComposingController();

  /** Keeps CurrentlyTypedWord in sync with the edits KeymapEngine makes,
   so suggestions are queried against the actual (e.g. Tamil) text on
   screen rather than the raw Latin keys typed. */
  private final KeymapEngine.WordTrackerCallback _typedword_tracker =
          new KeymapEngine.WordTrackerCallback()
          {
            public void remove_surrounding_text(int before, int after)
            {
              _typedword.remove_surrounding_text(before, after);
            }
            public void typed(String text)
            {
              _typedword.typed(text);
            }
          };
  /** State of the system modifiers. It is updated whether a modifier is down
   or up and a corresponding key event is sent. */
  Pointers.Modifiers _mods;
  /** Consistent with [_mods]. This is a mutable state rather than computed
   from [_mods] to ensure that the meta state is correct while up and down
   events are sent for the modifier keys. */
  int _meta_state = 0;
  /** Whether to force sending arrow keys to move the cursor when
   [setSelection] could be used instead. */
  boolean _move_cursor_force_fallback = false;
  /** Whether the space bar automatically enters the best suggestion. */
  boolean _space_bar_auto_complete = false;
  /** Whether a space follows a suggestion entered from the candidates view. */
  boolean _space_after_suggestion = true;
  /** The last replacement was an automatic correction, as opposed to a
   suggestion chosen by the user. Undoing it teaches the original word. */
  boolean _last_replacement_was_autocorrect = false;
  /** Remember the action that was handled. This is used by autocorrect. */
  LastAction _last_action = null;
  LastAction _next_last_action = null;
  /** The last suggestion tapped in the bar was followed by a space that the
   keyboard added. Typing punctuation next swallows that space. */
  boolean _auto_space_pending = false;
  /** Words (lower case) whose autocorrection was undone with backspace in
   this field. They are not corrected again, even when learning is off. */
  final java.util.Set<String> _rejected_words = new java.util.HashSet<String>();

  /** Whether the key currently pressed was produced by a directional swipe
   (nw/n/ne/e/se/s/sw/w) rather than a plain tap on the key's center
   (c/C). Set from key_down()'s isSwipe flag and consumed by key_up()
   when the text is actually committed, to decide whether keymap
   transliteration should apply. */
  boolean _last_key_is_swipe = false;

  /** Provides the live InputConnection at Tasker-result-application
   time (which may be after a multi-second delay), rather than
   reusing a possibly-stale one captured when the trigger fired. */
  private final TaskerTriggerEngine.InputConnectionProvider _tasker_conn_provider =
          new TaskerTriggerEngine.InputConnectionProvider()
          {
            public InputConnection get() { return _recv.getCurrentInputConnection(); }
          };

  public KeyEventHandler(IReceiver recv, Suggestions sg)
  {
    _recv = recv;
    Handler handler = recv.getHandler();
    _autocap = new Autocapitalisation(handler,
            this.new Autocapitalisation_callback());
    _mods = Pointers.Modifiers.EMPTY;
    _suggestions = sg;
    _typedword = new CurrentlyTypedWord(handler, this);
  }

  /** Editing just started. */
  /** Editing just started. */
  public void started(Config conf)
  {
    InputConnection ic = _recv.getCurrentInputConnection();
    _autocap.started(conf, ic);
    _typedword.started(conf, ic);
    _suggestions.started();
    _move_cursor_force_fallback =
            conf.editor_config.should_move_cursor_force_fallback;
    _space_bar_auto_complete = conf.space_bar_auto_complete;
    _space_after_suggestion = conf.space_after_suggestion;
    _last_replacement_was_autocorrect = false;
    _last_action = null;
    _auto_space_pending = false;
    last_replaced_word = null;
    _rejected_words.clear();
    // The previous editor (and its composing region) is gone.
    _composing.forget();
    KeymapEngine.get().reset();
    // Not TaskerTriggerEngine.reset(): this is a genuine field/app
    // focus change, so any Tasker call still in flight from whatever
    // field was previously focused must be invalidated (see
    // [TaskerTriggerEngine.new_field_started]) - otherwise its result
    // can land in this newly-focused field instead.
    TaskerTriggerEngine.get().new_field_started();
  }

  public void selection_updated(int oldSelStart, int newSelStart, int newSelEnd)
  {
    _autocap.selection_updated(oldSelStart, newSelStart);
    _typedword.selection_updated(oldSelStart, newSelStart, newSelEnd);
    check_composing_in_sync();
    boolean keymap_self = KeymapEngine.get().consume_self_edit();
    boolean tasker_self = TaskerTriggerEngine.get().consume_self_edit();
    if (!keymap_self)
      KeymapEngine.get().reset();
    if (!tasker_self)
      TaskerTriggerEngine.get().reset();
  }

  /** A key is being pressed. There will not necessarily be a corresponding
   [key_up] event. */
  @Override
  public void key_down(KeyValue key, boolean isSwipe)
  {
    if (key == null)
      return;
    _last_key_is_swipe = isSwipe;
    // Stop auto capitalisation when pressing some keys
    switch (key.getKind())
    {
      case Modifier:
        switch (key.getModifier())
        {
          case CTRL:
          case ALT:
          case META:
            _autocap.stop();
            break;
        }
        break;
      case Compose_pending:
        _autocap.stop();
        break;
      case Slider:
        handle_slider(key.getSlider(), key.getSliderRepeat(), true);
        break;
      default: break;
    }
  }

  /** A key has been released. */
  @Override
  public void key_up(KeyValue key, Pointers.Modifiers mods)
  {
    if (key == null)
      return;
    _next_last_action = LastAction.OTHER;
    Pointers.Modifiers old_mods = _mods;
    update_meta_state(mods);
    // Only keys that type text and the editing keys that cooperate with the
    // composing region keep it alive; anything else (arrows, tab, enter,
    // function keys, sliders, macros, layout switches...) makes it permanent
    // before it runs.
    if (!keeps_composing(key))
      end_word_for_control_key(key);
    if (!is_text_key(key))
      _auto_space_pending = false;
    switch (key.getKind())
    {
      case Char: send_text(String.valueOf(key.getChar()), _last_key_is_swipe); break;
      case String: send_text(key.getString(), _last_key_is_swipe); break;
      case Event: _recv.handle_event_key(key.getEvent()); break;
      case Keyevent: send_key_down_up_checking_expand(key.getKeyevent()); break;
      case Modifier: break;
      case Editing: handle_editing_key(key.getEditing()); break;
      case Compose_pending: _recv.set_compose_pending(true); break;
      case Slider: handle_slider(key.getSlider(), key.getSliderRepeat(), false); break;
      case Macro: evaluate_macro(key.getMacro()); break;
      case Stateful: handle_stateful(key.getStateful()); break;
    }
    update_meta_state(old_mods);
    _last_action = _next_last_action;
  }

  @Override
  public void mods_changed(Pointers.Modifiers mods)
  {
    update_meta_state(mods);
  }

  @Override
  public void suggestion_entered(String text)
  {
    if (text == null || text.length() == 0)
      return;
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    String old = _typedword.get();
    int cur_rel = _typedword.cursor_relative();
    boolean at_end = cur_rel == 0 && !_typedword.is_selection_not_empty();
    boolean word_like = WordUtil.is_word_char(text.codePointAt(0));
    // Like other keyboards, add a space after a word picked in the bar.
    boolean add_space = _space_after_suggestion && word_like && at_end
      && !Character.isWhitespace(text.charAt(text.length() - 1));
    String final_text = add_space ? text + " " : text;
    String prev = (word_like && at_end) ? word_before(old.length()) : null;
    if (at_end && _composing.active() && _composing.text().equals(old))
    {
      // Swap the composing word for the suggestion in a single edit.
      _composing.replace_and_commit(conn, text, add_space ? " " : "");
      _typedword.remove_surrounding_text(old.length(), 0);
      _typedword.typed(final_text);
    }
    else
    {
      _composing.finish(conn);
      replace_surrounding_text(old.length() + cur_rel, -cur_rel, final_text);
    }
    remember_replacement(old, final_text, false);
    _auto_space_pending = add_space;
    _next_last_action = LastAction.SUGGESTION_ENTERED;
    // Tapping in the bar is not a key press: [key_up] will not update this.
    _last_action = LastAction.SUGGESTION_ENTERED;
    if (word_like && at_end)
    {
      String done = text.trim();
      if (done.equals(old))
        _suggestions.keep_word(done); // The literal word was picked.
      _suggestions.word_finished(done, prev);
    }
  }

  /** The word before the cursor, ignoring the last [skip] chars (the word
   being completed). [null] at the start of a sentence. */
  String word_before(int skip)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return null;
    CharSequence t = conn.getTextBeforeCursor(skip + 60, 0);
    if (t == null || t.length() < skip)
      return null;
    return WordUtil.previous_word(t.subSequence(0, t.length() - skip));
  }

  /** Called before a separator [c] is committed. Expands text shortcuts,
   applies autocorrect and learns the finished word. Returns [true] when
   [c] was committed here as part of a replacement; otherwise the caller
   commits [c] and the composing region has been closed. */
  boolean handle_word_break(InputConnection conn, char c)
  {
    if (!_suggestions.is_enabled() || _typedword.is_selection_not_empty()
        || _typedword.cursor_relative() != 0)
    {
      _composing.finish(conn);
      return false;
    }
    String w = _typedword.get();
    if (w.length() == 0)
    {
      _composing.finish(conn);
      return false;
    }
    boolean composing = _composing.active() && _composing.text().equals(w);
    if (_composing.active() && !composing)
      _composing.finish(conn); // Out of sync, do not trust it.
    String prev = word_before(w.length());
    String replacement = null;
    boolean snippet = false;
    // Text rewriting is skipped while a keymap transliterates typed text,
    // as the typed word then is not what the user sees being composed, and
    // while a system modifier is held.
    if (!KeymapEngine.get().is_active()
        && !InputGate.system_modifier_active(_meta_state))
    {
      replacement = _suggestions.snippet_for(w);
      snippet = replacement != null;
      if (!snippet && !_rejected_words.contains(w.toLowerCase(java.util.Locale.ROOT)))
        replacement = _suggestions.autocorrection_for(w);
    }
    if (!snippet)
      _suggestions.word_finished((replacement != null) ? replacement : w, prev);
    if (replacement == null || replacement.equals(w))
    {
      _composing.finish(conn);
      return false;
    }
    String text = replacement + c;
    if (composing)
    {
      _composing.replace_and_commit(conn, replacement, String.valueOf(c));
      _typedword.remove_surrounding_text(w.length(), 0);
      _typedword.typed(text);
    }
    else
      replace_surrounding_text(w.length(), 0, text);
    remember_replacement(w, text, !snippet);
    _next_last_action = LastAction.SUGGESTION_ENTERED;
    _auto_space_pending = false;
    return true;
  }

  /** Remember a replacement so that backspace can undo it. [raw] is what the
   user had typed, [applied] is what is now before the cursor. */
  void remember_replacement(String raw, String applied, boolean autocorrect)
  {
    last_replaced_word = raw;
    last_replacement_word_len = applied.length();
    last_applied_text = applied;
    _last_replacement_was_autocorrect = autocorrect;
  }

  @Override
  public void paste_from_clipboard_pane(String content)
  {
    send_text(content);
  }

  @Override
  public void currently_typed_word(String word)
  {
    if (word.length() == 0)
      refresh_context_word();
    _suggestions.currently_typed_word(word);
  }

  public void dictionary_changed()
  {
    // Refresh the suggestions immediately after dictionary changed.
    String w = _typedword.get();
    if (w.length() == 0)
      refresh_context_word();
    _suggestions.currently_typed_word(w);
  }

  /** Nothing is being typed: remember the word before the cursor so the
   suggestions can predict the next one. */
  void refresh_context_word()
  {
    _suggestions.set_context_word(_typedword.is_selection_not_empty()
        ? null : word_before(0));
  }

  /** Update [_mods] to be consistent with the [mods], sending key events if
   needed. */
  void update_meta_state(Pointers.Modifiers mods)
  {
    // Released modifiers
    Iterator<KeyValue> it = _mods.diff(mods);
    while (it.hasNext())
      sendMetaKeyForModifier(it.next(), false);
    // Activated modifiers
    it = mods.diff(_mods);
    while (it.hasNext())
      sendMetaKeyForModifier(it.next(), true);
    _mods = mods;
  }

  // private void handleDelKey(int before, int after)
  // {
  //  CharSequence selection = getCurrentInputConnection().getSelectedText(0);

  //  if (selection != null && selection.length() > 0)
  //  getCurrentInputConnection().commitText("", 1);
  //  else
  //  getCurrentInputConnection().deleteSurroundingText(before, after);
  // }

  void sendMetaKey(int eventCode, int meta_flags, boolean down)
  {
    if (down)
    {
      _meta_state = _meta_state | meta_flags;
      send_keyevent(KeyEvent.ACTION_DOWN, eventCode, _meta_state);
    }
    else
    {
      send_keyevent(KeyEvent.ACTION_UP, eventCode, _meta_state);
      _meta_state = _meta_state & ~meta_flags;
    }
  }

  void sendMetaKeyForModifier(KeyValue kv, boolean down)
  {
    switch (kv.getKind())
    {
      case Modifier:
        switch (kv.getModifier())
        {
          case CTRL:
            if (down) finish_composing();
            sendMetaKey(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.META_CTRL_LEFT_ON | KeyEvent.META_CTRL_ON, down);
            break;
          case ALT:
            if (down) finish_composing();
            sendMetaKey(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_LEFT_ON | KeyEvent.META_ALT_ON, down);
            break;
          case SHIFT:
            sendMetaKey(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_LEFT_ON | KeyEvent.META_SHIFT_ON, down);
            break;
          case META:
            if (down) finish_composing();
            sendMetaKey(KeyEvent.KEYCODE_META_LEFT, KeyEvent.META_META_LEFT_ON | KeyEvent.META_META_ON, down);
            break;
          default:
            break;
        }
        break;
    }
  }

  /** Same as [send_key_down_up], but also gives the expand-pattern
   engine a chance to see the result. KEYCODE_ENTER (and its numpad
   twin) commonly commit a literal "\n" straight into the field, the
   same as any other committed character - but unlike characters
   typed via [send_text], key events dispatched through
   [send_key_down_up] never run through that per-character loop, so
   an "amck_patterns" entry configured with suffix "\n" would
   otherwise never get a chance to fire on Enter.

   [conn.sendKeyEvent] only *injects* the key event - unlike
   [commitText], which edits the field synchronously from the IME's
   point of view, the actual insertion of "\n" happens on the target
   app's side (its own key listener reacting to the event), which is
   NOT guaranteed to have already happened by the time this method
   returns. Calling [check_expand_patterns] immediately here would
   frequently read the field's text from just before the newline
   landed - a real race, not a hypothetical one, and the reason a
   suffix of "\n" could look for the pattern one character short of
   where the app's field will very shortly settle. Posting the check
   instead of calling it inline defers it to the next iteration of
   the main loop, by which point the injected key event has been
   dispatched and applied. */
  void send_key_down_up_checking_expand(int keyCode)
  {
    send_key_down_up(keyCode);
    if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
    {
      final Context ctx = _recv.getContext();
      new Handler(Looper.getMainLooper()).post(new Runnable()
      {
        public void run()
        {
          InputConnection conn = _recv.getCurrentInputConnection();
          if (conn != null)
            TaskerTriggerEngine.get().check_expand_patterns(ctx, conn,
                    _typedword_tracker, _tasker_conn_provider);
        }
      });
    }
  }

  void send_key_down_up(int keyCode)
  {
    send_key_down_up(keyCode, _meta_state);
  }

  /** Ignores currently pressed system modifiers. */
  void send_key_down_up(int keyCode, int metaState)
  {
    send_keyevent(KeyEvent.ACTION_DOWN, keyCode, metaState);
    send_keyevent(KeyEvent.ACTION_UP, keyCode, metaState);
  }

  void send_keyevent(int eventAction, int eventCode, int metaState)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    conn.sendKeyEvent(new KeyEvent(1, 1, eventAction, eventCode, 0,
            metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
    if (eventAction == KeyEvent.ACTION_UP)
    {
      _autocap.event_sent(eventCode, metaState);
      _typedword.event_sent(eventCode, metaState);
    }
  }

  void send_text(String text)
  {
    send_text(text, false);
  }

  void send_text(String text, boolean is_swipe)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    _autocap.typed(text);

    for (int i = 0; i < text.length(); i++)
    {
      char c = text.charAt(i);
      boolean auto_space = _auto_space_pending;
      _auto_space_pending = false;
      // Gatekeeper: whatever stops composing (modifier, selection, keymap,
      // Tasker...) makes the word typed so far permanent right now.
      if (!composing_allowed())
        _composing.finish(conn);
      if (TaskerTriggerEngine.get().handle_char(_recv.getContext(), conn, c,
              _typedword_tracker, _tasker_conn_provider))
      {
        TaskerTriggerEngine.get().check_expand_patterns(_recv.getContext(), conn,
                _typedword_tracker, _tasker_conn_provider);
        continue;
      }

      if (WordUtil.is_separator(c))
      {
        if (auto_space)
          swallow_auto_space(conn, c);
        if (handle_word_break(conn, c))
        {
          TaskerTriggerEngine.get().check_expand_patterns(_recv.getContext(), conn,
                  _typedword_tracker, _tasker_conn_provider);
          continue;
        }
      }

      String s = String.valueOf(c);
      if (composing_allowed() && is_composable(c))
      {
        _composing.append(conn, s);
        _typedword.typed(s);
        continue;
      }
      _composing.finish(conn);
      if (!KeymapEngine.get().process(conn, s, _typedword_tracker, is_swipe))
      {
        conn.commitText(s, 1);
        _typedword.typed(s);
      }
      TaskerTriggerEngine.get().check_expand_patterns(_recv.getContext(), conn,
              _typedword_tracker, _tasker_conn_provider);
    }
  }

  // --- Composing text and the gatekeeper ------------------------------------

  /** Whether typed letters may be held in the composing region right now.
   Static rules come from the editor ([InputGate.for_editor]); the dynamic
   ones are checked here. */
  boolean composing_allowed()
  {
    return _suggestions.gate().composing
      && Config.globalConfig().suggestions_enabled
      && !KeymapEngine.get().is_active()
      && !TaskerTriggerEngine.get().is_intercepting()
      && !InputGate.system_modifier_active(_meta_state)
      && !_typedword.is_selection_not_empty()
      && _typedword.cursor_relative() == 0;
  }

  /** Whether [c] extends the composing word. Digits, numbers and anything
   outside the BMP are committed as plain text. */
  boolean is_composable(char c)
  {
    if (!WordUtil.is_word_char(c) || Character.isSurrogate(c)
        || Character.isDigit(c))
      return false;
    String w = _typedword.get();
    // The composing region must always be exactly the word before the
    // cursor: do not start composing in the middle of a word that was
    // already in the field.
    if (w.length() > 0
        && !(_composing.active() && _composing.text().equals(w)))
      return false;
    return !InputGate.is_non_textual_word(w + c);
  }

  /** Whether [key] leaves the composing word alone. */
  static boolean keeps_composing(KeyValue key)
  {
    switch (key.getKind())
    {
      case Char:
      case String:
      case Modifier:
      case Stateful:
        return true;
      case Editing:
        return key.getEditing() == KeyValue.Editing.SPACE_BAR
          || key.getEditing() == KeyValue.Editing.BACKSPACE;
      default:
        return false;
    }
  }

  static boolean is_text_key(KeyValue key)
  {
    switch (key.getKind())
    {
      case Char:
      case String:
        return true;
      case Editing:
        return key.getEditing() == KeyValue.Editing.SPACE_BAR;
      default:
        return false;
    }
  }

  /** A key that is not text is about to run. The composing word becomes
   permanent and, for the Enter key, it is learned like any finished word. */
  void end_word_for_control_key(KeyValue key)
  {
    if (!_composing.active())
      return;
    if (key.getKind() == KeyValue.Kind.Keyevent
        && (key.getKeyevent() == KeyEvent.KEYCODE_ENTER
          || key.getKeyevent() == KeyEvent.KEYCODE_NUMPAD_ENTER)
        && _composing.text().equals(_typedword.get()))
    {
      String w = _typedword.get();
      _suggestions.word_finished(w, word_before(w.length()));
    }
    finish_composing();
  }

  void finish_composing()
  {
    _composing.finish(_recv.getCurrentInputConnection());
  }

  /** Called when the editor changes its selection: the composing region must
   still be the word before the cursor. */
  void check_composing_in_sync()
  {
    if (!_composing.active())
      return;
    if (_typedword.is_selection_not_empty()
        || _typedword.cursor_relative() != 0
        || !_typedword.get().equals(_composing.text()))
      finish_composing();
  }

  /** The input view is being hidden or the input connection is going away:
   keep what was typed. */
  public void finishing()
  {
    finish_composing();
    _auto_space_pending = false;
    last_replaced_word = null;
  }

  /** Punctuation typed right after a suggestion was tapped replaces the space
   that was added after it: "word" + "." rather than "word ." */
  void swallow_auto_space(InputConnection conn, char c)
  {
    if (".,!?;:)".indexOf(c) < 0)
      return;
    CharSequence before = conn.getTextBeforeCursor(1, 0);
    if (before == null || before.length() != 1 || before.charAt(0) != ' ')
      return;
    conn.deleteSurroundingText(1, 0);
    _typedword.remove_surrounding_text(1, 0);
  }

  void replace_surrounding_text(int remove_before, int remove_after,
                                String new_text)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    conn.beginBatchEdit();
    conn.deleteSurroundingText(remove_before, remove_after);
    conn.commitText(new_text, 1);
    _typedword.remove_surrounding_text(remove_before, remove_after);
    _typedword.typed(new_text);
    conn.endBatchEdit();
  }

  /** See {!InputConnection.performContextMenuAction}. */
  void send_context_menu_action(int id)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    conn.performContextMenuAction(id);
  }

  @SuppressLint("InlinedApi")
  void handle_editing_key(KeyValue.Editing ev)
  {
    switch (ev)
    {
      case COPY: if(_typedword.is_selection_not_empty()) send_context_menu_action(android.R.id.copy); break;
      case PASTE: send_context_menu_action(android.R.id.paste); break;
      case CUT: if(_typedword.is_selection_not_empty()) send_context_menu_action(android.R.id.cut); break;
      case SELECT_ALL: send_context_menu_action(android.R.id.selectAll); break;
      case SHARE: send_context_menu_action(android.R.id.shareText); break;
      case PASTE_PLAIN: send_context_menu_action(android.R.id.pasteAsPlainText); break;
      case UNDO: send_context_menu_action(android.R.id.undo); break;
      case REDO: send_context_menu_action(android.R.id.redo); break;
      case REPLACE: send_context_menu_action(android.R.id.replaceText); break;
      case ASSIST: send_context_menu_action(android.R.id.textAssist); break;
      case AUTOFILL: send_context_menu_action(android.R.id.autofill); break;
      case DELETE_WORD: send_key_down_up(KeyEvent.KEYCODE_DEL, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON); break;
      case FORWARD_DELETE_WORD: send_key_down_up(KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON); break;
      case SELECTION_CANCEL: cancel_selection(); break;
      case SPACE_BAR: handle_space_bar(); break;
      case BACKSPACE: handle_backspace(); break;
    }
  }

  static ExtractedTextRequest _move_cursor_req = null;

  /** Query the cursor position. The extracted text is empty. Returns [null] if
   the editor doesn't support this operation. */
  ExtractedText get_cursor_pos(InputConnection conn)
  {
    if (_move_cursor_req == null)
    {
      _move_cursor_req = new ExtractedTextRequest();
      _move_cursor_req.hintMaxChars = 0;
    }
    return conn.getExtractedText(_move_cursor_req, 0);
  }

  /** [r] might be negative, in which case the direction is reversed. */
  void handle_slider(KeyValue.Slider s, int r, boolean key_down)
  {
    switch (s)
    {
      case Cursor_left: move_cursor(-r); break;
      case Cursor_right: move_cursor(r); break;
      case Cursor_up: move_cursor_vertical(-r); break;
      case Cursor_down: move_cursor_vertical(r); break;
      case Selection_cursor_left: move_cursor_sel(r, true, key_down); break;
      case Selection_cursor_right: move_cursor_sel(r, false, key_down); break;
    }
  }

  void handle_stateful(KeyValue.Stateful st)
  {
    switch (st)
    {
      case Complete_first:
      case Complete_second:
      case Complete_third:
      case Complete_emoji:
        suggestion_entered(st.toString());
        break;
    }
  }

  /** Move the cursor right or left, if possible without sending key events.
   Unlike arrow keys, the selection is not removed even if shift is not on.
   Falls back to sending arrow keys events if the editor do not support
   moving the cursor or a modifier other than shift is pressed. */
  void move_cursor(int d)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    ExtractedText et = get_cursor_pos(conn);
    if (et != null && can_set_selection(conn))
    {
      int sel_start = et.selectionStart;
      int sel_end = et.selectionEnd;
      // Continue expanding the selection even if shift is not pressed
      if (sel_end != sel_start)
      {
        sel_end += d;
        if (sel_end == sel_start) // Avoid making the selection empty
          sel_end += d;
      }
      else
      {
        sel_end += d;
        // Leave 'sel_start' where it is if shift is pressed
        if ((_meta_state & KeyEvent.META_SHIFT_ON) == 0)
          sel_start = sel_end;
      }
      if (conn.setSelection(sel_start, sel_end))
        return; // Fallback to sending key events if [setSelection] failed
    }
    move_cursor_fallback(d);
  }

  /** Move one of the two side of a selection. If [sel_left] is true, the left
   position is moved, otherwise the right position is moved. */
  void move_cursor_sel(int d, boolean sel_left, boolean key_down)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    ExtractedText et = get_cursor_pos(conn);
    if (et != null && can_set_selection(conn))
    {
      int sel_start = et.selectionStart;
      int sel_end = et.selectionEnd;
      // Reorder the selection when the slider has just been pressed. The
      // selection might have been reversed if one end crossed the other end
      // with a previous slider.
      if (key_down && sel_start > sel_end)
      {
        sel_start = et.selectionEnd;
        sel_end = et.selectionStart;
      }
      do
      {
        if (sel_left)
          sel_start += d;
        else
          sel_end += d;
        // Move the cursor twice if moving it once would make the selection
        // empty and stop selection mode.
      } while (sel_start == sel_end);
      if (conn.setSelection(sel_start, sel_end))
        return; // Fallback to sending key events if [setSelection] failed
    }
    move_cursor_fallback(d);
  }

  /** Returns whether the selection can be set using [conn.setSelection()].
   This can happen on Termux or when system modifiers are activated for
   example. */
  boolean can_set_selection(InputConnection conn)
  {
    final int system_mods =
            KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON;
    return !_move_cursor_force_fallback && (_meta_state & system_mods) == 0;
  }

  void move_cursor_fallback(int d)
  {
    if (d < 0)
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_LEFT, -d);
    else
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_RIGHT, d);
  }

  /** Move the cursor up and down. This sends UP and DOWN key events that might
   make the focus exit the text box. */
  void move_cursor_vertical(int d)
  {
    if (d < 0)
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_UP, -d);
    else
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_DOWN, d);
  }

  void evaluate_macro(KeyValue[] keys)
  {
    if (keys.length == 0)
      return;
    // Ignore modifiers that are activated at the time the macro is evaluated
    mods_changed(Pointers.Modifiers.EMPTY);
    evaluate_macro_loop(keys, 0, Pointers.Modifiers.EMPTY, _autocap.pause());
  }

  /** Evaluate the macro asynchronously to make sure event are processed in the
   right order. */
  void evaluate_macro_loop(final KeyValue[] keys, int i, Pointers.Modifiers mods, final boolean autocap_paused)
  {
    boolean should_delay = false;
    KeyValue kv = KeyModifier.modify_no_modmap(keys[i], mods);
    if (kv != null)
    {
      if (kv.hasFlagsAny(KeyValue.FLAG_LATCH))
      {
        // Non-special latchable keys clear latched modifiers
        if (!kv.hasFlagsAny(KeyValue.FLAG_SPECIAL))
          mods = Pointers.Modifiers.EMPTY;
        mods = mods.with_extra_mod(kv);
      }
      else
      {
        key_down(kv, false);
        key_up(kv, mods);
        mods = Pointers.Modifiers.EMPTY;
      }
      should_delay = wait_after_macro_key(kv);
    }
    i++;
    if (i >= keys.length) // Stop looping
    {
      _autocap.unpause(autocap_paused);
    }
    else if (should_delay)
    {
      // Add a delay before sending the next key to avoid race conditions
      // causing keys to be handled in the wrong order. Notably, KeyEvent keys
      // handling is scheduled differently than the other edit functions.
      final int i_ = i;
      final Pointers.Modifiers mods_ = mods;
      _recv.getHandler().postDelayed(new Runnable() {
        public void run()
        {
          evaluate_macro_loop(keys, i_, mods_, autocap_paused);
        }
      }, 1000/30);
    }
    else
      evaluate_macro_loop(keys, i, mods, autocap_paused);
  }

  boolean wait_after_macro_key(KeyValue kv)
  {
    switch (kv.getKind())
    {
      case Keyevent:
      case Editing:
      case Event:
        return true;
      case Slider:
        return _move_cursor_force_fallback;
      default:
        return false;
    }
  }

  /** Repeat calls to [send_key_down_up]. */
  void send_key_down_up_repeat(int event_code, int repeat)
  {
    while (repeat-- > 0)
      send_key_down_up(event_code);
  }

  void cancel_selection()
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    ExtractedText et = get_cursor_pos(conn);
    if (et == null) return;
    final int curs = et.selectionStart;
    // Notify the receiver as Android's [onUpdateSelection] is not triggered.
    if (conn.setSelection(curs, curs))
      _recv.selection_state_changed(false);
  }

  /** The word that was replaced by a suggestion when the last action was to
   enter a suggestion (with the space bar or the candidates view) or [null]
   otherwise. */
  String last_replaced_word = null;
  /** What replaced [last_replaced_word] (including the space or separator
   that followed it). Backspace only undoes it while it is still right before
   the cursor. */
  String last_applied_text = null;
  /** Length of the text before the cursor that should be replaced by
   backspace. */
  int last_replacement_word_len = 0;

  /** The "space bar picks the best word" option. Plain autocorrect, which
   runs when a space is typed, is in [handle_word_break]. */
  void handle_space_bar()
  {
    String w = _typedword.get();
    if (_space_bar_auto_complete && w.length() > 0
            && _suggestions.count > 0
            && w.equals(_suggestions.result_word)
            && !_typedword.is_selection_not_empty()
            && _typedword.cursor_relative() == 0
            && _suggestions.gate().autocorrect
            && !InputGate.system_modifier_active(_meta_state)
            && !InputGate.is_non_textual_word(w))
      suggestion_entered(_suggestions.suggestions[0] + " ");
    else
      send_text(" ");
  }

  /** Whether the text before the cursor is still what the last replacement
   wrote. */
  boolean undo_still_applies(InputConnection conn)
  {
    if (last_replaced_word == null || last_applied_text == null)
      return false;
    CharSequence t = conn.getTextBeforeCursor(last_applied_text.length(), 0);
    return t != null && t.toString().equals(last_applied_text);
  }

  /** Undo the last autocorrect or suggestion, the last Tasker trigger
   replacement - see [TaskerTriggerEngine.try_undo_replacement] - or delete
   one character of the composing word before falling back to a normal
   backspace. */
  void handle_backspace()
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    if (_last_action == LastAction.SUGGESTION_ENTERED
            && undo_still_applies(conn))
    {
      String original = last_replaced_word;
      boolean was_autocorrect = _last_replacement_was_autocorrect;
      int applied_len = last_applied_text.length();
      conn.beginBatchEdit();
      conn.deleteSurroundingText(applied_len, 0);
      _typedword.remove_surrounding_text(applied_len, 0);
      boolean as_composing = original.length() > 0 && composing_allowed()
        && !InputGate.is_non_textual_word(original);
      if (as_composing)
        _composing.start_with(conn, original); // Keep editing the raw word.
      else if (original.length() > 0)
        conn.commitText(original, 1);
      conn.endBatchEdit();
      if (original.length() > 0)
        _typedword.typed(original);
      if (was_autocorrect)
      {
        _suggestions.keep_word(original); // The user wants this spelling.
        _rejected_words.add(original.toLowerCase(java.util.Locale.ROOT));
      }
      _last_replacement_was_autocorrect = false;
      last_replaced_word = null;
      last_applied_text = null;
      _auto_space_pending = false;
      return;
    }
    last_replaced_word = null;
    if (TaskerTriggerEngine.get().try_undo_replacement(conn, _typedword_tracker))
    {
      // Handled: the just-committed Tasker replacement was swapped
      // back for the original trigger+keyword text. Don't also send
      // a literal KEYCODE_DEL.
    }
    else if (_composing.active() && composing_allowed()
            && _composing.text().equals(_typedword.get()))
    {
      int removed = _composing.backspace(conn);
      _typedword.remove_surrounding_text(removed, 0);
      _autocap.event_sent(KeyEvent.KEYCODE_DEL, 0);
    }
    else
    {
      _composing.finish(conn);
      TaskerTriggerEngine.get().handle_backspace(conn);
      send_key_down_up(KeyEvent.KEYCODE_DEL);
      TaskerTriggerEngine.get().check_expand_patterns(_recv.getContext(),
              conn, _typedword_tracker, _tasker_conn_provider);
    }
  }

  public static interface IReceiver extends Suggestions.Callback
  {
    public void handle_event_key(KeyValue.Event ev);
    public void set_shift_state(boolean state, boolean lock);
    public void set_compose_pending(boolean pending);
    public void selection_state_changed(boolean selection_is_ongoing);
    public InputConnection getCurrentInputConnection();
    public Handler getHandler();
    public Context getContext();
  }

  class Autocapitalisation_callback implements Autocapitalisation.Callback
  {
    @Override
    public void update_shift_state(boolean should_enable, boolean should_disable)
    {
      if (should_enable)
        _recv.set_shift_state(true, false);
      else if (should_disable)
        _recv.set_shift_state(false, false);
    }
  }

  public static enum LastAction
  {
    SUGGESTION_ENTERED,
    OTHER
  }
}