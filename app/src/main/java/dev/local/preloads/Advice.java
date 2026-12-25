package dev.local.preloads;

import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Offline, exact-package guidance for the V1914A. It never grants removal permission. */
final class Advice {
    enum Level {
        LOW("低风险", 0xff07664e, 0xffddf4e9),
        OPTIONAL("按需卸载", 0xff8c5007, 0xfffff0d6),
        KEEP("建议保留", 0xff9a3535, 0xffffe8e7),
        HIGH("高风险", 0xffffffff, 0xffac222b),
        UNKNOWN("未评估", 0xff556562, 0xffedf1f0);

        final String label;
        final int ink, fill;

        Level(String label, int ink, int fill) {
            this.label = label;
            this.ink = ink;
            this.fill = fill;
        }
    }

    static final String[] FILES = {"advice-vivo.tsv", "advice-platform.tsv", "advice-services.tsv"};
    private static final Advice UNKNOWN = new Advice(Level.UNKNOWN,
            "本次清单没有覆盖此包，无法判断依赖关系。建议保留，先核实用途。");

    final Level level;
    final String detail;

    private Advice(Level level, String detail) {
        this.level = level;
        this.detail = detail;
    }

    static Map<String, Advice> load(AssetManager assets) {
        Map<String, Advice> result = new HashMap<>();
        try {
            for (String file : FILES) read(assets.open(file), result);
        } catch (IOException | IllegalArgumentException malformed) {
            // Incomplete rules must never result in a low-risk recommendation.
            return Collections.emptyMap();
        }
        return result;
    }

    static void read(InputStream input, Map<String, Advice> result) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] cols = line.split("\\t", -1);
                if (cols.length != 3 || !cols[0].matches("[a-zA-Z0-9_.]+")
                        || cols[2].trim().isEmpty() || result.containsKey(cols[0])) {
                    throw new IOException("Invalid or duplicate advice row: " + line);
                }
                Level level = Level.valueOf(cols[1]);
                if (level == Level.HIGH || level == Level.UNKNOWN) {
                    throw new IOException("Reserved dynamic level: " + line);
                }
                result.put(cols[0], new Advice(level, cols[2]));
            }
        }
    }

    static Advice forPackage(Map<String, Advice> rules, String pkg, String criticalRole) {
        Advice rule = rules.get(pkg);
        if (!criticalRole.isEmpty()) {
            String reason = rule != null && rule.level == Level.KEEP ? rule.detail
                    : "此应用承担关键功能，卸载后可能无法正常使用手机。";
            return new Advice(Level.HIGH, reason);
        }
        return rule == null ? UNKNOWN : rule;
    }
}
