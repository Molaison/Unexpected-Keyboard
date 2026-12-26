package juloo.keyboard2.prefs;

import android.content.Context;
import android.preference.CheckBoxPreference;
import android.util.AttributeSet;
import android.view.View;
import juloo.keyboard2.R;

/** Show both layouts while keeping the IME's existing boolean preference. */
public final class PinyinLayoutPreference extends CheckBoxPreference
{
  public PinyinLayoutPreference(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    setLayoutResource(R.layout.settings_pinyin_layout);
    setSelectable(false);
  }

  @Override protected void onBindView(View row)
  {
    super.onBindView(row);
    bindChoice(row.findViewById(R.id.settings_full), false);
    bindChoice(row.findViewById(R.id.settings_nine), true);
  }

  private void bindChoice(View choice, boolean nine)
  {
    choice.setSelected(isChecked() == nine);
    choice.setOnClickListener(v -> {
      if (isChecked() != nine && callChangeListener(nine)) setChecked(nine);
    });
  }
}
