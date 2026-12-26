package juloo.keyboard2;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.TextView;
import java.util.List;

/** A recycled grid. Gaps are drawn inside each key's touch area. */
public final class EmojiGridView extends GridView
{
  static final int GROUP_LAST_USE = -1;

  private final KeyboardUi ui;
  private final Theme keys;
  private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
  private int minCell, minHeight, cellHeight;
  private boolean symbols, code;
  private float labelSize;

  public EmojiGridView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    ui = new KeyboardUi(context);
    keys = new Theme(context, attrs);
  }

  public void setEmojiGroup(int group)
  {
    show(false, group, Emoji.group(getResources(), group));
  }

  void show(boolean symbols, int group, List<String> entries)
  {
    this.symbols = symbols;
    code = symbols && group == SymbolKeys.CODE;
    updateMetrics();
    setAdapter(new Glyphs(entries));
  }

  private void updateMetrics()
  {
    labelSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
        symbols ? 21 : 28, getResources().getDisplayMetrics());
    TextPaint paint = new TextPaint();
    paint.setTextSize(labelSize);
    int width = (int)Math.ceil(paint.measureText(symbols ? "（）" : "😀"));
    int glyphHeight = paint.getFontMetricsInt(null);
    minCell = Math.max(ui.dp(44), Math.max(width, glyphHeight) + ui.dp(8));
    minHeight = Math.max(ui.dp(38), glyphHeight + ui.dp(symbols ? 8 : 4));
    cellHeight = minCell;
    setColumnWidth(minCell);
  }

  @Override protected void onConfigurationChanged(Configuration config)
  {
    super.onConfigurationChanged(config);
    updateMetrics();
    if (getAdapter() != null) ((Glyphs)getAdapter()).notifyDataSetChanged();
  }

  @Override protected void onMeasure(int widthSpec, int heightSpec)
  {
    int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
    int height = MeasureSpec.getSize(heightSpec);
    int columns = Math.max(1, width / minCell);
    if (symbols)
    {
      // Groups are arranged in logical rows of six on phones and twelve on wide screens.
      int max = width < ui.dp(460) ? 6 : width < ui.dp(630) ? 8 : 12;
      columns = Math.min(max, columns);
    }
    setNumColumns(columns);
    int targetRows = Math.round((float)height / ui.dp(48));
    int rows = Math.max(1, Math.min(targetRows, height / minHeight));
    cellHeight = Math.max(minHeight, height / rows);
    super.onMeasure(widthSpec, heightSpec);
  }

  private final class Glyphs extends BaseAdapter
  {
    private final List<String> items;

    Glyphs(List<String> entries) { items = entries; }

    @Override public int getCount() { return items.size(); }
    @Override public String getItem(int pos) { return items.get(pos); }
    @Override public long getItemId(int pos) { return pos; }

    @Override public View getView(int pos, View old, ViewGroup parent)
    {
      Cell cell = old == null ? new Cell() : (Cell)old;
      if (cell.getLayoutParams() == null || cell.getLayoutParams().height != cellHeight)
        cell.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cellHeight));
      String label = items.get(pos);
      cell.setText(label);
      cell.position = pos;
      cell.setTextSize(TypedValue.COMPLEX_UNIT_PX, symbols && label.length() > 1
          ? labelSize * .88f : labelSize);
      cell.setContentDescription(symbols && SymbolKeys.isPair(label)
          ? getContext().getString(R.string.symbol_pair_label, label) : null);
      cell.variants = !symbols && Emoji.variants(label) != null;
      cell.setLongClickable(cell.variants);
      return cell;
    }
  }

  private final class Cell extends TextView
  {
    int position;
    boolean variants;

    Cell()
    {
      super(ui.context);
      setTextColor(ui.text);
      setGravity(Gravity.CENTER);
      setIncludeFontPadding(false);
      // A scrolling single-line TextView offsets its canvas to centre text.
      // Keep the custom keycap and variant mark in the visible cell bounds.
      setMaxLines(1);
      setTextDirection(TEXT_DIRECTION_LTR);
      setFocusable(false);
      // GridView defers clicks and cancels them on the next quick tap. Each
      // cell owns its tap and variant menu while the grid handles scrolling.
      setOnClickListener(v -> performItemClick(v, position, position));
      setOnLongClickListener(v -> getOnItemLongClickListener()
          .onItemLongClick(EmojiGridView.this, v, position, position));
      if (code) setTypeface(Typeface.MONOSPACE);
      if (!symbols) ui.touchBackground(this, ui.background);
    }

    @Override protected void onDraw(Canvas canvas)
    {
      if (symbols)
      {
        float x = ui.dp(2.5f), y = ui.dp(3), r = keys.keyBorderRadius, bottom = getHeight() - y;
        if (keys.keyDepth > 0)
        {
          fill.setColor(keys.colorKeyEdge);
          canvas.drawRoundRect(x, y + keys.keyDepth, getWidth() - x, bottom, r, r, fill);
        }
        fill.setColor(isPressed() ? ui.pressed : keys.colorKey);
        canvas.drawRoundRect(x, y, getWidth() - x, bottom - keys.keyDepth, r, r, fill);
      }
      super.onDraw(canvas);
      if (variants)
      {
        fill.setColor(ui.secondary);
        canvas.drawCircle(getWidth() - ui.dp(6), getHeight() - ui.dp(6), ui.dp(1.5f), fill);
      }
    }
  }
}
