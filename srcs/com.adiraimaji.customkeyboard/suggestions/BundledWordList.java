package com.adiraimaji.customkeyboard.suggestions;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A word list that ships inside the APK (assets/wordlists/LANG.txt) so that
    suggestions and autocorrect work before any dictionary is downloaded.

    File format, one entry per line, sorted by UTF-8 bytes:
    [word TAB frequency] with a frequency from 0 to 15. Lines starting with
    '#' are ignored. The words are kept in a single packed byte array, which
    keeps the heap usage around 2 MB for 130 000 words.

    Pure Java: no Android API, so it can be unit tested on a JVM. All methods
    are read only after construction and safe to call from any thread. */
public final class BundledWordList implements SuggestionEngine.WordSource
{
  static final Charset UTF8 = Charset.forName("UTF-8");
  static final String[] EMPTY = new String[0];

  /** Concatenated UTF-8 words. Word [i] is [blob[off[i] .. off[i+1])]. */
  private final byte[] _blob;
  private final int[] _off;
  private final byte[] _freq;
  /** Indexes of the words grouped by length in code points. */
  private final int[][] _by_len;
  /** Next word predictions. Keys and values are lower case. */
  private final Map<String, String[]> _bigrams;
  public final int size;

  private BundledWordList(byte[] blob, int[] off, byte[] freq,
      Map<String, String[]> bigrams)
  {
    _blob = blob;
    _off = off;
    _freq = freq;
    size = freq.length;
    _bigrams = bigrams;
    int max_len = 0;
    int[] lens = new int[size];
    for (int i = 0; i < size; i++)
    {
      lens[i] = cp_length(i);
      if (lens[i] > max_len) max_len = lens[i];
    }
    int[] counts = new int[max_len + 2];
    for (int i = 0; i < size; i++) counts[lens[i]]++;
    _by_len = new int[max_len + 2][];
    for (int l = 0; l < _by_len.length; l++) _by_len[l] = new int[counts[l]];
    int[] fill = new int[max_len + 2];
    for (int i = 0; i < size; i++) _by_len[lens[i]][fill[lens[i]]++] = i;
  }

  // --- Parsing -------------------------------------------------------------

  /** Parse the word list. [bigrams] might be [null]. Neither stream is
      closed. */
  public static BundledWordList parse(InputStream words, InputStream bigrams)
    throws IOException
  {
    List<byte[]> w = new ArrayList<byte[]>(140000);
    List<Byte> f = new ArrayList<Byte>(140000);
    BufferedReader r = new BufferedReader(new InputStreamReader(words, UTF8), 1 << 16);
    String line;
    while ((line = r.readLine()) != null)
    {
      if (line.length() == 0 || line.charAt(0) == '#')
        continue;
      int tab = line.indexOf('\t');
      String word = (tab < 0) ? line : line.substring(0, tab);
      int freq = 4;
      if (tab >= 0)
      {
        try { freq = Integer.parseInt(line.substring(tab + 1).trim()); }
        catch (NumberFormatException e) { /* keep the default */ }
      }
      if (word.length() == 0)
        continue;
      w.add(word.getBytes(UTF8));
      f.add((byte)Math.max(0, Math.min(15, freq)));
    }
    int n = w.size();
    Integer[] order = new Integer[n];
    boolean sorted = true;
    for (int i = 0; i < n; i++)
    {
      order[i] = i;
      if (i > 0 && compare(w.get(i - 1), w.get(i)) >= 0)
        sorted = false;
    }
    final List<byte[]> wf = w;
    if (!sorted)
    {
      Arrays.sort(order, new Comparator<Integer>()
          {
            public int compare(Integer a, Integer b)
            { return BundledWordList.compare(wf.get(a), wf.get(b)); }
          });
    }
    int total = 0;
    for (byte[] b : w) total += b.length;
    byte[] blob = new byte[total];
    int[] off = new int[n + 1];
    byte[] freq = new byte[n];
    int pos = 0, k = 0;
    byte[] prev = null;
    for (int i = 0; i < n; i++)
    {
      byte[] b = w.get(order[i]);
      if (prev != null && compare(prev, b) == 0)
        continue; // Duplicate.
      prev = b;
      off[k] = pos;
      System.arraycopy(b, 0, blob, pos, b.length);
      pos += b.length;
      freq[k] = f.get(order[i]);
      k++;
    }
    off[k] = pos;
    if (k != n)
    {
      blob = Arrays.copyOf(blob, pos);
      off = Arrays.copyOf(off, k + 1);
      freq = Arrays.copyOf(freq, k);
    }
    return new BundledWordList(blob, off, freq, parse_bigrams(bigrams));
  }

