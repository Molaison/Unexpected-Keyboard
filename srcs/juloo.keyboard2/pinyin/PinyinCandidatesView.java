package juloo.keyboard2.pinyin;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import java.util.ArrayList;
import java.util.List;
import juloo.keyboard2.Config;
import juloo.keyboard2.KeyboardToolbar;
import juloo.keyboard2.KeyboardUi;
import juloo.keyboard2.R;
import juloo.keyboard2.suggestions.CandidatesView;

/** One fixed-height strip shared by tools, composition, suggestions and voice. */
public final class PinyinCandidatesView extends FrameLayout
{
  private static final int CANDIDATE_TEXT_SP = 20;
  private static final int READING_MENU_ROWS = 4;

  public interface Listener
  {
    void onCandidateSelected(int index);
    void onCommitRaw();
    void onMoreCandidates();
    void onSpellingSelected(int index);
    void onLayoutSwitch();
    void onDismissCandidates();
    void onVoiceAction(boolean cancel);
  }

  private final KeyboardUi ui;
  public final KeyboardToolbar toolbar;
  private Listener listener;
  private List<String> spellingOptions = new ArrayList<>();
  private final LinearLayout header, row, candidateRow, items;
  private final LinearLayout voice;
  private final TextView voiceStatus, preedit, readings, stopVoice, more;
  private final View expand, collapse, clear;
  private final VoiceMeter meter;
  private int voiceMessage;
  private boolean voiceHold, cancelOnRelease;
  private String terminalTranscript = "";
  private final HorizontalScrollView candidateScroll;
  private final TextView[] firstPage = new TextView[ChineseComposition.CANDIDATE_PAGE_SIZE];
  private final ScrollView expandedScroll;
  private final LinearLayout expandedItems;
  private FrameLayout panel;
  private View keys;
  private int candidateRowHeight, headerHeight;
  private CandidatesView latinCandidates;
  private boolean chinese, nineKey, latinVisible;
  private ListPopupWindow readingMenu;
  private boolean expanded;
  private int expandedWidth;
  private boolean hasMore;
  private String previousComposition = "";
  private List<String> previousCandidates = new ArrayList<>();

  public PinyinCandidatesView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    ui = new KeyboardUi(context);
    setBackgroundColor(ui.background);
    setLayoutDirection(LAYOUT_DIRECTION_LTR);
    toolbar = new KeyboardToolbar(context);
    addView(toolbar, new LayoutParams(-1, -1));

