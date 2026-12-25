package dev.local.preloads;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Process;

import java.util.Map;

/** One package in the current Android user, independent of its launcher activities. */
final class Entry {
    final ApplicationInfo info;
    final String name, pkg, version, criticalRole;
    final long versionCode;
    final boolean installed, updated, launcher, risk;
    final Advice advice;

    Entry(PackageInfo p, String label, boolean launcher, String criticalRole, Map<String, Advice> rules) {
        info = p.applicationInfo;
        pkg = p.packageName;
        name = label;
        versionCode = p.getLongVersionCode();
        version = Catalog.clean(p.versionName, Long.toString(versionCode));
        installed = (info.flags & ApplicationInfo.FLAG_INSTALLED) != 0;
        updated = (info.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        this.launcher = launcher;
        this.criticalRole = installed ? criticalRole : "";
        advice = Advice.forPackage(rules, pkg, this.criticalRole);
        risk = !launcher || !Process.isApplicationUid(info.uid)
                || (info.flags & ApplicationInfo.FLAG_PERSISTENT) != 0
                || (info.sourceDir != null && info.sourceDir.contains("/priv-app/"));
    }

    int rank() {
        if (advice.level == Advice.Level.HIGH) return 2;
        return launcher ? 0 : 1;
    }
}
