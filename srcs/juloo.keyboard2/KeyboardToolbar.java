package juloo.keyboard2;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Idle tools, a short-lived paste offer and actions for the editor selection. */
public final class KeyboardToolbar extends LinearLayout
    implements ClipboardHistoryService.OnClipboardHistoryChange
{
  public interface Host
  {
    void openTools(KeyboardToolsPane.Page page);
    void openPinnedClips();
    void toggleTerminalRow();
    void pasteText(String text);
    void onVoiceSwipe(boolean cancel);
  }

  static final String BUTTONS_PREF = "toolbar_buttons";
  enum Tool
  {
    LAYOUT(R.drawable.ic_kb_keyboard, R.string.kb_layout),
    EMOJI(R.drawable.ic_kb_emoji, R.string.kb_emoji),
    TERMINAL(R.drawable.ic_kb_terminal, R.string.kb_term_row),
    CLIPS(R.drawable.ic_kb_clipboard, R.string.ux_clipboard),
    SYMBOLS(R.drawable.ic_kb_symbols, R.string.kb_symbols),
    PINS(R.drawable.ic_kb_pin, R.string.kb_pins),
    EDIT(R.drawable.ic_kb_edit, R.string.kb_edit),
    SHORTCUTS(R.drawable.ic_kb_shortcuts, R.string.kb_term_tools);

    final int icon, label;
    Tool(int icon, int label) { this.icon = icon; this.label = label; }
  }

  static List<Tool> shortcuts(Context context)
  {
    String saved = DirectBootAwarePreferences.get_shared_preferences(context)
        .getString(BUTTONS_PREF, "LAYOUT EMOJI TERMINAL CLIPS");
    List<Tool> result = new ArrayList<>();
    for (String name : saved.split(" ")) result.add(Tool.valueOf(name));
    return result;
  }

  private final KeyboardUi ui;
  private final ClipboardHistoryService clipboard;
  private final View terminal, clips, voice, dismiss, paste, selectAll, editTools;
  private final TextView voiceText, preview;
  private final LinearLayout shortcuts, editing;
  private Host host;
  private boolean selectedText;
  private boolean holdingVoice;
  private final Runnable expire = () -> hideOffer(false);

  public KeyboardToolbar(Context context)
  {
    super(context);
    ui = new KeyboardUi(context);
    clipboard = ClipboardHistoryService.get_service(context);
    setGravity(Gravity.CENTER_VERTICAL);
    setLayoutDirection(LAYOUT_DIRECTION_LTR);
    setPadding(ui.dp(3), 0, ui.dp(3), 0);
    View tools = addTool(R.drawable.ic_kb_tools, R.string.kb_tools,
        () -> host.openTools(KeyboardToolsPane.Page.TOOLS));
    tools.setOnLongClickListener(v -> {
      host.openTools(KeyboardToolsPane.Page.CUSTOMIZE);
      return true;
    });
    shortcuts = new LinearLayout(context);
    addView(shortcuts, new LayoutParams(0, -1, 4));
    // Selection and paste offers have their own actions regardless of which
    // four shortcuts the user put in the idle toolbar.
    terminal = shortcut(Tool.TERMINAL);
    addView(terminal, cell());
    refreshShortcuts();

    editing = new LinearLayout(context);
    selectAll = ui.tool(R.drawable.ic_kb_select, R.string.kb_select_all, () -> send("selectAll"));
    editTools = ui.tool(R.drawable.ic_kb_edit, R.string.kb_edit,
        () -> host.openTools(KeyboardToolsPane.Page.EDIT));
    editing.addView(selectAll, cell());
    editing.addView(ui.tool(R.drawable.ic_kb_cut, R.string.kb_cut, () -> send("cut")), cell());
    editing.addView(ui.tool(R.drawable.ic_kb_copy, R.string.kb_copy, () -> send("copy")), cell());
    editing.addView(editTools, cell());
    addView(editing, new LayoutParams(0, -1, 4));

    clips = shortcut(Tool.CLIPS);
    addView(clips, cell());
    voiceText = pillLabel(R.drawable.ic_kb_mic, ui.secondary);
    voiceText.setText(R.string.kb_voice);
    voice = pill(voiceText, () -> send("voice_typing"));
    voice.setContentDescription(context.getString(R.string.key_descr_voice_typing));
    voice.setOnLongClickListener(v -> {
      holdingVoice = true;
      Config.globalConfig().handler.key_down(KeyValue.VOICE_TYPING_CHOOSER, false);
      return true;
    });
    voice.setOnTouchListener((v, event) -> {
      if (holdingVoice)
      {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) host.onVoiceSwipe(event.getY() < -ui.dp(22));
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP)
        {
          if (action == MotionEvent.ACTION_CANCEL) host.onVoiceSwipe(true);
          holdingVoice = false;
          Config.globalConfig().handler.key_up(KeyValue.VOICE_TYPING_CHOOSER, Pointers.Modifiers.EMPTY);
        }
      }
      return false; // Let the platform distinguish a tap from a long press.
    });

    preview = pillLabel(R.drawable.ic_kb_copy, ui.accent);
    paste = pill(preview, this::pasteCurrent);
    paste.setOnLongClickListener(v -> { send("switch_clipboard"); return true; });
    dismiss = addTool(R.drawable.ic_kb_close, R.string.kb_hide_clip, () -> hideOffer(true));
    addTool(R.drawable.ic_kb_collapse, R.string.kb_hide, () -> send("hide_self"));
    hideOffer(false);
  }

  public void setHost(Host host) { this.host = host; }

  void refreshShortcuts()
  {
    shortcuts.removeAllViews();
    for (Tool tool : shortcuts(getContext()))
      shortcuts.addView(shortcut(tool), cell());
    setTerminalRow(terminal.isSelected());
  }

  private View shortcut(Tool tool)
  {
    View button = ui.tool(tool.icon, tool.label, () -> {
      switch (tool)
      {
        case LAYOUT: host.openTools(KeyboardToolsPane.Page.LAYOUTS); break;
        case EMOJI: send("switch_emoji"); break;
        case TERMINAL: host.toggleTerminalRow(); break;
        case CLIPS: send("switch_clipboard"); break;
        case SYMBOLS: send("switch_symbols"); break;
        case PINS: host.openPinnedClips(); break;
        case EDIT: host.openTools(KeyboardToolsPane.Page.EDIT); break;
        case SHORTCUTS: host.openTools(KeyboardToolsPane.Page.TERMINAL); break;
      }
    });
    button.setTag(tool);
    if (tool == Tool.TERMINAL)
      button.setOnLongClickListener(v -> { host.openTools(KeyboardToolsPane.Page.TERMINAL); return true; });
    if (tool == Tool.CLIPS)
      button.setOnLongClickListener(v -> { pasteCurrent(); return true; });
    return button;
  }

  private static void send(String key)
  {
    Config.globalConfig().handler.key_up(KeyValue.getKeyByName(key), Pointers.Modifiers.EMPTY);
  }

  private LayoutParams cell() { return new LayoutParams(0, LayoutParams.MATCH_PARENT, 1); }

  private View addTool(int icon, int label, Runnable action)
  {
    View tool = ui.tool(icon, label, action);
    addView(tool, cell());
    return tool;
  }

  private TextView pillLabel(int icon, int tint)
  {
    TextView text = ui.label("", 14, false);
    text.setSingleLine();
    text.setGravity(Gravity.CENTER);
    text.setEllipsize(TextUtils.TruncateAt.END);
    text.setTextColor(tint);
    text.setPadding(ui.dp(9), 0, ui.dp(9), 0);
    text.setCompoundDrawables(ui.icon(icon, tint, 18), null, null, null);
    text.setCompoundDrawablePadding(ui.dp(4));
    text.setDuplicateParentStateEnabled(true);
    android.graphics.drawable.StateListDrawable pill = new android.graphics.drawable.StateListDrawable();
    pill.addState(new int[] {android.R.attr.state_pressed}, ui.round(ui.pressed, 18));
    pill.addState(new int[0], ui.round(ui.surface, 18));
    text.setBackground(pill);
    return text;
  }

  private View pill(TextView text, Runnable action)
  {
    FrameLayout hit = new FrameLayout(getContext());
    hit.addView(text, new FrameLayout.LayoutParams(-1, ui.dp(32), Gravity.CENTER));
    hit.setOnClickListener(v -> action.run());
    hit.setFocusable(false);
    addView(hit, new LayoutParams(0, -1, text == voiceText ? 2.15f : 4.4f));
    return hit;
  }

  public void setTerminalRow(boolean showing)
  {
    terminal.setSelected(showing);
    View shortcut = shortcuts.findViewWithTag(Tool.TERMINAL);
    if (shortcut != null) shortcut.setSelected(showing);
  }

  public void setSelection(boolean selected)
  {
    if (selectedText == selected) return;
    selectedText = selected;
    updateTools();
  }

  private void updateTools()
  {
    boolean offer = paste.getVisibility() == VISIBLE;
    boolean idle = !offer && !selectedText;
    shortcuts.setVisibility(idle ? VISIBLE : GONE);
    voice.setVisibility(idle ? VISIBLE : GONE);
    terminal.setVisibility(offer && !selectedText ? VISIBLE : GONE);
    clips.setVisibility(offer != selectedText ? VISIBLE : GONE);
    // With a fresh copy and an active selection, keep Cut and Copy next to
    // Paste. The other two editing actions return when the offer is dismissed.
    editing.setVisibility(selectedText ? VISIBLE : GONE);
    ((LayoutParams)editing.getLayoutParams()).weight = offer ? 2 : 4;
    selectAll.setVisibility(offer ? GONE : VISIBLE);
    editTools.setVisibility(offer ? GONE : VISIBLE);
    dismiss.setVisibility(offer ? VISIBLE : GONE);
  }

  @Override protected void onMeasure(int widthSpec, int heightSpec)
  {
    int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
    if (voice.getVisibility() == VISIBLE)
    {
      float textWidth = voiceText.getPaint().measureText(getContext().getString(R.string.kb_voice));
      int need = (int)Math.ceil(textWidth) + ui.dp(46);
      int pillWidth = Math.min(need, width - ui.dp(38) * 6);
      boolean compact = pillWidth < need;
      ((LayoutParams)voice.getLayoutParams()).width = compact ? 0 : pillWidth;
      ((LayoutParams)voice.getLayoutParams()).weight = compact ? 1 : 0;
      FrameLayout.LayoutParams p = (FrameLayout.LayoutParams)voiceText.getLayoutParams();
      int childWidth = compact ? ui.dp(32) : LayoutParams.MATCH_PARENT;
      if (p.width != childWidth)
      {
        p.width = childWidth;
        voiceText.setText(compact ? "" : getContext().getString(R.string.kb_voice));
        voiceText.setCompoundDrawablePadding(compact ? 0 : ui.dp(4));
        voiceText.setPadding(ui.dp(compact ? 7 : 9), 0, ui.dp(compact ? 7 : 9), 0);
      }
    }
    super.onMeasure(widthSpec, heightSpec);
  }

  @Override protected void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    clipboard.set_on_clipboard_history_change(this);
  }

  @Override protected void onWindowVisibilityChanged(int visibility)
  {
    super.onWindowVisibilityChanged(visibility);
    if (visibility == VISIBLE) refreshOffer();
    else hideOffer(false);
  }

  @Override protected void onDetachedFromWindow()
  {
    clipboard.remove_on_clipboard_history_change(this);
    holdingVoice = false;
    hideOffer(false);
    super.onDetachedFromWindow();
  }

  @Override public void on_clipboard_history_change() { refreshOffer(); }

  public void refreshOffer()
  {
    hideOffer(false);
    Config config = Config.globalConfig();
    if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE
        || !config.clipboard_suggestion || config.editor_config.private_input
        || config.editor_config.numeric_layout) return;
    long remaining = clipboard.suggestion_remaining_ms();
    if (remaining <= 0) return;
    String text = clipboard.current_text();
    if (text == null) return;
    boolean review = config.editor_config.terminal && ClipboardHistoryService.needs_terminal_preview(text);
    String excerpt = text.substring(0, Math.min(text.length(), 100)).replaceAll("\\s+", " ").trim();
    if (review) preview.setText(R.string.kb_term_preview);
    else if (excerpt.isEmpty()) preview.setText(android.R.string.paste);
    else preview.setText(excerpt);
    paste.setContentDescription(getContext().getString(R.string.ux_paste_clip, excerpt));
    paste.setVisibility(VISIBLE);
    updateTools();
    postDelayed(expire, remaining);
  }

  public void hideOffer(boolean dismissCopy)
  {
    if (paste.getVisibility() == GONE) return;
    removeCallbacks(expire);
    if (dismissCopy && paste.getVisibility() == VISIBLE) clipboard.dismiss_suggestion();
    preview.setText("");
    paste.setContentDescription(null);
    paste.setVisibility(GONE);
    updateTools();
  }

  private void pasteCurrent()
  {
    String text = clipboard.current_text();
    if (text == null) send("switch_clipboard");
    else
    {
      hideOffer(true);
      host.pasteText(text);
    }
  }
}
