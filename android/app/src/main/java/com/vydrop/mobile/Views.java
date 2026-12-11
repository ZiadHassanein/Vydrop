package com.vydrop.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Views {
    private final Activity activity;
    final int ink, muted, accent, page, surface, outline, line, selection, navigation, action, success;

    Views(Activity activity) {
        this.activity = activity;
        ink = activity.getColor(R.color.ink);
        muted = activity.getColor(R.color.muted);
        accent = activity.getColor(R.color.accent);
        page = activity.getColor(R.color.page);
        surface = activity.getColor(R.color.surface);
        outline = activity.getColor(R.color.outline);
        line = activity.getColor(R.color.line);
        selection = activity.getColor(R.color.selection);
        navigation = activity.getColor(R.color.navigation);
        action = activity.getColor(R.color.action);
        success = activity.getColor(R.color.success);
    }

    int dp(int size) { return Math.round(size * activity.getResources().getDisplayMetrics().density); }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    void flex(LinearLayout row, View child) {
        row.addView(child, new LinearLayout.LayoutParams(0, -2, 1));
    }

    TextView text(CharSequence text, int size, int color, boolean bold) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    TextView heading(int title) {
        TextView label = text(activity.getString(title), 24, ink, true);
        label.setAccessibilityHeading(true);
        return label;
    }

    Drawable icon(int resource, int color) {
        Drawable image = activity.getDrawable(resource).mutate();
        image.setTint(color);
        return image;
    }

    ImageView image(int resource, int color) {
        ImageView view = new ImageView(activity);
        view.setImageDrawable(icon(resource, color));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    Button button(String text, Runnable action) {
        Button button = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        button.setAllCaps(false);
        button.setText(text);
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setTextColor(accent);
        button.setTextSize(14);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    Button primary(int title, Runnable click) {
        Button b = button(activity.getString(title), click);
        b.setTextColor(0xffffffff);
        b.setTextSize(16);
        b.setMinHeight(dp(52));
        b.setBackground(ripple(action));
        return b;
    }

    ImageButton iconButton(int resource, int label, Runnable click) {
        ImageButton button = new ImageButton(activity, null, android.R.attr.borderlessButtonStyle);
        button.setImageDrawable(icon(resource, muted));
        button.setContentDescription(activity.getString(label));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setOnClickListener(v -> click.run());
        return button;
    }

    GradientDrawable box(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(12));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    RippleDrawable ripple(int fill) {
        return new RippleDrawable(ColorStateList.valueOf((ink & 0x00ffffff) | 0x24000000),
                box(fill, 0), box(0xffffffff, 0));
    }

    EditText input(int hint) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setTextSize(16);
        field.setHintTextColor(muted);
        field.setTextColor(ink);
        field.setPaddingRelative(dp(12), dp(12), dp(8), dp(12));
        field.setMinHeight(dp(52));
        field.setBackground(null);
        return field;
    }

    LinearLayout field(EditText field) {
        LinearLayout row = row();
        row.setBackground(box(surface, outline));
        field.setOnFocusChangeListener((v, focused) -> row.setBackground(box(surface, focused ? accent : outline)));
        flex(row, field);
        return row;
    }
}
