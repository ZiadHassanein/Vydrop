package com.vydrop.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.text.LineBreaker;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class ContactDialog {
    private final Activity activity;
    private final Views ui;
    private AlertDialog dialog;

    ContactDialog(Activity activity, Views ui) {
        this.activity = activity;
        this.ui = ui;
    }

    void show() {
        if (dialog != null && dialog.isShowing()) return;
        ScrollView scroll = new ScrollView(activity);
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(4));
        scroll.addView(list);
        group(list, R.string.contact_email);
        for (String email : new String[]{"ziadmuhammed501@gmail.com", "heba00537@gmail.com"})
            row(list, email, "mailto:" + email);
        group(list, R.string.contact_github);
        for (String handle : new String[]{"ZiadHassanein", "heba00537-web"})
            row(list, "@" + handle, "https://github.com/" + handle);
        group(list, R.string.contact_linkedin);
        for (String profile : new String[]{"ziad-hassanein", "heba-hassan-69b15b350"})
            row(list, "in/" + profile, "https://www.linkedin.com/in/" + profile + "/");
        dialog = new AlertDialog.Builder(activity).setTitle(R.string.contact_us)
                .setView(scroll).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void group(LinearLayout list, int label) {
        if (list.getChildCount() > 0) ui.separate(list);
        TextView heading = ui.text(activity.getString(label), 14, ui.accent, true);
        heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(ui.dp(12), 0, ui.dp(12), 0);
        heading.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        ui.add(list, heading, 12);
    }

    private void row(LinearLayout list, String label, String destination) {
        Button button = ui.button(label, () -> open(Uri.parse(destination)));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setTextDirection(View.TEXT_DIRECTION_LTR);
        button.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        button.setTextColor(ui.ink);
        button.setSingleLine(false);
        button.setEllipsize(null);
        button.setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE);
        button.setBackground(ui.ripple(android.graphics.Color.TRANSPARENT));
        if (!ui.largeText()) {
            button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                    ui.icon(R.drawable.ic_external, ui.muted), null);
            button.setCompoundDrawablePadding(ui.dp(6));
        }
        ui.add(list, button, 0);
    }

    private void open(Uri destination) {
        dismiss();
        boolean email = "mailto".equals(destination.getScheme());
        Intent intent = new Intent(email ? Intent.ACTION_SENDTO : Intent.ACTION_VIEW, destination);
        if (!email) intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            String value = email ? destination.getSchemeSpecificPart() : destination.toString();
            dialog = new AlertDialog.Builder(activity).setTitle(R.string.contact_us)
                    .setMessage(activity.getString(R.string.contact_unavailable) + "\n\n" + value)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.contact_copy, (d, which) -> activity
                            .getSystemService(ClipboardManager.class).setPrimaryClip(
                                    ClipData.newPlainText(activity.getString(R.string.contact_us), value)))
                    .show();
        }
    }

    void dismiss() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }
}
