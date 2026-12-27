package com.vydrop.mobile;

import android.app.AlertDialog;
import android.view.View;
import android.text.InputType;
import android.widget.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Pairing and transfer each require a separate user gesture. Never persist the pairing secret. */
final class PcTransferDialog {
    private final MainActivity app;
    private final Views ui;
    private final String url;
    private final DownloadOption option;
    private final Consumer<AlertDialog> track;
    private final boolean custom;

    PcTransferDialog(MainActivity app, Views ui, String url, DownloadOption option, boolean custom,
                     Consumer<AlertDialog> track) {
        this.app = app;
        this.ui = ui;
        this.url = url;
        this.option = option;
        this.custom = custom;
        this.track = track;
    }

    void pair(String link) {
        LinearLayout content = ui.column();
        int gap = ui.dp(20);
        content.setPadding(gap, gap, gap, 0);
        ui.add(content,ui.text(app.getString(R.string.pc_help),14,ui.ink,false),0);
        EditText editor = new EditText(app);
        editor.setSingleLine();
        editor.setTextDirection(View.TEXT_DIRECTION_LTR);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        editor.setSaveEnabled(false);
        editor.setHint("vydrop://pair…");
        editor.setText(link);
        ui.add(content,editor,8);
        if (custom) ui.add(content,ui.text(app.getString(R.string.pc_custom),14,ui.muted,false),8);
        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(app).setTitle(R.string.pc_pair)
                .setView(scroll).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.pc_next,null).show();
        track.accept(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                PcConnection.Pair target = PcConnection.parse(editor.getText().toString());
                editor.setText("");
                dialog.dismiss();
                connect(target);
            } catch (IllegalArgumentException e) {
                editor.setError(app.getString(R.string.pc_invalid));
            }
        });
    }

    private void connect(PcConnection.Pair target) {
        PcConnection session = new PcConnection(target);
        async(session, R.string.pc_pending, session::connect, name -> {
            boolean[] sent = {false};
            AlertDialog confirm = new AlertDialog.Builder(app).setTitle(R.string.pc_send)
                    .setMessage(app.getString(R.string.pc_confirm,java.net.URI.create(url).getHost(),
                            name + " (" + target.host() + ")",app.getString(option.label)))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(R.string.pc_send,(d,w) -> {
                        sent[0] = true;
                        async(session,R.string.pc_approve,() -> session.send(url,option.name()),
                                ok -> message(ok ? R.string.pc_success : R.string.pc_keep));
                    }).show();
            confirm.setOnDismissListener(d -> { if (!sent[0]) shutdown(session); });
            track.accept(confirm);
        });
    }

    private <T> void async(PcConnection session, int label, Callable<T> task, Consumer<T> success) {
        AlertDialog progress = new AlertDialog.Builder(app).setTitle(label)
                .setNegativeButton(android.R.string.cancel,null).show();
        track.accept(progress);
        boolean[] handedOff = {false};
        progress.setOnDismissListener(d -> { if (!handedOff[0]) shutdown(session); });
        new Thread(() -> {
            T result = null;
            try { result = task.call(); } catch (Exception failure) { session.close(); }
            T value = result;
            app.runOnUiThread(() -> {
                if (!progress.isShowing() || app.isFinishing() || app.isDestroyed()) {
                    shutdown(session);
                    return;
                }
                handedOff[0] = true;
                progress.dismiss();
                if (value == null) message(label == R.string.pc_pending ? R.string.pc_failed : R.string.pc_keep);
                else success.accept(value);
            });
        },"vydrop-pc").start();
    }

    private static void shutdown(PcConnection session) { CompletableFuture.runAsync(session::close); }
    private void message(int text) { Toast.makeText(app,text,Toast.LENGTH_LONG).show(); }
}
