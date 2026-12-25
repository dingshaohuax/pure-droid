package dev.local.preloads;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Only a one-shot, explicitly addressed PendingIntent may deliver installer status. */
public final class RemovalResult extends BroadcastReceiver {
    private static final ConcurrentHashMap<String, CompletableFuture<Intent>> pending =
            new ConcurrentHashMap<>();

    static final class Ticket implements AutoCloseable {
        private final String id = UUID.randomUUID().toString();
        final CompletableFuture<Intent> result = new CompletableFuture<>();
        final PendingIntent sender;

        Ticket(Context context) {
            Intent callback = new Intent(context, RemovalResult.class).setAction(id);
            // PackageInstaller must be able to supply the result extras.
            int flags = PendingIntent.FLAG_ONE_SHOT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            sender = PendingIntent.getBroadcast(context, 0, callback, flags);
            pending.put(id, result);
        }

        @Override public void close() {
            pending.remove(id);
            sender.cancel();
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        String id = intent.getAction();
        if (id == null) return;
        CompletableFuture<Intent> result = pending.remove(id);
        if (result != null) result.complete(intent);
    }

    static String error(int status) {
        return switch (status) {
            case PackageInstaller.STATUS_SUCCESS -> "";
            case PackageInstaller.STATUS_PENDING_USER_ACTION ->
                    "系统要求改用普通卸载，可能影响其他用户的更新，已停止。";
            case PackageInstaller.STATUS_FAILURE_BLOCKED -> "系统或设备策略禁止卸载此应用。";
            case PackageInstaller.STATUS_FAILURE_ABORTED -> "卸载已取消。";
            case PackageInstaller.STATUS_FAILURE_CONFLICT -> "其他组件依赖这个应用，系统拒绝卸载。";
            case PackageInstaller.STATUS_FAILURE_INVALID -> "应用或版本已变化，请刷新后重试。";
            default -> "系统未完成卸载（状态码 " + status + "）。";
        };
    }
}
