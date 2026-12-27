package com.vydrop.mobile;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** A single local cut, chosen by time or by an explicitly requested source chapter. */
final class ClipPicker {
    private static final int MAX_MS = 24 * 60 * 60 * 1000;
    record Chapter(int start, int end, String title) {}

    static int parse(String value) {
        StringBuilder digits = new StringBuilder();
        for (char c : value.trim().toCharArray()) {
            int digit = Character.digit(c, 10);
            if (digit >= 0) digits.append(digit);
            else if (c == '.' || c == ',' || c == '٫') digits.append('.');
            else if (c == ':') digits.append(c);
            else throw new IllegalArgumentException();
        }
        String[] fragments = digits.toString().split("\\.", -1);
        if (fragments.length > 2 || fragments.length == 2 && !fragments[1].matches("[0-9]{1,3}"))
            throw new IllegalArgumentException();
        String[] fields = fragments[0].split(":", -1);
        if (fields.length > 3) throw new IllegalArgumentException();
        int seconds = 0;
        for (int i = 0; i < fields.length; i++) {
            if (!fields[i].matches("[0-9]{1,5}")) throw new IllegalArgumentException();
            int number = Integer.parseInt(fields[i]);
            if (i != 0 && number >= 60) throw new IllegalArgumentException();
            seconds = seconds * 60 + number;
            if (seconds > MAX_MS / 1000) throw new IllegalArgumentException();
        }
        int ms = seconds * 1000;
        if (fragments.length == 2) ms += Integer.parseInt((fragments[1]+"000").substring(0,3));
        if (ms > MAX_MS) throw new IllegalArgumentException();
        return ms;
    }

    static String format(int ms) {
        String base = String.format(Locale.ROOT, "%02d:%02d:%02d", ms/3600000, ms/60000%60, ms/1000%60);
        return ms % 1000 == 0 ? base : base + String.format(Locale.ROOT,".%03d",ms%1000);
    }

    private static int toMillis(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0 || seconds > MAX_MS / 1000) return -1;
        return (int)Math.round(seconds * 1000);
    }

    static List<Chapter> chapters(JSONObject source) {
        List<Chapter> list = new ArrayList<>();
        JSONArray items = source.optJSONArray("chapters");
        int duration = toMillis(source.optDouble("duration", -1));
        if (items == null) return list;
        for (int i=0; i<items.length() && list.size()<250; i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            int start = toMillis(item.optDouble("start_time", -1));
            int end = toMillis(item.optDouble("end_time", -1));
            if (!item.has("end_time") || item.isNull("end_time")) {
                JSONObject next = items.optJSONObject(i+1);
                end = next == null ? duration : toMillis(next.optDouble("start_time", -1));
            }
            if (start < 0 || end <= start || duration > 0 && end > duration) continue;
            String name = item.optString("title","").replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
            if (name.length() > 90) name = name.substring(0,90) + "…";
            list.add(new Chapter(start,end,name));
        }
        return list;
    }

    static AlertDialog show(MainActivity app, Views ui, String url, DownloadSpec spec, Consumer<DownloadSpec> apply) {
        if (!spec.subtitles().isEmpty()) {
            return new AlertDialog.Builder(app).setTitle(R.string.clip_title).setMessage(R.string.clip_subtitle_conflict)
                    .setPositiveButton(android.R.string.ok,null).show();
        }
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(20),ui.dp(8),ui.dp(20),ui.dp(8));
        ScrollView scroll = new ScrollView(app);
        scroll.addView(fields);
        ui.add(fields,ui.text(app.getString(R.string.clip_hint),14,ui.muted,false),0);
        EditText start = timeField(app, ui, fields, R.string.clip_start, format(spec.startMs()));
        EditText end = timeField(app, ui, fields, R.string.clip_end, spec.endMs() == 0 ? "" : format(spec.endMs()));
        Button lookup = ui.button(app.getString(R.string.clip_chapters), () -> {});
        lookup.setTextColor(ui.accent);
        if (DirectTransfer.original(url) == null) ui.add(fields,lookup,8);
        int[] duration = {-1};
        Thread[] task = {null};
        AlertDialog[] chapterList = {null};
        AlertDialog.Builder builder = new AlertDialog.Builder(app).setTitle(R.string.clip_title)
                .setView(scroll).setPositiveButton(R.string.clip_use,null)
                .setNegativeButton(android.R.string.cancel,null);
        if (spec.endMs() > 0)
            builder.setNeutralButton(R.string.clip_reset,(d,w) -> apply.accept(spec.withClip(0,0)));
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int from, to;
            try { from = parse(start.getText().toString()); }
            catch (IllegalArgumentException invalid) { start.setError(app.getString(R.string.clip_time_error)); return; }
            try { to = parse(end.getText().toString()); }
            catch (IllegalArgumentException invalid) { end.setError(app.getString(R.string.clip_time_error)); return; }
            if (to <= from || duration[0] > 0 && to > duration[0]) {
                end.setError(app.getString(R.string.clip_range_error));
                return;
            }
            apply.accept(spec.withClip(from,to));
            dialog.dismiss();
        });
        lookup.setOnClickListener(v -> {
            if (task[0] != null) return;
            lookup.setEnabled(false);
            lookup.setText(R.string.clip_checking);
            Thread worker = new Thread(() -> {
                JSONObject source;
                try { source = MediaInspector.run(app.getApplicationContext(),url,false); }
                catch (Exception failure) { source = null; }
                if (Thread.currentThread().isInterrupted()) return;
                List<Chapter> options = source == null ? Collections.emptyList() : chapters(source);
                int length = source == null ? -1 : toMillis(source.optDouble("duration", -1));
                boolean failed = source == null;
                app.runOnUiThread(() -> {
                    if (!dialog.isShowing() || app.isDestroyed() || app.isFinishing()) return;
                    task[0] = null;
                    duration[0] = length;
                    lookup.setText(R.string.clip_chapters);
                    lookup.setEnabled(true);
                    if (options.isEmpty()) {
                        Toast.makeText(app, failed ? R.string.clip_lookup_failed : R.string.clip_none, Toast.LENGTH_LONG).show();
                        return;
                    }
                    String[] labels = new String[options.size()];
                    for (int i=0; i<labels.length; i++) {
                        Chapter c = options.get(i);
                        labels[i] = (c.title().isEmpty() ? "" : c.title()+"\n") +
                                format(c.start()) + " – " + format(c.end());
                    }
                    chapterList[0] = new AlertDialog.Builder(app).setTitle(R.string.clip_chapters)
                            .setItems(labels,(d,index) -> {
                                Chapter c = options.get(index);
                                start.setText(format(c.start()));
                                end.setText(format(c.end()));
                            }).setNegativeButton(android.R.string.cancel,null).show();
                });
            },"vydrop-chapters");
            task[0] = worker;
            worker.start();
        });
        dialog.setOnDismissListener(d -> {
            if (task[0] != null) task[0].interrupt();
            if (chapterList[0] != null) chapterList[0].dismiss();
        });
        return dialog;
    }

    private static EditText timeField(MainActivity app, Views ui, LinearLayout parent, int label, String time) {
        EditText input = ui.input(R.string.clip_example);
        input.setId(View.generateViewId());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setText(time);
        input.setSelectAllOnFocus(true);
        TextView title = ui.text(app.getString(label),14,ui.ink,true);
        title.setLabelFor(input.getId());
        ui.add(parent,title,10);
        ui.add(parent,ui.field(input),4);
        return input;
    }
}
