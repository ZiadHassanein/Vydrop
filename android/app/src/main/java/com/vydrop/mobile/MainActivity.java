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
    private ContactDialog contacts;
    private SharedPreferences prefs;
    private LinearLayout navigation, recent, summary, choices;
    private FrameLayout body;
    private ScrollView addPage;
    private EditText input, search;
    private int inputRevision;
    private ListView queueList, libraryList;
    private TextView libraryEmpty;
    private Button libraryAction;
    private LinearLayout libraryFilters;
    private final MediaThumbnails thumbnails = new MediaThumbnails();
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
        contacts.dismiss();
        updates.stop();
        jobs.removeObserver(observer);
        super.onStop();
    }
    @Override protected void onDestroy() {
        thumbnails.close();
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        contacts.dismiss();
        receive(intent);
    }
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
        int width = getResources().getConfiguration().screenWidthDp;
        rail = width >= 600 || (ui.compactHeight() && width >= 480);
        LinearLayout root = rail ? ui.row() : ui.column();
        navigation = rail ? ui.column() : ui.row();
        navigation.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        navigation.setBackgroundColor(ui.navigation);
        int railWidth = rail ? (ui.largeText() ? 120 : 92) : 0;
        if (rail) {
            ScrollView navScroll = new ScrollView(this);
            navScroll.setBackgroundColor(ui.navigation);
            navScroll.addView(navigation);
            root.addView(navScroll, ui.dp(railWidth), -1);
        }
        LinearLayout workspace = ui.column();
        int margin = Math.max(width < 360 ? 16 : rail ? 28 : 20, (width - railWidth - 680) / 2);
        workspace.setPadding(ui.dp(margin), 0, ui.dp(margin), 0);
        LinearLayout brand = ui.row();
        brand.setPadding(0, ui.dp(ui.compactHeight() ? 0 : 4), 0, 0);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.wordmark);
        logo.setContentDescription(getString(R.string.share_target));
        brand.addView(logo, ui.dp(104), ui.dp(34));
        ui.flex(brand, new Space(this));
        contacts = new ContactDialog(this, ui);
        ImageButton contact = ui.iconButton(R.drawable.ic_contact, R.string.contact_us, contacts::show);
        contact.setTooltipText(getString(R.string.contact_us));
        contact.setBackground(ui.ripple(ui.page, 0, 24));
        brand.addView(contact);
        ImageButton check = ui.iconButton(R.drawable.ic_update, R.string.check_updates, null);
        check.setTooltipText(getString(R.string.check_updates));
        check.setBackground(ui.ripple(ui.page, 0, 24));
        brand.addView(check);
        updates = new AppUpdates(this, check);
        workspace.addView(brand);
        body = new FrameLayout(this);
        workspace.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        if (rail) root.addView(workspace, new LinearLayout.LayoutParams(0, -1, 1));
        else {
            root.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));
            ui.separate(root);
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
            button.setTextSize(12);
            button.setTextColor(color);
            button.setSelected(i == tab);
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, ui.navigationIcon(ICONS[i], i == tab), null, null);
            button.setCompoundDrawablePadding(ui.dp(3));
            button.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(6));
            if (rail) ui.add(navigation, button, 8);
            else ui.flex(navigation, button);
        }
    }

    private void buildAdd() {
        addPage = new ScrollView(this);
        addPage.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        LinearLayout page = ui.column();
        page.setPadding(0, 0, 0, ui.dp(20));
        addPage.addView(page);
        body.addView(addPage);
        page.addView(ui.heading(R.string.add_download));
        TextView link = ui.text(getString(R.string.link), 14, ui.ink, true);
        link.setLabelFor(android.R.id.input);
        ui.add(page, link, 16);
        input = ui.input(R.string.hint);
        input.setId(android.R.id.input);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            startDownload(input.getText(), option, null);
            return true;
        });
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (!ui.largeText()) {
            input.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.icon(R.drawable.ic_link, ui.muted), null, null, null);
            input.setCompoundDrawablePadding(ui.dp(8));
        }
        LinearLayout field = ui.field(input);
        Button paste = ui.button(getString(R.string.paste), this::paste);
        paste.setBackground(ui.ripple(ui.selection));
        ImageButton clear = ui.iconButton(R.drawable.ic_clear, R.string.clear, () -> {
            input.setText("");
            input.setError(null);
            input.requestFocus();
        });
        clear.setVisibility(View.GONE);
        field.addView(paste);
        field.addView(clear);
        changed(input, () -> {
            inputRevision++;
            boolean empty = input.length() == 0;
            paste.setVisibility(empty ? View.VISIBLE : View.GONE);
            clear.setVisibility(empty ? View.GONE : View.VISIBLE);
            String url = ShareLink.parse(input.getText());
            if (url != null) warmUp(url, option);
        });
        ui.add(page, field, 8);
        choices = ui.column();
        ui.add(page, choices, 20);
        buildOptions();
        LinearLayout destination = ui.row();
        destination.addView(ui.image(R.drawable.ic_folder, ui.muted), ui.dp(20), ui.dp(20));
        TextView path = ui.text(getString(R.string.destination), 13, ui.muted, false);
        path.setPaddingRelative(ui.dp(8), 0, 0, 0);
        path.setContentDescription(getString(R.string.saved_to, path.getText()));
        destination.addView(path);
        ui.add(page, destination, 20);
        ui.add(page, ui.primary(R.string.download, () -> startDownload(input.getText(), option, null)), 12);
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
    }

    private void warmUp(String url, DownloadOption choice) {
        if (!DirectTransfer.supports(url, choice)) ExtractorWarmup.start(this);
    }

    private void buildOptions() {
        choices.removeAllViews();
        choices.addView(ui.text(getString(R.string.save_as), 14, ui.ink, true));
        boolean audio = option.audio != null;
        LinearLayout types = ui.row();
        for (int i = 0; i < 2; i++) {
            boolean sound = i == 1;
            boolean selected = sound == audio;
            Button b = ui.choice(getString(sound ? R.string.audio : R.string.video), selected,
                    sound ? R.drawable.ic_audio : R.drawable.ic_video, () -> {
                if (selected) return;
                option = DownloadOption.from(prefs.getString(sound ? "audio" : "video",
                        sound ? DownloadOption.M4A.name() : DownloadOption.QUICK.name()));
                remember();
                buildOptions();
            });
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
            Button button = ui.choice(label, item == option, 0, () -> {
                if (option == item) return;
                option = item;
                remember();
                buildOptions();
            });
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
        LinearLayout queueEmpty = empty(page, R.string.empty_queue, R.drawable.ic_queue);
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

    private LinearLayout empty(LinearLayout parent, int message, int icon) {
        LinearLayout state = ui.column();
        state.setGravity(Gravity.CENTER);
        state.setPadding(0, ui.dp(8), 0, ui.dp(8));
        if (!ui.compactHeight() && !ui.largeText()) {
            ImageView symbol = ui.image(icon, ui.muted);
            state.addView(symbol, ui.dp(40), ui.dp(40));
        }
        TextView description = ui.text(getString(message), 16, ui.muted, false);
        description.setGravity(Gravity.CENTER);
        ui.add(state, description, 12);
        Button action = ui.button(getString(R.string.start_new), () -> select(ADD));
        state.addView(action);
        if (message == R.string.empty) {
            libraryEmpty = description;
            libraryAction = action;
        }
        parent.addView(state, new LinearLayout.LayoutParams(-1, 0, 1));
        return state;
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
        LinearLayout infoRow = ui.row();
        ImageView preview = ui.mediaIcon(selected.audio != null);
        android.graphics.Bitmap image = DownloadPreview.get(info.getId());
        if (image != null) {
            MediaThumbnails.show(preview, image);
        } else if (state == WorkInfo.State.SUCCEEDED && out.getString("uri") != null) {
            thumbnails.bind(preview, Uri.parse(out.getString("uri")));
        }
        int width = ui.largeText() || getResources().getConfiguration().screenWidthDp < 360 ? 80 : 104;
        infoRow.addView(preview, ui.dp(width), ui.dp(width * 9 / 16));
        LinearLayout labels = ui.column();
        labels.setPaddingRelative(ui.dp(12), 0, 0, 0);
        labels.addView(name);
        ui.add(labels, ui.text(getString(selected.label), 14, ui.muted, false), 3);
        ui.flex(infoRow, labels);
        card.addView(infoRow);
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
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        if (ui.largeText()) actions.setOrientation(LinearLayout.VERTICAL);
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
        libraryFilters = tabs;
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
        LinearLayout emptyState = empty(page, R.string.empty, R.drawable.ic_library);
        libraryList = list(page, new BaseAdapter() {
            @Override public int getCount() { return matches.size(); }
            @Override public Integer getItem(int position) { return matches.get(position); }
            @Override public long getItemId(int position) { return getItem(position); }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                savedFiles.moveToPosition(getItem(position));
                return fileRow();
            }
        });
        libraryList.setEmptyView(emptyState);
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
        boolean filtered = !query.isEmpty() || filter != 0;
        libraryEmpty.setText(filtered ? R.string.no_results : R.string.empty);
        libraryAction.setText(filtered ? R.string.filter_clear : R.string.start_new);
        libraryAction.setOnClickListener(v -> {
            if (!filtered) { select(ADD); return; }
            filter = 0;
            highlight(libraryFilters);
            search.setText("");
            search.clearFocus();
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(), 0);
        });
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
        ImageView preview = ui.mediaIcon(audio);
        thumbnails.bind(preview, uri);
        row.addView(preview, ui.dp(68), ui.dp(56));
        LinearLayout text = ui.column();
        text.setPaddingRelative(ui.dp(12), 0, 0, 0);
        TextView title = ui.text(name, 15, ui.ink, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(title);
        ui.add(text, ui.text(extension + " · " + size, 13, ui.muted, false), 4);
        // MediaStore records when this download was added in seconds, independent of capture time.
        long added = savedFiles.getLong(4);
        String date = "";
        if (added > 0) {
            date = DateUtils.formatDateTime(this, added * 1000L,
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR |
                    DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME);
            ui.add(text, ui.text(date, 13, ui.muted, false), 2);
        }
        ui.flex(row, text);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(ui.ripple(ui.page));
        row.setOnClickListener(v -> open(uri, false));
        row.setContentDescription(getString(R.string.open_named, name) + ", " + size
                + (added > 0 ? ", " + date : ""));
        ImageButton share = ui.iconButton(R.drawable.ic_share, R.string.share, () -> open(uri, true));
        share.setContentDescription(getString(R.string.share_named, name));
        row.addView(share);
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
