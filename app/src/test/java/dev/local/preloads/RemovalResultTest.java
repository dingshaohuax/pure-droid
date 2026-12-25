package dev.local.preloads;

import static android.content.pm.PackageInstaller.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class RemovalResultTest {
    @Test public void pendingInteractiveUninstallIsNeverSuccess() {
        assertFalse(RemovalResult.error(STATUS_PENDING_USER_ACTION).isEmpty());
        assertFalse(RemovalResult.error(STATUS_FAILURE_BLOCKED).isEmpty());
        assertFalse(RemovalResult.error(STATUS_FAILURE_ABORTED).isEmpty());
        assertFalse(RemovalResult.error(STATUS_FAILURE).isEmpty());
        assertFalse(RemovalResult.error(-1000).isEmpty());
        assertEquals("", RemovalResult.error(STATUS_SUCCESS));
    }

    @Test public void scopeIsPerUserOnly() {
        int flags = OwnerService.DELETE_SYSTEM_APP;
        assertEquals(4, flags);
        assertEquals(0, flags & 2); // DELETE_ALL_USERS must stay clear
    }
}
