package juloo.keyboard2.pinyin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.Arrays;
import juloo.keyboard2.KeyboardUi;

/** A rolling envelope of peak values from the active speech session. */
final class VoiceMeter extends View
{
  private final float[] levels = new float[11];
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

  VoiceMeter(Context context, KeyboardUi ui)
  {
    super(context);
    paint.setColor(ui.accentFill);
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeWidth(ui.dp(2.5f));
  }

  void append(float level)
  {
    System.arraycopy(levels, 1, levels, 0, levels.length - 1);
    levels[levels.length - 1] = level;
    invalidate();
  }

  void clear()
  {
    Arrays.fill(levels, 0);
    invalidate();
  }

  @Override protected void onDraw(Canvas canvas)
  {
    float center = getHeight() / 2f;
    for (int i = 0; i < levels.length; i++)
    {
      float x = (i + .5f) * getWidth() / levels.length;
      float h = center * (.04f + levels[i] * .48f);
      canvas.drawLine(x, center - h, x, center + h, paint);
    }
  }
}
