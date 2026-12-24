package com.adiraimaji.customkeyboard.suggestions;

import java.util.ArrayList;
import java.util.List;

/** Reads from two word sources: [primary] (an installed dictionary) first and
    [secondary] (the word list bundled in the APK) to fill the gaps. Either
    may be [null]. */
public final class MergedWordSource implements SuggestionEngine.WordSource
{
  private final SuggestionEngine.WordSource _a, _b;

  public MergedWordSource(SuggestionEngine.WordSource primary,
      SuggestionEngine.WordSource secondary)
  {
    _a = primary;
    _b = secondary;
  }

  /** Returns [a] or [b] directly when the other is [null]. */
  public static SuggestionEngine.WordSource of(SuggestionEngine.WordSource a,
      SuggestionEngine.WordSource b)
  {
    if (a == null) return b;
    if (b == null) return a;
    return new MergedWordSource(a, b);
  }

  public boolean contains(String w)
  { return _a.contains(w) || _b.contains(w); }

  public String canonical(String w)
  {
    String c = _a.canonical(w);
    return (c != null) ? c : _b.canonical(w);
  }

  public int frequency(String w)
  { return Math.max(_a.frequency(w), _b.frequency(w)); }

  public String[] completions(String w, int max)
  { return merge(_a.completions(w, max), _b.completions(w, max), max); }

  public String[] near(String w, int dist, int max)
  { return merge(_a.near(w, dist, max), _b.near(w, dist, max), max); }

  public String[] next_words(String prev, int max)
  { return merge(_a.next_words(prev, max), _b.next_words(prev, max), max); }

  static String[] merge(String[] x, String[] y, int max)
  {
    List<String> out = new ArrayList<String>();
    for (String s : x) if (!out.contains(s)) out.add(s);
    for (String s : y) if (!out.contains(s) && !contains_ci(out, s)) out.add(s);
    if (out.size() > max) out = out.subList(0, max);
    return out.toArray(new String[out.size()]);
  }

  static boolean contains_ci(List<String> l, String s)
  {
    for (String e : l) if (e.equalsIgnoreCase(s)) return true;
    return false;
  }
}
