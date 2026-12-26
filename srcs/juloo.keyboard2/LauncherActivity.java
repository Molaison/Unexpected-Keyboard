package juloo.keyboard2;

import android.content.Intent;
import android.graphics.drawable.Animatable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Message;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Setup and a live typing area above the settings index. */
public class LauncherActivity extends SettingsActivity implements Handler.Callback
{
  private View header;
  private EditText editor;
  private TextView shortcut;
  private boolean gesturesExpanded;
  private final List<Animatable> animations = new ArrayList<>();
  private Handler handler;
  private AppUpdates updates;

  @Override public void onCreate(Bundle savedInstanceState)
  {
    super.onCreate(savedInstanceState);
    findViewById(R.id.settings_back).setVisibility(View.GONE);
    ((TextView)findViewById(R.id.settings_title)).setText(R.string.launcher_display_title);

    header = getLayoutInflater().inflate(R.layout.launcher_activity, getListView(), false);
    getListView().addHeaderView(header, null, false);
    View footer = getLayoutInflater().inflate(R.layout.launcher_about, getListView(), false);
    getListView().addFooterView(footer, null, false);
    Button release = footer.findViewById(R.id.launcher_update);
    if (getResources().getBoolean(R.bool.release_updates))
      updates = new AppUpdates(this, release);
    else
    {
      // A release has a different package ID and cannot update the preview.
      release.setText(R.string.app_name);
      release.setCompoundDrawablesRelative(null, null, null, null);
      release.setClickable(false);
      release.setFocusable(false);
    }
    footer.findViewById(R.id.launcher_source).setOnClickListener(v -> openUrl(R.string.launcher_fork_url));
    footer.findViewById(R.id.launcher_upstream).setOnClickListener(v -> openUrl(R.string.launcher_repo_url));
    header.findViewById(R.id.launcher_switch).setOnClickListener(v -> showPicker());

    editor = header.findViewById(R.id.launcher_tryhere_area);
    shortcut = header.findViewById(R.id.launcher_tryhere_text);
    View clear = header.findViewById(R.id.launcher_clear);
    clear.setOnClickListener(v -> editor.getText().clear());
    editor.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      public void onTextChanged(CharSequence s, int start, int before, int count) {}
      public void afterTextChanged(Editable text)
      {
        clear.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
        shortcut.setVisibility(View.GONE);
      }
    });

    handler = new Handler(getMainLooper(), this);
    animations.add(animation(R.id.launcher_anim_swipe));
    animations.add(animation(R.id.launcher_anim_round_trip));
    animations.add(animation(R.id.launcher_anim_circle));
    header.findViewById(R.id.launcher_gesture_toggle)
        .setOnClickListener(v -> showGestures(!gesturesExpanded));
    showGestures(savedInstanceState != null && savedInstanceState.getBoolean("gestures_expanded"));
  }

  @Override protected void onResume()
  {
    super.onResume();
    if (updates != null) updates.onResume();
    if (gesturesExpanded) scheduleAnimations();
  }

  @Override protected void onPause()
  {
    if (updates != null) updates.onPause();
    stopAnimations();
    super.onPause();
  }

  @Override protected void onDestroy()
  {
    if (updates != null) updates.close();
    super.onDestroy();
  }

  @Override protected void onSaveInstanceState(Bundle state)
  {
    state.putBoolean("gestures_expanded", gesturesExpanded);
    super.onSaveInstanceState(state);
  }

  @Override protected void onKeyboardState(boolean enabled, boolean selected)
  {
    header.findViewById(R.id.launcher_setup).setVisibility(selected ? View.GONE : View.VISIBLE);
    header.findViewById(R.id.launcher_ready).setVisibility(selected ? View.VISIBLE : View.GONE);
    if (selected) return;
    if (editor.hasFocus())
    {
      ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
          .hideSoftInputFromWindow(editor.getWindowToken(), 0);
      editor.clearFocus();
    }
    ((TextView)header.findViewById(R.id.launcher_setup_step)).setText(
        enabled ? R.string.launcher_step_select : R.string.launcher_step_enable);
    ((TextView)header.findViewById(R.id.launcher_setup_detail)).setText(getString(
        enabled ? R.string.launcher_status_select_detail : R.string.launcher_status_enable_detail,
        getString(R.string.app_name)));
    Button action = header.findViewById(R.id.launcher_setup_action);
    action.setText(enabled ? R.string.launcher_button_imepicker : R.string.launcher_button_imesettings);
    action.setOnClickListener(v -> {
      if (enabled) showPicker();
      else startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
    });
  }

  private void showPicker()
  {
    ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
  }

  private void openUrl(int id)
  {
    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(getString(id))));
  }

  private void showGestures(boolean expanded)
  {
    gesturesExpanded = expanded;
    header.findViewById(R.id.launcher_gestures).setVisibility(expanded ? View.VISIBLE : View.GONE);
    header.findViewById(R.id.launcher_gesture_arrow).setRotation(expanded ? -90 : 90);
    header.findViewById(R.id.launcher_gesture_toggle).setContentDescription(getString(expanded
        ? R.string.launcher_hide_gestures : R.string.launcher_show_gestures));
    if (expanded) scheduleAnimations();
    else stopAnimations();
  }

  private Animatable animation(int id)
  {
    return (Animatable)((ImageView)header.findViewById(id)).getDrawable();
  }

  private void scheduleAnimations()
  {
    handler.removeMessages(0);
    handler.sendEmptyMessageDelayed(0, 250);
  }

  private void stopAnimations()
  {
    handler.removeMessages(0);
    for (Animatable anim : animations) anim.stop();
  }

  @Override public boolean handleMessage(Message msg)
  {
    if (header.isShown())
      for (Animatable anim : animations) anim.start();
    handler.sendEmptyMessageDelayed(0, 3000);
    return true;
  }

  /** Show the actual chord even if EditText handles it, e.g. Ctrl+C or Alt+Left. */
  @Override public boolean dispatchKeyEvent(KeyEvent event)
  {
    int code = event.getKeyCode();
    boolean show = event.getAction() == KeyEvent.ACTION_DOWN && editor.hasFocus()
        && !event.isSystem() && !KeyEvent.isModifierKey(code)
        && (event.isCtrlPressed() || event.isAltPressed() || event.isMetaPressed()
            || event.isShiftPressed() || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_TAB);
    boolean handled = super.dispatchKeyEvent(event);
    if (show)
    {
      StringBuilder text = new StringBuilder();
      if (event.isCtrlPressed()) text.append("Ctrl + ");
      if (event.isAltPressed()) text.append("Alt + ");
      if (event.isShiftPressed()) text.append("Shift + ");
      if (event.isMetaPressed()) text.append("Meta + ");
      text.append(KeyEvent.keyCodeToString(code).replace("KEYCODE_", ""));
      shortcut.setText(text);
      shortcut.setVisibility(View.VISIBLE);
    }
    return handled;
  }
}