  static Map<String, String[]> parse_bigrams(InputStream in) throws IOException
  {
    Map<String, List<String>> tmp = new HashMap<String, List<String>>();
    if (in != null)
    {
      BufferedReader r = new BufferedReader(new InputStreamReader(in, UTF8));
      String line;
      while ((line = r.readLine()) != null)
      {
        if (line.length() == 0 || line.charAt(0) == '#')
          continue;
        int tab = line.indexOf('\t');
        if (tab <= 0 || tab == line.length() - 1)
          continue;
        String a = line.substring(0, tab).toLowerCase(Locale.ROOT);
        String b = line.substring(tab + 1).trim().toLowerCase(Locale.ROOT);
        List<String> l = tmp.get(a);
        if (l == null) { l = new ArrayList<String>(); tmp.put(a, l); }
        if (!l.contains(b)) l.add(b);
      }
    }
    Map<String, String[]> out = new HashMap<String, String[]>();
    for (Map.Entry<String, List<String>> e : tmp.entrySet())
      out.put(e.getKey(), e.getValue().toArray(new String[0]));
    return out;
  }

  // --- Lookup --------------------------------------------------------------

  static int compare(byte[] a, byte[] b)
  {
    int n = Math.min(a.length, b.length);
    for (int i = 0; i < n; i++)
    {
      int d = (a[i] & 0xff) - (b[i] & 0xff);
      if (d != 0) return d;
    }
    return a.length - b.length;
  }

  /** Compare word [i] to [key]. */
  private int compare_at(int i, byte[] key)
  {
    int s = _off[i], len = _off[i + 1] - s;
    int n = Math.min(len, key.length);
    for (int k = 0; k < n; k++)
    {
      int d = (_blob[s + k] & 0xff) - (key[k] & 0xff);
      if (d != 0) return d;
    }
    return len - key.length;
  }

  /** Index of the first word that is >= [key]. */
  private int lower_bound(byte[] key)
  {
    int lo = 0, hi = size;
    while (lo < hi)
    {
      int mid = (lo + hi) >>> 1;
      if (compare_at(mid, key) < 0) lo = mid + 1; else hi = mid;
    }
    return lo;
  }

  private boolean starts_with(int i, byte[] prefix)
  {
    int s = _off[i];
    if (_off[i + 1] - s < prefix.length) return false;
    for (int k = 0; k < prefix.length; k++)
      if (_blob[s + k] != prefix[k]) return false;
    return true;
  }

  private int index_of(String lower)
  {
    if (lower == null || lower.length() == 0) return -1;
    byte[] key = lower.getBytes(UTF8);
    int i = lower_bound(key);
    return (i < size && compare_at(i, key) == 0) ? i : -1;
  }

  String word_at(int i)
  {
    return new String(_blob, _off[i], _off[i + 1] - _off[i], UTF8);
  }

  private int cp_length(int i)
  {
    int n = 0;
    for (int k = _off[i]; k < _off[i + 1]; k++)
      if ((_blob[k] & 0xC0) != 0x80) n++;
    return n;
  }

  public boolean contains(String lower) { return index_of(lower) >= 0; }

  public String canonical(String lower)
  {
    int i = index_of(lower);
    return (i < 0) ? null : word_at(i);
  }

  public int frequency(String lower)
  {
    int i = index_of(lower);
    return (i < 0) ? 0 : _freq[i];
  }

