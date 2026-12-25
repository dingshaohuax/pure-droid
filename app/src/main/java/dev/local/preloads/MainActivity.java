package dev.local.preloads;

import static dev.local.preloads.Ui.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

public final class MainActivity extends Activity {
    private enum Filter {
        ALL("全部", e -> true),
        LOW(Advice.Level.LOW), OPTIONAL(Advice.Level.OPTIONAL),
        KEEP(Advice.Level.KEEP), HIGH(Advice.Level.HIGH), UNKNOWN(Advice.Level.UNKNOWN),
        LAUNCHER("桌面应用", e -> e.launcher), COMPONENT("无桌面图标", e -> !e.launcher),
        DISABLED("已停用", e -> !e.info.enabled);

        final String label;
        final Predicate<Entry> matches;
        Filter(String label, Predicate<Entry> matches) {
            this.label = label;
            this.matches = matches;
        }
        Filter(Advice.Level level) {
            this(level.label, e -> e.advice.level == level);
        }
    }

    private static final Filter[] FILTERS = Filter.values();
    private static final int SAVE_APK = 100;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private final List<Entry> catalog = new ArrayList<>();
    private final List<TextView> chips = new ArrayList<>();
    private final TextView[] tabs = new TextView[2];
    private final View[] markers = new View[2];
    private Ui ui;
    private EditText search;
    private TextView connection, empty, progress;
    private HorizontalScrollView filterBar;
    private PreloadAdapter adapter;
    private ListView list;
    private Dialog dialog;
    private ApkExport pendingExport;
    private Management.Access access = Management.Access.OFFLINE;
    private int tab, filter;
    private boolean busy;
    private String scanError = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        adapter = new PreloadAdapter(ui);
        LinearLayout root = ui.box(true);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        header(root);
        filters(root);
        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(FULL, 0, 1f));
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (!busy) showDetails(adapter.getItem(position));
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            copyPackage(adapter.getItem(position));
            return true;
        });
        content.addView(list, FULL, FULL);
        empty = ui.label("", 15, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        ui.pad(empty, 24, 12);
        content.addView(empty, FULL, FULL);
        list.setEmptyView(empty);
        progress = ui.label("", 13, BRAND, true);
        progress.setBackgroundColor(MINT);
        progress.setGravity(Gravity.CENTER);
        ui.pad(progress, 12, 8);
        progress.setVisibility(View.GONE);
        root.addView(progress, FULL, WRAP);
        setContentView(root);
        if (state != null) {
            pendingExport = ApkExport.restore(state);
            tab = state.getInt("tab");
            String savedFilter = state.getString("filterName");
            for (Filter option : FILTERS) {
                if (option.name().equals(savedFilter)) filter = option.ordinal();
            }
            search.setText(state.getString("search"));
        }
        render();
    }

    private void header(LinearLayout root) {
        LinearLayout bar = ui.box(false);
        bar.setPadding(ui.dp(18), ui.dp(8), ui.dp(6), ui.dp(6));
        TextView title = ui.line(getString(R.string.app_name), 25, INK, true);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(title, flex(WRAP));
        connection = ui.button("Dhizuku", BRAND, MINT, v -> showConnection());
        connection.setTextSize(12);
        connection.setMinHeight(ui.dp(36));
        connection.setCompoundDrawablePadding(ui.dp(5));
        bar.addView(connection);
        ImageView refresh = ui.icon(R.drawable.ic_refresh, MUTED, "重新扫描");
        refresh.setBackground(ui.ripple(0, 24));
        refresh.setOnClickListener(v -> scan());
        bar.addView(refresh, ui.dp(48), ui.dp(48));
        root.addView(bar, FULL, WRAP);

        LinearLayout input = ui.box(false);
        input.setBackground(ui.shape(SOFT, 14));
        LinearLayout.LayoutParams field = new LinearLayout.LayoutParams(FULL, WRAP);
        field.setMargins(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(5));
        root.addView(input, field);
        ImageView lens = ui.icon(R.drawable.ic_search, MUTED, null);
        input.addView(lens, ui.dp(44), ui.dp(48));
        search = new EditText(this);
        search.setBackground(null);
        ui.pad(search, 0, 4);
        search.setMinHeight(ui.dp(48));
        search.setTextColor(INK);
        search.setHint("搜索应用名称或包名");
        search.setHintTextColor(MUTED);
        search.setTextSize(15);
        search.setSingleLine();
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, id, event) -> { hideKeyboard(); return true; });
        input.addView(search, flex(WRAP));
        ImageView clear = ui.icon(R.drawable.ic_close, MUTED, "清空搜索");
        clear.setVisibility(View.INVISIBLE);
        clear.setOnClickListener(v -> search.setText(""));
        input.addView(clear, ui.dp(44), ui.dp(48));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                render();
                list.setSelection(0);
            }
        });
    }

    private void filters(LinearLayout root) {
        LinearLayout strip = ui.box(false);
        root.addView(strip, FULL, WRAP);
        for (int i = 0; i < 2; i++) {
            int which = i;
            LinearLayout item = ui.box(true);
            item.setGravity(Gravity.CENTER);
            tabs[i] = ui.line("", 15, MUTED, true);
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setMinHeight(ui.dp(46));
            item.addView(tabs[i], FULL, WRAP);
            markers[i] = new View(this);
            markers[i].setBackground(ui.shape(BRAND, 2));
            item.addView(markers[i], ui.dp(44), ui.dp(3));
            item.setBackground(ui.ripple(0, 0));
            item.setOnClickListener(v -> {
                tab = which;
                filter = 0;
                hideKeyboard();
                filterBar.scrollTo(0, 0);
                render();
                list.setSelection(0);
            });
            strip.addView(item, flex(WRAP));
        }
        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        root.addView(divider, FULL, 1);
        filterBar = new HorizontalScrollView(this);
        filterBar.setHorizontalScrollBarEnabled(false);
        LinearLayout row = ui.box(false);
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(8), ui.dp(5));
        for (int i = 0; i < FILTERS.length; i++) {
            int which = i;
            TextView chip = ui.button(FILTERS[i].label, MUTED, SOFT, v -> {
                filter = which;
                hideKeyboard();
                render();
                list.setSelection(0);
            });
            chip.setTextSize(12);
            ui.pad(chip, 10, 4);
            chip.setMinHeight(ui.dp(34));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(WRAP, WRAP);
            size.rightMargin = ui.dp(8);
            row.addView(chip, size);
            chips.add(chip);
        }
        filterBar.addView(row);
        root.addView(filterBar, FULL, WRAP);
    }

    private void render() {
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        int[] counts = {0, 0};
        int[] totals = new int[FILTERS.length];
        adapter.rows.clear();
        for (Entry e : catalog) {
            if (!e.name.toLowerCase(Locale.ROOT).contains(query)
                    && !e.pkg.toLowerCase(Locale.ROOT).contains(query)) continue;
            int group = e.installed ? 0 : 1;
            counts[group]++;
            if (e.installed) {
                for (int i = 0; i < FILTERS.length; i++) {
                    if (FILTERS[i].matches.test(e)) totals[i]++;
                }
            }
            if (tab == group && (!e.installed || FILTERS[filter].matches.test(e))) adapter.rows.add(e);
        }
        for (int i = 0; i < 2; i++) {
            tabs[i].setText(getString(i == 0 ? R.string.installed_count : R.string.missing_count, counts[i]));
            tabs[i].setTextColor(i == tab ? BRAND : MUTED);
            tabs[i].setSelected(i == tab);
            markers[i].setVisibility(i == tab ? View.VISIBLE : View.INVISIBLE);
        }
        filterBar.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < chips.size(); i++) {
            TextView chip = chips.get(i);
            chip.setVisibility(FILTERS[i] == Filter.UNKNOWN && totals[i] == 0 && filter != i
                    ? View.GONE : View.VISIBLE);
            chip.setText(i == 0 ? FILTERS[i].label
                    : getString(R.string.filter_count, FILTERS[i].label, totals[i]));
            chip.setTextColor(i == filter ? Color.WHITE : MUTED);
            chip.setBackground(ui.ripple(i == filter ? BRAND : SOFT, 18));
            chip.setSelected(i == filter);
        }
        boolean ready = access == Management.Access.GRANTED;
        connection.setText(ready ? "Dhizuku 已授权" : access == Management.Access.ASK ? "授权 Dhizuku" : "连接 Dhizuku");
        Drawable status = ui.shape(ready ? BRAND : 0xffce8327, 4);
        status.setBounds(0, 0, ui.dp(7), ui.dp(7));
        connection.setCompoundDrawables(status, null, null, null);
        connection.setBackground(ui.ripple(ready ? MINT : SOFT, 18));
        connection.setTextColor(ready ? BRAND : INK);
        empty.setText(!scanError.isEmpty() ? scanError : busy ? "正在扫描系统预装…"
                : query.isEmpty() && filter == 0 ? "没有符合条件的预装应用" : "没有匹配的应用，试试其他关键词或筛选条件");
        adapter.notifyDataSetChanged();
    }

    @Override protected void onResume() {
        super.onResume();
        scan();
    }

    private void setBusy(String message) {
        busy = !message.isEmpty();
        progress.setText(message);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (busy && catalog.isEmpty()) empty.setText("正在扫描系统预装…");
    }

    private void scan() {
        if (busy) return;
        setBusy("正在扫描系统预装…");
        Context app = getApplicationContext();
        WORK.execute(() -> {
            try {
                List<Entry> result = Catalog.scan(app);
                Management.Access state = Management.scanAccess(app);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    catalog.clear();
                    catalog.addAll(result);
                    scanError = result.isEmpty() ? "系统未返回预装包，请检查应用列表访问权限。" : "";
                    access = state;
                    setBusy("");
                    render();
                });
            } catch (RuntimeException | LinkageError failed) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    catalog.clear();
                    scanError = "扫描失败，请检查应用列表访问权限后刷新。";
                    setBusy("");
                    render();
                });
            }
        });
    }

    private void showConnection() {
        if (busy) return;
        switch (access) {
            case GRANTED -> inspectConnection();
            case OFFLINE -> dialog = new AlertDialog.Builder(this).setTitle("连接 Dhizuku")
                    .setMessage("浏览清单无需授权。要卸载或恢复应用，请安装并激活 Dhizuku，设为设备所有者后返回。")
                    .setPositiveButton("打开 Dhizuku", (d, w) -> openOwner())
                    .setNegativeButton("取消", null).show();
            case ASK -> authorize();
        }
    }

    private void inspectConnection() {
        setBusy("正在检查 Dhizuku 和系统接口…");
        Context app = getApplicationContext();
        WORK.execute(() -> {
            String status = Management.inspect(app);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                setBusy("");
                message("Dhizuku 连接检查", status + "\n\n本次检查不会修改应用。可在 Dhizuku 中撤销授权。");
            });
        });
    }

    private void openOwner() {
        Intent start = getPackageManager().getLaunchIntentForPackage(OwnerService.OWNER);
        if (start == null) start = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://github.com/iamr0s/Dhizuku/releases"));
        open(start);
    }

    private void authorize() {
        setBusy("请在 Dhizuku 中确认授权");
        Context app = getApplicationContext();
        WORK.execute(() -> {
            Management.Access granted = Management.request(app);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                access = granted;
                setBusy("");
                render();
                toast(access == Management.Access.GRANTED ? "已授权，请选择应用" : "授权未完成");
            });
        });
    }

    private void copyPackage(Entry entry) {
        try {
            getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("应用包名", entry.pkg));
            if (Build.VERSION.SDK_INT < 33) {
                Toast.makeText(this, "已复制 " + entry.pkg, Toast.LENGTH_SHORT).show();
            }
        } catch (RuntimeException denied) {
            toast("无法写入剪贴板，请在详情里长按包名复制。");
        }
    }

    private void chooseDestination(Entry entry) {
        pendingExport = new ApkExport(entry.pkg, entry.versionCode, ApkExport.splitCount(entry));
        try {
            startActivityForResult(pendingExport.createDocument(), SAVE_APK);
        } catch (RuntimeException unavailable) {
            pendingExport = null;
            message("无法打开保存位置", "请确认系统文件选择器已启用。");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SAVE_APK) return;
        ApkExport task = pendingExport;
        pendingExport = null;
        if (result != RESULT_OK) return;
        Uri uri = data == null ? null : data.getData();
        if (task == null || uri == null) {
            toast("没有收到保存位置，请重新选择。");
            return;
        }
        Context app = getApplicationContext();
        setBusy("正在提取安装包，请保持应用打开…");
        WORK.execute(() -> {
            String error = task.export(app, uri);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                setBusy("");
                if (error.isEmpty()) toast("安装包已保存至所选位置");
                else message("提取失败", error);
                scan();
            });
        });
    }

    private void showAdvice(LinearLayout body, Entry entry) {
        Advice.Level level = entry.advice.level;
        LinearLayout card = ui.box(true);
        card.setBackground(ui.shape(level.fill, 14));
        ui.pad(card, 14, 12);
        String heading = switch (level) {
            case HIGH -> "高风险 · " + entry.criticalRole;
            case LOW -> "低风险 · 不使用时可考虑卸载";
            case OPTIONAL -> "按需卸载 · 先确认使用条件";
            case KEEP -> "建议保留";
            case UNKNOWN -> "未评估 · 建议保留";
        };
        TextView title = ui.label(heading, 15, level.ink, true);
        if (level == Advice.Level.HIGH) {
            Drawable warning = getDrawable(R.drawable.ic_warning).mutate();
            warning.setBounds(0, 0, ui.dp(18), ui.dp(18));
            warning.setTint(level.ink);
            title.setCompoundDrawables(warning, null, null, null);
            title.setCompoundDrawablePadding(ui.dp(5));
        }
        card.addView(title, FULL, WRAP);
        TextView reason = ui.label(entry.advice.detail, 14, level.ink, false);
        reason.setLineSpacing(ui.dp(2), 1);
        reason.setPadding(0, ui.dp(5), 0, 0);
        card.addView(reason, FULL, WRAP);
        body.addView(card, FULL, WRAP);
    }

    private void showDetails(Entry entry) {
        hideKeyboard();
        LinearLayout body = ui.box(true);
        dialog = ui.sheet(body);
        LinearLayout identity = ui.box(false);
        ImageView icon = new ImageView(this);
        adapter.loadIcon(icon, entry);
        identity.addView(icon, ui.dp(48), ui.dp(48));
        LinearLayout name = ui.box(true);
        name.setPadding(ui.dp(12), 0, 0, 0);
        name.addView(ui.label(entry.name, 19, INK, true));
        TextView id = ui.label(entry.pkg, 13, MUTED, false);
        id.setTextIsSelectable(true);
        name.addView(id);
        identity.addView(name, flex(WRAP));
        body.addView(identity, FULL, WRAP);

        String type = entry.updated ? "系统预装 · 已更新" : "系统预装";
        if (entry.installed) type += entry.launcher ? " · 有桌面入口" : " · 无桌面入口";
        if (entry.installed && !entry.info.enabled) type += " · 已停用";
        TextView info = ui.label(type + "\n版本 " + entry.version + "\n"
                + (entry.info.sourceDir == null ? "系统未提供路径" : entry.info.sourceDir), 13, MUTED, false);
        info.setTextIsSelectable(true);
        info.setLineSpacing(ui.dp(3), 1);
        ui.pad(info, 0, 16);
        body.addView(info, FULL, WRAP);
        if (entry.installed) showAdvice(body, entry);
        LinearLayout tools = ui.box(false);
        tools.setPadding(0, ui.dp(14), 0, 0);
        tools.addView(ui.button("复制包名", BRAND, MINT, v -> copyPackage(entry)), flex(WRAP));
        int splitCount = ApkExport.splitCount(entry);
        if (entry.installed) {
            tools.addView(new View(this), ui.dp(10), 1);
            tools.addView(ui.button(splitCount == 0 ? "提取安装包" : "提取 ZIP", BRAND, MINT, v -> {
                dialog.dismiss();
                chooseDestination(entry);
            }), flex(WRAP));
        }
        body.addView(tools, FULL, WRAP);
        String note;
        if (!entry.installed) {
            note = "将为当前用户重新安装系统中的预装包。此前删除的数据无法恢复。";
        } else {
            note = splitCount == 0 ? "提取当前版本的 APK，不含应用数据。"
                    : "ZIP 内含主 APK 和 " + splitCount + " 个拆分包，需一起安装，不含应用数据。";
            note += "\n卸载会清除当前用户的应用数据，恢复安装不能找回。";
        }
        TextView notice = ui.label(note, 13, MUTED, false);
        notice.setLineSpacing(ui.dp(2), 1);
        notice.setPadding(0, ui.dp(10), 0, 0);
        body.addView(notice, FULL, WRAP);

        LinearLayout buttons = ui.box(false);
        buttons.setPadding(0, ui.dp(14), 0, 0);
        if (entry.installed) {
            buttons.addView(ui.button("应用信息", INK, SOFT, v -> {
                dialog.dismiss();
                open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + entry.pkg)));
            }), flex(WRAP));
        } else {
            buttons.addView(ui.button("取消", INK, SOFT, v -> dialog.dismiss()), flex(WRAP));
        }
        buttons.addView(new View(this), ui.dp(10), 1);
        boolean granted = access == Management.Access.GRANTED;
        String title = !granted ? connection.getText().toString()
                : entry.installed ? "卸载" : "恢复安装";
        TextView confirm = ui.button(title, Color.WHITE, granted && entry.installed ? RED : BRAND, v -> {
            dialog.dismiss();
            if (!granted) showConnection();
            else if (entry.installed) confirmRemoval(entry);
            else change(entry);
        });
        confirm.setFilterTouchesWhenObscured(true);
        buttons.addView(confirm, flex(WRAP));
        body.addView(buttons, FULL, WRAP);
        dialog.show();
    }

    private void confirmRemoval(Entry entry) {
        String title = switch (entry.advice.level) {
            case HIGH -> "高风险，仍要卸载？";
            case KEEP, UNKNOWN -> "建议保留，仍要卸载？";
            default -> "为当前用户卸载？";
        };
        boolean warn = entry.risk && (entry.advice.level == Advice.Level.KEEP
                || entry.advice.level == Advice.Level.UNKNOWN);
        AlertDialog prompt = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(entry.name + "\n" + entry.pkg + "\n\n"
                        + entry.advice.detail + "\n\n"
                        + (warn ? "移除系统组件可能导致功能异常或无法启动。\n" : "")
                        + "只为当前用户卸载，保留系统原包。应用数据会被删除，无法撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认卸载", (d, w) -> change(entry)).show();
        TextView confirm = prompt.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setTextColor(RED);
        confirm.setFilterTouchesWhenObscured(true);
        dialog = prompt;
    }

    private void change(Entry entry) {
        if (busy) return;
        setBusy((entry.installed ? "正在卸载 " : "正在恢复 ") + entry.name);
        Context app = getApplicationContext();
        WORK.execute(() -> {
            String error = Management.change(app, entry);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                setBusy("");
                scan();
                if (!error.isEmpty()) message(entry.name, error);
                else toast(entry.name + (entry.installed ? " 已为当前用户卸载" : " 已恢复安装"));
            });
        });
    }

    private void hideKeyboard() {
        search.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    private void open(Intent intent) {
        try { startActivity(intent); }
        catch (RuntimeException unavailable) { toast("系统无法打开此页面"); }
    }

    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_LONG).show(); }

    private void message(String title, String text) {
        dialog = new AlertDialog.Builder(this).setTitle(title).setMessage(text)
                .setPositiveButton("知道了", null).show();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingExport != null) pendingExport.save(state);
        state.putInt("tab", tab);
        state.putString("filterName", FILTERS[filter].name());
        state.putString("search", search.getText().toString());
    }

    @Override protected void onDestroy() {
        if (dialog != null) dialog.dismiss();
        adapter.close();
        super.onDestroy();
    }

    // Explicit diagnostics for the Android shell. No inventory in logs or automatic bug reports.
    @Override public void dump(String prefix, FileDescriptor fd, PrintWriter out, String[] args) {
        if (args != null && java.util.Arrays.asList(args).contains("preload-list")) {
            for (Entry entry : catalog) {
                out.println(prefix + (entry.installed ? "present " : "absent ") + entry.pkg);
            }
            return;
        }
        if (args != null && java.util.Arrays.asList(args).contains("preload-details")) {
            for (Entry entry : catalog) {
                out.println(prefix + "package\t" + entry.pkg + "\t" + entry.name + "\t" + entry.version
                        + "\t" + entry.launcher + "\t" + entry.updated + "\t" + entry.criticalRole);
            }
            return;
        }
        if (args != null && java.util.Arrays.asList(args).contains("preload-advice")) {
            for (Entry entry : catalog) {
                if (entry.installed) out.println(prefix + entry.advice.level + "\t" + entry.pkg
                        + "\t" + entry.advice.detail);
            }
            return;
        }
        super.dump(prefix, fd, out, args);
    }
}
