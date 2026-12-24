package com.adiraimaji.customkeyboard.suggestions;

import adiraimaji.cdict.Cdict;
import android.content.Context;
import com.adiraimaji.customkeyboard.ComposeKey;
import com.adiraimaji.customkeyboard.ComposeKeyData;
import com.adiraimaji.customkeyboard.Config;
import java.util.Locale;

/** Keep track of the word being typed and provide suggestions for
    [CandidatesView].

    Ranking, autocorrect and learning live in [SuggestionEngine] and
    [UserDictionary]. This class connects them to the dictionaries, to the
    editor state and to the UI thread:

    - Queries run on a background thread ([SuggestionWorker]) and only the
      newest result is ever shown.
    - The same query also computes the autocorrection of the word, so that
      pressing space does not have to wait for the dictionaries.
    - Sources: the installed dictionary (when there is one), otherwise the
      word list bundled in the APK, plus the user's personal dictionary. */
public final class Suggestions
{
  Callback _callback;
  Config _config;
  final SuggestionWorker _worker = new SuggestionWorker();
  InputGate _gate = InputGate.CLOSED;

  /** Current suggestions. The best suggestion is at index [0]. Only these
      first [MAX_COUNT] words are bound to the keys that complete a word. */
  public String[] suggestions = new String[MAX_COUNT];
  /** Number of suggestions at the beginning of the [suggestions] array that
      are not [null]. */
  public int count = 0;
  /** Same words as [suggestions] followed by more: what the scrollable
      candidate bar and its expanded panel show. */
  public String[] expanded = new String[MAX_EXPANDED];
  public int expanded_count = 0;
  public String emoji_suggestion = null;
  /** The typed word that the current [suggestions] were computed for. Used
      to ignore suggestions that are older than the word on screen. */
  public String result_word = null;
  /** Number of suggestions bound to keys. */
  public static final int MAX_COUNT = 3;
  /** Maximum number of words offered in the candidate bar. */
  public static final int MAX_EXPANDED = 24;

  /** The word before the cursor, used to predict the next word when
      nothing has been typed yet. Might be [null]. */
  String _context_word = null;

  /** Autocorrection computed with the latest suggestions. */
  private volatile String _ac_word = null;
  private volatile String _ac_result = null;
  /** Language of the bundled list used when no dictionary is installed. */
  private String _lang = "en";

  public Suggestions(Callback c, Config conf)
  {
    _callback = c;
    _config = conf;
  }

  /** Editing just started in a new field. */
  public void started()
  {
    _worker.cancel_all();
    _gate = _config.editor_config.gate;
    _context_word = null;
    _ac_word = null;
    clear();
  }

  public void shutdown()
  {
    _worker.shutdown();
  }

  /** Select and start loading the bundled list that matches the language of
      the current layout. [when_ready] runs on the main thread once it is
      loaded. */
  public void refresh_language(Context ctx, Runnable when_ready)
  {
    String tag = (_config.device_locales != null
        && _config.device_locales.default_ != null)
      ? _config.device_locales.default_.lang_tag : null;
    _lang = WordLists.language_of(tag);
    WordLists.preload(ctx, _lang, _worker, when_ready);
  }

  /** Whether words can be looked up: a dictionary is installed or the bundled
      word list of the current language is loaded (or still loading). */
  public boolean has_word_source()
  {
    return _config.current_dictionary != null
      || WordLists.peek(_lang) != null || WordLists.pending(_lang);
  }

  /** Whether the current editor accepts suggestions. */
  public boolean is_enabled()
  {
    return _gate.suggestions;
  }

  /** The gate for the current editor. */
  public InputGate gate()
  {
    return _gate;
  }

  /** Autocorrect applies in this editor and is turned on. */
  public boolean autocorrect_active()
  {
    return _gate.autocorrect && _config.autocorrect_level != SuggestionEngine.LEVEL_OFF;
  }

  /** Words may be learned from this editor. */
  public boolean can_learn()
  {
    return _gate.learning && _config.learn_words && !_config.incognito_mode
      && PersonalData.is_ready();
  }

  /** Set the word that precedes the cursor. Used for next-word prediction
      and for learning word pairs. */
  public void set_context_word(String w)
  {
    _context_word = w;
  }

  /** Called whenever the word being typed changes. */
  public void currently_typed_word(final String word)
  {
    if (!_gate.suggestions)
      return;
    if (!_config.suggestions_enabled)
    {
      if (count != 0 || emoji_suggestion != null)
      {
        clear();
        _callback.set_suggestions(this);
      }
      return;
    }
    if (word.length() == 0
        && (!_config.next_word_prediction || _context_word == null))
    {
      _worker.cancel_all();
      clear();
      _callback.set_suggestions(this);
      return;
    }
    // Snapshot everything the background job needs.
    final SuggestionEngine.WordSource src = main_source();
    final UserDictionary user = PersonalData.dictionary();
    final String prev = _context_word;
    final boolean predict = _config.next_word_prediction;
    final Cdict emoji_dict = _config.emoji_dictionary;
    final boolean ac = autocorrect_active();
    final int ac_level = _config.autocorrect_level;
    _worker.submit(new SuggestionWorker.Job<Result>()
        {
          public Result run()
          {
            Result r = new Result();
            r.word = word;
            r.words = SuggestionEngine.suggest(src, user, word, prev, predict,
                MAX_EXPANDED);
            if (word.length() > 0)
            {
              r.emoji = query_emoji(emoji_dict, apply_substitutions(word));
              if (ac)
                r.correction = SuggestionEngine.autocorrect(src, user, word,
                    ac_level);
            }
            return r;
          }
        },
        new SuggestionWorker.Done<Result>()
        {
          public void done(Result r)
          {
            apply(r);
          }
        });
  }

