package juloo.keyboard2.dict;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import juloo.keyboard2.R;
import juloo.keyboard2.prefs.SettingsSearch;

public class DictionariesActivity extends Activity
{
  @Override public void onCreate(Bundle savedInstanceState)
  {
    setTheme(R.style.SettingsPage);
    super.onCreate(savedInstanceState);
    setTitle(R.string.dictionary_page_title);
    setContentView(R.layout.dictionaries_activity);
    ((TextView)findViewById(R.id.settings_title)).setText(getTitle());
    findViewById(R.id.settings_back).setOnClickListener(v -> finish());
    DictionaryListView recommended = findViewById(R.id.dictionary_recommended_list);
    DictionaryListView others = findViewById(R.id.dictionary_other_list);
    SettingsSearch search = findViewById(R.id.settings_search);
    search.bind(R.string.settings_dictionary_search, query -> {
      boolean hasRecommended = recommended.filter(query);
      boolean hasOthers = others.filter(query);
      findViewById(R.id.dictionary_intro).setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
      findViewById(R.id.dictionary_recommended_heading).setVisibility(hasRecommended ? View.VISIBLE : View.GONE);
      findViewById(R.id.dictionary_other_heading).setVisibility(hasOthers ? View.VISIBLE : View.GONE);
      findViewById(R.id.settings_empty).setVisibility(hasRecommended || hasOthers ? View.GONE : View.VISIBLE);
      findViewById(R.id.dictionary_scroll).scrollTo(0, 0);
    });
  }
}
