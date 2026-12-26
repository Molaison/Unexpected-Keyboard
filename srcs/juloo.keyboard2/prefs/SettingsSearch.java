package juloo.keyboard2.prefs;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.SearchView;
import java.util.Locale;

/** Shared filter for the key, layout and dictionary lists. */
public final class SettingsSearch extends SearchView
{
  public interface Filter { void apply(String query); }

  public SettingsSearch(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  public void bind(int hint, Filter filter)
  {
    setQueryHint(getContext().getString(hint));
    setOnQueryTextListener(new OnQueryTextListener() {
      @Override public boolean onQueryTextChange(String query)
      {
        filter.apply(query.trim().toLowerCase(Locale.ROOT));
        return true;
      }

      @Override public boolean onQueryTextSubmit(String query)
      {
        clearFocus();
        return true;
      }
    });
    filter.apply("");
  }
}
