package com.vydrop.mobile;

import android.app.*;
import android.view.*;
import android.widget.*;
import android.text.TextUtils;
import java.util.*;
import java.util.function.Consumer;

/** Bounded multi-selection with one common preset and optional row overrides. */
final class BatchPicker extends BaseAdapter {
    private final Activity app;
    private final Views ui;
    private final List<BatchDraft.Source> sources;
    private final DownloadOption[] choices;
    private final boolean[] checked;
    private final Button common;
    private AlertDialog dialog, chooser;
    private int count;

    private BatchPicker(Activity app, Views ui, List<BatchDraft.Source> sources, DownloadOption option) {
        this.app = app;
        this.ui = ui;
        this.sources = sources;
        choices = new DownloadOption[sources.size()];
        checked = new boolean[sources.size()];
        count = Math.min(sources.size(), BatchDraft.MAX_SELECTED);
        Arrays.fill(checked, 0, count, true);
        common = ui.button("", () -> choose(-1));
        common.setTextColor(ui.accent);
        common.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        common.setBackground(ui.ripple(ui.tonal));
        applyAll(option);
    }

    static AlertDialog show(Activity app, Views ui, List<BatchDraft.Source> sources, DownloadOption option,
                            boolean playlist, Consumer<List<BatchDraft.Job>> confirmed) {
        BatchPicker picker = new BatchPicker(app, ui, sources, option);
        LinearLayout header = ui.column();
        header.setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(6));
        header.addView(ui.heading(playlist ? R.string.choose_playlist : R.string.review_links));
        ui.add(header, ui.text(app.getString(playlist ? R.string.playlist_limit : R.string.batch_limit),
                13, ui.muted, false), 4);
        ui.add(header, picker.common, 8);
        picker.dialog = new AlertDialog.Builder(app).setCustomTitle(header).setAdapter(picker, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.clear_selection, null)
                .setPositiveButton(R.string.download, (d,w) -> {
                    List<BatchDraft.Job> jobs = new ArrayList<>();
                    for (int i = 0; i < picker.getCount(); i++) if (picker.checked[i])
                        jobs.add(new BatchDraft.Job(sources.get(i).url(), picker.choices[i]));
                    if (!jobs.isEmpty()) confirmed.accept(jobs);
                }).show();
        picker.dialog.setOnDismissListener(d -> {
            if (picker.chooser != null) picker.chooser.dismiss();
        });
        picker.dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            picker.count = 0;
            Arrays.fill(picker.checked, false);
            picker.updateCount();
            picker.notifyDataSetChanged();
        });
        picker.updateCount();
        return picker.dialog;
    }

    private void updateCount() {
        Button button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        button.setText(app.getString(R.string.batch_count, count));
        button.setEnabled(count > 0);
    }

    private void applyAll(DownloadOption option) {
        common.setText(app.getString(R.string.common_format, app.getString(option.label)));
        for (int i = 0; i < choices.length; i++) choices[i] = BatchDraft.choice(sources.get(i), option);
        notifyDataSetChanged();
    }

    private void choose(int position) {
        DownloadOption source = position < 0 ? null : DirectTransfer.original(sources.get(position).url());
        List<DownloadOption> formats = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (DownloadOption option : DownloadOption.values()) {
            if (option == DownloadOption.PHOTO) continue;
            if (source != null && option.audio == null && (source.audio != null || option.height > 0)) continue;
            formats.add(option);
            names.add(app.getString(option.labelFor(source == DownloadOption.QUICK)));
        }
        chooser = new AlertDialog.Builder(app).setTitle(position < 0 ? R.string.all_formats : R.string.item_format)
                .setItems(names.toArray(new String[0]), (d,index) -> {
                    DownloadOption selected = formats.get(index);
                    if (position < 0) applyAll(selected);
                    else {
                        choices[position] = selected;
                        notifyDataSetChanged();
                    }
                }).show();
    }

    @Override public int getCount() { return sources.size(); }
    @Override public BatchDraft.Source getItem(int i) { return sources.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override public View getView(int position, View old, ViewGroup parent) {
        BatchDraft.Source source = sources.get(position);
        LinearLayout row = ui.column();
        row.setPadding(ui.dp(12),ui.dp(4),ui.dp(12),ui.dp(4));
        CheckBox selected = new CheckBox(app);
        selected.setText((position + 1) + " · " + source.title());
        selected.setTextColor(ui.ink);
        selected.setMinHeight(ui.dp(48));
        selected.setMaxLines(2);
        selected.setEllipsize(TextUtils.TruncateAt.END);
        selected.setChecked(checked[position]);
        selected.setOnClickListener(v -> {
            if (selected.isChecked() && count >= BatchDraft.MAX_SELECTED) {
                selected.setChecked(false);
                Toast.makeText(app, R.string.batch_limit, Toast.LENGTH_SHORT).show();
                return;
            }
            checked[position] = selected.isChecked();
            count += checked[position] ? 1 : -1;
            updateCount();
        });
        selected.setOnLongClickListener(v -> {
            chooser = new AlertDialog.Builder(app).setMessage(source.url())
                    .setPositiveButton(android.R.string.ok, null).show();
            return true;
        });
        ui.add(row, selected, 0);
        String label = app.getString(choices[position].labelFor(DirectTransfer.original(source.url()) == DownloadOption.QUICK));
        Button control = ui.button(label, () -> choose(position));
        control.setContentDescription(source.title() + ", " + app.getString(R.string.item_format) + ", " + label);
        control.setTextColor(ui.accent);
        control.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        control.setPaddingRelative(ui.dp(36), 0, ui.dp(8), 0);
        control.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, ui.icon(R.drawable.ic_expand, ui.muted), null);
        ui.add(row, control, 0);
        return row;
    }
}
