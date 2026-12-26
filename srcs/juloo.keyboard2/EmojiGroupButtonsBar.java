package juloo.keyboard2;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** One scrollable row of categories, with fixed mode and repeat controls. */
public final class EmojiGroupButtonsBar extends LinearLayout
{
  private static final int[] ICONS = {
    R.drawable.ic_kb_emoji, R.drawable.ic_emoji_person, R.drawable.ic_emoji_cat,
    R.drawable.ic_emoji_food, R.drawable.ic_emoji_car, R.drawable.ic_emoji_ball,
    R.drawable.ic_emoji_bulb, R.drawable.ic_emoji_heart, R.drawable.ic_emoji_flag
  };

  private final KeyboardUi ui;
  private final HorizontalScrollView scroll;
  private final LinearLayout tabs;

  public EmojiGroupButtonsBar(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    ui = new KeyboardUi(context);
    setGravity(Gravity.CENTER_VERTICAL);
    setPadding(ui.dp(3), 0, ui.dp(3), 0);
    scroll = new HorizontalScrollView(context);
    scroll.setFillViewport(true);
    scroll.setHorizontalScrollBarEnabled(false);
    scroll.setHorizontalFadingEdgeEnabled(true);
    scroll.setFadingEdgeLength(ui.dp(12));
    tabs = new LinearLayout(context);
    tabs.setGravity(Gravity.CENTER);
    scroll.addView(tabs, new HorizontalScrollView.LayoutParams(-2, -1));
    addView(scroll, new LayoutParams(0, -1, 1));
    View divider = new View(context);
    divider.setBackgroundColor(ui.border);
    addView(divider, new LayoutParams(ui.dp(1), ui.dp(18)));
  }

  private void reset()
  {
    removeViews(2, getChildCount() - 2);
    tabs.removeAllViews();
    scroll.scrollTo(0, 0);
  }

  void showCategories(EmojiPaneView pane, boolean symbols, boolean history, boolean locked)
  {
    reset();
    if (history)
      addTab(pane, EmojiGridView.GROUP_LAST_USE, R.drawable.ic_kb_history, getContext().getString(symbols
          ? R.string.symbol_recent_category : R.string.emoji_recent_category));
    String[] labels = getResources().getStringArray(symbols
        ? R.array.symbol_category_names : R.array.emoji_category_names);
    if (symbols)
    {
      for (int i = 0; i < labels.length; i++) addTab(pane, i, 0, labels[i]);
      View lock = ui.tool(locked ? R.drawable.ic_symbol_lock : R.drawable.ic_symbol_unlock,
          locked ? R.string.symbol_return_after : R.string.symbol_keep_open, pane::toggleLock);
      lock.setSelected(locked);
      addView(lock, new LayoutParams(ui.dp(44), -1));
      addView(ui.tool(R.drawable.ic_kb_emoji, R.string.emoji_panel, () -> pane.switchMode(false)),
          new LayoutParams(ui.dp(44), -1));
    }
    else
    {
      int count = Emoji.getNumGroups(getResources());
      for (int i = 0; i < count; i++)
      {
        String name = i < labels.length ? labels[i]
            : getContext().getString(R.string.emoji_category_fallback, i + 1);
        addTab(pane, i, i < ICONS.length ? ICONS[i] : R.drawable.ic_kb_emoji, name);
      }
      addView(ui.tool(R.drawable.ic_kb_symbols, R.string.symbol_panel, () -> pane.switchMode(true)),
          new LayoutParams(ui.dp(44), -1));
    }
  }

  void showVariants(EmojiPaneView pane, List<String> choices)
  {
    reset();
    for (String glyph : choices)
    {
      TextView v = ui.label(glyph, 25, false);
      v.setGravity(Gravity.CENTER);
      v.setMinWidth(ui.dp(48));
      v.setOnClickListener(view -> pane.insert(glyph));
      ui.touchBackground(v, ui.background);
      tabs.addView(v, new LayoutParams(-2, -1));
    }
    addView(ui.tool(R.drawable.ic_kb_back, R.string.emoji_back_to_groups, pane::showCategories),
        new LayoutParams(ui.dp(44), -1));
    announceForAccessibility(getContext().getString(R.string.emoji_variants));
  }

  private void addTab(EmojiPaneView pane, int group, int icon, String name)
  {
    View v;
    if (icon == 0)
    {
      v = label(name);
      v.setOnClickListener(view -> pane.select(group));
    }
    else v = ui.tool(icon, name, () -> pane.select(group));
    v.setTag(group);
    tabs.addView(v, new LayoutParams(icon == 0 ? LayoutParams.WRAP_CONTENT : ui.dp(44), -1));
  }

  void select(int group)
  {
    for (int i = 0; i < tabs.getChildCount(); i++)
    {
      View button = tabs.getChildAt(i);
      boolean active = (int)button.getTag() == group;
      button.setSelected(active);
      if (active) button.post(() -> {
        if (button.getLeft() < scroll.getScrollX())
          scroll.smoothScrollTo(button.getLeft(), 0);
        else if (button.getRight() > scroll.getScrollX() + scroll.getWidth())
          scroll.smoothScrollTo(button.getRight() - scroll.getWidth(), 0);
      });
    }
  }

  private TextView label(String title)
  {
    TextView v = ui.label(title, 14, false);
    v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    v.setGravity(Gravity.CENTER);
    v.setSingleLine();
    v.setFocusable(false);
    v.setTextColor(new ColorStateList(new int[][] { { android.R.attr.state_selected }, {} },
        new int[] { ui.onAccent, ui.secondary }));
    StateListDrawable bg = new StateListDrawable();
    bg.addState(new int[] { android.R.attr.state_selected }, ui.round(ui.accentFill, 16));
    bg.addState(new int[] { android.R.attr.state_pressed }, ui.round(ui.pressed, 16));
    bg.addState(new int[0], ui.round(Color.TRANSPARENT, 16));
    int x = ui.dp(1), y = ui.dp(8);
    v.setBackground(new InsetDrawable(bg, x, y, x, y));
    v.setMinWidth(ui.dp(48));
    v.setPadding(ui.dp(10), 0, ui.dp(10), 0);
    return v;
  }
}