  public String[] completions(String lower, int max)
  {
    if (lower == null || lower.length() == 0 || max <= 0) return EMPTY;
    byte[] prefix = lower.getBytes(UTF8);
    int plen = WordUtil.length(lower);
    int[] best = new int[max];
    double[] score = new double[max];
    int count = 0;
    int scanned = 0;
    for (int i = lower_bound(prefix); i < size && starts_with(i, prefix); i++)
    {
      if (++scanned > 4000) break; // Very short prefixes match many words.
      double s = 10.0 * _freq[i] - 3.0 * Math.max(0, cp_length(i) - plen);
      if (cp_length(i) == plen) continue; // The typed word itself.
      count = insert_best(best, score, count, i, s);
    }
    String[] out = new String[count];
    for (int k = 0; k < count; k++) out[k] = word_at(best[k]);
    return out;
  }

  /** Keep the [best.length] highest scores, sorted. Returns the new count. */
  private static int insert_best(int[] best, double[] score, int count,
      int idx, double s)
  {
    int max = best.length;
    if (count == max && s <= score[max - 1])
      return count;
    int p = Math.min(count, max - 1);
    while (p > 0 && score[p - 1] < s)
    {
      best[p] = best[p - 1];
      score[p] = score[p - 1];
      p--;
    }
    best[p] = idx;
    score[p] = s;
    return Math.min(count + 1, max);
  }

  public String[] near(String lower, int dist, int max)
  {
    if (lower == null || max <= 0 || dist < 1) return EMPTY;
    int[] x = WordUtil.code_points(lower);
    int n = x.length;
    if (n == 0) return EMPTY;
    int[] best = new int[max];
    double[] score = new double[max];
    int count = 0;
    byte[] key = lower.getBytes(UTF8);
    boolean ascii = key.length == n;
    for (int l = Math.max(1, n - dist); l <= n + dist && l < _by_len.length; l++)
    {
      int[] bucket = _by_len[l];
      for (int bi = 0; bi < bucket.length; bi++)
      {
        int i = bucket[bi];
        // Cheap filters before the expensive distance computation. A deeper
        // typo rarely changes the first letter. A single edit leaves a common
        // prefix and suffix that cover all but one letter.
        if (dist >= 2 && _blob[_off[i]] != key[0]) continue;
        if (dist == 1 && ascii && !prefix_suffix_close(i, key)) continue;
        int[] y = WordUtil.code_points(word_at(i));
        if (osa(x, y, dist) != dist) continue;
        count = insert_best(best, score, count, i, _freq[i]);
      }
    }
    String[] out = new String[count];
    for (int k = 0; k < count; k++) out[k] = word_at(best[k]);
    return out;
  }

  /** Whether word [i] and [key] (both ASCII) could be one edit apart. */
  private boolean prefix_suffix_close(int i, byte[] key)
  {
    int s = _off[i], len = _off[i + 1] - s, n = key.length;
    int lim = Math.min(len, n);
    int p = 0;
    while (p < lim && _blob[s + p] == key[p]) p++;
    int q = 0;
    while (q < lim - p && _blob[s + len - 1 - q] == key[n - 1 - q]) q++;
    // A substitution leaves lim - 1 letters in common, a swap lim - 2.
    return p + q >= lim - 2;
  }

  /** Optimal string alignment distance, or [limit + 1] when above [limit]. */
  static int osa(int[] a, int[] b, int limit)
  {
    int n = a.length, m = b.length;
    if (Math.abs(n - m) > limit) return limit + 1;
    int[][] d = new int[n + 1][m + 1];
    for (int i = 0; i <= n; i++) d[i][0] = i;
    for (int j = 0; j <= m; j++) d[0][j] = j;
    for (int i = 1; i <= n; i++)
    {
      int row_min = Integer.MAX_VALUE;
      for (int j = 1; j <= m; j++)
      {
        int c = (a[i - 1] == b[j - 1]) ? 0 : 1;
        int v = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1),
            d[i - 1][j - 1] + c);
        if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1])
          v = Math.min(v, d[i - 2][j - 2] + 1);
        d[i][j] = v;
        if (v < row_min) row_min = v;
      }
      if (row_min > limit) return limit + 1;
    }
    return d[n][m];
  }

  public String[] next_words(String prev, int max)
  {
    if (prev == null || max <= 0) return EMPTY;
    String[] r = _bigrams.get(prev.toLowerCase(Locale.ROOT));
    if (r == null) return EMPTY;
    return (r.length <= max) ? r : Arrays.copyOf(r, max);
  }
}
