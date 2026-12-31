package org.family.focusgate;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.Test;

public class GateTest {
    private Map<String, Long> passes(Object... kv) {
        Map<String, Long> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).longValue());
        return m;
    }

    @Test public void blocksEverythingNotAllowedOrEssential() {
        assertEquals(new TreeSet<>(Arrays.asList("game", "com.android.vending")),
                Gate.blockedNow(Arrays.asList("game", "zalo", "bank", "dialer", "com.android.vending"),
                        Arrays.asList("dialer"), Arrays.asList("zalo", "bank"),
                        passes(), 0, 1000));
    }

    @Test public void temporaryPassOpensOneAppUntilItExpires() {
        List<String> all = Arrays.asList("game", "zalo");
        // pass active at t=1000 (expires 2000): game is open
        assertEquals(new TreeSet<>(), Gate.blockedNow(all, Arrays.asList(), Arrays.asList("zalo"),
                passes("game", 2000L), 0, 1000));
        // after it expires: game is blocked again
        assertEquals(new TreeSet<>(Arrays.asList("game")),
                Gate.blockedNow(all, Arrays.asList(), Arrays.asList("zalo"),
                        passes("game", 2000L), 0, 2000));
    }

    @Test public void openEverythingWindowBlocksNothing() {
        assertTrue(Gate.blockedNow(Arrays.asList("game", "x"), Arrays.asList(), Arrays.asList(),
                passes(), 5000, 1000).isEmpty());
        // once the window passes, blocking resumes
        assertFalse(Gate.blockedNow(Arrays.asList("game", "x"), Arrays.asList(), Arrays.asList(),
                passes(), 5000, 5000).isEmpty());
    }

    @Test public void nextWakeIsSoonestExpiry() {
        assertEquals(0, Gate.nextWake(passes(), 0, 1000));
        assertEquals(1500, Gate.nextWake(passes("a", 1500L, "b", 3000L), 0, 1000));
        assertEquals(1200, Gate.nextWake(passes("a", 1500L), 1200, 1000));
        assertEquals(1500, Gate.nextWake(passes("a", 1500L, "old", 500L), 0, 1000));
    }

    @Test public void dropExpiredKeepsOnlyLivePasses() {
        Map<String, Long> m = passes("live", 2000L, "dead", 500L);
        Gate.dropExpired(m, 1000);
        assertEquals(new TreeSet<>(Arrays.asList("live")), new TreeSet<>(m.keySet()));
    }

    @Test public void hoursMinutesSplitsCleanly() {
        assertArrayEquals(new int[] {0, 0}, Gate.hoursMinutes(0));
        assertArrayEquals(new int[] {0, 5}, Gate.hoursMinutes(5 * Gate.MINUTE + 999));
        assertArrayEquals(new int[] {2, 3}, Gate.hoursMinutes((2 * 60 + 3) * Gate.MINUTE));
        assertArrayEquals(new int[] {0, 0}, Gate.hoursMinutes(-50));
    }

    @Test public void pin() {
        assertFalse(Gate.validPin("12345"));
        assertFalse(Gate.validPin("12345a"));
        assertFalse(Gate.validPin(null));
        assertTrue(Gate.validPin("482913"));
        String h = Gate.hashPin("482913");
        assertFalse(h.contains("482913"));
        assertNotEquals(h, Gate.hashPin("482913"));
        assertTrue(Gate.checkPin("482913", h));
        assertFalse(Gate.checkPin("482914", h));
        assertFalse(Gate.checkPin("482913", null));
    }

    @Test public void minutesBounds() {
        assertFalse(Gate.validMinutes(0));
        assertTrue(Gate.validMinutes(30));
        assertTrue(Gate.validMinutes(24 * 60));
        assertFalse(Gate.validMinutes(24 * 60 + 1));
    }

    @Test public void wrongPinsCostTime() {
        assertEquals(0, Gate.pinWait(4));
        assertEquals(5 * Gate.MINUTE, Gate.pinWait(5));
        assertEquals(10 * Gate.MINUTE, Gate.pinWait(6));
        assertEquals(240 * Gate.MINUTE, Gate.pinWait(1000));
    }
}
