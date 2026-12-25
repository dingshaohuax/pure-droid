package dev.local.preloads;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Random;
import java.util.zip.ZipInputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ApkExportTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private File apk(String name, int size) throws IOException {
        File file = temp.newFile(name);
        byte[] data = new byte[size];
        new Random(size).nextBytes(data);
        Files.write(file.toPath(), data);
        return file;
    }

    @Test public void standaloneBytesUnchangedAcrossBuffers() throws IOException {
        File file = apk("System.apk", 65536 * 3 + 7);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ApkExport.write(new File[]{file}, out);
        assertArrayEquals(Files.readAllBytes(file.toPath()), out.toByteArray());
        assertEquals("com.example-10000000000.apk",
                new ApkExport("com.example", 10000000000L, 0).fileName());
    }

    @Test public void splitsAreCompleteAndCanBeExtractedWithoutPathCollisions() throws IOException {
        File[] files = {apk("Base.apk", 90000), apk("config.arm64.apk", 113), apk("locale.zh.apk", 70312)};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ApkExport.write(files, out);
        assertEquals("com.example-42.zip", new ApkExport("com.example", 42, 2).fileName());
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            for (int i = 0; i < files.length; i++) {
                assertEquals(i == 0 ? "base.apk" : "split_" + i + ".apk", zip.getNextEntry().getName());
                assertArrayEquals(Files.readAllBytes(files[i].toPath()), zip.readAllBytes());
            }
            assertNull(zip.getNextEntry());
        }
    }

    @Test public void missingOrEmptySplitsNeverReportSuccess() throws IOException {
        File file = apk("base.apk", 1024);
        File empty = apk("empty.apk", 0);
        File missing = new File(temp.getRoot(), "missing.apk");
        for (File[] files : new File[][]{{}, {empty}, {missing}, {file, empty}, {file, missing}}) {
            assertThrows(IOException.class, () -> ApkExport.write(files, new ByteArrayOutputStream()));
        }
    }
}
