package dev.local.preloads;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.RemoteException;

import com.rosan.dhizuku.api.Dhizuku;
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener;
import com.rosan.dhizuku.api.DhizukuUserServiceArgs;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** All calls run on a worker. Merely opening the catalog never requests permission. */
final class Management {
    enum Access { OFFLINE, ASK, GRANTED }

    static Access scanAccess(Context app) {
        Access state = access(app);
        if (state != Access.OFFLINE) return state;
        try {
            DevicePolicyManager dpm = app.getSystemService(DevicePolicyManager.class);
            if (dpm == null || !dpm.isDeviceOwnerApp(OwnerService.OWNER)) return state;
        } catch (RuntimeException unavailable) {
            return state;
        }
        // Some ROMs briefly report an unknown provider when the owner starts.
        android.os.SystemClock.sleep(500);
        return access(app);
    }

    static Access access(Context app) {
        try {
            if (app.getSystemService(DevicePolicyManager.class).isDeviceOwnerApp(OwnerService.OWNER)
                    && Dhizuku.init(app) && OwnerService.OWNER.equals(Dhizuku.getOwnerPackageName())) {
                return Dhizuku.isPermissionGranted() ? Access.GRANTED : Access.ASK;
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // Browsing still works without a reachable owner.
        }
        return Access.OFFLINE;
    }

    static Access request(Context app) {
        Access state = access(app);
        if (state != Access.ASK) return state;
        CompletableFuture<Boolean> answered = new CompletableFuture<>();
        try {
            Dhizuku.requestPermission(new DhizukuRequestPermissionListener() {
                @Override public void onRequestPermission(int result) {
                    answered.complete(result == PackageManager.PERMISSION_GRANTED);
                }
            });
            if (answered.get(45, TimeUnit.SECONDS)) return access(app);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | LinkageError | ExecutionException | TimeoutException ignored) {
            return access(app);
        }
        return Access.ASK;
    }

    private static final class Connection implements ServiceConnection, AutoCloseable {
        private final CompletableFuture<IBinder> connected = new CompletableFuture<>();

        IOwner bind(Context app) throws InterruptedException, ExecutionException, TimeoutException {
            DhizukuUserServiceArgs args = new DhizukuUserServiceArgs(
                    new ComponentName(app, OwnerService.class));
            Dhizuku.bindUserService(args, this, 12_000, (name, reason, cause) ->
                    connected.completeExceptionally(new RemoteException("Dhizuku " + reason)));
            // Older servers do not support the error listener.
            return IOwner.Stub.asInterface(connected.get(15, TimeUnit.SECONDS));
        }

        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            connected.complete(service);
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            connected.completeExceptionally(new RemoteException("Disconnected"));
        }

        @Override public void close() {
            try {
                Dhizuku.unbindUserService(this, true);
            } catch (RuntimeException | LinkageError ignored) {
                // Owner process is already gone.
            }
        }
    }

    static String inspect(Context app) {
        if (access(app) != Access.GRANTED) return "请刷新授权状态。";
        try (Connection connection = new Connection()) {
            return connection.bind(app).inspect();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "检查已中断。";
        } catch (ExecutionException | TimeoutException | RemoteException | RuntimeException | LinkageError e) {
            return "无法连接 Dhizuku 管理服务（" + e.getClass().getSimpleName() + "），请检查版本和授权。";
        }
    }

    static String change(Context app, Entry entry) {
        if (access(app) != Access.GRANTED) return "请先完成 Dhizuku 授权，再重新选择应用。";
        boolean restore = !entry.installed;
        try (Connection connection = new Connection()) {
            IOwner remote = connection.bind(app);
            Entry fresh = Catalog.read(app, entry.pkg);
            if (fresh.installed != entry.installed || fresh.versionCode != entry.versionCode) {
                return "应用版本或安装状态已变化，请刷新后重新选择。";
            }
            if (access(app) != Access.GRANTED) return "授权已变化，操作已取消。";
            String error;
            if (restore) {
                error = remote.change(entry.pkg, entry.versionCode, true, null);
            } else {
                try (RemovalResult.Ticket ticket = new RemovalResult.Ticket(app)) {
                    error = remote.change(entry.pkg, entry.versionCode, false, ticket.sender.getIntentSender());
                    if (!error.isEmpty()) return error;
                    Intent answer = ticket.result.get(45, TimeUnit.SECONDS);
                    String reported = answer.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
                    if (reported != null && !entry.pkg.equals(reported)) return "回执包名不匹配，请刷新核对。";
                    error = RemovalResult.error(answer.getIntExtra(
                            PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE));
                }
            }
            if (!error.isEmpty()) return error;
            for (int i = 0; i < 4; i++) {
                if (Catalog.read(app, entry.pkg).installed == restore) return "";
                Thread.sleep(250);
            }
            return "系统返回成功，但安装状态尚未改变。请刷新核对。";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "检查中断，请刷新核对安装状态。";
        } catch (PackageManager.NameNotFoundException missing) {
            return "未找到预装包，无法确认结果。请刷新核对。";
        } catch (TimeoutException timeout) {
            return "等待 Dhizuku 或系统回执超时，请先刷新核对结果。";
        } catch (ExecutionException | RemoteException | RuntimeException | LinkageError failure) {
            return "无法完成操作，请检查 Dhizuku 连接和授权，并刷新核对。";
        }
    }
}
