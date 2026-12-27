package com.vydrop.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.LoaderManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.*;
import android.os.SystemClock;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
    private TextView addTitle, linkLabel, sourceHost;
    private LinearLayout linkField, sourceRow;
    private LinearLayout photoAction;
    private AlertDialog formDialog;
    private String sharedSource;
    private boolean editing;
    private int inputRevision;
    private ListView queueList, libraryList;
    private TextView libraryEmpty;
    private Button libraryAction;
    private LinearLayout libraryFilters;
    private final MediaThumbnails thumbnails = new MediaThumbnails();
    private final List<WorkInfo> queue = new ArrayList<>();
    private List<LibraryIndex.Entry> savedFiles = Collections.emptyList();
    private List<LibraryIndex.Entry> matches = Collections.emptyList();
    private final ExecutorService librarySearch = Executors.newSingleThreadExecutor();
    private Future<?> pendingSearch;
    private int searchRevision;
    private final Set<UUID> observed = new HashSet<>();
    private final Set<UUID> cleaned = new HashSet<>();
    private final Set<String> dismissed = new HashSet<>();
    private UUID queueTarget;
    private boolean confirmTarget;
    private AlertDialog queueDialog;
    private int submissionRevision;
    private boolean stopped;
    private LiveData<List<WorkInfo>> jobs;
    private final Observer<List<WorkInfo>> observer = this::renderJobs;
    private DownloadOption option;
    private DownloadSpec spec = DownloadSpec.DEFAULT;
    private SaveRule saveRule;
    private DownloadSpec audioPreset;
    private TextView destinationPath;
    private final ExecutorService sourceRequests = Executors.newSingleThreadExecutor();
    private String multiDraft = "";
    private DownloadOption directChoice;
    private DownloadOption directAudio;
    private DownloadOption audioOverride;
    private boolean directVideo;
    private int tab, filter, active;
    private boolean rail;
    private long opened;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppDisplay.forUser(base));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Views(this);
        prefs = getPreferences(0);
        spec = DownloadSpec.decode(prefs.getString("lastDestination", null));
        saveRule = SaveRule.from(prefs.getString("saveRule", null));
        dismissed.addAll(prefs.getStringSet("dismissedJobs", Collections.emptySet()));
        option = DownloadOption.from(prefs.getString("option", null));
        directChoice = DownloadOption.from(prefs.getString("direct", null));
        opened = state == null ? System.currentTimeMillis() : state.getLong("opened");
        if (state != null) {
            tab = state.getInt("tab");
            filter = state.getInt("filter");
            sharedSource = state.getString("sharedSource");
            editing = state.getBoolean("editing");
            multiDraft = state.getString("multiDraft", "");
            option = DownloadOption.from(state.getString("draftOption", option.name()));
            directChoice = DownloadOption.from(state.getString("draftDirect", directChoice.name()));
            if (state.containsKey("draftAudio")) audioOverride = DownloadOption.from(state.getString("draftAudio"));
            if (state.containsKey("dismissed")) dismissed.addAll(state.getStringArrayList("dismissed"));
            if (state.containsKey("observed"))
                for (String id : state.getStringArrayList("observed")) observed.add(UUID.fromString(id));
        }
        buildPage();
        jobs = WorkManager.getInstance(this).getWorkInfosByTagLiveData(VideoWorker.TAG);
        getLoaderManager().initLoader(0, null, this);
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0)
            receive(getIntent());
        // Give an ordinary launch a head start before Paste. A share has already
        // started its own preparation, or points to a direct file needing no engine.
        addPage.post(() -> {
            if (tab == ADD && input.length() == 0 && !isFinishing() && !isDestroyed() && addPage.isShown())
                ExtractorWarmup.start(this);
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
        state.putInt("filter", filter);
        state.putString("sharedSource", sharedSource);
        state.putBoolean("editing", editing);
        state.putString("draftOption", option.name());
        state.putString("draftSpec", spec.encode());
        if (audioPreset != null) state.putString("audioPreset", audioPreset.encode());
        state.putString("multiDraft", multiDraft);
        state.putString("draftDirect", directChoice.name());
        if (audioOverride != null) state.putString("draftAudio", audioOverride.name());
        state.putLong("opened", opened);
        state.putStringArrayList("dismissed", new ArrayList<>(dismissed));
        ArrayList<String> ids = new ArrayList<>();
        for (UUID id : observed) ids.add(id.toString());
        state.putStringArrayList("observed", ids);
    }

    @Override protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        // Restore after EditText dispatches its change listener for the draft link.
        spec = DownloadSpec.decode(state.getString("draftSpec", spec.encode()));
        if (state.containsKey("audioPreset")) audioPreset = DownloadSpec.decode(state.getString("audioPreset"));
        updateDestination();
        buildOptions();
    }

    @Override protected void onStart() {
        super.onStart();
        stopped = false;
        jobs.observeForever(observer);
        updates.start();
    }
    @Override protected void onStop() {
        stopped = true;
        if (queueDialog != null) queueDialog.dismiss();
        dismissFormDialog();
        contacts.dismiss();
        updates.stop();
        jobs.removeObserver(observer);
        super.onStop();
    }
    @Override protected void onDestroy() {
        searchRevision++;
        resetFormats();
        sourceRequests.shutdownNow();
        librarySearch.shutdownNow();
        thumbnails.close();
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (queueDialog != null) queueDialog.dismiss();
        submissionRevision++;
        queueTarget = null;
        dismissFormDialog();
        contacts.dismiss();
        receive(intent);
    }
    @Override public void onBackPressed() {
        if (tab != ADD) select(ADD);
        else super.onBackPressed();
    }

    private void receive(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            setIntent(new Intent(this,MainActivity.class));
            try {
                PcConnection.parse(intent.getDataString());
                pairCode = intent.getDataString();
                pairTime = SystemClock.elapsedRealtime();
                select(ADD);
                if (ShareLink.parse(input.getText()) != null) sendToPc();
                else Toast.makeText(this,R.string.pc_ready,Toast.LENGTH_LONG).show();
            } catch (IllegalArgumentException invalid) {
                Toast.makeText(this,R.string.pc_invalid,Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (intent.getBooleanExtra("showQueue", false)) {
            select(QUEUE);
            String id = intent.getStringExtra("workId");
            if (id != null) {
                try { focusJob(UUID.fromString(id), intent.getBooleanExtra("confirmCancel", false)); }
                catch (IllegalArgumentException ignored) { /* Unknown notification target. */ }
            }
            return;
        }
        if (!Intent.ACTION_SEND.equals(intent.getAction()) || !"text/plain".equals(intent.getType())) return;
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null && intent.getClipData() != null && intent.getClipData().getItemCount() == 1)
            text = intent.getClipData().getItemAt(0).getText();
        setIntent(new Intent(this, MainActivity.class));
        if (ShareLink.links(text).size() > 1) {
            select(ADD);
            reviewLinks(text);
            return;
        }
        // Sharing opens a draft, including when the app is already showing another tab.
        editDownload(ShareLink.parse(text), null);
    }

    private void editDownload(String url, DownloadOption choice) {
        select(ADD);
        if (input.length() > 0 && !TextUtils.equals(input.getText(), sharedSource)
                && !TextUtils.equals(input.getText(), url)) {
            if (url == null) {
                Toast.makeText(this, R.string.invalid, Toast.LENGTH_LONG).show();
                return;
            }
            formDialog = new AlertDialog.Builder(this).setTitle(R.string.replace_draft)
                    .setMessage(Uri.parse(url).getHost())
                    .setNegativeButton(R.string.keep_draft, null)
                    .setPositiveButton(R.string.replace_link, (dialog, which) -> showDraft(url, choice)).show();
            return;
        }
        showDraft(url, choice);
    }

    private void showDraft(String url, DownloadOption choice) {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(), 0);
        input.clearFocus();
        sharedSource = url;
        editing = false;
        DownloadOption original = DirectTransfer.original(url);
        audioOverride = null;
        if (original != null && original.audio != null) {
            if (choice != null && choice.audio != null) audioOverride = choice;
            else if (audioPreset != null && option.audio != null) audioOverride = option;
        } else if (choice != null) {
            option = choice;
            if (url != null && choice.audio == null && DirectTransfer.supports(url, DownloadOption.QUICK))
                directChoice = choice;
        }
        input.setText(url);
        if (choice != null || directAudio != null) buildOptions();
        updateShareMode();
        input.setError(url == null ? getString(R.string.invalid) : null);
        addPage.scrollTo(0, 0);
    }

    private void startDownload(CharSequence text, DownloadOption choice, WorkInfo previous) {
        String url = ShareLink.parse(text);
        if (url == null && previous == null && ShareLink.links(text).size() > 1) {
            reviewLinks(text);
            return;
        }
        if (url == null) {
            select(ADD);
            editing = true;
            updateShareMode();
            input.setError(getString(R.string.invalid));
            input.requestFocus();
            return;
        }
        if (choice == DownloadOption.PHOTO) {
            try { url = InstagramPhoto.postLink(url); }
            catch (IllegalArgumentException invalid) {
                Toast.makeText(this, R.string.instagram_no_photo, Toast.LENGTH_LONG).show();
                return;
            }
        }
        submitDownload(url, choice, previous);
    }

    private DownloadSpec outputFor(String url, DownloadOption choice) {
        DownloadSpec base = choice == DownloadOption.PHOTO ? DownloadSpec.DEFAULT.withFolder(spec.folder()) : spec;
        return saveRule.resolve(url, choice, base);
    }

    private void submitDownload(String url, DownloadOption choice, WorkInfo previous) {
        int revision = inputRevision;
        int submitted = ++submissionRevision;
        boolean changeToPhoto = previous != null && choice == DownloadOption.PHOTO
                && DownloadQueue.option(previous) != DownloadOption.PHOTO;
        DownloadSpec output = previous == null || changeToPhoto
                ? outputFor(url, choice) : DownloadQueue.spec(this, previous);
        String key = DownloadQueue.name(url, choice, output);
        if ((previous == null || changeToPhoto) && CompletedFiles.known(this, key)
                && TransferJournal.find(this, key) == null) {
            sourceRequests.execute(() -> {
                var saved = CompletedFiles.lookup(getApplicationContext(), key, output);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || stopped || tab != (changeToPhoto ? QUEUE : ADD)
                            || submitted != submissionRevision || revision != inputRevision
                            || choice != DownloadOption.PHOTO && choice != effectiveOption()
                            || !output.equals(outputFor(url, choice))) return;
                    if (saved == null) {
                        enqueue(url, choice, previous, output, revision, submitted);
                        return;
                    }
                    formDialog = new AlertDialog.Builder(this).setTitle(R.string.already_saved)
                            .setMessage(saved.title())
                            .setPositiveButton(R.string.open_existing, (d, w) -> open(saved.uri(), false))
                            .setNeutralButton(R.string.save_another, (d, w) ->
                                    enqueue(url, choice, previous, output, revision, submitted))
                            .setNegativeButton(android.R.string.cancel, null).show();
                });
            });
            return;
        }
        enqueue(url, choice, previous, output, revision, submitted);
    }

    private void enqueue(String url, DownloadOption choice, WorkInfo previous, DownloadSpec output,
                         int revision, int submitted) {
        warmUp(url, choice);
        DownloadQueue.Submission submission = DownloadQueue.enqueue(this, url, choice, previous, output);
        var result = submission.operation().getResult();
        select(QUEUE);
        result.addListener(() -> {
            if (isDestroyed()) return;
            try {
                result.get();
                if (previous == null && revision == inputRevision && submitted == submissionRevision
                        && (choice == DownloadOption.PHOTO || url.equals(ShareLink.parse(input.getText()))))
                    input.setText("");
                var jobsForLink = WorkManager.getInstance(this).getWorkInfosForUniqueWork(submission.name());
                jobsForLink.addListener(() -> {
                    if (isDestroyed()) return;
                    try {
                        WorkInfo accepted = submission.accepted(jobsForLink.get());
                        if (accepted == null) return;
                        boolean kept = !accepted.getId().equals(submission.id());
                        if (previous != null && DownloadQueue.transfer(previous).equals(DownloadQueue.transfer(accepted)))
                            dismiss(previous);
                        else if (previous != null && choice == DownloadOption.PHOTO
                                && DownloadIssue.from(this, previous.getOutputData()) == DownloadIssue.INSTAGRAM_PHOTO) {
                            // Only replace the old no-video notice. Never repurpose a video transfer.
                            TransferJournal.forget(this, previous, false);
                            dismiss(previous);
                        }
                        if (submitted != submissionRevision || tab != QUEUE) return;
                        if (kept) Toast.makeText(this, R.string.already_downloading, Toast.LENGTH_LONG).show();
                        focusJob(accepted.getId(), false);
                    } catch (ExecutionException ignored) {
                        // The enqueue succeeded. The live queue still shows the actual result.
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }, getMainExecutor());
            } catch (ExecutionException ex) {
                if (revision != inputRevision || previous != null || submitted != submissionRevision) {
                    Toast.makeText(this, R.string.cannot_queue, Toast.LENGTH_LONG).show();
                    return;
                }
                select(ADD);
                input.setText(url);
                spec = saveRule == SaveRule.MANUAL ? output : output.withFolder(spec.folder());
                buildOptions();
                editing = true;
                updateShareMode();
                input.setError(getString(R.string.cannot_queue));
                input.requestFocus();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }, getMainExecutor());
        askForNotifications();
    }

    private void askForNotifications() {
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
        brand.addView(logo, ui.dp(100), ui.dp(30));
        ui.flex(brand, new Space(this));
        contacts = new ContactDialog(this, ui);
        updates = new AppUpdates(this);
        Button language = ui.button(getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                ? "English" : "العربية", this::chooseLanguage);
        language.setContentDescription(getString(R.string.language) + ", " + language.getText());
        language.setPadding(ui.dp(6), 0, ui.dp(6), 0);
        brand.addView(language);
        ImageButton menu = ui.iconButton(R.drawable.ic_more, R.string.app_menu, this::showMenu);
        menu.setTooltipText(getString(R.string.app_menu));
        brand.addView(menu);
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

    private void dismissFormDialog() {
        if (formDialog != null) formDialog.dismiss();
        formDialog = null;
    }

    private void showMenu() {
        String[] actions = {getString(R.string.appearance), getString(R.string.check_updates),
                getString(R.string.contact_us), getString(R.string.network_options), getString(R.string.presets)};
        formDialog = new AlertDialog.Builder(this).setItems(actions, (dialog, index) -> {
            if (index == 0) chooseAppearance();
            else if (index == 1) updates.check();
            else if (index == 2) contacts.show();
            else if (index == 3) networkOptions();
            else showPresets();
        }).show();
    }

    private void showPresets() {
        List<DownloadPreset> saved = DownloadPreset.load(this);
        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.save_current_preset));
        for (DownloadPreset item : saved) labels.add(item.name() + "\n" + presetSummary(item));
        formDialog = new AlertDialog.Builder(this).setTitle(R.string.presets)
                .setItems(labels.toArray(new String[0]), (d,index) -> {
                    if (index == 0) namePreset();
                    else inspectPreset(saved.get(index - 1));
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private String presetSummary(DownloadPreset item) {
        String label = FormatPicker.summary(this, item.output(), getString(item.option().label));
        if (item.option().audio != null && item.cover()) label += " · " + getString(R.string.preset_artwork);
        String folder = item.rule() == SaveRule.MANUAL
                ? (item.folder().isEmpty() ? getString(R.string.destination) : item.folder()) : getString(item.rule().label);
        return label + " · " + folder;
    }

    private void namePreset() {
        DownloadPreset current = DownloadPreset.capture("draft", effectiveOption(), spec, saveRule);
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(12));
        EditText name = ui.input(R.string.preset_name);
        ui.add(fields, ui.field(name), 0);
        ui.add(fields, ui.text(presetSummary(current),14,ui.ink,true),12);
        ui.add(fields, ui.text(getString(R.string.preset_note),13,ui.muted,false),8);
        ScrollView content = new ScrollView(this);
        content.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.save_current_preset)
                .setView(content).setPositiveButton(R.string.save_preset, null)
                .setNegativeButton(android.R.string.cancel,null).show();
        formDialog = dialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                DownloadPreset item = DownloadPreset.capture(name.getText().toString(), effectiveOption(), spec, saveRule);
                dialog.dismiss();
                if (!item.exists(this)) savePreset(item);
                else formDialog = new AlertDialog.Builder(this).setTitle(R.string.replace_preset)
                        .setMessage(item.name()).setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(R.string.save_preset, (d,w) -> savePreset(item)).show();
            } catch (IllegalArgumentException invalid) {
                name.setError(getString(R.string.invalid_preset));
            }
        });
    }

    private void savePreset(DownloadPreset item) {
        item.save(this);
        Toast.makeText(this, R.string.preset_saved, Toast.LENGTH_SHORT).show();
    }

    private void inspectPreset(DownloadPreset item) {
        formDialog = new AlertDialog.Builder(this).setTitle(item.name()).setMessage(presetSummary(item))
                .setPositiveButton(R.string.apply_preset, (d,w) -> usePreset(item))
                .setNeutralButton(R.string.delete_preset, (d,w) ->
                        formDialog = new AlertDialog.Builder(this).setTitle(R.string.delete_preset_prompt)
                                .setMessage(item.name()).setNegativeButton(android.R.string.cancel,null)
                                .setPositiveButton(R.string.delete_preset, (confirm,which) -> {
                                    item.delete(this);
                                    showPresets();
                                }).show())
                .setNegativeButton(android.R.string.cancel,null).show();
    }

    private void usePreset(DownloadPreset item) {
        if (directAudio != null && item.option().audio == null) {
            Toast.makeText(this, R.string.video_preset_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        if (directVideo && item.option().height > 0) {
            Toast.makeText(this, R.string.direct_preset_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        resetFormats();
        option = item.option();
        audioOverride = directAudio == null ? null : option;
        if (option.audio == null) {
            directChoice = option.height == 0 ? option : DownloadOption.QUICK;
            prefs.edit().putString("direct", directChoice.name()).apply();
        }
        spec = item.output();
        audioPreset = option.audio == null ? null : spec;
        applyFolder(item.folder(), item.rule());
        remember();
        select(ADD);
        buildOptions();
        Toast.makeText(this, getString(R.string.preset_applied,item.name()), Toast.LENGTH_SHORT).show();
    }

    private void networkOptions() {
        boolean[] checked = {DownloadQueue.unmeteredOnly(this), DownloadQueue.limit(this) == 1};
        formDialog = new AlertDialog.Builder(this).setTitle(R.string.network_options)
                .setMultiChoiceItems(new String[]{getString(R.string.only_unmetered), getString(R.string.serial)},
                        checked, (dialog, index, value) -> checked[index] = value)
                .setPositiveButton(android.R.string.ok, (dialog, which) ->
                        DownloadQueue.settings(this, checked[0], checked[1]))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void updateDestination() {
        String link = ShareLink.parse(input.getText());
        String folder = saveRule == SaveRule.SITE && link == null ? getString(R.string.site_placeholder)
                : saveRule.resolve(link, effectiveOption(), spec).folder();
        destinationPath.setText(getString(R.string.destination) + (folder.isEmpty() ? "" : "/" + folder));
        destinationPath.setContentDescription(getString(R.string.saved_to, destinationPath.getText()));
    }

    private void changeFolder() {
        String[] labels = new String[SaveRule.values().length];
        for (SaveRule mode : SaveRule.values()) labels[mode.ordinal()] = getString(mode.label);
        formDialog = new AlertDialog.Builder(this).setTitle(R.string.organize_downloads)
                .setSingleChoiceItems(labels, saveRule.ordinal(), (dialog, which) -> {
                    dialog.dismiss();
                    SaveRule selected = SaveRule.values()[which];
                    if (selected == SaveRule.MANUAL) editFolder();
                    else applyFolder(spec.folder(), selected);
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void editFolder() {
        EditText field = ui.input(R.string.folder_hint);
        field.setText(spec.folder());
        field.setSelection(field.length());
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8));
        ui.add(fields, ui.text(getString(R.string.destination) + "/", 14, ui.muted, false), 0);
        ui.add(fields, ui.field(field), 8);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.choose_folder)
                .setView(fields).setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.default_folder, (d,w) -> applyFolder("", SaveRule.MANUAL))
                .setPositiveButton(android.R.string.ok, null).show();
        formDialog = dialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                applyFolder(field.getText().toString().trim(), SaveRule.MANUAL);
                dialog.dismiss();
            } catch (IllegalArgumentException invalid) {
                field.setError(getString(R.string.invalid_folder));
            }
        });
    }

    private void applyFolder(String name, SaveRule selected) {
        spec = spec.withFolder(name);
        saveRule = selected;
        prefs.edit().putString("saveRule", selected.name())
                .putString("lastDestination", DownloadSpec.DEFAULT.withFolder(name).encode()).apply();
        updateDestination();
    }

    private void enterLinks() {
        EditText field = ui.input(R.string.batch_hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setSingleLine(false);
        field.setMinLines(3);
        field.setMaxLines(7);
        field.setGravity(Gravity.START | Gravity.TOP);
        field.setTextDirection(View.TEXT_DIRECTION_LTR);
        field.setText(multiDraft);
        changed(field, () -> { if (field.length() <= 32768) multiDraft = field.getText().toString(); });
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8));
        ui.add(fields, ui.field(field), 8);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.multiple_links)
                .setView(fields).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.review_links, null).show();
        formDialog = dialog;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (ShareLink.links(field.getText()).isEmpty()) {
                field.setError(getString(R.string.batch_hint));
                return;
            }
            if (reviewLinks(field.getText())) dialog.dismiss();
        });
    }

    private boolean reviewLinks(CharSequence text) {
        try {
            List<BatchDraft.Source> links = BatchDraft.pasted(text);
            if (links.isEmpty()) return false;
            multiDraft = text.toString();
            showBatch(links, false);
            return true;
        } catch (IllegalArgumentException tooMany) {
            Toast.makeText(this, R.string.batch_too_many, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void inspectPlaylist() {
        String url = ShareLink.parse(input.getText());
        if (url == null) {
            input.setError(getString(R.string.invalid));
            input.requestFocus();
            return;
        }
        if (!DownloadQueue.networkAllowed(this)) {
            Toast.makeText(this, DownloadQueue.unmeteredOnly(this) ? R.string.waiting_unmetered : R.string.queued,
                    Toast.LENGTH_LONG).show();
            return;
        }
        AlertDialog loading = new AlertDialog.Builder(this).setMessage(R.string.playlist_loading)
                .setNegativeButton(android.R.string.cancel, null).show();
        formDialog = loading;
        Future<?> request = sourceRequests.submit(() -> {
            List<BatchDraft.Source> result;
            try { result = BatchDraft.playlist(MediaInspector.run(getApplicationContext(), url, true)); }
            catch (Exception failure) { result = Collections.emptyList(); }
            List<BatchDraft.Source> links = result;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !loading.isShowing() || loading != formDialog) return;
                loading.dismiss();
                if (links.isEmpty()) Toast.makeText(this, R.string.no_playlist, Toast.LENGTH_LONG).show();
                else showBatch(links, true);
            });
        });
        loading.setOnDismissListener(d -> request.cancel(true));
    }

    private void showBatch(List<BatchDraft.Source> links, boolean playlist) {
        DownloadSpec common = new DownloadSpec(spec.folder(), "", 0, "", spec.bitrate(), "", false, spec.cover());
        formDialog = BatchPicker.show(this, ui, links, effectiveOption(), playlist, jobs -> {
            int revision = inputRevision;
            int submitted = ++submissionRevision;
            BatchQueue.submit(this, jobs, common, saveRule, result -> {
                if (isDestroyed() || isFinishing()) return;
                if (submitted == submissionRevision && revision == inputRevision && result.failed() == 0 && !playlist) {
                    if (TextUtils.equals(input.getText(), multiDraft)) input.setText("");
                    if (jobs.size() == links.size()) multiDraft = "";
                }
                Toast.makeText(this, getString(R.string.batch_result, result.added(), result.skipped(), result.failed()),
                        Toast.LENGTH_LONG).show();
            });
            select(QUEUE);
            askForNotifications();
        });
    }

    private void chooseLanguage() {
        String[] languages = {getString(R.string.follow_device), "English", "العربية"};
        formDialog = new AlertDialog.Builder(this).setTitle(R.string.language)
                .setSingleChoiceItems(languages, AppDisplay.language(this), (dialog, index) -> {
                    dialog.dismiss();
                    if (AppDisplay.language(this) == index) return;
                    AppDisplay.setLanguage(this, index);
                    if (Build.VERSION.SDK_INT < 33) recreate();
                }).show();
    }

    private void chooseAppearance() {
        String[] modes = {getString(R.string.follow_device), getString(R.string.light_theme),
                getString(R.string.dark_theme)};
        formDialog = new AlertDialog.Builder(this).setTitle(R.string.appearance)
                .setSingleChoiceItems(modes, AppDisplay.theme(this), (dialog, index) -> {
                    dialog.dismiss();
                    if (AppDisplay.theme(this) == index) return;
                    AppDisplay.setTheme(this, index);
                    recreate();
                }).show();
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
            int color = i == tab ? ui.ink : ui.muted;
            button.setTextSize(12);
            button.setTextColor(color);
            button.setSelected(i == tab);
            if (i == tab) button.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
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
        addTitle = ui.heading(R.string.add_download);
        page.addView(addTitle);
        sourceRow = ui.row();
        sourceRow.addView(ui.image(R.drawable.ic_link, ui.muted), ui.dp(20), ui.dp(20));
        sourceHost = ui.text("", 16, ui.ink, false);
        sourceHost.setTextDirection(View.TEXT_DIRECTION_LTR);
        sourceHost.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        sourceHost.setPaddingRelative(ui.dp(8), 0, ui.dp(4), 0);
        sourceHost.setSingleLine(true);
        sourceHost.setEllipsize(TextUtils.TruncateAt.START);
        ui.flex(sourceRow, sourceHost);
        Button edit = ui.button(getString(R.string.edit_link), () -> {
            editing = true;
            updateShareMode();
            input.requestFocus();
            input.selectAll();
            input.post(() -> getSystemService(InputMethodManager.class).showSoftInput(input, 0));
        });
        edit.setTextColor(ui.accent);
        sourceRow.addView(edit);
        ui.add(page, sourceRow, 6);
        linkLabel = ui.text(getString(R.string.link), 14, ui.ink, true);
        linkLabel.setLabelFor(android.R.id.input);
        ui.add(page, linkLabel, 12);
        input = ui.input(R.string.hint);
        input.setId(android.R.id.input);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            startDownload(input.getText(), effectiveOption(), null);
            return true;
        });
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (!ui.largeText()) {
            input.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.icon(R.drawable.ic_link, ui.muted), null, null, null);
            input.setCompoundDrawablePadding(ui.dp(8));
        }
        linkField = ui.field(input);
        Button paste = ui.button(getString(R.string.paste), this::paste);
        paste.setBackground(ui.ripple(ui.tonal, 0, 10));
        ImageButton clear = ui.iconButton(R.drawable.ic_clear, R.string.clear, () -> {
            input.setText("");
            input.setError(null);
            input.requestFocus();
        });
        clear.setVisibility(View.GONE);
        linkField.addView(paste);
        linkField.addView(clear);
        changed(input, () -> {
            inputRevision++;
            resetFormats();
            boolean empty = input.length() == 0;
            if (empty && sharedSource != null) {
                sharedSource = null;
                editing = false;
                updateShareMode();
            }
            paste.setVisibility(empty ? View.VISIBLE : View.GONE);
            clear.setVisibility(empty ? View.GONE : View.VISIBLE);
            String url = ShareLink.parse(input.getText());
            photoAction.setVisibility(InstagramPhoto.postId(url) != null ? View.VISIBLE : View.GONE);
            DownloadOption original = DirectTransfer.original(url);
            boolean single = original == DownloadOption.QUICK;
            DownloadOption sound = single ? null : original;
            if (single != directVideo || directAudio != sound) {
                directVideo = single;
                directAudio = sound;
                if (sound == null) audioOverride = null;
                else if (audioPreset != null && option.audio != null) audioOverride = option;
                buildOptions();
            }
            if (audioPreset != null && effectiveOption().audio != null) {
                spec = audioPreset.withFolder(spec.folder());
                buildOptions();
            }
            updateDestination();
            if (url != null) warmUp(url, effectiveOption());
        });
        ui.add(page, linkField, 6);
        choices = ui.column();
        ui.add(page, choices, 16);
        buildOptions();
        LinearLayout destination = ui.row();
        destination.addView(ui.image(R.drawable.ic_folder, ui.muted), ui.dp(20), ui.dp(20));
        destinationPath = ui.text("", 14, ui.muted, false);
        destinationPath.setTextDirection(View.TEXT_DIRECTION_LTR);
        destinationPath.setPaddingRelative(ui.dp(8), 0, 0, 0);
        destinationPath.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        destinationPath.setMaxLines(2);
        updateDestination();
        ui.flex(destination, destinationPath);
        Button change = ui.button(getString(R.string.change_folder), this::changeFolder);
        change.setTextColor(ui.accent);
        destination.addView(change);
        ui.add(page, destination, 16);
        ui.add(page, ui.primary(R.string.download, () -> startDownload(input.getText(), effectiveOption(), null)), 12);
        photoAction = ui.column();
        photoAction.setVisibility(View.GONE);
        Button savePhoto = ui.button(getString(R.string.save_photo),
                () -> startDownload(input.getText(), DownloadOption.PHOTO, null));
        savePhoto.setBackground(ui.ripple(ui.tonal, ui.outline, 12));
        savePhoto.setCompoundDrawablesRelativeWithIntrinsicBounds(ui.icon(R.drawable.ic_photo, ui.ink), null, null, null);
        savePhoto.setCompoundDrawablePadding(ui.dp(8));
        ui.add(photoAction, savePhoto, 0);
        ui.add(photoAction, ui.text(getString(R.string.photo_hint), 13, ui.muted, false), 4);
        ui.add(page, photoAction, 8);
        LinearLayout batches = ui.row();
        Button many = ui.button(getString(R.string.multiple_links), this::enterLinks);
        Button playlist = ui.button(getString(R.string.choose_playlist), this::inspectPlaylist);
        if (ui.largeText()) {
            batches.setOrientation(LinearLayout.VERTICAL);
            ui.add(batches, many, 0);
            ui.add(batches, playlist, 0);
        } else {
            ui.flex(batches, many);
            ui.flex(batches, playlist);
        }
        ui.add(page, batches, 4);
        Button tools = ui.button(getString(R.string.more_actions),this::showTools);
        tools.setBackground(ui.ripple(ui.tonal));
        tools.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,ui.icon(R.drawable.ic_expand,ui.muted),null);
        ui.add(page,tools,4);
        summary = ui.column();
        ui.add(page, summary, 16);
        recent = ui.column();
        ui.add(page, recent, 8);
        updateShareMode();
    }

    private void updateShareMode() {
        boolean shared = sharedSource != null;
        boolean compact = shared && !editing;
        addTitle.setText(shared ? R.string.save_shared : R.string.add_download);
        sourceHost.setText(shared ? Uri.parse(sharedSource).getHost() : "");
        sourceRow.setVisibility(compact ? View.VISIBLE : View.GONE);
        linkLabel.setVisibility(compact ? View.GONE : View.VISIBLE);
        linkField.setVisibility(compact ? View.GONE : View.VISIBLE);
        recent.setVisibility(shared ? View.GONE : View.VISIBLE);
        summary.setVisibility(shared ? View.GONE : View.VISIBLE);
    }

    private void paste() {
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0 || clip.getItemAt(0).getText() == null) {
            input.setError(getString(R.string.clipboard_empty));
            return;
        }
        CharSequence text = clip.getItemAt(0).getText();
        if (ShareLink.links(text).size() > 1) {
            multiDraft = text.toString();
            reviewLinks(text);
            return;
        }
        String url = ShareLink.parse(text);
        input.setText(url == null ? text : url);
        input.setSelection(input.length());
    }

    private void warmUp(String url, DownloadOption choice) {
        if (!DirectTransfer.supports(url, choice)) ExtractorWarmup.start(this);
    }

    private DownloadOption effectiveOption() {
        // A direct file has a single rendition. Keep the user's page preference for the next link.
        if (directAudio != null) return audioOverride != null ? audioOverride : directAudio;
        return directVideo && option.audio == null ? directChoice : option;
    }

    private String pairCode;
    private long pairTime;
    private void sendToPc() {
        String url = ShareLink.parse(input.getText());
        if (url == null) {
            Toast.makeText(this,R.string.invalid,Toast.LENGTH_LONG).show();
            return;
        }
        String code = SystemClock.elapsedRealtime()-pairTime < 120000 ? pairCode : null;
        pairCode = null;
        boolean custom = !spec.equals(DownloadSpec.DEFAULT.withFolder(spec.folder()));
        new PcTransferDialog(this,ui,url,effectiveOption(),custom,d -> formDialog=d).pair(code);
    }

    private void showTools() {
        String link = ShareLink.parse(input.getText());
        if (link == null) {
            Toast.makeText(this,R.string.invalid,Toast.LENGTH_SHORT).show();
            return;
        }
        String[] options = effectiveOption().audio == null ?
                new String[]{getString(R.string.pc_send),getString(R.string.clip_action)}
                : new String[]{getString(R.string.pc_send)};
        formDialog = new AlertDialog.Builder(this).setTitle(R.string.more_actions)
                .setItems(options,(d,i) -> {
                    if (i == 0) sendToPc();
                    else formDialog = ClipPicker.show(this,ui,link,spec,this::applySpec);
                }).show();
    }

    private Thread inspecting;
    private Button formatDetails;
    private void resetFormats() {
        if (inspecting != null) {
            inspecting.interrupt();
            inspecting = null;
        }
        if (spec == null) return;
        DownloadSpec cleared = DownloadSpec.DEFAULT.withFolder(spec.folder());
        if (spec.equals(cleared)) return;
        spec = cleared;
        if (!isDestroyed() && choices != null && formatDetails != null) buildOptions();
    }

    private void applySpec(DownloadSpec value) {
        audioPreset = null;
        spec = value;
        buildOptions();
    }

    private void inspectFormats() {
        String link = ShareLink.parse(input.getText());
        if (link == null) {
            Toast.makeText(this,R.string.invalid,Toast.LENGTH_SHORT).show();
            return;
        }
        DownloadOption option = effectiveOption();
        if (DirectTransfer.original(link) != null && option.audio != null) {
            formDialog = FormatPicker.show(this,ui,null,option,spec,this::applySpec);
            return;
        }
        if (inspecting != null) return;
        AlertDialog progress = new AlertDialog.Builder(this).setTitle(R.string.inspect_loading)
                .setNegativeButton(android.R.string.cancel,null).show();
        formDialog = progress;
        Thread task = new Thread(() -> {
            AvailableFormats result = null;
            boolean photo = false;
            try {
                result = new AvailableFormats(MediaInspector.run(getApplicationContext(),link,false));
            } catch (Exception unavailable) {
                photo = InstagramPhoto.postId(link) != null
                        && DownloadIssue.classify(this, unavailable) == DownloadIssue.INSTAGRAM_PHOTO;
            }
            boolean offerPhoto = photo;
            AvailableFormats formats = result;
            Thread completed = Thread.currentThread();
            runOnUiThread(() -> {
                if (completed != inspecting || !progress.isShowing() || isDestroyed() || isFinishing()) return;
                inspecting = null;
                progress.dismiss();
                if (offerPhoto) {
                    formDialog = new AlertDialog.Builder(this).setTitle(R.string.photo)
                            .setMessage(R.string.instagram_image_only)
                            .setPositiveButton(R.string.save_photo,
                                    (d,w) -> startDownload(link, DownloadOption.PHOTO, null))
                            .setNegativeButton(android.R.string.cancel,null).show();
                    return;
                }
                if (formats == null) {
                    Toast.makeText(this,R.string.inspect_error,Toast.LENGTH_LONG).show();
                    return;
                }
                formDialog = FormatPicker.show(this,ui,formats,option,spec,this::applySpec);
                ExtractorWarmup.start(getApplicationContext());
            });
        },"vydrop-formats");
        inspecting = task;
        progress.setOnDismissListener(d -> {
            if (inspecting == task) {
                task.interrupt();
                inspecting = null;
            }
        });
        task.start();
    }

    private void buildOptions() {
        choices.removeAllViews();
        boolean audio = effectiveOption().audio != null;
        LinearLayout types = ui.row();
        types.setBackground(ui.box(ui.tonal, 0));
        types.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        types.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = directAudio == null ? 0 : 1; i < 2; i++) {
            boolean sound = i == 1;
            boolean selected = sound == audio;
            Button b = ui.choice(getString(sound ? R.string.audio : R.string.video), selected,
                    sound ? R.drawable.ic_audio : R.drawable.ic_video, () -> {
                if (selected) return;
                audioPreset = null;
                spec = DownloadSpec.DEFAULT.withFolder(spec.folder());
                option = DownloadOption.from(prefs.getString(sound ? "audio" : "video",
                        sound ? DownloadOption.M4A.name() : DownloadOption.QUICK.name()));
                remember();
                buildOptions();
            });
            if (sound && directAudio == null) types.addView(new Space(this), ui.dp(4), 1);
            ui.flex(types, b);
        }
        ui.add(choices, types, 0);
        int heading = audio ? R.string.format : directVideo ? R.string.video_format : R.string.quality;
        ui.add(choices, ui.text(getString(heading), 14, ui.ink, true), 16);
        DownloadOption selected = effectiveOption();
        String label = FormatPicker.summary(this, spec, getString(selected.labelFor(directVideo)));
        Button picker = ui.button(label, () -> showOptions(heading));
        picker.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        picker.setTextSize(16);
        picker.setSingleLine(false);
        picker.setContentDescription(getString(heading) + ", " + label);
        picker.setBackground(ui.ripple(ui.surface, ui.outline, 10));
        picker.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, ui.icon(R.drawable.ic_expand, ui.muted), null);
        picker.setCompoundDrawablePadding(ui.dp(8));
        ui.add(choices, picker, 6);
        int hint = switch (selected) {
            case QUICK -> directVideo ? R.string.original_hint : R.string.quick_hint;
            case BEST -> directVideo ? R.string.gallery_hint : R.string.phone_hint;
            case MP3 -> R.string.mp3_hint;
            case M4A -> R.string.m4a_hint;
            default -> R.string.preferred_hint;
        };
        if (spec.format().isEmpty()) ui.add(choices, ui.text(getString(hint), 14, ui.muted, false), 6);
        formatDetails = ui.button(getString(audio ? R.string.audio_options : R.string.inspect_formats), this::inspectFormats);
        formatDetails.setBackground(ui.ripple(0, 0, 10));
        formatDetails.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        formatDetails.setPaddingRelative(0,0,ui.dp(8),0);
        if (!directVideo || audio) ui.add(choices, formatDetails, 2);
        if (destinationPath != null) updateDestination();
    }

    private void showOptions(int heading) {
        List<DownloadOption> options = effectiveOption().audio != null
                ? Arrays.asList(DownloadOption.M4A, DownloadOption.MP3)
                : directVideo ? Arrays.asList(DownloadOption.QUICK, DownloadOption.BEST)
                : Arrays.asList(DownloadOption.QUICK, DownloadOption.BEST, DownloadOption.FULL_HD,
                        DownloadOption.HD, DownloadOption.SD);
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) labels[i] = getString(options.get(i).labelFor(directVideo));
        formDialog = new AlertDialog.Builder(this).setTitle(heading)
                .setSingleChoiceItems(labels, options.indexOf(effectiveOption()), (dialog, index) -> {
                    dialog.dismiss();
                    DownloadOption selected = options.get(index);
                    if (selected == effectiveOption() && spec.format().isEmpty()) return;
                    audioPreset = null;
                    spec = DownloadSpec.DEFAULT.withFolder(spec.folder()).withClip(spec.startMs(), spec.endMs());
                    if (directAudio != null) {
                        audioOverride = selected;
                        warmUp(ShareLink.parse(input.getText()), selected);
                    } else if (directVideo && selected.audio == null) {
                        directChoice = selected;
                        prefs.edit().putString("direct", selected.name()).apply();
                    } else {
                        option = selected;
                        remember();
                    }
                    buildOptions();
                }).show();
    }

    private void remember() {
        String url = ShareLink.parse(input.getText());
        if (url != null) warmUp(url, effectiveOption());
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
            @Override public boolean hasStableIds() { return true; }
            @Override public long getItemId(int position) { return getItem(position).getId().getLeastSignificantBits(); }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                WorkInfo info = getItem(position);
                if (convertView != null && convertView.getTag() instanceof QueueRow row && row.matches(info)) {
                    row.update(info);
                    return convertView;
                }
                return jobRow(info);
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
        ArrayList<WorkInfo> next = new ArrayList<>();
        if (values != null && !dismissed.isEmpty()) {
            HashSet<String> known = new HashSet<>();
            for (WorkInfo job : values) known.add(job.getId().toString());
            if (dismissed.retainAll(known)) saveDismissals();
        }
        if (values != null) for (WorkInfo info : values) {
            if (info.getState() == WorkInfo.State.FAILED && !dismissed.contains(info.getId().toString()))
                TransferJournal.adoptFailure(this, info);
            if ((info.getState() == WorkInfo.State.SUCCEEDED || info.getState() == WorkInfo.State.CANCELLED)
                    && cleaned.add(info.getId())) DownloadQueue.cleanup(this, info, false);
        }
        if (values != null) for (WorkInfo info : DownloadQueue.visible(this, values)) {
            WorkInfo.State state = info.getState();
            if (!state.isFinished()) {
                active++;
                observed.add(info.getId());
            }
            if (dismissed.contains(info.getId().toString())) continue;
            if (state == WorkInfo.State.SUCCEEDED && (!observed.contains(info.getId())
                    && DownloadQueue.tag(info, "time=").compareTo(Long.toString(opened)) < 0)) continue;
            next.add(info);
        }
        next.sort(Comparator.comparing((WorkInfo w) -> w.getState().isFinished())
                .thenComparing(w -> DownloadQueue.tag(w, "time="), Comparator.reverseOrder())
                .thenComparing(WorkInfo::getId));
        boolean changed = queue.size() != next.size();
        for (int i = 0; !changed && i < next.size(); i++) {
            WorkInfo old = queue.get(i), item = next.get(i);
            changed = !old.getId().equals(item.getId()) || old.getState() != item.getState();
        }
        queue.clear();
        queue.addAll(next);
        if (changed) ((BaseAdapter) queueList.getAdapter()).notifyDataSetChanged();
        else {
            // Progress ticks should not replace the view (or the action with TalkBack focus).
            int first = queueList.getFirstVisiblePosition();
            for (int i = 0; i < queueList.getChildCount() && first + i < queue.size(); i++) {
                Object tag = queueList.getChildAt(i).getTag();
                WorkInfo item = queue.get(first + i);
                if (tag instanceof QueueRow row && row.matches(item)) row.update(item);
            }
        }
        if (before != active) select(tab);
        focusPendingJob();
        if (active > 0) {
            WorkInfo first = queue.get(0);
            String label = getString(R.string.queue) + " (" + active + ") · " + status(first);
            if (summary.getChildCount() == 0) ui.add(summary, ui.button(label, () -> select(QUEUE)), 0);
            else updateLabel((TextView) summary.getChildAt(0), label);
        } else if (summary.getChildCount() > 0) summary.removeAllViews();
    }

    private void focusJob(UUID id, boolean confirm) {
        queueTarget = id;
        confirmTarget = confirm;
        observed.add(id); // A notification tapped as a job finishes should still show the saved file.
        if (jobs.getValue() != null) renderJobs(jobs.getValue());
    }

    private void focusPendingJob() {
        if (queueTarget == null || tab != QUEUE) return;
        for (int i = 0; i < queue.size(); i++) {
            WorkInfo item = queue.get(i);
            if (!queueTarget.equals(item.getId())) continue;
            queueTarget = null;
            queueList.setSelectionFromTop(i, 0);
            if (confirmTarget && !item.getState().isFinished()) confirmCancel(item);
            return;
        }
    }

    private void confirmCancel(WorkInfo job) {
        if (queueDialog != null) queueDialog.dismiss();
        String title = job.getProgress().getString("title");
        if (TextUtils.isEmpty(title)) title = DownloadQueue.tag(job, "site=");
        queueDialog = new AlertDialog.Builder(this).setTitle(R.string.cancel_title)
                .setMessage(getString(R.string.cancel_message, title))
                .setNegativeButton(R.string.keep_downloading, null)
                .setPositiveButton(R.string.cancel_discard, (dialog, which) ->
                        sendBroadcast(CancelDownload.intent(this, job.getId()))).show();
        queueDialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    private String status(WorkInfo info) {
        return switch (info.getState()) {
            case RUNNING -> TransferProgress.describe(this, info.getProgress());
            case FAILED -> getString(DownloadIssue.from(this, info.getOutputData()) == DownloadIssue.INSTAGRAM_PHOTO
                    ? R.string.photo_available : R.string.failed);
            case CANCELLED -> getString(R.string.paused);
            case SUCCEEDED -> getString(R.string.completed);
            default -> {
                ConnectivityManager manager = getSystemService(ConnectivityManager.class);
                if (manager.getActiveNetwork() == null) yield getString(R.string.queued);
                if (DownloadQueue.unmeteredOnly(this) && manager.isActiveNetworkMetered())
                    yield getString(R.string.waiting_unmetered);
                yield getString(info.getRunAttemptCount() > 0 ? R.string.retrying : R.string.waiting);
            }
        };
    }

    private static void updateLabel(TextView view, String text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    private final class QueueRow {
        final UUID id;
        final WorkInfo.State state;
        final TextView name, statusLabel, detail;
        final ImageView preview;
        final ProgressBar bar;
        boolean hasImage;

        QueueRow(WorkInfo job, TextView name, ImageView preview, LinearLayout parent) {
            id = job.getId();
            state = job.getState();
            this.name = name;
            this.preview = preview;
            boolean complete = state == WorkInfo.State.SUCCEEDED;
            statusLabel = ui.text("", 15, complete ? ui.success : ui.ink, true);
            ui.add(parent, statusLabel, 12);
            if (state == WorkInfo.State.RUNNING || complete || state == WorkInfo.State.CANCELLED
                    && job.getProgress().getLong("bytes", -1) > 0) {
                bar = new ProgressBar(MainActivity.this, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                bar.setProgressTintList(android.content.res.ColorStateList.valueOf(complete ? ui.success : ui.accent));
                bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
                bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                ui.add(parent, bar, 6);
                detail = ui.text("", 14, ui.muted, false);
                ui.add(parent, detail, 4);
            } else {
                bar = null;
                detail = null;
            }
            update(job);
            if (!hasImage && complete && job.getOutputData().getString("uri") != null)
                thumbnails.bind(preview, Uri.parse(job.getOutputData().getString("uri")));
        }

        boolean matches(WorkInfo job) { return id.equals(job.getId()) && state == job.getState(); }

        void update(WorkInfo job) {
            String title = job.getOutputData().getString("title");
            if (TextUtils.isEmpty(title)) title = job.getProgress().getString("title");
            if (TextUtils.isEmpty(title)) title = DownloadQueue.tag(job, "site=");
            updateLabel(name, title);
            if (!hasImage) {
                android.graphics.Bitmap image = DownloadPreview.get(id);
                if (image != null) {
                    MediaThumbnails.show(preview, image);
                    hasImage = true;
                }
            }
            updateLabel(statusLabel, status(job));
            if (bar == null) return;
            boolean complete = state == WorkInfo.State.SUCCEEDED;
            int percent = complete ? 100 : job.getProgress().getInt("percent", -1);
            bar.setIndeterminate(percent < 0 && state != WorkInfo.State.CANCELLED);
            if (percent >= 0) bar.setProgress(percent);
            String description = complete ? getString(R.string.saved)
                    : TransferProgress.details(MainActivity.this, job.getProgress());
            detail.setVisibility(description.isEmpty() ? View.GONE : View.VISIBLE);
            updateLabel(detail, description);
        }
    }

    private LinearLayout jobRow(WorkInfo info) {
        WorkInfo.State state = info.getState();
        Data out = info.getOutputData();
        DownloadOption selected = DownloadQueue.option(info);
        LinearLayout card = ui.column();
        card.setPadding(0, ui.dp(16), 0, ui.dp(8));
        TextView name = ui.text("", 16, ui.ink, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout infoRow = ui.row();
        DownloadIssue issue = state == WorkInfo.State.FAILED ? DownloadIssue.from(this, out) : null;
        ImageView preview = ui.mediaIcon(selected.audio != null,
                selected == DownloadOption.PHOTO || issue == DownloadIssue.INSTAGRAM_PHOTO);
        int width = ui.largeText() || getResources().getConfiguration().screenWidthDp < 360 ? 80 : 104;
        infoRow.addView(preview, ui.dp(width), ui.dp(width * 9 / 16));
        LinearLayout labels = ui.column();
        labels.setPaddingRelative(ui.dp(12), 0, 0, 0);
        labels.addView(name);
        String profileLabel = selected.description(this, info.getTags().contains("direct-video"),
                out.getInt("resolution", 0));
        String output = out.getString("spec");
        DownloadSpec profile = DownloadSpec.decode(output == null ? DownloadQueue.tag(info, "output=") : output);
        ui.add(labels, ui.text(FormatPicker.summary(this, profile, profileLabel), 14, ui.muted, false), 3);
        ui.flex(infoRow, labels);
        card.addView(infoRow);
        boolean complete = state == WorkInfo.State.SUCCEEDED;
        card.setTag(new QueueRow(info, name, preview, card));
        if (issue != null) ui.add(card, ui.text(getString(issue.message), 14, ui.muted, false), 6);
        LinearLayout actions = ui.row();
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        if (ui.largeText() || issue != null && getResources().getConfiguration().screenWidthDp < 420)
            actions.setOrientation(LinearLayout.VERTICAL);
        if (!state.isFinished()) {
            actions.addView(queueButton(R.string.pause, () -> {
                // A row is reused across progress ticks. Snapshot the current bytes.
                for (WorkInfo current : queue) if (current.getId().equals(info.getId())) {
                    if (!DownloadQueue.pause(this, current))
                        Toast.makeText(this, R.string.cannot_pause, Toast.LENGTH_LONG).show();
                    break;
                }
            }));
            actions.addView(queueButton(R.string.cancel_download, () -> confirmCancel(info)));
        } else {
            String url = out.getString("url");
            if (state == WorkInfo.State.CANCELLED && url != null)
                actions.addView(queueButton(R.string.resume, () -> startDownload(url, selected, info)));
            if (issue != null && url != null) {
                if (issue.action != 0) {
                    if (issue.action == R.string.free_space) {
                        Intent storage = new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
                        if (storage.resolveActivity(getPackageManager()) != null)
                            actions.addView(queueButton(issue.action, () -> {
                                try { startActivity(storage); }
                                catch (ActivityNotFoundException | SecurityException unavailable) {
                                    Toast.makeText(this, R.string.storage_full, Toast.LENGTH_LONG).show();
                                }
                            }));
                    } else if (issue == DownloadIssue.INSTAGRAM_PHOTO && InstagramPhoto.postId(url) != null) {
                        actions.addView(queueButton(R.string.save_photo,
                                () -> startDownload(url, DownloadOption.PHOTO, info)));
                    } else {
                        boolean editLink = selected == DownloadOption.PHOTO || issue == DownloadIssue.INSTAGRAM_PHOTO;
                        actions.addView(queueButton(editLink ? R.string.edit_link : issue.action,
                                () -> editDownload(url, editLink ? DownloadOption.QUICK : selected)));
                    }
                }
                if (issue != DownloadIssue.INSTAGRAM_PHOTO && issue != DownloadIssue.NO_PHOTO)
                    actions.addView(queueButton(R.string.retry, () -> startDownload(url, selected, info)));
            }
            if (complete && out.getString("uri") != null)
                actions.addView(queueButton(R.string.open, () -> open(Uri.parse(out.getString("uri")), false)));
            actions.addView(queueButton(complete ? R.string.done : R.string.discard, () -> {
                if (complete) dismiss(info);
                else queueDialog = new AlertDialog.Builder(this).setMessage(state == WorkInfo.State.CANCELLED
                                ? R.string.discard_paused : R.string.discard_failed)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.discard, (dialog, which) -> {
                            DownloadQueue.cleanup(this, info, true);
                            dismiss(info);
                        }).show();
            }));
        }
        actions.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        android.graphics.drawable.GradientDrawable gap = new android.graphics.drawable.GradientDrawable();
        gap.setColor(android.graphics.Color.TRANSPARENT);
        gap.setSize(ui.dp(8), ui.dp(8));
        actions.setDividerDrawable(gap);
        ui.add(card, actions, 8);
        return card;
    }

    private Button queueButton(int label, Runnable action) {
        Button button = ui.button(getString(label), action);
        button.setTextColor(ui.ink);
        if (label != R.string.discard && label != R.string.done)
            button.setBackground(ui.ripple(ui.surface, ui.outline, 10));
        return button;
    }

    private void saveDismissals() {
        prefs.edit().putStringSet("dismissedJobs", new HashSet<>(dismissed)).apply();
    }

    private void dismiss(WorkInfo info) {
        dismissed.add(info.getId().toString());
        saveDismissals();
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
        int[] titles = {R.string.all, R.string.videos, R.string.audio, R.string.photos};
        for (int i = 0; i < titles.length; i++) {
            int index = i;
            Button tab = ui.button(getString(titles[i]), () -> {
                filter = index;
                highlight(tabs);
                filterLibrary();
            });
            tab.setPaddingRelative(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
            ui.flex(tabs, tab);
        }
        highlight(tabs);
        ui.add(page, tabs, 8);
        LinearLayout emptyState = empty(page, R.string.empty, R.drawable.ic_library);
        libraryList = list(page, new BaseAdapter() {
            @Override public int getCount() { return matches.size(); }
            @Override public LibraryIndex.Entry getItem(int position) { return matches.get(position); }
            @Override public long getItemId(int position) { return getItem(position).id(); }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return fileRow(getItem(position));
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
            button.setTextColor(i == filter ? ui.ink : ui.muted);
            button.setTypeface(i == filter ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            button.setBackground(ui.ripple(i == filter ? ui.selection : ui.page, i == filter ? ui.outline : 0, 10));
        }
    }

    private void filterLibrary() {
        int revision = ++searchRevision;
        if (pendingSearch != null) pendingSearch.cancel(true);
        if (librarySearch.isShutdown()) return;
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<LibraryIndex.Entry> rows = savedFiles;
        int type = filter;
        boolean filtered = !query.isEmpty() || filter != 0;
        if (!filtered || rows.size() <= 256) {
            showLibrary(LibraryIndex.filter(rows, query, type), filtered);
            return;
        }
        pendingSearch = librarySearch.submit(() -> {
            List<LibraryIndex.Entry> results = LibraryIndex.filter(rows, query, type);
            runOnUiThread(() -> {
                if (revision == searchRevision && !isDestroyed()) showLibrary(results, true);
            });
        });
    }

    private void showLibrary(List<LibraryIndex.Entry> results, boolean filtered) {
        matches = results;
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

    private LinearLayout fileRow(LibraryIndex.Entry entry) {
        Uri uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, entry.id());
        String name = entry.name();
        boolean audio = entry.audio();
        String size = android.text.format.Formatter.formatShortFileSize(this, entry.bytes());
        String extension = name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
        LinearLayout row = ui.row();
        row.setPadding(0, ui.dp(12), 0, ui.dp(12));
        ImageView preview = ui.mediaIcon(audio, entry.photo());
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
        long added = entry.added();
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
        return new LibraryIndex.Loader(this, MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                "relative_path LIKE ? AND is_pending = 0 AND (mime_type LIKE ? OR mime_type LIKE ? OR mime_type LIKE ?)",
                new String[]{Publication.directory("") + "/%", "video/%", "audio/%", "image/%"},
                "date_added DESC, _id DESC");
    }

    @Override public void onLoadFinished(Loader<Cursor> loader, Cursor data) {
        savedFiles = LibraryIndex.snapshot(data);
        filterLibrary();
        recent.removeAllViews();
        if (savedFiles.isEmpty()) return;
        LinearLayout heading = ui.row();
        ui.flex(heading, ui.text(getString(R.string.recent), 18, ui.ink, true));
        heading.addView(ui.button(getString(R.string.view_all), () -> select(LIBRARY)));
        recent.addView(heading);
        for (int i = 0; i < Math.min(3, savedFiles.size()); i++) recent.addView(fileRow(savedFiles.get(i)));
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
