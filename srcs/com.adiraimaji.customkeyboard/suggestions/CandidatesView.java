package com.adiraimaji.customkeyboard.suggestions;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build.VERSION;
import android.text.InputType;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.adiraimaji.customkeyboard.Config;
import com.adiraimaji.customkeyboard.CustomTheme;
import com.adiraimaji.customkeyboard.KeyValue;
import com.adiraimaji.customkeyboard.Pointers;
import com.adiraimaji.customkeyboard.R;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Gboard-style suggestion strip above the keyboard.

    - A horizontally scrollable row of chips. The best suggestion comes
      first, in bold; it is the word a tap on space would pick.
    - An emoji suggestion and the dictionary switch button when needed.
    - An arrow that expands every suggestion into a grid ([CandidatesPanel])
      drawn over the keys.

    Chip views are reused between updates so that typing never re-inflates
    anything. */
public class CandidatesView extends LinearLayout
{
  /** Chips currently in the row. Entries past [_shown] are hidden. */
  private final List<TextView> _chips = new ArrayList<TextView>();
  private final List<String> _words = new ArrayList<String>();
  private int _shown = 0;

  private LinearLayout _row;
  private HorizontalScrollView _scroll;
  private TextView _emoji_view;
  private String _emoji = null;
  private ImageView _expand_button;
  private CandidatesPanel _panel = null;
  private boolean _expanded = false;

  /** Message when no dictionary is installed. Visible when no candidates are
      shown. Might be [null]. */
  View _status_no_dict = null;

  View _dictionary_switch_button;
  boolean should_show_dictionary_switch = false;

  private float _text_px = 0;
  private int _row_h = 0;
  private CustomTheme _custom_theme = null;
  private String _last_signature = "";

  public CandidatesView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  @Override
  protected void onFinishInflate()
  {
    super.onFinishInflate();
    _scroll = (HorizontalScrollView)findViewById(R.id.candidates_scroll);
    _row = (LinearLayout)findViewById(R.id.candidates_row);
    _emoji_view = (TextView)findViewById(R.id.candidates_emoji);
    _expand_button = (ImageView)findViewById(R.id.candidates_expand);
    _emoji_view.setOnClickListener(new View.OnClickListener()
        {
          public void onClick(View v)
          {
            if (_emoji != null)
              pick(_emoji);
          }
        });
    _emoji_view.setVisibility(View.GONE);
    _expand_button.setOnClickListener(new View.OnClickListener()
        {
          public void onClick(View v)
          {
            set_expanded(!_expanded);
          }
        });
    _expand_button.setVisibility(View.GONE);
    setup_dictionary_switch_button();
  }

  /** The panel drawn over the keyboard when the bar is expanded. */
  public void set_panel(CandidatesPanel panel)
  {
    _panel = panel;
    _panel.set_on_pick(new CandidatesPanel.OnPick()
        {
          public void picked(String word)
          {
            pick(word);
          }
        });
    _panel.setVisibility(View.GONE);
    _panel.set_metrics(_text_px, _row_h);
  }

  void pick(String word)
  {
    set_expanded(false);
    Config.globalConfig().handler.suggestion_entered(word);
  }

  public boolean is_expanded()
  {
    return _expanded;
  }

  public void set_expanded(boolean expanded)
  {
    if (expanded && (_panel == null || _words.isEmpty()))
      expanded = false;
    _expanded = expanded;
    if (_panel != null)
      _panel.setVisibility(expanded ? View.VISIBLE : View.GONE);
    _expand_button.setRotation(expanded ? 180f : 0f);
    _expand_button.setContentDescription(getResources().getString(
          expanded ? R.string.candidates_collapse : R.string.candidates_expand));
    if (expanded && _panel != null)
      _panel.set_words(_words.toArray(new String[0]), _words.size());
  }

  public void set_candidates(Suggestions s)
  {
    int n = s.expanded_count;
    _words.clear();
    for (int i = 0; i < n; i++)
      _words.add(s.expanded[i]);
    _emoji = s.emoji_suggestion;

    // Hide the status message when showing candidates.
    if (n != 0 && _status_no_dict != null)
      _status_no_dict.setVisibility(View.GONE);

    String signature = TextUtils.join("\u0001", _words);
    boolean changed = !signature.equals(_last_signature);
    _last_signature = signature;

    for (int i = 0; i < n; i++)
    {
      TextView v = chip(i);
      // The best suggestion is the one a tap on space would pick.
      v.setTypeface(null, (i == 0) ? Typeface.BOLD : Typeface.NORMAL);
      v.setText(_words.get(i));
      v.setVisibility(View.VISIBLE);
    }
    for (int i = n; i < _chips.size(); i++)
      _chips.get(i).setVisibility(View.GONE);
    _shown = n;
    if (changed)
      _scroll.scrollTo(0, 0);

    if (_emoji != null)
    {
      _emoji_view.setText(_emoji);
      _emoji_view.setVisibility(View.VISIBLE);
    }
    else
      _emoji_view.setVisibility(View.GONE);
    _expand_button.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
    _dictionary_switch_button.setVisibility(
        (should_show_dictionary_switch && n == 0) ? View.VISIBLE : View.GONE);
    if (n <= 1 && _expanded)
      set_expanded(false);
    else if (_expanded && changed && _panel != null)
      _panel.set_words(_words.toArray(new String[0]), n);
  }

