package com.vydrop.mobile;

import android.app.*;
import android.text.format.Formatter;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Local output controls. Only the explicit format lookup in MainActivity contacts a source. */
final class FormatPicker {
    static String language(String tag) {
        String name = Locale.forLanguageTag(tag.replace('_','-')).getDisplayName();
        return name.isEmpty() ? tag : name;
    }

    static String summary(Activity app, DownloadSpec spec, String preset) {
        List<String> parts = new ArrayList<>();
        parts.add(spec.resolution() == 0 ? preset : spec.resolution() + "p");
        if (!spec.language().isEmpty()) parts.add(language(spec.language()));
        if (spec.bitrate() > 0) parts.add(spec.bitrate() + " kbps");
        if (!spec.subtitles().isEmpty()) parts.add("MKV · " + language(spec.subtitles()));
        if (spec.endMs() > 0) parts.add(ClipPicker.format(spec.startMs()) + " – " + ClipPicker.format(spec.endMs()));
        return String.join(" · ", parts);
    }

    static AlertDialog show(Activity app, Views ui, AvailableFormats formats, DownloadOption option,
                            DownloadSpec previous, Consumer<DownloadSpec> apply) {
        boolean sound = option.audio != null;
        List<AvailableFormats.Choice> choices = formats == null ? Collections.emptyList() : formats.choices(option);
        if (formats != null && choices.isEmpty()) {
            Toast.makeText(app, R.string.inspect_error, Toast.LENGTH_LONG).show();
            return null;
        }
        ScrollView scroll = new ScrollView(app);
        LinearLayout fields = ui.column();
        fields.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(16));
        scroll.addView(fields);
        List<String> options = new ArrayList<>();
        int selected = 0;
        for (AvailableFormats.Choice c : choices) {
            if (previous.format().equals(c.id())) selected = options.size();
            String title = c.edge() == 0 ? c.codec() : c.edge() + "p · " + c.codec();
            if (!c.language().isEmpty()) title += " · " + language(c.language());
            if (c.bytes() > 0) title += " · ≈" + Formatter.formatShortFileSize(app, c.bytes());
            options.add(title);
        }
        Spinner streams = null;
        if (!options.isEmpty()) {
            streams = spinner(app, ui, fields, R.string.source_track, options, selected);
            TextView note = ui.text("", 13, ui.muted, false);
            ui.add(fields, note, 0);
            streams.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                    var choice = choices.get(pos);
                    List<String> info = new ArrayList<>();
                    if (choice.bytes()>0) info.add(app.getString(R.string.source_bytes));
                    if (choice.convert()) info.add(app.getString(R.string.conversion_note));
                    note.setText(String.join(" · ", info));
                    note.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);
                }
                @Override public void onNothingSelected(AdapterView<?> p) {}
            });
        }
        final Spinner stream = streams;
        final Spinner bitrate, captions;
        CheckBox cover = new CheckBox(app);
        List<Integer> rates = Arrays.asList(0,96,128,192,256,320);
        if (sound) {
            List<String> rateNames = new ArrayList<>();
            for (int rate : rates) rateNames.add(rate == 0 ? app.getString(R.string.audio_default_rate) : rate+" kbps");
            bitrate = spinner(app,ui,fields,R.string.audio_output_rate,rateNames,rates.indexOf(previous.bitrate()));
            cover.setChecked(previous.cover());
            cover.setText(R.string.audio_image);
            cover.setTextColor(ui.ink);
            cover.setMinHeight(ui.dp(48));
            if (formats != null) ui.add(fields,cover,8);
            captions = null;
        } else {
            bitrate = null;
            List<String> labels = new ArrayList<>(Arrays.asList(app.getString(R.string.cap_none)));
            int active = 0;
            for (var c : formats.captions) {
                if (c.code().equals(previous.subtitles()) && c.automatic() == previous.automatic()) active = labels.size();
                labels.add(language(c.code()) + (c.automatic() ? " · " + app.getString(R.string.cap_auto) : ""));
            }
            captions = labels.size() == 1 || previous.endMs() > 0 ? null : spinner(app,ui,fields,R.string.caption_track,labels,active);
            if (previous.endMs() > 0) ui.add(fields, ui.text(app.getString(R.string.clip_no_subs),14,ui.muted,false),8);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(app)
                .setTitle(sound ? R.string.audio_options : R.string.inspect_formats).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.choose_format, (d,w) -> {
                    var track = stream == null ? null : choices.get(stream.getSelectedItemPosition());
                    int sub = captions == null ? 0 : captions.getSelectedItemPosition();
                    var caption = sub == 0 ? null : formats.captions.get(sub-1);
                    apply.accept(new DownloadSpec(previous.folder(), track == null ? "" : track.id(),
                            track == null ? 0 : track.edge(), track == null ? "" : track.language(),
                            bitrate == null ? 0 : rates.get(bitrate.getSelectedItemPosition()),
                            caption == null ? "" : caption.code(), caption != null && caption.automatic(),
                            !sound || cover.isChecked(), previous.startMs(), previous.endMs()));
                });
        if (!previous.equals(DownloadSpec.DEFAULT.withFolder(previous.folder())))
            builder.setNeutralButton(R.string.profile_clear, (d,w) -> apply.accept(DownloadSpec.DEFAULT.withFolder(previous.folder())));
        return builder.show();
    }

    static Spinner spinner(Activity app, Views ui, LinearLayout parent, int heading, List<String> items, int selected) {
        ui.add(parent, ui.text(app.getString(heading), 14, ui.ink, true),12);
        Spinner control = new Spinner(app, Spinner.MODE_DIALOG);
        control.setPromptId(heading);
        control.setContentDescription(app.getString(heading));
        control.setMinimumHeight(ui.dp(48));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(app,android.R.layout.simple_spinner_item,items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        control.setAdapter(adapter);
        control.setSelection(Math.max(0,selected));
        ui.add(parent,control,4);
        return control;
    }
}
