package juloo.keyboard2.prefs;

import android.content.Context;
import android.util.AttributeSet;

/** Integer-valued counterpart of SlideBarPreference. */
public class IntSlideBarPreference extends SlideBarPreference
{
  public IntSlideBarPreference(Context context, AttributeSet attrs)
  {
    super(context, attrs, 1);
  }
}
