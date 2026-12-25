package dev.local.preloads;

import static dev.local.preloads.Advice.Level.*;
import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

public class AdviceTest {
    private final Map<String, Advice> rules = new HashMap<>();

    @Before public void readAssets() throws IOException {
        for (String file : Advice.FILES) {
            InputStream input = getClass().getResourceAsStream("/" + file);
            assertNotNull(file, input);
            Advice.read(input, rules);
        }
    }

    @Test public void fullVivoCoverageAndNoImplicitLowRisk() {
        assertEquals(257, rules.size());
        rules.forEach((pkg, rule) -> {
            assertTrue(pkg, rule.detail.length() >= 20);
            if (!Catalog.coreRole(pkg).isEmpty() || rule.detail.contains("未确认")) {
                assertEquals(pkg, KEEP, rule.level);
            }
        });
        assertEquals(LOW, rules.get("com.vivo.timerwidget").level);
        assertEquals(OPTIONAL, rules.get("com.vivo.browser").level);
        assertEquals(KEEP, rules.get("com.android.networkstack.inprocess").level);
        assertEquals(KEEP, rules.get("com.android.documentsui").level);
        assertEquals(KEEP, rules.get("android").level);
        assertEquals(KEEP, rules.get("com.android.BBKClock").level);
        assertEquals(UNKNOWN, Advice.forPackage(rules, "com.android.bbkclock", "").level);
        assertEquals(UNKNOWN, Advice.forPackage(rules, "com.vivo.timerwidget2", "").level);
    }

    @Test public void currentRoleRaisesRiskWithoutClaimingRemovalIsBlocked() {
        assertEquals("高风险", HIGH.label);
        for (String pkg : new String[]{"com.vivo.timerwidget", "com.vivo.browser", "new.pkg"}) {
            Advice advice = Advice.forPackage(rules, pkg, "当前输入法");
            assertEquals(pkg, HIGH, advice.level);
            assertFalse(pkg, advice.detail.isEmpty());
            assertFalse(pkg, advice.detail.contains("可考虑"));
            assertFalse(pkg, advice.detail.contains("无法卸载"));
            assertFalse(pkg, advice.detail.contains("不提供卸载"));
        }
        assertEquals(LOW, Advice.forPackage(rules, "com.vivo.timerwidget", "").level);
    }

    @Test public void highRiskRetainsSpecificSystemImpact() {
        String pkg = "com.android.providers.contacts";
        Advice advice = Advice.forPackage(rules, pkg, Catalog.coreRole(pkg));
        assertEquals(HIGH, advice.level);
        assertTrue(advice.detail.contains(rules.get(pkg).detail));
    }

    @Test public void duplicateAndDamagedRowsAreRejected() {
        for (String row : new String[]{"android\tLOW\tbad", "new.pkg\tLOW\t", "new.pkg\tHIGH\tbad",
                "new.pkg\tUNKNOWN\tbad",
                "com.vivo.*\tLOW\tbad", "new.pkg\tLOW"}) {
            assertThrows(IOException.class, () -> Advice.read(
                    new ByteArrayInputStream(row.getBytes(StandardCharsets.UTF_8)), rules));
        }
    }
}
