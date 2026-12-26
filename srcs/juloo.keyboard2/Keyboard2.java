package juloo.keyboard2;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.IBinder;
import android.text.InputType;
import android.util.Log;
import android.util.LogPrinter;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.core.content.ContextCompat;
import androidx.core.os.UserManagerCompat;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import juloo.cdict.Cdict;
import juloo.keyboard2.dict.Dictionaries;
import juloo.keyboard2.dict.DictionariesActivity;
import juloo.keyboard2.doubao.DoubaoVoiceInput;
import juloo.keyboard2.dict.DictionarySwitcher;
import juloo.keyboard2.prefs.LayoutsPreference;
import juloo.keyboard2.pinyin.PinyinInput;
import juloo.keyboard2.pinyin.PinyinCandidatesView;
import juloo.keyboard2.suggestions.CandidatesView;
import juloo.keyboard2.suggestions.Suggestions;

public class Keyboard2 extends InputMethodService
  implements SharedPreferences.OnSharedPreferenceChangeListener, KeyboardToolsPane.Host
{
  /** The view containing the keyboard and candidates view. */
  private ViewGroup _keyboard_container_view;
  private Keyboard2View _keyboard_layout_view;
  private CandidatesView _candidates_view;
  private Suggestions _suggestions;
  private KeyEventHandler _keyeventhandler;
  private PinyinInput _pinyin;
  private PinyinCandidatesView _pinyin_candidates_view;
  private SharedPreferences _preferences;
  /** If not 'null', the layout to use instead of [_config.current_layout]. */
  private KeyboardData _currentSpecialLayout;
  /** Layout associated with the currently selected locale. Not 'null'. */
  private KeyboardData _localeTextLayout;
  /** Installed and current locales. */
  private Dictionaries _dictionaries;
  private EmojiPaneView _emojiPane;
  private ClipboardPaneView _clipboard_pane;
  private KeyboardToolsPane _tools;
  // A tap on the toolbar takes effect only for the current editor.
  private Boolean _terminalRowOverride;
  private Handler _handler;
  private DoubaoVoiceInput _doubaoVoiceInput;
  private boolean _startVoiceAfterPermission;
  private boolean _voicePushToTalkActive;
  private boolean _cancelVoiceOnRelease;
  private DoubaoVoiceInput.State _voiceState = DoubaoVoiceInput.State.IDLE;

  private Config _config;

  private FoldStateTracker _foldStateTracker;

  /** Layout currently visible before it has been modified. */
  KeyboardData current_layout_unmodified()
  {
    if (_currentSpecialLayout != null)
      return _currentSpecialLayout;
    if (_pinyin != null && _pinyin.isChinese())
      return loadLayout(_pinyin.isNineKey() ? R.xml.zh_pinyin_9key : R.xml.zh_pinyin);
    KeyboardData layout = null;
    int layout_i = _config.get_current_layout();
    if (layout_i >= _config.layouts.size())
      layout_i = 0;
    if (layout_i < _config.layouts.size())
      layout = _config.layouts.get(layout_i);
    if (layout == null)
      layout = _localeTextLayout;
    if (layout == loadLayout(R.xml.zh_pinyin) || layout == loadLayout(R.xml.zh_pinyin_9key))
      layout = loadLayout(R.xml.latn_qwerty_us);
    return layout;
  }

  @Override public boolean show_terminal_row()
  {
    if (!_pinyin.isAvailable() || _config.editor_config.numeric_layout) return false;
    if (_terminalRowOverride != null) return _terminalRowOverride;
    return "always".equals(_config.terminal_toolbar)
        || (_config.editor_config.terminal && !"never".equals(_config.terminal_toolbar));
  }

  /** Layout currently visible, including the optional terminal strip. */
  KeyboardData current_layout()
  {
    boolean terminal = show_terminal_row();
    boolean chat = _pinyin.isChinese() && !_config.editor_config.terminal && !terminal;
    _keyboard_layout_view.setChinese(_pinyin.isChinese(), _pinyin.isChinese() && _pinyin.isNineKey(),
        chat && _currentSpecialLayout == null);
    KeyboardData layout = _currentSpecialLayout != null ? _currentSpecialLayout
        : LayoutModifier.modify_layout(current_layout_unmodified(), chat);
    _pinyin_candidates_view.toolbar.setTerminalRow(terminal);
    if ((_currentSpecialLayout != null && _currentSpecialLayout == loadLayout(R.xml.terminal_shortcuts))
        || (terminal && _config.editor_config.terminal && "chords".equals(_config.terminal_toolbar)))
      return layout.insert_row(LayoutModifier.terminal_chords, 0);
    return terminal ? LayoutModifier.with_terminal_row(layout) : layout;
  }

  @Override public void toggleTerminalRow()
  {
    _terminalRowOverride = !show_terminal_row();
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  private void saveInputMode()
  {
    SharedPreferences.Editor prefs = _preferences.edit();
    // Switching to English for a command must not change the chat default.
    if (!_config.editor_config.terminal && _pinyin.isAvailable())
      prefs.putBoolean("chinese_mode", _pinyin.isChinese());
    prefs.putBoolean("chinese_nine_key", _pinyin.isNineKey()).apply();
  }

  void setTextLayout(int l)
  {
    _pinyin.finish();
    _config.set_current_layout(l);
    _currentSpecialLayout = null;
    KeyboardData selected = _config.layouts.get(l);
    boolean selectedChinese = selected == loadLayout(R.xml.zh_pinyin) || selected == loadLayout(R.xml.zh_pinyin_9key);
    if (selectedChinese) _pinyin.setNineKey(selected == loadLayout(R.xml.zh_pinyin_9key));
    _pinyin.setChinese(selectedChinese);
    saveInputMode();
    // The active dictionary depends on the current layout.
    refresh_current_dictionary();
    refresh_candidates_view();
    _keyboard_layout_view.setKeyboard(current_layout());
    _keyeventhandler.started();
  }

  void incrTextLayout(int delta)
  {
    int s = _config.layouts.size();
    setTextLayout((_config.get_current_layout() + delta + s) % s);
  }

  void setSpecialLayout(KeyboardData l)
  {
    _currentSpecialLayout = l;
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  KeyboardData loadLayout(int layout_id)
  {
    return KeyboardData.load(getResources(), layout_id);
  }

  /** Load a layout that contains a numpad. */
  KeyboardData loadNumpad(int layout_id)
  {
    return LayoutModifier.modify_numpad(KeyboardData.load(getResources(), layout_id),
        current_layout_unmodified());
  }

  KeyboardData loadNumericLayout()
  {
    return loadNumpad(_config.orientation_landscape ?
        R.xml.numeric_landscape : R.xml.numeric);
  }

  KeyboardData loadPinentry(int layout_id)
  {
    return LayoutModifier.modify_pinentry(KeyboardData.load(getResources(), layout_id),
        current_layout_unmodified());
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    SharedPreferences prefs = DirectBootAwarePreferences.get_shared_preferences(this);
    _preferences = prefs;
    _handler = new Handler(getMainLooper());
    _foldStateTracker = new FoldStateTracker(this);
    _dictionaries = Dictionaries.instance(this);
    Config.initGlobalConfig(prefs, getResources(),
        _foldStateTracker.isUnfolded(), _dictionaries);
    _config = Config.globalConfig();
    Receiver recvr = this.new Receiver();
    _doubaoVoiceInput = new DoubaoVoiceInput(this, recvr);
    _suggestions = new Suggestions(recvr, _config);
    _pinyin = new PinyinInput(this, recvr);
    _keyeventhandler = new KeyEventHandler(_config, recvr, _suggestions, _pinyin);
    KeyValue.Stateful._handler = recvr;
    _config.handler = _keyeventhandler;
    prefs.registerOnSharedPreferenceChangeListener(this);
    Logs.set_debug_logs(getResources().getBoolean(R.bool.debug_logs));
    refreshSubtypeImm();
    create_keyboard_view();
    ClipboardHistoryService.on_startup(this, _keyeventhandler);
    _foldStateTracker.setChangedCallback(() -> { refresh_config(); });
  }

  @Override
  public void onDestroy() {
    _voicePushToTalkActive = false;
    _doubaoVoiceInput.shutdown();
    _pinyin.close();
    _foldStateTracker.close();
    super.onDestroy();
  }

  private void create_keyboard_view()
  {
    _keyboard_container_view = (ViewGroup)inflate_view(R.layout.keyboard);
    _keyboard_layout_view = (Keyboard2View)_keyboard_container_view.findViewById(R.id.keyboard_view);
    _keyboard_layout_view.setVoiceHost(this);
    _candidates_view = (CandidatesView)_keyboard_container_view.findViewById(R.id.candidates_view);
    _pinyin_candidates_view = _keyboard_container_view.findViewById(R.id.pinyin_candidates_view);
    _pinyin_candidates_view.attachLatinCandidates(_candidates_view);
    _pinyin_candidates_view.attachKeyboard(_keyboard_layout_view,
        _keyboard_container_view.findViewById(R.id.keyboard_panel), this);
    _pinyin_candidates_view.setListener(new PinyinCandidatesView.Listener() {
      public void onCandidateSelected(int index) { _pinyin.selectCandidate(index); }
      public void onCommitRaw() { _pinyin.commitRaw(); }
      public void onMoreCandidates() { _pinyin.showMoreCandidates(); }
      public void onSpellingSelected(int index) { _pinyin.selectSpelling(index); }
      public void onLayoutSwitch() { toggle_pinyin_layout(); }
      public void onDismissCandidates()
      {
        if (_pinyin.isComposing()) _pinyin.cancel();
        else _pinyin.finish();
      }
      public void onVoiceAction(boolean cancel)
      {
        _voicePushToTalkActive = false;
        if (cancel) _doubaoVoiceInput.discard();
        else _doubaoVoiceInput.stop();
      }
    });
    update_voice_view(false);
  }

  private void update_voice_view(boolean announce)
  {
    _keyboard_layout_view.set_voice_input_active(
        _voiceState == DoubaoVoiceInput.State.CONNECTING
        || _voiceState == DoubaoVoiceInput.State.LISTENING);
    int message;
    switch (_voiceState)
    {
      case CONNECTING: message = R.string.voice_status_starting; break;
      case LISTENING: message = R.string.voice_status_listening; break;
      case FINISHING: message = R.string.voice_status_recognizing; break;
      default: message = 0;
    }
    _pinyin_candidates_view.setVoiceStatus(message);
    _pinyin_candidates_view.setVoiceGesture(_voicePushToTalkActive, _cancelVoiceOnRelease);
    if (announce && message != 0 && !_pinyin_candidates_view.isShown())
      _keyboard_layout_view.announceForAccessibility(getString(message));
  }

  private void preparePanel()
  {
    _voicePushToTalkActive = false;
    _doubaoVoiceInput.cancel();
    _pinyin.finish();
    _keyboard_layout_view.reset();
  }

  @Override public void openTools(KeyboardToolsPane.Page page)
  {
    preparePanel();
    if (page == KeyboardToolsPane.Page.EDIT || page == KeyboardToolsPane.Page.TERMINAL)
    {
      closeTools();
      setSpecialLayout(page == KeyboardToolsPane.Page.EDIT ?
          loadNumpad(R.xml.editing) : loadLayout(R.xml.terminal_shortcuts));
      return;
    }
    _tools = new KeyboardToolsPane(_keyboard_container_view.getContext(), this,
        _keyboard_container_view.getHeight(), page, _pinyin.isChinese(), _pinyin.isNineKey());
    setInputView(_tools);
  }

  @Override public void closeTools()
  {
    if (_tools == null) return;
    _tools = null;
    setInputView(_keyboard_container_view);
  }

  private void open_clipboard(String preview)
  {
    preparePanel();
    if (_clipboard_pane == null)
      _clipboard_pane = (ClipboardPaneView)inflate_view(R.layout.clipboard_pane);
    _clipboard_pane.show(_keyboard_container_view.getHeight(),
        () -> setInputView(_keyboard_container_view), _config.editor_config.terminal, preview);
    setInputView(_clipboard_pane);
  }

  @Override public void openPinnedClips()
  {
    open_clipboard(null);
    _clipboard_pane.selectTab(true);
  }

  @Override public void pasteText(String text)
  {
    if (_config.editor_config.terminal && ClipboardHistoryService.needs_terminal_preview(text))
      open_clipboard(text);
    else
    {
      _keyboard_layout_view.reset();
      ClipboardHistoryService.paste(text);
    }
  }

  @Override public void chooseLayout(boolean chinese, boolean nineKey)
  {
    if (!_pinyin.isAvailable()) return;
    _voicePushToTalkActive = false;
    _doubaoVoiceInput.cancel();
    if (chinese) _pinyin.setNineKey(nineKey);
    _pinyin.setChinese(chinese);
    saveInputMode();
    _currentSpecialLayout = null;
    _keyboard_layout_view.setKeyboard(current_layout());
    _keyeventhandler.started();
    refresh_candidates_view();
    closeTools();
  }

  private void toggle_pinyin_layout()
  {
    if (_pinyin.isChinese()) chooseLayout(true, !_pinyin.isNineKey());
  }

  private void toggle_pinyin()
  {
    chooseLayout(!_pinyin.isChinese(), _pinyin.isNineKey());
  }

  InputMethodManager get_imm()
  {
    return (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
  }

  private void refreshSubtypeImm()
  {
    KeyboardData default_layout = null;
    _config.device_locales = DeviceLocales.load(this);
    if (_config.device_locales.default_ != null)
    {
      String layout_name = _config.device_locales.default_.default_layout;
      if (layout_name != null)
        default_layout = LayoutsPreference.layout_of_string(getResources(), layout_name);
    }
    _config.extra_keys_subtype = _config.device_locales.extra_keys();
    if (default_layout == null)
      default_layout = loadLayout(R.xml.latn_qwerty_us);
    _localeTextLayout = default_layout;
  }

  private void refresh_current_dictionary()
  {
    _config.should_show_dictionary_switch =
      (_config.device_locales.installed.size() > 0);
    String dict_name = _dictionaries.get_selected(_config);
    if (dict_name == null)
      dict_name = (_config.device_locales.default_ != null) ?
        _config.device_locales.default_.dictionary : null;
    _dictionaries.set_current_dictionary(_config, dict_name);
  }

  /** Remember and apply the dictionary chosen by the user for the current
      context. */
  private void select_dictionary(String dict_name)
  {
    _dictionaries.set_selected(_config, dict_name);
    refresh_current_dictionary();
    refresh_candidates_view();
  }

  private void refresh_candidates_view()
  {
    boolean should_show =
      !_pinyin.isChinese()
      && _config.suggestions_enabled
      && _config.editor_config.should_show_candidates_view
      && !_config.split_layout;
    _candidates_view.refresh_config(_config);
    if (should_show) _keyeventhandler.dictionary_changed();
    _pinyin_candidates_view.refreshConfig(_config);
    update_pinyin_view();
  }

  private void update_pinyin_view()
  {
    _pinyin_candidates_view.setSpellingOptions(_pinyin.getSpellingOptions());
    _pinyin_candidates_view.setState(_pinyin.isChinese(), _pinyin.isNineKey(), _pinyin.getDisplayText(),
        _pinyin.getCandidates(), _pinyin.hasMoreCandidates());
    _pinyin_candidates_view.setVisibility(_pinyin.isAvailable() && !_config.editor_config.numeric_layout ? View.VISIBLE : View.GONE);
  }

  /** Might re-create the keyboard view. [_keyboard_layout_view.setKeyboard()] and
      [setInputView()] must be called soon after. */
  private void refresh_config()
  {
    int prev_theme = _config.theme;
    _config.refresh(getResources(), _foldStateTracker.isUnfolded(), _dictionaries);
    refresh_current_dictionary();
    // Refreshing the theme config requires re-creating the views
    if (prev_theme != _config.theme)
    {
      create_keyboard_view();
      _tools = null;
      _emojiPane = null;
      _clipboard_pane = null;
      setInputView(_keyboard_container_view);
    }
    // Set keyboard background opacity
    Drawable bg = _keyboard_container_view.getBackground().mutate();
    bg.setAlpha(_config.keyboardOpacity);
    _keyboard_container_view.setBackground(bg);
    _keyboard_layout_view.reset();
    refresh_candidates_view();
  }

  private KeyboardData refresh_special_layout()
  {
    if (_config.editor_config.numeric_layout)
    {
      switch (_config.selected_number_layout)
      {
        case PIN:
          return loadPinentry(_config.orientation_landscape ?
              R.xml.pin_landscape : R.xml.pin);
        case NUMBER:
          return loadNumericLayout();
      }
    }
    return null;
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting)
  {
    _voicePushToTalkActive = false;
    _doubaoVoiceInput.cancel();
    _tools = null;
    if (!restarting) _terminalRowOverride = null;
    _config.editor_config.refresh(info, getResources());
    _config.shouldOfferVoiceTyping = UserManagerCompat.isUserUnlocked(this);
    // The server re-ranks the transcript with the text around the cursor and
    // the target package: feed both into the ASR session on every start.
    _doubaoVoiceInput.setEditorInfo(info, _config.editor_config.terminal);
    _doubaoVoiceInput.setAppPackage(info != null ? info.packageName : null);
    _pinyin.start(info, !_config.editor_config.terminal && _preferences.getBoolean("chinese_mode", true),
        _preferences.getBoolean("chinese_nine_key", false), _config.editor_config.terminal);
    _config.editor_config.pinyin_available = _pinyin.isAvailable();
    refresh_config();
    _currentSpecialLayout = refresh_special_layout();
    _keyboard_layout_view.setKeyboard(current_layout());
    _keyeventhandler.started();
    setInputView(_keyboard_container_view);
    update_selection(info.initialSelStart, info.initialSelEnd);
    Logs.debug_startup_input_view(info, _config);
    if (_startVoiceAfterPermission)
    {
      _startVoiceAfterPermission = false;
      if (has_record_audio_permission())
        _handler.post(() -> start_doubao_voice_input());
    }
  }

  @Override
  public void setExtractViewShown(boolean shown){
      super.setExtractViewShown(false);
  }

  @Override
  public void setInputView(View v)
  {
    // Android replaces the view's layout parameters when it attaches the pane.
    ViewGroup.LayoutParams layout = v.getLayoutParams();
    int requestedHeight = layout == null ? ViewGroup.LayoutParams.WRAP_CONTENT : layout.height;
    ViewParent parent = v.getParent();
    if (parent != null && parent instanceof ViewGroup)
      ((ViewGroup)parent).removeView(v);
    super.setInputView(v);
    _keyboard_layout_view.applyNavigationBar(getWindow().getWindow());
    if (requestedHeight >= 0)
      updateLayoutHeightOf(v, requestedHeight);
    updateSoftInputWindowLayoutParams();
    v.requestApplyInsets();
  }

  @Override
  public void updateFullscreenMode() {
    super.updateFullscreenMode();
    updateSoftInputWindowLayoutParams();
  }

  private void updateSoftInputWindowLayoutParams() {
    final Window window = getWindow().getWindow();
    // On API >= 35, Keyboard2View behaves as edge-to-edge
    // APIs 30 to 34 have visual artifact when edge-to-edge is enabled
    if (VERSION.SDK_INT >= 35)
    {
      WindowManager.LayoutParams wattrs = window.getAttributes();
      wattrs.layoutInDisplayCutoutMode =
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
      // Allow to draw behind system bars
      wattrs.setFitInsetsTypes(0);
      window.setDecorFitsSystemWindows(false);
    }
    updateLayoutHeightOf(window, ViewGroup.LayoutParams.MATCH_PARENT);
    final View inputArea = window.findViewById(android.R.id.inputArea);

    updateLayoutHeightOf(
            (View) inputArea.getParent(),
            isFullscreenMode()
                    ? ViewGroup.LayoutParams.MATCH_PARENT
                    : ViewGroup.LayoutParams.WRAP_CONTENT);
    updateLayoutGravityOf((View) inputArea.getParent(), Gravity.BOTTOM);

  }

  private static void updateLayoutHeightOf(final Window window, final int layoutHeight) {
    final WindowManager.LayoutParams params = window.getAttributes();
    if (params != null && params.height != layoutHeight) {
      params.height = layoutHeight;
      window.setAttributes(params);
    }
  }

  private static void updateLayoutHeightOf(final View view, final int layoutHeight) {
    final ViewGroup.LayoutParams params = view.getLayoutParams();
    if (params != null && params.height != layoutHeight) {
      params.height = layoutHeight;
      view.setLayoutParams(params);
    }
  }

  private static void updateLayoutGravityOf(final View view, final int layoutGravity) {
    final ViewGroup.LayoutParams lp = view.getLayoutParams();
    if (lp instanceof LinearLayout.LayoutParams) {
      final LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) lp;
      if (params.gravity != layoutGravity) {
        params.gravity = layoutGravity;
        view.setLayoutParams(params);
      }
    } else if (lp instanceof FrameLayout.LayoutParams) {
      final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) lp;
      if (params.gravity != layoutGravity) {
        params.gravity = layoutGravity;
        view.setLayoutParams(params);
      }
    }
  }

  @Override
  public void onCurrentInputMethodSubtypeChanged(InputMethodSubtype subtype)
  {
    _pinyin.finish();
    refreshSubtypeImm();
    refresh_current_dictionary();
    refresh_candidates_view();
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  @Override
  public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd)
  {
    super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
    _doubaoVoiceInput.cancelForSelectionChange(newSelStart, newSelEnd, candidatesStart, candidatesEnd);
    _pinyin.selectionUpdated(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
    _keyeventhandler.selection_updated(oldSelStart, newSelStart, newSelEnd);
    update_selection(newSelStart, newSelEnd);
  }

  private void update_selection(int start, int end)
  {
    boolean selected = _config.editor_config.selection_mode_enabled
        && start >= 0 && end >= 0 && start != end;
    _pinyin_candidates_view.toolbar.setSelection(selected);
    _keyboard_layout_view.set_selection_state(selected);
  }

  @Override
  public boolean onKeyUp(int keyCode, KeyEvent event)
  {
    if (keyCode == KeyEvent.KEYCODE_BACK && event.isTracking() && !event.isCanceled())
    {
      if (_doubaoVoiceInput.isActive())
      {
        _doubaoVoiceInput.discard();
        return true;
      }
      if (_clipboard_pane != null && _clipboard_pane.isShown())
        return _clipboard_pane.onBackPressed();
      if (_emojiPane != null && _emojiPane.isShown())
      {
        setInputView(_keyboard_container_view);
        return true;
      }
      if (_tools != null)
      {
        _tools.back();
        return true;
      }
      if (_pinyin_candidates_view.dismissReadingMenu() || _pinyin_candidates_view.closeExpanded())
        return true;
      if (_currentSpecialLayout != null && !_config.editor_config.numeric_layout)
      {
        setSpecialLayout(null);
        return true;
      }
    }
    return super.onKeyUp(keyCode, event);
  }

  @Override
  public void onFinishInputView(boolean finishingInput)
  {
    _voicePushToTalkActive = false;
    _doubaoVoiceInput.cancel();
    _pinyin.finish();
    _pinyin_candidates_view.dismissReadingMenu();
    _pinyin_candidates_view.closeExpanded();
    _tools = null;
    super.onFinishInputView(finishingInput);
    _keyboard_layout_view.reset();
  }

  @Override
  public void onFinishInput()
  {
    _pinyin.finish();
    _pinyin.resetWithoutEditor();
    super.onFinishInput();
  }

  private boolean has_record_audio_permission()
  {
    return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
      == PackageManager.PERMISSION_GRANTED;
  }

  private void toggle_doubao_voice_input()
  {
    _voicePushToTalkActive = false;
    if (_doubaoVoiceInput.isActive())
    {
      run_doubao_voice_action(() -> _doubaoVoiceInput.toggle());
      return;
    }
    if (!has_record_audio_permission())
    {
      _startVoiceAfterPermission = true;
      Intent intent = new Intent(this, VoicePermissionActivity.class);
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      startActivity(intent);
      return;
    }
    _startVoiceAfterPermission = false;
    run_doubao_voice_action(() -> _doubaoVoiceInput.start());
  }

  private void start_doubao_voice_input()
  {
    _voicePushToTalkActive = false;
    run_doubao_voice_action(() -> _doubaoVoiceInput.start());
  }

  private void start_doubao_voice_hold()
  {
    if (_doubaoVoiceInput.isActive())
    {
      Log.i("Unexpected/DoubaoASR", "voice_hold_ignored_already_active");
      return;
    }
    if (!has_record_audio_permission())
    {
      _startVoiceAfterPermission = false;
      Intent intent = new Intent(this, VoicePermissionActivity.class);
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      startActivity(intent);
      return;
    }
    run_doubao_voice_action(() -> {
      _doubaoVoiceInput.start();
      _voicePushToTalkActive = true;
      _pinyin_candidates_view.setVoiceGesture(true, false);
    });
  }

  @Override public void onVoiceSwipe(boolean cancel)
  {
    if (!_voicePushToTalkActive || _cancelVoiceOnRelease == cancel) return;
    _cancelVoiceOnRelease = cancel;
    _pinyin_candidates_view.setVoiceGesture(true, cancel);
    VibratorCompat.vibrate(_keyboard_layout_view, _config);
  }

  private void stop_doubao_voice_hold()
  {
    if (!_voicePushToTalkActive)
      return;
    _voicePushToTalkActive = false;
    if (_cancelVoiceOnRelease) _doubaoVoiceInput.discard();
    else run_doubao_voice_action(() -> _doubaoVoiceInput.stop());
  }

  private void run_doubao_voice_action(Runnable action)
  {
    try
    {
      _pinyin.finish();
      action.run();
    }
    catch (RuntimeException error)
    {
      Log.e("Unexpected/DoubaoASR", "Voice input action failed", error);
      Toast.makeText(this,
          getString(R.string.toast_voice_input_failed,
            error.getMessage() == null
              ? error.getClass().getSimpleName() : error.getMessage()),
          Toast.LENGTH_LONG).show();
    }
  }

  @Override
  public void onSharedPreferenceChanged(SharedPreferences _prefs, String _key)
  {
    if (KeyboardToolbar.BUTTONS_PREF.equals(_key))
    {
      _pinyin_candidates_view.toolbar.refreshShortcuts();
      return;
    }
    if ("chinese_mode".equals(_key))
    {
      boolean chinese = _prefs.getBoolean(_key, true);
      if (!_pinyin.isAvailable() || _config.editor_config.terminal || chinese == _pinyin.isChinese()) return;
      _pinyin.setChinese(chinese);
    }
    if ("chinese_nine_key".equals(_key))
    {
      boolean nine = _prefs.getBoolean(_key, false);
      if (nine == _pinyin.isNineKey()) return;
      _pinyin.setNineKey(nine);
    }
    if ("terminal_toolbar".equals(_key)) _terminalRowOverride = null;
    refresh_config();
    if ("layouts".equals(_key))
    {
      int selected = _config.get_current_layout();
      if (selected >= _config.layouts.size()) selected = 0;
      KeyboardData selectedLayout = _config.layouts.get(selected);
      if (selectedLayout == loadLayout(R.xml.zh_pinyin) || selectedLayout == loadLayout(R.xml.zh_pinyin_9key))
      {
        _pinyin.setNineKey(selectedLayout == loadLayout(R.xml.zh_pinyin_9key));
        _preferences.edit().putBoolean("chinese_nine_key", _pinyin.isNineKey()).apply();
        _pinyin.setChinese(true);
        _preferences.edit().putBoolean("chinese_mode", true).apply();
        _keyeventhandler.started();
      }
    }
    _keyboard_layout_view.setKeyboard(current_layout());
  }

  @Override
  public boolean onEvaluateFullscreenMode()
  {
    /* Entirely disable fullscreen mode. */
    return false;
  }

  @Override
  public boolean onEvaluateInputViewShown()
  {
    // Since Android 16, this method returns [false] for unknown reasons.
    if (super.onEvaluateInputViewShown())
      return true;
    if (getResources().getConfiguration().hardKeyboardHidden
        == Configuration.HARDKEYBOARDHIDDEN_NO
        && _config.physical_keyboard_hide)
    {
      Logs.debug("Physical keyboard is present");
      return false;
    }
    return true;
  }

  public void launch_dictionaries_activity()
  {
    start_activity(DictionariesActivity.class);
  }

  void start_activity(Class cls)
  {
    Intent intent = new Intent(this, cls);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(intent);
  }

  /** Not static */
  public class Receiver implements KeyEventHandler.IReceiver,
         DoubaoVoiceInput.Host, PinyinInput.Host,
         KeyValue.Stateful.Symbol_provider, DictionarySwitcher.Callback
  {
    public void handle_event_key(KeyValue.Event ev)
    {
      switch (ev)
      {
        case CONFIG:
          start_activity(SettingsActivity.class);
          break;

        case SWITCH_TEXT:
          _currentSpecialLayout = null;
          _keyboard_layout_view.setKeyboard(current_layout());
          break;

        case SWITCH_PINYIN:
          toggle_pinyin();
          break;

        case SWITCH_PINYIN_LAYOUT:
          toggle_pinyin_layout();
          break;

        case SWITCH_NUMERIC:
          setSpecialLayout(loadNumericLayout());
          break;

        case SWITCH_SYMBOLS:
        case SWITCH_EMOJI:
          preparePanel();
          if (_emojiPane == null) _emojiPane = (EmojiPaneView)inflate_view(R.layout.emoji_pane);
          _emojiPane.show(_keyboard_container_view.getHeight(), ev == KeyValue.Event.SWITCH_SYMBOLS,
              _pinyin.isChinese(), _config.editor_config.terminal);
          setInputView(_emojiPane);
          break;

        case SWITCH_CLIPBOARD:
          open_clipboard(null);
          break;

        case SWITCH_BACK_EMOJI:
        case SWITCH_BACK_CLIPBOARD:
          setInputView(_keyboard_container_view);
          break;

        case CHANGE_METHOD_PICKER:
          get_imm().showInputMethodPicker();
          break;

        case CHANGE_METHOD_PREV:
          if (VERSION.SDK_INT < 28)
            get_imm().switchToLastInputMethod(getConnectionToken());
          else
            switchToPreviousInputMethod();
          break;

        case CHANGE_METHOD_NEXT:
          if (VERSION.SDK_INT < 28)
            get_imm().switchToNextInputMethod(getConnectionToken(), false);
          else
            switchToNextInputMethod(false);
          break;

        case ACTION:
          InputConnection conn = getCurrentInputConnection();
          if (conn != null)
            conn.performEditorAction(_config.editor_config.actionId);
          break;

        case SWITCH_FORWARD:
          incrTextLayout(1);
          break;

        case SWITCH_BACKWARD:
          incrTextLayout(-1);
          break;

        case SWITCH_GREEKMATH:
          setSpecialLayout(loadNumpad(R.xml.greekmath));
          break;

        case CAPS_LOCK:
          set_shift_state(true, true);
          break;

        case SWITCH_VOICE_TYPING:
          Log.i("Unexpected/DoubaoASR", "voice_key_event=toggle");
          toggle_doubao_voice_input();
          break;

        case SWITCH_VOICE_TYPING_CHOOSER:
          Log.i("Unexpected/DoubaoASR", "voice_key_event=hold_start");
          start_doubao_voice_hold();
          break;

        case STOP_VOICE_TYPING_HOLD:
          Log.i("Unexpected/DoubaoASR", "voice_key_event=hold_stop");
          stop_doubao_voice_hold();
          break;

        case HIDE_SELF:
          Keyboard2.this.requestHideSelf(0);
          break;

        case CHANGE_DICTIONARY:
          new DictionarySwitcher(Keyboard2.this, _dictionaries, this).choose();
          break;
      }
    }

    public void set_shift_state(boolean state, boolean lock)
    {
      _keyboard_layout_view.set_shift_state(state, lock);
    }

    public void set_compose_pending(boolean pending)
    {
      _keyboard_layout_view.set_compose_pending(pending);
    }

    public void selection_state_changed(boolean selection_is_ongoing)
    {
      _pinyin_candidates_view.toolbar.setSelection(selection_is_ongoing);
      _keyboard_layout_view.set_selection_state(selection_is_ongoing);
    }

    public InputConnection getCurrentInputConnection()
    {
      return Keyboard2.this.getCurrentInputConnection();
    }

    public void onVoiceStateChanged(DoubaoVoiceInput.State state)
    {
      _voiceState = state;
      if (state == DoubaoVoiceInput.State.IDLE)
      {
        _voicePushToTalkActive = false;
        _cancelVoiceOnRelease = false;
      }
      update_voice_view(true);
    }

    public void onVoiceLevel(float level)
    {
      _pinyin_candidates_view.setVoiceLevel(level);
    }

    public void onTerminalTranscript(String text, boolean complete)
    {
      if (!complete) _pinyin_candidates_view.setTerminalTranscript(text);
      else if (ClipboardHistoryService.needs_terminal_preview(text)) open_clipboard(text);
      else _keyeventhandler.send_text(text);
    }

    public void onVoiceFailure(String message)
    {
      Toast.makeText(Keyboard2.this,
          getApplicationContext().getString(R.string.toast_voice_input_failed, message),
          Toast.LENGTH_LONG).show();
    }

    public Handler getHandler()
    {
      return _handler;
    }

    public void set_suggestions(Suggestions suggestions)
    {
      if (_config.suggestions_enabled && !_pinyin.isChinese() && !_config.split_layout
          && _config.editor_config.should_show_candidates_view)
        _candidates_view.set_candidates(suggestions);
    }

    public void pasteTerminalClipboard()
    {
      String text = ClipboardHistoryService.get_service(Keyboard2.this).current_text();
      if (text == null) open_clipboard(null);
      else pasteText(text);
    }

    public void beforeManualInput()
    {
      _pinyin_candidates_view.toolbar.hideOffer(true);
      _voicePushToTalkActive = false;
      _doubaoVoiceInput.finishForManualInput();
    }

    public void onPinyinChanged()
    {
      update_pinyin_view();
    }

    public String provide_stateful_key_symbol(KeyValue.Stateful q)
    {
      if (q == KeyValue.Stateful.Toggle_pinyin)
        return !_pinyin.isAvailable() ? "" : getString(_pinyin.isChinese()
            ? R.string.pinyin_mode_chinese : R.string.pinyin_mode_english);
      if (_pinyin.isChinese())
      {
        int index;
        switch (q)
        {
          case Complete_first: index = 0; break;
          case Complete_second: index = 1; break;
          case Complete_third: index = 2; break;
          default: return "";
        }
        List<String> candidates = _pinyin.getCandidates();
        return index < candidates.size() ? candidates.get(index) : "";
      }
      switch (q)
      {
        case Complete_first: return _suggestions.suggestions[0];
        case Complete_second: return _suggestions.suggestions[1];
        case Complete_third: return _suggestions.suggestions[2];
        case Complete_emoji: return _suggestions.emoji_suggestion;
      }
      return "";
    }

    public void on_change_dictionary(String dict_name)
    {
      select_dictionary(dict_name);
    }

    public void launch_dictionaries_activity()
    {
      Keyboard2.this.launch_dictionaries_activity();
    }
  }

  private IBinder getConnectionToken()
  {
    return getWindow().getWindow().getAttributes().token;
  }

  private View inflate_view(int layout)
  {
    return View.inflate(new ContextThemeWrapper(this, _config.theme), layout, null);
  }
}
