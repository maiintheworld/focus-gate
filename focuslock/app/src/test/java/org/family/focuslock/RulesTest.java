package org.family.focuslock;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.TreeSet;
import org.family.focuslock.Rules.Mode;
import org.junit.Test;

public class RulesTest {
    @Test public void trialOpensByItself() {
        assertEquals(Mode.TRIAL, Rules.next(Mode.TRIAL, 100, 99));
        assertEquals(Mode.OPEN, Rules.next(Mode.TRIAL, 100, 100));
    }
    @Test public void updateWindowRelocks() {
        assertEquals(Mode.UPDATING, Rules.next(Mode.UPDATING, 100, 99));
        assertEquals(Mode.LOCKED, Rules.next(Mode.UPDATING, 100, 100));
    }
    @Test public void lockNeverEndsOnItsOwn() {
        // No timer can end a full lock: only the PIN holder can, through Policy.end().
        assertEquals(Mode.LOCKED, Rules.next(Mode.LOCKED, 0, Long.MAX_VALUE));
        assertEquals(Mode.LOCKED, Rules.next(Mode.LOCKED, 999, Long.MAX_VALUE));
    }
    @Test public void wakesForRunningTimerOnly() {
        assertEquals(0, Rules.wakeAt(Mode.LOCKED, 500));
        assertEquals(0, Rules.wakeAt(Mode.OPEN, 500));
        assertEquals(300, Rules.wakeAt(Mode.TRIAL, 300));
        assertEquals(500, Rules.wakeAt(Mode.UPDATING, 500));
    }
    @Test public void hidesOnlyAppsThatAreNotAllowedOrEssential() {
        assertEquals(new TreeSet<>(Arrays.asList("game", "com.android.vending")),
                Rules.toHide(Arrays.asList("game", "zalo", "bank", "dialer", "com.android.vending"),
                        Arrays.asList("zalo", "bank"), Collections.singleton("dialer")));
    }
    @Test public void pin() {
        assertFalse(Rules.validPin("12345"));
        assertFalse(Rules.validPin("12345a"));
        assertTrue(Rules.validPin("482913"));
        String h = Rules.hashPin("482913");
        assertFalse(h.contains("482913"));
        assertNotEquals(h, Rules.hashPin("482913"));
        assertTrue(Rules.checkPin("482913", h));
        assertFalse(Rules.checkPin("482914", h));
        assertFalse(Rules.checkPin("482913", ""));
    }
    @Test public void wrongPinsCostTime() {
        assertEquals(0, Rules.pinWait(4));
        assertEquals(5 * Rules.MINUTE, Rules.pinWait(5));
        assertEquals(10 * Rules.MINUTE, Rules.pinWait(6));
        assertEquals(240 * Rules.MINUTE, Rules.pinWait(1000));
    }
}
