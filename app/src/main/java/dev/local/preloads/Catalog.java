package dev.local.preloads;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;
import android.provider.Telephony;
import android.telecom.TelecomManager;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@SuppressWarnings("deprecation") // SDK 29 compatible PackageManager queries.
final class Catalog {
    private static final int FLAGS = PackageManager.MATCH_UNINSTALLED_PACKAGES
            | PackageManager.MATCH_DISABLED_COMPONENTS;
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private final PackageManager pm;
    private final Set<String> launchers = new HashSet<>();
    private final Map<String, String> roles = new HashMap<>();

    static List<Entry> scan(Context context) {
        Catalog catalog = new Catalog(context);
        Map<String, Advice> rules = Advice.load(context.getAssets());
        List<Entry> result = new ArrayList<>();
        for (PackageInfo p : catalog.pm.getInstalledPackages(FLAGS)) {
            if (p.applicationInfo != null && isSystem(p.applicationInfo.flags)) {
                result.add(catalog.entry(p, rules));
            }
        }
        Collator zh = Collator.getInstance(Locale.CHINA);
        result.sort(Comparator.comparing((Entry e) -> !e.installed)
                .thenComparingInt(Entry::rank)
                .thenComparing(e -> e.name, zh)
                .thenComparing(e -> e.pkg));
        return result;
    }

    /** Recheck both the preinstall flags and current default apps at operation time. */
    static Entry read(Context context, String pkg) throws PackageManager.NameNotFoundException {
        PackageInfo p = context.getPackageManager().getPackageInfo(pkg, FLAGS);
        if (!pkg.equals(p.packageName) || p.applicationInfo == null || !isSystem(p.applicationInfo.flags)) {
            throw new PackageManager.NameNotFoundException(pkg);
        }
        // Owner-side checks use live package/role state, never the client app's assets.
        return new Catalog(context).entry(p, Collections.emptyMap());
    }

    static boolean isSystem(int flags) {
        // Even when an update moves sourceDir to /data/app, the base APK is still preloaded.
        return (flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    }

    static String clean(CharSequence raw, String fallback) {
        if (raw == null) return fallback;
        String value = UNSAFE.matcher(raw.toString()).replaceAll(" ").trim();
        if (value.isEmpty()) return fallback;
        return value.codePointCount(0, value.length()) > 80
                ? value.substring(0, value.offsetByCodePoints(0, 80)) + "…" : value;
    }

    private Entry entry(PackageInfo p, Map<String, Advice> rules) {
        String pkg = p.packageName;
        CharSequence label = optional(() -> p.applicationInfo.loadLabel(pm));
        String reason = roles.getOrDefault(pkg, coreRole(pkg));
        return new Entry(p, clean(label, pkg), launchers.contains(pkg), reason, rules);
    }

    static String coreRole(String pkg) {
        return switch (pkg) {
            case "android" -> "系统框架";
            case "com.android.systemui" -> "系统界面";
            case "com.android.settings", "com.android.providers.settings" -> "系统设置";
            case "com.android.providers.contacts" -> "联系人数据存储";
            case "com.android.providers.calendar" -> "日历数据存储";
            case "com.android.externalstorage", "com.android.providers.media",
                    "com.android.providers.media.module", "com.google.android.providers.media.module",
                    "com.android.providers.downloads" -> "系统文件与媒体存储";
            case "com.android.keychain" -> "系统凭据存储";
            case "com.android.phone", "com.android.server.telecom",
                    "com.android.providers.telephony" -> "通话与通信服务";
            case "com.android.permissioncontroller", "com.google.android.permissioncontroller",
                    "com.vivo.permissionmanager" -> "权限管理";
            case "com.android.packageinstaller", "com.google.android.packageinstaller" -> "软件包安装程序";
            case "com.rosan.dhizuku" -> "设备所有者";
            default -> "";
        };
    }

    private Catalog(Context c) {
        pm = c.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> icons = optional(() -> pm.queryIntentActivities(launcher, FLAGS));
        if (icons != null) {
            for (ResolveInfo r : icons) {
                if (r.activityInfo != null) launchers.add(r.activityInfo.packageName);
            }
        }
        identifyRole(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "当前桌面");
        identifyRole(new Intent(Settings.ACTION_SETTINGS), "系统设置");
        identifyRole(new Intent("android.content.pm.action.REQUEST_PERMISSIONS"), "权限管理");
        identifyRole(new Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(
                Uri.parse("content://dev.local.preloads/app.apk"),
                "application/vnd.android.package-archive"), "软件包安装程序");
        roles.put(optional(() -> c.getSystemService(TelecomManager.class).getDefaultDialerPackage()), "默认电话");
        roles.put(optional(() -> Telephony.Sms.getDefaultSmsPackage(c)), "默认短信");
        ComponentName ime = optional(() -> ComponentName.unflattenFromString(
                Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD)));
        if (ime != null) roles.put(ime.getPackageName(), "当前输入法");
        List<ComponentName> admins = optional(() -> c.getSystemService(DevicePolicyManager.class).getActiveAdmins());
        if (admins != null) {
            for (ComponentName admin : admins) roles.put(admin.getPackageName(), "已激活的设备管理员");
        }
    }

    private void identifyRole(Intent intent, String reason) {
        ResolveInfo r = optional(() -> pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY));
        if (r != null && r.activityInfo != null && !"android".equals(r.activityInfo.packageName)) {
            roles.put(r.activityInfo.packageName, reason);
        }
    }

    // Some ROMs restrict individual role lookups, or have missing resources for removed APKs.
    private static <T> T optional(Supplier<T> read) {
        try {
            return read.get();
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}
