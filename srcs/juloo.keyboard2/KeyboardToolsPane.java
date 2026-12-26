package juloo.keyboard2;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;
import juloo.keyboard2.KeyboardToolbar.Tool;

/** Keyboard-sized tool drawer and layout picker. Neither takes editor focus. */
public final class KeyboardToolsPane extends LinearLayout
{
  public enum Page { TOOLS, LAYOUTS, EDIT, TERMINAL, CUSTOMIZE }

  public interface Host extends KeyboardToolbar.Host
  {
    void closeTools();
    boolean show_terminal_row();
    void chooseLayout(boolean chinese, boolean nineKey);
  }

  private final KeyboardUi ui;
  private final Host host;
  private final TextView title;
  private final View settings, done;
  private final LinearLayout pages;
  private final ScrollView scroll;
  private final boolean chinese, nineKey;
  private Page current;
  private boolean fromMenu;
  private int slot;
  private List<Tool> draft;

  public KeyboardToolsPane(Context context, Host host, int height, Page page,
      boolean chinese, boolean nineKey)
  {
    super(context);
    this.host = host;
    this.chinese = chinese;
    this.nineKey = nineKey;
    ui = new KeyboardUi(context);
    setOrientation(VERTICAL);
    setBackgroundColor(ui.background);
    setLayoutDirection(LAYOUT_DIRECTION_LTR);
    setLayoutParams(new ViewGroup.LayoutParams(-1, height));
    LinearLayout header = new LinearLayout(context);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(ui.tool(R.drawable.ic_kb_back, R.string.ux_keyboard, this::back),
        new LayoutParams(ui.dp(48), -1));
    title = ui.label("", 16, true);
    title.setGravity(Gravity.CENTER);
    header.addView(title, new LayoutParams(0, -1, 1));
    settings = ui.tool(R.drawable.ic_kb_settings, R.string.settings_title, () -> open("config"));
    header.addView(settings, new LayoutParams(ui.dp(48), -1));
    done = ui.tool(R.drawable.ic_kb_check, R.string.kb_save_toolbar, () -> {
      DirectBootAwarePreferences.get_shared_preferences(getContext()).edit()
          .putString(KeyboardToolbar.BUTTONS_PREF, TextUtils.join(" ", draft)).apply();
      host.closeTools();
    });
    done.setSelected(true);
    header.addView(done, new LayoutParams(ui.dp(48), -1));
    addView(header, new LayoutParams(-1, ui.dp(48)));
    scroll = new ScrollView(context);
    scroll.setFillViewport(true);
    pages = new LinearLayout(context);
    pages.setOrientation(VERTICAL);
    pages.setGravity(Gravity.CENTER);
    pages.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(5));
    scroll.addView(pages, new ScrollView.LayoutParams(-1, -2));
    addView(scroll, new LayoutParams(-1, 0, 1));
    showPage(page);
  }

  @Override public WindowInsets onApplyWindowInsets(WindowInsets insets)
  {
    if (Build.VERSION.SDK_INT >= 35)
    {
      android.graphics.Insets safe = insets.getInsets(
          WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      setPadding(safe.left, 0, safe.right, safe.bottom);
    }
    return super.onApplyWindowInsets(insets);
  }

  public void back()
  {
    if (fromMenu) showPage(Page.TOOLS);
    else host.closeTools();
  }

  private void showPage(Page page)
  {
    fromMenu = current == Page.TOOLS && page != Page.TOOLS;
    current = page;
    boolean customize = page == Page.CUSTOMIZE;
    settings.setVisibility(customize ? GONE : VISIBLE);
    done.setVisibility(customize ? VISIBLE : GONE);
    pages.removeAllViews();
    scroll.scrollTo(0, 0);
    if (customize)
    {
      title.setText(R.string.kb_customize);
      draft = KeyboardToolbar.shortcuts(getContext());
      renderEditor();
      return;
    }
    if (page == Page.LAYOUTS)
    {
      title.setText(R.string.kb_layout);
      LinearLayout choices = line();
      choice(choices, R.drawable.settings_full, R.string.kb_full, true, false);
      choice(choices, R.drawable.settings_nine, R.string.kb_nine, true, true);
      choice(choices, R.drawable.ic_kb_keyboard, R.string.kb_english, false, false);
      LinearLayout bottom = line();
      tile(bottom, R.drawable.ic_kb_language, R.string.kb_switch_ime, () -> open("change_method"));
      tile(bottom, R.drawable.ic_kb_dictionary, R.string.kb_dictionary, () -> open("change_dictionary"));
      if (Config.globalConfig().layouts.size() > 1)
        tile(bottom, R.drawable.ic_kb_keyboard, R.string.settings_layout_other, () -> open("switch_forward"));
      return;
    }
    title.setText(R.string.kb_tools);
    LinearLayout first = line();
    tile(first, R.drawable.ic_kb_keyboard, R.string.kb_layout, () -> showPage(Page.LAYOUTS));
    tile(first, R.drawable.ic_kb_emoji, R.string.kb_emoji, () -> open("switch_emoji"));
    tile(first, R.drawable.ic_kb_symbols, R.string.kb_symbols, () -> open("switch_symbols"));
    tile(first, R.drawable.ic_kb_clipboard, R.string.ux_clipboard, () -> open("switch_clipboard"));
    LinearLayout second = line();
    tile(second, R.drawable.ic_kb_edit, R.string.kb_edit, () -> host.openTools(Page.EDIT));
    tile(second, R.drawable.ic_kb_shortcuts, R.string.kb_term_tools, () -> host.openTools(Page.TERMINAL));
    tile(second, R.drawable.ic_kb_pin, R.string.kb_pins, () -> {
      host.closeTools();
      host.openPinnedClips();
    });
    TextView terminal = tile(second, R.drawable.ic_kb_terminal, R.string.kb_term_row, () -> {
      host.closeTools();
      host.toggleTerminalRow();
    });
    terminal.setSelected(host.show_terminal_row());
    TextView custom = ui.button(getContext().getString(R.string.kb_customize),
        () -> showPage(Page.CUSTOMIZE));
    custom.setMinHeight(ui.dp(44));
    custom.setTextColor(ui.accent);
    pages.addView(custom, new LayoutParams(-2, -2));
  }

  /** The draft is committed only on Done. Picking a tool in another position
      swaps them, so the whole toolbar can be arranged without dragging. */
  private void renderEditor()
  {
    pages.removeAllViews();
    LinearLayout bar = line();
    for (int i = 0; i < draft.size(); i++)
    {
      final int index = i;
      Tool tool = draft.get(i);
      View position = ui.tool(tool.icon, tool.label, () -> {
        slot = index;
        renderEditor();
      });
      position.setSelected(slot == i);
      bar.addView(position, new LayoutParams(0, ui.dp(42), 1));
    }
    TextView hint = ui.label(getContext().getString(R.string.kb_customize_hint), 13, false);
    hint.setTextColor(ui.secondary);
    hint.setGravity(Gravity.CENTER);
    hint.setPadding(0, 0, 0, ui.dp(4));
    pages.addView(hint);
    LinearLayout row = null;
    for (Tool tool : Tool.values())
    {
      if (row == null || row.getChildCount() == 4) row = line();
      TextView option = tile(row, tool.icon, tool.label, () -> {
        int previous = draft.indexOf(tool);
        if (previous >= 0) Collections.swap(draft, previous, slot);
        else draft.set(slot, tool);
        renderEditor();
      });
      option.setSelected(tool == draft.get(slot));
      if (option.isSelected())
      {
        option.setTextColor(ui.accent);
        option.getCompoundDrawables()[1].setTint(ui.accent);
      }
    }
  }

  private void open(String action)
  {
    host.closeTools();
    Config.globalConfig().handler.key_up(KeyValue.getKeyByName(action), Pointers.Modifiers.EMPTY);
  }

  private LinearLayout line()
  {
    LinearLayout row = new LinearLayout(getContext());
    pages.addView(row, new LayoutParams(-1, -2));
    return row;
  }

  private TextView tile(LinearLayout row, int icon, int label, Runnable click)
  {
    TextView button = ui.label(getContext().getString(label), 13, false);
    button.setGravity(Gravity.CENTER);
    button.setTextColor(ui.secondary);
    // Keep both rows within the typing surface even with three-button navigation.
    boolean editor = current == Page.CUSTOMIZE;
    int pad = ui.dp(editor ? 4 : 7);
    button.setMinHeight(ui.dp(editor ? 56 : current == Page.LAYOUTS ? 76 : 64));
    button.setPadding(ui.dp(2), pad, ui.dp(2), pad);
    button.setCompoundDrawables(null, ui.icon(icon, ui.text, editor ? 22 : 24), null, null);
    button.setCompoundDrawablePadding(ui.dp(editor ? 4 : 6));
    ui.touchBackground(button, ui.surface);
    button.setOnClickListener(v -> click.run());
    LayoutParams lp = new LayoutParams(0, -2, 1);
    lp.setMargins(ui.dp(5), ui.dp(3), ui.dp(5), ui.dp(3));
    row.addView(button, lp);
    return button;
  }

  private void choice(LinearLayout row, int icon, int label, boolean cn, boolean nine)
  {
    TextView button = tile(row, icon, label, () -> host.chooseLayout(cn, nine));
    boolean active = cn == chinese && (!cn || nine == nineKey);
    if (cn)
    {
      android.graphics.drawable.Drawable diagram = ui.icon(icon, active ? ui.accent : ui.secondary, 26);
      diagram.setBounds(0, 0, ui.dp(58), ui.dp(26));
      button.setCompoundDrawables(null, diagram, null, null);
    }
    if (active)
    {
      GradientDrawable bg = ui.round(ui.pressed, 12);
      bg.setStroke(ui.dp(1.5f), ui.accentFill);
      button.setBackground(bg);
      button.setTextColor(ui.accent);
      button.setSelected(true);
    }
  }
}
