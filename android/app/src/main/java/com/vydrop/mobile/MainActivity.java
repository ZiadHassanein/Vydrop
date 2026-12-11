package com.vydrop.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.LoaderManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.*;
import java.util.*;
import java.util.concurrent.ExecutionException;

public final class MainActivity extends Activity implements LoaderManager.LoaderCallbacks<Cursor> {
    private static final int ADD = 0, QUEUE = 1, LIBRARY = 2;
    private static final int[] TITLES = {R.string.add, R.string.queue, R.string.library};
    private static final int[] ICONS = {R.drawable.ic_add, R.drawable.ic_queue, R.drawable.ic_library};
    private Views ui;
    private AppUpdates updates;
    private SharedPreferences prefs;
    private LinearLayout navigation, recent, summary, choices;
    private FrameLayout body;
    private ScrollView addPage;
    private EditText input, search;
    private int inputRevision;
    private ListView queueList, libraryList;
    private TextView queueEmpty, libraryEmpty;
    private final List<WorkInfo> queue = new ArrayList<>();
    private final List<Integer> matches = new ArrayList<>();
    private final Set<UUID> observed = new HashSet<>();
    private final Set<String> dismissed = new HashSet<>();
    private LiveData<List<WorkInfo>> jobs;
    private final Observer<List<WorkInfo>> observer = this::renderJobs;
    private Cursor savedFiles;
    private DownloadOption option;
    private int tab, filter, active;
    private boolean rail;
    private long opened;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Views(this);
        prefs = getPreferences(0);
        option = DownloadOption.from(prefs.getString("option", null));
        opened = state == null ? System.currentTimeMillis() : state.getLong("opened");
        if (state != null) {
            tab = state.getInt("tab");
            filter = state.getInt("filter");
            if (state.containsKey("dismissed")) dismissed.addAll(state.getStringArrayList("dismissed"));
            if (state.containsKey("observed"))
                for (String id : state.getStringArrayList("observed")) observed.add(UUID.fromString(id));
        }
        buildPage();
        jobs = WorkManager.getInstance(this).getWorkInfosByTagLiveData(VideoWorker.TAG);
        getLoaderManager().initLoader(0, null, this);
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0)
            receive(getIntent());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
        state.putInt("filter", filter);
        state.putLong("opened", opened);
        state.putStringArrayList("dismissed", new ArrayList<>(dismissed));
        ArrayList<String> ids = new ArrayList<>();
        for (UUID id : observed) ids.add(id.toString());
        state.putStringArrayList("observed", ids);
    }

    @Override protected void onStart() {
        super.onStart();
        jobs.observeForever(observer);
        updates.start();
    }
    @Override protected void onStop() {
        updates.stop();
        jobs.removeObserver(observer);
        super.onStop();
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppUpdates.INSTALL_SETTINGS && getPackageManager().canRequestPackageInstalls())
            updates.install();
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); receive(intent); }
    @Override public void onBackPressed() {
        if (tab != ADD) select(ADD);
        else super.onBackPressed();
    }

    private void receive(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra("showQueue", false)) select(QUEUE);
        if (!Intent.ACTION_SEND.equals(intent.getAction()) || !"text/plain".equals(intent.getType())) return;
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null && intent.getClipData() != null && intent.getClipData().getItemCount() == 1)
            text = intent.getClipData().getItemAt(0).getText();
        setIntent(new Intent(this, MainActivity.class));
        // Sharing opens a draft, including when the app is already showing another tab.
        String url = ShareLink.parse(text);
        select(ADD);
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(), 0);
        input.clearFocus();
        input.setText(url);
        input.setError(url == null ? getString(R.string.invalid) : null);
        addPage.scrollTo(0, 0);
    }

    private void startDownload(CharSequence text, DownloadOption choice, WorkInfo previous) {
        String url = ShareLink.parse(text);
        if (url == null) {
            select(ADD);
            input.setError(getString(R.string.invalid));
            input.requestFocus();
            return;
        }
        warmUp(url, choice);
        int revision = inputRevision;
        var result = DownloadQueue.enqueue(this, url, choice).getResult();
        select(QUEUE);
        result.addListener(() -> {
            if (isDestroyed()) return;
            try {
                result.get();
                if (previous != null) dismiss(previous);
                if (revision == inputRevision && url.equals(ShareLink.parse(input.getText()))) input.setText("");
            } catch (ExecutionException ex) {
                if (revision != inputRevision) {
                    Toast.makeText(this, R.string.cannot_queue, Toast.LENGTH_LONG).show();
                    return;
                }
                select(ADD);
                input.setText(url);
                input.setError(getString(R.string.cannot_queue));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }, getMainExecutor());
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("asked", false)) {
            prefs.edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void buildPage() {
        rail = getResources().getConfiguration().screenWidthDp >= 600;
        LinearLayout root = rail ? ui.row() : ui.column();
        navigation = rail ? ui.column() : ui.row();
        navigation.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        navigation.setBackgroundColor(ui.navigation);
        if (rail) root.addView(navigation, ui.dp(112), -1);
        LinearLayout workspace = ui.column();
        int margin = ui.dp(rail ? 32 : 20);
        workspace.setPadding(margin, 0, margin, 0);
        LinearLayout brand = ui.row();
        brand.setPadding(0, ui.dp(4), 0, ui.dp(4));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.vydrop);
        brand.addView(logo, ui.dp(30), ui.dp(30));
        TextView name = ui.text("Vydrop", 21, ui.ink, true);
        name.setPaddingRelative(ui.dp(5), 0, 0, 0);
        ui.flex(brand, name);
        Button check = new Button(this, null, android.R.attr.borderlessButtonStyle);
        check.setAllCaps(false);
        check.setTextSize(14);
        check.setTextColor(ui.accent);
        check.setMinHeight(ui.dp(48));
        check.setMaxWidth(ui.dp((int) (getResources().getConfiguration().screenWidthDp * 0.49)));
        check.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        check.setSingleLine(false);
        brand.addView(check);
        updates = new AppUpdates(this, check);
        workspace.addView(brand);
        body = new FrameLayout(this);
        workspace.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        if (rail) root.addView(workspace, new LinearLayout.LayoutParams(0, -1, 1));
        else {
            root.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
            root.addView(navigation, -1, -2);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(root);
        buildAdd();
        buildQueue();
        buildLibrary();
        select(tab);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
    }

    private void select(int target) {
        if (tab != target) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(), 0);
            body.clearFocus();
        }
        tab = target;
        for (int i = 0; i < body.getChildCount(); i++)
            body.getChildAt(i).setVisibility(i == tab ? View.VISIBLE : View.GONE);
        navigation.removeAllViews();
        for (int i = 0; i < TITLES.length; i++) {
            int destination = i;
            String title = getString(TITLES[i]);
            if (i == QUEUE && active > 0) title += " (" + active + ")";
            Button button = ui.button(title, () -> select(destination));
            int color = i == tab ? ui.accent : ui.muted;
            button.setTextSize(13);
            button.setTextColor(color);
            button.setSelected(i == tab);
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, ui.icon(ICONS[i], color), null, null);
            button.setCompoundDrawablePadding(ui.dp(4));
            button.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(8));
            if (i == tab) button.setBackground(ui.ripple(ui.selection));
            if (rail) ui.add(navigation, button, 8);
            else ui.flex(navigation, button);
        }
    }

    private void buildAdd() {
        addPage = new ScrollView(this);
        LinearLayout page = ui.column();
        page.setPadding(0, 0, 0, ui.dp(20));
        addPage.addView(page);
        body.addView(addPage);
        page.addView(ui.heading(R.string.add_download));
        TextView link = ui.text(getString(R.string.link), 14, ui.ink, true);
        link.setLabelFor(android.R.id.input);
        ui.add(page, link, 20);
        input = ui.input(R.string.hint);
        input.setId(android.R.id.input);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            startDownload(input.getText(), option, null);
            return true;
        });
        LinearLayout field = ui.field(input);
        Button paste = ui.button(getString(R.string.paste), this::paste);
        ImageButton clear = ui.iconButton(R.drawable.ic_clear, R.string.clear, () -> input.setText(""));
        clear.setVisibility(View.GONE);
        field.addView(paste);
        field.addView(clear);
        changed(input, () -> {
            inputRevision++;
            boolean empty = input.length() == 0;
            paste.setVisibility(empty ? View.VISIBLE : View.GONE);
            clear.setVisibility(empty ? View.GONE : View.VISIBLE);
        });
        ui.add(page, field, 8);
        choices = ui.column();
        ui.add(page, choices, 20);
        buildOptions();
        ui.add(page, ui.primary(R.string.download, () -> startDownload(input.getText(), option, null)), 18);
        summary = ui.column();
        ui.add(page, summary, 16);
        recent = ui.column();
        ui.add(page, recent, 8);
    }

    private void paste() {
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0 || clip.getItemAt(0).getText() == null) {
            input.setError(getString(R.string.clipboard_empty));
            return;
        }
        CharSequence text = clip.getItemAt(0).getText();
        String url = ShareLink.parse(text);
        input.setText(url == null ? text : url);
        input.setSelection(input.length());
        if (url != null) warmUp(url, option);
    }

    private void warmUp(String url, DownloadOption choice) {
        if (!DirectTransfer.supports(url, choice) && new java.io.File(getApplicationInfo().nativeLibraryDir, "libpython.so").isFile())
            VideoWorker.prepareEngine(this);
    }

    private void buildOptions() {
        choices.removeAllViews();
        choices.addView(ui.text(getString(R.string.save_as), 14, ui.ink, true));
        boolean audio = option.audio != null;
        LinearLayout types = ui.row();
        for (int i = 0; i < 2; i++) {
            boolean sound = i == 1;
            boolean selected = sound == audio;
            Button b = ui.button(getString(sound ? R.string.audio : R.string.video), () -> {
                if (selected) return;
                option = DownloadOption.from(prefs.getString(sound ? "audio" : "video",
                        sound ? DownloadOption.M4A.name() : DownloadOption.QUICK.name()));
                remember();
                buildOptions();
            });
            int color = selected ? ui.accent : ui.muted;
            b.setSelected(selected);
            b.setTextColor(color);
            b.setBackground(ui.ripple(selected ? ui.selection : ui.surface));
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.icon(sound ? R.drawable.ic_audio : R.drawable.ic_video, color), null, null, null);
            b.setCompoundDrawablePadding(ui.dp(6));
            if (sound) types.addView(new Space(this), ui.dp(8), 1);
            ui.flex(types, b);
        }
        ui.add(choices, types, 8);
        ui.add(choices, ui.text(getString(audio ? R.string.format : R.string.quality), 14, ui.ink, true), 16);
        if (audio) {
            optionRow(DownloadOption.M4A, DownloadOption.MP3);
        } else {
            optionRow(DownloadOption.QUICK, DownloadOption.BEST);
            optionRow(DownloadOption.FULL_HD, DownloadOption.HD, DownloadOption.SD);
        }
    }

    private void optionRow(DownloadOption... items) {
        LinearLayout row = ui.row();
        for (DownloadOption item : items) {
            String label = item.height > 0 ? item.height + "p" : getString(item.label);
            Button button = ui.button(label, () -> {
                if (option == item) return;
                option = item;
                remember();
                buildOptions();
            });
            button.setSelected(item == option);
            button.setTextColor(item == option ? ui.accent : ui.ink);
            button.setBackground(ui.ripple(item == option ? ui.selection : ui.surface));
            button.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
            if (row.getChildCount() > 0) row.addView(new Space(this), ui.dp(8), 1);
            ui.flex(row, button);
        }
        ui.add(choices, row, 8);
    }

    private void remember() {
        prefs.edit().putString("option", option.name())
                .putString(option.audio == null ? "video" : "audio", option.name()).apply();
    }

    private void buildQueue() {
        LinearLayout page = ui.column();
        page.addView(ui.heading(R.string.queue_title));
        queueEmpty = empty(page, R.string.empty_queue);
        queueList = list(page, new BaseAdapter() {
            @Override public int getCount() { return queue.size(); }
            @Override public WorkInfo getItem(int position) { return queue.get(position); }
            @Override public long getItemId(int position) { return getItem(position).getId().getLeastSignificantBits(); }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return jobRow(getItem(position));
            }
        });
        queueList.setEmptyView(queueEmpty);
        body.addView(page);
    }

    private TextView empty(LinearLayout parent, int message) {
        TextView empty = ui.text(getString(message), 16, ui.muted, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, ui.dp(36), 0, ui.dp(12));
        ui.add(parent, empty, 0);
        return empty;
    }

    private ListView list(LinearLayout parent, BaseAdapter adapter) {
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(ui.line));
        list.setDividerHeight(ui.dp(1));
        list.setItemsCanFocus(true);
        list.setAdapter(adapter);
        parent.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        return list;
    }

    private void renderJobs(List<WorkInfo> values) {
        int before = active;
        active = 0;
        queue.clear();
        if (values != null) for (WorkInfo info : values) {
            WorkInfo.State state = info.getState();
            if (!state.isFinished()) {
                active++;
                observed.add(info.getId());
            }
            if (state == WorkInfo.State.CANCELLED || dismissed.contains(info.getId().toString())) continue;
            if (state == WorkInfo.State.SUCCEEDED && (!observed.contains(info.getId())
                    && DownloadQueue.tag(info, "time=").compareTo(Long.toString(opened)) < 0)) continue;
            queue.add(info);
        }
        queue.sort(Comparator.comparing((WorkInfo w) -> w.getState().isFinished())
                .thenComparing(w -> DownloadQueue.tag(w, "time="), Comparator.reverseOrder()));
        ((BaseAdapter) queueList.getAdapter()).notifyDataSetChanged();
        if (before != active) select(tab);
        summary.removeAllViews();
        if (active > 0) {
            WorkInfo first = queue.get(0);
            String status = status(first);
            Button show = ui.button(getString(R.string.queue) + " (" + active + ") · " + status, () -> select(QUEUE));
            ui.add(summary, show, 0);
        }
    }

    private String status(WorkInfo info) {
        return switch (info.getState()) {
            case RUNNING -> TransferProgress.describe(this, info.getProgress());
            case FAILED -> getString(R.string.failed);
            case SUCCEEDED -> getString(R.string.completed);
            default -> {
                ConnectivityManager manager = getSystemService(ConnectivityManager.class);
                if (manager.getActiveNetwork() == null) yield getString(R.string.queued);
                yield getString(info.getRunAttemptCount() > 0 ? R.string.retrying : R.string.waiting);
            }
        };
    }

    private LinearLayout jobRow(WorkInfo info) {
        WorkInfo.State state = info.getState();
        Data out = info.getOutputData();
        DownloadOption selected = DownloadQueue.option(info);
        String title = out.getString("title");
        if (title == null) title = info.getProgress().getString("title");
        if (title == null) title = DownloadQueue.tag(info, "site=");
        LinearLayout card = ui.column();
        card.setPadding(0, ui.dp(16), 0, ui.dp(8));
        TextView name = ui.text(title, 16, ui.ink, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(name);
        ui.add(card, ui.text(getString(selected.label), 14, ui.muted, false), 4);
        boolean complete = state == WorkInfo.State.SUCCEEDED;
        int color = complete ? ui.success : state == WorkInfo.State.FAILED ? ui.accent : ui.ink;
        ui.add(card, ui.text(status(info), 15, color, true), 10);
        if (state == WorkInfo.State.RUNNING || complete) {
            int percent = complete ? 100 : info.getProgress().getInt("percent", -1);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(percent < 0);
            bar.setProgress(Math.max(0, percent));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(complete ? ui.success : ui.accent));
            ui.add(card, bar, 6);
            String details = complete ? getString(R.string.saved) : TransferProgress.details(this, info.getProgress());
            if (!details.isEmpty()) ui.add(card, ui.text(details, 13, ui.muted, false), 4);
        }
        if (state == WorkInfo.State.FAILED && out.getString("error") != null)
            ui.add(card, ui.text(out.getString("error"), 14, ui.muted, false), 6);
        LinearLayout actions = ui.row();
        if (!state.isFinished()) {
            actions.addView(ui.button(getString(R.string.cancel), () -> sendBroadcast(CancelDownload.intent(this, info.getId()))));
        } else {
            if (state == WorkInfo.State.FAILED && out.getString("url") != null)
                actions.addView(ui.button(getString(R.string.retry), () -> startDownload(out.getString("url"), selected, info)));
            if (complete && out.getString("uri") != null)
                actions.addView(ui.button(getString(R.string.open), () -> open(Uri.parse(out.getString("uri")), false)));
            actions.addView(ui.button(getString(complete ? R.string.done : R.string.dismiss), () -> dismiss(info)));
        }
        ui.add(card, actions, 4);
        return card;
    }

    private void dismiss(WorkInfo info) {
        dismissed.add(info.getId().toString());
        renderJobs(jobs.getValue());
    }

    private void buildLibrary() {
        LinearLayout page = ui.column();
        page.addView(ui.heading(R.string.library));
        search = ui.input(R.string.search);
        search.setId(android.R.id.edit);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.icon(R.drawable.ic_search, ui.muted), null, null, null);
        search.setCompoundDrawablePadding(ui.dp(8));
        LinearLayout field = ui.field(search);
        ImageButton clear = ui.iconButton(R.drawable.ic_clear, R.string.clear, () -> search.setText(""));
        field.addView(clear);
        clear.setVisibility(View.GONE);
        ui.add(page, field, 16);
        LinearLayout tabs = ui.row();
        int[] titles = {R.string.all, R.string.videos, R.string.audio};
        for (int i = 0; i < titles.length; i++) {
            int index = i;
            ui.flex(tabs, ui.button(getString(titles[i]), () -> {
                filter = index;
                highlight(tabs);
                filterLibrary();
            }));
        }
        highlight(tabs);
        ui.add(page, tabs, 8);
        libraryEmpty = empty(page, R.string.empty);
        libraryList = list(page, new BaseAdapter() {
            @Override public int getCount() { return matches.size(); }
            @Override public Integer getItem(int position) { return matches.get(position); }
            @Override public long getItemId(int position) { return getItem(position); }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                savedFiles.moveToPosition(getItem(position));
                return fileRow();
            }
        });
        libraryList.setEmptyView(libraryEmpty);
        changed(search, () -> {
            clear.setVisibility(search.length() == 0 ? View.GONE : View.VISIBLE);
            filterLibrary();
        });
        body.addView(page);
    }

    private void highlight(LinearLayout tabs) {
        for (int i = 0; i < tabs.getChildCount(); i++) {
            Button button = (Button) tabs.getChildAt(i);
            button.setSelected(i == filter);
            button.setTextColor(i == filter ? ui.accent : ui.muted);
            button.setBackground(ui.ripple(i == filter ? ui.selection : ui.page));
        }
    }

    private void filterLibrary() {
        matches.clear();
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        if (savedFiles != null && savedFiles.moveToFirst()) do {
            boolean audio = savedFiles.getString(2).startsWith("audio/");
            if ((filter == 0 || filter == (audio ? 2 : 1)) && savedFiles.getString(1).toLowerCase(Locale.ROOT).contains(query))
                matches.add(savedFiles.getPosition());
        } while (savedFiles.moveToNext());
        libraryEmpty.setText(query.isEmpty() && filter == 0 ? R.string.empty : R.string.no_results);
        ((BaseAdapter) libraryList.getAdapter()).notifyDataSetChanged();
    }

    private LinearLayout fileRow() {
        Uri uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, savedFiles.getLong(0));
        String name = savedFiles.getString(1);
        boolean audio = savedFiles.getString(2).startsWith("audio/");
        String size = android.text.format.Formatter.formatShortFileSize(this, savedFiles.getLong(3));
        String extension = name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
        LinearLayout row = ui.row();
        row.setPadding(0, ui.dp(12), 0, ui.dp(12));
        row.addView(ui.image(audio ? R.drawable.ic_audio : R.drawable.ic_video, ui.muted), ui.dp(28), ui.dp(28));
        LinearLayout text = ui.column();
        text.setPaddingRelative(ui.dp(12), 0, 0, 0);
        TextView title = ui.text(name, 15, ui.ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(title);
        ui.add(text, ui.text(extension + " · " + size, 13, ui.muted, false), 4);
        // MediaStore records when this download was added in seconds, independent of capture time.
        long added = savedFiles.getLong(4);
        if (added > 0) {
            String date = DateUtils.formatDateTime(this, added * 1000L,
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR |
                    DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME);
            ui.add(text, ui.text(date, 13, ui.muted, false), 2);
        }
        ui.flex(row, text);
        row.addView(ui.button(getString(R.string.open), () -> open(uri, false)));
        row.addView(ui.iconButton(R.drawable.ic_share, R.string.share, () -> open(uri, true)));
        return row;
    }

    @Override public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        String[] columns = {MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME,
                MediaStore.Downloads.MIME_TYPE, MediaStore.Downloads.SIZE, MediaStore.Downloads.DATE_ADDED};
        return new CursorLoader(this, MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                "relative_path = ? AND is_pending = 0 AND (mime_type LIKE ? OR mime_type LIKE ?)",
                new String[]{Environment.DIRECTORY_DOWNLOADS + "/Vydrop/", "video/%", "audio/%"}, "date_added DESC, _id DESC");
    }

    @Override public void onLoadFinished(Loader<Cursor> loader, Cursor data) {
        savedFiles = data;
        filterLibrary();
        recent.removeAllViews();
        if (data == null || !data.moveToFirst()) return;
        LinearLayout heading = ui.row();
        ui.flex(heading, ui.text(getString(R.string.recent), 18, ui.ink, true));
        heading.addView(ui.button(getString(R.string.view_all), () -> select(LIBRARY)));
        recent.addView(heading);
        do { recent.addView(fileRow()); } while (data.getPosition() < 2 && data.moveToNext());
    }

    @Override public void onLoaderReset(Loader<Cursor> loader) { onLoadFinished(loader, null); }

    private void open(Uri uri, boolean share) {
        try {
            String type = getContentResolver().getType(uri);
            if (type == null) throw new ActivityNotFoundException();
            Intent command = share ? new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                    : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type);
            command.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(share ? Intent.createChooser(command, getString(R.string.share)) : command);
        } catch (ActivityNotFoundException | SecurityException ex) {
            Toast.makeText(this, R.string.unavailable, Toast.LENGTH_LONG).show();
        }
    }

    private void changed(EditText field, Runnable update) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { update.run(); }
            @Override public void afterTextChanged(Editable text) {}
        });
    }
}
