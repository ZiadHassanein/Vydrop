package com.vydrop.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.LoaderManager;
import android.content.*;
import android.database.Cursor;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.*;
import java.util.*;

public final class MainActivity extends Activity implements LoaderManager.LoaderCallbacks<Cursor> {
    private static final int INK = 0xff231f25, MUTED = 0xff655d64, RED = 0xffac2544;
    private LinearLayout page, rows;
    private EditText input;
    private WorkManager work;
    private LiveData<List<WorkInfo>> jobs;
    private Cursor savedFiles;
    private final Observer<List<WorkInfo>> observer = this::render;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        work = WorkManager.getInstance(this);
        buildPage();
        jobs = work.getWorkInfosByTagLiveData(VideoWorker.TAG);
        getLoaderManager().initLoader(0, null, this);
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0)
            receive(getIntent());
    }
    @Override protected void onStart() { super.onStart(); jobs.observeForever(observer); }
    @Override protected void onStop() { jobs.removeObserver(observer); super.onStop(); }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); receive(intent); }

    private void receive(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction()) || !"text/plain".equals(intent.getType())) return;
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null && intent.getClipData() != null && intent.getClipData().getItemCount() == 1)
            text = intent.getClipData().getItemAt(0).getText();
        setIntent(new Intent(this, MainActivity.class));
        startDownload(text);
    }
    private void startDownload(CharSequence text) {
        String url = ShareLink.parse(text);
        if (url == null) { input.setError(getString(R.string.invalid)); return; }
        // A second delivery while the first is active attaches to the same download.
        String uniqueName = UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(VideoWorker.class)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(new Data.Builder().putString("url", url).build())
                .addTag(VideoWorker.TAG).addTag("site=" + Uri.parse(url).getHost())
                .addTag("time=" + System.currentTimeMillis()).build();
        work.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request);
        input.setText("");
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !getPreferences(0).getBoolean("asked", false)) {
            getPreferences(0).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void buildPage() {
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(18), dp(20), dp(24));
        scroll.addView(page);
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 35) scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            scroll.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.vydrop);
        brand.addView(logo, dp(34), dp(34)); brand.addView(label("Vydrop", 23, INK, true));
        page.addView(brand);
        input = new EditText(this);
        input.setSingleLine(true); input.setId(android.R.id.input);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setTextSize(16); input.setHint(R.string.hint);
        input.setPadding(dp(14), 0, dp(14), 0);
        input.setBackground(box(0xffffffff, 0xffc9c2c6));
        add(page, input, 52, 24);
        Button download = button(getString(R.string.download), () -> startDownload(input.getText()));
        download.setBackground(box(RED, RED)); download.setTextColor(0xffffffff);
        add(page, download, 48, 8);
        add(page, label(getString(R.string.downloads), 22, INK, true), -2, 30);
        rows = new LinearLayout(this); rows.setOrientation(LinearLayout.VERTICAL); page.addView(rows);
        page.setFocusableInTouchMode(true); page.requestFocus();
    }

    @Override public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        String[] columns = { MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME };
        return new CursorLoader(this, MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                "relative_path = ? AND is_pending = 0 AND mime_type LIKE ?",
                new String[]{ Environment.DIRECTORY_DOWNLOADS + "/Vydrop/", "video/%" }, "date_added DESC, _id DESC");
    }

    @Override public void onLoadFinished(Loader<Cursor> loader, Cursor data) {
        savedFiles = data;
        render(jobs.getValue());
    }

    @Override public void onLoaderReset(Loader<Cursor> loader) {
        savedFiles = null;
        render(jobs.getValue());
    }

    private LinearLayout downloadCard(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(16),dp(12),dp(16),dp(12));
        card.setBackground(box(0xffffffff, 0xffe1dce0)); add(rows, card, -2, 10);
        card.addView(label(title, 16, INK, true));
        return card;
    }

    private void render(List<WorkInfo> values) {
        rows.removeAllViews();
        List<WorkInfo> sorted = values == null ? new ArrayList<>() : new ArrayList<>(values);
        sorted.sort(Comparator.comparing((WorkInfo w) -> tag(w, "time=")).reversed());
        for (WorkInfo info : sorted) {
            if (info.getState() == WorkInfo.State.SUCCEEDED) continue;
            Data out = info.getOutputData();
            String title = out.getString("title");
            LinearLayout card = downloadCard(title == null ? tag(info, "site=") : title);
            WorkInfo.State state = info.getState();
            int status = switch(state) {
                case RUNNING -> R.string.working;
                case FAILED -> R.string.failed;
                case CANCELLED -> R.string.stopped;
                default -> R.string.queued;
            };
            String detail = getString(status);
            int pct = info.getProgress().getInt("percent", -1);
            if (state == WorkInfo.State.RUNNING && pct >= 0) detail += " · " + pct + "%";
            if (state == WorkInfo.State.FAILED && out.getString("error") != null) detail += "\n" + out.getString("error");
            add(card, label(detail, 14, MUTED, false), -2, 4);
            Button action = null;
            if (!state.isFinished()) action = button(getString(R.string.cancel), () -> sendBroadcast(CancelDownload.intent(this, info.getId())));
            if (state == WorkInfo.State.FAILED && out.getString("url") != null) action = button(getString(R.string.retry), () -> startDownload(out.getString("url")));
            if (action != null) card.addView(action, -2, dp(48));
        }
        if (savedFiles != null && savedFiles.moveToFirst()) {
            do {
                Uri uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, savedFiles.getLong(0));
                LinearLayout card = downloadCard(savedFiles.getString(1));
                add(card, label(getString(R.string.saved), 14, MUTED, false), -2, 4);
                card.addView(button(getString(R.string.open), () -> open(uri)), -2, dp(48));
            } while (savedFiles.moveToNext());
        }
        if (rows.getChildCount() == 0) add(rows, label(getString(R.string.empty), 16, MUTED, false), -2, 12);
    }
    private void open(Uri uri) {
        try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, getContentResolver().getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (ActivityNotFoundException | SecurityException ex) { Toast.makeText(this, R.string.unavailable, Toast.LENGTH_LONG).show(); }
    }
    private static String tag(WorkInfo info, String prefix) {
        for (String tag : info.getTags()) if (tag.startsWith(prefix)) return tag.substring(prefix.length());
        return "";
    }
    private void add(LinearLayout parent, View child, int height, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height < 0 ? height : dp(height));
        p.topMargin = dp(top); parent.addView(child,p);
    }
    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
    private TextView label(String text, int size, int color, boolean bold) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }
    private Button button(String text, Runnable action) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text); b.setAllCaps(false); b.setTextColor(RED); b.setOnClickListener(v -> action.run()); return b;
    }
    private GradientDrawable box(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(12)); d.setStroke(dp(1), stroke); return d;
    }
}