    row = line();
    row.setPadding(ui.dp(5), 0, ui.dp(3), 0);
    addView(row, new LayoutParams(-1, -1));
    candidateRow = new LinearLayout(context);
    candidateRow.setOrientation(LinearLayout.VERTICAL);
    candidateRow.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(candidateRow, weight());
    header = line();
    preedit = ui.label("", 14, false);
    preedit.setHint(R.string.kb_predictions);
    preedit.setHintTextColor(ui.secondary);
    preedit.setSingleLine();
    preedit.setEllipsize(TextUtils.TruncateAt.START);
    preedit.setPadding(ui.dp(9), 0, ui.dp(5), 0);
    preedit.setFocusable(false);
    preedit.setOnClickListener(v -> listener.onCommitRaw());
    preedit.setOnLongClickListener(v -> { showOptions(false); return true; });
    preedit.setLongClickable(false);
    preedit.setAccessibilityDelegate(new View.AccessibilityDelegate() {
      @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info)
      {
        super.onInitializeAccessibilityNodeInfo(host, info);
        if (host.isLongClickable())
        {
          AccessibilityNodeInfo.AccessibilityAction hold = AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK;
          info.removeAction(hold);
          info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
              hold.getId(), context.getString(R.string.ux_candidate_options)));
        }
      }
    });
    header.addView(preedit, weight());
    readings = ui.label(context.getString(R.string.ux_candidate_spellings), 13, false);
    readings.setTextColor(ui.accent);
    readings.setContentDescription(context.getString(R.string.ux_candidate_spellings_description));
    readings.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    readings.setOnClickListener(v -> showOptions(true));
    header.addView(readings, new LinearLayout.LayoutParams(-2, -1));
    candidateRow.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(22)));

    candidateScroll = new HorizontalScrollView(context);
    candidateScroll.setHorizontalScrollBarEnabled(false);
    candidateScroll.setHorizontalFadingEdgeEnabled(true);
    candidateScroll.setFadingEdgeLength(ui.dp(12));
    items = line();
    more = ui.button(context.getString(R.string.pinyin_more_candidates), () -> listener.onMoreCandidates());
    candidateScroll.addView(items, new LayoutParams(-2, -1));
    candidateRow.addView(candidateScroll, new LinearLayout.LayoutParams(-1, -2));
    clear = ui.tool(R.drawable.ic_kb_close, R.string.kb_clear_composition, () -> {
      setExpanded(false);
      listener.onDismissCandidates();
    });
    row.addView(clear, new LinearLayout.LayoutParams(ui.dp(40), -1));
    expand = ui.tool(R.drawable.ic_kb_collapse, R.string.ux_more_candidates, () -> setExpanded(true));
    collapse = ui.tool(R.drawable.ic_kb_expand, R.string.ux_candidate_collapse, () -> setExpanded(false));
    row.addView(expand, new LinearLayout.LayoutParams(ui.dp(42), -1));
    row.addView(collapse, new LinearLayout.LayoutParams(ui.dp(42), -1));
    row.setVisibility(GONE);

    expandedScroll = new ScrollView(context);
    expandedItems = new LinearLayout(context);
    expandedItems.setOrientation(LinearLayout.VERTICAL);
    expandedScroll.addView(expandedItems, new LayoutParams(-1, -2));

    voice = line();
    voice.setPadding(ui.dp(4), 0, ui.dp(10), 0);
    voice.addView(ui.tool(R.drawable.ic_kb_close, R.string.kb_voice_cancel,
        () -> listener.onVoiceAction(true)), new LinearLayout.LayoutParams(ui.dp(46), -1));
    meter = new VoiceMeter(context, ui);
    voice.addView(meter, new LinearLayout.LayoutParams(ui.dp(48), -1));
    voiceStatus = ui.label("", 15, false);
    voiceStatus.setPadding(ui.dp(9), 0, ui.dp(5), 0);
    voiceStatus.setMaxLines(2);
    voiceStatus.setEllipsize(TextUtils.TruncateAt.END);
    voiceStatus.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    voice.addView(voiceStatus, weight());
    stopVoice = ui.button(context.getString(R.string.kb_voice_stop), () -> listener.onVoiceAction(false));
    stopVoice.setTextColor(ui.onAccent);
    stopVoice.setBackground(ui.round(ui.accentFill, 20));
    voice.addView(stopVoice, new LinearLayout.LayoutParams(-2, ui.dp(36)));
    voice.setVisibility(GONE);
    addView(voice, new LayoutParams(-1, -1));
    candidateRowHeight = measureCandidateRowHeight();
  }

  private LinearLayout line()
  {
    LinearLayout l = new LinearLayout(getContext());
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -1, 1); }

  public void attachKeyboard(View keyboard, FrameLayout overlay, KeyboardToolbar.Host host)
  {
    keys = keyboard;
    panel = overlay;
    panel.addView(expandedScroll, new LayoutParams(-1, -1));
    panel.setOnClickListener(v -> {}); // Blank space must not type through the panel.
    toolbar.setHost(host);
  }

  public void attachLatinCandidates(CandidatesView view)
  {
    if (view.getParent() != null) ((ViewGroup)view.getParent()).removeView(view);
    latinCandidates = view;
    addView(view, new LayoutParams(-1, -1));
    view.setOnCandidatesChanged(visible -> { latinVisible = visible; renderStrip(); });
  }

  public void setListener(Listener listener) { this.listener = listener; }

  public void setVoiceStatus(int message)
  {
    voiceMessage = message;
    if (message != 0)
    {
      dismissReadingMenu();
      setExpanded(false);
      updateVoiceText();
    }
    else
    {
      meter.clear();
      terminalTranscript = "";
      voiceStatus.setText("");
      voiceHold = cancelOnRelease = false;
    }
    voice.setVisibility(message == 0 ? GONE : VISIBLE);
    renderStrip();
  }

  public void setVoiceGesture(boolean hold, boolean cancel)
  {
    voiceHold = hold;
    cancelOnRelease = cancel;
    updateVoiceText();
  }

  public void setTerminalTranscript(String text)
  {
    terminalTranscript = text;
    updateVoiceText();
  }

  private void updateVoiceText()
  {
    if (voiceMessage == 0) return;
    stopVoice.setVisibility(voiceHold || voiceMessage == R.string.voice_status_recognizing ? GONE : VISIBLE);
    voiceStatus.setTextColor(cancelOnRelease ? ui.accent : ui.text);
    if (cancelOnRelease) voiceStatus.setText(R.string.kb_voice_release_cancel);
    else if (!terminalTranscript.isEmpty()) voiceStatus.setText(terminalTranscript);
    else voiceStatus.setText(voiceHold && voiceMessage == R.string.voice_status_listening
        ? R.string.kb_voice_hold : voiceMessage);
  }

  public void setVoiceLevel(float level) { meter.append(level); }

  public void refreshConfig(Config config)
  {
    candidateRowHeight = measureCandidateRowHeight();
    expandedWidth = -1;
    toolbar.refreshOffer();
    requestLayout();
  }

  private int measureCandidateRowHeight()
  {
    TextView sample = ui.label("你", CANDIDATE_TEXT_SP, false);
    int natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
    sample.measure(natural, natural);
    headerHeight = Math.max(ui.dp(20), preedit.getLineHeight() + ui.dp(2));
    header.getLayoutParams().height = expanded ? LayoutParams.MATCH_PARENT : headerHeight;
    int compact = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 48 : 58;
    int height = Math.max(ui.dp(compact), headerHeight + sample.getMeasuredHeight() + ui.dp(4));
    candidateScroll.getLayoutParams().height = height - headerHeight;
    return height;
  }

  public void setSpellingOptions(List<String> options)
  {
    if (spellingOptions.equals(options)) return;
    dismissReadingMenu();
    spellingOptions = new ArrayList<>(options);
  }

  public void setState(boolean chinese, boolean nineKey, String composition,
      List<String> candidates, boolean hasMore)
  {
    boolean changed = this.chinese != chinese || this.nineKey != nineKey
        || !composition.equals(previousComposition);
    this.chinese = chinese;
    this.nineKey = nineKey;
    boolean moreChanged = this.hasMore != hasMore;
    this.hasMore = hasMore;
    if (changed)
    {
      dismissReadingMenu();
      setExpanded(false);
      preedit.setText(composition);
      preedit.setContentDescription(getContext().getString(R.string.pinyin_commit_raw, composition));
      preedit.setLongClickable(!composition.isEmpty());
      clear.setContentDescription(getContext().getString(composition.isEmpty()
          ? R.string.kb_close_predictions : R.string.kb_clear_composition));
      previousComposition = composition;
    }
    readings.setVisibility(spellingOptions.size() > 1 ? VISIBLE : GONE);
    if (changed || moreChanged || !previousCandidates.equals(candidates))
    {
      boolean appended = !changed && candidates.size() >= previousCandidates.size()
          && candidates.subList(0, previousCandidates.size()).equals(previousCandidates);
      previousCandidates = new ArrayList<>(candidates);
      if (!appended) candidateScroll.scrollTo(0, 0);
      renderItems();
      expandedWidth = -1;
    }
    renderStrip();
  }

  private void renderStrip()
  {
    boolean available = voice.getVisibility() == GONE;
    boolean hasComposition = !previousComposition.isEmpty();
    boolean showChinese = available && chinese && (hasComposition || !previousCandidates.isEmpty());
    boolean showLatin = available && !chinese && latinVisible;
    boolean canExpand = hasMore || previousCandidates.size() > 1;
    header.setVisibility(hasComposition || expanded ? VISIBLE : GONE);
    preedit.setEnabled(hasComposition);
    candidateScroll.setVisibility(expanded ? GONE : VISIBLE);
    clear.setVisibility(!hasComposition || !canExpand || expanded ? VISIBLE : GONE);
    expand.setVisibility(!expanded && canExpand ? VISIBLE : GONE);
    collapse.setVisibility(expanded ? VISIBLE : GONE);
    if (latinCandidates != null) latinCandidates.setVisibility(showLatin ? VISIBLE : GONE);
    row.setVisibility(showChinese ? VISIBLE : GONE);
    toolbar.setVisibility(available && !showChinese && !showLatin ? VISIBLE : GONE);
  }

  private TextView candidate(String text, int index)
  {
    TextView v = ui.label(text, CANDIDATE_TEXT_SP, false);
    v.setGravity(Gravity.CENTER);
    v.setOnClickListener(view -> {
      setExpanded(false);
      listener.onCandidateSelected(index);
    });
    v.setSingleLine();
    v.setMinWidth(ui.dp(40));
    v.setPadding(ui.dp(9), 0, ui.dp(9), 0);
    v.setTextColor(index == 0 ? ui.accent : ui.text);
    ui.touchBackground(v, index == 0 ? ui.surface : ui.background);
    return v;
  }

  private void renderItems()
  {
    // Keep the first page of views across words. Only the index is captured.
    int count = previousCandidates.size();
    items.removeView(more);
    for (int i = count; i < Math.min(items.getChildCount(), firstPage.length); i++)
      firstPage[i].setText(null);
    if (items.getChildCount() > count) items.removeViews(count, items.getChildCount() - count);
    for (int i = 0; i < count; i++)
    {
      String text = previousCandidates.get(i);
      if (i < items.getChildCount())
      {
        TextView v = (TextView)items.getChildAt(i);
        if (!text.contentEquals(v.getText())) v.setText(text);
      }
      else
      {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -1);
        if (i == 0) p.setMargins(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
        TextView v = i < firstPage.length ? firstPage[i] : null;
        if (v == null)
        {
          v = candidate(text, i);
          if (i < firstPage.length) firstPage[i] = v;
        }
        else v.setText(text);
        items.addView(v, p);
      }
    }
    if (hasMore) items.addView(more, new LinearLayout.LayoutParams(-2, -1));
  }

  public boolean closeExpanded()
  {
    if (!expanded) return false;
    setExpanded(false);
    return true;
  }

  private void setExpanded(boolean value)
  {
    if (value == expanded || panel == null) return;
    expanded = value;
    header.getLayoutParams().height = expanded ? LayoutParams.MATCH_PARENT : headerHeight;
    preedit.setTextSize(expanded ? 17 : 14);
    if (expanded)
    {
      // MATCH_PARENT inside a wrap-content FrameLayout still measures the
      // whole word list on the first pass. Constrain the scroll viewport to
      // the current keys, including the terminal strip and any system inset.
      panel.getLayoutParams().height = keys.getMeasuredHeight();
      expandedWidth = -1;
      expandedScroll.scrollTo(0, 0);
      renderExpandedItems(availableWidth(getWidth()));
    }
    else expandedItems.removeAllViews();
    keys.setVisibility(expanded ? INVISIBLE : VISIBLE);
    panel.setVisibility(expanded ? VISIBLE : GONE);
    renderStrip();
  }

  private int availableWidth(int width)
  {
    return Math.max(1, width - getPaddingLeft() - getPaddingRight());
  }

  @Override public WindowInsets onApplyWindowInsets(WindowInsets insets)
  {
    if (Build.VERSION.SDK_INT >= 35)
    {
      android.graphics.Insets safe = insets.getInsets(
          WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      setPadding(safe.left, 0, safe.right, 0);
      if (panel != null) panel.setPadding(safe.left, 0, safe.right, safe.bottom);
    }
    return insets;
  }

  @Override protected void onMeasure(int widthSpec, int heightSpec)
  {
    int w = availableWidth(MeasureSpec.getSize(widthSpec));
    if (expanded && expandedWidth != w) renderExpandedItems(w);
    super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(candidateRowHeight, MeasureSpec.EXACTLY));
  }

  private void renderExpandedItems(int available)
  {
    expandedWidth = available;
    expandedItems.removeAllViews();
    LinearLayout line = null;
    int columns = Math.max(1, available / ui.dp(56));
    int column = 0;
    for (int i = 0; i < previousCandidates.size(); i++)
    {
      String text = previousCandidates.get(i);
      TextView v = candidate(text, i);
      int gap = ui.dp(3);
      v.setPadding(gap, 0, gap, 0);
      int need = (int)Math.ceil(v.getPaint().measureText(text)) + 4 * gap;
      int span = Math.min(columns, Math.max(1, (int)Math.ceil(need * (float)columns / available)));
      if (line == null || column + span > columns)
      {
        line = line();
        int height = Math.max(ui.dp(48), v.getLineHeight() + ui.dp(10));
        expandedItems.addView(line, new LinearLayout.LayoutParams(-1, height));
        column = 0;
      }
      int width = available * (column + span) / columns - available * column / columns;
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width - 2 * gap, -1);
      p.setMargins(gap, gap, gap, gap);
      if (need > available)
      {
        HorizontalScrollView overflow = new HorizontalScrollView(getContext());
        overflow.addView(v, new LayoutParams(need, -1));
        line.addView(overflow, p);
      }
      else line.addView(v, p);
      column += span;
    }
    if (hasMore)
      expandedItems.addView(ui.button(getContext().getString(R.string.pinyin_more_candidates),
          () -> listener.onMoreCandidates()), new LinearLayout.LayoutParams(-1, ui.dp(48)));
  }

  private void showOptions(boolean readingsOnly)
  {
    dismissReadingMenu();
    ListPopupWindow menu = new ListPopupWindow(getContext());
    readingMenu = menu;
    List<String> choices = spellingOptions;
    String composition = previousComposition;
    boolean wasChinese = chinese;
    boolean wasNineKey = nineKey;
    List<String> labels = new ArrayList<>();
    if (!readingsOnly && wasChinese)
      labels.add(getContext().getString(wasNineKey ? R.string.ux_candidate_layout_full : R.string.ux_candidate_layout_nine));
    boolean canToggle = !readingsOnly && wasChinese && (expanded || hasMore || previousCandidates.size() > 1);
    int expansionChoice = canToggle ? labels.size() : -1;
    if (canToggle)
      labels.add(getContext().getString(expanded ? R.string.ux_candidate_collapse : R.string.ux_more_candidates));
    int pagingChoice = !readingsOnly && wasChinese && expanded && hasMore ? labels.size() : -1;
    if (pagingChoice >= 0)
      labels.add(getContext().getString(R.string.pinyin_more_candidates));
    int spellingStart = labels.size();
    labels.addAll(choices);
    menu.setAnchorView(readingsOnly ? readings : preedit);
    menu.setDropDownGravity(readingsOnly ? Gravity.END : Gravity.START);
    menu.setWidth(Math.min(ui.dp(readingsOnly ? 152 : 180), availableWidth(getWidth())));
    android.graphics.drawable.GradientDrawable card = ui.round(ui.surface, 14);
    card.setStroke(ui.dp(1), ui.border);
    menu.setBackgroundDrawable(card);
    // Keep the editor's input focus while the user chooses a reading.
    menu.setModal(false);
    menu.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
    ArrayAdapter<String> adapter = new ArrayAdapter<String>(getContext(), android.R.layout.simple_list_item_1, labels) {
      @Override public View getView(int index, View reused, ViewGroup parent)
      {
        TextView item = (TextView)super.getView(index, reused, parent);
        item.setMinHeight(ui.dp(46));
        item.setPadding(ui.dp(16), ui.dp(8), ui.dp(12), ui.dp(8));
        item.setSingleLine();
        item.setEllipsize(TextUtils.TruncateAt.END);
        item.setTextSize(16);
        item.setTextColor(index < spellingStart ? ui.secondary : ui.text);
        ui.touchBackground(item, android.graphics.Color.TRANSPARENT);
        return item;
      }
    };
    menu.setAdapter(adapter);
    sizeReadingMenu(menu, adapter);
    Runnable unregisterBack = Build.VERSION.SDK_INT >= 33
        ? MenuBackCallback.register(preedit, menu) : () -> {};
    menu.setOnDismissListener(() -> {
      unregisterBack.run();
      if (readingMenu == menu) readingMenu = null;
    });
    menu.setOnItemClickListener((parent, view, choice, id) -> {
      menu.dismiss();
      if (listener == null || !composition.equals(previousComposition) || wasChinese != chinese
          || wasNineKey != nineKey) return;
      if (choice == expansionChoice)
      {
        if (expanded || hasMore || previousCandidates.size() > 1) setExpanded(!expanded);
        return;
      }
      if (choice == pagingChoice)
      {
        if (expanded && hasMore) listener.onMoreCandidates();
        return;
      }
      setExpanded(false);
      if (!readingsOnly && choice == 0) listener.onLayoutSwitch();
      else
      {
        int index = spellingOptions.indexOf(choices.get(choice - spellingStart));
        if (index >= 0) listener.onSpellingSelected(index);
      }
    });
    menu.show();
  }

  private void sizeReadingMenu(ListPopupWindow menu, ArrayAdapter<String> adapter)
  {
    Rect frame = new Rect();
    preedit.getWindowVisibleDisplayFrame(frame);
    int[] anchor = new int[2];
    preedit.getLocationOnScreen(anchor);
    int spaceAbove = anchor[1] - frame.top;

    Rect padding = new Rect();
    Drawable background = menu.getBackground();
    if (background != null) background.getPadding(padding);
    int itemWidth = Math.max(0, menu.getWidth() - padding.left - padding.right);
    int widthSpec = MeasureSpec.makeMeasureSpec(itemWidth, MeasureSpec.EXACTLY);
    int heightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
    int menuHeight = padding.top + padding.bottom;
    int rowCount = Math.min(READING_MENU_ROWS, adapter.getCount());
    int usableHeight = menuHeight;
    View item = null;
    for (int i = 0; i < rowCount; i++)
    {
      item = adapter.getView(i, item, this);
      item.measure(widthSpec, heightSpec);
      menuHeight += item.getMeasuredHeight();
      if (i < 2) usableHeight = menuHeight;
    }
    // Leave the editor visible when even the first two rows cannot fit above.
    boolean openAbove = spaceAbove >= usableHeight;
    int spaceBelow = frame.bottom - anchor[1];
    int height = Math.max(1, Math.min(menuHeight, openAbove ? spaceAbove : spaceBelow));
    menu.setHeight(height);
    // The platform positions a dropdown from the bottom of its anchor.
    menu.setVerticalOffset(-preedit.getHeight() - (openAbove ? height : 0));
  }

  public boolean dismissReadingMenu()
  {
    ListPopupWindow menu = readingMenu;
    if (menu == null) return false;
    readingMenu = null;
    menu.dismiss();
    return true;
  }

  @android.annotation.TargetApi(33)
  private static final class MenuBackCallback
  {
    static Runnable register(View anchor, ListPopupWindow menu)
    {
      OnBackInvokedDispatcher dispatcher = anchor.findOnBackInvokedDispatcher();
      if (dispatcher == null) return () -> {};
      OnBackInvokedCallback back = menu::dismiss;
      dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back);
      return () -> dispatcher.unregisterOnBackInvokedCallback(back);
    }
  }

  @Override protected void onDetachedFromWindow()
  {
    dismissReadingMenu();
    setExpanded(false);
    super.onDetachedFromWindow();
  }
}
