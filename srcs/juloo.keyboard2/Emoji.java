package juloo.keyboard2;

import android.content.res.Resources;
import android.graphics.Paint;
import android.os.Build;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;

/** An emoji category or a family of skin-tone variants. */
final class Emoji
{
  private static final List<Emoji> groups = new ArrayList<>();
  private static final HashMap<String, Emoji> variants = new HashMap<>();
  private static final Pattern TONES = Pattern.compile("[🏻-🏿\ufe0f]");
  private final List<String> entries = new ArrayList<>();
  private boolean checked;

  private static void load(Resources res)
  {
    if (!groups.isEmpty()) return;
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.openRawResource(R.raw.emojis))))
    {
      List<String> all = new ArrayList<>();
      String line;
      while (!(line = reader.readLine()).isEmpty()) all.add(line);
      String[] offsets = reader.readLine().split(" ");
      for (int i = 0; i < offsets.length; i++)
      {
        int start = Integer.parseInt(offsets[i]);
        int end = i + 1 < offsets.length ? Integer.parseInt(offsets[i + 1]) : all.size();
        Emoji group = new Emoji();
        HashMap<String, String> bases = new HashMap<>();
        for (String value : all.subList(start, end))
        {
          String key = TONES.matcher(value).replaceAll("");
          String base = bases.get(key);
          if (base == null)
          {
            bases.put(key, value);
            group.entries.add(value);
          }
          else
          {
            Emoji family = variants.get(base);
            if (family == null)
            {
              family = new Emoji();
              family.entries.add(base);
              variants.put(base, family);
            }
            family.entries.add(value);
            variants.put(value, family);
          }
        }
        groups.add(group);
      }
    }
    catch (IOException e) { Logs.exn("Emoji.init() failed", e); }
  }

  /** Check font support lazily. Even a short list of people can have thousands of variants. */
  private List<String> supported()
  {
    if (!checked && Build.VERSION.SDK_INT >= 23)
    {
      Paint paint = new Paint();
      for (Iterator<String> it = entries.iterator(); it.hasNext();)
        if (!paint.hasGlyph(it.next())) it.remove();
    }
    checked = true;
    return entries;
  }

  static int getNumGroups(Resources res)
  {
    load(res);
    return groups.size();
  }

  static List<String> group(Resources res, int index)
  {
    load(res);
    return groups.get(index).supported();
  }

  static List<String> variants(String glyph)
  {
    Emoji family = variants.get(glyph);
    return family == null || family.supported().size() < 2 ? null : family.entries;
  }
}
