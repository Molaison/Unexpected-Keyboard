package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Build;
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Shared symbol and emoji picker, replacing the keyboard without resizing the editor. */
public final class EmojiPaneView extends LinearLayout
{
  private static final String EMOJI_RECENT = "emoji_last_use";
  private static final String SYMBOL_RECENT = "symbol_last_use";
  private static final int RECENT_LIMIT = 48;

  private final KeyboardUi ui;
  private EmojiGroupButtonsBar groups;
  private EmojiGridView grid;
  private TextView title, description, browse;
  private boolean symbols, terminal, choosingVariant;
  private boolean keepSymbols, keepTerminalSymbols = true;
  private int defaultSymbolGroup, group;
  private SharedPreferences store;
  private final List<String> recent = new ArrayList<>();

  public EmojiPaneView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    ui = new KeyboardUi(context);
  }

  @Override protected void onFinishInflate()
  {
    super.onFinishInflate();
    groups = findViewById(R.id.emoji_groups);
    grid = findViewById(R.id.emoji_grid);
    grid.setEmptyView(findViewById(R.id.emoji_empty_state));
    title = findViewById(R.id.emoji_empty_title);
    title.setTextColor(ui.text);
    description = findViewById(R.id.emoji_empty_description);
    description.setTextColor(ui.secondary);
    browse = findViewById(R.id.emoji_browse);
    browse.setTextColor(ui.accent);
    ui.touchBackground(browse, ui.surface);
    browse.setOnClickListener(v -> select(symbols ? defaultSymbolGroup : 0));
    grid.setOnItemClickListener((parent, v, pos, id) -> insert((String)grid.getItemAtPosition(pos)));
    grid.setOnItemLongClickListener((parent, v, pos, id) -> {
      if (symbols) return false;
      List<String> choices = Emoji.variants((String)grid.getItemAtPosition(pos));
      if (choices == null) return false;
      choosingVariant = true;
      groups.showVariants(this, choices);
      return true;
    });
  }

  public void show(int height, boolean symbols, boolean chinese, boolean terminal)
  {
    setLayoutParams(new ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT,
        height > 0 ? height : LayoutParams.WRAP_CONTENT));
    this.terminal = terminal;
    defaultSymbolGroup = terminal ? SymbolKeys.CODE : chinese ? SymbolKeys.CHINESE : SymbolKeys.ENGLISH;
    store = null;
    if (!Config.globalConfig().editor_config.private_input)
    {
      try { store = getContext().getSharedPreferences(EMOJI_RECENT, Context.MODE_PRIVATE); }
      catch (IllegalStateException locked) {} // Before the first device unlock.
    }
    // Resolve "Send", "Search" etc. against the current editor, including the Enter swipe.
    Keyboard2View controls = findViewById(R.id.emoji_controls);
    controls.setPanelControls();
    switchMode(symbols);
  }

  @Override public WindowInsets onApplyWindowInsets(WindowInsets insets)
  {
    if (Build.VERSION.SDK_INT >= 35)
    {
      // The bottom Keyboard2View handles its own navigation and cutout insets.
      Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      groups.setPadding(safe.left + ui.dp(3), 0, safe.right + ui.dp(3), 0);
      findViewById(R.id.emoji_body).setPadding(safe.left, 0, safe.right, 0);
    }
    return super.onApplyWindowInsets(insets);
  }

  void switchMode(boolean symbols)
  {
    this.symbols = symbols;
    loadRecent();
    title.setText(symbols ? R.string.symbol_recent_empty_title : R.string.emoji_recent_empty_title);
    description.setText(symbols ? R.string.symbol_recent_empty_description : R.string.emoji_recent_empty_description);
    browse.setText(symbols ? R.string.symbol_browse : R.string.emoji_browse_smileys);
    choosingVariant = false;
    groups.showCategories(this, symbols, store != null, keepOpen());
    select(symbols ? defaultSymbolGroup : recent.isEmpty() ? 0 : EmojiGridView.GROUP_LAST_USE);
  }

  void showCategories()
  {
    choosingVariant = false;
    groups.showCategories(this, symbols, store != null, keepOpen());
    groups.select(group);
  }

  void select(int index)
  {
    group = index;
    groups.select(group);
    // Keep the targets stationary while the user inserts multiple recent entries.
    if (index == EmojiGridView.GROUP_LAST_USE) grid.show(symbols, index, new ArrayList<>(recent));
    else if (symbols) grid.show(true, index, SymbolKeys.group(index));
    else grid.setEmojiGroup(index);
  }

  private boolean keepOpen() { return terminal ? keepTerminalSymbols : keepSymbols; }

  void toggleLock()
  {
    if (terminal) keepTerminalSymbols = !keepTerminalSymbols;
    else keepSymbols = !keepSymbols;
    showCategories();
  }

  void insert(String value)
  {
    Config config = Config.globalConfig();
    VibratorCompat.vibrate(this, config);
    config.handler.key_up(KeyValue.makeStringKey(value), Pointers.Modifiers.EMPTY);
    if (symbols && SymbolKeys.isPair(value))
    {
      // A terminal expects a physical arrow, while text fields allow cursor movement.
      KeyValue left = KeyValue.getKeyByName(terminal ? "left" : "cursor_left");
      config.handler.key_up(left, Pointers.Modifiers.EMPTY);
    }
    remember(value);
    if (choosingVariant) showCategories();
    if (symbols && !keepOpen())
      config.handler.key_up(KeyValue.getKeyByName("switch_back_emoji"), Pointers.Modifiers.EMPTY);
  }

  private String recentKey() { return symbols ? SYMBOL_RECENT : EMOJI_RECENT; }

  /** Retain the old ranked emoji format and show subsequent choices in recency order. */
  private void loadRecent()
  {
    recent.clear();
    if (store == null) return;
    HashMap<String, Integer> ranks = new HashMap<>();
    for (String entry : store.getStringSet(recentKey(), Collections.emptySet()))
    {
      int split = entry.indexOf('-');
      if (split < 1) continue;
      String text = entry.substring(split + 1);
      ranks.put(text, Integer.valueOf(entry.substring(0, split)));
      recent.add(text);
    }
    Collections.sort(recent, (a, b) -> Integer.compare(ranks.get(b), ranks.get(a)));
  }

  private void remember(String value)
  {
    if (store == null || (!recent.isEmpty() && recent.get(0).equals(value))) return;
    recent.remove(value);
    recent.add(0, value);
    if (recent.size() > RECENT_LIMIT) recent.subList(RECENT_LIMIT, recent.size()).clear();
    HashSet<String> saved = new HashSet<>();
    for (int i = 0; i < recent.size(); i++) saved.add((recent.size() - i) + "-" + recent.get(i));
    store.edit().putStringSet(recentKey(), saved).apply();
  }
}
