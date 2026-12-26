package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

/** Clipboard library and inline preview, always inside the keyboard window. */
public final class ClipboardPaneView extends LinearLayout
  implements ClipboardHistoryService.OnClipboardHistoryChange
{
  private static final int FILL = LayoutParams.MATCH_PARENT, WRAP = LayoutParams.WRAP_CONTENT;

  private final KeyboardUi ui;
  private final ClipboardHistoryService service;
  private final SharedPreferences store;
  private final List<String> pins = new ArrayList<>();
  private final List<String> entries = new ArrayList<>();
  private final LinearLayout library, footer;
  private final TextView recentTab, pinnedTab, repeatPaste, emptyTitle, emptyTip, status;
  private final TextView undoButton, enableHistory;
  private final ImageView emptyIcon;
  private final ListView list;
  private Keyboard2View repeatControls;
  private final BaseAdapter adapter;
  private boolean pinned, repeat, terminal, quickPreview;
  private LinearLayout page;
  private int pageTitle;
  private String undoneText;
  private boolean undonePin;
  private int undonePosition;
  private int notice;
  private Runnable back;
  private final Runnable clearNotice = () -> {
    notice = 0;
    undoneText = null;
    updateFooter();
  };

  public ClipboardPaneView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    ui = new KeyboardUi(context);
    service = ClipboardHistoryService.get_service(context);
    setOrientation(VERTICAL);
    setBackgroundColor(ui.background);
    setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(4));

    SharedPreferences storage = null;
    try
    {
      storage = context.getSharedPreferences("pinned_clipboards", Context.MODE_PRIVATE);
      List<String> saved = new ArrayList<>();
      ClipboardPinView.load_from_prefs(storage, saved);
      for (String clip : saved) if (!pins.contains(clip)) pins.add(clip);
      repeat = storage.getBoolean("repeat_paste", false);
    }
    catch (RuntimeException unavailableDuringDirectBoot) {}
    store = storage;

    library = column();
    addView(library, new LayoutParams(FILL, FILL));
    LinearLayout header = row();
    header.addView(icon(R.drawable.ic_kb_back, R.string.ux_keyboard, this::onBackPressed));
    recentTab = button(R.string.clip_recent, () -> selectTab(false));
    pinnedTab = button(R.string.clip_pinned, () -> selectTab(true));
    header.addView(recentTab, new LayoutParams(0, FILL, 1));
    header.addView(pinnedTab, new LayoutParams(0, FILL, 1));
    repeatPaste = button(R.string.clip_repeat, this::toggleRepeat);
    repeatPaste.setTextSize(14);
    repeatPaste.setContentDescription(context.getString(R.string.clip_repeat_description));
    header.addView(repeatPaste, new LayoutParams(WRAP, FILL));
    header.addView(icon(R.drawable.ic_kb_settings, R.string.ux_clipboard_options, this::options));
    library.addView(header, new LayoutParams(FILL, ui.dp(48)));
    styleRepeat();

    list = new ListView(context);
    list.setClipToPadding(false);
    list.setPadding(0, ui.dp(2), 0, ui.dp(4));
    list.setDivider(new ColorDrawable(Color.TRANSPARENT));
    list.setDividerHeight(ui.dp(6));
    list.setSelector(android.R.color.transparent);
    adapter = new BaseAdapter() {
      public int getCount() { return entries.size(); }
      public Object getItem(int position) { return entries.get(position); }
      public long getItemId(int position) { return position; }
      public View getView(int position, View recycled, ViewGroup parent)
      {
        ClipRow card = recycled == null ? new ClipRow() : (ClipRow)recycled;
        card.bind(entries.get(position));
        return card;
      }
    };
    library.addView(list, new LayoutParams(FILL, 0, 1));

    LinearLayout empty = column();
    empty.setGravity(Gravity.CENTER);
    emptyIcon = new ImageView(context);
    emptyIcon.setColorFilter(ui.secondary);
    empty.addView(emptyIcon, new LayoutParams(ui.dp(32), ui.dp(32)));
    emptyTitle = ui.label("", 16, true);
    emptyTitle.setGravity(Gravity.CENTER);
    emptyTitle.setPadding(0, ui.dp(8), 0, ui.dp(4));
    empty.addView(emptyTitle);
    emptyTip = ui.label("", 13, false);
    emptyTip.setTextColor(ui.secondary);
    emptyTip.setGravity(Gravity.CENTER);
    empty.addView(emptyTip);
    ScrollView emptyScroll = new ScrollView(context);
    emptyScroll.setFillViewport(true);
    emptyScroll.addView(empty);
    library.addView(emptyScroll, new LayoutParams(FILL, 0, 1));
    list.setEmptyView(emptyScroll);

    footer = row();
    status = ui.label("", 14, false);
    status.setTextColor(ui.secondary);
    status.setPadding(ui.dp(8), 0, 0, 0);
    status.setMaxLines(2);
    status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    footer.addView(status, new LayoutParams(0, FILL, 1));
    undoButton = button(R.string.ux_undo, this::undo);
    undoButton.setTextColor(ui.accent);
    footer.addView(undoButton, new LayoutParams(WRAP, FILL));
    enableHistory = button(R.string.clip_record_enable, () -> ClipboardHistoryService.set_history_enabled(true));
    enableHistory.setTextColor(ui.accent);
    footer.addView(enableHistory, new LayoutParams(WRAP, FILL));
    library.addView(footer, new LayoutParams(FILL, ui.dp(48)));
  }

  public void show(int height, Runnable onBack) { show(height, onBack, false); }

  public void show(int height, Runnable onBack, boolean terminal)
  {
    show(height, onBack, terminal, null);
  }

  /** Quick paste can open a terminal preview directly, without a trip through the list. */
  public void show(int height, Runnable onBack, boolean terminal, String preview)
  {
    back = onBack;
    this.terminal = terminal;
    setLayoutParams(new ViewGroup.LayoutParams(FILL, height > 0 ? height : ui.dp(280)));
    service.capture_current_clip();
    updateRepeatControls();
    selectTab(false);
    if (preview == null && entries.isEmpty() && !pins.isEmpty()) selectTab(true);
    if (preview != null)
    {
      quickPreview = true;
      preview(preview);
    }
  }

  public boolean onBackPressed()
  {
    if (page == null || quickPreview) back.run();
    else if (pageTitle == R.string.ux_clear_history_title) options();
    else showLibrary();
    return true;
  }

  @Override public WindowInsets onApplyWindowInsets(WindowInsets insets)
  {
    if (Build.VERSION.SDK_INT >= 35)
    {
      android.graphics.Insets safe = insets.getInsets(
          WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      WindowManager window = getContext().getSystemService(WindowManager.class);
      int paneTop = Math.max(0, window.getCurrentWindowMetrics().getBounds().height()
          - getLayoutParams().height);
      setPadding(ui.dp(8) + safe.left, Math.max(0, safe.top - paneTop),
          ui.dp(8) + safe.right, ui.dp(4) + safe.bottom);
    }
    return super.onApplyWindowInsets(insets);
  }

  @Override protected void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    list.setAdapter(adapter);
    service.set_on_clipboard_history_change(this);
  }

  @Override protected void onDetachedFromWindow()
  {
    service.remove_on_clipboard_history_change(this);
    removeCallbacks(clearNotice);
    undoneText = null;
    notice = 0;
    // A cached IME view must not keep the last unrecorded clip in recycled rows.
    list.setAdapter(null);
    entries.clear();
    showLibrary();
    super.onDetachedFromWindow();
  }

  @Override public void on_clipboard_history_change() { refresh(); }

  private final class ClipRow extends LinearLayout
  {
    private final TextView content;
    private final ImageButton pin;
    private String clip;

    ClipRow()
    {
      super(ClipboardPaneView.this.getContext());
      setGravity(Gravity.CENTER_VERTICAL);
      setPadding(ui.dp(14), 0, ui.dp(2), 0);
      setMinimumHeight(ui.dp(52));
      setBackground(ripple(ui.surface, 12));
      setFocusable(false);
      content = ui.label("", 16, false);
      content.setMaxLines(2);
      content.setEllipsize(TextUtils.TruncateAt.END);
      content.setPadding(0, ui.dp(10), 0, ui.dp(10));
      addView(content, new LayoutParams(0, WRAP, 1));
      pin = icon(R.drawable.ic_kb_pin, R.string.ux_pin, () -> togglePin(clip));
      addView(pin);
      addView(icon(R.drawable.ic_kb_more, R.string.ux_clip_actions, () -> preview(clip)));
      setOnLongClickListener(v -> { preview(clip); return true; });
      setOnClickListener(v -> {
        if (requiresPreview(clip)) preview(clip);
        else paste(clip, false);
      });
    }

    void bind(String text)
    {
      clip = text;
      boolean check = requiresPreview(text);
      String excerpt = text.length() <= 256 ? text : text.substring(0, 256) + "…";
      content.setTypeface(terminal ? Typeface.MONOSPACE : Typeface.DEFAULT);
      content.setTextSize(terminal ? 15 : 16);
      content.setText(check ? visibleControls(excerpt) : excerpt);
      content.setContentDescription(getContext().getString(
          check ? R.string.clip_preview_label : R.string.ux_paste_clip, content.getText()));
      stylePin(pin, clip);
    }
  }

  private void refresh()
  {
    List<String> recent = service.clear_expired_and_get_history();
    String current = service.current_text();
    if (current != null && !recent.contains(current)) recent.add(0, current);
    entries.clear();
    entries.addAll(pinned ? pins : recent);
    styleTab(recentTab, !pinned, R.string.ux_recent_count, recent.size());
    styleTab(pinnedTab, pinned, R.string.ux_pinned_count, pins.size());
    emptyIcon.setImageResource(pinned ? R.drawable.ic_kb_pin : R.drawable.ic_kb_clipboard);
    emptyTitle.setText(pinned ? R.string.clip_empty_pinned : R.string.clip_empty_recent);
    emptyTip.setText(pinned ? R.string.clip_empty_pinned_tip : R.string.clip_empty_recent_tip);
    updateFooter();
    adapter.notifyDataSetChanged();
  }

  void selectTab(boolean showPins)
  {
    pinned = showPins;
    refresh();
    list.setSelection(0);
  }

  private void styleTab(TextView tab, boolean active, int description, int count)
  {
    tab.setSelected(active);
    tab.setContentDescription(getContext().getString(description, count));
    tab.setTextColor(active ? ui.text : ui.secondary);
    tab.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
    GradientDrawable underline = ui.round(active ? ui.accentFill : Color.TRANSPARENT, 2);
    underline.setBounds(0, 0, ui.dp(20), ui.dp(3));
    tab.setCompoundDrawablePadding(ui.dp(3));
    tab.setCompoundDrawables(null, null, null, underline);
  }

  private void toggleRepeat()
  {
    repeat = !repeat;
    if (store != null) store.edit().putBoolean("repeat_paste", repeat).apply();
    styleRepeat();
    updateRepeatControls();
    updateFooter();
    announceForAccessibility(getContext().getString(repeat ? R.string.clip_repeat_on : R.string.clip_repeat_off));
  }

  private void updateRepeatControls()
  {
    if (repeat && repeatControls == null)
    {
      repeatControls = new Keyboard2View(getContext(), null);
      // The library already reserves the navigation bar and cutout insets.
      repeatControls.setOnApplyWindowInsetsListener((v, insets) -> insets);
      library.addView(repeatControls, new LayoutParams(FILL, WRAP));
    }
    if (repeat) repeatControls.setPanelControls();
    if (repeatControls != null) repeatControls.setVisibility(repeat ? VISIBLE : GONE);
  }

  private void styleRepeat()
  {
    repeatPaste.setSelected(repeat);
    repeatPaste.setTextColor(repeat ? ui.onAccent : ui.secondary);
    repeatPaste.setBackground(new InsetDrawable(
        ripple(repeat ? ui.accentFill : ui.surface, 16), 0, ui.dp(8), 0, ui.dp(8)));
  }

  private void showNotice(int message)
  {
    removeCallbacks(clearNotice);
    notice = message;
    updateFooter();
    postDelayed(clearNotice, undoneText == null ? 2200 : 6000);
  }

  private void updateFooter()
  {
    boolean offerHistory = !repeat && !pinned && !Config.globalConfig().clipboard_history_enabled;
    boolean canUndo = undoneText != null;
    footer.setVisibility(canUndo || notice != 0 || offerHistory ? VISIBLE : GONE);
    status.setText(canUndo ? (undonePin ? R.string.clip_removed : R.string.ux_deleted)
        : notice == 0 ? R.string.clip_record_off : notice);
    undoButton.setVisibility(canUndo ? VISIBLE : GONE);
    enableHistory.setVisibility(!canUndo && notice == 0 && offerHistory ? VISIBLE : GONE);
  }

  private void paste(String text, boolean singleLine)
  {
    VibratorCompat.vibrate(this, Config.globalConfig());
    ClipboardHistoryService.paste(text);
    if (!repeat) back.run();
    else
    {
      if (!singleLine) showLibrary();
      announceForAccessibility(getContext().getString(R.string.ux_pasted));
    }
  }

  private void savePins()
  {
    store.edit().putString("pinned", new JSONArray(pins).toString()).apply();
  }

  private void stylePin(ImageButton pin, String clip)
  {
    boolean saved = pins.contains(clip);
    pin.setImageResource(saved ? R.drawable.ic_kb_pinned : R.drawable.ic_kb_pin);
    pin.setColorFilter(saved ? ui.accent : ui.secondary);
    pin.setContentDescription(getContext().getString(saved ? R.string.ux_unpin : R.string.ux_pin));
    if (Build.VERSION.SDK_INT >= 26) pin.setTooltipText(pin.getContentDescription());
  }

  private void togglePin(String clip)
  {
    if (store == null)
    {
      showLibrary();
      showNotice(R.string.ux_unlock_to_pin);
      return;
    }
    if (pinned) { delete(clip); return; }
    boolean removed = pins.remove(clip);
    if (!removed) pins.add(0, clip);
    savePins();
    refresh();
    announceForAccessibility(getContext().getString(removed ? R.string.clip_removed : R.string.clip_saved));
  }

  private void delete(String clip)
  {
    undoneText = clip;
    undonePin = pinned;
    undonePosition = Math.max(0, entries.indexOf(clip));
    if (pinned) { pins.remove(clip); savePins(); }
    else service.delete_history_entry(clip);
    showLibrary();
    refresh();
    showNotice(0);
  }

  private void undo()
  {
    String text = undoneText;
    if (undonePin)
    {
      if (!pins.contains(text)) pins.add(Math.min(undonePosition, pins.size()), text);
      savePins();
    }
    else service.restore_history_entry(text);
    removeCallbacks(clearNotice);
    clearNotice.run();
    selectTab(undonePin);
  }

  private void showLibrary()
  {
    if (page != null) removeView(page);
    page = null;
    quickPreview = false;
    library.setVisibility(VISIBLE);
  }

  private LinearLayout pageHeader(int title)
  {
    if (page != null) removeView(page);
    library.setVisibility(GONE);
    page = column();
    pageTitle = title;
    addView(page, new LayoutParams(FILL, FILL));
    LinearLayout header = row();
    header.addView(icon(R.drawable.ic_kb_back, quickPreview ? R.string.ux_keyboard : R.string.ux_clipboard,
        this::onBackPressed));
    TextView heading = ui.label(getContext().getString(title), 16, true);
    heading.setSingleLine();
    heading.setEllipsize(TextUtils.TruncateAt.END);
    header.addView(heading, new LayoutParams(0, FILL, 1));
    page.addView(header, new LayoutParams(FILL, ui.dp(48)));
    return header;
  }

  private void options()
  {
    pageHeader(R.string.ux_clipboard_options);
    LinearLayout controls = column();
    Switch history = new Switch(getContext());
    history.setText(R.string.ux_clipboard_remember);
    history.setTextColor(ui.text);
    history.setTextSize(16);
    history.setThumbResource(R.drawable.settings_switch_thumb);
    history.setTrackResource(R.drawable.settings_switch_track);
    history.setShowText(false);
    history.setSplitTrack(false);
    history.setSwitchMinWidth(ui.dp(44));
    history.setBackground(ripple(ui.surface, 12));
    history.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
    history.setMinHeight(ui.dp(52));
    history.setFocusable(false);
    history.setChecked(Config.globalConfig().clipboard_history_enabled);
    history.setOnCheckedChangeListener((v, checked) -> {
      clearNotice.run();
      ClipboardHistoryService.set_history_enabled(checked);
    });
    controls.addView(history, new LayoutParams(FILL, WRAP));
    TextView hint = ui.label(getContext().getString(R.string.clip_history_info), 13, false);
    hint.setTextColor(ui.secondary);
    hint.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(14));
    controls.addView(hint);
    TextView clear = button(R.string.ux_clear, this::confirmClear);
    clear.setBackground(ripple(ui.surface, 12));
    controls.addView(clear, new LayoutParams(FILL, ui.dp(48)));
    page.addView(scroll(controls), new LayoutParams(FILL, 0, 1));
  }

  private void confirmClear()
  {
    pageHeader(R.string.ux_clear_history_title);
    TextView text = ui.label(getContext().getString(R.string.ux_clear_history_message), 16, false);
    text.setGravity(Gravity.CENTER);
    text.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
    page.addView(scroll(text), new LayoutParams(FILL, 0, 1));
    LinearLayout actions = actions();
    action(actions, android.R.string.cancel, false, this::options);
    action(actions, R.string.ux_clear, true, () -> {
      clearNotice.run();
      service.clear_history_and_current();
      showLibrary();
      selectTab(false);
    });
  }

  private boolean requiresPreview(String text)
  {
    return terminal && ClipboardHistoryService.needs_terminal_preview(text);
  }

  /** Keep line breaks visible even when a trailing newline would be easy to miss. */
  private String visibleControls(String text)
  {
    StringBuilder result = new StringBuilder();
    for (int i = 0; i < text.length(); i++)
    {
      char c = text.charAt(i);
      if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') continue;
      if (c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029')
        result.append(" ↵ ");
      else if (c == '\t') result.append(" ⇥ ");
      else if (Character.isISOControl(c)) result.append(c < 16 ? "\\x0" : "\\x").append(Integer.toHexString(c));
      else result.append(c);
    }
    return result.toString();
  }

  private String plainLine(String text)
  {
    return requiresPreview(text) ? text.replace('\t', ' ').replaceAll("\\p{Cc}", "") : text;
  }

  private void preview(String clip)
  {
    boolean check = requiresPreview(clip);
    String[] lines = clip.split("\\r\\n|[\\r\\n\\u0085\\u2028\\u2029]");
    boolean several = lines.length > 1;
    LinearLayout header = pageHeader(several ? R.string.clip_line_title
        : check ? R.string.clip_terminal_preview : R.string.ux_preview);
    header.addView(icon(R.drawable.ic_kb_copy, android.R.string.copy, () -> {
      service.copy_to_system(clip);
      showLibrary();
      selectTab(false);
      showNotice(R.string.clip_copied);
    }));
    ImageButton pin = icon(R.drawable.ic_kb_pin, R.string.ux_pin, null);
    stylePin(pin, clip);
    pin.setOnClickListener(v -> { togglePin(clip); stylePin(pin, clip); });
    header.addView(pin);
    header.addView(icon(R.drawable.ic_kb_trash, R.string.ux_delete, () -> delete(clip)));

    View body;
    if (several) body = linePicker(lines);
    else
    {
      TextView text = ui.label(check ? visibleControls(clip) : clip, 16, false);
      if (terminal) text.setTypeface(Typeface.MONOSPACE);
      text.setGravity(Gravity.TOP | Gravity.START);
      text.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
      body = scroll(text);
    }
    body.setBackground(ui.round(ui.surface, 12));
    body.setClipToOutline(true);
    page.addView(body, new LayoutParams(FILL, 0, 1));

    String single = lines.length == 1 ? plainLine(lines[0]) : "";
    boolean trim = check && !single.isEmpty();
    if (trim) page.addView(hint(R.string.clip_terminal_hint), new LayoutParams(FILL, WRAP));
    LinearLayout actions = actions();
    if (!trim && (check || several))
      actions.addView(hint(check ? R.string.clip_terminal_hint : R.string.clip_line_hint),
          new LayoutParams(0, FILL, 1));
    action(actions, check ? R.string.clip_paste_raw : several ? R.string.clip_paste_all : R.string.ux_paste,
        !check, () -> paste(clip, false));
    if (trim)
      action(actions, single.equals(lines[0]) ? R.string.clip_no_return : R.string.clip_no_controls,
          true, () -> paste(single, false));
  }

  private ListView linePicker(String[] lines)
  {
    ListView picker = new ListView(getContext());
    picker.setDivider(new ColorDrawable(ui.background));
    picker.setDividerHeight(ui.dp(1));
    picker.setAdapter(new ArrayAdapter<String>(getContext(), 0, lines) {
      @Override public View getView(int position, View recycled, ViewGroup parent)
      {
        LinearLayout line = (LinearLayout)recycled;
        if (line == null)
        {
          line = row();
          line.setMinimumHeight(ui.dp(48));
          TextView number = ui.label("", 13, false);
          number.setTextColor(ui.secondary);
          number.setGravity(Gravity.CENTER);
          line.addView(number, new LayoutParams(ui.dp(40), FILL));
          TextView content = ui.label("", 16, false);
          if (terminal) content.setTypeface(Typeface.MONOSPACE);
          content.setPadding(0, ui.dp(10), ui.dp(12), ui.dp(10));
          line.addView(content, new LayoutParams(0, WRAP, 1));
        }
        String text = plainLine(lines[position]);
        ((TextView)line.getChildAt(0)).setText(String.valueOf(position + 1));
        ((TextView)line.getChildAt(1)).setText(text);
        line.setContentDescription(getContext().getString(R.string.clip_paste_line, position + 1, text));
        return line;
      }
    });
    picker.setOnItemClickListener((parent, view, position, id) -> {
      String text = plainLine(lines[position]);
      if (!text.isEmpty()) paste(text, true);
    });
    return picker;
  }

  private TextView hint(int message)
  {
    TextView text = ui.label(getContext().getString(message), 13, false);
    text.setTextColor(ui.secondary);
    text.setMaxLines(2);
    text.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), 0);
    return text;
  }

  private LinearLayout actions()
  {
    LinearLayout actions = row();
    actions.setPadding(0, ui.dp(6), 0, 0);
    page.addView(actions, new LayoutParams(FILL, ui.dp(54)));
    return actions;
  }

  private void action(LinearLayout actions, int label, boolean primary, Runnable onClick)
  {
    TextView button = button(label, onClick);
    button.setTextColor(primary ? ui.onAccent : ui.text);
    button.setBackground(ripple(primary ? ui.accentFill : ui.surface, 12));
    LayoutParams params = new LayoutParams(0, FILL, 1);
    if (actions.getChildCount() > 0) params.setMarginStart(ui.dp(6));
    actions.addView(button, params);
  }

  private LinearLayout column()
  {
    LinearLayout column = new LinearLayout(getContext());
    column.setOrientation(VERTICAL);
    return column;
  }

  private LinearLayout row()
  {
    LinearLayout row = new LinearLayout(getContext());
    row.setGravity(Gravity.CENTER_VERTICAL);
    return row;
  }

  private ScrollView scroll(View child)
  {
    ScrollView scroll = new ScrollView(getContext());
    scroll.setFillViewport(true);
    scroll.addView(child);
    return scroll;
  }

  private RippleDrawable ripple(int color, int radius)
  {
    return new RippleDrawable(ColorStateList.valueOf((ui.accentFill & 0xffffff) | 0x26000000),
        ui.round(color, radius), ui.round(Color.WHITE, radius));
  }

  private TextView button(int text, Runnable action)
  {
    TextView button = ui.label(getContext().getString(text), 16, false);
    button.setSingleLine();
    button.setEllipsize(TextUtils.TruncateAt.END);
    button.setGravity(Gravity.CENTER);
    button.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    button.setMinWidth(ui.dp(48));
    button.setFocusable(false);
    button.setBackground(ripple(Color.TRANSPARENT, 10));
    button.setOnClickListener(v -> action.run());
    return button;
  }

  private ImageButton icon(int drawable, int label, Runnable action)
  {
    ImageButton button = new ImageButton(getContext());
    button.setLayoutParams(new LayoutParams(ui.dp(48), ui.dp(48)));
    button.setBackground(new InsetDrawable(ripple(ui.surface, 16), ui.dp(8)));
    button.setImageResource(drawable);
    button.setColorFilter(ui.secondary);
    button.setPadding(ui.dp(13), ui.dp(13), ui.dp(13), ui.dp(13));
    button.setScaleType(ImageView.ScaleType.FIT_CENTER);
    button.setContentDescription(getContext().getString(label));
    if (Build.VERSION.SDK_INT >= 26) button.setTooltipText(button.getContentDescription());
    button.setFocusable(false);
    if (action != null) button.setOnClickListener(v -> action.run());
    return button;
  }
}