  static final class Result
  {
    String word;
    String[] words;
    String emoji;
    String correction;
  }

  void apply(Result r)
  {
    clear();
    int n = Math.min(r.words.length, MAX_EXPANDED);
    for (int i = 0; i < n; i++)
    {
      expanded[i] = r.words[i];
      if (i < MAX_COUNT)
        suggestions[i] = r.words[i];
    }
    expanded_count = n;
    count = Math.min(n, MAX_COUNT);
    emoji_suggestion = r.emoji;
    result_word = r.word;
    _ac_word = r.word;
    _ac_result = r.correction;
    _callback.set_suggestions(this);
  }

  void clear()
  {
    count = 0;
    expanded_count = 0;
    result_word = null;
    for (int i = 0; i < MAX_COUNT; i++)
      suggestions[i] = null;
    for (int i = 0; i < MAX_EXPANDED; i++)
      expanded[i] = null;
    emoji_suggestion = null;
  }

  // --- Autocorrect, shortcuts and learning --------------------------------

  /** The correction to apply when [word] is completed, or [null]. Uses the
      result computed along with the suggestions when it is for the same word
      and falls back to computing it right away. */
  public String autocorrection_for(String word)
  {
    if (!autocorrect_active() || InputGate.is_non_textual_word(word))
      return null;
    if (word.equals(_ac_word))
      return _ac_result;
    return SuggestionEngine.autocorrect(main_source(),
        PersonalData.dictionary(), word, _config.autocorrect_level);
  }

  /** The text that the shortcut [word] expands to, or [null]. */
  public String snippet_for(String word)
  {
    if (!_gate.suggestions || !_config.snippets_enabled || _config.snippets == null)
      return null;
    return _config.snippets.find(word);
  }

  /** [word] has been completed by the user. [prev] is the word before it,
      or [null]. */
  public void word_finished(String word, String prev)
  {
    _ac_word = null;
    if (!can_learn() || InputGate.is_non_textual_word(word))
      return;
    UserDictionary u = PersonalData.dictionary();
    if (u == null)
      return;
    long now = System.currentTimeMillis();
    u.learn(word, now);
    if (prev != null)
      u.learn_pair(prev, word, now);
    PersonalData.flush_if_needed();
  }

  /** The user insisted on [word] (picked the literal suggestion or undid an
      autocorrect): trust it from now on. */
  public void keep_word(String word)
  {
    _ac_word = null;
    if (!can_learn())
      return;
    SuggestionEngine.WordSource m = main_source();
    if (m != null && m.contains(word.toLowerCase(Locale.ROOT)))
      return; // Already a normal word, no need to store it.
    UserDictionary u = PersonalData.dictionary();
    if (u != null)
      u.add_explicit(word, System.currentTimeMillis());
  }

  // --- Dictionary access -------------------------------------------------

  /** The installed dictionary when there is one, otherwise the word list
      bundled with the app for the current language. [null] when neither is
      available. */
  SuggestionEngine.WordSource main_source()
  {
    Cdict d = _config.current_dictionary;
    if (d != null)
      return new CdictSource(d);
    return WordLists.peek(_lang);
  }

  static String query_emoji(Cdict dict, String word)
  {
    // Disable emoji suggestion for short words
    if (dict == null || word.length() < 3)
      return null;
    synchronized (dict)
    {
      Cdict.Result r = dict.find(word);
      if (r.found)
        return dict.word(r.index);
      int[] s = dict.suffixes(r, 1);
      if (s.length > 0)
        return dict.word(s[0]);
    }
    return null;
  }

  /** Apply the same substitutions that were used when building the
      dictionaries to find word aliases. This catches missing diacritics for
      example. */
  static String apply_substitutions(String w)
  {
    StringBuilder b = new StringBuilder(w);
    int len = w.length();
    for (int i = 0; i < len; i++)
    {
      char r =
        ComposeKey.transform_char(ComposeKeyData.substitutions, b.charAt(i));
      if (r != 0) b.setCharAt(i, r);
    }
    return b.toString();
  }

  /** Adapter between a [Cdict] and the engine. The native dictionary is
      used from the main thread and the worker thread, so every access is
      serialized. */
  static final class CdictSource implements SuggestionEngine.WordSource
  {
    final Cdict _d;

    CdictSource(Cdict d) { _d = d; }

    static String norm(String w)
    {
      return apply_substitutions(w.toLowerCase(Locale.ROOT));
    }

    String[] words(int[] indexes)
    {
      String[] out = new String[indexes.length];
      for (int i = 0; i < indexes.length; i++)
        out[i] = _d.word(indexes[i]);
      return out;
    }

    public boolean contains(String lower)
    {
      synchronized (_d) { return _d.find(norm(lower)).found; }
    }

    public String canonical(String lower)
    {
      synchronized (_d)
      {
        Cdict.Result r = _d.find(norm(lower));
        return r.found ? _d.word(r.index) : null;
      }
    }

    public int frequency(String lower)
    {
      synchronized (_d)
      {
        Cdict.Result r = _d.find(norm(lower));
        return r.found ? _d.freq(r.index) : 0;
      }
    }

    public String[] completions(String lower, int max)
    {
      synchronized (_d)
      {
        return words(_d.suffixes(_d.find(norm(lower)), max));
      }
    }

    public String[] near(String lower, int dist, int max)
    {
      synchronized (_d) { return words(_d.distance(norm(lower), dist, max)); }
    }

    public String[] next_words(String prev, int max)
    {
      return new String[0]; // Installed dictionaries have no word pairs.
    }
  }

  public static interface Callback
  {
    public void set_suggestions(Suggestions suggestions);
  }
}
