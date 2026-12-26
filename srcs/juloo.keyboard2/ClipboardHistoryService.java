package juloo.keyboard2;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build.VERSION;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.TimeUnit;

public final class ClipboardHistoryService
{
  /** Start the service on startup and start listening to clipboard changes. */
  public static void on_startup(Context ctx, ClipboardPasteCallback cb)
  {
    get_service(ctx);
    _paste_callback = cb;
  }

  /** Start the service if it hasn't been started before. Returns [null] if the
      feature is unsupported. */
  public static ClipboardHistoryService get_service(Context ctx)
  {
    if (VERSION.SDK_INT <= 11)
      return null;
    if (_service == null)
      _service = new ClipboardHistoryService(ctx.getApplicationContext());
    return _service;
  }

  public static void set_history_enabled(boolean e)
  {
    Config.globalConfig().set_clipboard_history_enabled(e);
    if (_service == null)
      return;
    if (e)
      _service.capture_current_clip();
    else
      _service.clear_history();
  }

  /** Send the given string to the editor. */
  public static void paste(String clip)
  {
    if (_service != null) _service.dismiss_suggestion();
    if (_paste_callback != null)
      _paste_callback.paste_from_clipboard_pane(clip);
  }

  /** A terminal can interpret line breaks, tabs and escape sequences as input. */
  public static boolean needs_terminal_preview(String text)
  {
    if (text == null) return false;
    for (int i = 0; i < text.length(); i++)
    {
      char c = text.charAt(i);
      if (Character.isISOControl(c) || c == '\u2028' || c == '\u2029') return true;
    }
    return false;
  }

  public void copy_to_system(String text)
  {
    _cm.setPrimaryClip(ClipData.newPlainText("", text));
  }

  /** The maximum size limits the amount of user data stored in memory but also
      gives a sense to the user that the history is not persisted and can be
      forgotten as soon as the app stops. */
  public static final int MAX_HISTORY_SIZE = 30;

  static ClipboardHistoryService _service = null;
  static ClipboardPasteCallback _paste_callback = null;

  ClipboardManager _cm;
  private long lastCopy, dismissedCopy;
  List<HistoryEntry> _history;
  private final CopyOnWriteArraySet<OnClipboardHistoryChange> _listeners =
      new CopyOnWriteArraySet<>();

  ClipboardHistoryService(Context ctx)
  {
    _history = new ArrayList<HistoryEntry>();
    _cm = (ClipboardManager)ctx.getSystemService(Context.CLIPBOARD_SERVICE);
    _cm.addPrimaryClipChangedListener(this.new SystemListener());
  }

  public synchronized List<String> clear_expired_and_get_history()
  {
    long now_ms = System.currentTimeMillis();
    List<String> dst = new ArrayList<String>();
    Iterator<HistoryEntry> it = _history.iterator();
    while (it.hasNext())
    {
      HistoryEntry ent = it.next();
      if (ent.expiry_timestamp <= now_ms)
        it.remove();
      else
        dst.add(ent.content);
    }
    return dst;
  }

  /** This will call [on_clipboard_history_change]. */
  public synchronized void remove_history_entry(String clip)
  {
    for (Iterator<HistoryEntry> it = _history.iterator(); it.hasNext();)
      if (it.next().content.equals(clip)) it.remove();
    notify_changed();
  }

  /** Add clipboard entries to the history, skipping duplicates and
      empty strings. */
  public synchronized void add_clip(String clip)
  {
    if (!Config.globalConfig().clipboard_history_enabled)
      return;
    add_bounded(clip);
    notify_changed();
  }

  private void add_bounded(String clip)
  {
    if (clip == null || clip.isEmpty() || clip.length() > 65536) return;
    for (Iterator<HistoryEntry> it = _history.iterator(); it.hasNext();)
      if (it.next().content.equals(clip)) it.remove();
    _history.add(0, new HistoryEntry(clip));
    int chars = 0;
    for (int i = 0; i < _history.size(); i++)
    {
      chars += _history.get(i).content.length();
      if (i >= MAX_HISTORY_SIZE || chars > 262144)
      {
        _history.subList(i, _history.size()).clear();
        break;
      }
    }
  }

