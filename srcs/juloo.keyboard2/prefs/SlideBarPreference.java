package juloo.keyboard2.prefs;

import android.content.Context;
import android.content.res.TypedArray;
import android.preference.Preference;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import juloo.keyboard2.R;

/** Inline value adjustment. Keep integer and float settings in their original storage types. */
public class SlideBarPreference extends Preference
{
  private final int scale;
  private final int min;
  private final int max;
  private final String format;
  private int value;

  public SlideBarPreference(Context context, AttributeSet attrs)
  {
    this(context, attrs, 100);
  }

  protected SlideBarPreference(Context context, AttributeSet attrs, int scale)
  {
    super(context, attrs);
    this.scale = scale;
    // XML stores whole numbers as TYPE_INT even for float-valued sliders.
    min = Math.round(Float.parseFloat(attrs.getAttributeValue(null, "min")) * scale);
    max = Math.round(Float.parseFloat(attrs.getAttributeValue(null, "max")) * scale);
    format = getSummary().toString();
    setLayoutResource(R.layout.settings_slider);
    setSelectable(false);
  }

  @Override protected Object onGetDefaultValue(TypedArray a, int index)
  {
    return a.getFloat(index, 0f);
  }

  @Override protected void onSetInitialValue(boolean restore, Object defaultValue)
  {
    if (restore)
      value = scale == 1 ? getPersistedInt(min) : Math.round(getPersistedFloat(0f) * scale);
    else
      save(Math.round((Float)defaultValue * scale));
  }

  private void save(int raw)
  {
    value = raw;
    if (scale == 1) persistInt(raw);
    else persistFloat((float)raw / scale);
  }

  @Override protected void onBindView(View row)
  {
    super.onBindView(row);
    SeekBar slider = row.findViewById(R.id.settings_slider);
    TextView label = row.findViewById(R.id.settings_value);
    View less = row.findViewById(R.id.settings_decrease);
    View more = row.findViewById(R.id.settings_increase);
    slider.setOnSeekBarChangeListener(null);
    slider.setContentDescription(getTitle());
    slider.setMax(max - min);
    slider.setProgress(value - min);
    slider.setAlpha(isEnabled() ? 1f : .4f);
    less.setContentDescription(getContext().getString(R.string.settings_decrease, getTitle()));
    more.setContentDescription(getContext().getString(R.string.settings_increase, getTitle()));
    less.setOnClickListener(v -> { slider.incrementProgressBy(-1); save(slider.getProgress() + min); });
    more.setOnClickListener(v -> { slider.incrementProgressBy(1); save(slider.getProgress() + min); });

    SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
      boolean sliding;

      @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser)
      {
        int raw = progress + min;
        label.setText(scale == 1 ? String.format(format, raw) : String.format(format, (float)raw / scale));
        less.setEnabled(isEnabled() && raw > min);
        more.setEnabled(isEnabled() && raw < max);
        if (fromUser && !sliding) save(raw);
      }

      // Committing on release keeps the active keyboard from resizing under the finger.
      @Override public void onStartTrackingTouch(SeekBar bar) { sliding = true; }
      @Override public void onStopTrackingTouch(SeekBar bar)
      {
        sliding = false;
        save(bar.getProgress() + min);
      }
    };
    slider.setOnSeekBarChangeListener(listener);
    listener.onProgressChanged(slider, slider.getProgress(), false);
  }
}
