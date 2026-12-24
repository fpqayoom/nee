package com.adiraimaji.customkeyboard.suggestions;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Loads and caches the word lists bundled in [assets/wordlists]. */
public final class WordLists
{
  private static final Map<String, BundledWordList> _cache =
    new HashMap<String, BundledWordList>();
  private static final java.util.Set<String> _loading =
    new java.util.HashSet<String>();

  private WordLists() {}

  /** Language code (the part of a language tag before '-' or '_', lower
      case) used to name the asset. */
  public static String language_of(String tag)
  {
    if (tag == null || tag.length() == 0)
      return "en";
    int i = 0;
    while (i < tag.length() && Character.isLetter(tag.charAt(i)))
      i++;
    return (i == 0) ? "en" : tag.substring(0, i).toLowerCase(Locale.ROOT);
  }

  /** The list for [lang] if it has been loaded already, [null] otherwise.
      Never blocks. */
  public static synchronized BundledWordList peek(String lang)
  {
    return _cache.get(lang);
  }

  /** Whether [lang] is being loaded right now. */
  public static synchronized boolean pending(String lang)
  {
    return _loading.contains(lang);
  }

  /** Load [lang] now. Call from a background thread. Returns [null] when
      the language has no bundled list. */
  public static BundledWordList load(Context ctx, String lang)
  {
    synchronized (WordLists.class)
    {
      BundledWordList l = _cache.get(lang);
      if (l != null || _cache.containsKey(lang))
        return l;
    }
    BundledWordList loaded = null;
    AssetManager am = ctx.getApplicationContext().getAssets();
    InputStream w = null, b = null;
    try
    {
      w = am.open("wordlists/" + lang + ".txt");
      try { b = am.open("wordlists/" + lang + "_bigrams.txt"); }
      catch (IOException e) { b = null; }
      loaded = BundledWordList.parse(w, b);
    }
    catch (IOException e)
    {
      loaded = null; // No bundled list for this language.
    }
    finally
    {
      close(w);
      close(b);
    }
    synchronized (WordLists.class)
    {
      _cache.put(lang, loaded);
      _loading.remove(lang);
    }
    return loaded;
  }

  /** Start loading [lang] on [worker] unless it is loaded or loading. */
  public static void preload(final Context ctx, final String lang,
      SuggestionWorker worker, final Runnable when_ready)
  {
    synchronized (WordLists.class)
    {
      if (_cache.containsKey(lang) || !_loading.add(lang))
        return;
    }
    worker.run_background(new Runnable()
        {
          public void run()
          {
            load(ctx, lang);
            if (when_ready != null)
              new android.os.Handler(android.os.Looper.getMainLooper())
                .post(when_ready);
          }
        });
  }

  private static void close(InputStream s)
  {
    if (s == null) return;
    try { s.close(); } catch (IOException e) { /* ignore */ }
  }
}
