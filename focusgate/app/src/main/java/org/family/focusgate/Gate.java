package org.family.focusgate;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Pure decisions, with no Android dependency, so they can be unit tested.
 * The gate keeps every app installed and visible; it only decides which ones
 * may open right now. An app opens if it is essential, on the standing allow
 * list, covered by an "open everything" window, or holds a temporary pass that
 * has not expired. Everything else is blocked (suspended).
 */
final class Gate {
    static final long MINUTE = 60_000L;
    static final long UPDATE_MS = 30 * MINUTE;
    static final int FREE_TRIES = 5;
    /** How often the device wakes to report "still alive" to the cloud. */
    static final long HEARTBEAT_MS = 60 * MINUTE;

    private Gate() { }

    /** Apps to block now = all installed launchable apps, minus the ones allowed to open. */
    static Set<String> blockedNow(Collection<String> allApps, Collection<String> essential,
                                  Collection<String> allowed, Map<String, Long> passes,
                                  long openAllUntil, long now) {
        Set<String> out = new TreeSet<>(allApps);
        if (now < openAllUntil) return new TreeSet<>();
        out.removeAll(essential);
        out.removeAll(allowed);
        for (Map.Entry<String, Long> e : passes.entrySet()) {
            if (e.getValue() > now) out.remove(e.getKey());
        }
        return out;
    }

    /** The soonest a pass or the open-all window expires, or 0 if none is running. */
    static long nextWake(Map<String, Long> passes, long openAllUntil, long now) {
        long t = openAllUntil > now ? openAllUntil : 0;
        for (long exp : passes.values()) {
            if (exp > now && (t == 0 || exp < t)) t = exp;
        }
        return t;
    }

    /** Drops passes that have already expired, so stored state stays small. */
    static void dropExpired(Map<String, Long> passes, long now) {
        passes.values().removeIf(exp -> exp <= now);
    }

    /** Splits a millisecond span into whole hours and leftover minutes, for display. */
    static int[] hoursMinutes(long ms) {
        long m = Math.max(0, ms) / MINUTE;
        return new int[] { (int) (m / 60), (int) (m % 60) };
    }

    static boolean validPin(String pin) { return pin != null && pin.matches("[0-9]{6,12}"); }

    static boolean validMinutes(int m) { return m > 0 && m <= 24 * 60; }

    static String hashPin(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return enc(salt) + ":" + enc(derive(pin, salt));
    }

    static boolean checkPin(String pin, String stored) {
        if (stored == null) return false;
        String[] p = stored.split(":");
        return p.length == 2 && MessageDigest.isEqual(
                Base64.getDecoder().decode(p[1]), derive(pin, Base64.getDecoder().decode(p[0])));
    }

    /** Wait after this many wrong PINs in a row: 5 min, doubling, at most 4 hours. */
    static long pinWait(int failures) {
        if (failures < FREE_TRIES) return 0;
        return Math.min(5 * MINUTE << Math.min(failures - FREE_TRIES, 6), 240 * MINUTE);
    }

    private static String enc(byte[] b) { return Base64.getEncoder().encodeToString(b); }

    private static byte[] derive(String pin, byte[] salt) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(new PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
