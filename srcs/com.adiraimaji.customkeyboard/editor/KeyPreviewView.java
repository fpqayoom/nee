package com.adiraimaji.customkeyboard.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Live preview of a layout: draws each row as a band of keys, sized by key
    width and gap, with the tap label (key0) centred. The selected key is
    highlighted. Drawing only, no input. */
public final class KeyPreviewView extends View
{
  private LayoutModel _m = null;
  private int _sel_row = -1, _sel_key = -1;
  private final Paint _fill = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint _sel = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint _text = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF _rect = new RectF();
  private final float _gap;

  public KeyPreviewView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    float density = getResources().getDisplayMetrics().density;
    _gap = 3f * density;
    _fill.setColor(Color.parseColor("#E8EAED"));
    _sel.setColor(Color.parseColor("#7FB2FF"));
    _text.setColor(Color.parseColor("#202124"));
    _text.setTextAlign(Paint.Align.CENTER);
    _text.setTextSize(14f * density);
  }

  public void show(LayoutModel m, int sel_row, int sel_key)
  {
    _m = m;
    _sel_row = sel_row;
    _sel_key = sel_key;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas c)
  {
    super.onDraw(c);
    if (_m == null || _m.rows.isEmpty())
      return;
    float pad = _gap;
    float avail_w = getWidth() - 2 * pad;
    float row_h = (getHeight() - 2 * pad) / _m.rows.size();
    for (int r = 0; r < _m.rows.size(); r++)
    {
      LayoutModel.Row row = _m.rows.get(r);
      float units = 0f;
      for (LayoutModel.Key k : row.keys)
        units += (k.shift == null ? 0f : k.shift) + (k.width == null ? 1f : k.width);
      if (units <= 0f)
        continue;
      float unit_px = avail_w / units;
      float top = pad + r * row_h;
      float x = pad;
      for (int k = 0; k < row.keys.size(); k++)
      {
        LayoutModel.Key key = row.keys.get(k);
        if (key.shift != null)
          x += key.shift * unit_px;
        float w = (key.width == null ? 1f : key.width) * unit_px;
        _rect.set(x + _gap, top + _gap, x + w - _gap, top + row_h - _gap);
        boolean selected = (r == _sel_row && k == _sel_key);
        c.drawRoundRect(_rect, 6f, 6f, selected ? _sel : _fill);
        String label = key.slots[0];
        if (label != null)
        {
          float cy = (_rect.top + _rect.bottom) / 2f - (_text.descent() + _text.ascent()) / 2f;
          c.drawText(label, (_rect.left + _rect.right) / 2f, cy, _text);
        }
        x += w;
      }
    }
  }
}
