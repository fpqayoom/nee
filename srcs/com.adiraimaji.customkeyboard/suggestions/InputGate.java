package com.adiraimaji.customkeyboard.suggestions;

import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;

/** Gatekeeper deciding when the text pipeline (composing text, suggestions
    and autocorrect) must stay out of the way.

    Two kinds of rules:
    - Static rules depend on the editor ([for_editor]): password, URI, e-mail,
      numeric fields, [TYPE_NULL] terminals and
      [TYPE_TEXT_FLAG_NO_SUGGESTIONS].
    - Dynamic rules depend on what is being typed right now: system
      modifiers (Ctrl, Alt, Meta), non-text control keys and words that
      contain digits. */
public final class InputGate
{
  /** Suggestions may be shown. */
  public final boolean suggestions;
  /** Typed words may be held as composing text. */
  public final boolean composing;
  /** Autocorrect may replace words. */
  public final boolean autocorrect;
  /** Words may be learned. */
  public final boolean learning;

  /** Everything is off. */
  public static final InputGate CLOSED =
    new InputGate(false, false, false, false);

  InputGate(boolean s, boolean c, boolean a, boolean l)
  {
    suggestions = s;
    composing = c;
    autocorrect = a;
    learning = l;
  }

  /** Static rules for the editor described by [info]. */
  public static InputGate for_editor(EditorInfo info)
  {
    int cls = info.inputType & InputType.TYPE_MASK_CLASS;
    int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
    int flags = info.inputType & InputType.TYPE_MASK_FLAGS;
    // Numbers, phone numbers, dates and [TYPE_NULL] (terminals) never get
    // text assistance.
    if (cls != InputType.TYPE_CLASS_TEXT)
      return CLOSED;
    switch (variation)
    {
      case InputType.TYPE_TEXT_VARIATION_PASSWORD:
      case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
      case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
        return CLOSED;
      case InputType.TYPE_TEXT_VARIATION_URI:
      case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
      case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
      case InputType.TYPE_TEXT_VARIATION_FILTER:
        // Words may be suggested but nothing is rewritten and nothing is
        // learned: composing text is unreliable in address bars and search
        // filters and autocorrect would mangle addresses.
        return new InputGate(true, false, false, false);
      case InputType.TYPE_TEXT_VARIATION_PERSON_NAME:
        return new InputGate(true, true, false, true);
      default:
        break;
    }
    if ((flags & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0)
      return CLOSED;
    boolean learn = (info.imeOptions & 0x1000000 /* NO_PERSONALIZED_LEARNING */) == 0;
    return new InputGate(true, true, true, learn);
  }

  /** Whether a system modifier is held. [meta_state] is a combination of
      [KeyEvent.META_*] flags. */
  public static boolean system_modifier_active(int meta_state)
  {
    return (meta_state & (KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON
          | KeyEvent.META_META_ON)) != 0;
  }

  /** A word that may not be rewritten: it has a digit or no letter at all
      (a number, a version, a code). */
  public static boolean is_non_textual_word(String w)
  {
    return w.length() == 0 || WordUtil.has_digit(w) || !WordUtil.has_letter(w);
  }
}
