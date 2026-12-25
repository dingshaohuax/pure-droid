package dev.local.preloads;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class Ui {
    static final int FULL = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int INK = 0xff172724, MUTED = 0xff61706c, BRAND = 0xff0b7562;
    static final int SOFT = 0xffeff3f2, MINT = 0xffe0f3ed, RED = 0xffb82d2b;
    static final int PAPER = 0xfffafbfa, LINE = 0xffe5eae8;
    final Activity activity;

    Ui(Activity activity) { this.activity = activity; }

    int dp(int n) {
        return Math.round(n * activity.getResources().getDisplayMetrics().density);
    }

    LinearLayout box(boolean vertical) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    void pad(View view, int x, int y) {
        view.setPadding(dp(x), dp(y), dp(x), dp(y));
    }

    static LinearLayout.LayoutParams flex(int height) {
        return new LinearLayout.LayoutParams(0, height, 1f);
    }

    TextView label(String value, int size, int color, boolean medium) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (medium) text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setGravity(Gravity.CENTER_VERTICAL);
        return text;
    }

    TextView line(String value, int size, int color, boolean medium) {
        TextView text = label(value, size, color, medium);
        text.setSingleLine();
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    GradientDrawable shape(int color, int corner) {
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(color);
        pill.setCornerRadius(dp(corner));
        return pill;
    }

    Drawable ripple(int color, int corner) {
        return new RippleDrawable(ColorStateList.valueOf(0x240b7562),
                shape(color, corner), shape(0xffffffff, corner));
    }

    ImageView icon(int resource, int color, String description) {
        ImageView icon = new ImageView(activity);
        icon.setImageResource(resource);
        icon.setColorFilter(color);
        icon.setContentDescription(description);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return icon;
    }

    TextView button(String title, int color, int background, View.OnClickListener click) {
        TextView button = line(title, 15, color, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(ripple(background, 14));
        button.setMinHeight(dp(48));
        pad(button, 12, 5);
        button.setOnClickListener(click);
        button.setFocusable(true);
        return button;
    }

    Dialog sheet(LinearLayout body) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(activity);
        scroll.setClipToOutline(true);
        scroll.setBackground(shape(0xffffffff, 24));
        body.setPadding(dp(22), dp(20), dp(22), dp(22));
        scroll.addView(body);
        dialog.setContentView(scroll);
        Window window = dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        window.setDimAmount(0.35f);
        window.setLayout(Math.min(dp(520), activity.getResources().getDisplayMetrics().widthPixels - dp(24)), WRAP);
        window.getAttributes().y = dp(12);
        dialog.setCanceledOnTouchOutside(true);
        return dialog;
    }
}
