package com.adiraimaji.customkeyboard.suggestions;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/** Lays its children out from left to right and wraps to a new line when a
    child does not fit. Children may have margins. Used for the expanded
    candidates panel. */
public class WrapLayout extends ViewGroup
{
  public WrapLayout(Context context)
  {
    super(context);
  }

  public WrapLayout(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  @Override
  protected LayoutParams generateDefaultLayoutParams()
  {
    return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
  }

  @Override
  public LayoutParams generateLayoutParams(AttributeSet attrs)
  {
    return new MarginLayoutParams(getContext(), attrs);
  }

  @Override
  protected LayoutParams generateLayoutParams(LayoutParams p)
  {
    return new MarginLayoutParams(p);
  }

  @Override
  protected boolean checkLayoutParams(LayoutParams p)
  {
    return p instanceof MarginLayoutParams;
  }

  @Override
  protected void onMeasure(int widthSpec, int heightSpec)
  {
    int max_w = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
    int x = 0, y = 0, line_h = 0, used_w = 0;
    int child_w_spec = MeasureSpec.makeMeasureSpec(Math.max(max_w, 0), MeasureSpec.AT_MOST);
    for (int i = 0; i < getChildCount(); i++)
    {
      View c = getChildAt(i);
      if (c.getVisibility() == GONE)
        continue;
      MarginLayoutParams lp = (MarginLayoutParams)c.getLayoutParams();
      measureChildWithMargins(c, widthSpec, 0, heightSpec, 0);
      // Never wider than the line.
      if (c.getMeasuredWidth() + lp.leftMargin + lp.rightMargin > max_w && max_w > 0)
        c.measure(child_w_spec, getChildMeasureSpec(heightSpec, 0, lp.height));
      int w = c.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
      int h = c.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
      if (x > 0 && x + w > max_w)
      {
        y += line_h;
        x = 0;
        line_h = 0;
      }
      x += w;
      line_h = Math.max(line_h, h);
      used_w = Math.max(used_w, x);
    }
    int total_h = y + line_h + getPaddingTop() + getPaddingBottom();
    int total_w = (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY)
      ? MeasureSpec.getSize(widthSpec)
      : used_w + getPaddingLeft() + getPaddingRight();
    setMeasuredDimension(total_w, resolveSize(total_h, heightSpec));
  }

  @Override
  protected void onLayout(boolean changed, int l, int t, int r, int b)
  {
    int max_w = r - l - getPaddingLeft() - getPaddingRight();
    int x = 0, y = 0, line_h = 0;
    for (int i = 0; i < getChildCount(); i++)
    {
      View c = getChildAt(i);
      if (c.getVisibility() == GONE)
        continue;
      MarginLayoutParams lp = (MarginLayoutParams)c.getLayoutParams();
      int w = c.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
      int h = c.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
      if (x > 0 && x + w > max_w)
      {
        y += line_h;
        x = 0;
        line_h = 0;
      }
      int left = getPaddingLeft() + x + lp.leftMargin;
      int top = getPaddingTop() + y + lp.topMargin;
      c.layout(left, top, left + c.getMeasuredWidth(), top + c.getMeasuredHeight());
      x += w;
      line_h = Math.max(line_h, h);
    }
  }
}
