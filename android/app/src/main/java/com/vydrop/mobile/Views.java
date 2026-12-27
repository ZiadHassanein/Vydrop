package com.vydrop.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Views {
    private final Activity activity;
    final int ink, muted, accent, page, surface, outline, line, selection, navigation, action, success, tonal, onAction;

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
        tonal = activity.getColor(R.color.tonal);
        onAction = activity.getColor(R.color.on_action);
    }

    int dp(int size) { return Math.round(size * activity.getResources().getDisplayMetrics().density); }

    boolean compactHeight() { return activity.getResources().getConfiguration().screenHeightDp < 480; }

    boolean largeText() { return activity.getResources().getConfiguration().fontScale > 1.3f; }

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
        if (bold) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    TextView heading(int title) {
        TextView label = text(activity.getString(title), compactHeight() ? 22 : 24, ink, true);
        label.setPadding(0, dp(compactHeight() ? 0 : 8), 0, dp(4));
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

    Drawable navigationIcon(int icon, boolean selected) {
        GradientDrawable indicator = box(selected ? selection : navigation, 0, 18);
        indicator.setSize(dp(56), dp(32));
        LayerDrawable badge = new LayerDrawable(new Drawable[]{indicator, icon(icon, selected ? ink : muted)});
        badge.setLayerGravity(1, Gravity.CENTER);
        badge.setLayerSize(1, dp(24), dp(24));
        return badge;
    }

    // Center the label and its leading icon as one unit, including in RTL layouts.
    private static final class ActionButton extends Button {
        ActionButton(Activity activity) { super(activity, null, android.R.attr.borderlessButtonStyle); }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            Drawable[] icons = getCompoundDrawablesRelative();
            if (icons[0] == null || getLayout() == null) return;
            float widest = 0;
            for (int i = 0; i < getLineCount(); i++) widest = Math.max(widest, getLayout().getLineWidth(i));
            int gap = Math.max(0, Math.round((getWidth() - getCompoundPaddingLeft()
                    - getCompoundPaddingRight() - widest) / 2f));
            Drawable leading = icons[0];
            int x = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -gap : gap;
            leading.setBounds(x, 0, x + leading.getIntrinsicWidth(), leading.getIntrinsicHeight());
        }
    }

    Button button(String text, Runnable action) {
        Button button = new ActionButton(activity);
        button.setAllCaps(false);
        button.setText(text);
        button.setLetterSpacing(0);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setTextColor(ink);
        button.setTextSize(14);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    Button primary(int title, Runnable click) {
        Button b = button(activity.getString(title), click);
        b.setTextColor(onAction);
        b.setTextSize(16);
        b.setMinHeight(dp(52));
        b.setBackground(ripple(action, 0, 12));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(R.drawable.ic_download, onAction), null, null, null);
        b.setCompoundDrawablePadding(dp(10));
        return b;
    }

    ImageButton iconButton(int resource, int label, Runnable click) {
        ImageButton button = new ImageButton(activity, null, android.R.attr.borderlessButtonStyle);
        button.setImageDrawable(icon(resource, muted));
        button.setContentDescription(activity.getString(label));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        if (click != null) button.setOnClickListener(v -> click.run());
        return button;
    }

    GradientDrawable box(int fill, int stroke) {
        return box(fill, stroke, 14);
    }

    private GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    RippleDrawable ripple(int fill) {
        return ripple(fill, 0, 14);
    }

    RippleDrawable ripple(int fill, int stroke, int radius) {
        return new RippleDrawable(ColorStateList.valueOf((ink & 0x00ffffff) | 0x24000000),
                box(fill, stroke, radius), box(0xffffffff, 0, radius));
    }

    Button choice(String label, boolean selected, int iconId, Runnable action) {
        Button b = button(label, action);
        int color = selected ? ink : muted;
        b.setSelected(selected);
        b.setTextColor(color);
        b.setBackground(ripple(selected ? surface : tonal, selected ? outline : 0, 10));
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        b.setMinHeight(dp(48));
        if (iconId != 0 && !largeText()) {
            b.setTextSize(16);
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(iconId, selected ? accent : color), null, null, null);
        } else if (selected && !largeText()) {
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(R.drawable.ic_check, color), null, null, null);
        }
        if (largeText() && selected) b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setCompoundDrawablePadding(dp(5));
        return b;
    }

    ImageView mediaIcon(boolean audio) {
        return mediaIcon(audio, false);
    }

    ImageView mediaIcon(boolean audio, boolean photo) {
        ImageView icon = image(photo ? R.drawable.ic_photo : audio ? R.drawable.ic_audio : R.drawable.ic_video, ink);
        icon.setBackground(box(tonal, 0));
        icon.setPadding(dp(10), dp(10), dp(10), dp(10));
        return icon;
    }

    void separate(LinearLayout parent) {
        View lineView = new View(activity);
        lineView.setBackgroundColor(line);
        parent.addView(lineView, -1, dp(1));
    }

    EditText input(int hint) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setTextSize(16);
        field.setHintTextColor(muted);
        field.setTextColor(ink);
        field.setPaddingRelative(dp(12), dp(12), dp(8), dp(12));
        field.setMinHeight(dp(56));
        field.setBackground(null);
        return field;
    }

    LinearLayout field(EditText field) {
        LinearLayout row = row();
        row.setPaddingRelative(0, dp(2), dp(4), dp(2));
        row.setBackground(box(surface, outline));
        field.setOnFocusChangeListener((v, focused) -> row.setBackground(box(surface, focused ? accent : outline)));
        flex(row, field);
        return row;
    }
}
