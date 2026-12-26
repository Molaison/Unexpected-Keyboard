package juloo.keyboard2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build.VERSION;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

public class Keyboard2View extends View
  implements View.OnTouchListener, Pointers.IPointerEventHandler
{
  private KeyboardData _keyboard;
  private final HashSet<KeyValue> _tapKeys = new HashSet<>();

  /** The key holding the shift key is used to set shift state from
      autocapitalisation. */
  private KeyboardData.Key _shift_key;

  /** Used to add fake pointers. */
  private KeyboardData.Key _compose_key;

  /** Dedicated voice-typing action key. */
  private KeyboardData.Key _voice_key;
  private boolean _voice_input_active;
  private KeyboardToolbar.Host _voiceHost;

  private Pointers _pointers;

  private Pointers.Modifiers _mods;

  private boolean _chinese, _nineKey, _chat;
  private final float _density;
  private final Paint _detail = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Drawable _shiftIcon, _deleteIcon, _enterIcon, _arrowIcon;

  private Config _config;

  private float _keyWidth;
  private float _mainLabelSize;
  private float _subLabelSize;
  private float _marginRight;
  private float _marginLeft;
  private float _marginBottom;
  private int _insets_left = 0;
  private int _insets_right = 0;
  private int _insets_bottom = 0;

  private Theme _theme;
  private Theme.Computed _tc;

  private static RectF _tmpRect = new RectF();
  private final Rect _punctuationBounds = new Rect();

  enum Vertical
  {
    TOP,
    CENTER,
    BOTTOM
  }

  public Keyboard2View(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    _theme = new Theme(getContext(), attrs);
    _density = getResources().getDisplayMetrics().density;
    _shiftIcon = context.getDrawable(R.drawable.ic_kb_shift).mutate();
    _deleteIcon = context.getDrawable(R.drawable.ic_kb_backspace).mutate();
    _enterIcon = context.getDrawable(R.drawable.ic_kb_enter).mutate();
    _arrowIcon = context.getDrawable(R.drawable.ic_kb_arrow).mutate();
    _config = Config.globalConfig();
    _pointers = new Pointers(this, _config);
    setOnTouchListener(this);
    int layout_id = (attrs == null) ? 0 :
      attrs.getAttributeResourceValue(null, "layout", 0);
    if (layout_id == 0)
      reset();
    else
      setKeyboard(KeyboardData.load(getResources(), layout_id));
  }

  /** The same IME window also hosts the symbol, clipboard and tools panes. */
  void applyNavigationBar(Window window)
  {
    if (VERSION.SDK_INT < 35)
      window.setNavigationBarColor(VERSION.SDK_INT < 26 && _theme.isLightNavBar
          ? android.graphics.Color.BLACK : _theme.colorNavBar);
    androidx.core.view.WindowCompat.getInsetsController(window, window.getDecorView())
        .setAppearanceLightNavigationBars(_theme.isLightNavBar);
  }

  public void setKeyboard(KeyboardData kw)
  {
    _keyboard = kw;
    _tapKeys.clear();
    for (KeyboardData.Row row : kw.rows)
      for (KeyboardData.Key key : row.keys) _tapKeys.add(key.keys[0]);
    _shift_key = _keyboard.findKeyWithValue(KeyValue.SHIFT);
    _compose_key = _keyboard.findKeyWithValue(KeyValue.COMPOSE);
    _voice_key =
      _keyboard.findKeyWithValue(KeyValue.getKeyByName("voice_typing"));
    KeyModifier.set_modmap(_keyboard.modmap);
    reset();
  }

  /** Shared controls for symbols, emoji and consecutive pastes. */
  void setPanelControls()
  {
    setKeyboard(KeyboardData.load(getResources(), R.xml.emoji_bottom_row)
        .mapKeys(new KeyboardData.MapKeyValues() {
          public KeyValue apply(KeyValue key, boolean localized) { return LayoutModifier.modify_key(key); }
        }));
  }

  public void reset()
  {
    if (_mods != null && _mods.size() > 0)
      _config.handler.mods_changed(Pointers.Modifiers.EMPTY);
    _mods = Pointers.Modifiers.EMPTY;
    _pointers.clear();
    requestLayout();
    invalidate();
  }

  public void setChinese(boolean value, boolean nineKey, boolean chat)
  {
    _pointers.showSwipeGuide = chat && _config.key_preview && !_config.editor_config.private_input
        && !"all".equals(_config.swipe_hints);
    if (_chinese == value && _nineKey == nineKey && _chat == chat) return;
    _chinese = value;
    _nineKey = nineKey;
    _chat = chat;
    invalidate();
  }

  @Override protected void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    if (_keyboard != null) KeyModifier.set_modmap(_keyboard.modmap);
  }

  void set_fake_ptr_latched(KeyboardData.Key key, KeyValue kv, boolean latched,
      boolean lock)
  {
    if (_keyboard == null || key == null)
      return;
    _pointers.set_fake_pointer_state(key, kv, latched, lock);
  }

  /** Called by auto-capitalisation. */
  public void set_shift_state(boolean latched, boolean lock)
  {
    set_fake_ptr_latched(_shift_key, KeyValue.SHIFT, latched, lock);
  }

  /** Called from [KeyEventHandler]. */
  public void set_compose_pending(boolean pending)
  {
    set_fake_ptr_latched(_compose_key, KeyValue.COMPOSE, pending, false);
  }

  public void set_voice_input_active(boolean active)
  {
    _voice_input_active = active;
    invalidate();
  }

  void setVoiceHost(KeyboardToolbar.Host host) { _voiceHost = host; }

  @Override public void onVoiceSwipe(boolean cancel)
  {
    if (_voice_input_active && _voiceHost != null) _voiceHost.onVoiceSwipe(cancel);
  }

  /** Called from [Keybard2.onUpdateSelection].  */
  public void set_selection_state(boolean selection_state)
  {
    if (_config.editor_config.selection_mode_enabled)
      set_fake_ptr_latched(KeyboardData.Key.EMPTY,
          KeyValue.SELECTION_MODE, selection_state, true);
  }

  public KeyValue modifyKey(KeyValue k, Pointers.Modifiers mods)
  {
    return KeyModifier.modify(k, mods);
  }

  public void onPointerDown(KeyValue k, boolean isSwipe)
  {
    updateFlags();
    _config.handler.key_down(k, isSwipe);
    invalidate();
    vibrate();
  }

  public void onPointerUp(KeyValue k, Pointers.Modifiers mods)
  {
    // [key_up] must be called before [updateFlags]. The latter might disable
    // flags.
    _config.handler.key_up(k, mods);
    updateFlags();
    invalidate();
  }

  public void onPointerHold(KeyValue k, Pointers.Modifiers mods,
      boolean should_vibrate)
  {
    _config.handler.key_up(k, mods);
    updateFlags();
    if (should_vibrate)
      vibrate();
  }

  public void onPointerFlagsChanged(boolean shouldVibrate)
  {
    updateFlags();
    invalidate();
    if (shouldVibrate)
      vibrate();
  }

  private void updateFlags()
  {
    _mods = _pointers.getModifiers();
    _config.handler.mods_changed(_mods);
  }

  @Override
  public boolean onTouch(View v, MotionEvent event)
  {
    int p;
    switch (event.getActionMasked())
    {
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_POINTER_UP:
        _pointers.onTouchUp(event.getPointerId(event.getActionIndex()));
        break;
      case MotionEvent.ACTION_DOWN:
      case MotionEvent.ACTION_POINTER_DOWN:
        p = event.getActionIndex();
        float tx = event.getX(p);
        float ty = event.getY(p);
        KeyboardData.Key key = getKeyAtPosition(tx, ty);
        if (key != null)
          _pointers.onTouchDown(tx, ty, event.getPointerId(p), key);
        break;
      case MotionEvent.ACTION_MOVE:
        for (p = 0; p < event.getPointerCount(); p++)
          _pointers.onTouchMove(event.getX(p), event.getY(p), event.getPointerId(p));
        break;
      case MotionEvent.ACTION_CANCEL:
        _pointers.onTouchCancel();
        break;
      default:
        return (false);
    }
    return (true);
  }

  private KeyboardData.Row getRowAtPosition(float ty)
  {
    float y = _config.marginTop;
    if (ty < y)
      return null;
    for (KeyboardData.Row row : _keyboard.rows)
    {
      y += (row.shift + row.height) * _tc.row_height;
      if (ty < y)
        return row;
    }
    return null;
  }

  private KeyboardData.Key getKeyAtPosition(float tx, float ty)
  {
    KeyboardData.Row row = getRowAtPosition(ty);
    float x = _marginLeft;
    if (row == null || tx < x || tx >= getWidth() - _marginRight)
      return null;
    // The short A…L row has half a key of empty space on either side.
    // Accept a thumb landing there, while leaving split layouts' centre gaps alone.
    boolean staggered = !row.keys.isEmpty() && row.keys.get(0).shift == 0.5f
        && _keyboard.keysWidth - row.keysWidth == 0.5f;
    for (KeyboardData.Key key : row.keys)
    {
      float xLeft = x + key.shift * _keyWidth;
      float xRight = xLeft + key.width * _keyWidth;
      if (tx < xLeft && !(staggered && x == _marginLeft))
        return null;
      if (tx < xRight)
        return key;
      x = xRight;
    }
    return staggered ? row.keys.get(row.keys.size() - 1) : null;
  }

  private void vibrate()
  {
    VibratorCompat.vibrate(this, _config);
  }

  @Override
  public void onMeasure(int wSpec, int hSpec)
  {
    DisplayMetrics dm = getContext().getResources().getDisplayMetrics();
    int width = resolveSize(dm.widthPixels, wSpec);
    _marginLeft = Math.max(_config.horizontal_margin, _insets_left);
    _marginRight = Math.max(_config.horizontal_margin, _insets_right);
    _marginBottom = _config.margin_bottom + _insets_bottom;
    _keyWidth = (width - _marginLeft - _marginRight) / _keyboard.keysWidth;
    _tc = new Theme.Computed(_theme, _config, _keyWidth, _keyboard);
    // Compute the size of labels based on the width or the height of keys. The
    // margin around keys is taken into account. Keys normal aspect ratio is
    // assumed to be 3/2 for a 10 columns layout. It's generally more, the
    // width computation is useful when the keyboard is unusually high.
    float labelBaseSize = Math.min(
        _tc.row_height - _tc.vertical_margin,
        (width / 10 - _tc.horizontal_margin) * 3/2
        ) * _config.characterSize;
    _mainLabelSize = labelBaseSize * (_theme.keyDepth > 0 ? .395f : _config.labelTextSize);
    _subLabelSize = labelBaseSize * (_theme.keyDepth > 0 ? .186f : _config.sublabelTextSize);
    int height =
      (int)(_tc.row_height * _keyboard.keysHeight
          + _config.marginTop + _marginBottom);
    setMeasuredDimension(width, height);
  }

  Rect _cached_exclusion_rect = new Rect();
  List<Rect> _cached_exclusion_rects = Arrays.asList(_cached_exclusion_rect);
  @Override
  public void onLayout(boolean changed, int left, int top, int right, int bottom)
  {
    if (!changed)
      return;
    // Since SDK 30, this is done automatically:
    // https://android.googlesource.com/platform/frameworks/base/+/android11-release/core/java/android/inputmethodservice/InputMethodService.java#852
    if (VERSION.SDK_INT == 29)
    {
      // Disable the back-gesture on the keyboard area
      _cached_exclusion_rect.set(
          left + (int)_marginLeft,
          top + (int)_config.marginTop,
          right - (int)_marginRight,
          bottom - (int)_marginBottom);
      setSystemGestureExclusionRects(_cached_exclusion_rects);
    }
  }

  @Override
  public WindowInsets onApplyWindowInsets(WindowInsets wi)
  {
    // LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS is set in [Keyboard2#updateSoftInputWindowLayoutParams] for SDK_INT >= 35.
    if (VERSION.SDK_INT < 35)
      return wi;
    int insets_types =
      WindowInsets.Type.systemBars()
      | WindowInsets.Type.displayCutout();
    Insets insets = wi.getInsets(insets_types);
    if (_insets_left != insets.left || _insets_right != insets.right || _insets_bottom != insets.bottom)
    {
      _insets_left = insets.left;
      _insets_right = insets.right;
      _insets_bottom = insets.bottom;
      requestLayout();
    }
    return WindowInsets.CONSUMED;
  }

  /** Horizontal and vertical position of the 9 indexes. */
  static final Paint.Align[] LABEL_POSITION_H = new Paint.Align[]{
    Paint.Align.CENTER, Paint.Align.LEFT, Paint.Align.RIGHT, Paint.Align.LEFT,
    Paint.Align.RIGHT, Paint.Align.LEFT, Paint.Align.RIGHT,
    Paint.Align.CENTER, Paint.Align.CENTER
  };

  static final Vertical[] LABEL_POSITION_V = new Vertical[]{
    Vertical.CENTER, Vertical.TOP, Vertical.TOP, Vertical.BOTTOM,
    Vertical.BOTTOM, Vertical.CENTER, Vertical.CENTER, Vertical.TOP,
    Vertical.BOTTOM
  };

  @Override
  protected void onDraw(Canvas canvas)
  {
    if (_tc.keyboard_background_paint != null)
      canvas.drawRect(0, 0, getWidth(), getHeight(), _tc.keyboard_background_paint);

    KeyValue preview = null;
    KeyboardData.Key guide = null;
    float previewX = 0, previewY = 0;
    float y = _tc.margin_top;
    for (KeyboardData.Row row : _keyboard.rows)
    {
      y += row.shift * _tc.row_height;
      float x = _marginLeft + _tc.margin_left;
      float keyH = row.height * _tc.row_height - _tc.vertical_margin;
      for (KeyboardData.Key k : row.keys)
      {
        x += k.shift * _keyWidth;
        float keyW = _keyWidth * k.width - _tc.horizontal_margin;
        boolean down = _pointers.isKeyDown(k) || (_voice_input_active && k == _voice_key);
        KeyValue center = modifyKey(k.keys[0], _mods);
        boolean primary = _theme.colorKeyPrimary != 0 && isReturnKey(center);
        Theme.Computed.Key style;
        if (down) style = _tc.key_activated;
        else switch (k.role)
        {
          case Action: style = _tc.key_action; break;
          case Space_bar: style = _tc.key_space_bar; break;
          case Suggestion: style = _tc.key_suggestion; break;
          default: style = _tc.key;
        }
        float depth = k.role == KeyboardData.Key.Role.Suggestion ? 0 : _theme.keyDepth;
        float top = down ? y + depth : y;
        float height = keyH - depth;
        if (depth > 0 && !down)
          canvas.drawRoundRect(x, y + depth, x + keyW, y + keyH,
              style.border_radius, style.border_radius, _tc.key_edge);
        if (primary && !down)
          canvas.drawRoundRect(x, top, x + keyW, top + height,
              style.border_radius, style.border_radius, _tc.primary);
        else
          drawKeyFrame(canvas, x, top, keyW, height, style);
        if (center != null)
          drawLabel(canvas, center, x + keyW / 2f, top, keyW, height,
              down, primary && !down, style);
        boolean adaptive = _config.swipe_hints.equals("auto");
        boolean detailed = down || _mods.has(KeyValue.Modifier.FN) || center == null
            || _config.swipe_hints.equals("all") || (adaptive && !_chat)
            || (!adaptive && !center.isPinyinDigit() && (center.getKind() != KeyValue.Kind.Char || !Character.isLetter(center.getChar())));
        for (int i = 1; i < 9; i++)
        {
          KeyValue hint = k.keys[i];
          if (hint == null) continue;
          // The terminal strip duplicates several corner actions. The swipe
          // still works, and holding the key reveals the complete set.
          if (adaptive && !down && _mods.size() == 0 && _tapKeys.contains(hint)) continue;
          if (!detailed && !(adaptive && hint.getKind() == KeyValue.Kind.Modifier)
              && !((adaptive || _config.swipe_hints.equals("numbers"))
                  && hint.getKind() == KeyValue.Kind.Char && Character.isDigit(hint.getChar()))) continue;
          drawSubLabel(canvas, hint, x, top, keyW, height, i, down, primary && !down, style, _subLabelSize);
        }
        drawIndication(canvas, k, x, top, keyW, height, _tc);
        if (down)
        {
          KeyValue value = _pointers.preview(k);
          if (value != null && (value.getKind() == KeyValue.Kind.Char || value.isPinyinDigit()
              || value.getKind() == KeyValue.Kind.String || !value.equals(center)))
          {
            preview = value;
            guide = _pointers.showingGuide(k) ? k : null;
            previewX = x + keyW / 2f;
            previewY = top;
          }
        }
        x += _keyWidth * k.width;
      }
      y += row.height * _tc.row_height;
    }
    if (preview != null && _config.key_preview && !_config.editor_config.private_input
        && getId() == R.id.keyboard_view)
      drawPreview(canvas, preview, previewX, previewY, guide);
  }

  private static boolean isReturnKey(KeyValue value)
  {
    if (value == null) return false;
    return (value.getKind() == KeyValue.Kind.Keyevent && value.getKeyevent() == KeyEvent.KEYCODE_ENTER)
        || (value.getKind() == KeyValue.Kind.Event && value.getEvent() == KeyValue.Event.ACTION);
  }

  private void drawPreview(Canvas canvas, KeyValue kv, float x, float top, KeyboardData.Key guide)
  {
    float half = guide != null ? 45 * _density :
        Math.max(24 * _density, Math.min(38 * _density, _keyWidth * .7f));
    x = Math.max(half + _marginLeft, Math.min(x, getWidth() - _marginRight - half));
    float h = guide != null ? Math.min(54 * _density, _tc.row_height + 4 * _density)
        : Math.min(48 * _density, _tc.row_height);
    float y = top - h - 4 * _density;
    float radius = 9 * _density;
    _detail.setStyle(Paint.Style.FILL);
    _detail.setColor(_theme.colorKey);
    _detail.setShadowLayer(5 * _density, 0, _density, 0x43000000);
    canvas.drawRoundRect(x - half, y, x + half, y + h, radius, radius, _detail);
    _detail.clearShadowLayer();
    if (guide != null)
    {
      for (int i = 1; i < 9; i++)
        if (guide.keys[i] != null)
          drawSubLabel(canvas, guide.keys[i], x - half, y, half * 2, h, i,
              false, false, _tc.key, 13 * _density);
    }
    float size = Math.min(30 * _density, h * (guide != null ? .46f : .65f));
    Paint p = _tc.key.label_paint(kv.hasFlagsAny(KeyValue.FLAG_KEY_FONT),
        guide != null ? _theme.activatedColor : _theme.labelColor,
        kv.hasFlagsAny(KeyValue.FLAG_SMALLER_FONT) ? size * .68f : size);
    drawCenteredLabel(canvas, displayString(kv), x, y + h / 2, p, half * 1.72f);
  }

  /** Draw borders and background of the key. */
  void drawKeyFrame(Canvas canvas, float x, float y, float keyW, float keyH,
      Theme.Computed.Key tc)
  {
    float r = tc.border_radius;
    float w = tc.border_width;
    float padding = w / 2.f;
    _tmpRect.set(x + padding, y + padding, x + keyW - padding, y + keyH - padding);
    canvas.drawRoundRect(_tmpRect, r, r, tc.bg_paint);
    if (w > 0.f)
    {
      float overlap = r - r * 0.85f + w; // sin(45°)
      drawBorder(canvas, x, y, x + overlap, y + keyH, tc.border_left_paint, tc);
      drawBorder(canvas, x + keyW - overlap, y, x + keyW, y + keyH, tc.border_right_paint, tc);
      drawBorder(canvas, x, y, x + keyW, y + overlap, tc.border_top_paint, tc);
      drawBorder(canvas, x, y + keyH - overlap, x + keyW, y + keyH, tc.border_bottom_paint, tc);
    }
  }

  /** Clip to draw a border at a time. This allows to call [drawRoundRect]
      several time with the same parameters but a different Paint. */
  void drawBorder(Canvas canvas, float clipl, float clipt, float clipr,
      float clipb, Paint paint, Theme.Computed.Key tc)
  {
    float r = tc.border_radius;
    canvas.save();
    canvas.clipRect(clipl, clipt, clipr, clipb);
    canvas.drawRoundRect(_tmpRect, r, r, paint);
    canvas.restore();
  }

  private int labelColor(KeyValue k, boolean isKeyDown, boolean sublabel)
  {
    if (_voice_input_active
        && k.getKind() == KeyValue.Kind.Event
        && k.getEvent() == KeyValue.Event.SWITCH_VOICE_TYPING)
      return _theme.lockedColor;
    if (isKeyDown)
    {
      int flags = _pointers.getKeyFlags(k);
      if (flags != -1)
      {
        if ((flags & Pointers.FLAG_P_LOCKED) != 0)
          return _theme.lockedColor;
        return _theme.activatedColor;
      }
      return _theme.pressedColor;
    }
    if (_theme.keyDepth > 0 && !k.hasFlagsAny(KeyValue.FLAG_GREYED))
      return sublabel ? _theme.colorKeyHint : _theme.labelColor;
    if (k.hasFlagsAny(KeyValue.FLAG_SECONDARY | KeyValue.FLAG_GREYED))
    {
      if (k.hasFlagsAny(KeyValue.FLAG_GREYED))
        return _theme.greyedLabelColor;
      return _theme.secondaryLabelColor;
    }
    return sublabel ? _theme.subLabelColor : _theme.labelColor;
  }

  private String displayString(KeyValue kv)
  {
    if (kv.getKind() == KeyValue.Kind.Event)
      switch (kv.getEvent())
      {
        case SWITCH_NUMERIC: return "123";
        case SWITCH_SYMBOLS: return getResources().getString(_chat ? R.string.kb_symbols : R.string.kb_symbols_key);
        case SWITCH_PINYIN_LAYOUT: return _nineKey ? "26" : "9";
      }
    String label = kv.getString();
    // The pinyin legends use capitals. PinyinInput still receives lowercase.
    if (_chinese && kv.getKind() == KeyValue.Kind.Char && kv.getChar() >= 'a'
        && kv.getChar() <= 'z' && label.length() == 1)
      return String.valueOf(Character.toUpperCase(kv.getChar()));
    return label;
  }

  private void drawLabel(Canvas canvas, KeyValue kv, float x, float y,
      float keyW, float keyH, boolean down, boolean primary, Theme.Computed.Key tc)
  {
    float mid = y + keyH / 2;
    float size = Math.min(_mainLabelSize, keyH * .62f);
    int color = primary ? Color.WHITE : labelColor(kv, down, false);
    int flags = down ? _pointers.getKeyFlags(kv) : -1;
    if (flags != -1 && (flags & Pointers.FLAG_P_LOCKED) != 0)
    {
      float w = Math.min(size * .36f, keyW * .27f);
      _detail.setColor(color);
      canvas.drawRoundRect(x - w, y + keyH - 4 * _density, x + w, y + keyH - 2 * _density,
          _density, _density, _detail);
    }
    if (kv.getKind() == KeyValue.Kind.Stateful && kv.getStateful() == KeyValue.Stateful.Toggle_pinyin)
    {
      drawLanguage(canvas, x, mid, Math.min(size, keyW * .68f), color, tc);
      return;
    }
    if (kv.getKind() == KeyValue.Kind.Editing && kv.getEditing() == KeyValue.Editing.SPACE_BAR
        && _voice_key != null && _config.space_voice && !_config.editor_config.private_input)
    {
      _detail.setColor(_voice_input_active ? _theme.activatedColor : _theme.colorKeyHint);
      float bar = Math.min(size, keyW * .55f) / 16;
      for (int i = -2; i <= 2; i++)
      {
        float h = (i == 0 ? 5 : Math.abs(i) == 1 ? 3 : 1.6f) * bar;
        float left = x + i * bar * 3.2f - bar;
        canvas.drawRoundRect(left, mid - h, left + 2 * bar, mid + h, bar, bar, _detail);
      }
      return;
    }
    if (drawKeyIcon(canvas, kv, x, mid, Math.min(size * 1.14f, keyW * .76f), color)) return;
    boolean special = kv.hasFlagsAny(KeyValue.FLAG_KEY_FONT);
    String label = displayString(kv);
    if (kv.getKind() == KeyValue.Kind.Keyevent && kv.getKeyevent() == KeyEvent.KEYCODE_TAB)
    {
      label = "Tab";
      special = false;
    }
    if (kv.getKind() == KeyValue.Kind.Char && kv.getChar() == '\'' && _nineKey)
    {
      label = getResources().getString(R.string.kb_separate);
      size *= .72f;
    }
    if (kv.isPinyinDigit()) size *= .87f;
    else if (kv.hasFlagsAny(KeyValue.FLAG_SMALLER_FONT)) size *= .74f;
    if (kv.getKind() == KeyValue.Kind.Macro && label.startsWith("Ctrl+"))
      size = Math.min(size, 13.5f * _density);
    int action = editLabel(kv);
    if (action != 0)
    {
      label = getResources().getString(action);
      special = false;
      size = Math.min(size, 15f * _density);
    }
    Paint p = tc.label_paint(special, color, size);
    drawCenteredLabel(canvas, label, x, mid, p, keyW - 2f * _config.keyPadding);
  }

  private void drawCenteredLabel(Canvas canvas, String label, float x, float mid,
      Paint p, float width)
  {
    // CJK punctuation occupies the lower left of a full-width em. Centre the
    // visible mark on the key while still committing the original character.
    if (label.equals("，") || label.equals("。") || label.equals("、"))
    {
      p.setTextAlign(Paint.Align.LEFT);
      p.getTextBounds(label, 0, 1, _punctuationBounds);
      canvas.drawText(label, x - _punctuationBounds.exactCenterX(),
          mid + p.getTextSize() * .12f - _punctuationBounds.exactCenterY(), p);
      p.setTextAlign(Paint.Align.CENTER);
      return;
    }
    drawFittedLabel(canvas, label, x, mid - (p.ascent() + p.descent()) / 2f, p, width);
  }

  private static int editLabel(KeyValue key)
  {
    if (key.getKind() == KeyValue.Kind.Event && key.getEvent() == KeyValue.Event.SWITCH_CLIPBOARD)
      return R.string.ux_clipboard;
    if (key.getKind() != KeyValue.Kind.Editing) return 0;
    switch (key.getEditing())
    {
      case SELECT_ALL: return R.string.kb_select_all;
      case COPY: return R.string.kb_copy;
      case CUT: return R.string.kb_cut;
      case PASTE: return R.string.ux_paste;
      case UNDO: return R.string.ux_undo;
      case REDO: return R.string.kb_redo;
      case DELETE_WORD: return R.string.kb_delete_word;
      default: return 0;
    }
  }

  private void drawLanguage(Canvas canvas, float x, float y, float size,
      int color, Theme.Computed.Key tc)
  {
    Paint text = tc.label_paint(false, color, size * .63f);
    canvas.drawText(_chinese ? "中" : "英", x - size * .2f, y + size * .04f, text);
    text.setColor(_theme.subLabelColor);
    text.setTextSize(size * .49f);
    canvas.drawText(_chinese ? "英" : "中", x + size * .26f, y + size * .47f, text);
    _detail.setColor(_theme.subLabelColor);
    _detail.setStrokeWidth(size * .07f);
    canvas.drawLine(x + size * .17f, y - size * .33f, x + size * .42f, y - size * .33f, _detail);
    canvas.drawLine(x + size * .39f, y - size * .33f, x + size * .39f, y - size * .1f, _detail);
    canvas.drawLine(x - size * .17f, y + size * .33f, x - size * .42f, y + size * .33f, _detail);
    canvas.drawLine(x - size * .39f, y + size * .33f, x - size * .39f, y + size * .1f, _detail);
  }

  private boolean drawKeyIcon(Canvas canvas, KeyValue kv, float x, float y, float size, int color)
  {
    Drawable icon;
    int angle = 0;
    if (kv.equals(KeyValue.SHIFT)) icon = _shiftIcon;
    else if (kv.getKind() == KeyValue.Kind.Editing && kv.getEditing() == KeyValue.Editing.BACKSPACE)
      icon = _deleteIcon;
    else if (kv.getKind() == KeyValue.Kind.Keyevent)
    {
      switch (kv.getKeyevent())
      {
        case KeyEvent.KEYCODE_ENTER: icon = _enterIcon; break;
        case KeyEvent.KEYCODE_DPAD_LEFT: angle = 180; icon = _arrowIcon; break;
        case KeyEvent.KEYCODE_DPAD_UP: angle = -90; icon = _arrowIcon; break;
        case KeyEvent.KEYCODE_DPAD_DOWN: angle = 90; icon = _arrowIcon; break;
        case KeyEvent.KEYCODE_DPAD_RIGHT: icon = _arrowIcon; break;
        default: return false;
      }
    }
    else return false;
    int left = Math.round(x - size / 2), top = Math.round(y - size / 2);
    icon.setBounds(left, top, left + Math.round(size), top + Math.round(size));
    icon.setTint(color);
    icon.setAlpha(_config.labelBrightness);
    canvas.save();
    if (angle != 0) canvas.rotate(angle, x, y);
    icon.draw(canvas);
    canvas.restore();
    return true;
  }

  private void drawSubLabel(Canvas canvas, KeyValue kv, float x, float y,
      float keyW, float keyH, int sub_index, boolean isKeyDown,
      boolean primary, Theme.Computed.Key tc, float size)
  {
    Paint.Align a = LABEL_POSITION_H[sub_index];
    Vertical v = LABEL_POSITION_V[sub_index];
    kv = modifyKey(kv, _mods);
    if (kv == null)
      return;
    if (kv.getKind() == KeyValue.Kind.Event && kv.getEvent() == KeyValue.Event.SWITCH_VOICE_TYPING
        && _config.space_voice && !isKeyDown) return;
    float textSize = Math.min(size, keyH * .235f);
    if (kv.hasFlagsAny(KeyValue.FLAG_SMALLER_FONT)) textSize *= .88f;
    Paint p = tc.sublabel_paint(kv.hasFlagsAny(KeyValue.FLAG_KEY_FONT), primary ? Color.WHITE : labelColor(kv, isKeyDown, true), textSize, a);
    float subPadding = _config.keyPadding + _theme.keyDepth;
    if (v == Vertical.CENTER)
      y += (keyH - p.ascent() - p.descent()) / 2f;
    else
      y += (v == Vertical.TOP) ? subPadding - p.ascent() : keyH - subPadding - p.descent();
    if (a == Paint.Align.CENTER)
      x += keyW / 2f;
    else
      x += (a == Paint.Align.LEFT) ? subPadding : keyW - subPadding;
    drawFittedLabel(canvas, displayString(kv), x, y, p, keyW / 2f - subPadding);
  }

  private static void drawFittedLabel(Canvas canvas, String label, float x, float y,
      Paint paint, float availableWidth)
  {
    if (availableWidth <= 0f)
      return;
    float textWidth = label.length() > 1 ? paint.measureText(label) : 0f;
    if (textWidth > availableWidth)
    {
      paint.setTextScaleX(availableWidth / textWidth);
      canvas.drawText(label, x, y, paint);
      paint.setTextScaleX(1f);
    }
    else
      canvas.drawText(label, x, y, paint);
  }

  private void drawIndication(Canvas canvas, KeyboardData.Key k, float x,
      float y, float keyW, float keyH, Theme.Computed tc)
  {
    if (k.indication == null || k.indication.equals(""))
      return;
    Paint p = tc.indication_paint;
    p.setTextSize(_subLabelSize);
    canvas.drawText(k.indication, 0, k.indication.length(),
        x + keyW / 2f, (keyH - p.ascent() - p.descent()) * 4/5 + y, p);
  }
}