  /** The chip at index [i], created on demand. */
  private TextView chip(int i)
  {
    while (_chips.size() <= i)
    {
      final TextView c = (TextView)LayoutInflater.from(getContext())
        .inflate(R.layout.candidate_chip, _row, false);
      apply_chip_metrics(c);
      apply_chip_theme(c);
      c.setOnClickListener(new View.OnClickListener()
          {
            public void onClick(View v)
            {
              pick(((TextView)v).getText().toString());
            }
          });
      _row.addView(c);
      _chips.add(c);
    }
    return _chips.get(i);
  }

  void clear_candidates()
  {
    _words.clear();
    _last_signature = "";
    _shown = 0;
    for (TextView c : _chips)
      c.setVisibility(View.GONE);
    _emoji = null;
    _emoji_view.setVisibility(View.GONE);
    _expand_button.setVisibility(View.GONE);
    set_expanded(false);
  }

  /** [has_word_source]: a dictionary is installed or a bundled word list is
      available (or still loading). Only when neither exists is the message
      offering to install a dictionary shown. */
  public void refresh_config(Config config, boolean has_word_source)
  {
    clear_candidates();
    if (!has_word_source)
      inflate_status_no_dict(config);
    else if (_status_no_dict != null)
      _status_no_dict.setVisibility(View.GONE);
    should_show_dictionary_switch = config.should_show_dictionary_switch;
    set_sizes(config);
    _custom_theme = config.custom_theme;
    for (TextView c : _chips)
      apply_chip_theme(c);
    apply_expand_theme();
  }

  /** Set the height of the suggestion row and the text size. */
  void set_sizes(Config config)
  {
    // Make the candidates view about as high as a keyboard row.
    float row_height = config.keyboard_rows_height_pixels * (1 - config.key_vertical_margin);
    ViewGroup.MarginLayoutParams p =
      (ViewGroup.MarginLayoutParams)getLayoutParams();
    p.height = (int)row_height;
    setLayoutParams(p);
    _row_h = (int)(row_height * 0.8f);
    // Match the size of labels on the keyboard.
    _text_px = row_height * config.characterSize * config.labelTextSize;
    for (TextView c : _chips)
      apply_chip_metrics(c);
    _emoji_view.setTextSize(TypedValue.COMPLEX_UNIT_PX, _text_px);
    if (_panel != null)
      _panel.set_metrics(_text_px, _row_h);
  }

  void apply_chip_metrics(TextView c)
  {
    if (_text_px > 0)
      c.setTextSize(TypedValue.COMPLEX_UNIT_PX, _text_px);
    if (_row_h > 0)
    {
      c.setMinHeight(_row_h);
      c.setHeight(_row_h);
    }
  }

  /** Rounded chips in the colors chosen by the user. Other themes style the
      chips through [R.layout.candidate_chip]. */
  void apply_chip_theme(TextView c)
  {
    CustomTheme ct = _custom_theme;
    if (ct == null)
      return;
    float radius = 14 * getResources().getDisplayMetrics().density;
    c.setTextColor(ct.label);
    GradientDrawable g = new GradientDrawable();
    g.setColor(ct.key);
    g.setCornerRadius(radius);
    c.setBackground(g);
  }

  void apply_expand_theme()
  {
    if (_custom_theme != null)
      _expand_button.setColorFilter(_custom_theme.label);
    else
      _expand_button.clearColorFilter();
    if (_custom_theme != null)
      _emoji_view.setTextColor(_custom_theme.label);
  }

  void inflate_status_no_dict(Config config)
  {
    if (_status_no_dict == null)
    {
      _status_no_dict = View.inflate(getContext(),
          R.layout.candidates_status_no_dict, null);
      addView(_status_no_dict);
    }
    Locale current_locale = (config.device_locales != null
        && config.device_locales.default_ != null) ?
      Locale.forLanguageTag(config.device_locales.default_.lang_tag) : null;
    TextView tv = _status_no_dict.findViewById(android.R.id.text1);
    if (tv != null && current_locale != null)
      tv.setText(getResources().getString(
            R.string.candidates_status_click_to_install,
            current_locale.getDisplayName()));
    _status_no_dict.setVisibility(View.VISIBLE);
  }

  void setup_dictionary_switch_button()
  {
    _dictionary_switch_button = findViewById(R.id.dictionary_switch);
    _dictionary_switch_button.setOnClickListener(new View.OnClickListener()
        {
          @Override
          public void onClick(View _v)
          {
            Config.globalConfig().handler.key_up(
                KeyValue.getKeyByName("change_dictionary"),
                Pointers.Modifiers.EMPTY);
          }
        });
  }

  /** Whether the candidates view should be shown for a given editor. */
  public static boolean should_show(EditorInfo info)
  {
    return InputGate.for_editor(info).suggestions;
  }
}