  /** Explicit deletion only; pinning/removing history must not erase unrelated clips. */
  public synchronized void delete_history_entry(String text)
  {
    if (text.equals(current_text())) clear_current();
    remove_history_entry(text);
  }

  public synchronized void restore_history_entry(String text)
  {
    // Explicit Undo may restore a clip even with automatic capture disabled.
    add_bounded(text);
    notify_changed();
  }

  private void clear_current()
  {
    try
    {
      if (VERSION.SDK_INT >= 28) _cm.clearPrimaryClip();
      else _cm.setPrimaryClip(ClipData.newPlainText("", ""));
    }
    catch (RuntimeException disconnected) {}
  }

  public void clear_history_and_current() { clear_current(); clear_history(); }

  private ClipData readable_clip()
  {
    try
    {
      ClipData clip = _cm.getPrimaryClip();
      if (clip != null && VERSION.SDK_INT >= 24 && clip.getDescription().getExtras() != null
          && clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE", false))
        return null;
      return clip;
    }
    catch (RuntimeException disconnected) { return null; }
  }

  public String current_text()
  {
    ClipData clip = readable_clip();
    if (clip == null || clip.getItemCount() == 0) return null;
    CharSequence text = clip.getItemAt(0).getText();
    return text == null || text.length() == 0 || text.length() > 65536 ? null : text.toString();
  }

  /** A short-lived toolbar suggestion, independent of clipboard history.
      Never retain a second copy of the text when the keyboard is hidden. */
  public long suggestion_remaining_ms()
  {
    if (VERSION.SDK_INT >= 26)
    {
      android.content.ClipDescription description = _cm.getPrimaryClipDescription();
      if (description == null) return 0;
      lastCopy = description.getTimestamp();
    }
    if (lastCopy <= dismissedCopy) return 0;
    return Math.max(0, lastCopy + 60000L - System.currentTimeMillis());
  }

  public void dismiss_suggestion() { dismissedCopy = lastCopy; }

  public void remove_on_clipboard_history_change(OnClipboardHistoryChange listener)
  { _listeners.remove(listener); }

  public synchronized void clear_history()
  {
    _history.clear();
    notify_changed();
  }

  public void set_on_clipboard_history_change(OnClipboardHistoryChange l) { _listeners.add(l); }

  private void notify_changed()
  {
    for (OnClipboardHistoryChange listener : _listeners)
      listener.on_clipboard_history_change();
  }

  public static interface OnClipboardHistoryChange
  {
    public void on_clipboard_history_change();
  }

  /** Refresh the pane and quick paste once, including when a clip was cleared
      or marked sensitive. Only record text when the user opted in. */
  public synchronized void capture_current_clip()
  {
    ClipData clip = Config.globalConfig().clipboard_history_enabled ? readable_clip() : null;
    if (clip != null)
    {
      for (int i = clip.getItemCount() - 1; i >= 0; i--)
      {
        CharSequence text = clip.getItemAt(i).getText();
        if (text != null) add_bounded(text.toString());
      }
    }
    notify_changed();
  }

  int get_history_ttl_minutes() {
    return Config.globalConfig().clipboard_history_duration;
  }

  final class SystemListener implements ClipboardManager.OnPrimaryClipChangedListener
  {
    public SystemListener() {}

    @Override
    public void onPrimaryClipChanged()
    {
      lastCopy = System.currentTimeMillis();
      capture_current_clip();
    }
  }

  static final class HistoryEntry
  {
    public final String content;

    /** Time at which the entry expires. */
    public final long expiry_timestamp;

    public HistoryEntry(String c)
    {
      content = c;
        final int historyTtlMinutes = _service.get_history_ttl_minutes();
        if (historyTtlMinutes >= 0) {
            expiry_timestamp = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(historyTtlMinutes);
        } else {
            expiry_timestamp = Long.MAX_VALUE;
        }
    }
  }

  public interface ClipboardPasteCallback
  {
    public void paste_from_clipboard_pane(String content);
  }
}
