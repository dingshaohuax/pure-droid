package dev.local.preloads;

import static android.content.pm.ApplicationInfo.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class CatalogTest {
    @Test public void includesAllSystemStatesButNotNormalApps() {
        assertTrue(Catalog.isSystem(FLAG_SYSTEM | FLAG_INSTALLED));
        assertTrue(Catalog.isSystem(FLAG_SYSTEM)); // previously removed for this user
        assertTrue(Catalog.isSystem(FLAG_UPDATED_SYSTEM_APP | FLAG_INSTALLED));
        assertFalse(Catalog.isSystem(FLAG_INSTALLED | FLAG_PERSISTENT));
        assertFalse(Catalog.isSystem(0));
    }

    @Test public void labelsArePlainAndCannotOverrideFollowingPackageText() {
        assertEquals("包名", Catalog.clean(null, "包名"));
        assertEquals("包名", Catalog.clean(" \u202e\n\t ", "包名"));
        assertEquals("音乐 应用", Catalog.clean("音乐\u2028应用", "fallback"));
        assertEquals("示".repeat(80) + "…", Catalog.clean("示".repeat(100), "fallback"));
    }

    @Test public void identifiesCriticalRolesByExactPackageName() {
        assertFalse(Catalog.coreRole("com.android.systemui").isEmpty());
        assertFalse(Catalog.coreRole("com.android.providers.settings").isEmpty());
        assertFalse(Catalog.coreRole("com.google.android.permissioncontroller").isEmpty());
        assertFalse(Catalog.coreRole("com.android.providers.contacts").isEmpty());
        assertFalse(Catalog.coreRole("com.android.providers.calendar").isEmpty());
        assertFalse(Catalog.coreRole("com.android.keychain").isEmpty());
        assertEquals("", Catalog.coreRole("com.android.providers.downloads.ui"));
        assertEquals("", Catalog.coreRole("com.android.settings.wallpaper"));
        assertEquals("", Catalog.coreRole("com.vivo.music"));
    }
}
