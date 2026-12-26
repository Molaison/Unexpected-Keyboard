package juloo.keyboard2;

import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build.VERSION;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import juloo.keyboard2.dict.DictionariesActivity;
import juloo.keyboard2.prefs.ExtraKeysPreference;
import juloo.keyboard2.prefs.SettingsSearch;

/** Shared settings index and subpages, also used by the app's home screen. */
public class SettingsActivity extends PreferenceActivity implements SharedPreferences.OnSharedPreferenceChangeListener
{
  private static final String PAGE = "settings_page";
  private boolean index;
  private TextView tryButton;
  private EditText editor;

  @Override public void onCreate(Bundle savedInstanceState)
  {
    setTheme(R.style.SettingsPage);
    super.onCreate(savedInstanceState);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    setContentView(R.layout.settings_activity);

    // Migrate once using the IME's storage path, then edit that same file. A
    // stale Activity snapshot must not undo a switch made from the keyboard.
    Config.migrate(DirectBootAwarePreferences.get_shared_preferences(this));
    if (VERSION.SDK_INT >= 24) getPreferenceManager().setStorageDeviceProtected();
    addPreferencesFromResource(R.xml.settings);
    findPreference("clipboard_history_enabled").setOnPreferenceChangeListener((preference, value) -> {
      if (Config.globalConfig() != null)
        ClipboardHistoryService.set_history_enabled((Boolean)value);
      return true;
    });
    findPreference("settings_dictionaries").setIntent(new Intent(this, DictionariesActivity.class));

    String key = getIntent().getStringExtra(PAGE);
    Preference page = key == null ? null : findPreference(key);
    index = !(page instanceof PreferenceScreen);
    if (index) setTitle(R.string.settings_title);
    else
    {
      setPreferenceScreen((PreferenceScreen)page);
      setTitle(page.getTitle());
    }
    preparePage(getPreferenceScreen(), FoldStateTracker.isFoldableDevice(this));
    if ("settings_extra_keys".equals(key))
    {
      ExtraKeysPreference keys = (ExtraKeysPreference)findPreference("settings_builtin_keys");
      SettingsSearch search = findViewById(R.id.settings_search);
      search.setVisibility(View.VISIBLE);
      search.bind(R.string.settings_key_search, query -> {
        keys.filter(query);
        getListView().setSelection(0);
      });
    }
    ((TextView)findViewById(R.id.settings_title)).setText(getTitle());
    findViewById(R.id.settings_back).setOnClickListener(v -> finish());
    editor = findViewById(R.id.settings_editor);
    tryButton = findViewById(R.id.settings_try);
    tryButton.setOnClickListener(v -> showEditor(editor.getVisibility() != View.VISIBLE));
  }

  private void preparePage(PreferenceGroup group, boolean foldable)
  {
    for (int i = group.getPreferenceCount() - 1; i >= 0; i--)
    {
      Preference item = group.getPreference(i);
      if (!foldable && item.getKey() != null && item.getKey().endsWith("_unfolded"))
        group.removePreference(item);
      else if (item instanceof PreferenceScreen)
      {
        // Give each page its own window so the title, Back gesture, keyboard
        // insets and scroll position work the same at every depth.
        item.setIntent(new Intent(this, SettingsActivity.class).putExtra(PAGE, item.getKey()));
      }
      else if (item instanceof PreferenceGroup)
        preparePage((PreferenceGroup)item, foldable);
    }
  }

  @Override protected void onResume()
  {
    super.onResume();
    SharedPreferences prefs = getPreferenceManager().getSharedPreferences();
    prefs.registerOnSharedPreferenceChangeListener(this);
    onSharedPreferenceChanged(prefs, "chinese_nine_key");
    onSharedPreferenceChanged(prefs, "chinese_mode");
    if (index)
    {
      ListPreference theme = (ListPreference)findPreference("theme");
      int position = theme.findIndexOfValue(prefs.getString("theme", "system"));
      if (position >= 0) findPreference("settings_appearance").setSummary(theme.getEntries()[position]);
    }
    refreshKeyboardState();
  }

  @Override protected void onPause()
  {
    getPreferenceManager().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
    super.onPause();
  }

  // Switching on the test keyboard also changes the preferences visible behind it.
  @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key)
  {
    if (!"chinese_mode".equals(key) && !"chinese_nine_key".equals(key)) return;
    boolean value = prefs.getBoolean(key, "chinese_mode".equals(key));
    CheckBoxPreference option = (CheckBoxPreference)findPreference(key);
    if (option != null) option.setChecked(value);
    if (index && "chinese_nine_key".equals(key))
      findPreference("settings_languages").setSummary(value
          ? R.string.settings_layout_9 : R.string.settings_layout_26);
  }

  @Override public void onWindowFocusChanged(boolean hasFocus)
  {
    super.onWindowFocusChanged(hasFocus);
    // Android's input method picker can return focus without pausing the Activity.
    if (hasFocus && tryButton != null) refreshKeyboardState();
  }

  private void refreshKeyboardState()
  {
    InputMethodManager imm = (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
    ComponentName own = new ComponentName(this, Keyboard2.class);
    for (InputMethodInfo info : imm.getEnabledInputMethodList())
    {
      if (!own.equals(info.getComponent())) continue;
      String selected = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
      onKeyboardState(true, info.getId().equals(selected));
      return;
    }
    onKeyboardState(false, false);
  }

  protected void onKeyboardState(boolean enabled, boolean selected)
  {
    tryButton.setVisibility(selected ? View.VISIBLE : View.GONE);
    if (!selected && editor.getVisibility() == View.VISIBLE) showEditor(false);
  }

  private void showEditor(boolean show)
  {
    InputMethodManager imm = (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
    tryButton.setText(show ? R.string.launcher_try_done : R.string.launcher_try);
    if (show)
    {
      editor.setVisibility(View.VISIBLE);
      editor.requestFocus();
      editor.post(() -> imm.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT));
    }
    else
    {
      imm.hideSoftInputFromWindow(editor.getWindowToken(), 0);
      editor.setVisibility(View.GONE);
    }
  }
}
