package com.adiraimaji.customkeyboard.editor;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** The special tokens a key slot may hold, as used by the existing layouts:
    modifiers, navigation, editing keys and "loc" layout switches. A slot is
    either one of these tokens or literal text (a letter, a symbol).

    The editor offers these in a picker so that the user does not have to
    remember the spelling. Validation accepts any literal text plus any of
    these tokens. */
public final class LayoutTokens
{
  /** Modifiers and special keys. */
  public static final String[] SPECIAL = {
    "shift", "ctrl", "alt", "meta", "fn", "tab", "esc", "delete", "backspace",
    "enter", "up", "down", "left", "right", "home", "end", "pgup", "pgdn",
    "capslock", "space", "insert", "compose", "change_method", "config",
    "ldo", "rdo", "removesuggestions"
  };

  /** Key kinds used as "loc &lt;name&gt;" to switch layout. The editor writes
      them with the "loc " prefix. */
  public static final String LOC_PREFIX = "loc ";
  public static final String[] LOC_TARGETS = {
    "tab", "esc", "capslock", "shift", "delete", "backspace", "enter",
    "space", "fn", "emoji", "kaomoji", "number", "symbols"
  };

  private static final Set<String> SPECIAL_SET =
    Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(SPECIAL)));

  private LayoutTokens() {}

  /** Whether [s] is a special token (without the "loc " prefix). */
  public static boolean is_special(String s)
  {
    return SPECIAL_SET.contains(s);
  }

  /** Whether [s] is a "loc" token. Accepts "loc X" with X in LOC_TARGETS and
      also "loc X Y" style multi-flag tokens used by the existing files, as
      long as every word is a known flag. */
  public static boolean is_loc(String s)
  {
    if (!s.startsWith(LOC_PREFIX)) return false;
    String[] parts = s.substring(LOC_PREFIX.length()).trim().split("\\s+");
    if (parts.length == 0) return false;
    for (String p : parts)
      if (!Arrays.asList(LOC_TARGETS).contains(p)) return false;
    return true;
  }

  /** Whether [s] is a token offered by the editor's picker. Literal text and
      any other "loc X" name are valid too: the keyboard resolves them with
      KeyValue.getKeyByName, so this list is only a convenience. */
  public static boolean is_token(String s)
  {
    return is_special(s) || is_loc(s);
  }
}
