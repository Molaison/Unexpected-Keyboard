package juloo.keyboard2.prefs;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ListView;
import juloo.keyboard2.R;

/** Draw a continuous surface behind each group, including dynamic layout and extra-key rows. */
public final class SettingsListView extends ListView
{
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final int surface, divider, radius, inset;

  public SettingsListView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    setItemsCanFocus(true);
    surface = getResources().getColor(R.color.app_surface);
    divider = getResources().getColor(R.color.settings_divider);
    radius = getResources().getDimensionPixelSize(R.dimen.settings_radius);
    inset = getResources().getDimensionPixelSize(R.dimen.settings_inset);
  }

  private boolean isRow(int position)
  {
    if (position < 0 || position >= getCount()) return false;
    Object item = getItemAtPosition(position);
    return item instanceof Preference && !(item instanceof PreferenceCategory);
  }

  @Override protected void dispatchDraw(Canvas canvas)
  {
    int first = getFirstVisiblePosition();
    int left = getPaddingLeft(), right = getWidth() - getPaddingRight();
    int i = 0;
    while (i < getChildCount())
    {
      if (!isRow(first + i)) { i++; continue; }

      int start = i;
      while (i < getChildCount() && isRow(first + i)) i++;
      int top = getChildAt(start).getTop();
      int bottom = getChildAt(i - 1).getBottom();
      // If the group continues offscreen, keep the rounded end offscreen too.
      if (isRow(first + start - 1)) top -= radius;
      if (isRow(first + i)) bottom += radius;
      paint.setColor(surface);
      canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);
      paint.setColor(divider);
      for (int j = start; j < i - 1; j++)
      {
        View row = getChildAt(j);
        if (row.getHeight() > 0 && getChildAt(j + 1).getHeight() > 0)
          canvas.drawRect(left + inset, row.getBottom() - 1, right - inset, row.getBottom(), paint);
      }
    }
    super.dispatchDraw(canvas);
  }
}
