package dev.local.preloads;

import android.annotation.SuppressLint;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.IntentSender;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.VersionedPackage;
import android.os.Binder;
import android.os.Build;
import android.os.Process;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

/** Loaded by Dhizuku in its own process. This is not an exported Android service. */
public final class OwnerService extends IOwner.Stub {
    static final String OWNER = "com.rosan.dhizuku";
    private static final String CLIENT = "dev.local.preloads";
    // PackageManager.DELETE_SYSTEM_APP: remove for this user, including updated system apps.
    // Never combine with DELETE_ALL_USERS or fall back to flagless uninstall.
    static final int DELETE_SYSTEM_APP = 0x00000004;
    private final Context context;

    public OwnerService(Context context) {
        this.context = context;
    }

    @Override public void onCreate() {}
    @Override public void onDestroy() {}

    private boolean validCaller(int caller) throws PackageManager.NameNotFoundException {
        PackageManager pm = context.getPackageManager();
        return caller == pm.getPackageUid(CLIENT, 0) && Process.myUid() == pm.getPackageUid(OWNER, 0)
                && OWNER.equals(context.getPackageName());
    }

    /** Read-only connectivity and method lookup. Never sends an uninstall request. */
    @Override public String inspect() {
        int caller = Binder.getCallingUid();
        long identity = Binder.clearCallingIdentity();
        try {
            if (!validCaller(caller) || findOwner(context.getSystemService(DevicePolicyManager.class)) == null) {
                return "未能核实设备所有者身份。";
            }
            Catalog.read(context, "android");
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            installer.getClass().getMethod("uninstall", VersionedPackage.class, int.class, IntentSender.class);
            return "已连接设备所有者，可读取系统预装包，按用户卸载接口可用。能否卸载具体应用仍取决于系统策略。";
        } catch (NoSuchMethodException e) {
            return "此系统未提供可访问的按用户卸载接口。";
        } catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError e) {
            return "无法核实设备所有者或系统接口（" + e.getClass().getSimpleName() + "）。";
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override public String change(String pkg, long version, boolean restore, IntentSender result) {
        int caller = Binder.getCallingUid();
        long identity = Binder.clearCallingIdentity();
        try {
            PackageManager pm = context.getPackageManager();
            if (!validCaller(caller)) {
                return "调用身份或用户不匹配，已取消操作。";
            }
            DevicePolicyManager dpm = context.getSystemService(DevicePolicyManager.class);
            ComponentName admin = findOwner(dpm);
            if (admin == null) return "请先将 Dhizuku 激活为设备所有者。";

            Entry current = Catalog.read(context, pkg);
            if (current.versionCode != version || current.installed == restore) {
                return "应用的版本或安装状态已变化，请刷新后重新选择。";
            }
            if (restore) {
                dpm.enableSystemApp(admin, pkg);
            } else {
                if (result == null || !CLIENT.equals(result.getCreatorPackage())
                        || caller != result.getCreatorUid()) return "无法验证卸载回执。";
                remove(pm.getPackageInstaller(), new VersionedPackage(pkg, version), result);
            }
            return "";
        } catch (PackageManager.NameNotFoundException e) {
            return "未找到符合条件的系统预装包，请刷新清单。";
        } catch (NoSuchMethodException | IllegalAccessException | LinkageError e) {
            return "当前系统不支持此操作，未改用普通卸载。";
        } catch (InvocationTargetException e) {
            return denied(e.getCause());
        } catch (RuntimeException e) {
            return denied(e);
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private static String denied(Throwable cause) {
        return "系统或设备策略拒绝了操作（" + cause.getClass().getSimpleName() + "）。";
    }

    private static ComponentName findOwner(DevicePolicyManager dpm) {
        if (dpm != null && dpm.isDeviceOwnerApp(OWNER)) {
            List<ComponentName> admins = dpm.getActiveAdmins();
            if (admins != null) {
                for (ComponentName admin : admins) {
                    if (OWNER.equals(admin.getPackageName())) return admin;
                }
            }
        }
        return null;
    }

    // The owner calls PackageInstaller; the client does not request deletion privileges.
    @SuppressLint({"MissingPermission", "WrongConstant"})
    private static void remove(PackageInstaller installer, VersionedPackage pkg, IntentSender sender)
            throws NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        if (Build.VERSION.SDK_INT >= 34) {
            installer.uninstall(pkg, DELETE_SYSTEM_APP, sender);
        } else {
            // Same platform overload before API 34. Some ROMs do not expose it.
            PackageInstaller.class.getMethod("uninstall", VersionedPackage.class,
                    int.class, IntentSender.class).invoke(installer, pkg, DELETE_SYSTEM_APP, sender);
        }
    }
}
