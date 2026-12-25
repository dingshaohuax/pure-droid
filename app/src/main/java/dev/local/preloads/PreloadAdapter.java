package dev.local.preloads;

import static dev.local.preloads.Ui.*;

import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class PreloadAdapter extends BaseAdapter {
    private final Ui ui;
    private final PackageManager pm;
    private final ExecutorService icons = Executors.newSingleThreadExecutor();
    private final LruCache<String, Drawable.ConstantState> cache = new LruCache<>(60);
    final List<Entry> rows = new ArrayList<>();

    PreloadAdapter(Ui ui) {
        this.ui = ui;
        pm = ui.activity.getPackageManager();
    }

    void close() { icons.shutdownNow(); }
    @Override public int getCount() { return rows.size(); }
    @Override public Entry getItem(int n) { return rows.get(n); }
    @Override public long getItemId(int n) { return n; }

    void loadIcon(ImageView icon, Entry entry) {
        String key = entry.pkg + "/" + entry.versionCode;
        icon.setTag(key);
        Drawable.ConstantState state = cache.get(key);
        if (state != null) {
            icon.setImageDrawable(state.newDrawable());
            return;
        }
        icon.setImageDrawable(pm.getDefaultActivityIcon());
        icons.execute(() -> {
            try {
                Drawable drawable = entry.info.loadIcon(pm);
                if (drawable.getConstantState() != null) cache.put(key, drawable.getConstantState());
                ui.activity.runOnUiThread(() -> {
                    if (!ui.activity.isDestroyed() && key.equals(icon.getTag())) icon.setImageDrawable(drawable);
                });
            } catch (RuntimeException missingIcon) {
                // Removed packages sometimes lack resources.
            }
        });
    }

    @Override public View getView(int n, View convert, ViewGroup parent) {
        Row row = convert == null ? new Row() : (Row) convert.getTag();
        Entry e = getItem(n);
        row.name.setText(e.name);
        row.pkg.setText(e.pkg);
        row.badge.setVisibility(e.installed && !e.info.enabled ? View.VISIBLE : View.GONE);
        loadIcon(row.icon, e);
        Advice.Level level = e.advice.level;
        row.action.setText(e.installed ? level.label : "恢复");
        row.action.setTextColor(e.installed ? level.ink : BRAND);
        row.action.setBackground(ui.shape(e.installed ? level.fill : MINT, 10));
        return row.root;
    }

    private final class Row {
        final LinearLayout root = ui.box(false);
        final ImageView icon = new ImageView(ui.activity);
        final TextView name = ui.line("", 16, INK, true);
        final TextView pkg = ui.line("", 12, MUTED, false);
        final TextView badge = ui.line("已停用", 10, BRAND, false);
        final TextView action = ui.line("", 13, INK, true);

        Row() {
            root.setTag(this);
            ui.pad(root, 18, 12);
            root.setMinimumHeight(ui.dp(76));
            root.setBackground(ui.ripple(PAPER, 0));
            root.addView(icon, ui.dp(44), ui.dp(44));
            LinearLayout body = ui.box(true);
            ui.pad(body, 12, 0);
            root.addView(body, flex(WRAP));
            LinearLayout top = ui.box(false);
            body.addView(top, FULL, WRAP);
            LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(WRAP, WRAP, 1f);
            top.setWeightSum(1f);
            top.addView(name, title);
            ui.pad(badge, 5, 2);
            badge.setBackground(ui.shape(MINT, 5));
            top.addView(badge);
            pkg.setPadding(0, ui.dp(3), 0, 0);
            body.addView(pkg, FULL, WRAP);
            action.setGravity(Gravity.CENTER);
            action.setMinWidth(ui.dp(66));
            action.setMinHeight(ui.dp(30));
            ui.pad(action, 8, 3);
            root.addView(action);
        }
    }
}
