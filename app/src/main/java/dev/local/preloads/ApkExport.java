package dev.local.preloads;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Export the installed code as-is. No application data, signing keys or other directories. */
final class ApkExport {
    private static final int BUFFER = 64 * 1024;
    private final String pkg;
    private final long version;
    private final int splits;

    ApkExport(String pkg, long version, int splits) {
        this.pkg = pkg;
        this.version = version;
        this.splits = splits;
    }

    static int splitCount(Entry entry) {
        return entry.info.splitSourceDirs == null ? 0 : entry.info.splitSourceDirs.length;
    }

    void save(Bundle bundle) {
        bundle.putString("export.pkg", pkg);
        bundle.putLong("export.version", version);
        bundle.putInt("export.splits", splits);
    }

    static ApkExport restore(Bundle bundle) {
        String name = bundle.getString("export.pkg");
        return name == null ? null : new ApkExport(name, bundle.getLong("export.version"),
                bundle.getInt("export.splits"));
    }

    String fileName() {
        return pkg + "-" + version + (splits == 0 ? ".apk" : ".zip");
    }

    Intent createDocument() {
        return new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(splits == 0 ? "application/vnd.android.package-archive" : "application/zip")
                .putExtra(Intent.EXTRA_TITLE, fileName());
    }

    String export(Context app, Uri uri) {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) return "无法使用此保存位置。";
        try {
            Entry current = Catalog.read(app, pkg);
            if (!current.installed || current.versionCode != version || splitCount(current) != splits) {
                return "应用已更新或安装状态有变化，请刷新列表后重新提取。";
            }
            File[] files = new File[1 + splits];
            for (int i = 0; i < files.length; i++) {
                String path = i == 0 ? current.info.sourceDir : current.info.splitSourceDirs[i - 1];
                if (path == null || !path.endsWith(".apk")) return "系统未提供完整的 APK 文件路径。";
                files[i] = new File(path);
                if (!files[i].isFile() || !files[i].canRead() || files[i].length() == 0) {
                    return "系统不允许读取完整安装包，无法提取。";
                }
            }
            OutputStream stream = app.getContentResolver().openOutputStream(uri, "wt");
            if (stream == null) return "无法写入所选位置。";
            try (OutputStream out = new BufferedOutputStream(stream, BUFFER)) {
                write(files, out);
            }
            return "";
        } catch (PackageManager.NameNotFoundException removed) {
            return "预装包已变化，请刷新后重试。";
        } catch (IOException | RuntimeException error) {
            return "提取未完成。请检查存储空间和访问权限，并删除可能残留的不完整文件。";
        }
    }

    // One file stays byte-for-byte installable. A split package needs every component.
    static void write(File[] files, OutputStream destination) throws IOException {
        if (files.length == 0) throw new IOException("Missing base APK");
        byte[] buffer = new byte[BUFFER];
        if (files.length == 1) {
            copy(files[0], destination, buffer);
            return;
        }
        try (ZipOutputStream zip = new ZipOutputStream(destination)) {
            zip.setLevel(Deflater.NO_COMPRESSION);
            for (int i = 0; i < files.length; i++) {
                // Generated names avoid collisions, absolute paths and path traversal.
                String name = i == 0 ? "base.apk" : "split_" + i + ".apk";
                zip.putNextEntry(new ZipEntry(name));
                copy(files[i], zip, buffer);
                zip.closeEntry();
            }
        }
    }

    private static void copy(File file, OutputStream out, byte[] buffer) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            long expected = in.getChannel().size();
            long written = 0;
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                written += count;
            }
            if (written == 0 || written != expected) throw new IOException("APK changed during copy");
        }
    }
}
