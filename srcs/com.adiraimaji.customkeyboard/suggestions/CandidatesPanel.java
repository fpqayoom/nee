package com.adiraimaji.customkeyboard.suggestions;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import com.adiraimaji.customkeyboard.R;
import java.util.ArrayList;
import java.util.List;

/** The expanded view of the candidate bar: every suggestion as a chip in a
    scrollable, wrapping grid drawn over the keys. */
public class CandidatesPanel extends ScrollView
{
  public interface OnPick
  {
    void picked(String word);
  }

  private WrapLayout _grid;
  private final List<TextView> _chips = new ArrayList<TextView>();
  private OnPick _on_pick;
  private float _text_px = 0;
  private int _chip_h = 0;

  public CandidatesPanel(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    setFillViewport(true);
    setVerticalScrollBarEnabled(false);
    // Swallow touches so they never reach the keys underneath.
    setClickable(true);
  }

  @Override
  protected void onFinishInflate()
  {
    super.onFinishInflate();
    _grid = (WrapLayout)findViewById(R.id.candidates_panel_grid);
  }

  public void set_on_pick(OnPick p)
  {
    _on_pick = p;
  }

  /** [text_px] is the text size of a chip and [chip_h] its height in pixels. */
  public void set_metrics(float text_px, int chip_h)
  {
    _text_px = text_px;
    _chip_h = chip_h;
    for (TextView c : _chips)
      apply_metrics(c);
  }

  void apply_metrics(TextView c)
  {
    if (_text_px > 0)
      c.setTextSize(TypedValue.COMPLEX_UNIT_PX, _text_px);
    if (_chip_h > 0)
    {
      c.setMinHeight(_chip_h);
      c.setHeight(_chip_h);
    }
  }

  /** Show the first [n] entries of [words]. Chip views are reused. */
  public void set_words(String[] words, int n)
  {
    LayoutInflater inf = LayoutInflater.from(getContext());
    while (_chips.size() < n)
    {
      final TextView c =
        (TextView)inf.inflate(R.layout.candidate_chip, _grid, false);
      apply_metrics(c);
      c.setOnClickListener(new View.OnClickListener()
          {
            public void onClick(View v)
            {
              if (_on_pick != null)
                _on_pick.picked(((TextView)v).getText().toString());
            }
          });
      _grid.addView(c);
      _chips.add(c);
    }
    for (int i = 0; i < _chips.size(); i++)
    {
      TextView c = _chips.get(i);
      if (i < n)
      {
        c.setText(words[i]);
        c.setVisibility(View.VISIBLE);
      }
      else
        c.setVisibility(View.GONE);
    }
    scrollTo(0, 0);
  }
}
