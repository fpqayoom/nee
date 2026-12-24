package com.adiraimaji.customkeyboard;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.adiraimaji.customkeyboard.suggestions.BundledWordList;
import com.adiraimaji.customkeyboard.suggestions.MergedWordSource;
import com.adiraimaji.customkeyboard.suggestions.SuggestionEngine;
import com.adiraimaji.customkeyboard.suggestions.UserDictionary;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import org.junit.Test;

public class BundledWordListTest
{
  static BundledWordList list() throws IOException
  {
    // Deliberately not sorted and with a duplicate: the parser must cope.
    String words =
      "# lang=en\n" +
      "the\t15\nthey\t14\nthere\t14\nthen\t13\nreceive\t12\nbecause\t14\n" +
      "walked\t9\nwalking\t9\nhello\t14\nhelp\t14\nhell\t8\nhelicopter\t4\n" +
      "tomorrow\t12\ngood\t14\nthe\t15\nphone\t13\ndon't\t13\n";
    String pairs = "# pairs\nthank\tyou\nthank\tgod\ni\tam\ni\thave\n";
    return BundledWordList.parse(
        new ByteArrayInputStream(words.getBytes("UTF-8")),
        new ByteArrayInputStream(pairs.getBytes("UTF-8")));
  }

  @Test
  public void lookup() throws IOException
  {
    BundledWordList l = list();
    assertEquals(16, l.size);
    assertTrue(l.contains("the"));
    assertTrue(l.contains("don't"));
    assertFalse(l.contains("teh"));
    assertEquals("receive", l.canonical("receive"));
    assertNull(l.canonical("recieve"));
    assertEquals(15, l.frequency("the"));
    assertEquals(0, l.frequency("nope"));
  }

  @Test
  public void completions() throws IOException
  {
    BundledWordList l = list();
    String[] c = l.completions("hel", 3);
    assertEquals(3, c.length);
    // Frequent words come before rare long ones.
    assertEquals("help", c[0]);
    assertTrue(Arrays.asList(c).contains("hello"));
    assertFalse(Arrays.asList(l.completions("hel", 10)).contains("hel"));
    assertEquals(0, l.completions("zzz", 5).length);
  }

  @Test
  public void near() throws IOException
  {
    BundledWordList l = list();
    assertTrue(Arrays.asList(l.near("teh", 1, 5)).contains("the"));
    assertTrue(Arrays.asList(l.near("recieve", 1, 5)).contains("receive"));
    assertTrue(Arrays.asList(l.near("tommorow", 2, 5)).contains("tomorrow"));
    assertFalse(Arrays.asList(l.near("the", 1, 10)).contains("the"));
  }

  @Test
  public void nextWords() throws IOException
  {
    BundledWordList l = list();
    assertArrayEquals(new String[] { "you", "god" }, l.next_words("thank", 5));
    assertArrayEquals(new String[] { "you" }, l.next_words("Thank", 1));
    assertEquals(0, l.next_words("zebra", 3).length);
  }

  @Test
  public void engineUsesTheBundledList() throws IOException
  {
    BundledWordList l = list();
    UserDictionary u = new UserDictionary();
    assertEquals("the", SuggestionEngine.autocorrect(l, u, "teh",
          SuggestionEngine.LEVEL_MILD));
    assertEquals("receive", SuggestionEngine.autocorrect(l, u, "recieve",
          SuggestionEngine.LEVEL_MILD));
    assertNull(SuggestionEngine.autocorrect(l, u, "hello",
          SuggestionEngine.LEVEL_AGGRESSIVE));
    assertNull(SuggestionEngine.autocorrect(l, u, "teh",
          SuggestionEngine.LEVEL_OFF));
    // A different first letter is not a slip of the finger.
    assertNull(SuggestionEngine.autocorrect(l, u, "iphone",
          SuggestionEngine.LEVEL_MILD));
    String[] s = SuggestionEngine.suggest(l, u, "teh", null, true, 5);
    assertEquals("the", s[0]);
    assertEquals("teh", s[1]); // The typed word stays one tap away.
    // Two edits away still gets a suggestion in the bar.
    assertEquals("tomorrow",
        SuggestionEngine.suggest(l, u, "tommorow", null, true, 5)[0]);
    // Next-word prediction falls back to the bundled pairs.
    assertEquals("you",
        SuggestionEngine.suggest(l, u, "", "thank", true, 3)[0]);
  }

  @Test
  public void personalWordsComeFirstInNextWord() throws IOException
  {
    BundledWordList l = list();
    UserDictionary u = new UserDictionary();
    for (int i = 0; i < 4; i++)
    {
      u.learn("thank", 1000 + i);
      u.learn("thanks", 2000 + i);
      u.learn_pair("thank", "goodness", 3000 + i);
    }
    String[] p = SuggestionEngine.suggest(l, u, "", "thank", true, 3);
    assertEquals("goodness", p[0]);
    assertTrue(Arrays.asList(p).contains("you"));
  }

  @Test
  public void mergedSourcePrefersThePrimary() throws IOException
  {
    BundledWordList a = list();
    SuggestionEngine.WordSource m = MergedWordSource.of(a, null);
    assertTrue(m == a);
    SuggestionEngine.WordSource both = MergedWordSource.of(a, list());
    assertTrue(both.contains("hello"));
    assertEquals(15, both.frequency("the"));
    assertNotNull(both.completions("hel", 4));
    assertEquals(4, both.completions("hel", 4).length);
  }
}
