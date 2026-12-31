package org.family.focuslock;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Decisions with no Android dependency, so they can be unit tested. */
final class Rules {
    enum Mode { OPEN, TRIAL, LOCKED, UPDATING }

    static final long MINUTE = 60_000L;
    static final long TRIAL_MS = 15 * MINUTE;
    static final long UPDATE_MS = 30 * MINUTE;
    static final int FREE_TRIES = 5;

    private Rules() { }

    /** The mode that should apply now. until is 0 when no timer is running.
     *  Once locked, only the PIN holder can change the mode, never a timer. */
    static Mode next(Mode mode, long until, long now) {
        if (mode == Mode.TRIAL && now >= until) return Mode.OPEN;
        if (mode == Mode.UPDATING && now >= until) return Mode.LOCKED;
        return mode;
    }

    /** When to check again, or 0 if no timer is running. */
    static long wakeAt(Mode mode, long until) {
        return mode == Mode.TRIAL || mode == Mode.UPDATING ? until : 0;
    }

    static Set<String> toHide(Collection<String> candidates, Collection<String> allowed,
                              Collection<String> essential) {
        Set<String> out = new TreeSet<>(candidates);
        out.removeAll(allowed);
        out.removeAll(essential);
        return out;
    }

    static boolean validPin(String pin) { return pin.matches("[0-9]{6,12}"); }

    static String hashPin(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return enc(salt) + ":" + enc(derive(pin, salt));
    }

    static boolean checkPin(String pin, String stored) {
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
